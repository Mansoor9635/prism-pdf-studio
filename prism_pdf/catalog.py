"""Authoritative catalog of all 43 PDF tools across Sejda categories."""

from typing import Any

CATEGORIES: list[dict[str, str]] = [
    {"id": "popular", "label": "Most Popular", "icon": "sparkles"},
    {"id": "edit_sign", "label": "Edit & Sign", "icon": "pen"},
    {"id": "merge", "label": "Merge & Organize", "icon": "layers"},
    {"id": "split", "label": "Split & Extract", "icon": "scissors"},
    {"id": "compress_scans", "label": "Compress & Scans", "icon": "zap"},
    {"id": "security", "label": "Security", "icon": "shield"},
    {"id": "convert_from", "label": "Convert from PDF", "icon": "export"},
    {"id": "convert_to", "label": "Convert to PDF", "icon": "import"},
    {"id": "others", "label": "Page & Others", "icon": "sliders"},
]

TOOLS: list[dict[str, Any]] = [
    # --- Edit & Sign (4) ---
    {
        "id": "pdf-editor",
        "name": "PDF Editor",
        "subtitle": "Edit existing text, add text, links, images, stamps, signatures, shapes, whiteout, annotations & forms.",
        "category": "edit_sign",
        "popular": True,
        "icon": "pen",
        "workspace": "editor",
        "inputKind": "pdf_or_blank",
        "multiple": False,
        "batch": False,
    },
    {
        "id": "sign-pdf",
        "name": "Fill & Sign",
        "subtitle": "Fill PDF forms, insert checkmarks and dates, and draw, type, or upload reusable signatures.",
        "category": "edit_sign",
        "popular": True,
        "icon": "signature",
        "workspace": "fill_sign",
        "inputKind": "pdf",
        "multiple": False,
        "batch": False,
    },
    {
        "id": "pdf-forms",
        "name": "Create Forms",
        "subtitle": "Turn static PDFs into fillable interactive forms with auto-detected or custom AcroForm fields.",
        "category": "edit_sign",
        "popular": False,
        "icon": "form",
        "workspace": "form_builder",
        "inputKind": "pdf_or_blank",
        "multiple": False,
        "batch": False,
    },
    {
        "id": "delete-pdf-pages",
        "name": "Delete Pages",
        "subtitle": "Visually select and remove unwanted pages or ranges from a PDF document.",
        "category": "edit_sign",
        "popular": True,
        "icon": "trash",
        "workspace": "visual_delete",
        "inputKind": "pdf",
        "multiple": False,
        "batch": False,
    },

    # --- Merge & Organize (3) ---
    {
        "id": "merge-pdf",
        "name": "Merge",
        "subtitle": "Combine multiple PDFs and images into one with TOC, bookmarks, double-sided padding & form merging.",
        "category": "merge",
        "popular": True,
        "icon": "merge",
        "workspace": "visual_merge",
        "inputKind": "pdf_or_image",
        "multiple": True,
        "batch": False,
    },
    {
        "id": "alternate-mix-pdf",
        "name": "Alternate & Mix",
        "subtitle": "Interleave pages from two or more PDFs (supports reverse order for front/back duplex scans).",
        "category": "merge",
        "popular": False,
        "icon": "shuffle",
        "workspace": "alternate_mix",
        "inputKind": "pdf",
        "multiple": True,
        "batch": False,
    },
    {
        "id": "organize-pdf",
        "name": "Organize",
        "subtitle": "Visually reorder, rotate, duplicate, delete, insert blank pages, and combine PDFs.",
        "category": "merge",
        "popular": False,
        "icon": "grid",
        "workspace": "visual_organize",
        "inputKind": "pdf_or_image",
        "multiple": True,
        "batch": False,
    },

    # --- Split (6) ---
    {
        "id": "split-pdf",
        "name": "Split by Pages",
        "subtitle": "Split by visual scissors, every X pages, every even page, specific ranges, or individual pages.",
        "category": "split",
        "popular": True,
        "icon": "scissors",
        "workspace": "visual_split",
        "inputKind": "pdf",
        "multiple": False,
        "batch": False,
    },
    {
        "id": "extract-pdf-pages",
        "name": "Extract Pages",
        "subtitle": "Create a new PDF (or separate PDFs) containing only your selected pages.",
        "category": "split",
        "popular": True,
        "icon": "extract",
        "workspace": "visual_extract",
        "inputKind": "pdf",
        "multiple": False,
        "batch": False,
    },
    {
        "id": "split-pdf-by-outline",
        "name": "Split by Bookmarks",
        "subtitle": "Extract chapters into separate PDF files based on table-of-contents bookmark levels.",
        "category": "split",
        "popular": False,
        "icon": "bookmark",
        "workspace": "split_bookmarks",
        "inputKind": "pdf",
        "multiple": False,
        "batch": False,
    },
    {
        "id": "split-pdf-down-the-middle",
        "name": "Split in Half",
        "subtitle": "Split two-page scans (A3 to 2x A4) vertically or horizontally, including RTL book mode.",
        "category": "split",
        "popular": False,
        "icon": "columns",
        "workspace": "split_half",
        "inputKind": "pdf",
        "multiple": False,
        "batch": False,
    },
    {
        "id": "split-pdf-by-size",
        "name": "Split by Size",
        "subtitle": "Split large PDFs into smaller parts that stay under your target file size limit.",
        "category": "split",
        "popular": False,
        "icon": "package",
        "workspace": "standard",
        "inputKind": "pdf",
        "multiple": False,
        "batch": False,
    },
    {
        "id": "split-pdf-by-text",
        "name": "Split by Text",
        "subtitle": "Automatically split whenever text in a chosen page area or regex pattern changes.",
        "category": "split",
        "popular": False,
        "icon": "scan-text",
        "workspace": "split_text",
        "inputKind": "pdf",
        "multiple": False,
        "batch": False,
    },

    # --- Compress & Scans (3) ---
    {
        "id": "compress-pdf",
        "name": "Compress",
        "subtitle": "Reduce PDF file size with custom image quality, DPI downsampling, font optimization & grayscale.",
        "category": "compress_scans",
        "popular": True,
        "icon": "compress",
        "workspace": "standard",
        "inputKind": "pdf",
        "multiple": True,
        "batch": True,
    },
    {
        "id": "deskew-pdf",
        "name": "Deskew",
        "subtitle": "Automatically measure skew angle and straighten crooked scanned PDF pages.",
        "category": "compress_scans",
        "popular": False,
        "icon": "align",
        "workspace": "standard",
        "inputKind": "pdf",
        "multiple": True,
        "batch": True,
    },
    {
        "id": "ocr-pdf",
        "name": "OCR",
        "subtitle": "Offline neural OCR converts scanned PDFs into searchable PDFs and extractable text.",
        "category": "compress_scans",
        "popular": False,
        "icon": "eye",
        "workspace": "standard",
        "inputKind": "pdf_or_image",
        "multiple": True,
        "batch": True,
    },

    # --- Security (4) ---
    {
        "id": "encrypt-pdf",
        "name": "Protect",
        "subtitle": "Encrypt PDFs with AES-256 open/owner passwords and granular print/copy/edit permissions.",
        "category": "security",
        "popular": False,
        "icon": "lock",
        "workspace": "standard",
        "inputKind": "pdf",
        "multiple": True,
        "batch": True,
    },
    {
        "id": "unlock-pdf",
        "name": "Unlock",
        "subtitle": "Remove password protection and editing/printing restrictions from PDF documents.",
        "category": "security",
        "popular": False,
        "icon": "unlock",
        "workspace": "standard",
        "inputKind": "pdf",
        "multiple": True,
        "batch": True,
    },
    {
        "id": "watermark-pdf",
        "name": "Watermark",
        "subtitle": "Stamp customizable text or image watermarks (tiled, diagonal, behind/above) with live preview.",
        "category": "security",
        "popular": False,
        "icon": "droplet",
        "workspace": "visual_watermark",
        "inputKind": "pdf",
        "multiple": True,
        "batch": True,
    },
    {
        "id": "flatten-pdf",
        "name": "Flatten",
        "subtitle": "Make fillable forms, signatures & annotations permanently read-only (vector or print-scan).",
        "category": "security",
        "popular": False,
        "icon": "layers-flat",
        "workspace": "standard",
        "inputKind": "pdf",
        "multiple": True,
        "batch": True,
    },

    # --- Convert from PDF (5) ---
    {
        "id": "pdf-to-word",
        "name": "PDF to Word",
        "subtitle": "Convert PDF documents into editable Microsoft Word (.docx) files preserving tables & images.",
        "category": "convert_from",
        "popular": True,
        "icon": "file-doc",
        "workspace": "standard",
        "inputKind": "pdf",
        "multiple": True,
        "batch": True,
    },
    {
        "id": "pdf-to-excel",
        "name": "PDF to Excel",
        "subtitle": "Detect and extract PDF tables into formatted Excel (.xlsx) workbooks or CSV files.",
        "category": "convert_from",
        "popular": False,
        "icon": "table",
        "workspace": "pdf_excel",
        "inputKind": "pdf",
        "multiple": True,
        "batch": True,
    },
    {
        "id": "pdf-to-ppt",
        "name": "PDF to PPT",
        "subtitle": "Convert PDF pages into PowerPoint (.pptx) presentations (editable text/images or slides).",
        "category": "convert_from",
        "popular": False,
        "icon": "presentation",
        "workspace": "standard",
        "inputKind": "pdf",
        "multiple": True,
        "batch": True,
    },
    {
        "id": "pdf-to-jpg",
        "name": "PDF to JPG / Images",
        "subtitle": "Export PDF pages to high-DPI JPG, PNG, WebP, or single/multi-page TIFF images.",
        "category": "convert_from",
        "popular": False,
        "icon": "image",
        "workspace": "standard",
        "inputKind": "pdf",
        "multiple": True,
        "batch": True,
    },
    {
        "id": "extract-text-from-pdf",
        "name": "PDF to Text",
        "subtitle": "Extract clean plain text (.txt) from PDFs in reading order or layout-preserving mode.",
        "category": "convert_from",
        "popular": False,
        "icon": "file-text",
        "workspace": "standard",
        "inputKind": "pdf",
        "multiple": True,
        "batch": True,
    },

    # --- Convert to PDF (3) ---
    {
        "id": "html-to-pdf",
        "name": "HTML to PDF",
        "subtitle": "Convert HTML files, custom HTML markup, or web URLs to crisp PDFs via Chromium engine.",
        "category": "convert_to",
        "popular": False,
        "icon": "code",
        "workspace": "html_to_pdf",
        "inputKind": "html",
        "multiple": True,
        "batch": False,
    },
    {
        "id": "jpg-to-pdf",
        "name": "JPG / Images to PDF",
        "subtitle": "Convert JPG, PNG, BMP, TIFF, WebP & GIF images to PDF with custom size, orientation & margins.",
        "category": "convert_to",
        "popular": False,
        "icon": "images",
        "workspace": "visual_images_to_pdf",
        "inputKind": "images",
        "multiple": True,
        "batch": False,
    },
    {
        "id": "word-to-pdf",
        "name": "Word to PDF",
        "subtitle": "Convert .docx / .doc / .rtf documents to PDF using Office Word or built-in offline renderer.",
        "category": "convert_to",
        "popular": False,
        "icon": "file-doc",
        "workspace": "standard",
        "inputKind": "word",
        "multiple": True,
        "batch": True,
    },

    # --- Others (15) ---
    {
        "id": "bates-numbering-pdf",
        "name": "Bates Numbering",
        "subtitle": "Apply continuous Bates numbering stamps across one or multiple legal/archive PDFs.",
        "category": "others",
        "popular": False,
        "icon": "hash",
        "workspace": "visual_header_footer",
        "inputKind": "pdf",
        "multiple": True,
        "batch": True,
    },
    {
        "id": "pdf-bookmarks",
        "name": "Create Bookmarks",
        "subtitle": "Build, edit, nest, or auto-generate clickable PDF table-of-contents bookmarks.",
        "category": "others",
        "popular": False,
        "icon": "bookmark",
        "workspace": "bookmarks_editor",
        "inputKind": "pdf",
        "multiple": False,
        "batch": False,
    },
    {
        "id": "crop-pdf",
        "name": "Crop",
        "subtitle": "Interactively crop margins, auto-trim whitespace, or set exact page crop dimensions.",
        "category": "others",
        "popular": True,
        "icon": "crop",
        "workspace": "visual_crop",
        "inputKind": "pdf",
        "multiple": False,
        "batch": False,
    },
    {
        "id": "edit-pdf-metadata",
        "name": "Edit Metadata",
        "subtitle": "Inspect, edit, or strip PDF Title, Author, Subject, Keywords, Creator, and custom metadata.",
        "category": "others",
        "popular": False,
        "icon": "tag",
        "workspace": "metadata_editor",
        "inputKind": "pdf",
        "multiple": False,
        "batch": False,
    },
    {
        "id": "extract-images-from-pdf",
        "name": "Extract Images",
        "subtitle": "Inspect and extract embedded images from PDFs in original resolution or PNG/JPG.",
        "category": "others",
        "popular": False,
        "icon": "image-down",
        "workspace": "extract_images",
        "inputKind": "pdf",
        "multiple": False,
        "batch": False,
    },
    {
        "id": "flip-pdf",
        "name": "Flip",
        "subtitle": "Mirror PDF pages horizontally, vertically, or both across all or selected pages.",
        "category": "others",
        "popular": False,
        "icon": "flip",
        "workspace": "standard",
        "inputKind": "pdf",
        "multiple": True,
        "batch": True,
    },
    {
        "id": "grayscale-pdf",
        "name": "Grayscale",
        "subtitle": "Convert colored PDF text, graphics, and embedded images into crisp grayscale.",
        "category": "others",
        "popular": False,
        "icon": "contrast",
        "workspace": "standard",
        "inputKind": "pdf",
        "multiple": True,
        "batch": True,
    },
    {
        "id": "header-footer-pdf",
        "name": "Header & Footer",
        "subtitle": "Apply 6-zone headers and footers with dynamic page, total, filename, and date tokens.",
        "category": "others",
        "popular": False,
        "icon": "layout",
        "workspace": "visual_header_footer",
        "inputKind": "pdf",
        "multiple": True,
        "batch": True,
    },
    {
        "id": "n-up-pdf",
        "name": "N-up",
        "subtitle": "Impose 2, 4, 6, 8, 9, or 16 PDF pages onto a single sheet with borders & gutter control.",
        "category": "others",
        "popular": False,
        "icon": "grid-4",
        "workspace": "standard",
        "inputKind": "pdf",
        "multiple": True,
        "batch": True,
    },
    {
        "id": "page-numbers-pdf",
        "name": "Page Numbers",
        "subtitle": "Add customizable page numbers (numeric or Roman) with cover-skip and format presets.",
        "category": "others",
        "popular": False,
        "icon": "hash",
        "workspace": "visual_header_footer",
        "inputKind": "pdf",
        "multiple": True,
        "batch": True,
    },
    {
        "id": "rename-pdf",
        "name": "Rename",
        "subtitle": "Batch rename PDFs from selected page text regions, regex matches, or document metadata.",
        "category": "others",
        "popular": False,
        "icon": "rename",
        "workspace": "visual_rename",
        "inputKind": "pdf",
        "multiple": True,
        "batch": True,
    },
    {
        "id": "repair-pdf",
        "name": "Repair",
        "subtitle": "Rebuild corrupted cross-reference tables and recover pages from damaged PDF files.",
        "category": "others",
        "popular": False,
        "icon": "wrench",
        "workspace": "standard",
        "inputKind": "pdf",
        "multiple": True,
        "batch": True,
    },
    {
        "id": "resize-pdf",
        "name": "Resize",
        "subtitle": "Change page dimensions (A3, A4, Letter, Custom) or add uniform margins and padding.",
        "category": "others",
        "popular": False,
        "icon": "maximize",
        "workspace": "standard",
        "inputKind": "pdf",
        "multiple": True,
        "batch": True,
    },
    {
        "id": "rotate-pdf-pages",
        "name": "Rotate",
        "subtitle": "Visually rotate individual pages or batch-rotate all, odd, even, portrait, or landscape pages.",
        "category": "others",
        "popular": False,
        "icon": "rotate",
        "workspace": "visual_rotate",
        "inputKind": "pdf",
        "multiple": False,
        "batch": False,
    },
    {
        "id": "delete-pdf-annotations",
        "name": "Remove Annotations",
        "subtitle": "Selectively batch-remove highlights, notes, strikeouts, ink drawings, shapes, or links.",
        "category": "others",
        "popular": False,
        "icon": "eraser",
        "workspace": "standard",
        "inputKind": "pdf",
        "multiple": True,
        "batch": True,
    },
]

