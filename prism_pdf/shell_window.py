"""Native PySide6 Liquid Glass shell window, custom prism:// scheme, Explorer drop & Chromium PDF printer."""

from __future__ import annotations

import ctypes
import ctypes.wintypes
import json
import mimetypes
import sys
import threading
import urllib.parse
from pathlib import Path
from typing import Any

import pymupdf
from PySide6.QtCore import (
    QBuffer,
    QEvent,
    QIODevice,
    QMarginsF,
    QObject,
    Qt,
    QTimer,
    QUrl,
    Signal,
    Slot,
)
from PySide6.QtGui import QColor, QIcon, QPageLayout, QPageSize
from PySide6.QtWebChannel import QWebChannel
from PySide6.QtWebEngineCore import (
    QWebEnginePage,
    QWebEngineProfile,
    QWebEngineSettings,
    QWebEngineUrlRequestJob,
    QWebEngineUrlScheme,
    QWebEngineUrlSchemeHandler,
)
from PySide6.QtWebEngineWidgets import QWebEngineView
from PySide6.QtWidgets import QMainWindow

from . import APP_NAME
from .bridge import PrismBridge
from .engine.common import PAGE_SIZES_PT, AppDataStore, DocumentCache, open_pdf_with_password
from .engine.font_manager import extract_pdf_font_bytes, get_windows_font_bytes, get_windows_font_path
from .win_glass import DWMSBT_MAINWINDOW, apply_liquid_glass_dwm


def get_resource_root() -> Path:
    if hasattr(sys, "_MEIPASS"):
        return Path(sys._MEIPASS)
    return Path(__file__).resolve().parents[1]


def register_prism_scheme() -> None:
    scheme = QWebEngineUrlScheme(b"prism")
    scheme.setSyntax(QWebEngineUrlScheme.Syntax.Host)
    scheme.setFlags(
        QWebEngineUrlScheme.Flag.LocalAccessAllowed
        | QWebEngineUrlScheme.Flag.SecureScheme
        | QWebEngineUrlScheme.Flag.CorsEnabled
        | QWebEngineUrlScheme.Flag.FetchApiAllowed
    )
    QWebEngineUrlScheme.registerScheme(scheme)


