"""Pytest fixtures generating sample PDFs, scanned/tilted docs, forms, tables, DOCX, HTML, and images."""

from __future__ import annotations

import io
from pathlib import Path

import openpyxl
import pymupdf
import pytest
from docx import Document as DocxDocument
from PIL import Image, ImageDraw, ImageFont

from prism_pdf.engine.common import AppDataStore


@pytest.fixture
def store(tmp_path: Path, monkeypatch) -> AppDataStore:
    monkeypatch.setenv("LOCALAPPDATA", str(tmp_path))
    return AppDataStore()


@pytest.fixture
def sample_pdf(tmp_path: Path) -> Path:
    p = tmp_path / "sample_4p.pdf"
    doc = pymupdf.open()
    for i in range(1, 5):
        page = doc.new_page(width=595.28, height=841.89)
        page.insert_text((72, 90), f"Chapter {i}: PrismPDF Heading", fontsize=20, fontname="helv", color=(0.1, 0.2, 0.6))
        page.insert_text((72, 140), f"Body paragraph on page {i}. Invoice #{1000 + i}.", fontsize=12, fontname="helv")
        # Draw a table-like grid on page 1
        if i == 1:
            x0, y0, x1, y1 = 72, 200, 480, 320
            for yy in (200, 240, 280, 320):
                page.draw_line((x0, yy), (x1, yy))
            for xx in (72, 220, 350, 480):
                page.draw_line((xx, y0), (xx, y1))
            headers = ["Item", "Qty", "Price"]
            row1 = ["Widget A", "4", "$25"]
            row2 = ["Widget B", "2", "$40"]
            for r_idx, row in enumerate([headers, row1, row2]):
                for c_idx, val in enumerate(row):
                    cx = [82, 230, 360][c_idx]
                    cy = [225, 265, 305][r_idx]
                    page.insert_text((cx, cy), val, fontsize=11)

            # Embed a crisp color image
            im = Image.new("RGB", (240, 160), (45, 160, 235))
            d = ImageDraw.Draw(im)
            d.rectangle([20, 20, 220, 140], fill=(240, 90, 120))
            buf = io.BytesIO()
            im.save(buf, format="PNG")
            page.insert_image(pymupdf.Rect(72, 360, 260, 480), stream=buf.getvalue())

            # Add highlight + sticky note annotation
            page.add_highlight_annot(pymupdf.Rect(70, 128, 220, 145))
            page.add_text_annot((300, 140), "Sample note")

            # Add interactive widget form field
            w = pymupdf.Widget()
            w.rect = pymupdf.Rect(72, 510, 260, 534)
            w.field_name = "customer_name"
            w.field_type = pymupdf.PDF_WIDGET_TYPE_TEXT
            w.field_value = "Initial Name"
            page.add_widget(w)

            # Add underscore line for auto-detect forms
            page.insert_text((72, 570), "Signature: ________________________", fontsize=12)

    doc.set_toc([
        [1, "Chapter 1 Intro", 1],
        [1, "Chapter 2 Details", 2],
        [1, "Chapter 3 Summary", 3],
        [1, "Chapter 4 Appendix", 4],
    ])
    doc.save(str(p))
    doc.close()
    return p


@pytest.fixture
def second_pdf(tmp_path: Path) -> Path:
    p = tmp_path / "second_2p.pdf"
    doc = pymupdf.open()
    for i in range(1, 3):
        page = doc.new_page(width=612, height=792)
        page.insert_text((72, 100), f"Second Doc Page {i}", fontsize=16)
    doc.save(str(p))
    doc.close()
    return p


@pytest.fixture
def scanned_tilted_pdf(tmp_path: Path) -> Path:
    """Create a rasterized scanned PDF containing tilted crisp text for OCR + Deskew tests."""
    im = Image.new("RGB", (1200, 1600), (255, 255, 255))
    draw = ImageDraw.Draw(im)
    try:
        font = ImageFont.truetype("arial.ttf", 48)
    except Exception:
        font = ImageFont.load_default()
    for y_off, line in enumerate([
        "INVOICE DOCUMENT NUMBER 2026",
        "Customer Name: Alice Johnson",
        "Total Amount Due: $450.00",
        "Thank you for your business",
    ]):
        draw.text((120, 200 + y_off * 110), line, fill=(10, 10, 10), font=font)

    tilted = im.rotate(4.0, expand=False, fillcolor=(255, 255, 255))
    buf = io.BytesIO()
    tilted.save(buf, format="PNG")

    p = tmp_path / "scanned_tilted.pdf"
    doc = pymupdf.open()
    page = doc.new_page(width=595, height=842)
    page.insert_image(page.rect, stream=buf.getvalue())
    doc.save(str(p))
    doc.close()
    return p


@pytest.fixture
def wide_spread_pdf(tmp_path: Path) -> Path:
    p = tmp_path / "spread.pdf"
    doc = pymupdf.open()
    page = doc.new_page(width=1190, height=842)
    page.insert_text((100, 100), "Left Half Page", fontsize=18)
    page.insert_text((700, 100), "Right Half Page", fontsize=18)
    doc.save(str(p))
    doc.close()
    return p


@pytest.fixture
def sample_images(tmp_path: Path) -> list[Path]:
    paths = []
    for idx, col in enumerate([(30, 144, 255), (16, 185, 129)], start=1):
        im = Image.new("RGB", (400, 300), col)
        out = tmp_path / f"img_{idx}.png"
        im.save(out)
        paths.append(out)
    return paths


@pytest.fixture
def sample_docx(tmp_path: Path) -> Path:
    p = tmp_path / "sample.docx"
    d = DocxDocument()
    d.add_heading("PrismPDF Word Test", level=1)
    d.add_paragraph("This Word document tests offline Word to PDF conversion.")
    d.save(str(p))
    return p