TOOL_BY_ID: dict[str, dict[str, Any]] = {t["id"]: t for t in TOOLS}
assert len(TOOLS) == 43, f"Expected 43 tools, got {len(TOOLS)}"

# --- Action-first Hub Categories, Quick Actions & Synonym Search ---
HUB_CATEGORIES: list[dict[str, str]] = [
    {"id": "all", "label": "All tools", "icon": "grid"},
    {"id": "favorites", "label": "Pinned", "icon": "star"},
    {"id": "create_edit", "label": "Create and edit", "icon": "pen"},
    {"id": "organize", "label": "Organize pages", "icon": "layers"},
    {"id": "convert", "label": "Convert files", "icon": "export"},
    {"id": "annotate_review", "label": "Annotate and review", "icon": "comment"},
    {"id": "sign_fill", "label": "Sign and fill", "icon": "signature"},
    {"id": "optimize", "label": "Optimize", "icon": "zap"},
    {"id": "protect", "label": "Protect", "icon": "shield"},
    {"id": "extract", "label": "Extract content", "icon": "extract"},
]

DEFAULT_QUICK_TOOL_IDS: list[str] = [
    "pdf-editor",
    "merge-pdf",
    "pdf-to-word",
    "sign-pdf",
    "compress-pdf",
    "jpg-to-pdf",
]

