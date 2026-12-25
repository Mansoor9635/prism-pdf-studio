package com.prismpdf.studio.data

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector

enum class ToolWorkspace {
    EDITOR,
    FILL_SIGN,
    FORM_BUILDER,
    VISUAL_DELETE,
    VISUAL_MERGE,
    ALTERNATE_MIX,
    VISUAL_ORGANIZE,
    VISUAL_SPLIT,
    VISUAL_EXTRACT,
    SPLIT_BOOKMARKS,
    SPLIT_HALF,
    SPLIT_TEXT,
    VISUAL_WATERMARK,
    PDF_EXCEL,
    HTML_TO_PDF,
    VISUAL_IMAGES_TO_PDF,
    VISUAL_HEADER_FOOTER,
    BOOKMARKS_EDITOR,
    VISUAL_CROP,
    METADATA_EDITOR,
    EXTRACT_IMAGES,
    VISUAL_RENAME,
    VISUAL_ROTATE,
    STANDARD
}

enum class ToolInputKind {
    PDF,
    PDF_OR_BLANK,
    PDF_OR_IMAGE,
    IMAGES,
    HTML,
    WORD
}

@Immutable
data class ToolCategory(
    val id: String,
    val label: String,
    val icon: ImageVector
)

@Immutable
data class PdfToolSpec(
    val id: String,
    val name: String,
    val subtitle: String,
    val categoryId: String,
    val popular: Boolean,
    val icon: ImageVector,
    val workspace: ToolWorkspace,
    val inputKind: ToolInputKind,
    val multiple: Boolean,
    val batch: Boolean
)

/**
 * Authoritative catalog of all 43 PDF tools matching desktop `prism_pdf/catalog.py`.
 * Uses one icon family (Material Icons Rounded, Apache 2.0) — zero Apple assets or emoji.
 */
object ToolCatalog {
    val CATEGORIES: List<ToolCategory> = listOf(
        ToolCategory("popular", "Popular", Icons.Rounded.AutoAwesome),
        ToolCategory("edit_sign", "Edit & Sign", Icons.Rounded.Edit),
        ToolCategory("merge", "Merge & Organize", Icons.Rounded.Layers),
        ToolCategory("split", "Split & Extract", Icons.Rounded.ContentCut),
        ToolCategory("compress_scans", "Compress & Scans", Icons.Rounded.Bolt),
        ToolCategory("security", "Security", Icons.Rounded.Shield),
        ToolCategory("convert_from", "Convert from PDF", Icons.Rounded.Output),
        ToolCategory("convert_to", "Convert to PDF", Icons.Rounded.Input),
        ToolCategory("others", "Page & Others", Icons.Rounded.Tune)
    )

