"""Shared utilities, page range parsing, document cache, inspection & app data store."""

from __future__ import annotations

import json
import os
import re
import threading
import time
import zipfile
from collections import OrderedDict
from pathlib import Path
from typing import Any, Callable

import pymupdf

ProgressCallback = Callable[[int, str], None]

PAGE_SIZES_PT: dict[str, tuple[float, float]] = {
    "A3": (841.89, 1190.55),
    "A4": (595.28, 841.89),
    "A5": (419.53, 595.28),
    "Letter": (612.0, 792.0),
    "Legal": (612.0, 1008.0),
    "Tabloid": (792.0, 1224.0),
}

INVALID_WIN_CHARS = re.compile(r'[<>:"/\\|?*\x00-\x1f]')


def noop_progress(_pct: int, _msg: str = "") -> None:
    return


def safe_filename(name: str, fallback: str = "document") -> str:
    cleaned = INVALID_WIN_CHARS.sub("_", name or "").strip().strip(".")
    return cleaned or fallback


def unique_path(target: Path) -> Path:
    target.parent.mkdir(parents=True, exist_ok=True)
    if not target.exists():
        return target
    stem = target.stem
    suffix = target.suffix
    idx = 1
    while True:
        cand = target.with_name(f"{stem}_{idx}{suffix}")
        if not cand.exists():
            return cand
        idx += 1


def hex_to_rgb01(color: str | tuple | list | None, default=(0.0, 0.0, 0.0)) -> tuple[float, float, float]:
    if not color:
        return default
    if isinstance(color, (tuple, list)) and len(color) >= 3:
        vals = [float(v) for v in color[:3]]
        if max(vals) > 1.0:
            vals = [v / 255.0 for v in vals]
        return (vals[0], vals[1], vals[2])
    s = str(color).strip().lstrip("#")
    if len(s) == 3:
        s = "".join(c * 2 for c in s)
    if len(s) >= 6:
        try:
            r = int(s[0:2], 16) / 255.0
            g = int(s[2:4], 16) / 255.0
            b = int(s[4:6], 16) / 255.0
            return (r, g, b)
        except ValueError:
            return default
    return default


def int_color_to_hex(color_int: int) -> str:
    r = (color_int >> 16) & 0xFF
    g = (color_int >> 8) & 0xFF
    b = color_int & 0xFF
    return f"#{r:02x}{g:02x}{b:02x}"


def parse_page_ranges(
    expr: str | None,
    total_pages: int,
    preserve_order: bool = False,
) -> list[int]:
    """Parse 1-based range strings like 'all', 'odd', 'even', '1-4, 8, 12-' into 0-based indices."""
    if total_pages <= 0:
        return []
    raw = (expr or "all").strip().lower()
    if not raw or raw == "all":
        return list(range(total_pages))
    if raw == "odd":
        return [i for i in range(total_pages) if (i + 1) % 2 == 1]
    if raw == "even":
        return [i for i in range(total_pages) if (i + 1) % 2 == 0]

    result: list[int] = []
    seen: set[int] = set()
    for token in raw.split(","):
        part = token.strip()
        if not part:
            continue
        if part == "odd":
            indices = [i for i in range(total_pages) if (i + 1) % 2 == 1]
        elif part == "even":
            indices = [i for i in range(total_pages) if (i + 1) % 2 == 0]
        elif "-" in part:
            a, b = part.split("-", 1)
            a, b = a.strip(), b.strip()
            start = 1 if not a else int(a)
            end = total_pages if (not b or b == "last") else int(b)
            start = max(1, min(total_pages, start))
            end = max(1, min(total_pages, end))
            step = 1 if start <= end else -1
            indices = [p - 1 for p in range(start, end + step, step)]
        else:
            p = total_pages if part == "last" else int(part)
            if 1 <= p <= total_pages:
                indices = [p - 1]
            else:
                indices = []
        for idx in indices:
            if preserve_order or idx not in seen:
                result.append(idx)
                seen.add(idx)
    return result


