"""Tests for Sejda-grade PDF text identification, font detection, Windows font embedding & safe editing."""

from __future__ import annotations

from pathlib import Path

import pymupdf

from prism_pdf.engine.dispatcher import dispatch_tool
from prism_pdf.engine.editor_engine import get_page_editor_data
from prism_pdf.engine.font_manager import (
    extract_pdf_font_bytes,
    font_bytes_support_text,
    get_windows_font_path,
    list_windows_font_families,
)


def test_windows_font_registry_and_mapping():
    fams = list_windows_font_families()
    names = {f["name"] for f in fams}
    assert len(fams) >= 10
    assert "Arial" in names
    assert "Times New Roman" in names
    assert "Courier New" in names
    assert get_windows_font_path("Helvetica", bold=True, italic=False) is not None
    assert get_windows_font_path("Times-Roman", bold=False, italic=True) is not None


def test_pdf_font_identification_and_embedded_subset_fallback(store, tmp_path: Path):
    p = tmp_path / "multi_fonts.pdf"
    doc = pymupdf.open()
    page = doc.new_page()
    # Colored banner behind heading to verify fill=None preserves background!
    page.draw_rect(pymupdf.Rect(50, 50, 540, 110), color=(0.88, 0.94, 1.0), fill=(0.88, 0.94, 1.0))
    page.insert_text((72, 90), "Helvetica Bold Heading", fontsize=20, fontname="hebo", color=(0.1, 0.2, 0.7))
    page.insert_text((72, 130), "Times Roman Line One", fontsize=13, fontname="tiro", color=(0.1, 0.1, 0.1))
    page.insert_text((72, 148), "Times Roman Line Two", fontsize=13, fontname="tiro", color=(0.1, 0.1, 0.1))
    page.insert_text((72, 185), "Courier Mono Sample", fontsize=12, fontname="cour", color=(0.6, 0.1, 0.1))

    segoe_path = Path(r"C:\Windows\Fonts\segoeui.ttf")
    if segoe_path.exists():
        page.insert_text((72, 220), "Embedded Segoe Only", fontsize=14, fontfile=str(segoe_path), fontname="segoe")
    doc.save(str(p))
    doc.close()

    # Check page editor inspection
    pdata = get_page_editor_data(p, 0)
    spans = pdata["spans"]
    assert len(spans) >= 4

    s0 = next(s for s in spans if "Helvetica" in s["text"])
    assert s0["fontDisplayName"] == "Helvetica"
    assert s0["fontId"] == "helv"
    assert s0["bold"] is True
    assert s0["size"] == 20.0
    assert s0["color"] == "#1a33b3" or s0["color"].startswith("#1a33")

    s1 = next(s for s in spans if "Line One" in s["text"])
    assert s1["fontDisplayName"] == "Times-Roman"
    assert s1["fontId"] == "tiro"
    assert s1["size"] == 13.0

    s3 = next(s for s in spans if "Courier" in s["text"])
    assert s3["fontDisplayName"] == "Courier"
    assert s3["fontId"] == "cour"

    if segoe_path.exists():
        s4 = next(s for s in spans if "Embedded Segoe" in s["text"])
        assert s4["fontDisplayName"] == "Segoe UI"
        assert s4["systemFamily"] == "Segoe UI"
        # PyMuPDF-embedded Type0 fonts omit cmap; ensure raw extraction works & fallback is clean
        assert len(pdata["docFonts"]) >= 1
        assert font_bytes_support_text(segoe_path.read_bytes(), "Segoe UI 2026") is True
        assert font_bytes_support_text(segoe_path.read_bytes(), "\U0001F680") is False

    # Edit heading + Line One (preserving Line Two!) + change font to Georgia + add Unicode new text
    res = dispatch_tool("pdf-editor", {
        "files": [str(p)],
        "outputDir": str(tmp_path),
        "options": {
            "textEdits": [
                {
                    "pageIndex": 0,
                    "bbox": s0["bbox"],
                    "pdfBbox": s0["pdfBbox"],
                    "origin": s0["origin"],
                    "newText": "Edited Heading",
                    "size": 20,
                    "fontId": s0["fontId"],
                    "bold": True,
                    "italic": False,
                    "color": "#1a33b2",
                },
                {
                    "pageIndex": 0,
                    "bbox": s1["bbox"],
                    "pdfBbox": s1["pdfBbox"],
                    "origin": s1["origin"],
                    "newText": "Edited Line One",
                    "size": 13,
                    "fontId": "Georgia",
                    "systemFamily": "Georgia",
                    "bold": False,
                    "italic": True,
                    "color": "#0f766e",
                },
            ],
            "objects": [
                {
                    "pageIndex": 0,
                    "kind": "text",
                    "bbox": [72, 260, 320, 290],
                    "text": "Added Unicode — ✓",
                    "size": 13,
                    "fontId": "Segoe UI",
                    "systemFamily": "Segoe UI",
                    "color": "#0f172a",
                },
            ],
        },
    }, store)

    out_doc = pymupdf.open(res["outputs"][0])
    out_txt = out_doc[0].get_text().replace("\xa0", " ")
    assert "Edited Heading" in out_txt
    assert "Helvetica Bold Heading" not in out_txt
    assert "Edited Line One" in out_txt
    assert "Times Roman Line Two" in out_txt  # adjacent line untouched!
    assert "Added Unicode — ✓" in out_txt
    assert "\x00" not in out_txt
    # Verify background colored banner was preserved (fill=None redaction!)
    drawings = out_doc[0].get_drawings()
    assert len(drawings) >= 1
    out_doc.close()
