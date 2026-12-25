package com.prismpdf.studio.pdf

import com.prismpdf.studio.data.AnnotationSummary
import com.prismpdf.studio.data.BookmarkItem
import com.prismpdf.studio.data.SearchMatch
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

data class DetectedTextBlock(
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val fontSizePt: Float,
    val fontName: String
)

/**
 * Off-thread, cancellable search, bookmark reader, annotation inspector,
 * and tap-to-edit text block detector using PdfBox-Android.
 */
object PdfSearchEngine {

    suspend fun search(
        file: File,
        query: String,
        password: String = "",
        maxResults: Int = 200
    ): List<SearchMatch> = withContext(Dispatchers.IO) {
        val needle = query.trim()
        if (needle.isEmpty()) return@withContext emptyList()
        val matches = mutableListOf<SearchMatch>()
        PDDocument.load(file, password, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
            val stripper = PDFTextStripper()
            val needleLower = needle.lowercase()
            for (pageIdx in 0 until doc.numberOfPages) {
                coroutineContext.ensureActive()
                stripper.startPage = pageIdx + 1
                stripper.endPage = pageIdx + 1
                val text = stripper.getText(doc)
                val lower = text.lowercase()
                var start = 0
                var occ = 0
                while (matches.size < maxResults) {
                    val found = lower.indexOf(needleLower, start)
                    if (found < 0) break
                    val snippetStart = (found - 32).coerceAtLeast(0)
                    val snippetEnd = (found + needle.length + 48).coerceAtMost(text.length)
                    val snippet = text.substring(snippetStart, snippetEnd)
                        .replace(Regex("\\s+"), " ")
                        .trim()
                    matches.add(SearchMatch(pageIndex = pageIdx, snippet = snippet, occurrenceInPage = occ))
                    occ++
                    start = found + needle.length.coerceAtLeast(1)
                }
                if (matches.size >= maxResults) break
            }
        }
        matches
    }

    suspend fun readBookmarks(file: File, password: String = ""): List<BookmarkItem> =
        withContext(Dispatchers.IO) {
            runCatching {
                PDDocument.load(file, password, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    val outline = doc.documentCatalog.documentOutline ?: return@use emptyList()
                    val result = mutableListOf<BookmarkItem>()
                    fun walk(node: PDOutlineItem?, level: Int) {
                        var current = node
                        var guard = 0
                        while (current != null && guard < 500) {
                            guard++
                            val pageIdx = runCatching {
                                val destPage = current.findDestinationPage(doc)
                                if (destPage != null) doc.pages.indexOf(destPage) else -1
                            }.getOrDefault(-1)
                            if (pageIdx >= 0) {
                                result.add(
                                    BookmarkItem(
                                        title = current.title?.trim().orEmpty().ifBlank { "Page ${pageIdx + 1}" },
                                        pageIndex = pageIdx,
                                        level = level
                                    )
                                )
                            }
                            if (current.firstChild != null && level < 4) {
                                walk(current.firstChild, level + 1)
                            }
                            current = current.nextSibling
                        }
                    }
                    walk(outline.firstChild, 0)
                    result
                }
            }.getOrDefault(emptyList())
        }

    suspend fun readAnnotations(file: File, password: String = ""): List<AnnotationSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                PDDocument.load(file, password, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                    val out = mutableListOf<AnnotationSummary>()
                    for (idx in 0 until doc.numberOfPages) {
                        coroutineContext.ensureActive()
                        val annots = doc.getPage(idx).annotations.orEmpty()
                        annots.forEachIndexed { aIdx, a ->
                            out.add(
                                AnnotationSummary(
                                    id = "pdf_${idx}_$aIdx",
                                    pageIndex = idx,
                                    typeLabel = a.subtype ?: "Annotation",
                                    previewText = a.contents?.take(120)?.trim().orEmpty()
                                        .ifBlank { a.subtype ?: "Markup" },
                                    fromJournal = false
                                )
                            )
                        }
                    }
                    out
                }
            }.getOrDefault(emptyList())
        }

    /**
     * Detects line/text block bounds and font metadata on a page for Sejda-style tap-to-edit.
     * Normalized coordinates [0..1] in top-left screen origin.
     */
    suspend fun detectTextBlocks(
        file: File,
        pageIndex: Int,
        password: String = ""
    ): List<DetectedTextBlock> = withContext(Dispatchers.IO) {
        runCatching {
            PDDocument.load(file, password, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                if (pageIndex !in 0 until doc.numberOfPages) return@use emptyList()
                val page = doc.getPage(pageIndex)
                val pw = page.mediaBox.width.coerceAtLeast(1f)
                val ph = page.mediaBox.height.coerceAtLeast(1f)
                val blocks = mutableListOf<DetectedTextBlock>()

                val stripper = object : PDFTextStripper() {
                    override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
                        if (text.isBlank() || textPositions.isEmpty()) return
                        val minX = textPositions.minOf { it.xDirAdj }
                        val maxX = textPositions.maxOf { it.xDirAdj + it.widthDirAdj }
                        val minY = textPositions.minOf { it.yDirAdj - it.heightDir }
                        val maxY = textPositions.maxOf { it.yDirAdj + 2f }
                        val first = textPositions.first()
                        val fontSize = first.fontSizeInPt.takeIf { it in 4f..96f } ?: first.fontSize.coerceIn(6f, 72f)
                        val fontName = runCatching { first.font?.name }.getOrNull() ?: "Helvetica"
                        blocks.add(
                            DetectedTextBlock(
                                text = text.trim(),
                                left = (minX / pw).coerceIn(0f, 1f),
                                top = (minY / ph).coerceIn(0f, 1f),
                                right = (maxX / pw).coerceIn(0f, 1f),
                                bottom = (maxY / ph).coerceIn(0f, 1f),
                                fontSizePt = fontSize,
                                fontName = fontName
                            )
                        )
                    }
                }
                stripper.sortByPosition = true
                stripper.startPage = pageIndex + 1
                stripper.endPage = pageIndex + 1
                stripper.getText(doc)
                blocks
            }
        }.getOrDefault(emptyList())
    }
}
