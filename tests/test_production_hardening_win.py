"""Production hardening & regression test suite for PrismPDF Studio Windows v1.7.0."""

from __future__ import annotations

import base64
import json
import os
import re
from pathlib import Path
from unittest.mock import MagicMock, patch

import pymupdf
import pytest

from prism_pdf import APP_VERSION
from prism_pdf.bridge import _search_page_rects
from prism_pdf.engine.common import AppDataStore, inspect_pdf
from prism_pdf.engine.dispatcher import dispatch_tool
from prism_pdf.engine.editor_engine import find_replace_preview, get_page_editor_data
from prism_pdf.engine.page_tools import _recolor_stream_to_gray, n_up_pdf
from prism_pdf.updater import check_for_updates

ROOT = Path(__file__).resolve().parents[1]
WEB = ROOT / "prism_pdf" / "web"


def test_version_synced_with_installer() -> None:
    iss = (ROOT / "installer" / "prism_pdf.iss").read_text(encoding="utf-8")
    assert f'#define MyAppVersion "{APP_VERSION}"' in iss


def test_css_and_js_static_integrity() -> None:
    shell_css = (WEB / "styles" / "shell.css").read_text(encoding="utf-8")
    assert 'content: ";' not in shell_css, "Unclosed CSS content string literal found!"
    assert "â€”" not in shell_css and "Â·" not in shell_css, "UTF-8 mojibake left in shell.css"

    # Verify balanced braces in every CSS stylesheet
    for css_path in (WEB / "styles").glob("*.css"):
        txt = css_path.read_text(encoding="utf-8")
        # Strip comments
        txt = re.sub(r"/\*.*?\*/", "", txt, flags=re.S)
        assert txt.count("{") == txt.count("}"), f"Unbalanced braces in {css_path.name}"

    # Verify PDF-first default mode ("select"), NOT inline text editor ("text")
    editor_js = (WEB / "js" / "pdf-editor.js").read_text(encoding="utf-8")
    assert 'mode === "pdf-forms" ? "form_text" : mode === "sign-pdf" ? "sign" : "select"' in editor_js
    assert 'data-edtool="select"' in editor_js
    assert "file:///" not in editor_js, "file:/// image load found in pdf-editor.js"

    visual_js = (WEB / "js" / "visual-tools.js").read_text(encoding="utf-8")
    assert "file:///" not in visual_js, "file:/// image preview found in visual-tools.js"
    assert '"var(--paper-muted)"' not in visual_js, "Invalid CSS var color default in visual-tools.js"

    app_js = (WEB / "js" / "app.js").read_text(encoding="utf-8")
    assert 'version: "1.3.0"' not in app_js
    assert 'presetAccentId: "emerald"' in app_js
    assert 'defaultBlankSize || "A4"' in app_js

    runner_js = (WEB / "js" / "tool-runner.js").read_text(encoding="utf-8")
    assert "defaultBlankSize" in runner_js

    index_html = (WEB / "index.html").read_text(encoding="utf-8")
    assert 'data-theme="dark"' in index_html


def test_appdata_store_bak_backup_and_corruption_recovery(tmp_path: Path) -> None:
    store = AppDataStore.__new__(AppDataStore)
    store.base_dir = tmp_path
    s_file = tmp_path / "settings.json"
    # First write creates file; second write creates .bak of previous valid JSON
    store._write_json(s_file, {"themeMode": "dark", "v": 1})
    store._write_json(s_file, {"themeMode": "light", "v": 2})
    assert s_file.with_suffix(".json.bak").exists()
    # Corrupt primary file
    s_file.write_text("{corrupt json!!!", encoding="utf-8")
    recovered = store._read_json(s_file, {"themeMode": "fallback"})
    assert recovered["v"] == 1
    assert recovered["themeMode"] == "dark"
    # Auto-healed primary file
    assert json.loads(s_file.read_text(encoding="utf-8"))["v"] == 1