class PrismSchemeHandler(QWebEngineUrlSchemeHandler):
    """Serves bundled web UI assets and live PyMuPDF page/image renders via prism://."""

    def __init__(self, web_dir: Path, cache: DocumentCache, parent: QObject | None = None) -> None:
        super().__init__(parent)
        self._web_dir = web_dir.resolve()
        self._cache = cache

    def requestStarted(self, job: QWebEngineUrlRequestJob) -> None:
        url = job.requestUrl()
        host = url.host()
        path = url.path().lstrip("/")
        query = urllib.parse.parse_qs(url.query())

        try:
            if host == "app":
                rel = path or "index.html"
                target = (self._web_dir / rel).resolve()
                if not target.is_relative_to(self._web_dir) or not target.is_file():
                    job.fail(QWebEngineUrlRequestJob.Error.UrlNotFound)
                    return
                data = target.read_bytes()
                mime, _ = mimetypes.guess_type(str(target))
                if target.suffix == ".js":
                    mime = "application/javascript; charset=utf-8"
                elif target.suffix == ".css":
                    mime = "text/css; charset=utf-8"
                elif target.suffix == ".html":
                    mime = "text/html; charset=utf-8"
                self._reply(job, (mime or "application/octet-stream").encode("ascii"), data)
                return

            if host == "render":
                doc_id = (query.get("doc") or [""])[0]
                doc_path = self._cache.resolve_id(doc_id)
                if not doc_path or not Path(doc_path).exists():
                    job.fail(QWebEngineUrlRequestJob.Error.UrlNotFound)
                    return

                if path == "page":
                    pg = int((query.get("page") or ["0"])[0])
                    dpi = int((query.get("dpi") or ["120"])[0])
                    rot = int((query.get("rot") or ["0"])[0])
                    seq = int((query.get("seq") or ["0"])[0])
                    if self._cache.is_render_cancelled(doc_id, seq):
                        job.fail(QWebEngineUrlRequestJob.Error.RequestAborted)
                        return
                    png_bytes = self._cache.render_page_png(doc_path, pg, dpi, rot)
                    self._reply(job, b"image/png", png_bytes)
                    return

                if path == "embedded":
                    xref = int((query.get("xref") or ["0"])[0])
                    doc = open_pdf_with_password(doc_path)
                    try:
                        info = doc.extract_image(xref)
                        if not info:
                            job.fail(QWebEngineUrlRequestJob.Error.UrlNotFound)
                            return
                        ext = info.get("ext", "png")
                        mime = f"image/{'jpeg' if ext in {'jpg', 'jpeg'} else ext}".encode("ascii")
                        self._reply(job, mime, info["image"])
                        return
                    finally:
                        doc.close()

                if path == "font":
                    xref = int((query.get("xref") or ["0"])[0])
                    res = extract_pdf_font_bytes(doc_path, xref)
                    if not res:
                        job.fail(QWebEngineUrlRequestJob.Error.UrlNotFound)
                        return
                    data, mime = res
                    self._reply(job, mime.encode("ascii"), data)
                    return

            if host == "fonts" and path == "win":
                file_name = (query.get("file") or [""])[0]
                family = (query.get("family") or [""])[0]
                bold = (query.get("bold") or ["0"])[0] == "1"
                italic = (query.get("italic") or ["0"])[0] == "1"
                data = get_windows_font_bytes(file_name) if file_name else None
                if not data and family:
                    fp = get_windows_font_path(family, bold, italic)
                    if fp and Path(fp).exists():
                        data = Path(fp).read_bytes()
                        file_name = Path(fp).name
                if not data:
                    job.fail(QWebEngineUrlRequestJob.Error.UrlNotFound)
                    return
                mime = "font/otf" if file_name.lower().endswith(".otf") else "font/ttf"
                self._reply(job, mime.encode("ascii"), data)
                return

            job.fail(QWebEngineUrlRequestJob.Error.UrlNotFound)
        except Exception:
            job.fail(QWebEngineUrlRequestJob.Error.RequestFailed)

    @staticmethod
    def _reply(job: QWebEngineUrlRequestJob, mime: bytes, data: bytes) -> None:
        buf = QBuffer(job)
        buf.setData(data)
        buf.open(QIODevice.OpenModeFlag.ReadOnly)
        job.reply(mime, buf)


