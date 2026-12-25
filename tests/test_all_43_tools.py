"""Comprehensive verification suite exercising ALL 43 Sejda-equivalent tools."""

from __future__ import annotations

import json
import os
from pathlib import Path

import openpyxl
import pymupdf
from PIL import Image
from docx import Document as DocxDocument
from pptx import Presentation

from prism_pdf.catalog import TOOLS
from prism_pdf.engine.common import inspect_pdf
from prism_pdf.engine.dispatcher import dispatch_tool
from prism_pdf.engine.editor_engine import auto_detect_form_fields, find_replace_preview, get_page_editor_data


def test_catalog_has_all_43_tools():
    assert len(TOOLS) == 43
    assert len({t["id"] for t in TOOLS}) == 43


def test_01_02_03_editor_fill_sign_and_forms(sample_pdf: Path, store, tmp_path: Path):
    # Inspect page data & auto-detect form fields
    pdata = get_page_editor_data(sample_pdf, 0)
    assert pdata["pageCount"] == 4
    assert len(pdata["spans"]) > 0
    assert len(pdata["widgets"]) == 1

    detected = auto_detect_form_fields(sample_pdf, 0)
    assert len(detected) >= 1

    fr = find_replace_preview(sample_pdf, "Invoice", False, False)
    assert fr["total"] == 4

    # 1. PDF Editor: edit span, add text, shape, highlight, whiteout, link, find/replace, new blank page, attach file
    att_file = tmp_path / "readme.txt"
    att_file.write_text("attachment content", encoding="utf-8")
    first_span = pdata["spans"][0]

    res = dispatch_tool("pdf-editor", {
        "files": [str(sample_pdf)],
        "outputDir": str(tmp_path),
        "options": {
            "pagePlan": [
                {"origIndex": 0, "blank": False, "rotation": 0},
                {"origIndex": None, "blank": True, "rotation": 0},
                {"origIndex": 1, "blank": False, "rotation": 0},
            ],
            "findReplace": [{"find": "Invoice", "replace": "Receipt"}],
            "textEdits": [{
                "pageIndex": 0,
                "bbox": first_span["bbox"],
                "origin": first_span["origin"],
                "newText": "Edited Heading",
                "size": 18,
                "color": "#111111",
                "bold": True,
            }],
            "whiteouts": [{"pageIndex": 0, "bbox": [400, 700, 500, 740], "trueRedact": False}],
            "objects": [
                {"pageIndex": 1, "kind": "text", "bbox": [72, 72, 300, 110], "text": "Inserted Blank Page Text", "size": 14, "color": "#000000"},
                {"pageIndex": 0, "kind": "shape", "shapeType": "rect", "bbox": [300, 400, 420, 460], "strokeColor": "#0284c7", "strokeWidth": 2},
                {"pageIndex": 0, "kind": "annotation", "annotType": "highlight", "bbox": [72, 130, 180, 148], "color": "#facc15"},
                {"pageIndex": 0, "kind": "link", "bbox": [72, 620, 200, 645], "uri": "https://example.com"},
            ],
            "addedAttachments": [{"path": str(att_file), "desc": "Test attachment"}],
        },
    }, store)
    out = Path(res["outputs"][0])
    doc = pymupdf.open(str(out))
    assert len(doc) == 3
    p0_txt = doc[0].get_text()
    assert "Edited Heading" in p0_txt
    assert "Receipt" in p0_txt
    assert "Inserted Blank Page Text" in doc[1].get_text()
    assert "readme.txt" in doc.embfile_names()
    doc.close()

    # 2. Fill & Sign (flattened)
    sig_res = dispatch_tool("sign-pdf", {
        "files": [str(sample_pdf)],
        "outputDir": str(tmp_path),
        "options": {
            "widgetValues": [{"pageIndex": 0, "name": "customer_name", "value": "Jane Doe"}],
            "objects": [{"pageIndex": 0, "kind": "symbol", "bbox": [300, 510, 320, 530], "text": "✓", "size": 16}],
            "flatten": True,
        },
    }, store)
    sig_doc = pymupdf.open(sig_res["outputs"][0])
    assert len(list(sig_doc[0].widgets() or [])) == 0
    sig_doc.close()

    # 3. Create Forms
    form_res = dispatch_tool("pdf-forms", {
        "files": [str(sample_pdf)],
        "outputDir": str(tmp_path),
        "options": {
            "newFields": [
                {"pageIndex": 0, "type": "checkbox", "name": "agree_terms", "bbox": [72, 600, 90, 618]},
                {"pageIndex": 0, "type": "dropdown", "name": "role_select", "bbox": [120, 600, 260, 622], "options": ["Admin", "User"]},
            ],
        },
    }, store)
    fdoc = pymupdf.open(form_res["outputs"][0])
    names = [w.field_name for w in fdoc[0].widgets()]
    assert "agree_terms" in names and "role_select" in names
    fdoc.close()


