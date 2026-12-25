"""QWebChannel Python <-> JavaScript bridge exposing all PDF engine and native OS actions."""

from __future__ import annotations

import json
import os
import shutil
import subprocess
import sys
import threading
import urllib.parse
from pathlib import Path
from typing import Any, Callable

from PySide6.QtCore import QObject, Signal, Slot
from PySide6.QtWidgets import QFileDialog

from . import APP_VERSION, DEFAULT_GITHUB_REPO
from .catalog import CATEGORIES, TOOLS
from .engine.common import AppDataStore, DocumentCache, create_blank_pdf, inspect_pdf, unique_path
from .engine.convert_from import preview_pdf_tables
from .engine.dispatcher import dispatch_tool
from .engine.editor_engine import auto_detect_form_fields, find_replace_preview, get_page_editor_data
from .engine.font_manager import list_windows_font_families
from .engine.merge_split import preview_split_by_text
from .engine.page_tools import auto_detect_bookmarks, inspect_embedded_images, preview_rename_pdfs
from .updater import UpdateManager, check_for_updates, normalize_repo_slug


class PrismBridge(QObject):
    """Bridge exposed to window.prismBridge inside the Liquid Glass WebEngine UI."""

    jobProgress = Signal(str, int, str)
    jobCompleted = Signal(str, str)
    filesDropped = Signal(str)
    openFileRequested = Signal(str)
    windowStateChanged = Signal(bool)
    windowActiveChanged = Signal(bool)
    updateProgress = Signal(int, str)
    updateCheckResult = Signal(str)
    updateDownloadResult = Signal(str)

    def __init__(
        self,
        window: Any,
        cache: DocumentCache,
        store: AppDataStore,
        html_pdf_renderer: Callable[[str, Path, dict[str, Any]], None],
        theme_applier: Callable[[bool], None],
    ) -> None:
        super().__init__(window)
        self._window = window
        self._cache = cache
        self._store = store
        self._html_pdf_renderer = html_pdf_renderer
        self._theme_applier = theme_applier
        self._updater = UpdateManager(self._store.base_dir / "Updates")

    @Slot(result=str)
    def getBootstrapData(self) -> str:
        """Return initial app catalog, version, settings, history, saved signatures, and OS capabilities."""
        settings = self._store.get_settings()
        return json.dumps({
            "version": APP_VERSION,
            "defaultRepo": DEFAULT_GITHUB_REPO,
            "categories": CATEGORIES,
            "tools": TOOLS,
            "settings": settings,
            "history": self._store.get_history(),
            "signatures": self._store.get_signatures(),
            "capabilities": self._get_capabilities(),
        })

    @Slot(str)
    def setTheme(self, theme: str) -> None:
        norm = "dark" if theme in {"dark", "obsidian"} else "light"
        self._store.update_settings({"theme": norm})
        self._theme_applier(norm == "dark")

    @Slot(str, result=str)
    def updateSettings(self, patch_json: str) -> str:
        patch = json.loads(patch_json or "{}")
        if "githubRepo" in patch:
            raw = str(patch["githubRepo"] or "").strip()
            patch["githubRepo"] = normalize_repo_slug(raw) if raw else ""
        updated = self._store.update_settings(patch)
        return json.dumps(updated)

    @Slot(str)
    def releaseDocument(self, path: str) -> None:
        if path:
            self._cache.release_doc(path)

    # --- GitHub Releases Updater ---
    @Slot(str)
    def checkForUpdates(self, repo_override: str = "") -> None:
        def worker() -> None:
            s = self._store.get_settings()
            repo = (repo_override or s.get("githubRepo") or DEFAULT_GITHUB_REPO).strip()
            token = str(s.get("githubToken") or "").strip() or None
            inc_pre = bool(s.get("includePrerelease", False))
            res = check_for_updates(repo, APP_VERSION, token=token, include_prerelease=inc_pre)
            self.updateCheckResult.emit(json.dumps(res))

        threading.Thread(target=worker, daemon=True).start()

    @Slot(str)
    def downloadUpdate(self, release_json: str) -> None:
        def worker() -> None:
            try:
                rel = json.loads(release_json or "{}")
                s = self._store.get_settings()
                token = str(s.get("githubToken") or "").strip() or None
                res = self._updater.download_installer(
                    asset_url=rel.get("assetUrl", ""),
                    asset_name=rel.get("assetName", "PrismPDFStudio_Setup.exe"),
                    expected_sha256=rel.get("expectedSha256"),
                    token=token,
                    asset_api_url=rel.get("assetApiUrl"),
                    progress=lambda pct, msg: self.updateProgress.emit(int(pct), str(msg)),
                )
                self.updateDownloadResult.emit(json.dumps(res))
            except Exception as exc:
                self.updateDownloadResult.emit(json.dumps({"ok": False, "error": str(exc)}))

        threading.Thread(target=worker, daemon=True).start()

    @Slot()
    def cancelUpdateDownload(self) -> None:
        self._updater.cancel()

    @Slot(str, result=str)
    def installUpdate(self, installer_path: str) -> str:
        try:
            ok = self._updater.launch_in_place_installer(installer_path)
            if ok:
                from PySide6.QtCore import QTimer
                QTimer.singleShot(350, self._window.close)
            return json.dumps({"ok": ok})
        except Exception as exc:
            return json.dumps({"ok": False, "error": str(exc)})

    @Slot(str)
    def openUrl(self, url: str) -> None:
        if url.startswith(("https://", "http://")):
            import webbrowser
            webbrowser.open(url)

    def _get_capabilities(self) -> dict[str, Any]:
        ms_word = False
        try:
            import winreg
            with winreg.OpenKey(winreg.HKEY_CLASSES_ROOT, "Word.Application"):
                ms_word = True
        except Exception:
            pass
        return {
            "offline": True,
            "ocrReady": True,
            "msWordAvailable": ms_word,
            "os": sys.platform,
        }

    # --- Native Window Chrome Actions ---
    @Slot()
    def minimizeWindow(self) -> None:
        self._window.showMinimized()

    @Slot()
    def toggleMaximizeWindow(self) -> None:
        if self._window.isMaximized():
            self._window.showNormal()
        else:
            self._window.showMaximized()

    @Slot()
    def closeWindow(self) -> None:
        self._window.close()

    @Slot(str)
    def startWindowDrag(self) -> None:
        wh = self._window.windowHandle()
        if wh is not None:
            wh.startSystemMove()

    @Slot(str, str, bool, result=str)
    def searchDocumentText(self, path: str, query: str, match_case: bool = False) -> str:
        """Return matching page numbers, snippets, and bounding boxes for left-rail document search."""
        try:
            q = (query or "").strip()
            if not q:
                return json.dumps({"total": 0, "results": []})
            import pymupdf
            p = Path(path)
            mtime = p.stat().st_mtime if p.exists() else 0.0
            doc, dlock = self._cache._get_open_doc(p, mtime)
            results: list[dict[str, Any]] = []
            q_cmp = q if match_case else q.lower()
            with dlock:
                for pno in range(len(doc)):
                    page = doc[pno]
                    txt = page.get_text("text")
                    txt_cmp = txt if match_case else txt.lower()
                    if q_cmp not in txt_cmp:
                        continue
                    idx = txt_cmp.find(q_cmp)
                    start = max(0, idx - 28)
                    end = min(len(txt), idx + len(q) + 38)
                    snippet = txt[start:end].replace("\n", " ").strip()
                    rects = page.search_for(q)
                    results.append({
                        "page": pno + 1,
                        "count": max(1, len(rects)),
                        "snippet": ("..." if start > 0 else "") + snippet + ("..." if end < len(txt) else ""),
                        "rects": [[round(r.x0, 1), round(r.y0, 1), round(r.x1, 1), round(r.y1, 1)] for r in rects[:12]],
                    })
                    if len(results) >= 120:
                        break
            return json.dumps({"total": sum(r["count"] for r in results), "results": results})
        except Exception as exc:
            return json.dumps({"error": str(exc), "total": 0, "results": []})

    @Slot(str, result=str)
    def saveTextFileAs(self, suggested_name: str) -> str:
        dest, _ = QFileDialog.getSaveFileName(
            self._window,
            "Save Document As",
            str(Path.home() / "Documents" / (suggested_name or "document.pdf")),
            "PDF Documents (*.pdf);;All Files (*.*)",
        )
        return dest or ""

    @Slot(result=str)
    def pickOutputFolder(self) -> str:
        cur = str(self._store.get_output_dir())
        chosen = QFileDialog.getExistingDirectory(self._window, "Choose Default Output Folder", cur)
        if chosen:
            self._store.update_settings({"outputDir": chosen})
        return chosen or ""

    @Slot(str, bool, result=str)
    def pickFiles(self, input_kind: str, multiple: bool) -> str:
        filters = {
            "pdf": "PDF Documents (*.pdf)",
            "pdf_or_blank": "PDF Documents (*.pdf)",
            "pdf_or_image": "PDF & Images (*.pdf *.png *.jpg *.jpeg *.webp *.bmp *.tif *.tiff)",
            "images": "Images (*.png *.jpg *.jpeg *.webp *.bmp *.tif *.tiff *.gif)",
            "word": "Word & Rich Text (*.docx *.doc *.rtf)",
            "html": "HTML Files (*.html *.htm)",
            "any": "All Files (*.*)",
        }
        flt = filters.get(input_kind, "PDF Documents (*.pdf);;All Files (*.*)")
        if multiple:
            paths, _ = QFileDialog.getOpenFileNames(self._window, "Select Files", "", flt)
        else:
            p, _ = QFileDialog.getOpenFileName(self._window, "Select File", "", flt)
            paths = [p] if p else []
        return json.dumps(paths)

    @Slot(str, str, result=str)
    def saveOutputAs(self, src_path: str, suggested_name: str) -> str:
        src = Path(src_path)
        if not src.exists():
            return ""
        ext = src.suffix.lstrip(".").upper() or "FILE"
        dest, _ = QFileDialog.getSaveFileName(
            self._window,
            "Save Output File As",
            str(Path.home() / "Downloads" / (suggested_name or src.name)),
            f"{ext} Files (*{src.suffix});;All Files (*.*)",
        )
        if dest:
            shutil.copy2(src, dest)
            return dest
        return ""

    @Slot(str)
    def openInExplorer(self, path_str: str) -> None:
        p = Path(path_str)
        if p.is_file():
            subprocess.Popen(["explorer", "/select,", str(p.resolve())])
        elif p.exists():
            subprocess.Popen(["explorer", str(p.resolve())])

    @Slot(str)
    def openExternal(self, path_str: str) -> None:
        p = Path(path_str)
        if p.exists():
            os.startfile(str(p.resolve()))

    @Slot(str, result=str)
    def inspectFiles(self, paths_json: str) -> str:
        paths = json.loads(paths_json)
        results = []
        for p in paths:
            try:
                info = inspect_pdf(p)
                info["docId"] = self._cache.register_path(p)
                results.append(info)
            except Exception as exc:
                results.append({"path": p, "name": Path(p).name, "error": str(exc)})
        return json.dumps(results)

    @Slot(str, result=str)
    def createBlankDocument(self, page_size: str = "A4") -> str:
        out = unique_path(self._store.temp_dir / "blank_document.pdf")
        create_blank_pdf(out, page_size or "A4", 1)
        info = inspect_pdf(out)
        info["docId"] = self._cache.register_path(str(out))
        return json.dumps(info)

    @Slot(str, int, int, int, result=str)
    def getPageUrl(self, path: str, page_index: int = 0, dpi: int = 120, rotation: int = 0) -> str:
        doc_id = self._cache.register_path(path)
        mtime = int(Path(path).stat().st_mtime * 1000) if Path(path).exists() else 0
        return f"prism://render/page?doc={urllib.parse.quote(doc_id)}&page={page_index}&dpi={dpi}&rot={rotation}&v={mtime}"

    @Slot(str, int, result=str)
    def getPageEditorData(self, path: str, page_index: int) -> str:
        try:
            p = Path(path)
            mtime = p.stat().st_mtime if p.exists() else 0.0
            doc, dlock = self._cache._get_open_doc(p, mtime)
            with dlock:
                data = get_page_editor_data(path, page_index, open_doc=doc)
            data["docId"] = self._cache.register_path(path)
            return json.dumps(data)
        except Exception as exc:
            return json.dumps({"error": str(exc)})

    @Slot(result=str)
    def getWindowsFonts(self) -> str:
        try:
            return json.dumps(list_windows_font_families())
        except Exception as exc:
            return json.dumps([])

    @Slot(str, int, result=str)
    def autoDetectFormFields(self, path: str, page_index: int) -> str:
        try:
            return json.dumps({"fields": auto_detect_form_fields(path, page_index)})
        except Exception as exc:
            return json.dumps({"error": str(exc), "fields": []})

    @Slot(str, str, bool, bool, result=str)
    def findReplacePreview(self, path: str, query: str, match_case: bool, whole_word: bool) -> str:
        try:
            return json.dumps(find_replace_preview(path, query, match_case, whole_word))
        except Exception as exc:
            return json.dumps({"error": str(exc), "total": 0, "matches": []})

    @Slot(str, result=str)
    def previewTables(self, path: str) -> str:
        try:
            return json.dumps({"tables": preview_pdf_tables(path)})
        except Exception as exc:
            return json.dumps({"error": str(exc), "tables": []})

    @Slot(str, result=str)
    def inspectImages(self, path: str) -> str:
        try:
            doc_id = self._cache.register_path(path)
            imgs = inspect_embedded_images(path)
            for im in imgs:
                im["thumbUrl"] = f"prism://render/embedded?doc={urllib.parse.quote(doc_id)}&xref={im['xref']}"
            return json.dumps({"images": imgs})
        except Exception as exc:
            return json.dumps({"error": str(exc), "images": []})

    @Slot(str, result=str)
    def autoDetectBookmarks(self, path: str) -> str:
        try:
            return json.dumps({"bookmarks": auto_detect_bookmarks(path)})
        except Exception as exc:
            return json.dumps({"error": str(exc), "bookmarks": []})

    @Slot(str, str, result=str)
    def previewSplitText(self, path: str, opts_json: str) -> str:
        try:
            opts = json.loads(opts_json or "{}")
            rows = preview_split_by_text(path, opts.get("rectNorm"), opts.get("regex"))
            return json.dumps({"rows": rows})
        except Exception as exc:
            return json.dumps({"error": str(exc), "rows": []})

    @Slot(str, str, result=str)
    def previewRename(self, paths_json: str, opts_json: str) -> str:
        try:
            paths = json.loads(paths_json or "[]")
            opts = json.loads(opts_json or "{}")
            return json.dumps({"rows": preview_rename_pdfs(paths, opts)})
        except Exception as exc:
            return json.dumps({"error": str(exc), "rows": []})

    # --- Saved Signatures & History ---
    @Slot(str, result=str)
    def saveSignature(self, sig_json: str) -> str:
        sig = json.loads(sig_json)
        return json.dumps(self._store.save_signature(sig))

    @Slot(str, result=str)
    def deleteSignature(self, sig_id: str) -> str:
        return json.dumps(self._store.delete_signature(sig_id))

    @Slot(result=str)
    def clearHistory(self) -> str:
        self._store.clear_history()
        return json.dumps([])

    # --- Async Tool Execution ---
    @Slot(str, str, str)
    def runTool(self, job_id: str, tool_id: str, payload_json: str) -> None:
        payload = json.loads(payload_json or "{}")

        def worker() -> None:
            def prog(pct: int, msg: str = "") -> None:
                self.jobProgress.emit(job_id, int(pct), str(msg))

            try:
                res = dispatch_tool(tool_id, payload, self._store, self._html_pdf_renderer, prog)
                outputs = res.get("outputs", [])
                for out_p in outputs:
                    self._cache.invalidate_path(out_p)
                    self._cache.register_path(out_p)

                primary_out = outputs[0] if outputs else ""
                preview_info = None
                if primary_out and Path(primary_out).suffix.lower() == ".pdf" and Path(primary_out).exists():
                    preview_info = inspect_pdf(primary_out)
                    preview_info["docId"] = self._cache.register_path(primary_out)

                if outputs:
                    self._store.add_history({
                        "toolId": tool_id,
                        "toolName": payload.get("toolName", tool_id),
                        "outputs": outputs,
                        "primaryOutput": primary_out,
                        "primaryName": Path(primary_out).name if primary_out else "",
                    })

                self.jobCompleted.emit(job_id, json.dumps({
                    "ok": True,
                    "result": res,
                    "previewInfo": preview_info,
                    "history": self._store.get_history(),
                }))
            except Exception as exc:
                self.jobCompleted.emit(job_id, json.dumps({"ok": False, "error": str(exc)}))

        threading.Thread(target=worker, daemon=True).start()
