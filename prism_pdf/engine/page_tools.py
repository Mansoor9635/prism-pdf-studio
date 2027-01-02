"""15 Page & Utility PDF tools: Bates, Bookmarks, Crop, Metadata, Extract Images, Flip, Grayscale, Header/Footer, N-up, Page Numbers, Rename, Repair, Resize, Rotate, Remove Annotations."""

from __future__ import annotations

import datetime
import io
import re
from pathlib import Path
from typing import Any

import numpy as np
import pymupdf
from PIL import Image
from pypdf import PdfReader, PdfWriter

from .common import (
    PAGE_SIZES_PT,
    ProgressCallback,
    hex_to_rgb01,
    make_zip,
    noop_progress,
    open_pdf_with_password,
    parse_page_ranges,
    safe_filename,
    to_roman,
    unique_path,
)


def _unit_to_pt(val: float, unit: str) -> float:
    u = (unit or "pt").lower()
    if u == "mm":
        return float(val) * 72.0 / 25.4
    if u in {"in", "inch", "inches"}:
        return float(val) * 72.0
    return float(val)


def _apply_header_footer_tokens(
    tpl: str,
    page_num: int,
    total_pages: int,
    filename: str,
    bates_str: str = "",
) -> str:
    if not tpl:
        return ""
    today = datetime.date.today().isoformat()
    return (
        tpl.replace("[PAGE]", str(page_num))
        .replace("[TOTAL_PAGES]", str(total_pages))
        .replace("[ROMAN_PAGE]", to_roman(page_num))
        .replace("[FILENAME]", filename)
        .replace("[DATE]", today)
        .replace("[BATES]", bates_str)
    )


def _stamp_6_zones(
    page: pymupdf.Page,
    zones: dict[str, str],
    font_size: float,
    color_rgb: tuple[float, float, float],
    margin: float,
    fontname: str = "helv",
) -> None:
    r = page.rect
    w, h = r.width, r.height
    y_top = margin
    y_bot = h - margin - font_size * 1.4
    box_h = font_size * 1.6
    col_w = max(40.0, (w - margin * 2) / 3.0)

    specs = [
        ("headerLeft", pymupdf.Rect(margin, y_top, margin + col_w * 1.5, y_top + box_h), pymupdf.TEXT_ALIGN_LEFT),
        ("headerCenter", pymupdf.Rect(margin, y_top, w - margin, y_top + box_h), pymupdf.TEXT_ALIGN_CENTER),
        ("headerRight", pymupdf.Rect(w - margin - col_w * 1.5, y_top, w - margin, y_top + box_h), pymupdf.TEXT_ALIGN_RIGHT),
        ("footerLeft", pymupdf.Rect(margin, y_bot, margin + col_w * 1.5, y_bot + box_h), pymupdf.TEXT_ALIGN_LEFT),
        ("footerCenter", pymupdf.Rect(margin, y_bot, w - margin, y_bot + box_h), pymupdf.TEXT_ALIGN_CENTER),
        ("footerRight", pymupdf.Rect(w - margin - col_w * 1.5, y_bot, w - margin, y_bot + box_h), pymupdf.TEXT_ALIGN_RIGHT),
    ]
    for key, rect, align in specs:
        txt = zones.get(key, "")
        if txt:
            page.insert_textbox(rect, txt, fontsize=font_size, fontname=fontname, color=color_rgb, align=align)


