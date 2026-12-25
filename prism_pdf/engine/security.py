"""Security tools: Protect (Encrypt), Unlock (Decrypt), Watermark, and Flatten."""

from __future__ import annotations

import io
from pathlib import Path
from typing import Any

import pymupdf
from PIL import Image, ImageDraw, ImageFont

from .common import (
    ProgressCallback,
    hex_to_rgb01,
    noop_progress,
    open_pdf_with_password,
    parse_page_ranges,
    unique_path,
)


def encrypt_pdf(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Protect PDF with user/owner passwords, AES-256/128, and granular permissions."""
    opts = options or {}
    user_pw = opts.get("userPassword", "") or ""
    owner_pw = opts.get("ownerPassword", "") or user_pw or "prism-owner"
    algo = opts.get("encryption", "aes256").lower()

    if not user_pw and not opts.get("ownerPassword"):
        raise ValueError("Please provide at least an Open Password or Permissions Owner Password.")

    perms = 0
    if opts.get("allowPrint", True):
        perms |= pymupdf.PDF_PERM_PRINT | pymupdf.PDF_PERM_PRINT_HQ
    if opts.get("allowCopy", False):
        perms |= pymupdf.PDF_PERM_COPY
    if opts.get("allowModify", False):
        perms |= pymupdf.PDF_PERM_MODIFY
    if opts.get("allowAnnotate", False):
        perms |= pymupdf.PDF_PERM_ANNOTATE
    if opts.get("allowForms", True):
        perms |= pymupdf.PDF_PERM_FORM
    if opts.get("allowAccessibility", True):
        perms |= pymupdf.PDF_PERM_ACCESSIBILITY

    enc_method = pymupdf.PDF_ENCRYPT_AES_256 if algo == "aes256" else pymupdf.PDF_ENCRYPT_AES_128
    out_file = unique_path(Path(out_path))
    doc = open_pdf_with_password(src_path, opts.get("currentPassword"))
    try:
        progress(50, "Encrypting PDF streams...")
        doc.save(
            str(out_file),
            encryption=enc_method,
            user_pw=user_pw,
            owner_pw=owner_pw,
            permissions=perms,
            garbage=3,
            deflate=True,
        )
        pages = len(doc)
    finally:
        doc.close()

    progress(100, "PDF encrypted")
    return {"outputs": [str(out_file)], "pageCount": pages, "outputSize": out_file.stat().st_size}


def unlock_pdf(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Remove open passwords and permission restrictions from a PDF."""
    opts = options or {}
    password = opts.get("password", "")
    out_file = unique_path(Path(out_path))
    doc = open_pdf_with_password(src_path, password)
    try:
        progress(50, "Removing encryption and restrictions...")
        doc.save(
            str(out_file),
            encryption=pymupdf.PDF_ENCRYPT_NONE,
            garbage=3,
            deflate=True,
        )
        pages = len(doc)
    finally:
        doc.close()

    progress(100, "PDF unlocked")
    return {"outputs": [str(out_file)], "pageCount": pages, "outputSize": out_file.stat().st_size}


def _render_text_watermark_png(
    text: str,
    font_size: int,
    color_hex: str,
    opacity: float,
    angle: float,
) -> bytes:
    """Render an alpha-transparent crisp text watermark stamp for arbitrary rotation & opacity."""
    rgb = hex_to_rgb01(color_hex, default=(0.5, 0.5, 0.5))
    r, g, b = int(rgb[0] * 255), int(rgb[1] * 255), int(rgb[2] * 255)
    alpha = max(10, min(255, int(opacity * 255)))

    scale = 2
    px_size = max(16, int(font_size * scale))
    try:
        font = ImageFont.truetype("arial.ttf", px_size)
    except Exception:
        font = ImageFont.load_default()

    dummy = Image.new("RGBA", (10, 10), (0, 0, 0, 0))
    dd = ImageDraw.Draw(dummy)
    bbox = dd.textbbox((0, 0), text, font=font)
    tw = max(20, (bbox[2] - bbox[0]) + 24)
    th = max(20, (bbox[3] - bbox[1]) + 24)

    canvas = Image.new("RGBA", (tw, th), (0, 0, 0, 0))
    draw = ImageDraw.Draw(canvas)
    draw.text((12 - bbox[0], 12 - bbox[1]), text, font=font, fill=(r, g, b, alpha))
    if abs(angle) > 0.1:
        canvas = canvas.rotate(-angle, expand=True, resample=Image.Resampling.BICUBIC)

    buf = io.BytesIO()
    canvas.save(buf, format="PNG")
    return buf.getvalue()


def _compute_anchor_rect(page_rect: pymupdf.Rect, w: float, h: float, position: str, margin: float = 28.0) -> pymupdf.Rect:
    pw, ph = page_rect.width, page_rect.height
    pos = (position or "center").lower()
    if "left" in pos:
        x0 = margin
    elif "right" in pos:
        x0 = max(margin, pw - w - margin)
    else:
        x0 = (pw - w) / 2.0

    if "top" in pos:
        y0 = margin
    elif "bottom" in pos:
        y0 = max(margin, ph - h - margin)
    else:
        y0 = (ph - h) / 2.0

    return pymupdf.Rect(x0, y0, x0 + w, y0 + h)


def watermark_pdf(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Add customizable text or image watermark (single anchor or tiled, behind or above content)."""
    opts = options or {}
    wm_type = opts.get("type", "text")  # text | image
    opacity = max(0.05, min(1.0, float(opts.get("opacity", 0.35))))
    angle = float(opts.get("angle", -35))
    position = opts.get("position", "center")  # center | top-left | ... | tiled
    overlay = opts.get("layer", "over") != "under"
    pages_expr = opts.get("pages", "all")

    if wm_type == "image":
        img_path = opts.get("imagePath")
        if not img_path or not Path(img_path).exists():
            raise ValueError("Watermark image file not found.")
        with Image.open(img_path) as im:
            im = im.convert("RGBA")
            r_ch, g_ch, b_ch, a_ch = im.split()
            a_ch = a_ch.point(lambda p: int(p * opacity))
            im = Image.merge("RGBA", (r_ch, g_ch, b_ch, a_ch))
            if abs(angle) > 0.1:
                im = im.rotate(-angle, expand=True, resample=Image.Resampling.BICUBIC)
            buf = io.BytesIO()
            im.save(buf, format="PNG")
            wm_bytes = buf.getvalue()
            wm_w = float(opts.get("imageWidth") or im.width * 0.5)
            wm_h = wm_w * (im.height / max(1, im.width))
    else:
        text = str(opts.get("text", "CONFIDENTIAL") or "CONFIDENTIAL")
        font_size = int(opts.get("fontSize", 44))
        color_hex = opts.get("color", "#64748b")
        wm_bytes = _render_text_watermark_png(text, font_size, color_hex, opacity, angle)
        with Image.open(io.BytesIO(wm_bytes)) as im:
            wm_w = im.width / 2.0
            wm_h = im.height / 2.0

    out_file = unique_path(Path(out_path))
    doc = open_pdf_with_password(src_path)
    try:
        total = len(doc)
        targets = set(parse_page_ranges(pages_expr, total))
        for i in range(total):
            if i not in targets:
                continue
            progress(int((i / max(1, total)) * 90), f"Watermarking page {i + 1}/{total}...")
            page = doc[i]
            pr = page.rect
            if position == "tiled":
                step_x = max(80.0, wm_w + 48.0)
                step_y = max(80.0, wm_h + 48.0)
                y = 24.0
                while y < pr.height:
                    x = 24.0
                    while x < pr.width:
                        rect = pymupdf.Rect(x, y, x + wm_w, y + wm_h)
                        page.insert_image(rect, stream=wm_bytes, overlay=overlay)
                        x += step_x
                    y += step_y
            else:
                # Fit within page if oversized
                scale_down = min(1.0, (pr.width * 0.85) / max(1.0, wm_w), (pr.height * 0.85) / max(1.0, wm_h))
                fw, fh = wm_w * scale_down, wm_h * scale_down
                rect = _compute_anchor_rect(pr, fw, fh, position)
                page.insert_image(rect, stream=wm_bytes, overlay=overlay)

        doc.save(str(out_file), garbage=3, deflate=True)
        out_pages = len(doc)
    finally:
        doc.close()

    progress(100, "Watermark applied")
    return {"outputs": [str(out_file)], "pageCount": out_pages, "outputSize": out_file.stat().st_size}


def flatten_pdf(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Flatten interactive forms & annotations into read-only PDF (vector bake or print-and-scan raster)."""
    opts = options or {}
    mode = opts.get("mode", "vector")  # vector | print_scan
    dpi = max(96, min(300, int(opts.get("dpi", 150))))

    out_file = unique_path(Path(out_path))
    doc = open_pdf_with_password(src_path)
    try:
        if mode == "print_scan":
            out_doc = pymupdf.open()
            total = len(doc)
            try:
                for i in range(total):
                    progress(int((i / max(1, total)) * 90), f"Flattening page {i + 1}/{total}...")
                    page = doc[i]
                    pix = page.get_pixmap(dpi=dpi, alpha=False)
                    im = Image.frombytes("RGB", [pix.width, pix.height], pix.samples)
                    buf = io.BytesIO()
                    im.save(buf, format="JPEG", quality=90)
                    np = out_doc.new_page(width=page.rect.width, height=page.rect.height)
                    np.insert_image(np.rect, stream=buf.getvalue())
                out_doc.save(str(out_file), garbage=3, deflate=True)
                out_pages = len(out_doc)
            finally:
                out_doc.close()
        else:
            progress(45, "Baking forms and annotations into static vector layer...")
            doc.bake(annots=True, widgets=True)
            doc.save(str(out_file), garbage=3, deflate=True)
            out_pages = len(doc)
    finally:
        doc.close()

    progress(100, "PDF flattened")
    return {"outputs": [str(out_file)], "pageCount": out_pages, "outputSize": out_file.stat().st_size}