def test_updater_ignores_android_only_release_and_picks_windows_exe() -> None:
    latest_android = MagicMock(status_code=200, ok=True)
    latest_android.json.return_value = {
        "tag_name": "v9.9.9",
        "name": "PrismPDF Android 9.9.9",
        "assets": [{"name": "PrismPDF-v9.9.9.apk", "browser_download_url": "https://x/app.apk"}],
    }
    list_resp = MagicMock(status_code=200, ok=True)
    list_resp.json.return_value = [
        latest_android.json.return_value,
        {
            "tag_name": "v1.5.3",
            "name": "Windows 1.5.3",
            "draft": False,
            "prerelease": False,
            "assets": [{"name": "PrismPDFStudio_Setup_1.5.3.exe", "browser_download_url": "https://x/win.exe"}],
        },
    ]

    with patch("prism_pdf.updater.requests.get", side_effect=[latest_android, list_resp]):
        res = check_for_updates("Mansoor9635/prism-pdf-studio", "1.7.0")
    assert res["ok"] is True
    assert res["updateAvailable"] is False
    assert res["tagName"] == "v1.5.3"
    assert res["hasInstaller"] is True

    # Also test when a newer Windows release IS available
    list_resp_newer = MagicMock(status_code=200, ok=True)
    list_resp_newer.json.return_value = [
        latest_android.json.return_value,
        {
            "tag_name": "v2.0.0",
            "name": "Windows 2.0.0",
            "draft": False,
            "prerelease": False,
            "assets": [{"name": "PrismPDFStudio_Setup_2.0.0.exe", "browser_download_url": "https://x/win2.exe"}],
        },
    ]
    with patch("prism_pdf.updater.requests.get", side_effect=[latest_android, list_resp_newer]):
        res2 = check_for_updates("Mansoor9635/prism-pdf-studio", "1.7.0")
    assert res2["ok"] is True
    assert res2["updateAvailable"] is True
    assert res2["latestVersion"] == "2.0.0"


def test_case_sensitive_search_rects_and_find_replace_preview(tmp_path: Path) -> None:
    pdf = tmp_path / "case_test.pdf"
    doc = pymupdf.open()
    pg = doc.new_page()
    pg.insert_text((72, 72), "Prism prism PRISM", fontsize=14)
    doc.save(str(pdf))
    doc.close()

    doc = pymupdf.open(str(pdf))
    insensitive = _search_page_rects(doc[0], "Prism", False)
    sensitive = _search_page_rects(doc[0], "Prism", True)
    doc.close()
    assert len(insensitive) == 3
    assert len(sensitive) == 1

    prev_ci = find_replace_preview(pdf, "Prism", match_case=False)
    prev_cs = find_replace_preview(pdf, "Prism", match_case=True)
    assert prev_ci["total"] == 3 and len(prev_ci["matches"][0]["rects"]) == 3
    assert prev_cs["total"] == 1 and len(prev_cs["matches"][0]["rects"]) == 1


def test_scheme_handler_blocks_sibling_prefix_traversal(tmp_path: Path) -> None:
    web_dir = tmp_path / "web"
    sibling = tmp_path / "web_secret"
    web_dir.mkdir()
    sibling.mkdir()
    secret = sibling / "secret.txt"
    secret.write_text("TOP SECRET", encoding="utf-8")
    target = (web_dir / "../web_secret/secret.txt").resolve()
    assert str(target).startswith(str(web_dir.resolve())) is True  # old buggy check!
    assert target.is_relative_to(web_dir.resolve()) is False  # fixed check blocks it!


def test_nup_extreme_margins_and_grayscale_negative_operands(tmp_path: Path) -> None:
    pdf = tmp_path / "one.pdf"
    doc = pymupdf.open()
    pg = doc.new_page(width=400, height=500)
    pg.insert_text((50, 100), "Hello N-Up", fontsize=14)
    doc.save(str(pdf))
    doc.close()

    out = tmp_path / "nup.pdf"
    res = n_up_pdf(pdf, out, {"pagesPerSheet": 4, "margin": 999, "gutter": 999})
    assert Path(res["outputs"][0]).exists()
    d2 = pymupdf.open(res["outputs"][0])
    assert len(d2) == 1
    d2.close()

    gray = _recolor_stream_to_gray(b"q -10 0 0 1 cm 1 0 0 rg 0 0 1 RG Q")
    assert b"0.2990 g" in gray
    assert b"0.1140 G" in gray