def to_roman(num: int) -> str:
    val = [1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1]
    sym = ["m", "cm", "d", "cd", "c", "xc", "l", "xl", "x", "ix", "v", "iv", "i"]
    out = []
    n = max(1, int(num))
    for v, s in zip(val, sym):
        while n >= v:
            out.append(s)
            n -= v
    return "".join(out)


def format_output_pattern(
    pattern: str,
    basename: str,
    index: int,
    current_page: int = 1,
    total_pages: int = 1,
    bookmark: str = "",
) -> str:
    tpl = (pattern or "[BASENAME]-[CURRENTPAGE]").strip()
    out = (
        tpl.replace("[BASENAME]", basename)
        .replace("[CURRENTPAGE]", str(current_page))
        .replace("[INDEX]", str(index))
        .replace("[TOTAL]", str(total_pages))
        .replace("[BOOKMARK_TITLE]", safe_filename(bookmark, f"part_{index}"))
    )
    out = safe_filename(out, f"{basename}_{index}")
    if not out.lower().endswith(".pdf"):
        out += ".pdf"
    return out


def make_zip(paths: list[Path], zip_path: Path) -> Path:
    zip_path.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(zip_path, "w", compression=zipfile.ZIP_DEFLATED) as zf:
        for p in paths:
            if p.exists():
                zf.write(p, arcname=p.name)
    return zip_path


def create_blank_pdf(out_path: str | Path, page_size: str = "A4", page_count: int = 1) -> Path:
    out = Path(out_path)
    out.parent.mkdir(parents=True, exist_ok=True)
    w, h = PAGE_SIZES_PT.get(page_size, PAGE_SIZES_PT["A4"])
    doc = pymupdf.open()
    for _ in range(max(1, page_count)):
        doc.new_page(width=w, height=h)
    doc.save(str(out))
    doc.close()
    return out


def open_pdf_with_password(path: str | Path, password: str | None = None) -> pymupdf.Document:
    doc = pymupdf.open(str(path))
    if doc.needs_pass:
        if password is not None and doc.authenticate(password):
            return doc
        if doc.authenticate(""):
            return doc
        raise ValueError("PDF is password-protected. Please supply the correct password.")
    return doc