def test_04_05_06_07_merge_mix_organize_delete(sample_pdf: Path, second_pdf: Path, sample_images: list[Path], store, tmp_path: Path):
    # 4. Delete Pages
    del_res = dispatch_tool("delete-pdf-pages", {"files": [str(sample_pdf)], "outputDir": str(tmp_path), "options": {"pagesToDelete": "2, 4"}}, store)
    d = pymupdf.open(del_res["outputs"][0])
    assert len(d) == 2
    assert "Chapter 3" in d[1].get_text()
    d.close()

    # 5. Merge (with images + TOC + doubleSided + footer filename)
    m_res = dispatch_tool("merge-pdf", {
        "items": [
            {"path": str(sample_pdf), "pages": "1-3"},
            {"path": str(second_pdf), "pages": "all"},
            {"path": str(sample_images[0]), "pages": "all"},
        ],
        "outputDir": str(tmp_path),
        "options": {
            "doubleSided": True,
            "sameSize": True,
            "addFilenameFooter": True,
            "tocMode": "filenames",
            "bookmarksMode": "nested",
        },
    }, store)
    md = pymupdf.open(m_res["outputs"][0])
    # 1 TOC + 3 pages + 1 blank pad (since 3 is odd) + 2 pages + 1 image = 8 pages
    assert len(md) == 8
    assert "Table of Contents" in md[0].get_text()
    md.close()

    # 6. Alternate & Mix
    am_res = dispatch_tool("alternate-mix-pdf", {
        "items": [{"path": str(sample_pdf), "reverse": False, "step": 1}, {"path": str(second_pdf), "reverse": True, "step": 1}],
        "outputDir": str(tmp_path),
    }, store)
    amd = pymupdf.open(am_res["outputs"][0])
    assert len(amd) == 6
    assert "Chapter 1" in amd[0].get_text()
    assert "Second Doc Page 2" in amd[1].get_text()
    amd.close()

    # 7. Organize
    org_res = dispatch_tool("organize-pdf", {
        "files": [str(sample_pdf)],
        "outputDir": str(tmp_path),
        "options": {
            "specs": [
                {"sourcePath": str(sample_pdf), "pageIndex": 3, "rotation": 90},
                {"sourcePath": "__blank__", "blank": True},
                {"sourcePath": str(sample_pdf), "pageIndex": 0, "rotation": 0},
            ],
        },
    }, store)
    od = pymupdf.open(org_res["outputs"][0])
    assert len(od) == 3
    assert od[0].rotation == 90
    od.close()


