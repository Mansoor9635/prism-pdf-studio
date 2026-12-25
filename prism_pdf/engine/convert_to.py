"""Convert to PDF: JPG/Images to PDF, Word (.docx/.doc/.rtf) to PDF."""

from __future__ import annotations

import html
import io
from pathlib import Path
from typing import Any, Callable

import mammoth
import pymupdf
from PIL import Image, ImageOps

from .common import PAGE_SIZES_PT, ProgressCallback, noop_progress, unique_path


def images_to_pdf(
    image_paths: list[str | Path] | list[dict[str, Any]],
    out_dir_or_file: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Convert JPG, PNG, BMP, TIFF, WebP & GIF images to a combined PDF or separate PDFs."""
    opts = options or {}
    page_size_name = opts.get("pageSize", "fit")  # fit | A4 | Letter | Legal | A3
    orientation = opts.get("orientation", "auto")  # auto | portrait | landscape
    margin_name = opts.get("margin", "none")  # none | small | large
    separate = bool(opts.get("separateFiles", False))

    margin_pt = {"none": 0.0, "small": 24.0, "large": 56.0}.get(margin_name, float(opts.get("marginPt", 0.0)))

    items: list[dict[str, Any]] = []
    for it in image_paths:
        if isinstance(it, (str, Path)):
            items.append({"path": str(it), "rotation": 0})
        else:
            items.append({"path": str(it["path"]), "rotation": int(it.get("rotation", 0))})

    if not items:
        raise ValueError("Please select at least one image.")

    def add_image_frames_to_doc(doc: pymupdf.Document, img_path: Path, rotation: int) -> None:
        with Image.open(img_path) as im:
            im = ImageOps.exif_transpose(im)
            frames = getattr(im, "n_frames", 1)
            for f_idx in range(frames):
                if frames > 1:
                    im.seek(f_idx)
                frame = im.convert("RGB")
                if rotation:
                    frame = frame.rotate(-rotation, expand=True)

                buf = io.BytesIO()
                frame.save(buf, format="JPEG", quality=93)
                img_bytes = buf.getvalue()

                iw, ih = frame.size
                if page_size_name == "fit" or page_size_name not in PAGE_SIZES_PT:
                    pw = iw * 72.0 / 96.0 + margin_pt * 2
                    ph = ih * 72.0 / 96.0 + margin_pt * 2
                else:
                    pw, ph = PAGE_SIZES_PT[page_size_name]
                    if orientation == "landscape" or (orientation == "auto" and iw > ih):
                        pw, ph = max(pw, ph), min(pw, ph)
                    else:
                        pw, ph = min(pw, ph), max(pw, ph)

                page = doc.new_page(width=pw, height=ph)
                avail_w = max(10.0, pw - margin_pt * 2)
                avail_h = max(10.0, ph - margin_pt * 2)
                scale = min(avail_w / iw, avail_h / ih)
                dw, dh = iw * scale, ih * scale
                x0 = (pw - dw) / 2.0
                y0 = (ph - dh) / 2.0
                page.insert_image(pymupdf.Rect(x0, y0, x0 + dw, y0 + dh), stream=img_bytes)

    outputs: list[Path] = []
    target = Path(out_dir_or_file)
    if separate:
        target.mkdir(parents=True, exist_ok=True)
        for idx, it in enumerate(items):
            p = Path(it["path"])
            progress(int((idx / len(items)) * 90), f"Converting {p.name}...")
            out_file = unique_path(target / f"{p.stem}.pdf")
            doc = pymupdf.open()
            add_image_frames_to_doc(doc, p, it["rotation"])
            doc.save(str(out_file), garbage=3, deflate=True)
            doc.close()
            outputs.append(out_file)
    else:
        out_file = unique_path(target if target.suffix.lower() == ".pdf" else (target / "images_combined.pdf"))
        doc = pymupdf.open()
        try:
            for idx, it in enumerate(items):
                p = Path(it["path"])
                progress(int((idx / len(items)) * 90), f"Adding {p.name}...")
                add_image_frames_to_doc(doc, p, it["rotation"])
            doc.save(str(out_file), garbage=3, deflate=True)
        finally:
            doc.close()
        outputs.append(out_file)

    progress(100, f"Created {len(outputs)} PDF(s) from images")
    return {"outputs": [str(p) for p in outputs]}


def _try_ms_word_com_to_pdf(src_path: Path, out_file: Path) -> bool:
    """Attempt native Microsoft Word COM conversion when MS Word is installed on Windows."""
    try:
        import comtypes
        import comtypes.client

        comtypes.CoInitialize()
        word = None
        doc = None
        try:
            word = comtypes.client.CreateObject("Word.Application")
            word.Visible = False
            word.DisplayAlerts = 0
            doc = word.Documents.Open(str(src_path.resolve()), ReadOnly=True)
            # wdFormatPDF = 17
            doc.SaveAs(str(out_file.resolve()), FileFormat=17)
            return out_file.exists() and out_file.stat().st_size > 0
        finally:
            if doc is not None:
                try:
                    doc.Close(False)
                except Exception:
                    pass
            if word is not None:
                try:
                    word.Quit()
                except Exception:
                    pass
            comtypes.CoUninitialize()
    except Exception:
        return False


def docx_to_styled_html(src_path: Path) -> str:
    """Convert .docx to clean print-ready HTML via mammoth (or plain text fallback for .rtf)."""
    ext = src_path.suffix.lower()
    if ext == ".docx":
        with src_path.open("rb") as f:
            res = mammoth.convert_to_html(f)
            body_html = res.value
    else:
        raw = src_path.read_text(encoding="utf-8", errors="replace")
        body_html = "<pre style='white-space:pre-wrap;font-family:Segoe UI,sans-serif'>" + html.escape(raw) + "</pre>"

    return f"""<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8">
<style>
  @page {{ size: A4; margin: 18mm 18mm 18mm 18mm; }}
  body {{ font-family: 'Segoe UI', Calibri, Arial, sans-serif; color: #111827; line-height: 1.5; font-size: 11pt; }}
  h1, h2, h3, h4 {{ color: #0f172a; margin-top: 1.1em; margin-bottom: 0.4em; }}
  table {{ border-collapse: collapse; width: 100%; margin: 12px 0; }}
  th, td {{ border: 1px solid #cbd5e1; padding: 6px 8px; text-align: left; vertical-align: top; }}
  img {{ max-width: 100%; height: auto; }}
</style>
</head>
<body>{body_html}</body>
</html>"""


def word_to_pdf(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    html_pdf_renderer: Callable[[str, Path, dict[str, Any]], None] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Convert .docx / .doc / .rtf to PDF via MS Word COM when available, else mammoth + Chromium."""
    opts = options or {}
    prefer_office = opts.get("preferOffice", True)
    src = Path(src_path)
    out_file = unique_path(Path(out_path))

    if prefer_office:
        progress(25, f"Converting {src.name} via Microsoft Word...")
        if _try_ms_word_com_to_pdf(src, out_file):
            progress(100, "Converted via Microsoft Word")
            return {"outputs": [str(out_file)], "engine": "ms_word_com", "outputSize": out_file.stat().st_size}

    if html_pdf_renderer is None:
        raise RuntimeError("HTML-to-PDF fallback renderer not available.")

    progress(45, f"Rendering {src.name} with offline document renderer...")
    html_str = docx_to_styled_html(src)
    html_pdf_renderer(html_str, out_file, {"pageSize": "A4", "printBackground": True})
    progress(100, "Converted Word document to PDF")
    return {"outputs": [str(out_file)], "engine": "chromium_mammoth", "outputSize": out_file.stat().st_size}
