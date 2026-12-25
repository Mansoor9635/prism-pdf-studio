"""Convert from PDF: PDF to Word (.docx), Excel (.xlsx/.csv), PowerPoint (.pptx), Images, and Text."""

from __future__ import annotations

import csv
import io
from pathlib import Path
from typing import Any

import openpyxl
import pdfplumber
import pymupdf
from docx import Document as DocxDocument
from docx.shared import Inches, Pt, RGBColor
from openpyxl.styles import Alignment, Border, Font, PatternFill, Side
from PIL import Image
from pptx import Presentation
from pptx.util import Inches as PptInches
from pptx.util import Pt as PptPt

from .common import (
    ProgressCallback,
    make_zip,
    noop_progress,
    open_pdf_with_password,
    parse_page_ranges,
    unique_path,
)


def _rect_contains(outer: tuple[float, float, float, float], inner: tuple[float, float, float, float]) -> bool:
    ox0, oy0, ox1, oy1 = outer
    ix0, iy0, ix1, iy1 = inner
    cx = (ix0 + ix1) / 2.0
    cy = (iy0 + iy1) / 2.0
    return ox0 <= cx <= ox1 and oy0 <= cy <= oy1


def pdf_to_word(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Convert PDF to editable .docx preserving headings, styled spans, tables, and embedded images."""
    opts = options or {}
    mode = opts.get("mode", "editable")  # editable | exact_visual
    pages_expr = opts.get("pages", "all")

    out_file = unique_path(Path(out_path))
    doc = open_pdf_with_password(src_path)
    docx = DocxDocument()

    try:
        total = len(doc)
        pages = parse_page_ranges(pages_expr, total, preserve_order=True)
        for idx, pno in enumerate(pages):
            progress(int((idx / max(1, len(pages))) * 90), f"Converting page {pno + 1} to Word...")
            page = doc[pno]
            if idx > 0:
                docx.add_page_break()

            if mode == "exact_visual":
                pix = page.get_pixmap(dpi=180, alpha=False)
                buf = io.BytesIO(pix.tobytes("png"))
                docx.add_picture(buf, width=Inches(6.5))
                continue

            section = docx.sections[-1]
            section.top_margin = Inches(0.65)
            section.bottom_margin = Inches(0.65)
            section.left_margin = Inches(0.75)
            section.right_margin = Inches(0.75)

            # Detect tables first to avoid duplicating table text in paragraphs
            table_rects: list[tuple[float, float, float, float]] = []
            elements: list[tuple[float, str, Any]] = []
            try:
                finder = page.find_tables()
                for tbl in finder.tables:
                    table_rects.append(tuple(tbl.bbox))
                    elements.append((tbl.bbox[1], "table", tbl.extract()))
            except Exception:
                pass

            # Extract text blocks outside tables
            text_dict = page.get_text("dict", sort=True)
            for block in text_dict.get("blocks", []):
                btype = block.get("type", 0)
                bbox = tuple(block.get("bbox", (0, 0, 0, 0)))
                if btype == 0:
                    if any(_rect_contains(tr, bbox) for tr in table_rects):
                        continue
                    lines = block.get("lines", [])
                    if lines:
                        elements.append((bbox[1], "text", lines))
                elif btype == 1 and block.get("image"):
                    elements.append((bbox[1], "image", (block["image"], bbox)))

            elements.sort(key=lambda item: item[0])

            for _y, kind, payload in elements:
                if kind == "text":
                    p = docx.add_paragraph()
                    p.paragraph_format.space_after = Pt(4)
                    for l_idx, line in enumerate(payload):
                        if l_idx > 0:
                            p.add_run(" ")
                        for span in line.get("spans", []):
                            txt = span.get("text", "")
                            if not txt:
                                continue
                            run = p.add_run(txt)
                            fsize = float(span.get("size", 11.0))
                            run.font.size = Pt(max(7.0, min(42.0, fsize)))
                            flags = int(span.get("flags", 0))
                            font_name = (span.get("font") or "").lower()
                            run.bold = bool(flags & 16) or ("bold" in font_name)
                            run.italic = bool(flags & 2) or ("italic" in font_name or "oblique" in font_name)
                            c_int = int(span.get("color", 0))
                            r, g, b = (c_int >> 16) & 0xFF, (c_int >> 8) & 0xFF, c_int & 0xFF
                            if (r, g, b) != (0, 0, 0):
                                run.font.color.rgb = RGBColor(r, g, b)
                elif kind == "table":
                    rows = payload or []
                    if not rows:
                        continue
                    cols = max(len(r) for r in rows)
                    if cols <= 0:
                        continue
                    tbl_doc = docx.add_table(rows=len(rows), cols=cols)
                    tbl_doc.style = "Table Grid"
                    for r_i, row in enumerate(rows):
                        for c_i in range(cols):
                            val = row[c_i] if c_i < len(row) and row[c_i] is not None else ""
                            cell_p = tbl_doc.cell(r_i, c_i).paragraphs[0]
                            run = cell_p.add_run(str(val).strip())
                            run.font.size = Pt(9.5)
                            if r_i == 0:
                                run.bold = True
                elif kind == "image":
                    img_bytes, bbox = payload
                    try:
                        w_in = max(0.5, min(6.5, (bbox[2] - bbox[0]) / 72.0))
                        docx.add_picture(io.BytesIO(img_bytes), width=Inches(w_in))
                    except Exception:
                        pass

        docx.save(str(out_file))
    finally:
        doc.close()

    progress(100, "Converted to Word (.docx)")
    return {"outputs": [str(out_file)], "outputSize": out_file.stat().st_size}


def _extract_tables_from_pdf(src_path: Path, pages_expr: str = "all") -> list[dict[str, Any]]:
    tables_out: list[dict[str, Any]] = []
    with pdfplumber.open(str(src_path)) as pdf:
        total = len(pdf.pages)
        pages = parse_page_ranges(pages_expr, total, preserve_order=True)
        for pno in pages:
            page = pdf.pages[pno]
            extracted = page.extract_tables() or []
            if not extracted:
                # Fallback to line/text-strategy extraction for borderless tables
                extracted = page.extract_tables({"vertical_strategy": "text", "horizontal_strategy": "text"}) or []
            for t_idx, rows in enumerate(extracted, start=1):
                clean_rows = [
                    ["" if cell is None else str(cell).strip() for cell in row]
                    for row in rows
                    if any(cell is not None and str(cell).strip() for cell in row)
                ]
                if clean_rows:
                    tables_out.append({"page": pno + 1, "index": t_idx, "rows": clean_rows})
    return tables_out


def preview_pdf_tables(src_path: str | Path, pages_expr: str = "all") -> list[dict[str, Any]]:
    """Preview detected tables across a PDF for PDF to Excel UI."""
    tables = _extract_tables_from_pdf(Path(src_path), pages_expr)
    return [
        {
            "page": t["page"],
            "index": t["index"],
            "rowCount": len(t["rows"]),
            "colCount": max((len(r) for r in t["rows"]), default=0),
            "sample": t["rows"][:6],
        }
        for t in tables
    ]


def pdf_to_excel(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Extract PDF tables into a styled .xlsx workbook or .csv file."""
    opts = options or {}
    fmt = opts.get("format", "xlsx").lower()  # xlsx | csv
    sheet_mode = opts.get("sheetMode", "per_table")  # per_table | per_page | single_sheet
    pages_expr = opts.get("pages", "all")

    src = Path(src_path)
    progress(20, "Detecting tables in PDF...")
    tables = _extract_tables_from_pdf(src, pages_expr)

    # Fallback: if no tables found, export structured text lines per page
    if not tables:
        doc = open_pdf_with_password(src)
        try:
            for pno in parse_page_ranges(pages_expr, len(doc), preserve_order=True):
                lines = [ln.split() for ln in doc[pno].get_text("text").splitlines() if ln.strip()]
                if lines:
                    tables.append({"page": pno + 1, "index": 1, "rows": lines})
        finally:
            doc.close()

    if not tables:
        raise ValueError("No tables or structured text could be extracted from this PDF.")

    target = Path(out_path)
    if fmt == "csv":
        out_file = unique_path(target.with_suffix(".csv"))
        with out_file.open("w", newline="", encoding="utf-8-sig") as f:
            writer = csv.writer(f)
            for idx, tbl in enumerate(tables):
                if idx > 0:
                    writer.writerow([])
                for row in tbl["rows"]:
                    writer.writerow(row)
        progress(100, f"Exported {len(tables)} table(s) to CSV")
        return {"outputs": [str(out_file)], "tableCount": len(tables), "outputSize": out_file.stat().st_size}

    out_file = unique_path(target.with_suffix(".xlsx"))
    wb = openpyxl.Workbook()
    wb.remove(wb.active)

    header_fill = PatternFill(start_color="1E293B", end_color="1E293B", fill_type="solid")
    header_font = Font(bold=True, color="F8FAFC", size=10.5)
    body_font = Font(size=10)
    thin = Side(border_style="thin", color="CBD5E1")
    border = Border(left=thin, right=thin, top=thin, bottom=thin)

    def write_table_to_ws(ws, rows: list[list[str]], start_row: int = 1) -> int:
        for r_offset, row in enumerate(rows):
            r_num = start_row + r_offset
            for c_idx, val in enumerate(row, start=1):
                cell = ws.cell(row=r_num, column=c_idx, value=val)
                cell.border = border
                cell.alignment = Alignment(vertical="center", wrap_text=True)
                if r_offset == 0:
                    cell.fill = header_fill
                    cell.font = header_font
                else:
                    cell.font = body_font
        return start_row + len(rows)

    if sheet_mode == "single_sheet":
        ws = wb.create_sheet("All Tables")
        cur_row = 1
        for tbl in tables:
            cur_row = write_table_to_ws(ws, tbl["rows"], cur_row) + 1
    elif sheet_mode == "per_page":
        by_page: dict[int, list[list[list[str]]]] = {}
        for tbl in tables:
            by_page.setdefault(tbl["page"], []).append(tbl["rows"])
        for pg, tbl_list in by_page.items():
            ws = wb.create_sheet(f"Page_{pg}")
            cur_row = 1
            for rows in tbl_list:
                cur_row = write_table_to_ws(ws, rows, cur_row) + 1
    else:
        for i, tbl in enumerate(tables, start=1):
            ws = wb.create_sheet(f"P{tbl['page']}_Table{tbl['index']}"[:31])
            write_table_to_ws(ws, tbl["rows"], 1)

    for ws in wb.worksheets:
        for col in ws.columns:
            max_len = max((len(str(c.value or "")) for c in col), default=8)
            ws.column_dimensions[col[0].column_letter].width = min(48, max(10, max_len + 3))

    wb.save(str(out_file))
    progress(100, f"Exported {len(tables)} table(s) to Excel")
    return {"outputs": [str(out_file)], "tableCount": len(tables), "outputSize": out_file.stat().st_size}


def pdf_to_ppt(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Convert PDF pages into a PowerPoint (.pptx) presentation (editable elements or slide images)."""
    opts = options or {}
    mode = opts.get("mode", "editable")  # editable | slides
    pages_expr = opts.get("pages", "all")

    out_file = unique_path(Path(out_path))
    doc = open_pdf_with_password(src_path)
    prs = Presentation()
    blank_layout = prs.slide_layouts[6]

    try:
        pages = parse_page_ranges(pages_expr, len(doc), preserve_order=True)
        if not pages:
            raise ValueError("No pages selected.")
        r0 = doc[pages[0]].rect
        prs.slide_width = PptInches(r0.width / 72.0)
        prs.slide_height = PptInches(r0.height / 72.0)

        for idx, pno in enumerate(pages):
            progress(int((idx / len(pages)) * 90), f"Creating slide {idx + 1}/{len(pages)}...")
            page = doc[pno]
            slide = prs.slides.add_slide(blank_layout)

            if mode == "slides":
                pix = page.get_pixmap(dpi=180, alpha=False)
                slide.shapes.add_picture(io.BytesIO(pix.tobytes("png")), 0, 0, width=prs.slide_width, height=prs.slide_height)
                continue

            # Editable mode: place images and text blocks at exact coordinates
            text_dict = page.get_text("dict")
            for block in text_dict.get("blocks", []):
                btype = block.get("type", 0)
                x0, y0, x1, y1 = block.get("bbox", (0, 0, 100, 30))
                left = PptInches(max(0.0, x0 / 72.0))
                top = PptInches(max(0.0, y0 / 72.0))
                width = PptInches(max(0.2, (x1 - x0) / 72.0))
                height = PptInches(max(0.15, (y1 - y0) / 72.0))

                if btype == 1 and block.get("image"):
                    try:
                        slide.shapes.add_picture(io.BytesIO(block["image"]), left, top, width=width, height=height)
                    except Exception:
                        pass
                elif btype == 0:
                    tb = slide.shapes.add_textbox(left, top, width, height)
                    tf = tb.text_frame
                    tf.word_wrap = True
                    for l_idx, line in enumerate(block.get("lines", [])):
                        p = tf.paragraphs[0] if l_idx == 0 else tf.add_paragraph()
                        for span in line.get("spans", []):
                            txt = span.get("text", "")
                            if not txt:
                                continue
                            run = p.add_run()
                            run.text = txt
                            run.font.size = PptPt(max(6.0, min(64.0, float(span.get("size", 12.0)))))
                            flags = int(span.get("flags", 0))
                            run.font.bold = bool(flags & 16)
                            run.font.italic = bool(flags & 2)

        prs.save(str(out_file))
    finally:
        doc.close()

    progress(100, "Converted to PowerPoint (.pptx)")
    return {"outputs": [str(out_file)], "outputSize": out_file.stat().st_size}


def pdf_to_images(
    src_path: str | Path,
    out_dir: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Export PDF pages to JPG, PNG, WebP, or single/multi-page TIFF."""
    opts = options or {}
    fmt = opts.get("format", "jpg").lower()  # jpg | png | webp | tiff | multipage_tiff
    dpi = max(72, min(600, int(opts.get("dpi", 150))))
    quality = max(20, min(100, int(opts.get("quality", 90))))
    pages_expr = opts.get("pages", "all")
    create_zip = bool(opts.get("createZip", False))

    src = Path(src_path)
    out_root = Path(out_dir)
    out_root.mkdir(parents=True, exist_ok=True)
    doc = open_pdf_with_password(src)
    outputs: list[Path] = []
    try:
        pages = parse_page_ranges(pages_expr, len(doc), preserve_order=True)
        if not pages:
            raise ValueError("No pages selected.")

        if fmt == "multipage_tiff":
            pil_frames: list[Image.Image] = []
            for idx, pno in enumerate(pages):
                progress(int((idx / len(pages)) * 85), f"Rendering page {pno + 1}...")
                pix = doc[pno].get_pixmap(dpi=dpi, alpha=False)
                pil_frames.append(Image.frombytes("RGB", [pix.width, pix.height], pix.samples))
            out_file = unique_path(out_root / f"{src.stem}.tiff")
            pil_frames[0].save(
                out_file,
                format="TIFF",
                save_all=True,
                append_images=pil_frames[1:],
                compression="tiff_lzw",
                dpi=(dpi, dpi),
            )
            outputs.append(out_file)
        else:
            ext = "jpg" if fmt == "jpg" else ("tiff" if fmt == "tiff" else fmt)
            pil_fmt = "JPEG" if ext == "jpg" else ext.upper()
            for idx, pno in enumerate(pages):
                progress(int((idx / len(pages)) * 90), f"Exporting page {pno + 1} as {ext.upper()}...")
                pix = doc[pno].get_pixmap(dpi=dpi, alpha=(ext == "png"))
                mode = "RGBA" if pix.alpha else "RGB"
                im = Image.frombytes(mode, [pix.width, pix.height], pix.samples)
                out_file = unique_path(out_root / f"{src.stem}_page_{pno + 1}.{ext}")
                save_kwargs: dict[str, Any] = {"dpi": (dpi, dpi)}
                if ext in {"jpg", "webp"}:
                    save_kwargs["quality"] = quality
                im.save(out_file, format=pil_fmt, **save_kwargs)
                outputs.append(out_file)
    finally:
        doc.close()

    zip_file = make_zip(outputs, unique_path(out_root / f"{src.stem}_images.zip")) if (create_zip and len(outputs) > 1) else None
    progress(100, f"Exported {len(outputs)} image file(s)")
    return {"outputs": [str(p) for p in outputs], "zipPath": str(zip_file) if zip_file else None}


def pdf_to_text(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Extract text from PDF in reading order or layout-preserving mode."""
    opts = options or {}
    layout_mode = bool(opts.get("preserveLayout", False))
    include_headers = bool(opts.get("pageHeaders", True))
    pages_expr = opts.get("pages", "all")

    out_file = unique_path(Path(out_path))
    doc = open_pdf_with_password(src_path)
    chunks: list[str] = []
    try:
        pages = parse_page_ranges(pages_expr, len(doc), preserve_order=True)
        for idx, pno in enumerate(pages):
            progress(int((idx / max(1, len(pages))) * 90), f"Extracting text from page {pno + 1}...")
            page = doc[pno]
            txt = page.get_text("text", sort=not layout_mode)
            if include_headers:
                chunks.append(f"=== Page {pno + 1} ===\n{txt.rstrip()}")
            else:
                chunks.append(txt.rstrip())
        full_text = "\n\n".join(chunks)
        out_file.write_text(full_text, encoding="utf-8")
    finally:
        doc.close()

    progress(100, "Text extracted")
    return {
        "outputs": [str(out_file)],
        "textPreview": full_text[:10000],
        "outputSize": out_file.stat().st_size,
    }