def test_08_to_13_all_split_tools(sample_pdf: Path, wide_spread_pdf: Path, store, tmp_path: Path):
    # 8. Split by Pages (scissors)
    sp = dispatch_tool("split-pdf", {
        "files": [str(sample_pdf)],
        "outputDir": str(tmp_path / "sp1"),
        "options": {"mode": "select_pages", "splitAfter": [1, 3]},
    }, store)
    assert len(sp["outputs"]) == 3

    # 9. Extract Pages
    ex = dispatch_tool("extract-pdf-pages", {
        "files": [str(sample_pdf)],
        "outputDir": str(tmp_path / "ex"),
        "options": {"selectedPages": "1, 4", "separateFiles": True, "createZip": True},
    }, store)
    assert len(ex["outputs"]) == 2
    assert Path(ex["zipPath"]).exists()

    # 10. Split by Bookmarks
    sbm = dispatch_tool("split-pdf-by-outline", {
        "files": [str(sample_pdf)],
        "outputDir": str(tmp_path / "bm"),
        "options": {"level": 1},
    }, store)
    assert len(sbm["outputs"]) == 4

    # 11. Split in Half
    sh = dispatch_tool("split-pdf-down-the-middle", {
        "files": [str(wide_spread_pdf)],
        "outputDir": str(tmp_path / "sh"),
        "options": {"direction": "vertical"},
    }, store)
    shd = pymupdf.open(sh["outputs"][0])
    assert len(shd) == 2
    assert "Left Half" in shd[0].get_text()
    assert "Right Half" in shd[1].get_text()
    shd.close()

    # 12. Split by Size (use deterministic multi-page fixture guaranteed > 2x threshold across PyMuPDF versions)
    sz_src = tmp_path / "size_sample_4p.pdf"
    sz_doc = pymupdf.open()
    for i in range(4):
        pg = sz_doc.new_page(width=595, height=842)
        for line_idx in range(42):
            pg.insert_text(
                (40, 40 + line_idx * 18),
                f"Page {i + 1} line {line_idx + 1}: " + ("PrismPDF deterministic payload block " * 3),
                fontsize=9,
                fontname="helv",
            )
    sz_doc.save(str(sz_src), deflate=False)
    sz_doc.close()
    ss = dispatch_tool("split-pdf-by-size", {
        "files": [str(sz_src)],
        "outputDir": str(tmp_path / "sz"),
        "options": {"maxSizeBytes": 8000},
    }, store)
    assert len(ss["outputs"]) >= 2

    # 13. Split by Text
    st = dispatch_tool("split-pdf-by-text", {
        "files": [str(sample_pdf)],
        "outputDir": str(tmp_path / "st"),
        "options": {"regex": r"(Invoice #\d+)"},
    }, store)
    assert len(st["outputs"]) == 4


def test_14_15_16_compress_deskew_ocr(sample_pdf: Path, scanned_tilted_pdf: Path, store, tmp_path: Path):
    # 14. Compress
    c_res = dispatch_tool("compress-pdf", {
        "files": [str(sample_pdf)],
        "outputDir": str(tmp_path),
        "options": {"quality": "medium", "ppi": 72, "discardMultimedia": True, "optimizeFonts": True},
    }, store)
    assert Path(c_res["outputs"][0]).exists()

    # 15. Deskew
    dk_res = dispatch_tool("deskew-pdf", {
        "files": [str(scanned_tilted_pdf)],
        "outputDir": str(tmp_path),
        "options": {"dpi": 150, "minAngle": 0.2},
    }, store)
    assert dk_res["angles"][0]["corrected"] is True
    assert abs(dk_res["angles"][0]["angle"]) >= 2.0

    # 16. OCR (offline RapidOCR)
    ocr_res = dispatch_tool("ocr-pdf", {
        "files": [str(dk_res["outputs"][0])],
        "outputDir": str(tmp_path),
        "options": {"dpi": 180, "alsoExportText": True},
    }, store)
    assert ocr_res["recognizedWords"] >= 5
    od = pymupdf.open(ocr_res["outputs"][0])
    txt = od[0].get_text().upper()
    od.close()
    assert "INVOICE" in txt or "ALICE" in txt or "TOTAL" in txt


