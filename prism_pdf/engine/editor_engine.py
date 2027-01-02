"""Interactive PDF Editor, Fill & Sign, Create Forms (+ Auto-Detect), Find & Replace, Attachments."""

from __future__ import annotations

import base64
import re
from pathlib import Path
from typing import Any

import pymupdf

from .common import (
    PAGE_SIZES_PT,
    ProgressCallback,
    hex_to_rgb01,
    int_color_to_hex,
    noop_progress,
    open_pdf_with_password,
    unique_path,
)
from .font_manager import (
    POPULAR_BUILTINS,
    extract_pdf_font_bytes,
    font_bytes_support_text,
    get_windows_font_path,
    inspect_document_fonts,
    resolve_span_font,
)

WIDGET_TYPE_TO_NAME = {
    pymupdf.PDF_WIDGET_TYPE_TEXT: "text",
    pymupdf.PDF_WIDGET_TYPE_CHECKBOX: "checkbox",
    pymupdf.PDF_WIDGET_TYPE_RADIOBUTTON: "radio",
    pymupdf.PDF_WIDGET_TYPE_COMBOBOX: "dropdown",
    pymupdf.PDF_WIDGET_TYPE_LISTBOX: "dropdown",
    pymupdf.PDF_WIDGET_TYPE_SIGNATURE: "signature",
    pymupdf.PDF_WIDGET_TYPE_BUTTON: "button",
}


def _decode_data_url(data_url: str) -> bytes:
    if "," in data_url and data_url.startswith("data:"):
        _, b64 = data_url.split(",", 1)
        return base64.b64decode(b64)
    return base64.b64decode(data_url)