def inspect_pdf(path: str | Path, password: str | None = None) -> dict[str, Any]:
    p = Path(path)
    if not p.exists():
        raise FileNotFoundError(f"File not found: {path}")

    size_bytes = p.stat().st_size
    ext = p.suffix.lower()
    if ext in {".png", ".jpg", ".jpeg", ".webp", ".bmp", ".tif", ".tiff", ".gif"}:
        from PIL import Image
        with Image.open(p) as im:
            w, h = im.size
            frames = getattr(im, "n_frames", 1)
        return {
            "path": str(p),
            "name": p.name,
            "kind": "image",
            "sizeBytes": size_bytes,
            "pageCount": frames,
            "encrypted": False,
            "needsPassword": False,
            "metadata": {},
            "bookmarks": [],
            "pageSizes": [{"width": w, "height": h}],
            "annotationsCount": 0,
            "formFieldsCount": 0,
            "imageCount": frames,
        }

    if ext != ".pdf":
        return {
            "path": str(p),
            "name": p.name,
            "kind": ext.lstrip(".") or "file",
            "sizeBytes": size_bytes,
            "pageCount": 1,
            "encrypted": False,
            "needsPassword": False,
            "metadata": {},
            "bookmarks": [],
            "pageSizes": [],
            "annotationsCount": 0,
            "formFieldsCount": 0,
            "imageCount": 0,
        }

    doc = pymupdf.open(str(p))
    try:
        needs_pass = bool(doc.needs_pass)
        encrypted = bool(doc.is_encrypted)
        if needs_pass:
            authed = bool(doc.authenticate(password or ""))
            if not authed:
                return {
                    "path": str(p),
                    "name": p.name,
                    "kind": "pdf",
                    "sizeBytes": size_bytes,
                    "pageCount": 0,
                    "encrypted": True,
                    "needsPassword": True,
                    "metadata": {},
                    "bookmarks": [],
                    "pageSizes": [],
                    "annotationsCount": 0,
                    "formFieldsCount": 0,
                    "imageCount": 0,
                }

        toc = doc.get_toc(simple=True) or []
        bookmarks = [{"level": int(lvl), "title": str(title), "page": int(pg)} for lvl, title, pg in toc]
        page_sizes = []
        annot_count = 0
        widget_count = 0
        image_xrefs: set[int] = set()
        annot_types: dict[str, int] = {}

        for i in range(len(doc)):
            page = doc[i]
            rect = page.rect
            if i < 200:
                page_sizes.append({"width": round(rect.width, 2), "height": round(rect.height, 2), "rotation": page.rotation})
            for annot in page.annots() or []:
                annot_count += 1
                t_name = (annot.type[1] if annot.type and len(annot.type) > 1 else "Other")
                annot_types[t_name] = annot_types.get(t_name, 0) + 1
            for _w in page.widgets() or []:
                widget_count += 1
            if i < 100:
                for img in page.get_images(full=False):
                    image_xrefs.add(img[0])

        meta = doc.metadata or {}
        return {
            "path": str(p),
            "name": p.name,
            "kind": "pdf",
            "sizeBytes": size_bytes,
            "pageCount": len(doc),
            "encrypted": encrypted,
            "needsPassword": False,
            "metadata": {k: (v or "") for k, v in meta.items()},
            "bookmarks": bookmarks,
            "pageSizes": page_sizes,
            "annotationsCount": annot_count,
            "annotationTypes": annot_types,
            "formFieldsCount": widget_count,
            "imageCount": len(image_xrefs),
        }
    finally:
        doc.close()