QUICK_LABEL_OVERRIDES: dict[str, str] = {
    "pdf-editor": "Edit a PDF",
    "merge-pdf": "Combine files",
    "pdf-to-word": "Convert a file",
    "sign-pdf": "Sign a PDF",
    "compress-pdf": "Compress PDF",
    "jpg-to-pdf": "Images to PDF",
    "split-pdf": "Split a PDF",
    "delete-pdf-pages": "Remove pages",
}

QUICK_SUBTITLE_OVERRIDES: dict[str, str] = {
    "pdf-editor": "Text, images and pages",
    "merge-pdf": "Merge into one PDF",
    "pdf-to-word": "Change file format",
    "sign-pdf": "Add your signature",
    "compress-pdf": "Reduce file size",
    "jpg-to-pdf": "Turn photos into PDF",
    "split-pdf": "Extract or divide pages",
    "delete-pdf-pages": "Remove unwanted pages",
}

TOOL_FORMAT_TAGS: dict[str, str] = {
    "pdf-to-word": "DOCX",
    "pdf-to-excel": "XLSX / CSV",
    "pdf-to-ppt": "PPTX",
    "pdf-to-jpg": "JPG / PNG",
    "extract-text-from-pdf": "TXT",
    "html-to-pdf": "HTML / URL",
    "jpg-to-pdf": "Images",
    "word-to-pdf": "DOCX / RTF",
    "encrypt-pdf": "AES-256",
    "ocr-pdf": "Searchable PDF",
    "extract-images-from-pdf": "PNG / JPG",
}

