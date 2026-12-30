package com.prismpdf.studio.pdf

import android.graphics.Bitmap
import android.util.Log
import com.prismpdf.studio.data.AnnotationSummary
import com.prismpdf.studio.data.BookmarkItem
import com.prismpdf.studio.data.SearchMatch
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingColor
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingColorN
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingColorSpace
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingDeviceCMYKColor
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingDeviceGrayColor
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingDeviceRGBColor
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.color.PDColor
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class DetectedTextBlock(
    val id: String,
    val text: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val baselineNorm: Float,
    val fontSizePt: Float,
    val pageWidthPt: Float,
    val fontName: String,
    val fontDisplayName: String,
    val fontFamily: String, // "sans" | "serif" | "mono"
    val bold: Boolean,
    val italic: Boolean,
    val colorHex: Long
)

data class ResolvedFontInfo(
    val displayName: String,
    val family: String,
    val bold: Boolean,
    val italic: Boolean
)

/**
 * Off-thread, cancellable search, bookmark reader, annotation inspector,
 * and Sejda-style inline text span detector (with fill color, font style,
 * exact baseline, cropBox origin, kerning span merging, and page caching).
 */
object PdfSearchEngine {

    private val blockCache = ConcurrentHashMap<String, List<DetectedTextBlock>>()

    fun clearTextBlockCache() {
        blockCache.clear()
    }