class DocumentCache:
    """Thread-safe cache with bounded open PDF handles and byte-budgeted LRU page renders."""

    def __init__(self, max_items: int = 200, max_bytes: int = 64 * 1024 * 1024, max_open_docs: int = 6) -> None:
        self._lock = threading.RLock()
        self._cache: OrderedDict[tuple, bytes] = OrderedDict()
        self._cache_bytes = 0
        self._max_items = max_items
        self._max_bytes = max_bytes
        self._max_open_docs = max_open_docs
        self._open_docs: OrderedDict[str, tuple[float, pymupdf.Document, threading.Lock]] = OrderedDict()
        self._docs: dict[str, str] = {}
        self._rev: dict[str, str] = {}
        self._min_render_seq: dict[str, int] = {}

    def cancel_stale_renders(self, doc_id: str, min_seq: int) -> None:
        with self._lock:
            prev = self._min_render_seq.get(doc_id, 0)
            if min_seq > prev:
                self._min_render_seq[doc_id] = min_seq

    def is_render_cancelled(self, doc_id: str, seq: int) -> bool:
        if seq <= 0:
            return False
        with self._lock:
            return seq < self._min_render_seq.get(doc_id, 0)

    def register_path(self, path: str) -> str:
        norm = str(Path(path).resolve())
        with self._lock:
            if norm in self._rev:
                return self._rev[norm]
            doc_id = f"d{len(self._docs) + 1}_{abs(hash(norm)) & 0xFFFF:04x}"
            self._docs[doc_id] = norm
            self._rev[norm] = doc_id
            return doc_id

    def resolve_id(self, doc_id: str) -> str | None:
        with self._lock:
            return self._docs.get(doc_id)

    def _evict_open_handle_locked(self, norm: str) -> None:
        entry = self._open_docs.pop(norm, None)
        if entry is not None:
            _mtime, doc, dlock = entry
            with dlock:
                try:
                    doc.close()
                except Exception:
                    pass

    def _get_open_doc(self, path: Path, mtime: float) -> tuple[pymupdf.Document, threading.Lock]:
        norm = str(path.resolve())
        with self._lock:
            entry = self._open_docs.get(norm)
            if entry is not None:
                cached_mtime, doc, dlock = entry
                if cached_mtime == mtime and not doc.is_closed:
                    self._open_docs.move_to_end(norm)
                    return doc, dlock
                self._evict_open_handle_locked(norm)

            doc = open_pdf_with_password(path)
            dlock = threading.Lock()
            self._open_docs[norm] = (mtime, doc, dlock)
            while len(self._open_docs) > self._max_open_docs:
                oldest_key, _ = self._open_docs.popitem(last=False)
                _m, old_doc, old_lock = _
                with old_lock:
                    try:
                        old_doc.close()
                    except Exception:
                        pass
            return doc, dlock

    def invalidate_path(self, path: str) -> None:
        norm = str(Path(path).resolve())
        with self._lock:
            self._evict_open_handle_locked(norm)
            keys = [k for k in self._cache if k[0] == norm]
            for k in keys:
                removed = self._cache.pop(k, None)
                if removed is not None:
                    self._cache_bytes -= len(removed)

    def release_doc(self, path: str) -> None:
        """Explicitly release cached bitmaps and open PyMuPDF handle for a closed document."""
        self.invalidate_path(path)

    def close_all(self) -> None:
        with self._lock:
            for norm in list(self._open_docs.keys()):
                self._evict_open_handle_locked(norm)
            self._cache.clear()
            self._cache_bytes = 0

    def render_page_png(
        self,
        path: str,
        page_index: int = 0,
        dpi: int = 130,
        rotation: int = 0,
    ) -> bytes:
        p = Path(path)
        norm = str(p.resolve())
        mtime = p.stat().st_mtime if p.exists() else 0.0
        dpi = max(36, min(300, int(dpi)))
        rotation = int(rotation) % 360
        key = (norm, mtime, int(page_index), dpi, rotation)
        with self._lock:
            if key in self._cache:
                self._cache.move_to_end(key)
                return self._cache[key]

        ext = p.suffix.lower()
        if ext in {".png", ".jpg", ".jpeg", ".webp", ".bmp", ".tif", ".tiff", ".gif"}:
            import io
            from PIL import Image, ImageOps
            with Image.open(p) as im:
                im = ImageOps.exif_transpose(im)
                if getattr(im, "n_frames", 1) > 1 and page_index < im.n_frames:
                    im.seek(page_index)
                im = im.convert("RGBA")
                if rotation:
                    im = im.rotate(-rotation, expand=True)
                max_dim = max(120, int(dpi * 6.5))
                im.thumbnail((max_dim, max_dim), Image.Resampling.LANCZOS)
                buf = io.BytesIO()
                im.save(buf, format="PNG")
                data = buf.getvalue()
        else:
            doc, dlock = self._get_open_doc(p, mtime)
            with dlock:
                idx = max(0, min(len(doc) - 1, int(page_index)))
                page = doc[idx]
                mat = pymupdf.Matrix(dpi / 72.0, dpi / 72.0)
                if rotation:
                    mat = mat * pymupdf.Matrix(rotation)
                pix = page.get_pixmap(matrix=mat, alpha=False)
                data = pix.tobytes("png")

        with self._lock:
            prev = self._cache.pop(key, None)
            if prev is not None:
                self._cache_bytes -= len(prev)
            self._cache[key] = data
            self._cache_bytes += len(data)
            while len(self._cache) > self._max_items or self._cache_bytes > self._max_bytes:
                if not self._cache:
                    break
                _ok, evicted = self._cache.popitem(last=False)
                self._cache_bytes -= len(evicted)
        return data