def test_17_to_20_security_tools(sample_pdf: Path, store, tmp_path: Path):
    # 17. Protect
    enc = dispatch_tool("encrypt-pdf", {
        "files": [str(sample_pdf)],
        "outputDir": str(tmp_path),
        "options": {"userPassword": "secret", "ownerPassword": "admin", "encryption": "aes256", "allowCopy": False},
    }, store)
    enc_path = enc["outputs"][0]
    info = inspect_pdf(enc_path)
    assert info["needsPassword"] is True

    # 18. Unlock
    unl = dispatch_tool("unlock-pdf", {
        "files": [enc_path],
        "outputDir": str(tmp_path),
        "options": {"password": "secret"},
    }, store)
    assert inspect_pdf(unl["outputs"][0])["needsPassword"] is False

    # 19. Watermark
    wm = dispatch_tool("watermark-pdf", {
        "files": [str(sample_pdf)],
        "outputDir": str(tmp_path),
        "options": {"type": "text", "text": "DRAFT", "position": "tiled", "opacity": 0.3, "angle": -30},
    }, store)
    assert Path(wm["outputs"][0]).exists()

    # 20. Flatten
    fl = dispatch_tool("flatten-pdf", {
        "files": [str(sample_pdf)],
        "outputDir": str(tmp_path),
        "options": {"mode": "vector"},
    }, store)
    fd = pymupdf.open(fl["outputs"][0])
    assert len(list(fd[0].widgets() or [])) == 0
    fd.close()


def test_21_to_28_conversions(sample_pdf: Path, sample_images: list[Path], sample_docx: Path, store, tmp_path: Path):
    # 21. PDF to Word
    w_res = dispatch_tool("pdf-to-word", {"files": [str(sample_pdf)], "outputDir": str(tmp_path), "options": {"mode": "editable"}}, store)
    doc = DocxDocument(w_res["outputs"][0])
    full_w = "\n".join(p.text for p in doc.paragraphs)
    assert "PrismPDF Heading" in full_w
    assert len(doc.tables) >= 1

    # 22. PDF to Excel
    x_res = dispatch_tool("pdf-to-excel", {"files": [str(sample_pdf)], "outputDir": str(tmp_path), "options": {"format": "xlsx"}}, store)
    wb = openpyxl.load_workbook(x_res["outputs"][0])
    assert len(wb.sheetnames) >= 1
    assert "Widget" in json.dumps([[c.value for c in row] for row in wb.active.iter_rows()])

    # 23. PDF to PPT
    p_res = dispatch_tool("pdf-to-ppt", {"files": [str(sample_pdf)], "outputDir": str(tmp_path), "options": {"mode": "editable"}}, store)
    prs = Presentation(p_res["outputs"][0])
    assert len(prs.slides) == 4

    # 24. PDF to JPG / TIFF
    i_res = dispatch_tool("pdf-to-jpg", {"files": [str(sample_pdf)], "outputDir": str(tmp_path / "imgs"), "options": {"format": "jpg", "dpi": 96}}, store)
    assert len(i_res["outputs"]) == 4
    mt_res = dispatch_tool("pdf-to-jpg", {"files": [str(sample_pdf)], "outputDir": str(tmp_path / "mtiff"), "options": {"format": "multipage_tiff", "dpi": 96}}, store)
    with Image.open(mt_res["outputs"][0]) as im:
        assert getattr(im, "n_frames", 1) == 4

    # 25. PDF to Text
    t_res = dispatch_tool("extract-text-from-pdf", {"files": [str(sample_pdf)], "outputDir": str(tmp_path), "options": {}}, store)
    assert "PrismPDF Heading" in Path(t_res["outputs"][0]).read_text(encoding="utf-8")

    # 27. Images to PDF
    i2p = dispatch_tool("jpg-to-pdf", {"files": [str(p) for p in sample_images], "outputDir": str(tmp_path), "options": {"pageSize": "A4"}}, store)
    i2d = pymupdf.open(i2p["outputs"][0])
    assert len(i2d) == 2
    i2d.close()

    # 26 & 28. HTML to PDF and Word to PDF (Chromium QWebEngine renderer)
    from PySide6.QtWidgets import QApplication
    from prism_pdf.shell_window import HtmlPdfPrinter, register_prism_scheme

    os.environ.setdefault("QTWEBENGINE_DISABLE_SANDBOX", "1")
    register_prism_scheme()
    qapp = QApplication.instance() or QApplication([])
    printer = HtmlPdfPrinter()

    def qt_render(source: str, out_file: Path, opts: dict):
        # Pump Qt event loop until printer completes
        import threading
        done = threading.Event()
        err = []
        def worker():
            try:
                printer.render_sync(source, out_file, opts)
            except Exception as e:
                err.append(e)
            finally:
                done.set()
        t = threading.Thread(target=worker)
        t.start()
        while not done.is_set():
            qapp.processEvents()
        t.join()
        if err:
            raise err[0]

    h_res = dispatch_tool("html-to-pdf", {
        "files": [],
        "outputDir": str(tmp_path),
        "options": {"inputMode": "code", "sourceValue": "<html><body><h1>Hello Chromium PDF</h1></body></html>"},
    }, store, html_pdf_renderer=qt_render)
    hd = pymupdf.open(h_res["outputs"][0])
    assert "Hello Chromium PDF" in hd[0].get_text()
    hd.close()

    # Word to PDF (test fallback offline renderer explicitly + Word COM if installed)
    wd_res = dispatch_tool("word-to-pdf", {
        "files": [str(sample_docx)],
        "outputDir": str(tmp_path),
        "options": {"preferOffice": False},
    }, store, html_pdf_renderer=qt_render)
    wdd = pymupdf.open(wd_res["outputs"][0])
    assert "PrismPDF Word Test" in wdd[0].get_text()
    wdd.close()