    val TOOLS: List<PdfToolSpec> = listOf(
        // --- Edit & Sign (4) ---
        PdfToolSpec(
            id = "pdf-editor",
            name = "PDF Editor",
            subtitle = "Edit existing text, add text, links, images, stamps, signatures, shapes, whiteout & annotations.",
            categoryId = "edit_sign",
            popular = true,
            icon = Icons.Rounded.EditNote,
            workspace = ToolWorkspace.EDITOR,
            inputKind = ToolInputKind.PDF_OR_BLANK,
            multiple = false,
            batch = false
        ),
        PdfToolSpec(
            id = "sign-pdf",
            name = "Fill & Sign",
            subtitle = "Fill PDF forms, insert checkmarks and dates, and draw, type, or upload reusable signatures.",
            categoryId = "edit_sign",
            popular = true,
            icon = Icons.Rounded.Draw,
            workspace = ToolWorkspace.FILL_SIGN,
            inputKind = ToolInputKind.PDF,
            multiple = false,
            batch = false
        ),
        PdfToolSpec(
            id = "pdf-forms",
            name = "Create Forms",
            subtitle = "Turn static PDFs into fillable interactive forms with custom AcroForm fields.",
            categoryId = "edit_sign",
            popular = false,
            icon = Icons.Rounded.CheckBox,
            workspace = ToolWorkspace.FORM_BUILDER,
            inputKind = ToolInputKind.PDF_OR_BLANK,
            multiple = false,
            batch = false
        ),
        PdfToolSpec(
            id = "delete-pdf-pages",
            name = "Delete Pages",
            subtitle = "Visually select and remove unwanted pages or ranges from a PDF document.",
            categoryId = "edit_sign",
            popular = true,
            icon = Icons.Rounded.DeleteOutline,
            workspace = ToolWorkspace.VISUAL_DELETE,
            inputKind = ToolInputKind.PDF,
            multiple = false,
            batch = false
        ),

        // --- Merge & Organize (3) ---
        PdfToolSpec(
            id = "merge-pdf",
            name = "Merge",
            subtitle = "Combine multiple PDFs and images into one with bookmarks and double-sided padding.",
            categoryId = "merge",
            popular = true,
            icon = Icons.Rounded.MergeType,
            workspace = ToolWorkspace.VISUAL_MERGE,
            inputKind = ToolInputKind.PDF_OR_IMAGE,
            multiple = true,
            batch = false
        ),
        PdfToolSpec(
            id = "alternate-mix-pdf",
            name = "Alternate & Mix",
            subtitle = "Interleave pages from two or more PDFs (supports reverse order for duplex scans).",
            categoryId = "merge",
            popular = false,
            icon = Icons.Rounded.Shuffle,
            workspace = ToolWorkspace.ALTERNATE_MIX,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = false
        ),
        PdfToolSpec(
            id = "organize-pdf",
            name = "Organize",
            subtitle = "Visually reorder, rotate, duplicate, delete, insert blank pages, and combine PDFs.",
            categoryId = "merge",
            popular = false,
            icon = Icons.Rounded.GridView,
            workspace = ToolWorkspace.VISUAL_ORGANIZE,
            inputKind = ToolInputKind.PDF_OR_IMAGE,
            multiple = true,
            batch = false
        ),

        // --- Split & Extract (6) ---
        PdfToolSpec(
            id = "split-pdf",
            name = "Split by Pages",
            subtitle = "Split every X pages, every even page, specific ranges, or individual pages.",
            categoryId = "split",
            popular = true,
            icon = Icons.Rounded.ContentCut,
            workspace = ToolWorkspace.VISUAL_SPLIT,
            inputKind = ToolInputKind.PDF,
            multiple = false,
            batch = false
        ),
        PdfToolSpec(
            id = "extract-pdf-pages",
            name = "Extract Pages",
            subtitle = "Create a new PDF or separate PDFs containing only your selected pages.",
            categoryId = "split",
            popular = true,
            icon = Icons.Rounded.FileCopy,
            workspace = ToolWorkspace.VISUAL_EXTRACT,
            inputKind = ToolInputKind.PDF,
            multiple = false,
            batch = false
        ),
        PdfToolSpec(
            id = "split-pdf-by-outline",
            name = "Split by Bookmarks",
            subtitle = "Extract chapters into separate PDF files based on table-of-contents bookmarks.",
            categoryId = "split",
            popular = false,
            icon = Icons.Rounded.BookmarkBorder,
            workspace = ToolWorkspace.SPLIT_BOOKMARKS,
            inputKind = ToolInputKind.PDF,
            multiple = false,
            batch = false
        ),
        PdfToolSpec(
            id = "split-pdf-down-the-middle",
            name = "Split in Half",
            subtitle = "Split two-page scans (A3 to 2x A4) vertically or horizontally, including RTL mode.",
            categoryId = "split",
            popular = false,
            icon = Icons.Rounded.VerticalSplit,
            workspace = ToolWorkspace.SPLIT_HALF,
            inputKind = ToolInputKind.PDF,
            multiple = false,
            batch = false
        ),
        PdfToolSpec(
            id = "split-pdf-by-size",
            name = "Split by Size",
            subtitle = "Split large PDFs into smaller parts staying under your target file size limit.",
            categoryId = "split",
            popular = false,
            icon = Icons.Rounded.Inventory2,
            workspace = ToolWorkspace.STANDARD,
            inputKind = ToolInputKind.PDF,
            multiple = false,
            batch = false
        ),
        PdfToolSpec(
            id = "split-pdf-by-text",
            name = "Split by Text",
            subtitle = "Automatically split whenever text matching a keyword or regex pattern changes.",
            categoryId = "split",
            popular = false,
            icon = Icons.Rounded.DocumentScanner,
            workspace = ToolWorkspace.SPLIT_TEXT,
            inputKind = ToolInputKind.PDF,
            multiple = false,
            batch = false
        ),

        // --- Compress & Scans (3) ---
        PdfToolSpec(
            id = "compress-pdf",
            name = "Compress",
            subtitle = "Reduce PDF file size with image quality, DPI downsampling, and grayscale options.",
            categoryId = "compress_scans",
            popular = true,
            icon = Icons.Rounded.Compress,
            workspace = ToolWorkspace.STANDARD,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = true
        ),
        PdfToolSpec(
            id = "deskew-pdf",
            name = "Deskew",
            subtitle = "Measure skew angle and straighten crooked scanned PDF pages offline.",
            categoryId = "compress_scans",
            popular = false,
            icon = Icons.Rounded.Straighten,
            workspace = ToolWorkspace.STANDARD,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = true
        ),
        PdfToolSpec(
            id = "ocr-pdf",
            name = "OCR",
            subtitle = "Offline bundled ML Kit OCR converts scanned PDFs into searchable PDFs and text.",
            categoryId = "compress_scans",
            popular = false,
            icon = Icons.Rounded.FindInPage,
            workspace = ToolWorkspace.STANDARD,
            inputKind = ToolInputKind.PDF_OR_IMAGE,
            multiple = true,
            batch = true
        ),

        // --- Security (4) ---
        PdfToolSpec(
            id = "encrypt-pdf",
            name = "Protect",
            subtitle = "Encrypt PDFs with AES-256 passwords and print, copy, or edit permissions.",
            categoryId = "security",
            popular = false,
            icon = Icons.Rounded.Lock,
            workspace = ToolWorkspace.STANDARD,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = true
        ),
        PdfToolSpec(
            id = "unlock-pdf",
            name = "Unlock",
            subtitle = "Remove password protection and editing or printing restrictions from PDFs.",
            categoryId = "security",
            popular = false,
            icon = Icons.Rounded.LockOpen,
            workspace = ToolWorkspace.STANDARD,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = true
        ),
        PdfToolSpec(
            id = "watermark-pdf",
            name = "Watermark",
            subtitle = "Stamp customizable diagonal, tiled, or centered text and image watermarks.",
            categoryId = "security",
            popular = false,
            icon = Icons.Rounded.WaterDrop,
            workspace = ToolWorkspace.VISUAL_WATERMARK,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = true
        ),
        PdfToolSpec(
            id = "flatten-pdf",
            name = "Flatten",
            subtitle = "Make fillable forms, signatures, and annotations permanently read-only.",
            categoryId = "security",
            popular = false,
            icon = Icons.Rounded.LayersClear,
            workspace = ToolWorkspace.STANDARD,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = true
        ),

        // --- Convert from PDF (5) ---
        PdfToolSpec(
            id = "pdf-to-word",
            name = "PDF to Word",
            subtitle = "Export PDF documents into editable Word (.docx) files offline.",
            categoryId = "convert_from",
            popular = true,
            icon = Icons.Rounded.Description,
            workspace = ToolWorkspace.STANDARD,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = true
        ),
        PdfToolSpec(
            id = "pdf-to-excel",
            name = "PDF to Excel",
            subtitle = "Extract PDF tables and rows into Excel (.xlsx) workbooks or CSV files.",
            categoryId = "convert_from",
            popular = false,
            icon = Icons.Rounded.TableChart,
            workspace = ToolWorkspace.PDF_EXCEL,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = true
        ),
        PdfToolSpec(
            id = "pdf-to-ppt",
            name = "PDF to PPT",
            subtitle = "Convert PDF pages into PowerPoint (.pptx) slide decks offline.",
            categoryId = "convert_from",
            popular = false,
            icon = Icons.Rounded.Slideshow,
            workspace = ToolWorkspace.STANDARD,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = true
        ),
        PdfToolSpec(
            id = "pdf-to-jpg",
            name = "PDF to JPG",
            subtitle = "Render PDF pages to high-DPI JPG, PNG, or WebP images.",
            categoryId = "convert_from",
            popular = false,
            icon = Icons.Rounded.Image,
            workspace = ToolWorkspace.STANDARD,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = true
        ),
        PdfToolSpec(
            id = "extract-text-from-pdf",
            name = "PDF to Text",
            subtitle = "Extract clean plain text (.txt) in reading order offline.",
            categoryId = "convert_from",
            popular = false,
            icon = Icons.Rounded.TextSnippet,
            workspace = ToolWorkspace.STANDARD,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = true
        ),

        // --- Convert to PDF (3) ---
        PdfToolSpec(
            id = "html-to-pdf",
            name = "HTML to PDF",
            subtitle = "Convert HTML files or custom markup to crisp PDFs using Android WebView.",
            categoryId = "convert_to",
            popular = false,
            icon = Icons.Rounded.Code,
            workspace = ToolWorkspace.HTML_TO_PDF,
            inputKind = ToolInputKind.HTML,
            multiple = true,
            batch = false
        ),
        PdfToolSpec(
            id = "jpg-to-pdf",
            name = "Images to PDF",
            subtitle = "Combine JPG, PNG, and WebP images into PDF with custom size and margins.",
            categoryId = "convert_to",
            popular = false,
            icon = Icons.Rounded.Collections,
            workspace = ToolWorkspace.VISUAL_IMAGES_TO_PDF,
            inputKind = ToolInputKind.IMAGES,
            multiple = true,
            batch = false
        ),
        PdfToolSpec(
            id = "word-to-pdf",
            name = "Word to PDF",
            subtitle = "Convert .docx or plain text documents into PDFs completely offline.",
            categoryId = "convert_to",
            popular = false,
            icon = Icons.Rounded.Article,
            workspace = ToolWorkspace.STANDARD,
            inputKind = ToolInputKind.WORD,
            multiple = true,
            batch = true
        ),

        // --- Page & Others (15) ---
        PdfToolSpec(
            id = "bates-numbering-pdf",
            name = "Bates Numbering",
            subtitle = "Apply sequential Bates numbering stamps across one or multiple legal PDFs.",
            categoryId = "others",
            popular = false,
            icon = Icons.Rounded.Tag,
            workspace = ToolWorkspace.VISUAL_HEADER_FOOTER,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = true
        ),
        PdfToolSpec(
            id = "pdf-bookmarks",
            name = "Create Bookmarks",
            subtitle = "Build, edit, or auto-generate clickable table-of-contents bookmarks.",
            categoryId = "others",
            popular = false,
            icon = Icons.Rounded.Bookmarks,
            workspace = ToolWorkspace.BOOKMARKS_EDITOR,
            inputKind = ToolInputKind.PDF,
            multiple = false,
            batch = false
        ),
        PdfToolSpec(
            id = "crop-pdf",
            name = "Crop",
            subtitle = "Trim margins or set exact PDF crop boxes across selected pages.",
            categoryId = "others",
            popular = true,
            icon = Icons.Rounded.Crop,
            workspace = ToolWorkspace.VISUAL_CROP,
            inputKind = ToolInputKind.PDF,
            multiple = false,
            batch = false
        ),
        PdfToolSpec(
            id = "edit-pdf-metadata",
            name = "Edit Metadata",
            subtitle = "Inspect, edit, or strip Title, Author, Subject, Keywords, and Creator fields.",
            categoryId = "others",
            popular = false,
            icon = Icons.Rounded.Label,
            workspace = ToolWorkspace.METADATA_EDITOR,
            inputKind = ToolInputKind.PDF,
            multiple = false,
            batch = false
        ),
        PdfToolSpec(
            id = "extract-images-from-pdf",
            name = "Extract Images",
            subtitle = "Extract embedded images from PDFs in PNG or JPG format.",
            categoryId = "others",
            popular = false,
            icon = Icons.Rounded.PhotoLibrary,
            workspace = ToolWorkspace.EXTRACT_IMAGES,
            inputKind = ToolInputKind.PDF,
            multiple = false,
            batch = false
        ),
        PdfToolSpec(
            id = "flip-pdf",
            name = "Flip",
            subtitle = "Mirror PDF pages horizontally, vertically, or both.",
            categoryId = "others",
            popular = false,
            icon = Icons.Rounded.Flip,
            workspace = ToolWorkspace.STANDARD,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = true
        ),
        PdfToolSpec(
            id = "grayscale-pdf",
            name = "Grayscale",
            subtitle = "Convert colored PDF pages and images into crisp grayscale.",
            categoryId = "others",
            popular = false,
            icon = Icons.Rounded.Contrast,
            workspace = ToolWorkspace.STANDARD,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = true
        ),
        PdfToolSpec(
            id = "header-footer-pdf",
            name = "Header & Footer",
            subtitle = "Apply headers and footers with page, total, filename, and date tokens.",
            categoryId = "others",
            popular = false,
            icon = Icons.Rounded.ViewAgenda,
            workspace = ToolWorkspace.VISUAL_HEADER_FOOTER,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = true
        ),
        PdfToolSpec(
            id = "n-up-pdf",
            name = "N-up",
            subtitle = "Impose 2, 4, 6, 8, 9, or 16 PDF pages onto a single sheet with borders.",
            categoryId = "others",
            popular = false,
            icon = Icons.Rounded.Apps,
            workspace = ToolWorkspace.STANDARD,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = true
        ),
        PdfToolSpec(
            id = "page-numbers-pdf",
            name = "Page Numbers",
            subtitle = "Add numeric or Roman page numbers with cover-skip and position presets.",
            categoryId = "others",
            popular = false,
            icon = Icons.Rounded.FormatListNumbered,
            workspace = ToolWorkspace.VISUAL_HEADER_FOOTER,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = true
        ),
        PdfToolSpec(
            id = "rename-pdf",
            name = "Rename",
            subtitle = "Batch rename PDFs using extracted page text, regex, or metadata.",
            categoryId = "others",
            popular = false,
            icon = Icons.Rounded.DriveFileRenameOutline,
            workspace = ToolWorkspace.VISUAL_RENAME,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = true
        ),
        PdfToolSpec(
            id = "repair-pdf",
            name = "Repair",
            subtitle = "Rebuild cross-reference tables and recover pages from damaged PDFs.",
            categoryId = "others",
            popular = false,
            icon = Icons.Rounded.Build,
            workspace = ToolWorkspace.STANDARD,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = true
        ),
        PdfToolSpec(
            id = "resize-pdf",
            name = "Resize",
            subtitle = "Resize pages to A3, A4, Letter, or add uniform margins and padding.",
            categoryId = "others",
            popular = false,
            icon = Icons.Rounded.AspectRatio,
            workspace = ToolWorkspace.STANDARD,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = true
        ),
        PdfToolSpec(
            id = "rotate-pdf-pages",
            name = "Rotate",
            subtitle = "Rotate individual pages or batch-rotate odd, even, portrait, or landscape.",
            categoryId = "others",
            popular = false,
            icon = Icons.Rounded.RotateRight,
            workspace = ToolWorkspace.VISUAL_ROTATE,
            inputKind = ToolInputKind.PDF,
            multiple = false,
            batch = false
        ),
        PdfToolSpec(
            id = "delete-pdf-annotations",
            name = "Remove Annotations",
            subtitle = "Selectively batch-remove highlights, notes, ink drawings, shapes, or links.",
            categoryId = "others",
            popular = false,
            icon = Icons.Rounded.AutoFixOff,
            workspace = ToolWorkspace.STANDARD,
            inputKind = ToolInputKind.PDF,
            multiple = true,
            batch = true
        )
    )

    val BY_ID: Map<String, PdfToolSpec> = TOOLS.associateBy { it.id }

    fun filterByCategory(categoryId: String, query: String = ""): List<PdfToolSpec> {
        val base = when (categoryId) {
            "all" -> TOOLS
            "popular" -> TOOLS.filter { it.popular }
            else -> TOOLS.filter { it.categoryId == categoryId }
        }
        val trimmed = query.trim().lowercase()
        if (trimmed.isEmpty()) return base
        return TOOLS.filter {
            it.name.lowercase().contains(trimmed) ||
                it.subtitle.lowercase().contains(trimmed) ||
                it.id.lowercase().contains(trimmed)
        }
    }
}