def header_footer(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Apply 6-zone headers and footers with dynamic tokens across PDF pages."""
    opts = options or {}
    font_size = float(opts.get("fontSize", 10.0))
    color_rgb = hex_to_rgb01(opts.get("color", "#334155"))
    margin = float(opts.get("margin", 24.0))
    skip_first = bool(opts.get("skipFirst", False))
    start_num = int(opts.get("startNumber", 1))
    pages_expr = opts.get("pages", "all")

    src = Path(src_path)
    out_file = unique_path(Path(out_path))
    doc = open_pdf_with_password(src)
    try:
        total = len(doc)
        targets = set(parse_page_ranges(pages_expr, total))
        for i in range(total):
            if i not in targets or (skip_first and i == 0):
                continue
            progress(int((i / max(1, total)) * 90), f"Stamping header/footer on page {i + 1}...")
            logical_num = start_num + i - (1 if skip_first else 0)
            logical_total = total - (1 if skip_first else 0)
            zones = {
                k: _apply_header_footer_tokens(str(opts.get(k, "")), max(1, logical_num), max(1, logical_total), src.stem)
                for k in ("headerLeft", "headerCenter", "headerRight", "footerLeft", "footerCenter", "footerRight")
            }
            _stamp_6_zones(doc[i], zones, font_size, color_rgb, margin)
        doc.save(str(out_file), garbage=3, deflate=True)
        out_pages = len(doc)
    finally:
        doc.close()

    progress(100, "Header & Footer applied")
    return {"outputs": [str(out_file)], "pageCount": out_pages, "outputSize": out_file.stat().st_size}


def page_numbers(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Streamlined Page Numbers tool built on the 6-zone header/footer stamper."""
    opts = options or {}
    pos = opts.get("position", "footerCenter")  # headerLeft..footerRight
    fmt = opts.get("format", "Page [PAGE] of [TOTAL_PAGES]")  # "[PAGE]" | "[PAGE] / [TOTAL_PAGES]" | "Page [PAGE] of [TOTAL_PAGES]" | "[ROMAN_PAGE]"
    merged_opts = {
        "fontSize": opts.get("fontSize", 10.5),
        "color": opts.get("color", "#334155"),
        "margin": opts.get("margin", 24.0),
        "skipFirst": opts.get("skipFirst", False),
        "startNumber": opts.get("startNumber", 1),
        "pages": opts.get("pages", "all"),
        pos: fmt,
    }
    return header_footer(src_path, out_path, merged_opts, progress)


def bates_numbering(
    paths: list[str | Path],
    out_dir_or_file: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Apply continuous Bates numbers across one or multiple PDFs."""
    opts = options or {}
    prefix = str(opts.get("prefix", "DOC-"))
    suffix = str(opts.get("suffix", ""))
    start_num = int(opts.get("startNumber", 1))
    digits = max(1, min(12, int(opts.get("digits", 6))))
    pos = opts.get("position", "footerRight")
    font_size = float(opts.get("fontSize", 10.0))
    color_rgb = hex_to_rgb01(opts.get("color", "#1e293b"))
    margin = float(opts.get("margin", 24.0))

    if not paths:
        raise ValueError("Please select at least one PDF for Bates numbering.")

    target = Path(out_dir_or_file)
    single_out = len(paths) == 1 and target.suffix.lower() == ".pdf"
    if not single_out:
        target.mkdir(parents=True, exist_ok=True)

    outputs: list[Path] = []
    counter = start_num
    for idx, src_p in enumerate(paths):
        src = Path(src_p)
        out_file = unique_path(target if single_out else (target / f"{src.stem}_bates.pdf"))
        doc = open_pdf_with_password(src)
        try:
            for pno in range(len(doc)):
                progress(int(((idx + (pno / max(1, len(doc)))) / len(paths)) * 90), f"Bates stamping {src.name} p.{pno + 1}...")
                bates_label = f"{prefix}{counter:0{digits}d}{suffix}"
                _stamp_6_zones(doc[pno], {pos: bates_label}, font_size, color_rgb, margin)
                counter += 1
            doc.save(str(out_file), garbage=3, deflate=True)
            outputs.append(out_file)
        finally:
            doc.close()

    progress(100, f"Bates stamped up to #{counter - 1}")
    return {"outputs": [str(p) for p in outputs], "lastNumber": counter - 1}


def auto_detect_bookmarks(src_path: str | Path) -> list[dict[str, Any]]:
    """Auto-detect heading outline items from font sizes across PDF pages."""
    doc = open_pdf_with_password(src_path)
    try:
        sizes: list[float] = []
        candidates: list[tuple[float, int, str]] = []
        for pno in range(min(150, len(doc))):
            d = doc[pno].get_text("dict")
            for b in d.get("blocks", []):
                if b.get("type") != 0:
                    continue
                for ln in b.get("lines", []):
                    spans = ln.get("spans", [])
                    if not spans:
                        continue
                    text = "".join(s.get("text", "") for s in spans).strip()
                    if not text or len(text) > 90:
                        continue
                    max_sz = max(float(s.get("size", 10.0)) for s in spans)
                    sizes.append(max_sz)
                    candidates.append((max_sz, pno + 1, text))

        if not sizes:
            return []
        median_sz = float(np.median(sizes))
        heading_thresh = median_sz * 1.22
        outline: list[dict[str, Any]] = []
        for sz, pg, txt in candidates:
            if sz >= heading_thresh:
                lvl = 1 if sz >= median_sz * 1.45 else 2
                outline.append({"level": lvl, "title": txt, "page": pg})
        return outline[:200]
    finally:
        doc.close()


def edit_bookmarks(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Update PDF table of contents bookmarks."""
    opts = options or {}
    items = opts.get("bookmarks", [])
    out_file = unique_path(Path(out_path))
    doc = open_pdf_with_password(src_path)
    try:
        total = len(doc)
        toc: list[list[Any]] = []
        prev_lvl = 0
        for item in items:
            title = str(item.get("title", "")).strip()
            if not title:
                continue
            lvl = max(1, int(item.get("level", 1)))
            # PDF spec requires outline level increments of at most +1
            if lvl > prev_lvl + 1:
                lvl = prev_lvl + 1
            prev_lvl = lvl
            pg = max(1, min(total, int(item.get("page", 1))))
            toc.append([lvl, title, pg])

        progress(60, f"Writing {len(toc)} bookmark(s)...")
        doc.set_toc(toc)
        doc.save(str(out_file), garbage=3, deflate=True)
        out_pages = len(doc)
    finally:
        doc.close()

    progress(100, "Bookmarks updated")
    return {"outputs": [str(out_file)], "pageCount": out_pages, "bookmarkCount": len(toc)}


def _auto_trim_rect(page: pymupdf.Page, padding_pt: float = 10.0) -> pymupdf.Rect:
    pix = page.get_pixmap(dpi=96, alpha=False)
    arr = np.frombuffer(pix.samples, dtype=np.uint8).reshape(pix.height, pix.width, pix.n)
    gray = arr.mean(axis=2) if pix.n >= 3 else arr[:, :, 0]
    mask = gray < 246
    ys, xs = np.where(mask)
    pr = page.rect
    if len(xs) == 0 or len(ys) == 0:
        return pr
    sx = pr.width / pix.width
    sy = pr.height / pix.height
    x0 = max(pr.x0, pr.x0 + float(xs.min()) * sx - padding_pt)
    y0 = max(pr.y0, pr.y0 + float(ys.min()) * sy - padding_pt)
    x1 = min(pr.x1, pr.x0 + float(xs.max() + 1) * sx + padding_pt)
    y1 = min(pr.y1, pr.y0 + float(ys.max() + 1) * sy + padding_pt)
    if x1 - x0 < 20 or y1 - y0 < 20:
        return pr
    return pymupdf.Rect(x0, y0, x1, y1)


def crop_pdf(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Crop PDF margins using normalized selection, explicit margin values, or auto-trim whitespace."""
    opts = options or {}
    auto_trim = bool(opts.get("autoTrim", False))
    crop_norm = opts.get("cropNorm")  # {x, y, w, h} in 0..1
    margins = opts.get("margins")  # {top, bottom, left, right, unit}
    pages_expr = opts.get("pages", "all")

    out_file = unique_path(Path(out_path))
    doc = open_pdf_with_password(src_path)
    out_doc = pymupdf.open()
    try:
        total = len(doc)
        targets = set(parse_page_ranges(pages_expr, total))
        for i in range(total):
            progress(int((i / max(1, total)) * 90), f"Cropping page {i + 1}/{total}...")
            page = doc[i]
            pr = page.rect
            if i not in targets:
                out_doc.insert_pdf(doc, from_page=i, to_page=i)
                continue

            if auto_trim:
                clip = _auto_trim_rect(page)
            elif crop_norm:
                x = max(0.0, min(0.95, float(crop_norm["x"])))
                y = max(0.0, min(0.95, float(crop_norm["y"])))
                w = max(0.05, min(1.0 - x, float(crop_norm["w"])))
                h = max(0.05, min(1.0 - y, float(crop_norm["h"])))
                clip = pymupdf.Rect(
                    pr.x0 + x * pr.width,
                    pr.y0 + y * pr.height,
                    pr.x0 + (x + w) * pr.width,
                    pr.y0 + (y + h) * pr.height,
                )
            elif margins:
                u = margins.get("unit", "pt")
                ml = _unit_to_pt(float(margins.get("left", 0)), u)
                mr = _unit_to_pt(float(margins.get("right", 0)), u)
                mt = _unit_to_pt(float(margins.get("top", 0)), u)
                mb = _unit_to_pt(float(margins.get("bottom", 0)), u)
                clip = pymupdf.Rect(
                    min(pr.x1 - 20, pr.x0 + ml),
                    min(pr.y1 - 20, pr.y0 + mt),
                    max(pr.x0 + ml + 20, pr.x1 - mr),
                    max(pr.y0 + mt + 20, pr.y1 - mb),
                )
            else:
                clip = pr

            np_page = out_doc.new_page(width=clip.width, height=clip.height)
            np_page.show_pdf_page(np_page.rect, doc, i, clip=clip)

        out_doc.save(str(out_file), garbage=3, deflate=True)
        out_pages = len(out_doc)
    finally:
        out_doc.close()
        doc.close()

    progress(100, "Crop completed")
    return {"outputs": [str(out_file)], "pageCount": out_pages, "outputSize": out_file.stat().st_size}


def edit_metadata(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Edit or clear PDF document metadata fields."""
    opts = options or {}
    clear_all = bool(opts.get("clearAll", False))
    out_file = unique_path(Path(out_path))
    doc = open_pdf_with_password(src_path)
    try:
        progress(50, "Updating PDF metadata...")
        if clear_all:
            doc.set_metadata({})
            try:
                doc.del_xml_metadata()
            except Exception:
                pass
        else:
            existing = doc.metadata or {}
            updated = {
                "title": opts.get("title", existing.get("title", "")),
                "author": opts.get("author", existing.get("author", "")),
                "subject": opts.get("subject", existing.get("subject", "")),
                "keywords": opts.get("keywords", existing.get("keywords", "")),
                "creator": opts.get("creator", existing.get("creator", "")),
                "producer": opts.get("producer", existing.get("producer", "")),
            }
            doc.set_metadata(updated)
        doc.save(str(out_file), garbage=3, deflate=True)
        out_pages = len(doc)
    finally:
        doc.close()

    progress(100, "Metadata updated")
    return {"outputs": [str(out_file)], "pageCount": out_pages}


def inspect_embedded_images(src_path: str | Path) -> list[dict[str, Any]]:
    """Return metadata of all embedded raster images across a PDF."""
    doc = open_pdf_with_password(src_path)
    seen: set[int] = set()
    items: list[dict[str, Any]] = []
    try:
        for pno in range(len(doc)):
            for img in doc[pno].get_images(full=True):
                xref = img[0]
                if xref in seen:
                    continue
                seen.add(xref)
                info = doc.extract_image(xref)
                if not info:
                    continue
                items.append({
                    "xref": xref,
                    "page": pno + 1,
                    "width": int(info.get("width", 0)),
                    "height": int(info.get("height", 0)),
                    "ext": str(info.get("ext", "png")),
                    "sizeBytes": len(info.get("image", b"")),
                })
        return items
    finally:
        doc.close()


def extract_images(
    src_path: str | Path,
    out_dir: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Extract embedded images from PDF in original format or converted to PNG/JPG."""
    opts = options or {}
    fmt = opts.get("format", "original").lower()  # original | png | jpg
    min_size = int(opts.get("minDimension", 16))
    selected_xrefs = set(int(x) for x in (opts.get("xrefs") or []))
    create_zip = bool(opts.get("createZip", False))

    src = Path(src_path)
    out_root = Path(out_dir)
    out_root.mkdir(parents=True, exist_ok=True)
    doc = open_pdf_with_password(src)
    outputs: list[Path] = []
    seen: set[int] = set()
    try:
        all_refs: list[tuple[int, int]] = []
        for pno in range(len(doc)):
            for img in doc[pno].get_images(full=True):
                xref = img[0]
                if xref not in seen:
                    seen.add(xref)
                    all_refs.append((pno + 1, xref))

        for idx, (pg, xref) in enumerate(all_refs, start=1):
            if selected_xrefs and xref not in selected_xrefs:
                continue
            progress(int((idx / max(1, len(all_refs))) * 90), f"Extracting image {idx}/{len(all_refs)}...")
            info = doc.extract_image(xref)
            if not info:
                continue
            w, h = int(info.get("width", 0)), int(info.get("height", 0))
            if w < min_size and h < min_size:
                continue
            raw = info["image"]
            orig_ext = info.get("ext", "png")

            if fmt == "original":
                out_file = unique_path(out_root / f"{src.stem}_p{pg}_img{idx}.{orig_ext}")
                out_file.write_bytes(raw)
            else:
                with Image.open(io.BytesIO(raw)) as im:
                    if fmt == "jpg":
                        im = im.convert("RGB")
                        out_file = unique_path(out_root / f"{src.stem}_p{pg}_img{idx}.jpg")
                        im.save(out_file, format="JPEG", quality=92)
                    else:
                        im = im.convert("RGBA")
                        out_file = unique_path(out_root / f"{src.stem}_p{pg}_img{idx}.png")
                        im.save(out_file, format="PNG")
            outputs.append(out_file)
    finally:
        doc.close()

    if not outputs:
        raise ValueError("No matching embedded images found in this PDF.")

    zip_file = make_zip(outputs, unique_path(out_root / f"{src.stem}_images.zip")) if (create_zip and len(outputs) >= 1) else None
    progress(100, f"Extracted {len(outputs)} image(s)")
    return {"outputs": [str(p) for p in outputs], "zipPath": str(zip_file) if zip_file else None}


def flip_pdf(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Mirror PDF pages horizontally, vertically, or both while preserving crisp vectors."""
    opts = options or {}
    direction = opts.get("direction", "horizontal")  # horizontal | vertical | both
    pages_expr = opts.get("pages", "all")

    out_file = unique_path(Path(out_path))
    src_doc = open_pdf_with_password(src_path)
    out_doc = pymupdf.open()
    try:
        total = len(src_doc)
        targets = set(parse_page_ranges(pages_expr, total))
        for i in range(total):
            progress(int((i / max(1, total)) * 90), f"Flipping page {i + 1}/{total}...")
            r = src_doc[i].rect
            if i not in targets:
                out_doc.insert_pdf(src_doc, from_page=i, to_page=i)
                continue

            # Normalize page onto clean (0, 0, w, h) coordinate space first
            np_page = out_doc.new_page(width=r.width, height=r.height)
            np_page.show_pdf_page(np_page.rect, src_doc, i)
            np_page.wrap_contents()

            sx = -1 if direction in {"horizontal", "both"} else 1
            sy = -1 if direction in {"vertical", "both"} else 1
            tx = r.width if sx == -1 else 0
            ty = r.height if sy == -1 else 0

            # Prepend mirror CTM and append matching Q cleanly
            prefix = f"q\n{sx} 0 0 {sy} {tx:.4f} {ty:.4f} cm\n".encode("ascii")
            suffix = b"\nQ\n"
            contents = np_page.get_contents()
            if contents:
                stream = b"\n".join(out_doc.xref_stream(xref) for xref in contents)
                out_doc.update_stream(contents[0], prefix + stream + suffix)
                for extra_xref in contents[1:]:
                    out_doc.update_stream(extra_xref, b"")

        out_doc.save(str(out_file), garbage=3, deflate=True)
        out_pages = len(out_doc)
    finally:
        out_doc.close()
        src_doc.close()

    progress(100, "Pages flipped")
    return {"outputs": [str(out_file)], "pageCount": out_pages, "outputSize": out_file.stat().st_size}


def _recolor_stream_to_gray(stream_bytes: bytes) -> bytes:
    """Convert RGB and CMYK PDF content stream color operators into luminance grayscale operators."""
    text = stream_bytes.decode("latin-1", errors="ignore")

    def rgb_repl(m: re.Match) -> str:
        r, g, b = float(m.group(1)), float(m.group(2)), float(m.group(3))
        op = m.group(4)
        lum = max(0.0, min(1.0, 0.299 * r + 0.587 * g + 0.114 * b))
        return f"{lum:.4f} {'g' if op == 'rg' else 'G'}"

    def cmyk_repl(m: re.Match) -> str:
        c, mag, y, k = float(m.group(1)), float(m.group(2)), float(m.group(3)), float(m.group(4))
        op = m.group(5)
        r = (1.0 - c) * (1.0 - k)
        g = (1.0 - mag) * (1.0 - k)
        b = (1.0 - y) * (1.0 - k)
        lum = max(0.0, min(1.0, 0.299 * r + 0.587 * g + 0.114 * b))
        return f"{lum:.4f} {'g' if op == 'k' else 'G'}"

    num = r"([+-]?(?:\d+\.?\d*|\.\d+))"
    text = re.sub(rf"(?<!\S){num}\s+{num}\s+{num}\s+(rg|RG)(?!\S)", rgb_repl, text)
    text = re.sub(rf"(?<!\S){num}\s+{num}\s+{num}\s+{num}\s+(k|K)(?!\S)", cmyk_repl, text)
    return text.encode("latin-1", errors="ignore")


def grayscale_pdf(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Convert PDF text, vector graphics, and embedded images into grayscale."""
    opts = options or {}
    mode = opts.get("mode", "vector")  # vector | raster
    dpi = int(opts.get("dpi", 200))

    out_file = unique_path(Path(out_path))
    doc = open_pdf_with_password(src_path)
    try:
        if mode == "raster":
            out_doc = pymupdf.open()
            total = len(doc)
            try:
                for i in range(total):
                    progress(int((i / max(1, total)) * 90), f"Converting page {i + 1}/{total} to grayscale...")
                    page = doc[i]
                    pix = page.get_pixmap(dpi=dpi, colorspace=pymupdf.csGRAY, alpha=False)
                    im = Image.frombytes("L", [pix.width, pix.height], pix.samples)
                    buf = io.BytesIO()
                    im.save(buf, format="JPEG", quality=90)
                    np_page = out_doc.new_page(width=page.rect.width, height=page.rect.height)
                    np_page.insert_image(np_page.rect, stream=buf.getvalue())
                out_doc.save(str(out_file), garbage=3, deflate=True)
                out_pages = len(out_doc)
            finally:
                out_doc.close()
        else:
            progress(30, "Converting embedded images to grayscale...")
            if hasattr(doc, "rewrite_images"):
                doc.rewrite_images(
                    dpi_threshold=0,
                    dpi_target=0,
                    quality=90,
                    color=False,
                    gray=True,
                    set_to_gray=True,
                )
            total = len(doc)
            for i in range(total):
                progress(40 + int((i / max(1, total)) * 50), f"Recoloring vectors on page {i + 1}/{total}...")
                page = doc[i]
                page.wrap_contents()
                for xref in page.get_contents():
                    raw = doc.xref_stream(xref)
                    if raw:
                        doc.update_stream(xref, _recolor_stream_to_gray(raw))
            doc.save(str(out_file), garbage=3, deflate=True)
            out_pages = len(doc)
    finally:
        doc.close()

    progress(100, "Converted to grayscale")
    return {"outputs": [str(out_file)], "pageCount": out_pages, "outputSize": out_file.stat().st_size}


def n_up_pdf(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Impose multiple PDF pages per sheet (2, 4, 6, 8, 9, 16-up)."""
    opts = options or {}
    n = int(opts.get("pagesPerSheet", 4))
    grid_map = {2: (2, 1), 4: (2, 2), 6: (3, 2), 8: (4, 2), 9: (3, 3), 16: (4, 4)}
    cols, rows = grid_map.get(n, (2, 2))
    flow = opts.get("flow", "horizontal")  # horizontal | vertical
    sheet_size = opts.get("sheetSize", "A4")
    orientation = opts.get("orientation", "auto")  # auto | portrait | landscape
    gutter = float(opts.get("gutter", 12.0))
    margin = float(opts.get("margin", 20.0))
    draw_border = bool(opts.get("drawBorder", False))

    sw, sh = PAGE_SIZES_PT.get(sheet_size, PAGE_SIZES_PT["A4"])
    if orientation == "landscape" or (orientation == "auto" and cols > rows):
        sw, sh = max(sw, sh), min(sw, sh)
    else:
        sw, sh = min(sw, sh), max(sw, sh)

    out_file = unique_path(Path(out_path))
    src_doc = open_pdf_with_password(src_path)
    out_doc = pymupdf.open()
    try:
        total = len(src_doc)
        per_sheet = cols * rows
        margin = max(0.0, min(margin, (min(sw, sh) - 48.0) / 2.0))
        gutter = max(0.0, min(gutter, 48.0))
        cell_w = max(12.0, (sw - margin * 2 - gutter * (cols - 1)) / cols)
        cell_h = max(12.0, (sh - margin * 2 - gutter * (rows - 1)) / rows)

        for start in range(0, total, per_sheet):
            progress(int((start / max(1, total)) * 90), f"Composing sheet {(start // per_sheet) + 1}...")
            sheet = out_doc.new_page(width=sw, height=sh)
            for idx in range(per_sheet):
                pno = start + idx
                if pno >= total:
                    break
                if flow == "vertical":
                    col = idx // rows
                    row = idx % rows
                else:
                    row = idx // cols
                    col = idx % cols

                x0 = margin + col * (cell_w + gutter)
                y0 = margin + row * (cell_h + gutter)
                slot = pymupdf.Rect(x0, y0, x0 + cell_w, y0 + cell_h)
                sheet.show_pdf_page(slot, src_doc, pno, keep_proportion=True)
                if draw_border:
                    sheet.draw_rect(slot, color=(0.7, 0.74, 0.8), width=0.6)

        out_doc.save(str(out_file), garbage=3, deflate=True)
        out_pages = len(out_doc)
    finally:
        out_doc.close()
        src_doc.close()

    progress(100, f"Imposed {n}-up layout ({out_pages} sheet(s))")
    return {"outputs": [str(out_file)], "pageCount": out_pages, "outputSize": out_file.stat().st_size}


def _extract_rename_name(path: Path, options: dict[str, Any]) -> str:
    mode = options.get("mode", "region")  # region | regex | first_line | metadata_title
    page_num = max(0, int(options.get("page", 1)) - 1)
    rect_norm = options.get("rectNorm")
    regex_pat = options.get("regex", "")
    prefix = str(options.get("prefix", ""))
    suffix = str(options.get("suffix", ""))

    doc = open_pdf_with_password(path)
    try:
        if mode == "metadata_title":
            base = (doc.metadata or {}).get("title") or path.stem
        else:
            pno = min(page_num, max(0, len(doc) - 1))
            page = doc[pno]
            if mode == "region" and rect_norm:
                pr = page.rect
                clip = pymupdf.Rect(
                    pr.x0 + float(rect_norm["x"]) * pr.width,
                    pr.y0 + float(rect_norm["y"]) * pr.height,
                    pr.x0 + (float(rect_norm["x"]) + float(rect_norm["w"])) * pr.width,
                    pr.y0 + (float(rect_norm["y"]) + float(rect_norm["h"])) * pr.height,
                )
                txt = page.get_text("text", clip=clip).strip()
                base = " ".join(txt.splitlines()).strip() or path.stem
            else:
                txt = page.get_text("text").strip()
                if mode == "regex" and regex_pat:
                    m = re.search(regex_pat, txt, flags=re.MULTILINE)
                    base = (m.group(1) if (m and m.lastindex) else (m.group(0) if m else "")) or path.stem
                else:
                    lines = [ln.strip() for ln in txt.splitlines() if ln.strip()]
                    base = lines[0] if lines else path.stem
        return safe_filename(f"{prefix}{base}{suffix}"[:110], path.stem)
    finally:
        doc.close()


def preview_rename_pdfs(paths: list[str | Path], options: dict[str, Any] | None = None) -> list[dict[str, str]]:
    opts = options or {}
    rows = []
    for p in paths:
        src = Path(p)
        new_stem = _extract_rename_name(src, opts)
        rows.append({"sourcePath": str(src), "oldName": src.name, "newName": f"{new_stem}.pdf"})
    return rows


def rename_pdf(
    paths: list[str | Path],
    out_dir: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Copy/save batch PDFs with filenames derived from page text regions, regex, or metadata."""
    opts = options or {}
    out_root = Path(out_dir)
    out_root.mkdir(parents=True, exist_ok=True)
    outputs: list[Path] = []
    for idx, p in enumerate(paths):
        src = Path(p)
        progress(int((idx / max(1, len(paths))) * 90), f"Renaming {src.name}...")
        new_stem = _extract_rename_name(src, opts)
        dest = unique_path(out_root / f"{new_stem}.pdf")
        dest.write_bytes(src.read_bytes())
        outputs.append(dest)

    progress(100, f"Renamed {len(outputs)} PDF(s)")
    return {"outputs": [str(p) for p in outputs]}


def repair_pdf(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Recover damaged PDF cross-references and streams using MuPDF & pypdf fallback."""
    src = Path(src_path)
    out_file = unique_path(Path(out_path))
    method = "mupdf_rebuild"
    progress(30, "Inspecting and rebuilding PDF cross-reference table...")

    try:
        doc = pymupdf.open(str(src))
        try:
            pages = len(doc)
            doc.save(str(out_file), garbage=4, clean=True, deflate=True)
        finally:
            doc.close()
    except Exception:
        method = "pypdf_recovery"
        progress(55, "Primary parser failed; attempting deep stream recovery...")
        reader = PdfReader(str(src), strict=False)
        writer = PdfWriter()
        for page in reader.pages:
            writer.add_page(page)
        with out_file.open("wb") as f:
            writer.write(f)
        # Re-normalize cleanly via MuPDF
        tmp = out_file.with_suffix(".tmp.pdf")
        try:
            doc = pymupdf.open(str(out_file))
            pages = len(doc)
            doc.save(str(tmp), garbage=4, clean=True, deflate=True)
            doc.close()
            tmp.replace(out_file)
        finally:
            if tmp.exists():
                tmp.unlink(missing_ok=True)

    progress(100, f"Repaired {pages} page(s)")
    return {"outputs": [str(out_file)], "pageCount": pages, "method": method, "outputSize": out_file.stat().st_size}


def resize_pdf(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Resize PDF pages to standard/custom dimensions and/or add margins & padding."""
    opts = options or {}
    target_size = opts.get("pageSize", "A4")  # keep | A3 | A4 | A5 | Letter | Legal | Tabloid | custom
    unit = opts.get("unit", "pt")
    scale_content = bool(opts.get("scaleContent", True))
    pad_top = _unit_to_pt(float(opts.get("padTop", 0)), unit)
    pad_bottom = _unit_to_pt(float(opts.get("padBottom", 0)), unit)
    pad_left = _unit_to_pt(float(opts.get("padLeft", 0)), unit)
    pad_right = _unit_to_pt(float(opts.get("padRight", 0)), unit)
    pages_expr = opts.get("pages", "all")

    out_file = unique_path(Path(out_path))
    src_doc = open_pdf_with_password(src_path)
    out_doc = pymupdf.open()
    try:
        total = len(src_doc)
        targets = set(parse_page_ranges(pages_expr, total))
        for i in range(total):
            progress(int((i / max(1, total)) * 90), f"Resizing page {i + 1}/{total}...")
            sr = src_doc[i].rect
            if i not in targets:
                out_doc.insert_pdf(src_doc, from_page=i, to_page=i)
                continue

            if target_size == "keep":
                base_w, base_h = sr.width, sr.height
            elif target_size == "custom":
                base_w = max(72.0, _unit_to_pt(float(opts.get("customWidth", sr.width)), unit))
                base_h = max(72.0, _unit_to_pt(float(opts.get("customHeight", sr.height)), unit))
            else:
                base_w, base_h = PAGE_SIZES_PT.get(target_size, PAGE_SIZES_PT["A4"])
                if sr.width > sr.height and opts.get("preserveOrientation", True):
                    base_w, base_h = max(base_w, base_h), min(base_w, base_h)

            final_w = base_w + pad_left + pad_right
            final_h = base_h + pad_top + pad_bottom
            np_page = out_doc.new_page(width=final_w, height=final_h)
            inner = pymupdf.Rect(pad_left, pad_top, final_w - pad_right, final_h - pad_bottom)

            if scale_content:
                np_page.show_pdf_page(inner, src_doc, i, keep_proportion=True)
            else:
                cx = inner.x0 + (inner.width - sr.width) / 2.0
                cy = inner.y0 + (inner.height - sr.height) / 2.0
                dest = pymupdf.Rect(cx, cy, cx + sr.width, cy + sr.height)
                np_page.show_pdf_page(dest, src_doc, i, keep_proportion=True)

        out_doc.save(str(out_file), garbage=3, deflate=True)
        out_pages = len(out_doc)
    finally:
        out_doc.close()
        src_doc.close()

    progress(100, "Resize completed")
    return {"outputs": [str(out_file)], "pageCount": out_pages, "outputSize": out_file.stat().st_size}


def rotate_pages(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Permanently rotate individual pages or batch-rotate all/odd/even/portrait/landscape pages."""
    opts = options or {}
    per_page = opts.get("pageRotations") or {}  # {"0": 90, "2": 180} (0-based keys or 1-based str)
    angle = int(opts.get("angle", 90))
    scope = opts.get("scope", "all")  # all | odd | even | portrait | landscape | range
    pages_expr = opts.get("pages", "all")

    out_file = unique_path(Path(out_path))
    doc = open_pdf_with_password(src_path)
    try:
        total = len(doc)
        range_set = set(parse_page_ranges(pages_expr, total))
        for i in range(total):
            progress(int((i / max(1, total)) * 90), f"Rotating page {i + 1}/{total}...")
            page = doc[i]
            delta = 0
            if per_page:
                delta = int(per_page.get(str(i), per_page.get(i, 0)))
            else:
                r = page.rect
                if scope == "odd" and (i + 1) % 2 == 1:
                    delta = angle
                elif scope == "even" and (i + 1) % 2 == 0:
                    delta = angle
                elif scope == "portrait" and r.height >= r.width:
                    delta = angle
                elif scope == "landscape" and r.width > r.height:
                    delta = angle
                elif scope in {"all", "range"} and i in range_set:
                    delta = angle

            if delta % 360 != 0:
                page.set_rotation((page.rotation + delta) % 360)

        doc.save(str(out_file), garbage=3, deflate=True)
        out_pages = len(doc)
    finally:
        doc.close()

    progress(100, "Rotation saved")
    return {"outputs": [str(out_file)], "pageCount": out_pages, "outputSize": out_file.stat().st_size}


def remove_annotations(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Selectively batch-remove annotations, highlights, notes, ink, shapes, links, or widgets."""
    opts = options or {}
    remove_all = bool(opts.get("removeAll", True))
    cats = set(opts.get("categories") or [])  # highlights | underlines | strikeouts | comments | ink | shapes | links | widgets
    pages_expr = opts.get("pages", "all")

    type_map = {
        "Highlight": "highlights",
        "Underline": "underlines",
        "StrikeOut": "strikeouts",
        "Squiggly": "underlines",
        "Text": "comments",
        "FreeText": "comments",
        "Popup": "comments",
        "Ink": "ink",
        "Square": "shapes",
        "Circle": "shapes",
        "Line": "shapes",
        "Polygon": "shapes",
        "PolyLine": "shapes",
        "Stamp": "shapes",
    }

    out_file = unique_path(Path(out_path))
    doc = open_pdf_with_password(src_path)
    removed = 0
    try:
        total = len(doc)
        targets = set(parse_page_ranges(pages_expr, total))
        for i in range(total):
            if i not in targets:
                continue
            progress(int((i / max(1, total)) * 90), f"Cleaning annotations on page {i + 1}/{total}...")
            page = doc[i]
            for annot in list(page.annots() or []):
                t_name = annot.type[1] if annot.type and len(annot.type) > 1 else ""
                cat = type_map.get(t_name, "other")
                if remove_all or cat in cats:
                    page.delete_annot(annot)
                    removed += 1

            if remove_all or "links" in cats:
                for lnk in list(page.get_links() or []):
                    page.delete_link(lnk)
                    removed += 1

            if "widgets" in cats or (remove_all and opts.get("includeWidgets", False)):
                for w in list(page.widgets() or []):
                    page.delete_widget(w)
                    removed += 1

        doc.save(str(out_file), garbage=3, deflate=True)
        out_pages = len(doc)
    finally:
        doc.close()

    progress(100, f"Removed {removed} annotation(s)")
    return {"outputs": [str(out_file)], "pageCount": out_pages, "removedCount": removed}