class HtmlPdfPrinter(QObject):
    """Thread-safe Chromium QWebEnginePage PDF printer invoked from worker threads."""

    _requestPrint = Signal(str, str, str, object, object)

    def __init__(self, parent: QObject | None = None) -> None:
        super().__init__(parent)
        self._requestPrint.connect(self._do_print, Qt.ConnectionType.QueuedConnection)
        self._active_pages: list[QWebEnginePage] = []

    def render_sync(self, source_value: str, out_path: Path, options: dict[str, Any]) -> None:
        done = threading.Event()
        err_box: list[str] = []
        self._requestPrint.emit(source_value, str(out_path), json.dumps(options), done, err_box)
        if not done.wait(timeout=45.0):
            raise TimeoutError("HTML to PDF rendering timed out.")
        if err_box:
            raise RuntimeError(err_box[0])

    @Slot(str, str, str, object, object)
    def _do_print(self, source_val: str, out_path: str, opts_json: str, done: threading.Event, err_box: list[str]) -> None:
        opts = json.loads(opts_json or "{}")
        page = QWebEnginePage(QWebEngineProfile.defaultProfile(), self)
        self._active_pages.append(page)

        size_map = {
            "A3": QPageSize.PageSizeId.A3,
            "A4": QPageSize.PageSizeId.A4,
            "A5": QPageSize.PageSizeId.A5,
            "Letter": QPageSize.PageSizeId.Letter,
            "Legal": QPageSize.PageSizeId.Legal,
            "Tabloid": QPageSize.PageSizeId.Tabloid,
        }
        psize = QPageSize(size_map.get(opts.get("pageSize", "A4"), QPageSize.PageSizeId.A4))
        orient = (
            QPageLayout.Orientation.Landscape
            if opts.get("orientation") == "landscape"
            else QPageLayout.Orientation.Portrait
        )
        m_mm = {"none": 0.0, "minimal": 6.0, "normal": 14.0}.get(opts.get("margin", "normal"), 14.0)
        layout = QPageLayout(psize, orient, QMarginsF(m_mm, m_mm, m_mm, m_mm), QPageLayout.Unit.Millimeter)

        page.settings().setAttribute(
            QWebEngineSettings.WebAttribute.PrintElementBackgrounds,
            bool(opts.get("printBackground", True)),
        )

        def cleanup() -> None:
            if page in self._active_pages:
                self._active_pages.remove(page)
            page.deleteLater()

        def on_pdf_done(_path: str, ok: bool) -> None:
            if not ok:
                err_box.append("Chromium failed to generate PDF.")
            done.set()
            QTimer.singleShot(50, cleanup)

        def on_loaded(ok: bool) -> None:
            if not ok and opts.get("isUrl"):
                err_box.append("Failed to load target web URL.")
                done.set()
                QTimer.singleShot(50, cleanup)
                return
            page.pdfPrintingFinished.connect(on_pdf_done)
            page.printToPdf(out_path, layout)

        page.loadFinished.connect(on_loaded)
        if opts.get("isUrl"):
            url_str = source_val.strip()
            if url_str.lower().startswith("file://") or "://" in url_str and not url_str.lower().startswith(("http://", "https://")):
                err_box.append("Only http:// and https:// URLs are supported for web-to-PDF conversion.")
                done.set()
                QTimer.singleShot(50, cleanup)
                return
            if not url_str.lower().startswith(("http://", "https://")):
                url_str = "https://" + url_str
            page.load(QUrl(url_str))
        else:
            page.setHtml(source_val or "<html><body></body></html>", QUrl("prism://app/"))


class NativeFileDropFilter(QObject):
    """Intercepts Windows Explorer file drops onto WebEngine so full local file paths reach JS."""

    def __init__(self, bridge: PrismBridge, parent: QObject | None = None) -> None:
        super().__init__(parent)
        self._bridge = bridge

    def eventFilter(self, watched: QObject, event: QEvent) -> bool:
        etype = event.type()
        if etype in {QEvent.Type.DragEnter, QEvent.Type.DragMove}:
            md = event.mimeData()
            if md and md.hasUrls():
                local_paths = [u.toLocalFile() for u in md.urls() if u.isLocalFile()]
                if local_paths:
                    event.acceptProposedAction()
                    return True
        elif etype == QEvent.Type.Drop:
            md = event.mimeData()
            if md and md.hasUrls():
                local_paths = [u.toLocalFile() for u in md.urls() if u.isLocalFile()]
                if local_paths:
                    event.acceptProposedAction()
                    self._bridge.filesDropped.emit(json.dumps(local_paths))
                    return True
        return super().eventFilter(watched, event)