def get_page_editor_data(
    src_path: str | Path,
    page_index: int = 0,
    open_doc: pymupdf.Document | None = None,
) -> dict[str, Any]:
    """Inspect a page for the interactive PDF Editor: text spans, links, annots, widgets, images, attachments."""
    owns_doc = open_doc is None
    doc = open_pdf_with_password(src_path) if owns_doc else open_doc
    try:
        total = len(doc)
        idx = max(0, min(total - 1, int(page_index)))
        page = doc[idx]
        rect = page.rect

        doc_fonts = inspect_document_fonts(doc)
        spans_out: list[dict[str, Any]] = []
        d = page.get_text("dict")
        span_counter = 0
        ox, oy = float(rect.x0), float(rect.y0)

        for b in d.get("blocks", []):
            if b.get("type") != 0:
                continue
            for ln in b.get("lines", []):
                # Merge contiguous kerning spans on the same line with matching style
                merged_groups: list[dict[str, Any]] = []
                for sp in ln.get("spans", []):
                    txt = sp.get("text", "")
                    if not txt:
                        continue
                    sb = list(sp.get("bbox", [0, 0, 0, 0]))
                    orig = list(sp.get("origin", [sb[0], sb[3]]))
                    flags = int(sp.get("flags", 0))
                    raw_font = str(sp.get("font", "Helvetica"))
                    size = round(float(sp.get("size", 11.0)), 2)
                    resolved = resolve_span_font(raw_font, flags, doc_fonts)
                    color = int_color_to_hex(int(sp.get("color", 0)))

                    if merged_groups:
                        prev = merged_groups[-1]
                        gap = sb[0] - prev["rawBbox"][2]
                        same_style = (
                            abs(prev["size"] - size) <= 0.8
                            and prev["resolved"]["fontId"] == resolved["fontId"]
                            and prev["resolved"]["bold"] == resolved["bold"]
                            and prev["resolved"]["italic"] == resolved["italic"]
                            and prev["color"] == color
                            and -size * 0.45 <= gap <= size * 1.25
                        )
                        if same_style:
                            spacer = " " if (gap > size * 0.14 and not prev["text"].endswith(" ") and not txt.startswith(" ")) else ""
                            prev["text"] += spacer + txt
                            prev["rawBbox"][0] = min(prev["rawBbox"][0], sb[0])
                            prev["rawBbox"][1] = min(prev["rawBbox"][1], sb[1])
                            prev["rawBbox"][2] = max(prev["rawBbox"][2], sb[2])
                            prev["rawBbox"][3] = max(prev["rawBbox"][3], sb[3])
                            continue

                    if not txt.strip():
                        continue
                    merged_groups.append({
                        "text": txt,
                        "rawBbox": [float(v) for v in sb],
                        "rawOrigin": [float(v) for v in orig],
                        "size": size,
                        "rawFont": raw_font,
                        "resolved": resolved,
                        "color": color,
                        "ascender": float(sp.get("ascender", 0.85)),
                        "descender": float(sp.get("descender", -0.2)),
                    })

                for grp in merged_groups:
                    if not grp["text"].strip():
                        continue
                    span_counter += 1
                    rb = grp["rawBbox"]
                    ro = grp["rawOrigin"]
                    rs = grp["resolved"]
                    rel_bbox = [round(rb[0] - ox, 2), round(rb[1] - oy, 2), round(rb[2] - ox, 2), round(rb[3] - oy, 2)]
                    baseline_offset = round((ro[1] - oy) - rel_bbox[1], 2)
                    spans_out.append({
                        "id": f"sp_{idx}_{span_counter}",
                        "text": grp["text"],
                        "bbox": rel_bbox,
                        "pdfBbox": [round(v, 2) for v in rb],
                        "origin": [round(ro[0], 2), round(ro[1], 2)],
                        "baselineOffset": baseline_offset,
                        "ascender": round(grp["ascender"], 3),
                        "descender": round(grp["descender"], 3),
                        "size": grp["size"],
                        "font": grp["rawFont"],
                        "fontDisplayName": rs["displayName"],
                        "fontId": rs["fontId"],
                        "systemFamily": rs["systemFamily"],
                        "cssFamily": rs["cssFamily"],
                        "docFontXref": rs["docFontXref"],
                        "isEmbedded": rs["isEmbedded"],
                        "isSubset": rs["isSubset"],
                        "bold": rs["bold"],
                        "italic": rs["italic"],
                        "color": grp["color"],
                    })

        links_out = []
        for l_idx, lnk in enumerate(page.get_links() or []):
            fr = lnk.get("from")
            if fr:
                links_out.append({
                    "id": f"lnk_{idx}_{l_idx}",
                    "bbox": [round(fr.x0, 2), round(fr.y0, 2), round(fr.x1, 2), round(fr.y1, 2)],
                    "uri": lnk.get("uri", ""),
                    "page": (lnk.get("page") + 1) if lnk.get("page") is not None else None,
                })

        widgets_out = []
        for w_idx, w in enumerate(page.widgets() or []):
            wr = w.rect
            w_type = WIDGET_TYPE_TO_NAME.get(w.field_type, "text")
            if w_type == "text" and (w.field_flags & pymupdf.PDF_TX_FIELD_IS_MULTILINE):
                w_type = "multiline"
            widgets_out.append({
                "id": f"w_{idx}_{w_idx}",
                "name": w.field_name or f"field_{w_idx + 1}",
                "type": w_type,
                "bbox": [round(wr.x0, 2), round(wr.y0, 2), round(wr.x1, 2), round(wr.y1, 2)],
                "value": w.field_value if w.field_value is not None else "",
                "options": list(w.choice_values or []) if hasattr(w, "choice_values") and w.choice_values else [],
                "label": w.field_label or "",
            })

        images_out = []
        for img in page.get_images(full=True):
            xref = img[0]
            for r in page.get_image_rects(xref):
                images_out.append({
                    "xref": xref,
                    "bbox": [round(r.x0, 2), round(r.y0, 2), round(r.x1, 2), round(r.y1, 2)],
                })

        annots_out = []
        for a_idx, annot in enumerate(page.annots() or []):
            ar = annot.rect
            annots_out.append({
                "id": f"an_{idx}_{a_idx}",
                "xref": annot.xref,
                "type": annot.type[1] if annot.type and len(annot.type) > 1 else "Other",
                "bbox": [round(ar.x0, 2), round(ar.y0, 2), round(ar.x1, 2), round(ar.y1, 2)],
                "content": (annot.info or {}).get("content", ""),
            })

        attachments = []
        for name in doc.embfile_names():
            info = doc.embfile_info(name)
            attachments.append({
                "name": name,
                "size": int(info.get("size", 0)),
                "desc": info.get("description", ""),
            })

        return {
            "pageIndex": idx,
            "pageCount": total,
            "width": round(rect.width, 2),
            "height": round(rect.height, 2),
            "spans": spans_out,
            "docFonts": doc_fonts,
            "builtinFonts": POPULAR_BUILTINS,
            "links": links_out,
            "widgets": widgets_out,
            "images": images_out,
            "annots": annots_out,
            "attachments": attachments,
        }
    finally:
        if owns_doc:
            doc.close()


def _inverse_rotate_rect(
    rect_pt: list[float],
    page_rect: pymupdf.Rect,
    extra_rotation: int,
) -> pymupdf.Rect:
    """Map a visual rect in view coordinates (with extra clockwise rotation) back to page.rect coords."""
    vx0, vy0, vx1, vy1 = (float(v) for v in rect_pt[:4])
    if vx1 < vx0:
        vx0, vx1 = vx1, vx0
    if vy1 < vy0:
        vy0, vy1 = vy1, vy0
    rot = int(extra_rotation or 0) % 360
    w, h = float(page_rect.width), float(page_rect.height)
    pts = [(vx0, vy0), (vx1, vy0), (vx1, vy1), (vx0, vy1)]
    if rot == 90:
        mapped = [(vy, h - vx) for vx, vy in pts]
    elif rot == 180:
        mapped = [(w - vx, h - vy) for vx, vy in pts]
    elif rot == 270:
        mapped = [(w - vy, vx) for vx, vy in pts]
    else:
        mapped = pts
    xs = [p[0] + page_rect.x0 for p in mapped]
    ys = [p[1] + page_rect.y0 for p in mapped]
    return pymupdf.Rect(min(xs), min(ys), max(xs), max(ys))