TOOL_SYNONYMS: dict[str, list[str]] = {
    "pdf-editor": ["edit text", "modify pdf", "write on pdf", "type", "annotate", "highlight", "draw", "inline edit", "edit a pdf"],
    "sign-pdf": ["add signature", "add a signature", "signature", "sign", "fill form", "initials", "autograph", "date", "checkmark"],
    "pdf-forms": ["make form", "fillable", "acroform", "input field", "create form", "survey"],
    "delete-pdf-pages": ["remove pages", "remove a page", "drop pages", "erase pages", "delete", "cut page"],
    "merge-pdf": ["combine pdfs", "combine documents", "combine files", "combine", "join", "append", "unite", "put together", "bind"],
    "alternate-mix-pdf": ["interleave", "duplex", "front back", "shuffle pages", "mix"],
    "organize-pdf": ["reorder", "rearrange", "move pages", "sort pages", "duplicate"],
    "split-pdf": ["divide", "separate", "break apart", "cut pdf", "split pages"],
    "extract-pdf-pages": ["export pages", "pull pages", "save pages", "copy pages"],
    "split-pdf-by-outline": ["split chapters", "bookmarks", "toc", "outline"],
    "split-pdf-down-the-middle": ["half", "two page scan", "book split", "a3 to a4", "middle"],
    "split-pdf-by-size": ["file size limit", "smaller chunks", "under mb"],
    "split-pdf-by-text": ["regex", "invoice number", "keyword split"],
    "compress-pdf": ["reduce size", "make a pdf smaller", "make smaller", "shrink", "smaller file", "optimize", "email size", "downsample", "mb to kb"],
    "deskew-pdf": ["straighten", "fix crooked", "tilt", "align scan"],
    "ocr-pdf": ["scan text", "searchable", "recognize text", "read image", "extract scanned"],
    "encrypt-pdf": ["lock document", "lock pdf", "password", "secure", "protect", "aes", "encrypt"],
    "unlock-pdf": ["remove password", "decrypt", "unprotect", "open lock"],
    "watermark-pdf": ["stamp", "confidential", "draft", "brand", "overlay"],
    "flatten-pdf": ["read only", "bake", "lock form", "finalize", "permanent"],
    "pdf-to-word": ["convert to word", "docx", "doc", "editable word", "convert", "change file format"],
    "pdf-to-excel": ["xlsx", "csv", "spreadsheet", "table extract", "convert"],
    "pdf-to-ppt": ["pptx", "powerpoint", "slides", "presentation", "convert"],
    "pdf-to-jpg": ["pdf to image", "export as an image", "export image", "png", "webp", "export picture", "photo", "convert"],
    "extract-text-from-pdf": ["txt", "plain text", "copy all text", "convert"],
    "html-to-pdf": ["make pdf", "web to pdf", "webpage", "markup", "create pdf"],
    "jpg-to-pdf": ["pictures to pdf", "images to pdf", "photos to pdf", "png to pdf", "make pdf", "create pdf"],
    "word-to-pdf": ["docx to pdf", "doc to pdf", "txt to pdf", "make pdf", "create pdf"],
    "bates-numbering-pdf": ["legal numbering", "exhibit", "bates stamp"],
    "pdf-bookmarks": ["table of contents", "outline", "chapters", "toc"],
    "crop-pdf": ["trim margins", "cut borders", "resize frame"],
    "edit-pdf-metadata": ["author", "title", "properties", "keywords", "info"],
    "extract-images-from-pdf": ["save pictures", "pull images", "embedded photos"],
    "flip-pdf": ["mirror", "horizontal flip", "vertical flip"],
    "grayscale-pdf": ["black and white", "monochrome", "bw", "save ink"],
    "header-footer-pdf": ["running header", "footer", "date stamp", "margin text"],
    "n-up-pdf": ["multiple pages per sheet", "handout", "2-up", "4-up", "impose"],
    "page-numbers-pdf": ["numbering", "roman numerals", "add numbers"],
    "rename-pdf": ["batch rename", "auto name", "title name"],
    "repair-pdf": ["fix corrupted", "broken pdf", "recover", "damaged"],
    "resize-pdf": ["a4", "letter", "a3", "scale page", "margins", "paper size"],
    "rotate-pdf-pages": ["turn page", "90 degrees", "landscape", "portrait", "orientation"],
    "delete-pdf-annotations": ["clean markup", "strip comments", "remove highlights", "erase notes"],
}