    /** Resolves raw PDF font name (e.g. `ABCDEF+TimesNewRomanPS-BoldItalicMT`) into clean UI metadata. */
    fun resolveFontMetadata(rawFontName: String?): ResolvedFontInfo {
        val raw = rawFontName.orEmpty().trim()
        val stripped = raw.substringAfter('+').ifBlank { "Helvetica" }
        val lower = stripped.lowercase()
        val bold = lower.contains("bold") || lower.contains("black") || lower.contains("heavy") ||
            lower.contains("demi") || lower.contains("semibold") || lower.endsWith("hebo") ||
            lower.endsWith("tibo") || lower.endsWith("cobo") || lower.endsWith("hebi") ||
            lower.endsWith("tibi") || lower.endsWith("cobi") || lower.contains("-bd")
        val italic = lower.contains("italic") || lower.contains("oblique") || lower.contains("slant") ||
            lower.endsWith("heit") || lower.endsWith("tiit") || lower.endsWith("coit") ||
            lower.endsWith("hebi") || lower.endsWith("tibi") || lower.endsWith("cobi") ||
            lower.contains("-it")
        val family = when {
            lower.contains("courier") || lower.contains("mono") || lower.contains("consolas") ||
                lower.contains("menlo") || lower.contains("cousine") || lower.contains("code") -> "mono"
            lower.contains("times") || lower.contains("serif") || lower.contains("georgia") ||
                lower.contains("cambria") || lower.contains("garamond") || lower.contains("palatino") ||
                lower.contains("tinos") || lower.contains("caladea") || lower.startsWith("ti") -> "serif"
            else -> "sans"
        }
        val cleanName = stripped
            .replace(Regex("(PSMT|MT|PS)$"), "")
            .replace(Regex("[-_,](Bold|Italic|Oblique|Regular|Medium|Light|SemiBold|BoldItalic|BoldOblique)+$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("(PSMT|MT|PS)$"), "")
            .ifBlank {
                when (family) {
                    "mono" -> "Courier"
                    "serif" -> "Times"
                    else -> "Helvetica"
                }
            }
        return ResolvedFontInfo(cleanName, family, bold, italic)
    }

    /** Samples the dominant surrounding background pixel color around a normalized text box. */
    fun sampleBackgroundColor(
        bitmap: Bitmap?,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        fallbackColorHex: Long = 0xFFFFFFFFL
    ): Long {
        if (bitmap == null || bitmap.isRecycled || bitmap.width < 8 || bitmap.height < 8) {
            return fallbackColorHex
        }
        val w = bitmap.width
        val h = bitmap.height
        val x0 = ((left * w).toInt() - 4).coerceIn(0, w - 1)
        val x1 = ((right * w).toInt() + 4).coerceIn(0, w - 1)
        val y0 = ((top * h).toInt() - 4).coerceIn(0, h - 1)
        val y1 = ((bottom * h).toInt() + 4).coerceIn(0, h - 1)

        // Collect pixels along a thin perimeter ring just outside the text glyph box
        val samples = mutableListOf<Int>()
        val stepX = max(1, (x1 - x0) / 14)
        for (x in x0..x1 step stepX) {
            samples.add(bitmap.getPixel(x, y0))
            samples.add(bitmap.getPixel(x, y1))
        }
        val stepY = max(1, (y1 - y0) / 6)
        for (y in y0..y1 step stepY) {
            samples.add(bitmap.getPixel(x0, y))
            samples.add(bitmap.getPixel(x1, y))
        }
        if (samples.isEmpty()) return fallbackColorHex

        // Quantize to 4-bit buckets so anti-aliased noise collapses to the true banner/page fill
        val buckets = HashMap<Int, MutableList<Int>>()
        samples.forEach { px ->
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            val key = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
            buckets.getOrPut(key) { mutableListOf() }.add(px)
        }
        val winning = buckets.values.maxByOrNull { it.size } ?: return fallbackColorHex
        val avgR = winning.map { (it shr 16) and 0xFF }.average().roundToInt().coerceIn(0, 255)
        val avgG = winning.map { (it shr 8) and 0xFF }.average().roundToInt().coerceIn(0, 255)
        val avgB = winning.map { it and 0xFF }.average().roundToInt().coerceIn(0, 255)
        return (0xFFL shl 24) or (avgR.toLong() shl 16) or (avgG.toLong() shl 8) or avgB.toLong()
    }

    /** Picks readable text color fallback if extracted PDF color is missing or matches background. */
    fun ensureReadableTextColor(textColorHex: Long, bgColorHex: Long): Long {
        fun lum(c: Long): Double {
            val r = ((c shr 16) and 0xFFL) / 255.0
            val g = ((c shr 8) and 0xFFL) / 255.0
            val b = (c and 0xFFL) / 255.0
            return 0.2126 * r + 0.7152 * g + 0.0722 * b
        }
        val diff = abs(lum(textColorHex) - lum(bgColorHex))
        return if (diff < 0.18) {
            if (lum(bgColorHex) < 0.5) 0xFFFFFFFFL else 0xFF0F172AL
        } else textColorHex
    }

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

    private fun pdColorToHex(color: PDColor?): Long {
        if (color == null) return 0xFF0F172AL
        return runCatching {
            val rgb = color.colorSpace.toRGB(color.components)
            val r = (rgb[0] * 255f).roundToInt().coerceIn(0, 255)
            val g = (rgb[1] * 255f).roundToInt().coerceIn(0, 255)
            val b = (rgb[2] * 255f).roundToInt().coerceIn(0, 255)
            (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
        }.getOrDefault(0xFF0F172AL)
    }

    /**
     * Detects editable text spans/lines on a page with font name, bold/italic, exact fill color,
     * true PDF font size in points, exact baseline Y, and cropBox-normalized [0..1] coordinates.
     * Results are cached per (file path, lastModified, pageIndex) for instant repeat taps.
     */
    suspend fun detectTextBlocks(
        file: File,
        pageIndex: Int,
        password: String = ""
    ): List<DetectedTextBlock> = withContext(Dispatchers.IO) {
        val cacheKey = "${file.absolutePath}|${file.lastModified()}|$pageIndex"
        blockCache[cacheKey]?.let { return@withContext it }

        fun extractWithDoc(trackColors: Boolean): List<DetectedTextBlock> {
            PDDocument.load(file, password, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                if (pageIndex !in 0 until doc.numberOfPages) return emptyList()
                val page = doc.getPage(pageIndex)
                val crop = page.cropBox ?: page.mediaBox
                val media = page.mediaBox
                val rot = ((page.rotation % 360) + 360) % 360
                val displayW = (if (rot == 90 || rot == 270) crop.height else crop.width).coerceAtLeast(1f)
                val displayH = (if (rot == 90 || rot == 270) crop.width else crop.height).coerceAtLeast(1f)
                val cropOffsetX = crop.lowerLeftX - media.lowerLeftX
                val cropOffsetY = (media.upperRightY - crop.upperRightY).coerceAtLeast(0f)

                val colorByPosition = HashMap<Int, Long>()
                val rawLines = mutableListOf<DetectedTextBlock>()
                var blockCounter = 0

                val stripper = object : PDFTextStripper() {
                    init {
                        if (trackColors) {
                            // Register graphics color state operators safely so malformed PDFs never abort extraction.
                            runCatching { addOperator(SetNonStrokingColorSpace()) }
                            runCatching { addOperator(SetNonStrokingColor()) }
                            runCatching { addOperator(SetNonStrokingColorN()) }
                            runCatching { addOperator(SetNonStrokingDeviceRGBColor()) }
                            runCatching { addOperator(SetNonStrokingDeviceCMYKColor()) }
                            runCatching { addOperator(SetNonStrokingDeviceGrayColor()) }
                        }
                    }

                    override fun processTextPosition(text: TextPosition) {
                        if (trackColors) {
                            val colorHex = runCatching { pdColorToHex(graphicsState?.nonStrokingColor) }
                                .getOrDefault(0xFF0F172AL)
                            colorByPosition[System.identityHashCode(text)] = colorHex
                        }
                        super.processTextPosition(text)
                    }

                    override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
                        if (text.isBlank() || textPositions.isEmpty()) return

                        // Split a PDF line into contiguous style-matched runs (Sejda / Windows parity)
                        val segments = mutableListOf<MutableList<TextPosition>>()
                        textPositions.forEach { tp ->
                            val col = colorByPosition[System.identityHashCode(tp)] ?: 0xFF0F172AL
                            val fInfo = resolveFontMetadata(runCatching { tp.font?.name }.getOrNull())
                            val ptSize = effectiveFontSizePt(tp)
                            val prevSeg = segments.lastOrNull()
                            if (prevSeg == null) {
                                segments.add(mutableListOf(tp))
                            } else {
                                val prevTp = prevSeg.last()
                                val prevCol = colorByPosition[System.identityHashCode(prevTp)] ?: 0xFF0F172AL
                                val prevFont = resolveFontMetadata(runCatching { prevTp.font?.name }.getOrNull())
                                val prevSize = effectiveFontSizePt(prevTp)
                                val gap = tp.xDirAdj - (prevTp.xDirAdj + prevTp.widthDirAdj)
                                val sameStyle = prevCol == col &&
                                    prevFont.family == fInfo.family &&
                                    prevFont.bold == fInfo.bold &&
                                    prevFont.italic == fInfo.italic &&
                                    abs(prevSize - ptSize) <= 1.2f &&
                                    gap >= -ptSize * 0.6f &&
                                    gap <= ptSize * 1.6f
                                if (sameStyle) {
                                    prevSeg.add(tp)
                                } else {
                                    segments.add(mutableListOf(tp))
                                }
                            }
                        }

                        segments.forEach { seg ->
                            val sb = StringBuilder()
                            seg.forEachIndexed { i, tp ->
                                if (i > 0) {
                                    val prev = seg[i - 1]
                                    val gap = tp.xDirAdj - (prev.xDirAdj + prev.widthDirAdj)
                                    val spaceW = prev.widthOfSpace.takeIf { it > 0.5f } ?: (effectiveFontSizePt(prev) * 0.25f)
                                    if (gap > spaceW * 0.45f && !sb.endsWith(" ") && !tp.unicode.startsWith(" ")) {
                                        sb.append(' ')
                                    }
                                }
                                sb.append(tp.unicode)
                            }
                            val content = sb.toString().trim()
                            if (content.isEmpty()) return@forEach

                            val first = seg.first()
                            val ptSize = seg.map { effectiveFontSizePt(it) }.average().toFloat().coerceIn(5f, 96f)
                            val minX = seg.minOf { it.xDirAdj } - cropOffsetX
                            val maxX = seg.maxOf { it.xDirAdj + it.widthDirAdj } - cropOffsetX
                            val baselineY = seg.map { it.yDirAdj }.average().toFloat() - cropOffsetY
                            val ascent = max(seg.maxOf { it.heightDir }, ptSize * 0.78f)
                            val descent = ptSize * 0.24f
                            val topY = baselineY - ascent
                            val bottomY = baselineY + descent

                            val fontRaw = runCatching { first.font?.name }.getOrNull() ?: "Helvetica"
                            val fInfo = resolveFontMetadata(fontRaw)
                            val colorHex = colorByPosition[System.identityHashCode(first)] ?: 0xFF0F172AL

                            val leftN = (minX / displayW).coerceIn(0f, 0.99f)
                            val rightN = (maxX / displayW).coerceIn(leftN + 0.01f, 1f)
                            val topN = (topY / displayH).coerceIn(0f, 0.99f)
                            val bottomN = (bottomY / displayH).coerceIn(topN + 0.008f, 1f)
                            val baseN = (baselineY / displayH).coerceIn(topN, bottomN)

                            blockCounter++
                            rawLines.add(
                                DetectedTextBlock(
                                    id = "sp_${pageIndex}_$blockCounter",
                                    text = content,
                                    left = leftN,
                                    top = topN,
                                    right = rightN,
                                    bottom = bottomN,
                                    baselineNorm = baseN,
                                    fontSizePt = ptSize,
                                    pageWidthPt = displayW,
                                    fontName = fontRaw,
                                    fontDisplayName = fInfo.displayName,
                                    fontFamily = fInfo.family,
                                    bold = fInfo.bold,
                                    italic = fInfo.italic,
                                    colorHex = colorHex
                                )
                            )
                        }
                    }
                }
                stripper.sortByPosition = true
                stripper.startPage = pageIndex + 1
                stripper.endPage = pageIndex + 1
                stripper.getText(doc)
                return rawLines
            }
        }

        val firstPass = runCatching { extractWithDoc(trackColors = true) }
            .onFailure { Log.w("PdfSearchEngine", "Color-tracked text extraction failed on p$pageIndex: ${it.message}") }
        if (firstPass.isSuccess && firstPass.getOrThrow().isNotEmpty()) {
            val result = firstPass.getOrThrow()
            blockCache[cacheKey] = result
            return@withContext result
        }

        // Retry without custom color operators in case a PDF color space/stream operator broke the first pass.
        val fallbackPass = if (firstPass.isFailure) {
            runCatching { extractWithDoc(trackColors = false) }
                .onFailure { Log.w("PdfSearchEngine", "Fallback text extraction failed on p$pageIndex: ${it.message}") }
        } else {
            firstPass
        }

        if (fallbackPass.isSuccess) {
            val result = fallbackPass.getOrThrow()
            // Cache only real successful extractions (never permanently cache failures).
            blockCache[cacheKey] = result
            result
        } else {
            emptyList()
        }
    }

    /** Computes reliable visual PDF font size in points (handles scaled text matrices cleanly). */
    private fun effectiveFontSizePt(tp: TextPosition): Float {
        val inPt = tp.fontSizeInPt
        if (inPt in 4f..120f) return inPt
        val yScale = tp.textMatrix?.scalingFactorY ?: 1f
        val raw = tp.fontSize * abs(yScale)
        if (raw in 4f..120f) return raw
        return (tp.heightDir * 1.32f).coerceIn(6f, 96f)
    }
}
