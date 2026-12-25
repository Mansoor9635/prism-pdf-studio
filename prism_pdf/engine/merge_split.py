"""Merge, Alternate & Mix, Organize, Delete Pages, Extract Pages, and all 6 Split tools."""

from __future__ import annotations

import re
from pathlib import Path
from typing import Any

import pymupdf
from PIL import Image, ImageOps

from .common import (
    PAGE_SIZES_PT,
    ProgressCallback,
    format_output_pattern,
    make_zip,
    noop_progress,
    open_pdf_with_password,
    parse_page_ranges,
    safe_filename,
    unique_path,
)

IMAGE_EXTS = {".png", ".jpg", ".jpeg", ".webp", ".bmp", ".tif", ".tiff", ".gif"}


def _open_as_pdf_doc(path: str | Path) -> pymupdf.Document:
    """Open either a PDF or an image file as an in-memory PyMuPDF Document."""
    p = Path(path)
    if p.suffix.lower() in IMAGE_EXTS:
        doc = pymupdf.open()
        with Image.open(p) as im:
            im = ImageOps.exif_transpose(im)
            frames = getattr(im, "n_frames", 1)
            for frame_idx in range(frames):
                if frames > 1:
                    im.seek(frame_idx)
                rgb = im.convert("RGB")
                import io
                buf = io.BytesIO()
                rgb.save(buf, format="PNG")
                w_pt = rgb.width * 72.0 / 96.0
                h_pt = rgb.height * 72.0 / 96.0
                page = doc.new_page(width=w_pt, height=h_pt)
                page.insert_image(page.rect, stream=buf.getvalue())
        return doc
    return open_pdf_with_password(p)


def _normalize_or_insert_page(
    out_doc: pymupdf.Document,
    src_doc: pymupdf.Document,
    page_idx: int,
    target_size: tuple[float, float] | None = None,
    rotation: int = 0,
) -> int:
    src_page = src_doc[page_idx]
    if target_size is None and rotation == 0:
        out_doc.insert_pdf(src_doc, from_page=page_idx, to_page=page_idx)
        return len(out_doc) - 1

    rect = src_page.rect
    tw, th = target_size if target_size else (rect.width, rect.height)
    if rotation % 180 == 90 and target_size is None:
        tw, th = th, tw
    dst_page = out_doc.new_page(width=tw, height=th)
    dst_page.show_pdf_page(dst_page.rect, src_doc, page_idx, rotate=rotation)
    return len(out_doc) - 1


def _stamp_footer_label(page: pymupdf.Page, text: str) -> None:
    if not text:
        return
    rect = page.rect
    box = pymupdf.Rect(24, rect.height - 26, rect.width - 24, rect.height - 8)
    page.insert_textbox(
        box,
        text,
        fontsize=8.5,
        fontname="helv",
        color=(0.35, 0.38, 0.45),
        align=pymupdf.TEXT_ALIGN_CENTER,
    )