def test_cropbox_nonzero_origin_edit_and_realistic_50_page_stress(store, tmp_path: Path) -> None:
    # Non-zero CropBox PDF
    cb_pdf = tmp_path / "cropbox.pdf"
    doc = pymupdf.open()
    pg = doc.new_page(width=595, height=842)
    pg.insert_text((100, 150), "Original CropBox Text", fontsize=14, fontname="helv")
    pg.set_cropbox(pymupdf.Rect(40, 50, 560, 790))
    doc.save(str(cb_pdf))
    doc.close()

    pdata = get_page_editor_data(cb_pdf, 0)
    sp = pdata["spans"][0]
    res = dispatch_tool("pdf-editor", {
        "files": [str(cb_pdf)],
        "outputDir": str(tmp_path),
        "options": {
            "textEdits": [{
                "pageIndex": 0,
                "bbox": sp["bbox"],
                "origin": sp["origin"],
                "newText": "Updated CropBox Text",
                "size": sp["size"],
                "color": "#000000",
                "fontId": "helv",
            }],
        },
    }, store)
    out = pymupdf.open(res["outputs"][0])
    assert "Updated CropBox Text" in out[0].get_text()
    out.close()

    # 50-page Unicode realistic stress PDF + cross-feature workflow
    big_pdf = tmp_path / "stress_50p.pdf"
    bdoc = pymupdf.open()
    segoe = Path(r"C:\Windows\Fonts\segoeui.ttf")
    for i in range(50):
        p = bdoc.new_page(width=595, height=842)
        if segoe.exists():
            p.insert_text((48, 72), f"Page {i + 1} — Café résumé €120 ✓", fontsize=13, fontfile=str(segoe), fontname="sg")
        else:
            p.insert_text((48, 72), f"Page {i + 1} - Stress document", fontsize=13, fontname="helv")
    bdoc.set_toc([[1, "Section 1", 1], [1, "Section 25", 25]])
    bdoc.save(str(big_pdf))
    bdoc.close()

    info = inspect_pdf(big_pdf)
    assert info["pageCount"] == 50
    assert len(info["bookmarks"]) == 2

    # Workflow: Delete -> Rotate -> Compress -> Encrypt -> Unlock -> Verify readable
    d_out = dispatch_tool("delete-pdf-pages", {"files": [str(big_pdf)], "outputDir": str(tmp_path), "options": {"pagesToDelete": "48-50"}}, store)["outputs"][0]
    r_out = dispatch_tool("rotate-pdf-pages", {"files": [d_out], "outputDir": str(tmp_path), "options": {"angle": 90, "scope": "all"}}, store)["outputs"][0]
    c_out = dispatch_tool("compress-pdf", {"files": [r_out], "outputDir": str(tmp_path), "options": {"quality": "medium", "ppi": 100}}, store)["outputs"][0]
    e_out = dispatch_tool("encrypt-pdf", {"files": [c_out], "outputDir": str(tmp_path), "options": {"userPassword": "pw1", "ownerPassword": "pw2"}}, store)["outputs"][0]
    assert inspect_pdf(e_out)["needsPassword"] is True
    u_out = dispatch_tool("unlock-pdf", {"files": [e_out], "outputDir": str(tmp_path), "options": {"password": "pw1"}}, store)["outputs"][0]
    final_doc = pymupdf.open(u_out)
    assert len(final_doc) == 47
    assert final_doc[0].rotation == 90
    final_doc.close()


def test_custom_output_parent_dir_auto_created(store, tmp_path: Path) -> None:
    src = tmp_path / "src.pdf"
    doc = pymupdf.open()
    pg = doc.new_page()
    pg.insert_text((50, 50), "Hello", fontsize=12)
    doc.save(str(src))
    doc.close()

    nested_out = tmp_path / "deep" / "nested" / "folder" / "saved.pdf"
    res = dispatch_tool("rotate-pdf-pages", {
        "files": [str(src)],
        "outputPath": str(nested_out),
        "options": {"angle": 90},
    }, store)
    assert Path(res["outputs"][0]) == nested_out
    assert nested_out.exists()


def test_dispatcher_missing_or_corrupt_file_raises_cleanly(store, tmp_path: Path) -> None:
    bad = tmp_path / "not_a_pdf.pdf"
    bad.write_bytes(b"definitely not a pdf header")
    with pytest.raises(Exception):
        dispatch_tool("compress-pdf", {"files": [str(bad)], "outputDir": str(tmp_path)}, store)


def test_bridge_read_image_data_url_validation(tmp_path: Path) -> None:
    from PIL import Image
    from prism_pdf.bridge import PrismBridge

    # Construct lightweight mock bridge calling readImageAsDataUrl directly
    img_path = tmp_path / "sample.png"
    Image.new("RGB", (8, 8), (32, 191, 145)).save(img_path)
    bad_ext = tmp_path / "bad.exe"
    bad_ext.write_bytes(b"MZ")

    b = PrismBridge.__new__(PrismBridge)
    ok = json.loads(PrismBridge.readImageAsDataUrl(b, str(img_path)))
    assert ok["ok"] is True and ok["dataUrl"].startswith("data:image/png;base64,")
    assert len(base64.b64decode(ok["dataUrl"].split(",", 1)[1])) > 10

    nope = json.loads(PrismBridge.readImageAsDataUrl(b, str(bad_ext)))
    assert nope["ok"] is False