class PrismMainWindow(QMainWindow):
    """Frameless native Windows 11 Liquid Glass host window."""

    def __init__(self, initial_files: list[str] | None = None) -> None:
        super().__init__()
        self._initial_files = initial_files or []
        self._store = AppDataStore()
        self._cache = DocumentCache()
        self._root = get_resource_root()
        self._force_close = False
        self._guard_close = False

        self.setWindowTitle(APP_NAME)
        self.setWindowFlags(Qt.WindowType.Window | Qt.WindowType.FramelessWindowHint)
        self.resize(1440, 900)
        self.setMinimumSize(800, 600)
        self.setContentsMargins(0, 0, 0, 0)

        icon_path = self._root / "assets" / "icons" / "prism_pdf.ico"
        if icon_path.exists():
            self.setWindowIcon(QIcon(str(icon_path)))

        web_dir = self._root / "prism_pdf" / "web"
        profile = QWebEngineProfile.defaultProfile()
        self._scheme_handler = PrismSchemeHandler(web_dir, self._cache, profile)
        profile.installUrlSchemeHandler(b"prism", self._scheme_handler)

        dark = self._is_dark_theme()
        self._view = QWebEngineView(self)
        # Solid theme-matched surface gives razor-sharp subpixel font rendering in Chromium
        self._view.page().setBackgroundColor(QColor("#101216" if dark else "#f4f6f8"))
        self._view.setContextMenuPolicy(Qt.ContextMenuPolicy.NoContextMenu)

        self._printer = HtmlPdfPrinter(self)
        self._bridge = PrismBridge(
            self,
            self._cache,
            self._store,
            self._printer.render_sync,
            self._apply_theme_dwm,
        )
        self._channel = QWebChannel(self._view.page())
        self._channel.registerObject("prismBridge", self._bridge)
        self._view.page().setWebChannel(self._channel)

        self._drop_filter = NativeFileDropFilter(self._bridge, self)
        self._view.installEventFilter(self._drop_filter)
        self._view.loadFinished.connect(self._on_loaded)

        self.setCentralWidget(self._view)
        self._view.load(QUrl("prism://app/index.html"))

    def _is_dark_theme(self) -> bool:
        s = self._store.get_settings()
        return s.get("theme", "light") in {"dark", "high-contrast"}

    def showEvent(self, event) -> None:
        super().showEvent(event)
        self._apply_theme_dwm(self._is_dark_theme())
        if self._view.focusProxy():
            self._view.focusProxy().installEventFilter(self._drop_filter)

    def changeEvent(self, event) -> None:
        etype = event.type()
        if etype == QEvent.Type.WindowStateChange:
            self._bridge.windowStateChanged.emit(self.isMaximized())
        elif etype == QEvent.Type.ActivationChange:
            self._bridge.windowActiveChanged.emit(self.isActiveWindow())
        super().changeEvent(event)

    def force_close(self) -> None:
        self._force_close = True
        self.close()

    def closeEvent(self, event) -> None:
        if not self._force_close and self._guard_close:
            event.ignore()
            self._bridge.closeRequested.emit()
            return
        self._cache.close_all()
        super().closeEvent(event)

    def nativeEvent(self, eventType, message):
        if sys.platform == "win32" and eventType == b"windows_generic_MSG" and not self.isMaximized():
            try:
                msg = ctypes.wintypes.MSG.from_address(int(message))
                if msg.message == 0x0084:  # WM_NCHITTEST
                    x = ctypes.c_short(msg.lParam & 0xFFFF).value
                    y = ctypes.c_short((msg.lParam >> 16) & 0xFFFF).value
                    rect = ctypes.wintypes.RECT()
                    ctypes.windll.user32.GetWindowRect(int(self.winId()), ctypes.byref(rect))
                    b = 7
                    left = x < rect.left + b
                    right = x >= rect.right - b
                    top = y < rect.top + b
                    bottom = y >= rect.bottom - b
                    if top and left:
                        return True, 13
                    if top and right:
                        return True, 14
                    if bottom and left:
                        return True, 16
                    if bottom and right:
                        return True, 17
                    if left:
                        return True, 10
                    if right:
                        return True, 11
                    if top:
                        return True, 12
                    if bottom:
                        return True, 15
            except Exception:
                pass
        return super().nativeEvent(eventType, message)

    def _apply_theme_dwm(self, dark: bool) -> None:
        self._view.page().setBackgroundColor(QColor("#101216" if dark else "#f4f6f8"))
        apply_liquid_glass_dwm(int(self.winId()), dark=dark, backdrop_type=DWMSBT_MAINWINDOW)

    def _on_loaded(self, ok: bool) -> None:
        if ok and self._view.focusProxy():
            self._view.focusProxy().installEventFilter(self._drop_filter)
        if ok and self._initial_files:
            QTimer.singleShot(300, lambda: self._bridge.openFileRequested.emit(json.dumps(self._initial_files)))
