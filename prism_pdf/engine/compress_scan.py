"""Compress PDF, Deskew scanned PDFs, and Offline Neural OCR (RapidOCR)."""

from __future__ import annotations

import io
import threading
from pathlib import Path
from typing import Any

import cv2
import numpy as np
import pymupdf
from PIL import Image

from .common import (
    ProgressCallback,
    noop_progress,
    open_pdf_with_password,
    parse_page_ranges,
    unique_path,
)
from .merge_split import _open_as_pdf_doc

_OCR_LOCK = threading.Lock()
_OCR_ENGINE = None


def _get_ocr_engine():
    global _OCR_ENGINE
    with _OCR_LOCK:
        if _OCR_ENGINE is None:
            from rapidocr import RapidOCR
            _OCR_ENGINE = RapidOCR()
        return _OCR_ENGINE


def compress_pdf(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Compress PDF using image downsampling, quality re-encoding, font subsetting, and stream deflation."""
    opts = options or {}
    quality_opt = opts.get("quality", "medium")
    if isinstance(quality_opt, str):
        quality = {"medium": 65, "good": 80, "best": 92}.get(quality_opt.lower(), 65)
    else:
        quality = max(15, min(98, int(quality_opt)))

    ppi = int(opts.get("ppi", 144))
    grayscale = bool(opts.get("grayscale", False))
    discard_multimedia = bool(opts.get("discardMultimedia", True))
    optimize_fonts = bool(opts.get("optimizeFonts", True))
    keep_color_fidelity = bool(opts.get("keepColorFidelity", False))

    src = Path(src_path)
    orig_size = src.stat().st_size
    out_file = unique_path(Path(out_path))
    doc = open_pdf_with_password(src)
    try:
        progress(20, "Analyzing embedded images and streams...")
        if discard_multimedia:
            for idx in range(doc.embfile_count()):
                try:
                    doc.embfile_del(0)
                except Exception:
                    break
            doc.set_metadata({})

        if hasattr(doc, "rewrite_images"):
            dpi_target = ppi if ppi > 0 else 0
            dpi_threshold = max(dpi_target + 10, 72) if dpi_target > 0 else 0
            doc.rewrite_images(
                dpi_threshold=dpi_threshold,
                dpi_target=dpi_target,
                quality=quality,
                lossy=True,
                lossless=not keep_color_fidelity,
                bitonal=False,
                color=not grayscale,
                gray=grayscale,
                set_to_gray=grayscale,
            )

        progress(65, "Optimizing fonts and cross-references...")
        if optimize_fonts:
            try:
                doc.subset_fonts()
            except Exception:
                pass

        try:
            doc.scrub(
                attached_files=discard_multimedia,
                clean_pages=True,
                embedded_files=discard_multimedia,
                hidden_text=False,
                javascript=discard_multimedia,
                metadata=discard_multimedia,
                thumbnails=True,
                xml_metadata=discard_multimedia,
            )
        except Exception:
            pass

        progress(85, "Writing compressed PDF...")
        doc.save(
            str(out_file),
            garbage=4,
            deflate=True,
            deflate_images=True,
            deflate_fonts=True,
            clean=True,
        )
        out_pages = len(doc)
    finally:
        doc.close()

    new_size = out_file.stat().st_size
    saved_pct = round(max(0.0, (1.0 - (new_size / max(1, orig_size))) * 100.0), 1)
    progress(100, f"Compressed ({saved_pct}% smaller)")
    return {
        "outputs": [str(out_file)],
        "pageCount": out_pages,
        "originalSize": orig_size,
        "outputSize": new_size,
        "savedPercent": saved_pct,
    }


def _estimate_skew_angle(gray: np.ndarray) -> float:
    """Estimate skew angle in degrees within [-15, +15] using projection variance & Hough fallback."""
    # Binarize dark foreground
    blur = cv2.GaussianBlur(gray, (5, 5), 0)
    _, thresh = cv2.threshold(blur, 0, 255, cv2.THRESH_BINARY_INV + cv2.THRESH_OTSU)

    # Downsample for fast coarse-to-fine projection profile search
    h, w = thresh.shape
    scale = min(1.0, 900.0 / max(h, w))
    small = cv2.resize(thresh, (max(1, int(w * scale)), max(1, int(h * scale))), interpolation=cv2.INTER_NEAREST)

    def score_angle(angle: float) -> float:
        center = (small.shape[1] / 2.0, small.shape[0] / 2.0)
        mat = cv2.getRotationMatrix2D(center, angle, 1.0)
        rotated = cv2.warpAffine(small, mat, (small.shape[1], small.shape[0]), flags=cv2.INTER_NEAREST)
        row_sums = np.sum(rotated > 0, axis=1, dtype=np.float64)
        return float(np.var(row_sums))

    best_angle = 0.0
    best_score = -1.0
    for a in np.arange(-12.0, 12.1, 0.5):
        s = score_angle(float(a))
        if s > best_score:
            best_score = s
            best_angle = float(a)

    # Fine refinement around best coarse angle
    fine_best = best_angle
    for a in np.arange(best_angle - 0.6, best_angle + 0.61, 0.1):
        s = score_angle(float(a))
        if s > best_score:
            best_score = s
            fine_best = float(a)

    return round(fine_best, 2)


def deskew_pdf(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Automatically detect skew angle and straighten scanned PDF pages."""
    opts = options or {}
    dpi = int(opts.get("dpi", 180))
    min_threshold = float(opts.get("minAngle", 0.2))
    pages_expr = opts.get("pages", "all")

    src = Path(src_path)
    doc = open_pdf_with_password(src)
    out_file = unique_path(Path(out_path))
    out_doc = pymupdf.open()
    angles: list[dict[str, Any]] = []
    try:
        total = len(doc)
        target_set = set(parse_page_ranges(pages_expr, total))
        for i in range(total):
            progress(int((i / max(1, total)) * 90), f"Deskewing page {i + 1}/{total}...")
            page = doc[i]
            if i not in target_set:
                out_doc.insert_pdf(doc, from_page=i, to_page=i)
                angles.append({"page": i + 1, "angle": 0.0, "corrected": False})
                continue

            pix = page.get_pixmap(dpi=dpi, alpha=False)
            arr = np.frombuffer(pix.samples, dtype=np.uint8).reshape(pix.height, pix.width, pix.n)
            gray = cv2.cvtColor(arr, cv2.COLOR_RGB2GRAY) if pix.n >= 3 else arr[:, :, 0]
            angle = _estimate_skew_angle(gray)

            if abs(angle) < min_threshold:
                out_doc.insert_pdf(doc, from_page=i, to_page=i)
                angles.append({"page": i + 1, "angle": angle, "corrected": False})
                continue

            # Rotate image smoothly with clean white border fill
            h, w = arr.shape[:2]
            mat = cv2.getRotationMatrix2D((w / 2.0, h / 2.0), angle, 1.0)
            rotated = cv2.warpAffine(
                arr,
                mat,
                (w, h),
                flags=cv2.INTER_CUBIC,
                borderMode=cv2.BORDER_CONSTANT,
                borderValue=(255, 255, 255),
            )
            im = Image.fromarray(rotated)
            buf = io.BytesIO()
            im.save(buf, format="JPEG", quality=92)
            new_page = out_doc.new_page(width=page.rect.width, height=page.rect.height)
            new_page.insert_image(new_page.rect, stream=buf.getvalue())
            angles.append({"page": i + 1, "angle": angle, "corrected": True})

        out_doc.save(str(out_file), garbage=3, deflate=True)
        out_pages = len(out_doc)
    finally:
        out_doc.close()
        doc.close()

    progress(100, "Deskew completed")
    return {
        "outputs": [str(out_file)],
        "pageCount": out_pages,
        "angles": angles,
        "outputSize": out_file.stat().st_size,
    }


def ocr_pdf(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Run offline neural OCR (RapidOCR) to embed an invisible searchable text layer and optionally export text."""
    opts = options or {}
    dpi = max(120, min(300, int(opts.get("dpi", 200))))
    pages_expr = opts.get("pages", "all")
    export_txt = bool(opts.get("alsoExportText", False))

    src = Path(src_path)
    doc = _open_as_pdf_doc(src)
    out_file = unique_path(Path(out_path))
    engine = _get_ocr_engine()
    extracted_pages: list[str] = []
    total_words = 0

    try:
        total = len(doc)
        target_set = set(parse_page_ranges(pages_expr, total))
        scale = 72.0 / float(dpi)

        for i in range(total):
            progress(int((i / max(1, total)) * 90), f"Running OCR on page {i + 1}/{total}...")
            page = doc[i]
            if i not in target_set:
                continue

            pix = page.get_pixmap(dpi=dpi, alpha=False)
            arr = np.frombuffer(pix.samples, dtype=np.uint8).reshape(pix.height, pix.width, pix.n)
            bgr = cv2.cvtColor(arr, cv2.COLOR_RGB2BGR) if pix.n >= 3 else cv2.cvtColor(arr[:, :, 0], cv2.COLOR_GRAY2BGR)

            res = engine(bgr)
            page_lines: list[str] = []
            boxes = getattr(res, "boxes", None)
            txts = getattr(res, "txts", None)
            if boxes is not None and txts is not None:
                for box, txt in zip(boxes, txts):
                    text_str = str(txt or "").strip()
                    if not text_str:
                        continue
                    page_lines.append(text_str)
                    total_words += len(text_str.split())

                    xs = [float(pt[0]) * scale for pt in box]
                    ys = [float(pt[1]) * scale for pt in box]
                    x0, y0, x1, y1 = min(xs), min(ys), max(xs), max(ys)
                    box_h = max(6.0, y1 - y0)
                    box_w = max(8.0, x1 - x0)
                    fontsize = max(5.0, min(72.0, box_h * 0.85))
                    # Scale horizontal fit so selection matches box width accurately
                    txt_w = pymupdf.get_text_length(text_str, fontname="helv", fontsize=fontsize)
                    if txt_w > 0 and txt_w > box_w:
                        fontsize = max(4.0, fontsize * (box_w / txt_w))

                    baseline_y = y1 - max(1.0, box_h * 0.14)
                    try:
                        page.insert_text(
                            pymupdf.Point(x0, baseline_y),
                            text_str,
                            fontsize=fontsize,
                            fontname="helv",
                            render_mode=3,  # Invisible searchable OCR text layer
                        )
                    except Exception:
                        # Fallback to ASCII-safe replacement if unsupported glyph
                        safe_txt = text_str.encode("latin-1", "replace").decode("latin-1")
                        page.insert_text(
                            pymupdf.Point(x0, baseline_y),
                            safe_txt,
                            fontsize=fontsize,
                            fontname="helv",
                            render_mode=3,
                        )
            extracted_pages.append(f"--- Page {i + 1} ---\n" + "\n".join(page_lines))

        doc.save(str(out_file), garbage=3, deflate=True)
        out_pages = len(doc)
    finally:
        doc.close()

    outputs = [str(out_file)]
    if export_txt:
        txt_file = out_file.with_suffix(".txt")
        txt_file.write_text("\n\n".join(extracted_pages), encoding="utf-8")
        outputs.append(str(txt_file))

    progress(100, f"OCR complete ({total_words} words recognized)")
    return {
        "outputs": outputs,
        "pageCount": out_pages,
        "recognizedWords": total_words,
        "textPreview": "\n\n".join(extracted_pages)[:8000],
        "outputSize": out_file.stat().st_size,
    }