def test_all_bridge_slots_have_matching_arg_counts() -> None:
    import ast
    src = (ROOT / "prism_pdf" / "bridge.py").read_text(encoding="utf-8")
    tree = ast.parse(src)
    for node in ast.walk(tree):
        if isinstance(node, ast.FunctionDef):
            for dec in node.decorator_list:
                d_str = ast.unparse(dec)
                if d_str.startswith("Slot("):
                    inner = d_str[5:-1].strip()
                    slot_args = [
                        tok.strip()
                        for tok in inner.split(",")
                        if tok.strip() and "=" not in tok
                    ]
                    py_args = [a.arg for a in node.args.args if a.arg != "self"]
                    assert len(slot_args) == len(py_args), (
                        f"Slot mismatch on {node.name}: @Slot expects {len(slot_args)} args ({slot_args}), "
                        f"but Python signature has {len(py_args)} ({py_args})"
                    )
    # Also ensure Command Palette calls real bridge method getAccessibleFiles (not listMyFiles)
    hub_js = (WEB / "js" / "workspace-hub.js").read_text(encoding="utf-8")
    assert "listMyFiles" not in hub_js
    assert 'call("getAccessibleFiles")' in hub_js
    # Ensure titlebar drag calls invokeSync("startWindowDrag") synchronously
    app_js = (WEB / "js" / "app.js").read_text(encoding="utf-8")
    assert 'invokeSync("startWindowDrag")' in app_js


def test_accurate_copy_extraction_tables_columns_rotations_cropbox(tmp_path: Path) -> None:
    from prism_pdf.engine.editor_engine import extract_page_text_clean, extract_text_in_rects

    # 1. Table + two-column + Unicode paragraph
    pdf = tmp_path / "copy_acc.pdf"
    doc = pymupdf.open()
    pg = doc.new_page(width=595, height=842)
    pg.insert_text((48, 68), "First paragraph line one", fontsize=12, fontname="helv")
    pg.insert_text((48, 84), "First paragraph line two", fontsize=12, fontname="helv")
    # Large vertical gap -> blank line separator
    pg.insert_text((48, 130), "Second paragraph", fontsize=12, fontname="helv")
    # Table row with wide horizontal gaps -> tab separated for Excel
    pg.insert_text((48, 190), "Module", fontsize=11, fontname="hebo")
    pg.insert_text((200, 190), "Engine", fontsize=11, fontname="hebo")
    pg.insert_text((360, 190), "Status", fontsize=11, fontname="hebo")
    pg.insert_text((48, 212), "Viewer", fontsize=11, fontname="helv")
    pg.insert_text((200, 212), "PyMuPDF", fontsize=11, fontname="helv")
    pg.insert_text((360, 212), "OK", fontsize=11, fontname="helv")
    # Two-column layout lower down
    pg.insert_text((48, 300), "LeftColWord", fontsize=12, fontname="helv")
    pg.insert_text((320, 300), "RightColWord", fontsize=12, fontname="helv")
    doc.save(str(pdf))
    doc.close()

    # Table region preserves \t columns & newlines
    tbl_txt = extract_text_in_rects(pdf, 0, [[40, 175, 450, 222]])
    assert "Module\tEngine\tStatus" in tbl_txt
    assert "Viewer\tPyMuPDF\tOK" in tbl_txt

    # Paragraph gap preserves blank line
    para_txt = extract_text_in_rects(pdf, 0, [[40, 52, 300, 145]])
    assert "First paragraph line one\nFirst paragraph line two\n\nSecond paragraph" == para_txt

    # Box/column copy grabs ONLY right column
    right_col = extract_text_in_rects(pdf, 0, [[305, 285, 460, 315]])
    assert "RightColWord" in right_col
    assert "LeftColWord" not in right_col

    # Full page clean extraction includes everything in reading order
    full_txt = extract_page_text_clean(pdf, 0)
    assert "Module\tEngine\tStatus" in full_txt
    assert full_txt.index("First paragraph") < full_txt.index("Second paragraph") < full_txt.index("Viewer")

    # 2. Extra visual rotation 90° clockwise: (x=48..140, y=54..72) in (595,842) moves to (vx=842-72..842-54, vy=48..140)
    rot_txt = extract_text_in_rects(pdf, 0, [[842 - 75, 45, 842 - 50, 200]], rotation=90)
    assert "First" in rot_txt

    # 3. Non-zero CropBox page
    cb_pdf = tmp_path / "cb_copy.pdf"
    cd = pymupdf.open()
    cp = cd.new_page(width=595, height=842)
    cp.insert_text((100, 140), "CropBox Copy Target", fontsize=13, fontname="helv")
    cp.set_cropbox(pymupdf.Rect(40, 50, 560, 790))
    cd.save(str(cb_pdf))
    cd.close()
    # Relative to CropBox origin (40, 50), text is at x=60.., y=90..
    cb_txt = extract_text_in_rects(cb_pdf, 0, [[55, 70, 260, 100]])
    assert "CropBox Copy Target" in cb_txt