def merge_pdfs(
    items: list[dict[str, Any] | str],
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Merge PDFs and images with Sejda options (bookmarks, TOC, double-sided, normalize size, forms)."""
    opts = options or {}
    double_sided = bool(opts.get("doubleSided", False))
    same_size = bool(opts.get("sameSize", False))
    first_is_cover = bool(opts.get("firstIsCover", False))
    add_filename_footer = bool(opts.get("addFilenameFooter", False))
    bookmarks_mode = opts.get("bookmarksMode", "keep_all")  # keep_all | discard | one_each | nested
    toc_mode = opts.get("tocMode", "none")  # none | filenames | titles
    form_mode = opts.get("formMode", "rename")  # discard | merge | rename | flatten

    norm_items: list[dict[str, Any]] = []
    for it in items:
        if isinstance(it, str):
            norm_items.append({"path": it, "pages": "all"})
        else:
            norm_items.append({"path": it["path"], "pages": it.get("pages", "all")})

    if not norm_items:
        raise ValueError("Please add at least one PDF or image file to merge.")

    out_file = unique_path(Path(out_path))
    out_doc = pymupdf.open()
    combined_toc: list[list[Any]] = []
    toc_entries: list[tuple[str, int]] = []
    target_size: tuple[float, float] | None = None

    total_items = len(norm_items)
    opened_docs: list[tuple[Path, pymupdf.Document, list[int]]] = []
    try:
        for idx, item in enumerate(norm_items):
            p = Path(item["path"])
            doc = _open_as_pdf_doc(p)
            pages = parse_page_ranges(item.get("pages", "all"), len(doc), preserve_order=True)
            if not pages:
                doc.close()
                continue
            if same_size and target_size is None:
                r0 = doc[pages[0]].rect
                target_size = (r0.width, r0.height)
            opened_docs.append((p, doc, pages))

        if not opened_docs:
            raise ValueError("No pages selected to merge.")

        # Reserve page(s) for TOC if enabled (shifted later)
        toc_offset = 1 if toc_mode != "none" else 0
        if toc_offset:
            first_rect = opened_docs[0][1][opened_docs[0][2][0]].rect
            tw, th = target_size if target_size else (first_rect.width, first_rect.height)
            out_doc.new_page(width=tw, height=th)

        for idx, (p, src_doc, pages) in enumerate(opened_docs):
            progress(int((idx / max(1, len(opened_docs))) * 85), f"Merging {p.name}...")
            start_page_1based = len(out_doc) + 1

            # Handle forms before insertion if discard/flatten/rename
            if form_mode == "discard":
                for pno in pages:
                    pg_obj = src_doc[pno]
                    for w in list(pg_obj.widgets() or []):
                        pg_obj.delete_widget(w)
            elif form_mode == "flatten":
                src_doc.bake(annots=False, widgets=True)
            elif form_mode == "rename":
                prefix = f"doc{idx}_"
                for pno in pages:
                    pg_obj = src_doc[pno]
                    for w in list(pg_obj.widgets() or []):
                        if w.field_name:
                            w.field_name = prefix + w.field_name
                            w.update()

            doc_title = (src_doc.metadata or {}).get("title") or p.stem
            toc_label = p.stem if toc_mode == "filenames" else doc_title
            if not (first_is_cover and idx == 0):
                toc_entries.append((toc_label, start_page_1based))

            page_map: dict[int, int] = {}
            for pno in pages:
                new_idx = _normalize_or_insert_page(out_doc, src_doc, pno, target_size=target_size)
                page_map[pno + 1] = new_idx + 1
                if add_filename_footer:
                    _stamp_footer_label(out_doc[new_idx], p.name)

            if double_sided and len(pages) % 2 == 1 and idx < len(opened_docs) - 1:
                last_rect = out_doc[-1].rect
                out_doc.new_page(width=last_rect.width, height=last_rect.height)

            # Bookmarks handling
            src_toc = src_doc.get_toc(simple=True) or []
            if bookmarks_mode == "keep_all":
                for lvl, title, pg in src_toc:
                    if pg in page_map:
                        combined_toc.append([lvl, title, page_map[pg]])
            elif bookmarks_mode == "one_each":
                combined_toc.append([1, p.stem, start_page_1based])
            elif bookmarks_mode == "nested":
                combined_toc.append([1, p.stem, start_page_1based])
                for lvl, title, pg in src_toc:
                    if pg in page_map:
                        combined_toc.append([min(6, lvl + 1), title, page_map[pg]])

        # Render TOC page if requested
        if toc_offset:
            toc_page = out_doc[0]
            y = 64.0
            toc_page.insert_text((56, y), "Table of Contents", fontsize=20, fontname="helv", color=(0.08, 0.12, 0.22))
            y += 32.0
            for label, target_pg in toc_entries:
                if y > toc_page.rect.height - 56:
                    break
                line_rect = pymupdf.Rect(56, y - 12, toc_page.rect.width - 56, y + 6)
                toc_page.insert_text((56, y), label[:72], fontsize=11, fontname="helv", color=(0.12, 0.22, 0.45))
                toc_page.insert_text((toc_page.rect.width - 80, y), str(target_pg), fontsize=11, fontname="helv", color=(0.3, 0.35, 0.45))
                toc_page.insert_link({"kind": pymupdf.LINK_GOTO, "from": line_rect, "page": target_pg - 1})
                y += 22.0
            combined_toc.insert(0, [1, "Table of Contents", 1])

        if combined_toc and bookmarks_mode != "discard":
            out_doc.set_toc(combined_toc)

        progress(95, "Saving merged PDF...")
        out_doc.save(str(out_file), garbage=3, deflate=True)
        out_pages = len(out_doc)
    finally:
        out_doc.close()
        for _, d, _ in opened_docs:
            d.close()

    progress(100, "Merge completed")
    return {
        "outputs": [str(out_file)],
        "pageCount": out_pages,
        "outputSize": out_file.stat().st_size,
    }


def alternate_mix(
    items: list[dict[str, Any] | str],
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Interleave pages from 2+ documents with optional per-doc reverse & step count."""
    opts = options or {}
    if len(items) < 2:
        raise ValueError("Alternate & Mix requires at least 2 PDF files.")

    norm_items = []
    for idx, it in enumerate(items):
        if isinstance(it, str):
            norm_items.append({"path": it, "reverse": bool(opts.get("reverseSecond") and idx == 1), "step": int(opts.get("step", 1))})
        else:
            norm_items.append({
                "path": it["path"],
                "reverse": bool(it.get("reverse", False)),
                "step": max(1, int(it.get("step", opts.get("step", 1)))),
            })

    out_file = unique_path(Path(out_path))
    out_doc = pymupdf.open()
    queues: list[tuple[pymupdf.Document, list[int], int]] = []
    try:
        for it in norm_items:
            doc = open_pdf_with_password(it["path"])
            order = list(range(len(doc)))
            if it["reverse"]:
                order.reverse()
            queues.append((doc, order, it["step"]))

        total_pages = sum(len(q[1]) for q in queues)
        written = 0
        pointers = [0] * len(queues)
        while any(pointers[i] < len(queues[i][1]) for i in range(len(queues))):
            for i, (doc, order, step) in enumerate(queues):
                for _ in range(step):
                    if pointers[i] < len(order):
                        pno = order[pointers[i]]
                        out_doc.insert_pdf(doc, from_page=pno, to_page=pno)
                        pointers[i] += 1
                        written += 1
                        if total_pages:
                            progress(int((written / total_pages) * 90), f"Mixing page {written}/{total_pages}...")

        out_doc.save(str(out_file), garbage=3, deflate=True)
        out_pages = len(out_doc)
    finally:
        out_doc.close()
        for doc, _, _ in queues:
            doc.close()

    progress(100, "Alternate & Mix completed")
    return {"outputs": [str(out_file)], "pageCount": out_pages, "outputSize": out_file.stat().st_size}


def organize_pages(
    specs: list[dict[str, Any]],
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Build a PDF from an arbitrary list of page specs (reorder, rotate, duplicate, blank, multi-source)."""
    if not specs:
        raise ValueError("No pages specified.")
    out_file = unique_path(Path(out_path))
    out_doc = pymupdf.open()
    opened: dict[str, pymupdf.Document] = {}
    default_size = PAGE_SIZES_PT.get((options or {}).get("blankSize", "A4"), PAGE_SIZES_PT["A4"])
    try:
        total = len(specs)
        for idx, sp in enumerate(specs):
            progress(int((idx / max(1, total)) * 90), f"Assembling page {idx + 1}/{total}...")
            if sp.get("blank") or sp.get("sourcePath") == "__blank__":
                w = float(sp.get("width") or (out_doc[-1].rect.width if len(out_doc) else default_size[0]))
                h = float(sp.get("height") or (out_doc[-1].rect.height if len(out_doc) else default_size[1]))
                out_doc.new_page(width=w, height=h)
            else:
                src_path = sp["sourcePath"]
                if src_path not in opened:
                    opened[src_path] = _open_as_pdf_doc(src_path)
                src_doc = opened[src_path]
                pno = int(sp["pageIndex"])
                rot = int(sp.get("rotation", 0)) % 360
                if 0 <= pno < len(src_doc):
                    new_idx = _normalize_or_insert_page(out_doc, src_doc, pno, rotation=0)
                    if rot:
                        page = out_doc[new_idx]
                        page.set_rotation((page.rotation + rot) % 360)

        out_doc.save(str(out_file), garbage=3, deflate=True)
        out_pages = len(out_doc)
    finally:
        out_doc.close()
        for d in opened.values():
            d.close()

    progress(100, "Document organized")
    return {"outputs": [str(out_file)], "pageCount": out_pages, "outputSize": out_file.stat().st_size}


def delete_pages(
    src_path: str | Path,
    pages_expr: str | list[int],
    out_path: str | Path,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Delete specified pages (1-based expr or 0-based list) from a PDF."""
    doc = open_pdf_with_password(src_path)
    out_file = unique_path(Path(out_path))
    try:
        total = len(doc)
        if isinstance(pages_expr, str):
            to_del = set(parse_page_ranges(pages_expr, total))
        else:
            to_del = {int(i) for i in pages_expr if 0 <= int(i) < total}
        keep = [i for i in range(total) if i not in to_del]
        if not keep:
            raise ValueError("Cannot delete all pages from the document.")
        progress(50, f"Removing {len(to_del)} page(s)...")
        doc.select(keep)
        doc.save(str(out_file), garbage=3, deflate=True)
        out_pages = len(doc)
    finally:
        doc.close()
    progress(100, "Pages deleted")
    return {"outputs": [str(out_file)], "pageCount": out_pages, "outputSize": out_file.stat().st_size}


def extract_pages(
    src_path: str | Path,
    pages_expr: str | list[int],
    out_dir: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Extract selected pages into a single PDF or separate PDFs per page."""
    opts = options or {}
    separate = bool(opts.get("separateFiles", False))
    create_zip = bool(opts.get("createZip", False))
    src = Path(src_path)
    doc = open_pdf_with_password(src)
    outputs: list[Path] = []
    try:
        total = len(doc)
        if isinstance(pages_expr, str):
            selected = parse_page_ranges(pages_expr, total, preserve_order=True)
        else:
            selected = [int(i) for i in pages_expr if 0 <= int(i) < total]
        if not selected:
            raise ValueError("No valid pages selected to extract.")

        out_root = Path(out_dir)
        out_root.mkdir(parents=True, exist_ok=True)
        if not separate:
            out_file = unique_path(out_root / f"{src.stem}_extracted.pdf")
            out_doc = pymupdf.open()
            for idx, pno in enumerate(selected):
                progress(int((idx / len(selected)) * 90), f"Extracting page {pno + 1}...")
                out_doc.insert_pdf(doc, from_page=pno, to_page=pno)
            out_doc.save(str(out_file), garbage=3, deflate=True)
            out_doc.close()
            outputs.append(out_file)
        else:
            for idx, pno in enumerate(selected):
                progress(int((idx / len(selected)) * 90), f"Extracting page {pno + 1}...")
                out_file = unique_path(out_root / f"{src.stem}_page_{pno + 1}.pdf")
                out_doc = pymupdf.open()
                out_doc.insert_pdf(doc, from_page=pno, to_page=pno)
                out_doc.save(str(out_file), garbage=3, deflate=True)
                out_doc.close()
                outputs.append(out_file)
    finally:
        doc.close()

    zip_file = None
    if create_zip and len(outputs) > 1:
        zip_file = make_zip(outputs, unique_path(Path(out_dir) / f"{src.stem}_extracted.zip"))
    progress(100, "Pages extracted")
    return {
        "outputs": [str(p) for p in outputs],
        "zipPath": str(zip_file) if zip_file else None,
    }


def split_by_pages(
    src_path: str | Path,
    out_dir: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Split PDF by pages: every_page, select_pages (scissors), every_x, every_even, or custom ranges."""
    opts = options or {}
    mode = opts.get("mode", "every_page")  # every_page | select_pages | every_x | every_even | ranges
    pattern = opts.get("namePattern", "[BASENAME]-[CURRENTPAGE]")
    discard_bookmarks = bool(opts.get("discardBookmarks", False))
    create_zip = bool(opts.get("createZip", False))

    src = Path(src_path)
    doc = open_pdf_with_password(src)
    out_root = Path(out_dir)
    out_root.mkdir(parents=True, exist_ok=True)
    outputs: list[Path] = []
    try:
        total = len(doc)
        chunks: list[list[int]] = []

        if mode == "every_page":
            chunks = [[i] for i in range(total)]
        elif mode == "every_x":
            step = max(1, int(opts.get("everyX", 2)))
            chunks = [list(range(i, min(total, i + step))) for i in range(0, total, step)]
        elif mode == "every_even":
            chunks = [list(range(i, min(total, i + 2))) for i in range(0, total, 2)]
        elif mode == "select_pages":
            # splitAfter is list of 1-based page numbers after which a split occurs
            breaks = sorted({int(b) for b in (opts.get("splitAfter") or []) if 1 <= int(b) < total})
            start = 0
            for b in breaks:
                chunks.append(list(range(start, b)))
                start = b
            if start < total:
                chunks.append(list(range(start, total)))
        elif mode == "ranges":
            range_str = opts.get("ranges", "all")
            for token in (range_str or "all").split(","):
                part = parse_page_ranges(token.strip(), total, preserve_order=True)
                if part:
                    chunks.append(part)
        else:
            chunks = [[i] for i in range(total)]

        if not chunks:
            raise ValueError("No page splits configured.")

        for idx, chunk in enumerate(chunks, start=1):
            progress(int((idx / len(chunks)) * 90), f"Writing split part {idx}/{len(chunks)}...")
            fname = format_output_pattern(pattern, src.stem, idx, chunk[0] + 1, total)
            out_file = unique_path(out_root / fname)
            part_doc = pymupdf.open()
            for pno in chunk:
                part_doc.insert_pdf(doc, from_page=pno, to_page=pno)
            if discard_bookmarks:
                part_doc.set_toc([])
            part_doc.save(str(out_file), garbage=3, deflate=True)
            part_doc.close()
            outputs.append(out_file)
    finally:
        doc.close()

    zip_file = make_zip(outputs, unique_path(out_root / f"{src.stem}_split.zip")) if (create_zip and len(outputs) > 1) else None
    progress(100, f"Created {len(outputs)} split PDF(s)")
    return {"outputs": [str(p) for p in outputs], "zipPath": str(zip_file) if zip_file else None}


def split_by_bookmarks(
    src_path: str | Path,
    out_dir: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Split PDF by bookmark outline levels."""
    opts = options or {}
    target_level = int(opts.get("level", 1))  # 1, 2, or 0 for all
    pattern = opts.get("namePattern", "[INDEX]-[BOOKMARK_TITLE]")
    create_zip = bool(opts.get("createZip", False))

    src = Path(src_path)
    doc = open_pdf_with_password(src)
    out_root = Path(out_dir)
    out_root.mkdir(parents=True, exist_ok=True)
    outputs: list[Path] = []
    try:
        total = len(doc)
        toc = doc.get_toc(simple=True) or []
        filtered = [
            (lvl, title, max(1, min(total, pg)))
            for lvl, title, pg in toc
            if target_level == 0 or lvl == target_level
        ]
        if not filtered:
            raise ValueError("No bookmarks found at the selected outline level.")

        ranges: list[tuple[str, int, int]] = []
        for idx, (_lvl, title, start_pg) in enumerate(filtered):
            next_pg = filtered[idx + 1][2] if idx + 1 < len(filtered) else total + 1
            end_pg = max(start_pg, next_pg - 1)
            ranges.append((title, start_pg - 1, end_pg - 1))

        for idx, (title, s0, e0) in enumerate(ranges, start=1):
            progress(int((idx / len(ranges)) * 90), f"Splitting bookmark: {title}...")
            fname = format_output_pattern(pattern, src.stem, idx, s0 + 1, total, bookmark=title)
            out_file = unique_path(out_root / fname)
            part = pymupdf.open()
            part.insert_pdf(doc, from_page=s0, to_page=e0)
            part.save(str(out_file), garbage=3, deflate=True)
            part.close()
            outputs.append(out_file)
    finally:
        doc.close()

    zip_file = make_zip(outputs, unique_path(out_root / f"{src.stem}_bookmarks_split.zip")) if (create_zip and len(outputs) > 1) else None
    progress(100, f"Split into {len(outputs)} bookmark chapters")
    return {"outputs": [str(p) for p in outputs], "zipPath": str(zip_file) if zip_file else None}


def split_in_half(
    src_path: str | Path,
    out_path: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Split two-page scans down the middle (vertical or horizontal, LTR or RTL)."""
    opts = options or {}
    direction = opts.get("direction", "vertical")  # vertical | horizontal
    rtl = bool(opts.get("rtl", False))
    ratio = max(0.15, min(0.85, float(opts.get("splitRatio", 0.5))))
    exclude_expr = opts.get("excludePages", "")

    src = Path(src_path)
    doc = open_pdf_with_password(src)
    out_file = unique_path(Path(out_path))
    out_doc = pymupdf.open()
    try:
        total = len(doc)
        excluded = set(parse_page_ranges(exclude_expr, total)) if exclude_expr.strip() else set()
        for i in range(total):
            progress(int((i / max(1, total)) * 90), f"Splitting page {i + 1}/{total}...")
            page = doc[i]
            if i in excluded:
                out_doc.insert_pdf(doc, from_page=i, to_page=i)
                continue
            r = page.rect
            if direction == "horizontal":
                split_y = r.y0 + r.height * ratio
                top_rect = pymupdf.Rect(r.x0, r.y0, r.x1, split_y)
                bot_rect = pymupdf.Rect(r.x0, split_y, r.x1, r.y1)
                halves = [bot_rect, top_rect] if rtl else [top_rect, bot_rect]
            else:
                split_x = r.x0 + r.width * ratio
                left_rect = pymupdf.Rect(r.x0, r.y0, split_x, r.y1)
                right_rect = pymupdf.Rect(split_x, r.y0, r.x1, r.y1)
                halves = [right_rect, left_rect] if rtl else [left_rect, right_rect]

            for clip in halves:
                np = out_doc.new_page(width=clip.width, height=clip.height)
                np.show_pdf_page(np.rect, doc, i, clip=clip)

        out_doc.save(str(out_file), garbage=3, deflate=True)
        out_pages = len(out_doc)
    finally:
        out_doc.close()
        doc.close()

    progress(100, "Split in half completed")
    return {"outputs": [str(out_file)], "pageCount": out_pages, "outputSize": out_file.stat().st_size}


def split_by_size(
    src_path: str | Path,
    out_dir: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Split a PDF into parts staying under max_size_mb (or max_size_kb)."""
    opts = options or {}
    max_mb = float(opts.get("maxSizeMb", 5.0))
    max_bytes = max(4 * 1024, int(opts.get("maxSizeBytes") or max_mb * 1024 * 1024))
    create_zip = bool(opts.get("createZip", False))

    src = Path(src_path)
    doc = open_pdf_with_password(src)
    out_root = Path(out_dir)
    out_root.mkdir(parents=True, exist_ok=True)
    outputs: list[Path] = []
    try:
        total = len(doc)
        current_pages: list[int] = []
        part_idx = 1

        def flush_chunk(pages: list[int], idx: int) -> Path:
            p = unique_path(out_root / f"{src.stem}_part_{idx}.pdf")
            d = pymupdf.open()
            for pg in pages:
                d.insert_pdf(doc, from_page=pg, to_page=pg)
            d.save(str(p), garbage=3, deflate=True)
            d.close()
            return p

        for i in range(total):
            progress(int((i / max(1, total)) * 90), f"Packing page {i + 1}/{total}...")
            test_pages = current_pages + [i]
            probe = pymupdf.open()
            for pg in test_pages:
                probe.insert_pdf(doc, from_page=pg, to_page=pg)
            buf = probe.tobytes(garbage=3, deflate=True)
            probe.close()

            if len(buf) > max_bytes and current_pages:
                outputs.append(flush_chunk(current_pages, part_idx))
                part_idx += 1
                current_pages = [i]
            else:
                current_pages = test_pages

        if current_pages:
            outputs.append(flush_chunk(current_pages, part_idx))
    finally:
        doc.close()

    zip_file = make_zip(outputs, unique_path(out_root / f"{src.stem}_size_split.zip")) if (create_zip and len(outputs) > 1) else None
    progress(100, f"Split into {len(outputs)} file(s)")
    return {"outputs": [str(p) for p in outputs], "zipPath": str(zip_file) if zip_file else None}


def _extract_page_split_key(
    page: pymupdf.Page,
    rect_norm: dict[str, float] | None = None,
    regex_pattern: str | None = None,
) -> str:
    if rect_norm:
        pr = page.rect
        clip = pymupdf.Rect(
            pr.x0 + rect_norm["x"] * pr.width,
            pr.y0 + rect_norm["y"] * pr.height,
            pr.x0 + (rect_norm["x"] + rect_norm["w"]) * pr.width,
            pr.y0 + (rect_norm["y"] + rect_norm["h"]) * pr.height,
        )
        txt = page.get_text("text", clip=clip).strip()
    else:
        txt = page.get_text("text").strip()

    if regex_pattern:
        m = re.search(regex_pattern, txt, flags=re.MULTILINE)
        return m.group(1) if (m and m.lastindex) else (m.group(0) if m else "")
    first_line = txt.splitlines()[0].strip() if txt else ""
    return first_line


def preview_split_by_text(
    src_path: str | Path,
    rect_norm: dict[str, float] | None = None,
    regex_pattern: str | None = None,
) -> list[dict[str, Any]]:
    doc = open_pdf_with_password(src_path)
    try:
        rows = []
        prev_key = None
        for i in range(len(doc)):
            key = _extract_page_split_key(doc[i], rect_norm, regex_pattern)
            starts_new = (i == 0) or (bool(key) and key != prev_key)
            if key:
                prev_key = key
            rows.append({"page": i + 1, "key": key, "startsNewDoc": starts_new})
        return rows
    finally:
        doc.close()


def split_by_text(
    src_path: str | Path,
    out_dir: str | Path,
    options: dict[str, Any] | None = None,
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Split PDF whenever extracted text in a region or regex pattern changes."""
    opts = options or {}
    rect_norm = opts.get("rectNorm")
    regex_pattern = opts.get("regex") or None
    create_zip = bool(opts.get("createZip", False))

    src = Path(src_path)
    doc = open_pdf_with_password(src)
    out_root = Path(out_dir)
    out_root.mkdir(parents=True, exist_ok=True)
    outputs: list[Path] = []
    try:
        groups: list[tuple[str, list[int]]] = []
        cur_key = ""
        cur_pages: list[int] = []
        total = len(doc)
        for i in range(total):
            progress(int((i / max(1, total)) * 60), f"Scanning page {i + 1}/{total}...")
            key = _extract_page_split_key(doc[i], rect_norm, regex_pattern)
            if i == 0:
                cur_key = key or f"{src.stem}_1"
                cur_pages = [0]
            elif key and key != cur_key:
                groups.append((cur_key, cur_pages))
                cur_key = key
                cur_pages = [i]
            else:
                cur_pages.append(i)
        if cur_pages:
            groups.append((cur_key, cur_pages))

        for idx, (label, pages) in enumerate(groups, start=1):
            progress(60 + int((idx / len(groups)) * 35), f"Writing {label}...")
            safe = safe_filename(label, f"{src.stem}_{idx}")[:60]
            out_file = unique_path(out_root / f"{safe}.pdf")
            part = pymupdf.open()
            for pno in pages:
                part.insert_pdf(doc, from_page=pno, to_page=pno)
            part.save(str(out_file), garbage=3, deflate=True)
            part.close()
            outputs.append(out_file)
    finally:
        doc.close()

    zip_file = make_zip(outputs, unique_path(out_root / f"{src.stem}_text_split.zip")) if (create_zip and len(outputs) > 1) else None
    progress(100, f"Split into {len(outputs)} documents by text")
    return {"outputs": [str(p) for p in outputs], "zipPath": str(zip_file) if zip_file else None}