def _reconstruct_words_reading_order(words: list[tuple[Any, ...]]) -> str:
    """Join PyMuPDF word tuples into accurate lines, table-friendly tabs, and paragraphs."""
    if not words:
        return ""
    # Tuple layout: (x0, y0, x1, y1, text, block_no, line_no, word_no)
    heights = sorted(max(1.0, float(w[3]) - float(w[1])) for w in words)
    med_h = heights[len(heights) // 2]

    # Cluster into visual horizontal rows using vertical-center proximity
    sorted_by_y = sorted(words, key=lambda w: ((float(w[1]) + float(w[3])) * 0.5, float(w[0])))
    rows: list[list[tuple[Any, ...]]] = []
    for w in sorted_by_y:
        cy = (float(w[1]) + float(w[3])) * 0.5
        wh = max(1.0, float(w[3]) - float(w[1]))
        placed = False
        for row in reversed(rows[-3:]):
            rcy = sum((float(rw[1]) + float(rw[3])) * 0.5 for rw in row) / len(row)
            rh = max(1.0, sum(float(rw[3]) - float(rw[1]) for rw in row) / len(row))
            if abs(cy - rcy) <= max(wh, rh) * 0.48:
                row.append(w)
                placed = True
                break
        if not placed:
            rows.append([w])

    # Sort rows top-to-bottom
    rows.sort(key=lambda r: min(float(w[1]) for w in r))
    lines_out: list[str] = []
    prev_bottom: float | None = None
    for row in rows:
        row.sort(key=lambda w: float(w[0]))
        parts: list[str] = []
        prev_x1: float | None = None
        for w in row:
            txt = str(w[4]).replace("\x00", "")
            if not txt:
                continue
            wx0, wy0, wx1, wy1 = float(w[0]), float(w[1]), float(w[2]), float(w[3])
            wh = max(1.0, wy1 - wy0)
            if parts and prev_x1 is not None:
                gap = wx0 - prev_x1
                # Wide horizontal gap indicates a table column boundary -> tab for Excel pasting
                if gap > max(wh * 1.55, 18.0):
                    parts.append("\t")
                elif gap > max(0.25, wh * 0.08):
                    parts.append(" ")
            parts.append(txt)
            prev_x1 = wx1
        line_str = "".join(parts).rstrip()
        if not line_str:
            continue
        row_top = min(float(w[1]) for w in row)
        row_bot = max(float(w[3]) for w in row)
        if prev_bottom is not None and (row_top - prev_bottom) > med_h * 1.35:
            lines_out.append("")
        lines_out.append(line_str)
        prev_bottom = row_bot

    return "\n".join(lines_out)


def extract_text_in_rects(
    src_path: str | Path,
    page_index: int,
    rects_pt: list[list[float]],
    rotation: int = 0,
    open_doc: pymupdf.Document | None = None,
) -> str:
    """Return accurate Unicode PDF text inside one or more visual selection rectangles."""
    if not rects_pt:
        return ""
    owns_doc = open_doc is None
    doc = open_pdf_with_password(src_path) if owns_doc else open_doc
    try:
        idx = max(0, min(len(doc) - 1, int(page_index)))
        page = doc[idx]
        pr = page.rect
        sel_rects = [_inverse_rotate_rect(r, pr, rotation) for r in rects_pt if len(r) >= 4]
        if not sel_rects:
            return ""
        flags = pymupdf.TEXT_PRESERVE_LIGATURES | pymupdf.TEXT_DEHYPHENATE | pymupdf.TEXT_PRESERVE_WHITESPACE
        all_words = page.get_text("words", flags=flags) or []
        picked: list[tuple[Any, ...]] = []
        for w in all_words:
            wr = pymupdf.Rect(float(w[0]), float(w[1]), float(w[2]), float(w[3]))
            area = max(0.01, wr.get_area())
            cx, cy = (wr.x0 + wr.x1) * 0.5, (wr.y0 + wr.y1) * 0.5
            for sr in sel_rects:
                # Pad rect slightly (1.5pt) so tightly dragged lines never drop ascenders/descenders
                padded = pymupdf.Rect(sr.x0 - 1.5, sr.y0 - 1.5, sr.x1 + 1.5, sr.y1 + 1.5)
                if (padded.x0 <= cx <= padded.x1 and padded.y0 <= cy <= padded.y1) or (padded & wr).get_area() >= area * 0.30:
                    picked.append(w)
                    break
        return _reconstruct_words_reading_order(picked)
    finally:
        if owns_doc:
            doc.close()


def extract_page_text_clean(
    src_path: str | Path,
    page_index: int,
    open_doc: pymupdf.Document | None = None,
) -> str:
    """Return full page text in clean reading order with table-friendly tabs."""
    owns_doc = open_doc is None
    doc = open_pdf_with_password(src_path) if owns_doc else open_doc
    try:
        idx = max(0, min(len(doc) - 1, int(page_index)))
        page = doc[idx]
        flags = pymupdf.TEXT_PRESERVE_LIGATURES | pymupdf.TEXT_DEHYPHENATE | pymupdf.TEXT_PRESERVE_WHITESPACE
        words = page.get_text("words", flags=flags) or []
        if not words:
            return page.get_text("text", sort=True).replace("\x00", "").strip()
        return _reconstruct_words_reading_order(words)
    finally:
        if owns_doc:
            doc.close()


def find_replace_preview(
    src_path: str | Path,
    query: str,
    match_case: bool = False,
    whole_word: bool = False,
) -> dict[str, Any]:
    """Search occurrences of query across all PDF pages."""
    if not query:
        return {"total": 0, "matches": []}
    doc = open_pdf_with_password(src_path)
    matches = []
    try:
        flags = 0 if match_case else re.IGNORECASE
        pat = rf"\b{re.escape(query)}\b" if whole_word else re.escape(query)
        rx = re.compile(pat, flags)
        for pno in range(len(doc)):
            page = doc[pno]
            txt = page.get_text("text")
            count = len(rx.findall(txt))
            if count:
                rects = page.search_for(query)
                if match_case:
                    rects = [r for r in rects if query in page.get_text("text", clip=r)]
                if whole_word:
                    rects = [r for r in rects if rx.search(page.get_text("text", clip=r))]
                matches.append({
                    "page": pno + 1,
                    "count": count,
                    "rects": [[round(r.x0, 1), round(r.y0, 1), round(r.x1, 1), round(r.y1, 1)] for r in rects[:20]],
                })
        return {"total": sum(m["count"] for m in matches), "matches": matches}
    finally:
        doc.close()


def auto_detect_form_fields(src_path: str | Path, page_index: int = 0) -> list[dict[str, Any]]:
    """Auto-detect fillable field candidates from underscores, vector boxes, and bracket checkboxes."""
    doc = open_pdf_with_password(src_path)
    try:
        idx = max(0, min(len(doc) - 1, int(page_index)))
        page = doc[idx]
        suggestions: list[dict[str, Any]] = []
        seen_boxes: list[pymupdf.Rect] = []

        def add_suggestion(ftype: str, rect: pymupdf.Rect, name: str) -> None:
            if rect.width < 8 or rect.height < 8:
                return
            for prev in seen_boxes:
                if (prev & rect).get_area() > 0.5 * min(prev.get_area(), rect.get_area()):
                    return
            seen_boxes.append(rect)
            suggestions.append({
                "type": ftype,
                "name": name,
                "bbox": [round(rect.x0, 2), round(rect.y0, 2), round(rect.x1, 2), round(rect.y1, 2)],
            })

        # 1. Vector drawings: small squares -> checkbox, horizontal lines/wide boxes -> text/signature
        for d_idx, path in enumerate(page.get_drawings() or []):
            r = path.get("rect")
            if not r:
                continue
            w, h = r.width, r.height
            if 8 <= w <= 22 and 8 <= h <= 22 and abs(w - h) <= 5:
                add_suggestion("checkbox", r, f"check_{idx + 1}_{len(suggestions) + 1}")
            elif w >= 55 and 10 <= h <= 34:
                add_suggestion("text", r, f"field_{idx + 1}_{len(suggestions) + 1}")
            elif w >= 55 and h <= 3.0:
                box = pymupdf.Rect(r.x0, max(0, r.y0 - 18), r.x1, r.y1)
                add_suggestion("text", box, f"line_{idx + 1}_{len(suggestions) + 1}")

        # 2. Text underscores "_____" and bracket checkboxes "[ ]"
        d_txt = page.get_text("dict")
        for b in d_txt.get("blocks", []):
            if b.get("type") != 0:
                continue
            for ln in b.get("lines", []):
                for sp in ln.get("spans", []):
                    t = sp.get("text", "")
                    sb = pymupdf.Rect(sp["bbox"])
                    if "____" in t:
                        ftype = "signature" if "sign" in t.lower() else "text"
                        add_suggestion(ftype, pymupdf.Rect(sb.x0, sb.y0 - 4, sb.x1, sb.y1 + 2), f"text_{len(suggestions) + 1}")
                    elif "[ ]" in t or "[]" in t or "☐" in t:
                        box = pymupdf.Rect(sb.x0, sb.y0, min(sb.x1, sb.x0 + 16), min(sb.y1, sb.y0 + 16))
                        add_suggestion("checkbox", box, f"opt_{len(suggestions) + 1}")

        return suggestions
    finally:
        doc.close()


def _pick_helv_font(bold: bool = False, italic: bool = False, family: str = "helv") -> str:
    fam = (family or "helv").lower()
    if fam.startswith("ti"):
        if bold and italic:
            return "tibi"
        if bold:
            return "tibo"
        if italic:
            return "tiit"
        return "tiro"
    if fam.startswith("co"):
        if bold and italic:
            return "cobi"
        if bold:
            return "cobo"
        if italic:
            return "coit"
        return "cour"
    if bold and italic:
        return "hebi"
    if bold:
        return "hebo"
    if italic:
        return "heit"
    return "helv"


def apply_editor_changes(
    src_path: str | Path | None,
    out_path: str | Path,
    operations: dict[str, Any],
    progress: ProgressCallback = noop_progress,
) -> dict[str, Any]:
    """Apply comprehensive PDF Editor, Fill & Sign, Form Builder, and Find/Replace edits atomically."""
    ops = operations or {}
    out_file = unique_path(Path(out_path))

    if src_path and Path(src_path).exists():
        doc = open_pdf_with_password(src_path)
    else:
        doc = pymupdf.open()
        w, h = PAGE_SIZES_PT.get(ops.get("blankSize", "A4"), PAGE_SIZES_PT["A4"])
        doc.new_page(width=w, height=h)

    try:
        progress(10, "Applying page structure updates...")
        # 1. Page operations (pageOrder list of {"origIndex": int | None, "rotation": int, "blank": bool})
        page_plan = ops.get("pagePlan")
        if isinstance(page_plan, list) and page_plan:
            rebuilt = pymupdf.open()
            orig_to_new: dict[int, int] = {}
            for item in page_plan:
                if item.get("blank"):
                    rw = float(item.get("width") or (rebuilt[-1].rect.width if len(rebuilt) else 595.28))
                    rh = float(item.get("height") or (rebuilt[-1].rect.height if len(rebuilt) else 841.89))
                    rebuilt.new_page(width=rw, height=rh)
                else:
                    oi = int(item["origIndex"])
                    if 0 <= oi < len(doc):
                        rebuilt.insert_pdf(doc, from_page=oi, to_page=oi)
                        new_i = len(rebuilt) - 1
                        orig_to_new[oi] = new_i
                        rot = int(item.get("rotation", 0))
                        if rot:
                            p = rebuilt[new_i]
                            p.set_rotation((p.rotation + rot) % 360)
            doc.close()
            doc = rebuilt
        else:
            orig_to_new = {i: i for i in range(len(doc))}

        def map_page(pg_idx: int) -> int | None:
            if page_plan:
                # Items added directly on newly constructed pageIndex
                if 0 <= pg_idx < len(doc):
                    return pg_idx
                return None
            return orig_to_new.get(pg_idx)

        # 2. Find & Replace across document
        for fr in ops.get("findReplace", []):
            find_txt = fr.get("find", "")
            repl_txt = fr.get("replace", "")
            fr_match_case = bool(fr.get("matchCase", False))
            if not find_txt:
                continue
            for page in doc:
                rects = page.search_for(find_txt)
                if fr_match_case:
                    rects = [r for r in rects if find_txt in page.get_text("text", clip=r)]
                for rect in rects:
                    page.add_redact_annot(rect, text=repl_txt, fill=(1, 1, 1), text_color=(0, 0, 0))
                page.apply_redactions(images=0)

        # 3. Existing text span edits / deletions (grouped per page for clean single redaction pass)
        def resolve_font_kwargs(pdf_doc: pymupdf.Document, item: dict[str, Any], text: str) -> dict[str, Any]:
            font_id = str(item.get("fontId") or item.get("font") or "helv")
            bold = bool(item.get("bold"))
            italic = bool(item.get("italic"))
            is_ascii = all(ord(c) < 128 for c in text)

            xref = item.get("docFontXref")
            if font_id.startswith("doc_xref_"):
                try:
                    xref = int(font_id.split("doc_xref_", 1)[1])
                except ValueError:
                    pass

            if xref and (font_id.startswith("doc_xref_") or item.get("useEmbeddedFont")):
                try:
                    _fn, ext, _st, buf = pdf_doc.extract_font(int(xref))
                    if buf and ext in {"ttf", "otf"} and font_bytes_support_text(buf, text):
                        return {"fontname": f"docf_{xref}", "fontbuffer": buf}
                except Exception:
                    pass

            if font_id in {"helv", "tiro", "cour"} and is_ascii:
                return {"fontname": _pick_helv_font(bold, italic, font_id)}

            target_fam = item.get("systemFamily") or (font_id if not font_id.startswith("doc_xref_") else item.get("fontDisplayName") or "Arial")
            win_path = get_windows_font_path(target_fam, bold, italic)
            if win_path:
                try:
                    wbytes = Path(win_path).read_bytes()
                    if not font_bytes_support_text(wbytes, text):
                        sym_font = Path(r"C:\Windows\Fonts\seguisym.ttf")
                        if sym_font.exists() and font_bytes_support_text(sym_font.read_bytes(), text):
                            win_path = str(sym_font)
                except Exception:
                    pass
                tag = f"wf_{abs(hash((win_path, bold, italic))) & 0xFFFF:04x}"
                return {"fontname": tag, "fontfile": win_path}

            return {"fontname": _pick_helv_font(bold, italic, "helv")}

        text_edits_by_page: dict[int, list[dict[str, Any]]] = {}
        for te in ops.get("textEdits", []):
            p_idx = map_page(int(te.get("pageIndex", 0)))
            if p_idx is not None:
                text_edits_by_page.setdefault(p_idx, []).append(te)

        progress(30, "Updating existing PDF text...")
        for p_idx, edits in text_edits_by_page.items():
            page = doc[p_idx]
            pr = page.rect
            for te in edits:
                raw_b = te.get("pdfBbox") or te["bbox"]
                bbox = pymupdf.Rect(raw_b)
                if not te.get("pdfBbox") and (pr.x0 != 0 or pr.y0 != 0):
                    bbox = pymupdf.Rect(bbox.x0 + pr.x0, bbox.y0 + pr.y0, bbox.x1 + pr.x0, bbox.y1 + pr.y0)
                inset = max(0.0, bbox.height * 0.12)
                redact_rect = pymupdf.Rect(bbox.x0, bbox.y0 + inset, bbox.x1, max(bbox.y0 + inset + 1.0, bbox.y1 - inset))
                page.add_redact_annot(redact_rect, fill=None)
            page.apply_redactions(images=0)
            for te in edits:
                if te.get("deleted"):
                    continue
                new_text = str(te.get("newText", ""))
                if not new_text:
                    continue
                raw_b = te.get("pdfBbox") or te["bbox"]
                bbox = pymupdf.Rect(raw_b)
                crop_ox = pr.x0 if (not te.get("pdfBbox") and pr.x0 != 0) else 0.0
                crop_oy = pr.y0 if (not te.get("pdfBbox") and pr.y0 != 0) else 0.0
                fsize = float(te.get("size", 11.0))
                color = hex_to_rgb01(te.get("color", "#000000"))
                fkwargs = resolve_font_kwargs(doc, te, new_text)
                origin = te.get("origin") or [bbox.x0, bbox.y1 - max(1.5, fsize * 0.18)]
                origin_x = float(origin[0]) + crop_ox
                origin_y = float(origin[1]) + crop_oy
                dx = float(te.get("dx", 0.0))
                dy = float(te.get("dy", 0.0))
                lines = new_text.splitlines() or [new_text]
                align = te.get("align", "left")
                if len(lines) == 1 and align == "left":
                    pt = pymupdf.Point(origin_x + dx, origin_y + dy)
                    page.insert_text(pt, lines[0], fontsize=fsize, color=color, **fkwargs)
                else:
                    box_w = max(bbox.width, max(len(ln) for ln in lines) * fsize * 0.65 + 20)
                    box_h = max(bbox.height, len(lines) * fsize * 1.45 + 8)
                    bx0 = origin_x + dx
                    by0 = origin_y - fsize * 0.85 + dy
                    align_map = {
                        "left": pymupdf.TEXT_ALIGN_LEFT,
                        "center": pymupdf.TEXT_ALIGN_CENTER,
                        "right": pymupdf.TEXT_ALIGN_RIGHT,
                        "justify": pymupdf.TEXT_ALIGN_JUSTIFY,
                    }
                    page.insert_textbox(
                        pymupdf.Rect(bx0, by0, bx0 + box_w, by0 + box_h),
                        new_text,
                        fontsize=fsize,
                        color=color,
                        align=align_map.get(align, pymupdf.TEXT_ALIGN_LEFT),
                        **fkwargs,
                    )

        # 4. Delete existing images if flagged
        for di in ops.get("deletedImages", []):
            p_idx = map_page(int(di.get("pageIndex", 0)))
            if p_idx is not None:
                try:
                    doc[p_idx].delete_image(int(di["xref"]))
                except Exception:
                    pass

        # 5. Delete existing links/annots/widgets if flagged
        for dl in ops.get("deletedLinks", []):
            p_idx = map_page(int(dl.get("pageIndex", 0)))
            if p_idx is not None:
                page = doc[p_idx]
                tb = pymupdf.Rect(dl["bbox"])
                for lnk in list(page.get_links() or []):
                    if lnk.get("from") and abs(lnk["from"].x0 - tb.x0) < 4 and abs(lnk["from"].y0 - tb.y0) < 4:
                        page.delete_link(lnk)

        for da in ops.get("deletedAnnots", []):
            p_idx = map_page(int(da.get("pageIndex", 0)))
            if p_idx is not None:
                page = doc[p_idx]
                for annot in list(page.annots() or []):
                    if annot.xref == da.get("xref"):
                        page.delete_annot(annot)

        for dw in ops.get("deletedWidgets", []):
            p_idx = map_page(int(dw.get("pageIndex", 0)))
            if p_idx is not None:
                page = doc[p_idx]
                for w in list(page.widgets() or []):
                    if w.field_name == dw.get("name"):
                        page.delete_widget(w)

        # 6. Whiteouts / Redactions
        progress(50, "Applying whiteouts and visual objects...")
        for wo in ops.get("whiteouts", []):
            p_idx = map_page(int(wo.get("pageIndex", 0)))
            if p_idx is not None:
                page = doc[p_idx]
                rect = pymupdf.Rect(wo["bbox"])
                fill_col = hex_to_rgb01(wo.get("color", "#ffffff"), default=(1.0, 1.0, 1.0))
                if wo.get("trueRedact", False):
                    page.add_redact_annot(rect, fill=fill_col)
                    page.apply_redactions(images=2)
                else:
                    page.draw_rect(rect, color=fill_col, fill=fill_col)

        # 7. Added objects (text, image, signature, stamp, shapes, annotations, links)
        for obj in ops.get("objects", []):
            p_idx = map_page(int(obj.get("pageIndex", 0)))
            if p_idx is None:
                continue
            page = doc[p_idx]
            kind = obj.get("kind")

            if kind in {"text", "symbol"}:
                rect = pymupdf.Rect(obj["bbox"])
                txt = str(obj.get("text", ""))
                fsize = float(obj.get("size", 14.0))
                color = hex_to_rgb01(obj.get("color", "#0f172a"))
                fkwargs = resolve_font_kwargs(doc, obj, txt)
                align_map = {
                    "left": pymupdf.TEXT_ALIGN_LEFT,
                    "center": pymupdf.TEXT_ALIGN_CENTER,
                    "right": pymupdf.TEXT_ALIGN_RIGHT,
                    "justify": pymupdf.TEXT_ALIGN_JUSTIFY,
                }
                align = align_map.get(obj.get("align", "left"), pymupdf.TEXT_ALIGN_LEFT)
                # Ensure box fits text lines without accidental clipping
                lines = txt.splitlines() or [txt]
                need_w = max(rect.width, max((len(l) for l in lines), default=4) * fsize * 0.65 + 16)
                need_h = max(rect.height, len(lines) * fsize * 1.5 + 8)
                box = pymupdf.Rect(rect.x0, rect.y0, rect.x0 + need_w, rect.y0 + need_h)
                page.insert_textbox(box, txt, fontsize=fsize, color=color, align=align, **fkwargs)

            elif kind in {"image", "signature", "stamp"}:
                rect = pymupdf.Rect(obj["bbox"])
                data_url = obj.get("dataUrl")
                img_path = obj.get("imagePath")
                img_bytes = None
                if data_url:
                    img_bytes = _decode_data_url(data_url)
                elif img_path and Path(img_path).exists():
                    img_bytes = Path(img_path).read_bytes()
                if img_bytes:
                    page.insert_image(rect, stream=img_bytes, keep_proportion=bool(obj.get("keepAspect", True)))

            elif kind == "shape":
                shape_type = obj.get("shapeType", "rect")
                rect = pymupdf.Rect(obj["bbox"])
                stroke = hex_to_rgb01(obj.get("strokeColor", "#2563eb"))
                fill = hex_to_rgb01(obj["fillColor"]) if obj.get("fillColor") and obj.get("fillColor") != "transparent" else None
                width = float(obj.get("strokeWidth", 2.0))
                opacity = float(obj.get("opacity", 1.0))
                sh = page.new_shape()
                if shape_type == "rect":
                    sh.draw_rect(rect)
                elif shape_type == "ellipse":
                    sh.draw_oval(rect)
                elif shape_type in {"line", "arrow"}:
                    pts = obj.get("points") or [[rect.x0, rect.y0], [rect.x1, rect.y1]]
                    p1 = pymupdf.Point(pts[0][0], pts[0][1])
                    p2 = pymupdf.Point(pts[1][0], pts[1][1])
                    sh.draw_line(p1, p2)
                    if shape_type == "arrow":
                        import math
                        ang = math.atan2(p2.y - p1.y, p2.x - p1.x)
                        head = 10.0 + width * 1.5
                        a1 = pymupdf.Point(p2.x - head * math.cos(ang - 0.45), p2.y - head * math.sin(ang - 0.45))
                        a2 = pymupdf.Point(p2.x - head * math.cos(ang + 0.45), p2.y - head * math.sin(ang + 0.45))
                        sh.draw_line(p2, a1)
                        sh.draw_line(p2, a2)
                sh.finish(
                    color=stroke,
                    fill=fill,
                    width=width,
                    stroke_opacity=opacity,
                    fill_opacity=opacity if fill else 1.0,
                )
                sh.commit()

            elif kind == "annotation":
                atype = obj.get("annotType", "highlight")
                color = hex_to_rgb01(obj.get("color", "#facc15"))
                if atype in {"highlight", "underline", "strikeout"}:
                    rect = pymupdf.Rect(obj["bbox"])
                    if atype == "highlight":
                        an = page.add_highlight_annot(rect)
                    elif atype == "underline":
                        an = page.add_underline_annot(rect)
                    else:
                        an = page.add_strikeout_annot(rect)
                    an.set_colors(stroke=color)
                    an.set_opacity(float(obj.get("opacity", 0.45 if atype == "highlight" else 1.0)))
                    an.update()
                elif atype in {"ink", "freehand_highlight"}:
                    strokes = obj.get("strokes") or [obj.get("points", [])]
                    an = page.add_ink_annot(strokes)
                    an.set_colors(stroke=color)
                    an.set_border(width=float(obj.get("strokeWidth", 10.0 if atype == "freehand_highlight" else 2.5)))
                    an.set_opacity(float(obj.get("opacity", 0.35 if atype == "freehand_highlight" else 1.0)))
                    an.update()
                elif atype == "note":
                    pt = pymupdf.Point(obj["bbox"][0], obj["bbox"][1])
                    an = page.add_text_annot(pt, str(obj.get("text", "")))
                    an.update()

            elif kind == "link":
                rect = pymupdf.Rect(obj["bbox"])
                if obj.get("uri"):
                    page.insert_link({"kind": pymupdf.LINK_URI, "from": rect, "uri": str(obj["uri"])})
                elif obj.get("targetPage"):
                    tpg = max(0, min(len(doc) - 1, int(obj["targetPage"]) - 1))
                    page.insert_link({"kind": pymupdf.LINK_GOTO, "from": rect, "page": tpg})

        # 8. Form field updates & new interactive AcroForm fields
        progress(75, "Updating interactive form fields...")
        for wf in ops.get("widgetValues", []):
            p_idx = map_page(int(wf.get("pageIndex", 0)))
            if p_idx is None:
                continue
            for w in doc[p_idx].widgets() or []:
                if w.field_name == wf.get("name"):
                    w.field_value = wf.get("value")
                    w.update()

        for nf in ops.get("newFields", []):
            p_idx = map_page(int(nf.get("pageIndex", 0)))
            if p_idx is None:
                continue
            page = doc[p_idx]
            ftype = nf.get("type", "text")
            rect = pymupdf.Rect(nf["bbox"])
            widget = pymupdf.Widget()
            widget.rect = rect
            widget.field_name = str(nf.get("name") or f"field_{p_idx}_{len(list(page.widgets() or [])) + 1}")
            widget.field_label = str(nf.get("label", ""))
            widget.border_color = hex_to_rgb01(nf.get("borderColor", "#64748b"))
            widget.fill_color = hex_to_rgb01(nf.get("fillColor", "#f8fafc"))
            widget.text_color = hex_to_rgb01(nf.get("textColor", "#0f172a"))
            widget.text_fontsize = float(nf.get("fontSize", 11.0))

            if ftype == "checkbox":
                widget.field_type = pymupdf.PDF_WIDGET_TYPE_CHECKBOX
                widget.field_value = bool(nf.get("value", False))
            elif ftype == "radio":
                widget.field_type = pymupdf.PDF_WIDGET_TYPE_RADIOBUTTON
                widget.field_value = bool(nf.get("value", False))
            elif ftype == "dropdown":
                widget.field_type = pymupdf.PDF_WIDGET_TYPE_COMBOBOX
                widget.choice_values = [str(o) for o in (nf.get("options") or ["Option 1", "Option 2"])]
                widget.field_value = str(nf.get("value") or widget.choice_values[0])
            elif ftype == "signature":
                widget.field_type = pymupdf.PDF_WIDGET_TYPE_SIGNATURE
            else:
                widget.field_type = pymupdf.PDF_WIDGET_TYPE_TEXT
                if ftype == "multiline":
                    widget.field_flags = pymupdf.PDF_TX_FIELD_IS_MULTILINE
                widget.field_value = str(nf.get("value", ""))

            page.add_widget(widget)

        # 9. Attachments add/remove
        for att_del in ops.get("deletedAttachments", []):
            try:
                doc.embfile_del(str(att_del))
            except Exception:
                pass
        for att_add in ops.get("addedAttachments", []):
            ap = Path(att_add["path"])
            if ap.exists():
                doc.embfile_add(ap.name, ap.read_bytes(), desc=att_add.get("desc", ""))

        # 10. Flatten option (especially for Fill & Sign read-only export)
        if ops.get("flatten", False):
            doc.bake(annots=True, widgets=True)

        progress(92, "Saving document...")
        doc.save(str(out_file), garbage=3, deflate=True)
        out_pages = len(doc)
    finally:
        doc.close()

    progress(100, "Changes saved")
    return {
        "outputs": [str(out_file)],
        "pageCount": out_pages,
        "outputSize": out_file.stat().st_size,
    }