_HUB_CAT_LABEL = {c["id"]: c["label"].lower() for c in HUB_CATEGORIES}


def hub_category_for(tool_id: str) -> str:
    if tool_id in {"pdf-editor", "edit-pdf-metadata", "rename-pdf", "pdf-bookmarks", "header-footer-pdf", "page-numbers-pdf", "bates-numbering-pdf"}:
        return "create_edit"
    if tool_id in {"sign-pdf", "pdf-forms"}:
        return "sign_fill"
    if tool_id in {"delete-pdf-annotations"}:
        return "annotate_review"
    if tool_id in {
        "delete-pdf-pages", "merge-pdf", "alternate-mix-pdf", "organize-pdf",
        "split-pdf", "extract-pdf-pages", "split-pdf-by-outline", "split-pdf-down-the-middle",
        "split-pdf-by-size", "split-pdf-by-text", "rotate-pdf-pages", "crop-pdf", "flip-pdf",
        "n-up-pdf", "resize-pdf",
    }:
        return "organize"
    if tool_id in {
        "pdf-to-word", "pdf-to-excel", "pdf-to-ppt", "pdf-to-jpg",
        "html-to-pdf", "jpg-to-pdf", "word-to-pdf",
    }:
        return "convert"
    if tool_id in {"compress-pdf", "deskew-pdf", "ocr-pdf", "grayscale-pdf", "repair-pdf"}:
        return "optimize"
    if tool_id in {"encrypt-pdf", "unlock-pdf", "watermark-pdf", "flatten-pdf"}:
        return "protect"
    if tool_id in {"extract-images-from-pdf", "extract-text-from-pdf"}:
        return "extract"
    return "create_edit"


