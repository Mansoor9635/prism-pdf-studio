"""Application entry point for PrismPDF Studio."""

from __future__ import annotations

import os
import sys
from pathlib import Path

from PySide6.QtCore import Qt
from PySide6.QtWidgets import QApplication

from . import APP_NAME, APP_ORG
from .shell_window import PrismMainWindow, register_prism_scheme


def _maybe_configure_webengine() -> None:
    # Ensure crisp HiDPI scaling on Windows 11 displays
    os.environ.setdefault("QT_ENABLE_HIGHDPI_SCALING", "1")
    # If running inside a restricted job/sandbox where nested Chromium sandbox fails, allow clean fallback
    if os.environ.get("PRISM_NO_SANDBOX") == "1":
        os.environ.setdefault("QTWEBENGINE_DISABLE_SANDBOX", "1")


def main(argv: list[str] | None = None) -> int:
    _maybe_configure_webengine()
    register_prism_scheme()

    args = list(argv if argv is not None else sys.argv[1:])
    initial_files = [str(Path(a).resolve()) for a in args if a and not a.startswith("-") and Path(a).exists()]

    QApplication.setHighDpiScaleFactorRoundingPolicy(Qt.HighDpiScaleFactorRoundingPolicy.PassThrough)
    app = QApplication(sys.argv)
    app.setApplicationName(APP_NAME)
    app.setOrganizationName(APP_ORG)

    win = PrismMainWindow(initial_files=initial_files)
    win.show()
    return app.exec()


if __name__ == "__main__":
    raise SystemExit(main())