def test_29_to_43_all_page_and_other_tools(sample_pdf: Path, second_pdf: Path, store, tmp_path: Path):
    # 29. Bates Numbering
    bt = dispatch_tool("bates-numbering-pdf", {
        "files": [str(sample_pdf), str(second_pdf)],
        "outputDir": str(tmp_path / "bates"),
        "options": {"prefix": "LEG-", "startNumber": 10, "digits": 4},
    }, store)
    assert len(bt["outputs"]) == 2
    assert bt["lastNumber"] == 15
    bd = pymupdf.open(bt["outputs"][1])
    assert "LEG-0014" in bd[0].get_text()
    bd.close()

    # 30. Create Bookmarks
    bm = dispatch_tool("pdf-bookmarks", {
        "files": [str(sample_pdf)],
        "outputDir": str(tmp_path),
        "options": {"bookmarks": [{"level": 1, "title": "Start", "page": 1}, {"level": 2, "title": "Sub", "page": 2}]},
    }, store)
    bmd = pymupdf.open(bm["outputs"][0])
    assert len(bmd.get_toc()) == 2
    bmd.close()

    # 31. Crop
    cr = dispatch_tool("crop-pdf", {
        "files": [str(sample_pdf)],
        "outputDir": str(tmp_path),
        "options": {"cropNorm": {"x": 0.1, "y": 0.1, "w": 0.5, "h": 0.5}},
    }, store)
    crd = pymupdf.open(cr["outputs"][0])
    assert crd[0].rect.width < 320
    crd.close()

    # 32. Edit Metadata
    md = dispatch_tool("edit-pdf-metadata", {
        "files": [str(sample_pdf)],
        "outputDir": str(tmp_path),
        "options": {"title": "New Title", "author": "Prism Author"},
    }, store)
    mdd = pymupdf.open(md["outputs"][0])
    assert mdd.metadata["title"] == "New Title"
    assert mdd.metadata["author"] == "Prism Author"
    mdd.close()

    # 33. Extract Images
    ei = dispatch_tool("extract-images-from-pdf", {
        "files": [str(sample_pdf)],
        "outputDir": str(tmp_path / "ext_imgs"),
        "options": {"format": "png", "createZip": True},
    }, store)
    assert len(ei["outputs"]) == 1
    assert Path(ei["zipPath"]).exists()

    # 34. Flip
    fl = dispatch_tool("flip-pdf", {"files": [str(sample_pdf)], "outputDir": str(tmp_path), "options": {"direction": "horizontal"}}, store)
    assert Path(fl["outputs"][0]).exists()

    # 35. Grayscale
    gs = dispatch_tool("grayscale-pdf", {"files": [str(sample_pdf)], "outputDir": str(tmp_path), "options": {"mode": "vector"}}, store)
    assert Path(gs["outputs"][0]).exists()

    # 36. Header & Footer
    hf = dispatch_tool("header-footer-pdf", {
        "files": [str(sample_pdf)],
        "outputDir": str(tmp_path),
        "options": {"headerLeft": "[FILENAME]", "footerCenter": "Pg [PAGE]/[TOTAL_PAGES]"},
    }, store)
    hfd = pymupdf.open(hf["outputs"][0])
    assert "Pg 1/4" in hfd[0].get_text()
    hfd.close()

    # 37. N-up
    nu = dispatch_tool("n-up-pdf", {"files": [str(sample_pdf)], "outputDir": str(tmp_path), "options": {"pagesPerSheet": 4, "drawBorder": True}}, store)
    nud = pymupdf.open(nu["outputs"][0])
    assert len(nud) == 1
    nud.close()

    # 38. Page Numbers
    pn = dispatch_tool("page-numbers-pdf", {"files": [str(sample_pdf)], "outputDir": str(tmp_path), "options": {"format": "[ROMAN_PAGE]", "skipFirst": True}}, store)
    pnd = pymupdf.open(pn["outputs"][0])
    assert "i" in pnd[1].get_text()
    pnd.close()

    # 39. Rename
    rn = dispatch_tool("rename-pdf", {"files": [str(sample_pdf)], "outputDir": str(tmp_path / "renamed"), "options": {"mode": "regex", "regex": r"(Invoice #\d+)"}}, store)
    assert "Invoice #1001.pdf" in Path(rn["outputs"][0]).name

    # 40. Repair (corrupt trailer slightly to exercise recovery!)
    corrupt = tmp_path / "damaged.pdf"
    raw = sample_pdf.read_bytes()
    corrupt.write_bytes(raw[:-25])
    rp = dispatch_tool("repair-pdf", {"files": [str(corrupt)], "outputDir": str(tmp_path)}, store)
    rpd = pymupdf.open(rp["outputs"][0])
    assert len(rpd) == 4
    rpd.close()

    # 41. Resize
    rs = dispatch_tool("resize-pdf", {
        "files": [str(second_pdf)],
        "outputDir": str(tmp_path),
        "options": {"pageSize": "A4", "padLeft": 20, "padRight": 20},
    }, store)
    rsd = pymupdf.open(rs["outputs"][0])
    assert abs(rsd[0].rect.width - (595.28 + 40)) < 2.0
    rsd.close()

    # 42. Rotate
    rt = dispatch_tool("rotate-pdf-pages", {"files": [str(sample_pdf)], "outputDir": str(tmp_path), "options": {"pageRotations": {"0": 90, "1": 180}}}, store)
    rtd = pymupdf.open(rt["outputs"][0])
    assert rtd[0].rotation == 90
    assert rtd[1].rotation == 180
    rtd.close()

    # 43. Remove Annotations
    ra = dispatch_tool("delete-pdf-annotations", {"files": [str(sample_pdf)], "outputDir": str(tmp_path), "options": {"removeAll": True}}, store)
    rad = pymupdf.open(ra["outputs"][0])
    assert len(list(rad[0].annots() or [])) == 0
    rad.close()
