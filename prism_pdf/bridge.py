"""QWebChannel Python <-> JavaScript bridge (lazy imports, async cancellable search/jobs, print)."""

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

from PySide6.QtCore import QObject, QTimer, Signal, Slot
from PySide6.QtWidgets import QFileDialog

from . import APP_VERSION, DEFAULT_GITHUB_REPO
from .catalog import (
    CATEGORIES,
    DEFAULT_QUICK_TOOL_IDS,
    HUB_CATEGORIES,
    QUICK_LABEL_OVERRIDES,
    QUICK_SUBTITLE_OVERRIDES,
    TOOL_FORMAT_TAGS,
    TOOL_SYNONYMS,
    TOOLS,
    hub_category_for,
)
from .engine.common import AppDataStore, DocumentCache, create_blank_pdf, inspect_pdf, safe_filename, unique_path
from .theme_engine import ACCENT_PRESETS, get_windows_accent_color


def _search_page_rects(page, query: str, match_case: bool) -> list[Any]:
    rects = page.search_for(query)
    if not match_case:
        return rects
    filtered = []
    for r in rects:
        try:
            clip_txt = page.get_text("text", clip=r)
            if query in clip_txt:
                filtered.append(r)
        except Exception:
            filtered.append(r)
    return filtered


class PrismBridge(QObject):
    """Bridge exposed to window.prismBridge inside the WebEngine UI."""

    jobProgress = Signal(str, int, str)
    jobCompleted = Signal(str, str)
    filesDropped = Signal(str)
    openFileRequested = Signal(str)
    windowStateChanged = Signal(bool)
    windowActiveChanged = Signal(bool)
    updateProgress = Signal(int, str)
    updateCheckResult = Signal(str)
    updateDownloadResult = Signal(str)
    searchProgress = Signal(str, int)
    searchResult = Signal(str, str)
    closeRequested = Signal()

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
        self._updater = None
        self._job_cancels: dict[str, threading.Event] = {}
        self._search_cancel: threading.Event | None = None
        self._active_search_id = ""
        self._lock = threading.Lock()

    def _get_updater(self):
        if self._updater is None:
            from .updater import UpdateManager
            self._updater = UpdateManager(self._store.base_dir / "Updates")
        return self._updater

    @Slot(result=str)
    def getBootstrapData(self) -> str:
        settings = self._store.get_settings()
        enriched_tools = [
            {
                **t,
                "hubCategory": hub_category_for(t["id"]),
                "quickLabel": QUICK_LABEL_OVERRIDES.get(t["id"], t["name"]),
                "quickSubtitle": QUICK_SUBTITLE_OVERRIDES.get(t["id"], t["subtitle"]),
                "formatTag": TOOL_FORMAT_TAGS.get(t["id"], ""),
                "synonyms": TOOL_SYNONYMS.get(t["id"], []),
            }
            for t in TOOLS
        ]
        return json.dumps({
            "version": APP_VERSION,
            "defaultRepo": DEFAULT_GITHUB_REPO,
            "categories": CATEGORIES,
            "hubCategories": HUB_CATEGORIES,
            "defaultQuickToolIds": DEFAULT_QUICK_TOOL_IDS,
            "accentPresets": ACCENT_PRESETS,
            "windowsAccentHex": get_windows_accent_color(),
            "tools": enriched_tools,
            "settings": settings,
            "recents": self._store.get_recents(),
            "history": self._store.get_history(),
            "signatures": self._store.get_signatures(),
            "capabilities": self._get_capabilities(),
        })

    @Slot(result=str)
    def getSystemAccentColor(self) -> str:
        return get_windows_accent_color() or ""

    @Slot(str)
    def setTheme(self, theme: str) -> None:
        norm = "dark" if theme in {"dark", "obsidian", "high-contrast"} else "light"
        self._store.update_settings({"theme": theme if theme in {"light", "dark", "high-contrast"} else norm})
        self._theme_applier(norm == "dark")

    @Slot(result=str)
    def resetAppearance(self) -> str:
        return json.dumps(self._store.reset_appearance())

    @Slot(str, str, result=str)
    def recordRecent(self, info_json: str, action_label: str = "Opened") -> str:
        info = json.loads(info_json or "{}")
        return json.dumps(self._store.record_recent(info, action_label=action_label))

    @Slot(str, result=str)
    def removeRecent(self, path: str) -> str:
        return json.dumps(self._store.remove_recent(path))

    @Slot(result=str)
    def clearRecents(self) -> str:
        return json.dumps(self._store.clear_recents())

    @Slot(str, result=str)
    def togglePinRecent(self, path: str) -> str:
        return json.dumps(self._store.toggle_pin_recent(path))

    @Slot(float, str, result=str)
    def removeHistoryEntry(self, timestamp: float, primary_output: str) -> str:
        return json.dumps(self._store.remove_history_entry(timestamp, primary_output))

    @Slot(result=str)
    def clearAllStoredData(self) -> str:
        self._store.clear_history()
        self._store.clear_recents()
        self._store.clear_recent_searches()
        return json.dumps({"ok": True})

    @Slot(str, str, result=str)
    def renameDocumentFile(self, path: str, new_name: str) -> str:
        try:
            src = Path(path)
            if not src.exists():
                return json.dumps({"ok": False, "error": "File not found at that location."})
            cleaned = safe_filename((new_name or "").strip(), src.stem)
            if src.suffix and not cleaned.lower().endswith(src.suffix.lower()):
                cleaned += src.suffix
            dst = src.with_name(cleaned)
            if dst.resolve() == src.resolve():
                return json.dumps({"ok": True, "path": str(src), "name": src.name, "recents": self._store.get_recents(), "history": self._store.get_history()})
            if dst.exists():
                return json.dumps({"ok": False, "error": f"A file named \"{cleaned}\" already exists in that folder."})
            self._cache.release_doc(str(src))
            src.rename(dst)
            self._cache.register_path(str(dst))
            recents = self._store.rename_recent_path(str(src), str(dst), dst.name)
            return json.dumps({"ok": True, "path": str(dst), "name": dst.name, "recents": recents, "history": self._store.get_history()})
        except Exception as exc:
            return json.dumps({"ok": False, "error": f"Could not rename file: {exc}"})

    @Slot(result=str)
    def getAccessibleFiles(self) -> str:
        """Return deduplicated accessible local documents from recents, history, and Outputs/."""
        seen: set[str] = set()
        docs: list[dict[str, Any]] = []

        def add_doc(raw_path: str, name: str = "", page_count: int = 0, last_ts: float = 0.0, source: str = "") -> None:
            if not raw_path:
                return
            p = Path(raw_path)
            if not p.is_file():
                return
            norm = os.path.normcase(os.path.normpath(str(p)))
            if norm in seen:
                return
            seen.add(norm)
            try:
                st = p.stat()
                size_b = st.st_size
                mtime = st.st_mtime
            except OSError:
                return
            docs.append({
                "path": str(p),
                "name": name or p.name,
                "kind": p.suffix.lstrip(".").lower() or "pdf",
                "pageCount": int(page_count or 0),
                "sizeBytes": int(size_b),
                "lastOpenedAt": float(last_ts or mtime),
                "source": source,
            })

        for r in self._store.get_recents():
            add_doc(r.get("path", ""), r.get("name", ""), r.get("pageCount", 0), r.get("lastOpenedAt", 0.0), r.get("lastAction", "Recent"))
        for h in self._store.get_history():
            add_doc(h.get("primaryOutput", ""), h.get("primaryName", ""), 0, h.get("timestamp", 0.0), h.get("toolName", "Output"))
        try:
            out_dir = self._store.get_output_dir()
            if out_dir.exists():
                for child in sorted(out_dir.iterdir(), key=lambda c: c.stat().st_mtime, reverse=True)[:50]:
                    if child.is_file() and child.suffix.lower() in {".pdf", ".docx", ".xlsx", ".pptx", ".png", ".jpg", ".txt", ".csv"}:
                        add_doc(str(child), child.name, 0, child.stat().st_mtime, "Output")
        except OSError:
            pass
        return json.dumps(docs)

    @Slot(str, result=str)
    def recordRecentSearch(self, query: str) -> str:
        return json.dumps(self._store.record_recent_search(query))

    @Slot(result=str)
    def clearRecentSearches(self) -> str:
        return json.dumps(self._store.clear_recent_searches())

    @Slot(str, result=str)
    def toggleFavoriteTool(self, tool_id: str) -> str:
        return json.dumps(self._store.toggle_favorite_tool(tool_id))

    @Slot(str, result=str)
    def setPinnedQuickTools(self, ids_json: str) -> str:
        ids = json.loads(ids_json or "[]")
        return json.dumps(self._store.set_pinned_quick_tools(ids))

    @Slot(str, result=str)
    def updateSettings(self, patch_json: str) -> str:
        patch = json.loads(patch_json or "{}")
        if "githubRepo" in patch:
            from .updater import normalize_repo_slug
            raw = str(patch["githubRepo"] or "").strip()
            patch["githubRepo"] = normalize_repo_slug(raw) if raw else ""
        updated = self._store.update_settings(patch)
        return json.dumps(updated)

    @Slot(str)
    def releaseDocument(self, path: str) -> None:
        if path:
            self._cache.release_doc(path)

    @Slot(str, int)
    def cancelStaleRenders(self, doc_id: str, min_seq: int) -> None:
        if doc_id:
            self._cache.cancel_stale_renders(doc_id, int(min_seq))

    @Slot(bool)
    def setCloseGuard(self, enabled: bool) -> None:
        if hasattr(self._window, "_guard_close"):
            self._window._guard_close = bool(enabled)

    @Slot()
    def confirmCloseWindow(self) -> None:
        if hasattr(self._window, "force_close"):
            self._window.force_close()
        else:
            self._window.close()

    # --- GitHub Releases Updater (lazy-imported) ---
    @Slot(str)
    def checkForUpdates(self, repo_override: str = "") -> None:
        def worker() -> None:
            from .updater import check_for_updates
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
                res = self._get_updater().download_installer(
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
        if self._updater is not None:
            self._updater.cancel()

    @Slot(str, result=str)
    def installUpdate(self, installer_path: str) -> str:
        try:
            ok = self._get_updater().launch_in_place_installer(installer_path)
            if ok:
                QTimer.singleShot(350, self.confirmCloseWindow)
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

    @Slot()
    def startWindowDrag(self) -> None:
        if sys.platform == "win32":
            try:
                import ctypes
                import ctypes.wintypes
                user32 = ctypes.windll.user32
                hwnd = int(self._window.winId())
                pt = ctypes.wintypes.POINT()
                user32.GetCursorPos(ctypes.byref(pt))
                lparam = ((pt.y & 0xFFFF) << 16) | (pt.x & 0xFFFF)
                user32.ReleaseCapture()
                # WM_NCLBUTTONDOWN (0x00A1) + HTCAPTION (2): native Win32 drag, Snap Assist & drag-to-unmaximize
                user32.PostMessageW(hwnd, 0x00A1, 2, lparam)
                return
            except Exception:
                pass
        wh = self._window.windowHandle()
        if wh is not None:
            wh.startSystemMove()

    # --- Off-Thread Cancellable Document Search ---
    @Slot()
    def cancelSearch(self) -> None:
        with self._lock:
            if self._search_cancel is not None:
                self._search_cancel.set()

    @Slot(str, str, str, bool)
    def startSearchDocument(self, search_id: str, path: str, query: str, match_case: bool = False) -> None:
        with self._lock:
            if self._search_cancel is not None:
                self._search_cancel.set()
            cancel = threading.Event()
            self._search_cancel = cancel
            self._active_search_id = search_id

        def worker() -> None:
            try:
                q = (query or "").strip()
                if not q:
                    self.searchResult.emit(search_id, json.dumps({"ok": True, "total": 0, "results": []}))
                    return
                p = Path(path)
                mtime = p.stat().st_mtime if p.exists() else 0.0
                doc, dlock = self._cache._get_open_doc(p, mtime)
                results: list[dict[str, Any]] = []
                q_cmp = q if match_case else q.lower()
                with dlock:
                    total_pages = len(doc)
                    for pno in range(total_pages):
                        if cancel.is_set():
                            return
                        if pno % 25 == 0 and total_pages > 25:
                            self.searchProgress.emit(search_id, int((pno / total_pages) * 100))
                        page = doc[pno]
                        txt = page.get_text("text")
                        txt_cmp = txt if match_case else txt.lower()
                        if q_cmp not in txt_cmp:
                            continue
                        idx = txt_cmp.find(q_cmp)
                        start = max(0, idx - 28)
                        end = min(len(txt), idx + len(q) + 38)
                        snippet = txt[start:end].replace("\n", " ").strip()
                        rects = _search_page_rects(page, q, match_case)
                        if match_case and not rects:
                            continue
                        results.append({
                            "page": pno + 1,
                            "count": max(1, len(rects)),
                            "snippet": ("..." if start > 0 else "") + snippet + ("..." if end < len(txt) else ""),
                            "rects": [[round(r.x0, 1), round(r.y0, 1), round(r.x1, 1), round(r.y1, 1)] for r in rects[:16]],
                        })
                        if len(results) >= 200:
                            break
                if cancel.is_set():
                    return
                self.searchResult.emit(search_id, json.dumps({
                    "ok": True,
                    "total": sum(r["count"] for r in results),
                    "results": results,
                }))
            except Exception as exc:
                if not cancel.is_set():
                    self.searchResult.emit(search_id, json.dumps({"ok": False, "error": str(exc), "total": 0, "results": []}))

        threading.Thread(target=worker, daemon=True).start()

    @Slot(str, str, bool, result=str)
    def searchDocumentText(self, path: str, query: str, match_case: bool = False) -> str:
        """Kept for compatibility; UI uses startSearchDocument for off-thread search."""
        try:
            q = (query or "").strip()
            if not q:
                return json.dumps({"total": 0, "results": []})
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
                    rects = _search_page_rects(page, q, match_case)
                    if match_case and not rects:
                        continue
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
    def getDocumentAnnotations(self, path: str) -> str:
        """Extract all existing annotations/comments across a PDF for the Comments panel."""
        try:
            p = Path(path)
            if not p.exists():
                return json.dumps({"annotations": []})
            mtime = p.stat().st_mtime
            doc, dlock = self._cache._get_open_doc(p, mtime)
            items: list[dict[str, Any]] = []
            with dlock:
                for pno in range(min(len(doc), 500)):
                    page = doc[pno]
                    for annot in page.annots() or []:
                        info = annot.info or {}
                        atype = annot.type[1] if annot.type and len(annot.type) > 1 else "Note"
                        r = annot.rect
                        items.append({
                            "page": pno + 1,
                            "type": atype,
                            "author": info.get("title") or "",
                            "content": (info.get("content") or "").strip(),
                            "rect": [round(r.x0, 1), round(r.y0, 1), round(r.x1, 1), round(r.y1, 1)],
                        })
                        if len(items) >= 300:
                            break
                    if len(items) >= 300:
                        break
            return json.dumps({"annotations": items})
        except Exception as exc:
            return json.dumps({"error": str(exc), "annotations": []})

    # --- Native Windows Print Dialog (Ctrl+P) ---
    @Slot(str, result=str)
    def printDocument(self, path: str) -> str:
        p = Path(path)
        if not p.exists() or p.suffix.lower() != ".pdf":
            return json.dumps({"ok": False, "error": "Save the document as a PDF before printing."})
        try:
            from PySide6.QtGui import QImage, QPainter
            from PySide6.QtPrintSupport import QPrintDialog, QPrinter
            from PySide6.QtWidgets import QDialog

            printer = QPrinter(QPrinter.PrinterMode.HighResolution)
            dlg = QPrintDialog(printer, self._window)
            dlg.setWindowTitle(f"Print — {p.name}")
            if dlg.exec() != QDialog.DialogCode.Accepted:
                return json.dumps({"ok": True, "cancelled": True})

            import pymupdf
            doc = pymupdf.open(str(p))
            try:
                if doc.needs_pass:
                    return json.dumps({"ok": False, "error": "This PDF is password-protected. Unlock it before printing."})
                painter = QPainter(printer)
                dpi = max(150, min(300, printer.resolution()))
                total = len(doc)
                from_p = max(1, printer.fromPage() or 1)
                to_p = min(total, printer.toPage() or total)
                if to_p < from_p:
                    from_p, to_p = 1, total
                first = True
                for pno in range(from_p - 1, to_p):
                    if not first:
                        printer.newPage()
                    first = False
                    page = doc[pno]
                    pix = page.get_pixmap(matrix=pymupdf.Matrix(dpi / 72.0, dpi / 72.0), alpha=False)
                    img = QImage(pix.samples, pix.width, pix.height, pix.stride, QImage.Format.Format_RGB888).copy()
                    target = painter.viewport()
                    scaled = img.size().scaled(target.size(), 1)  # Qt.KeepAspectRatio == 1
                    x = (target.width() - scaled.width()) // 2
                    y = (target.height() - scaled.height()) // 2
                    painter.drawImage(x, y, img.scaled(scaled))
                painter.end()
            finally:
                doc.close()
            return json.dumps({"ok": True})
        except Exception as exc:
            return json.dumps({"ok": False, "error": f"Could not print: {exc}"})

    @Slot(str, result=str)
    def saveTextFileAs(self, suggested_name: str) -> str:
        dest, _ = QFileDialog.getSaveFileName(
            self._window,
            "Save PDF As",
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

    @Slot(str, result=str)
    def readImageAsDataUrl(self, path_str: str) -> str:
        """Safely encode a user-picked local image as a data URL (avoids cross-scheme file:/// tainting)."""
        import base64
        import mimetypes
        p = Path(path_str or "")
        allowed = {".png", ".jpg", ".jpeg", ".webp", ".bmp", ".gif", ".tif", ".tiff"}
        if not p.is_file() or p.suffix.lower() not in allowed:
            return json.dumps({"ok": False, "error": "Unsupported or missing image file."})
        try:
            if p.stat().st_size > 20 * 1024 * 1024:
                return json.dumps({"ok": False, "error": "Image exceeds the 20 MB inline limit."})
            raw = p.read_bytes()
            mime, _ = mimetypes.guess_type(str(p))
            b64 = base64.b64encode(raw).decode("ascii")
            return json.dumps({"ok": True, "dataUrl": f"data:{mime or 'image/png'};base64,{b64}"})
        except Exception as exc:
            return json.dumps({"ok": False, "error": str(exc)})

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

    @Slot(str, int, int, int, int, result=str)
    def getPageUrlSeq(self, path: str, page_index: int = 0, dpi: int = 120, rotation: int = 0, seq: int = 0) -> str:
        doc_id = self._cache.register_path(path)
        mtime = int(Path(path).stat().st_mtime * 1000) if Path(path).exists() else 0
        return f"prism://render/page?doc={urllib.parse.quote(doc_id)}&page={page_index}&dpi={dpi}&rot={rotation}&v={mtime}&seq={seq}"

    @Slot(str, int, str, int, result=str)
    def extractSelectedText(self, path: str, page_index: int, rects_json: str, rotation: int = 0) -> str:
        """Extract exact reading-order text (with table tabs & paragraph breaks) from visual PDF rects."""
        try:
            from .engine.editor_engine import extract_text_in_rects
            rects = json.loads(rects_json or "[]")
            p = Path(path)
            mtime = p.stat().st_mtime if p.exists() else 0.0
            doc, dlock = self._cache._get_open_doc(p, mtime)
            with dlock:
                txt = extract_text_in_rects(path, page_index, rects, rotation=int(rotation or 0), open_doc=doc)
            return json.dumps({"ok": True, "text": txt})
        except Exception as exc:
            return json.dumps({"ok": False, "text": "", "error": str(exc)})

    @Slot(str, int, result=str)
    def extractPageText(self, path: str, page_index: int) -> str:
        """Extract full page text cleanly in reading order for 'Copy page text'."""
        try:
            from .engine.editor_engine import extract_page_text_clean
            p = Path(path)
            mtime = p.stat().st_mtime if p.exists() else 0.0
            doc, dlock = self._cache._get_open_doc(p, mtime)
            with dlock:
                txt = extract_page_text_clean(path, page_index, open_doc=doc)
            return json.dumps({"ok": True, "text": txt})
        except Exception as exc:
            return json.dumps({"ok": False, "text": "", "error": str(exc)})

    @Slot(str, result=bool)
    def copyToClipboard(self, text: str) -> bool:
        """Write text directly to the native Windows clipboard (reliable fallback for WebEngine)."""
        try:
            from PySide6.QtWidgets import QApplication
            app = QApplication.instance()
            if app is not None and app.clipboard() is not None:
                app.clipboard().setText(text or "")
                return True
        except Exception:
            pass
        return False

    @Slot(str, int, result=str)
    def getPageEditorData(self, path: str, page_index: int) -> str:
        try:
            from .engine.editor_engine import get_page_editor_data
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
            from .engine.font_manager import list_windows_font_families
            return json.dumps(list_windows_font_families())
        except Exception:
            return json.dumps([])

    @Slot(str, int, result=str)
    def autoDetectFormFields(self, path: str, page_index: int) -> str:
        try:
            from .engine.editor_engine import auto_detect_form_fields
            return json.dumps({"fields": auto_detect_form_fields(path, page_index)})
        except Exception as exc:
            return json.dumps({"error": str(exc), "fields": []})

    @Slot(str, str, bool, bool, result=str)
    def findReplacePreview(self, path: str, query: str, match_case: bool, whole_word: bool) -> str:
        try:
            from .engine.editor_engine import find_replace_preview
            return json.dumps(find_replace_preview(path, query, match_case, whole_word))
        except Exception as exc:
            return json.dumps({"error": str(exc), "total": 0, "matches": []})

    @Slot(str, result=str)
    def previewTables(self, path: str) -> str:
        try:
            from .engine.convert_from import preview_pdf_tables
            return json.dumps({"tables": preview_pdf_tables(path)})
        except Exception as exc:
            return json.dumps({"error": str(exc), "tables": []})

    @Slot(str, result=str)
    def inspectImages(self, path: str) -> str:
        try:
            from .engine.page_tools import inspect_embedded_images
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
            from .engine.page_tools import auto_detect_bookmarks
            return json.dumps({"bookmarks": auto_detect_bookmarks(path)})
        except Exception as exc:
            return json.dumps({"error": str(exc), "bookmarks": []})

    @Slot(str, str, result=str)
    def previewSplitText(self, path: str, opts_json: str) -> str:
        try:
            from .engine.merge_split import preview_split_by_text
            opts = json.loads(opts_json or "{}")
            rows = preview_split_by_text(path, opts.get("rectNorm"), opts.get("regex"))
            return json.dumps({"rows": rows})
        except Exception as exc:
            return json.dumps({"error": str(exc), "rows": []})

    @Slot(str, str, result=str)
    def previewRename(self, paths_json: str, opts_json: str) -> str:
        try:
            from .engine.page_tools import preview_rename_pdfs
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

    # --- Async Cancellable Tool Execution ---
    @Slot(str)
    def cancelJob(self, job_id: str) -> None:
        with self._lock:
            ev = self._job_cancels.get(job_id)
            if ev is not None:
                ev.set()

    @Slot(str, str, str)
    def runTool(self, job_id: str, tool_id: str, payload_json: str) -> None:
        payload = json.loads(payload_json or "{}")
        cancel_ev = threading.Event()
        with self._lock:
            self._job_cancels[job_id] = cancel_ev

        def worker() -> None:
            def prog(pct: int, msg: str = "") -> None:
                self.jobProgress.emit(job_id, int(pct), str(msg))

            try:
                from .engine.dispatcher import dispatch_tool
                res = dispatch_tool(tool_id, payload, self._store, self._html_pdf_renderer, prog, cancel_event=cancel_ev)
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
                    if primary_out and Path(primary_out).exists():
                        self._store.record_recent(
                            preview_info or {"path": primary_out, "name": Path(primary_out).name},
                            action_label=payload.get("toolName", tool_id),
                        )

                self.jobCompleted.emit(job_id, json.dumps({
                    "ok": True,
                    "result": res,
                    "previewInfo": preview_info,
                    "history": self._store.get_history(),
                    "recents": self._store.get_recents(),
                }))
            except Exception as exc:
                self.jobCompleted.emit(job_id, json.dumps({"ok": False, "error": str(exc)}))
            finally:
                with self._lock:
                    self._job_cancels.pop(job_id, None)

        threading.Thread(target=worker, daemon=True).start()