class AppDataStore:
    """Manages local app state (outputs folder, recent history, saved signatures, preferences)."""

    def __init__(self) -> None:
        import tempfile
        override = os.environ.get("PRISM_DATA_DIR")
        local_app = Path(override) if override else (Path(os.environ.get("LOCALAPPDATA", Path.home() / "AppData" / "Local")) / "PrismPDF Studio")
        try:
            local_app.mkdir(parents=True, exist_ok=True)
            probe = local_app / ".write_probe"
            probe.write_text("ok", encoding="utf-8")
            probe.unlink(missing_ok=True)
            self.base_dir = local_app
        except OSError:
            self.base_dir = Path(tempfile.gettempdir()) / "PrismPDF Studio"
            self.base_dir.mkdir(parents=True, exist_ok=True)
        self.outputs_dir = self.base_dir / "Outputs"
        self.temp_dir = self.base_dir / "Temp"
        self.outputs_dir.mkdir(parents=True, exist_ok=True)
        self.temp_dir.mkdir(parents=True, exist_ok=True)
        self._history_file = self.base_dir / "history.json"
        self._recents_file = self.base_dir / "recents.json"
        self._sigs_file = self.base_dir / "signatures.json"
        self._settings_file = self.base_dir / "settings.json"
        self._lock = threading.RLock()

    def _read_json(self, path: Path, default: Any) -> Any:
        bak = path.with_suffix(path.suffix + ".bak")
        for candidate in (path, bak):
            if candidate.exists():
                try:
                    data = json.loads(candidate.read_text(encoding="utf-8"))
                    if candidate is bak:
                        # Auto-heal primary file from backup after corruption
                        try:
                            os.replace(bak, path)
                        except OSError:
                            pass
                    return data
                except Exception:
                    continue
        return default

    def _write_json(self, path: Path, data: Any) -> None:
        encoded = json.dumps(data, indent=2, ensure_ascii=False)
        tmp = path.with_suffix(path.suffix + ".tmp")
        bak = path.with_suffix(path.suffix + ".bak")
        tmp.write_text(encoded, encoding="utf-8")
        if path.exists():
            try:
                bak.write_bytes(path.read_bytes())
            except OSError:
                pass
        os.replace(tmp, path)

    def get_settings(self) -> dict[str, Any]:
        with self._lock:
            from ..catalog import DEFAULT_QUICK_TOOL_IDS
            from ..theme_engine import DEFAULT_ACCENT_HEX, DEFAULT_PRESET_ID

            defaults = {
                "theme": "dark",
                "themeMode": "dark",
                "accentSource": "preset",
                "presetAccentId": DEFAULT_PRESET_ID,
                "customAccentHex": DEFAULT_ACCENT_HEX,
                "density": "comfortable",
                "sidebarCollapsed": False,
                "toolsViewMode": "grid",
                "filesViewMode": "list",
                "startupView": "home",
                "defaultBlankSize": "A4",
                "defaultZoom": "fit-width",
                "defaultPageMode": "continuous",
                "defaultLeftPanel": True,
                "recentLimit": 6,
                "pinnedRecentPaths": [],
                "pinnedQuickToolIds": list(DEFAULT_QUICK_TOOL_IDS),
                "favoriteToolIds": [],
                "recentSearches": [],
                "outputDir": str(self.outputs_dir),
                "backdrop": "mica",
                "reducedMotion": False,
                "githubRepo": "",
                "githubToken": "",
                "autoCheckUpdates": True,
                "includePrerelease": False,
            }
            saved = self._read_json(self._settings_file, {})
            if isinstance(saved, dict):
                t = saved.get("theme")
                if t == "obsidian":
                    saved["theme"] = "dark"
                elif t == "glacier":
                    saved["theme"] = "light"
                defaults.update(saved)
            return defaults

    def update_settings(self, patch: dict[str, Any]) -> dict[str, Any]:
        with self._lock:
            cur = self.get_settings()
            cur.update(patch)
            self._write_json(self._settings_file, cur)
            return cur

    def reset_appearance(self) -> dict[str, Any]:
        from ..theme_engine import DEFAULT_ACCENT_HEX, DEFAULT_PRESET_ID
        return self.update_settings({
            "themeMode": "dark",
            "accentSource": "preset",
            "presetAccentId": DEFAULT_PRESET_ID,
            "customAccentHex": DEFAULT_ACCENT_HEX,
            "density": "comfortable",
            "sidebarCollapsed": False,
            "reducedMotion": False,
        })

    def toggle_pin_recent(self, path: str) -> list[str]:
        with self._lock:
            norm = os.path.normcase(os.path.normpath(str(path or "")))
            s = self.get_settings()
            pins = [x for x in (s.get("pinnedRecentPaths") or []) if isinstance(x, str)]
            match = [x for x in pins if os.path.normcase(os.path.normpath(x)) == norm]
            if match:
                pins = [x for x in pins if os.path.normcase(os.path.normpath(x)) != norm]
            else:
                pins.insert(0, str(path))
            pins = pins[:20]
            self.update_settings({"pinnedRecentPaths": pins})
            return pins

    def remove_history_entry(self, timestamp: float, primary_output: str) -> list[dict[str, Any]]:
        with self._lock:
            items = self.get_history()
            kept = [
                h for h in items
                if not (abs(float(h.get("timestamp") or 0) - float(timestamp)) < 0.01 and str(h.get("primaryOutput") or "") == str(primary_output))
            ]
            self._write_json(self._history_file, kept)
            return kept

    def clear_recents(self) -> list[dict[str, Any]]:
        with self._lock:
            self._write_json(self._recents_file, [])
            self.update_settings({"pinnedRecentPaths": []})
            return []

    def get_recents(self) -> list[dict[str, Any]]:
        with self._lock:
            items = self._read_json(self._recents_file, [])
            return items if isinstance(items, list) else []

    def record_recent(self, info: dict[str, Any], action_label: str = "Opened") -> list[dict[str, Any]]:
        with self._lock:
            raw_path = str(info.get("path") or "").strip()
            if not raw_path:
                return self.get_recents()
            norm = os.path.normcase(os.path.normpath(raw_path))
            items = [r for r in self.get_recents() if os.path.normcase(os.path.normpath(str(r.get("path") or ""))) != norm]
            p = Path(raw_path)
            size_bytes = info.get("sizeBytes")
            if size_bytes is None and p.exists():
                try:
                    size_bytes = p.stat().st_size
                except OSError:
                    size_bytes = 0
            entry = {
                "path": str(raw_path),
                "name": str(info.get("name") or p.name),
                "kind": str(info.get("kind") or p.suffix.lstrip(".").lower() or "pdf"),
                "pageCount": int(info.get("pageCount") or 0),
                "sizeBytes": int(size_bytes or 0),
                "lastOpenedAt": time.time(),
                "lastAction": str(action_label or "Opened"),
            }
            items.insert(0, entry)
            items = items[:40]
            self._write_json(self._recents_file, items)
            return items

    def remove_recent(self, path: str) -> list[dict[str, Any]]:
        with self._lock:
            norm = os.path.normcase(os.path.normpath(str(path or "")))
            items = [r for r in self.get_recents() if os.path.normcase(os.path.normpath(str(r.get("path") or ""))) != norm]
            self._write_json(self._recents_file, items)
            return items

    def rename_recent_path(self, old_path: str, new_path: str, new_name: str) -> list[dict[str, Any]]:
        with self._lock:
            old_norm = os.path.normcase(os.path.normpath(str(old_path or "")))
            recents = self.get_recents()
            for r in recents:
                if os.path.normcase(os.path.normpath(str(r.get("path") or ""))) == old_norm:
                    r["path"] = new_path
                    r["name"] = new_name
            self._write_json(self._recents_file, recents)

            history = self.get_history()
            changed = False
            for h in history:
                if os.path.normcase(os.path.normpath(str(h.get("primaryOutput") or ""))) == old_norm:
                    h["primaryOutput"] = new_path
                    h["primaryName"] = new_name
                    changed = True
                if isinstance(h.get("outputs"), list):
                    new_outs = []
                    for out in h["outputs"]:
                        if os.path.normcase(os.path.normpath(str(out or ""))) == old_norm:
                            new_outs.append(new_path)
                            changed = True
                        else:
                            new_outs.append(out)
                    h["outputs"] = new_outs
            if changed:
                self._write_json(self._history_file, history)
            return recents

    def record_recent_search(self, query: str) -> list[str]:
        with self._lock:
            q = (query or "").strip()
            s = self.get_settings()
            cur = [x for x in (s.get("recentSearches") or []) if isinstance(x, str)]
            if q:
                cur = [x for x in cur if x.lower() != q.lower()]
                cur.insert(0, q)
                cur = cur[:10]
                self.update_settings({"recentSearches": cur})
            return cur

    def clear_recent_searches(self) -> list[str]:
        with self._lock:
            self.update_settings({"recentSearches": []})
            return []

    def toggle_favorite_tool(self, tool_id: str) -> list[str]:
        with self._lock:
            s = self.get_settings()
            favs = [x for x in (s.get("favoriteToolIds") or []) if isinstance(x, str)]
            if tool_id in favs:
                favs = [x for x in favs if x != tool_id]
            else:
                favs.append(tool_id)
            self.update_settings({"favoriteToolIds": favs})
            return favs

    def set_pinned_quick_tools(self, tool_ids: list[str]) -> list[str]:
        with self._lock:
            from ..catalog import DEFAULT_QUICK_TOOL_IDS, TOOL_BY_ID
            cleaned: list[str] = []
            seen: set[str] = set()
            for tid in tool_ids or []:
                if tid in TOOL_BY_ID and tid not in seen:
                    cleaned.append(tid)
                    seen.add(tid)
            if not cleaned:
                cleaned = list(DEFAULT_QUICK_TOOL_IDS)
            cleaned = cleaned[:7]
            self.update_settings({"pinnedQuickToolIds": cleaned})
            return cleaned

    def get_output_dir(self) -> Path:
        d = Path(self.get_settings().get("outputDir") or self.outputs_dir)
        d.mkdir(parents=True, exist_ok=True)
        return d

    def add_history(self, entry: dict[str, Any]) -> list[dict[str, Any]]:
        with self._lock:
            items = self._read_json(self._history_file, [])
            if not isinstance(items, list):
                items = []
            entry = {**entry, "timestamp": time.time()}
            items.insert(0, entry)
            items = items[:30]
            self._write_json(self._history_file, items)
            return items

    def get_history(self) -> list[dict[str, Any]]:
        with self._lock:
            items = self._read_json(self._history_file, [])
            return items if isinstance(items, list) else []

    def clear_history(self) -> None:
        with self._lock:
            self._write_json(self._history_file, [])

    def get_signatures(self) -> list[dict[str, Any]]:
        with self._lock:
            items = self._read_json(self._sigs_file, [])
            return items if isinstance(items, list) else []

    def save_signature(self, sig: dict[str, Any]) -> list[dict[str, Any]]:
        with self._lock:
            items = self.get_signatures()
            sig_id = sig.get("id") or f"sig_{int(time.time() * 1000)}"
            sig["id"] = sig_id
            items = [s for s in items if s.get("id") != sig_id]
            items.insert(0, sig)
            items = items[:20]
            self._write_json(self._sigs_file, items)
            return items

    def delete_signature(self, sig_id: str) -> list[dict[str, Any]]:
        with self._lock:
            items = [s for s in self.get_signatures() if s.get("id") != sig_id]
            self._write_json(self._sigs_file, items)
            return items