def quick_label(tool: dict[str, Any]) -> str:
    return QUICK_LABEL_OVERRIDES.get(tool["id"], tool["name"])


def search_tools(query: str) -> list[dict[str, Any]]:
    trimmed = (query or "").strip().lower()
    if not trimmed:
        return list(TOOLS)
    tokens = [tok for tok in trimmed.split() if tok]
    scored: list[tuple[int, str, dict[str, Any]]] = []
    for tool in TOOLS:
        name = tool["name"].lower()
        sub = tool["subtitle"].lower()
        syns = TOOL_SYNONYMS.get(tool["id"], [])
        hub_lbl = _HUB_CAT_LABEL.get(hub_category_for(tool["id"]), "")
        haystack = f"{name} {tool['id']} {sub} {hub_lbl} {' '.join(syns)}"
        if not all(tok in haystack for tok in tokens):
            continue
        if name == trimmed:
            score = 100
        elif name.startswith(trimmed):
            score = 85
        elif any(s == trimmed for s in syns):
            score = 80
        elif any(trimmed in s for s in syns):
            score = 70
        elif trimmed in name:
            score = 65
        elif trimmed in sub:
            score = 40
        else:
            score = 25
        scored.append((score, name, tool))
    scored.sort(key=lambda item: (-item[0], item[1]))
    return [item[2] for item in scored]
