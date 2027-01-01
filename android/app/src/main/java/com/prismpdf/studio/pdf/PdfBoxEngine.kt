package com.prismpdf.studio.pdf

import android.graphics.Bitmap
import android.os.Build
import androidx.core.graphics.createBitmap
import com.prismpdf.studio.core.util.FileHelpers
import com.prismpdf.studio.data.BookmarkItem
import com.prismpdf.studio.data.EditOpKind
import com.prismpdf.studio.data.PdfEditOp
import com.prismpdf.studio.data.PointNorm
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationWidget
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class PdfMetadataInfo(
    val title: String = "",
    val author: String = "",
    val subject: String = "",
    val keywords: String = "",
    val creator: String = ""
)

data class FormFieldSpec(
    val pageIndex: Int,
    val name: String,
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
)

/**
 * Offline Apache-2.0 PDF processing engine covering all structural, security, page-layout,
 * conversion, annotation, and editing workflows on Android 6-17 using temp-file-backed
 * PdfBox-Android (`MemoryUsageSetting.setupTempFileOnly()`).
 */
object PdfBoxEngine {

    private fun mem(): MemoryUsageSetting = MemoryUsageSetting.setupTempFileOnly()

    /** Atomically writes [doc] to [outFile] via a sibling `.tmp` file so interrupted writes never corrupt outputs. */
    fun saveAtomically(doc: PDDocument, outFile: File): File {
        outFile.parentFile?.mkdirs()
        val tmp = File(outFile.parentFile, "${outFile.name}.tmp")
        return try {
            doc.save(tmp)
            if (outFile.exists()) outFile.delete()
            if (!tmp.renameTo(outFile)) {
                tmp.copyTo(outFile, overwrite = true)
                tmp.delete()
            }
            outFile
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
    }

    fun sanitizeWinAnsi(raw: String): String = buildString(raw.length) {
        raw.forEach { ch ->
            when {
                ch == '\t' -> append("    ")
                ch == '\r' || ch == '\n' -> append(' ')
                ch.code in 0x20..0x7E -> append(ch)
                ch == '’' || ch == '‘' -> append('\'')
                ch == '“' || ch == '”' -> append('"')
                ch == '—' || ch == '–' -> append('-')
                ch == '•' -> append('*')
                ch.code in 0xA0..0xFF -> append(ch)
                else -> append(' ')
            }
        }
    }

    private fun rgbFloats(argbHex: Long): Triple<Float, Float, Float> {
        val r = ((argbHex shr 16) and 0xFFL) / 255f
        val g = ((argbHex shr 8) and 0xFFL) / 255f
        val b = (argbHex and 0xFFL) / 255f
        return Triple(r, g, b)
    }

    suspend fun createBlankPdf(outFile: File, widthPt: Float = PDRectangle.A4.width, heightPt: Float = PDRectangle.A4.height): File =
        withContext(Dispatchers.IO) {
            PDDocument(mem()).use { doc ->
                doc.addPage(PDPage(PDRectangle(widthPt, heightPt)))
                saveAtomically(doc, outFile)
            }
        }

    suspend fun isPasswordProtected(file: File): Boolean = withContext(Dispatchers.IO) {
        try {
            PDDocument.load(file, "", mem()).use { false }
        } catch (_: InvalidPasswordException) {
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** Applies all normalized [PdfEditOp]s from the EditJournal accurately onto PDF points. */
    suspend fun applyEdits(
        source: File,
        outFile: File,
        ops: List<PdfEditOp>,
        password: String = ""
    ): File = withContext(Dispatchers.IO) {
        PDDocument.load(source, password, mem()).use { doc ->
            doc.isAllSecurityToBeRemoved = true
            val grouped = ops.groupBy { it.pageIndex }
            grouped.forEach { (pageIdx, pageOps) ->
                coroutineContext.ensureActive()
                if (pageIdx !in 0 until doc.numberOfPages) return@forEach
                val page = doc.getPage(pageIdx)
                val box = page.cropBox ?: page.mediaBox
                val pw = box.width
                val ph = box.height
                val ox = box.lowerLeftX
                val oy = box.lowerLeftY

                PDPageContentStream(
                    doc,
                    page,
                    PDPageContentStream.AppendMode.APPEND,
                    true,
                    true
                ).use { cs ->
                    pageOps.forEach { op ->
                        val gs = PDExtendedGraphicsState().apply {
                            nonStrokingAlphaConstant = op.opacity.coerceIn(0.05f, 1f)
                            strokingAlphaConstant = op.opacity.coerceIn(0.05f, 1f)
                        }
                        cs.setGraphicsStateParameters(gs)
                        val (r, g, b) = rgbFloats(op.colorHex)
                        val lx = ox + op.left * pw
                        val rx = ox + op.right * pw
                        val topPdf = oy + ph - (op.top * ph)
                        val botPdf = oy + ph - (op.bottom * ph)
                        val w = (rx - lx).coerceAtLeast(2f)
                        val h = (topPdf - botPdf).coerceAtLeast(2f)

                        when (op.kind) {
                            EditOpKind.HIGHLIGHT -> {
                                val hlGs = PDExtendedGraphicsState().apply {
                                    nonStrokingAlphaConstant = 0.35f
                                    strokingAlphaConstant = 0.35f
                                }
                                cs.setGraphicsStateParameters(hlGs)
                                cs.setNonStrokingColor(r, g, b)
                                cs.addRect(lx, botPdf, w, h)
                                cs.fill()
                            }
                            EditOpKind.UNDERLINE -> {
                                cs.setStrokingColor(r, g, b)
                                cs.setLineWidth(op.strokeWidth.coerceAtLeast(1.5f))
                                cs.moveTo(lx, botPdf)
                                cs.lineTo(rx, botPdf)
                                cs.stroke()
                            }
                            EditOpKind.STRIKEOUT -> {
                                val midY = (topPdf + botPdf) / 2f
                                cs.setStrokingColor(r, g, b)
                                cs.setLineWidth(op.strokeWidth.coerceAtLeast(1.5f))
                                cs.moveTo(lx, midY)
                                cs.lineTo(rx, midY)
                                cs.stroke()
                            }
                            EditOpKind.WHITEOUT -> {
                                val (br, bg, bb) = rgbFloats(op.bgColorHex)
                                cs.setNonStrokingColor(br, bg, bb)
                                cs.addRect(lx, botPdf, w, h)
                                cs.fill()
                            }
                            EditOpKind.TEXT_REPLACE -> {
                                val (br, bg, bb) = rgbFloats(op.bgColorHex)
                                cs.setNonStrokingColor(br, bg, bb)
                                cs.addRect(lx - 1.5f, botPdf - 1.2f, w + 3f, h + 2.4f)
                                cs.fill()
                                if (op.text.isNotBlank()) {
                                    val fontSize = op.fontSizeSp.coerceIn(5f, 96f)
                                    val baselinePdf = if (op.baselineNorm > 0f) {
                                        oy + ph - (op.baselineNorm * ph)
                                    } else {
                                        botPdf + fontSize * 0.22f
                                    }
                                    drawSimpleText(
                                        cs = cs,
                                        text = op.text,
                                        x = lx,
                                        y = baselinePdf,
                                        size = fontSize,
                                        r = r,
                                        g = g,
                                        b = b,
                                        family = op.fontFamily,
                                        bold = op.bold,
                                        italic = op.italic
                                    )
                                }
                            }
                            EditOpKind.TEXT_ADD, EditOpKind.STAMP -> {
                                if (op.kind == EditOpKind.STAMP) {
                                    cs.setStrokingColor(r, g, b)
                                    cs.setLineWidth(1.8f)
                                    cs.addRect(lx, botPdf, w.coerceAtLeast(72f), h.coerceAtLeast(24f))
                                    cs.stroke()
                                }
                                val fontSize = op.fontSizeSp.coerceIn(5f, 96f)
                                drawSimpleText(
                                    cs = cs,
                                    text = op.text,
                                    x = lx + if (op.kind == EditOpKind.STAMP) 4f else 0f,
                                    y = if (op.kind == EditOpKind.STAMP) botPdf + 6f else topPdf - fontSize * 0.85f,
                                    size = fontSize,
                                    r = r,
                                    g = g,
                                    b = b,
                                    family = op.fontFamily,
                                    bold = op.bold,
                                    italic = op.italic
                                )
                            }
                            EditOpKind.NOTE -> {
                                cs.setNonStrokingColor(1f, 0.92f, 0.36f)
                                cs.addRect(lx, botPdf, 20f, 20f)
                                cs.fill()
                                cs.setStrokingColor(0.6f, 0.45f, 0.05f)
                                cs.setLineWidth(0.8f)
                                cs.addRect(lx, botPdf, 20f, 20f)
                                cs.stroke()
                                if (op.text.isNotBlank()) {
                                    drawSimpleText(cs, op.text.take(40), lx + 24f, botPdf + 5f, 8.5f, 0.1f, 0.1f, 0.1f)
                                }
                            }
                            EditOpKind.RECT -> {
                                cs.setStrokingColor(r, g, b)
                                cs.setLineWidth(op.strokeWidth.coerceAtLeast(1f))
                                cs.addRect(lx, botPdf, w, h)
                                cs.stroke()
                            }
                            EditOpKind.ELLIPSE -> {
                                cs.setStrokingColor(r, g, b)
                                cs.setLineWidth(op.strokeWidth.coerceAtLeast(1f))
                                drawEllipse(cs, lx, botPdf, w, h)
                            }
                            EditOpKind.ARROW -> {
                                cs.setStrokingColor(r, g, b)
                                cs.setLineWidth(op.strokeWidth.coerceAtLeast(1.5f))
                                cs.moveTo(lx, topPdf)
                                cs.lineTo(rx, botPdf)
                                cs.stroke()
                                val ang = atan2(botPdf - topPdf, rx - lx)
                                val head = 10f
                                cs.moveTo(rx, botPdf)
                                cs.lineTo(rx - head * cos(ang - 0.5f), botPdf - head * sin(ang - 0.5f))
                                cs.moveTo(rx, botPdf)
                                cs.lineTo(rx - head * cos(ang + 0.5f), botPdf - head * sin(ang + 0.5f))
                                cs.stroke()
                            }
                            EditOpKind.INK, EditOpKind.SIGNATURE -> {
                                val allStrokes: List<List<PointNorm>> = when {
                                    op.strokes.isNotEmpty() -> op.strokes
                                    op.points.size >= 2 -> listOf(op.points)
                                    else -> emptyList()
                                }
                                if (allStrokes.isNotEmpty()) {
                                    cs.setStrokingColor(r, g, b)
                                    cs.setLineWidth(op.strokeWidth.coerceAtLeast(1.2f))
                                    cs.setLineCapStyle(1)
                                    cs.setLineJoinStyle(1)
                                    allStrokes.forEach { stroke ->
                                        if (stroke.size >= 2) {
                                            val first = stroke.first()
                                            cs.moveTo(ox + first.x * pw, oy + ph - (first.y * ph))
                                            stroke.drop(1).forEach { pt ->
                                                cs.lineTo(ox + pt.x * pw, oy + ph - (pt.y * ph))
                                            }
                                            cs.stroke()
                                        }
                                    }
                                } else if (op.text.isNotBlank()) {
                                    drawSimpleText(cs, op.text, lx, botPdf + 4f, op.fontSizeSp.coerceIn(10f, 40f), r, g, b, italic = true)
                                }
                            }
                        }
                    }
                }
            }
            saveAtomically(doc, outFile)
        }
    }

    private fun pickPdfFont(family: String, bold: Boolean, italic: Boolean): PDType1Font = when (family.lowercase()) {
        "serif" -> when {
            bold && italic -> PDType1Font.TIMES_BOLD_ITALIC
            bold -> PDType1Font.TIMES_BOLD
            italic -> PDType1Font.TIMES_ITALIC
            else -> PDType1Font.TIMES_ROMAN
        }
        "mono" -> when {
            bold && italic -> PDType1Font.COURIER_BOLD_OBLIQUE
            bold -> PDType1Font.COURIER_BOLD
            italic -> PDType1Font.COURIER_OBLIQUE
            else -> PDType1Font.COURIER
        }
        else -> when {
            bold && italic -> PDType1Font.HELVETICA_BOLD_OBLIQUE
            bold -> PDType1Font.HELVETICA_BOLD
            italic -> PDType1Font.HELVETICA_OBLIQUE
            else -> PDType1Font.HELVETICA
        }
    }

    private fun drawSimpleText(
        cs: PDPageContentStream,
        text: String,
        x: Float,
        y: Float,
        size: Float,
        r: Float,
        g: Float,
        b: Float,
        family: String = "sans",
        bold: Boolean = false,
        italic: Boolean = false
    ) {
        val lines = text.split('\n').ifEmpty { listOf("") }
        cs.setNonStrokingColor(r, g, b)
        val font = pickPdfFont(family, bold, italic)
        lines.forEachIndexed { idx, line ->
            val safe = sanitizeWinAnsi(line)
            if (safe.isNotEmpty()) {
                cs.beginText()
                cs.setFont(font, size)
                cs.newLineAtOffset(x, y - idx * size * 1.25f)
                cs.showText(safe)
                cs.endText()
            }
        }
    }

    private fun drawEllipse(cs: PDPageContentStream, x: Float, y: Float, w: Float, h: Float) {
        val kappa = 0.5522848f
        val ox = (w / 2f) * kappa
        val oy = (h / 2f) * kappa
        val xe = x + w
        val ye = y + h
        val xm = x + w / 2f
        val ym = y + h / 2f
        cs.moveTo(x, ym)
        cs.curveTo(x, ym + oy, xm - ox, ye, xm, ye)
        cs.curveTo(xm + ox, ye, xe, ym + oy, xe, ym)
        cs.curveTo(xe, ym - oy, xm + ox, y, xm, y)
        cs.curveTo(xm - ox, y, x, ym - oy, x, ym)
        cs.stroke()
    }

    // --- Merge & Organize ---
    suspend fun mergeFiles(files: List<File>, outFile: File, padEvenForDuplex: Boolean = false): File =
        withContext(Dispatchers.IO) {
            require(files.isNotEmpty()) { "Select at least one file to merge." }
            outFile.parentFile?.mkdirs()
            val tmpOut = File(outFile.parentFile, "${outFile.name}.tmp")
            val merger = PDFMergerUtility()
            merger.destinationFileName = tmpOut.absolutePath
            val temps = mutableListOf<File>()
            try {
                files.forEachIndexed { idx, file ->
                    coroutineContext.ensureActive()
                    val pdfFile = if (file.extension.lowercase() == "pdf") {
                        file
                    } else {
                        val tmp = File(outFile.parentFile, "img_${idx}_${System.nanoTime()}.pdf")
                        imagesToPdf(listOf(file), tmp)
                        temps.add(tmp)
                        tmp
                    }
                    if (padEvenForDuplex) {
                        val tmp = File(outFile.parentFile, "pad_${idx}_${System.nanoTime()}.pdf")
                        PDDocument.load(pdfFile, mem()).use { doc ->
                            if (doc.numberOfPages > 0 && doc.numberOfPages % 2 == 1) {
                                doc.addPage(PDPage(doc.getPage(0).mediaBox))
                            }
                            doc.save(tmp)
                        }
                        temps.add(tmp)
                        merger.addSource(tmp)
                    } else {
                        merger.addSource(pdfFile)
                    }
                }
                merger.mergeDocuments(mem())
                if (outFile.exists()) outFile.delete()
                if (!tmpOut.renameTo(outFile)) {
                    tmpOut.copyTo(outFile, overwrite = true)
                    tmpOut.delete()
                }
                outFile
            } catch (t: Throwable) {
                tmpOut.delete()
                throw t
            } finally {
                temps.forEach { it.delete() }
            }
        }

    suspend fun alternateMix(files: List<File>, outFile: File, reverseSecond: Boolean = false): File =
        withContext(Dispatchers.IO) {
            val docs = files.map { PDDocument.load(it, mem()) }
            try {
                PDDocument(mem()).use { out ->
                    val maxPages = docs.maxOfOrNull { it.numberOfPages } ?: 0
                    for (i in 0 until maxPages) {
                        coroutineContext.ensureActive()
                        docs.forEachIndexed { dIdx, d ->
                            if (i < d.numberOfPages) {
                                val srcIdx = if (dIdx == 1 && reverseSecond) d.numberOfPages - 1 - i else i
                                out.importPage(d.getPage(srcIdx))
                            }
                        }
                    }
                    outFile.parentFile?.mkdirs()
                    out.save(outFile)
                }
            } finally {
                docs.forEach { runCatching { it.close() } }
            }
            outFile
        }

    suspend fun organizePages(
        source: File,
        pageOrderIndices: List<Int>,
        rotations: Map<Int, Int>,
        outFile: File
    ): File = withContext(Dispatchers.IO) {
        PDDocument.load(source, mem()).use { src ->
            PDDocument(mem()).use { out ->
                pageOrderIndices.forEach { idx ->
                    if (idx == -1) {
                        out.addPage(PDPage(PDRectangle.A4))
                    } else if (idx in 0 until src.numberOfPages) {
                        val imported = out.importPage(src.getPage(idx))
                        val extra = rotations[idx] ?: 0
                        if (extra != 0) imported.rotation = (imported.rotation + extra) % 360
                    }
                }
                if (out.numberOfPages == 0) out.addPage(PDPage(PDRectangle.A4))
                outFile.parentFile?.mkdirs()
                out.save(outFile)
            }
        }
        outFile
    }

    suspend fun deletePages(source: File, removeZeroBased: Set<Int>, outFile: File): File =
        withContext(Dispatchers.IO) {
            PDDocument.load(source, mem()).use { doc ->
                removeZeroBased.sortedDescending().forEach { idx ->
                    if (idx in 0 until doc.numberOfPages && doc.numberOfPages > 1) {
                        doc.removePage(idx)
                    }
                }
                outFile.parentFile?.mkdirs()
                doc.save(outFile)
            }
            outFile
        }

    suspend fun extractPages(source: File, keepZeroBased: List<Int>, outFile: File): File =
        withContext(Dispatchers.IO) {
            PDDocument.load(source, mem()).use { src ->
                PDDocument(mem()).use { out ->
                    keepZeroBased.filter { it in 0 until src.numberOfPages }.forEach { idx ->
                        out.importPage(src.getPage(idx))
                    }
                    outFile.parentFile?.mkdirs()
                    out.save(outFile)
                }
            }
            outFile
        }

    // --- Split Tools ---
    suspend fun splitEveryN(source: File, n: Int, outDir: File): List<File> =
        withContext(Dispatchers.IO) {
            val step = n.coerceAtLeast(1)
            val outs = mutableListOf<File>()
            outDir.mkdirs()
            PDDocument.load(source, mem()).use { src ->
                var start = 0
                var part = 1
                while (start < src.numberOfPages) {
                    coroutineContext.ensureActive()
                    val end = min(start + step, src.numberOfPages)
                    val out = File(outDir, "${source.nameWithoutExtension}_part$part.pdf")
                    PDDocument(mem()).use { chunk ->
                        for (i in start until end) chunk.importPage(src.getPage(i))
                        chunk.save(out)
                    }
                    outs.add(out)
                    start = end
                    part++
                }
            }
            outs
        }

    suspend fun splitByBookmarks(source: File, outDir: File): List<File> =
        withContext(Dispatchers.IO) {
            val bookmarks = PdfSearchEngine.readBookmarks(source)
            if (bookmarks.isEmpty()) return@withContext splitEveryN(source, 1, outDir)
            val starts = bookmarks.map { it.pageIndex }.distinct().sorted()
            val outs = mutableListOf<File>()
            outDir.mkdirs()
            PDDocument.load(source, mem()).use { src ->
                starts.forEachIndexed { idx, startPage ->
                    val endPage = starts.getOrElse(idx + 1) { src.numberOfPages }
                    val out = File(outDir, "${source.nameWithoutExtension}_ch${idx + 1}.pdf")
                    PDDocument(mem()).use { chunk ->
                        for (p in startPage until endPage) {
                            if (p in 0 until src.numberOfPages) chunk.importPage(src.getPage(p))
                        }
                        if (chunk.numberOfPages > 0) {
                            chunk.save(out)
                            outs.add(out)
                        }
                    }
                }
            }
            outs
        }

    suspend fun splitInHalf(source: File, outFile: File, horizontal: Boolean = false, rtl: Boolean = false): File =
        withContext(Dispatchers.IO) {
            PDDocument.load(source, mem()).use { src ->
                PDDocument(mem()).use { out ->
                    for (i in 0 until src.numberOfPages) {
                        val page = src.getPage(i)
                        val box = page.mediaBox
                        val r1 = if (horizontal) {
                            PDRectangle(box.lowerLeftX, box.lowerLeftY + box.height / 2f, box.width, box.height / 2f)
                        } else {
                            PDRectangle(box.lowerLeftX, box.lowerLeftY, box.width / 2f, box.height)
                        }
                        val r2 = if (horizontal) {
                            PDRectangle(box.lowerLeftX, box.lowerLeftY, box.width, box.height / 2f)
                        } else {
                            PDRectangle(box.lowerLeftX + box.width / 2f, box.lowerLeftY, box.width / 2f, box.height)
                        }
                        val ordered = if (rtl) listOf(r2, r1) else listOf(r1, r2)
                        ordered.forEach { half ->
                            val imported = out.importPage(page)
                            imported.cropBox = half
                            imported.mediaBox = half
                        }
                    }
                    outFile.parentFile?.mkdirs()
                    out.save(outFile)
                }
            }
            outFile
        }

    suspend fun splitBySize(source: File, maxBytes: Long, outDir: File): List<File> =
        withContext(Dispatchers.IO) {
            val target = maxBytes.coerceAtLeast(32 * 1024L)
            val outs = mutableListOf<File>()
            outDir.mkdirs()
            val probe = File(outDir, ".split_probe.tmp")
            val baseName = FileHelpers.sanitizeFilename(FileHelpers.stripCacheHashPrefix(source.nameWithoutExtension))
            try {
                PDDocument.load(source, mem()).use { src ->
                    var part = 1
                    var cursor = 0
                    while (cursor < src.numberOfPages) {
                        coroutineContext.ensureActive()
                        val out = File(outDir, "${baseName}_sz$part.pdf")
                        PDDocument(mem()).use { chunk ->
                            while (cursor < src.numberOfPages) {
                                coroutineContext.ensureActive()
                                chunk.importPage(src.getPage(cursor))
                                chunk.save(probe)
                                val sz = probe.length()
                                if (sz > target && chunk.numberOfPages > 1) {
                                    chunk.removePage(chunk.numberOfPages - 1)
                                    break
                                }
                                cursor++
                                if (sz >= target) break
                            }
                            saveAtomically(chunk, out)
                            outs.add(out)
                        }
                        part++
                    }
                }
            } finally {
                probe.delete()
            }
            outs
        }

    suspend fun splitByText(source: File, pattern: String, outDir: File): List<File> =
        withContext(Dispatchers.IO) {
            val regex = runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.getOrNull()
                ?: return@withContext splitEveryN(source, 1, outDir)
            val breaks = mutableListOf(0)
            PDDocument.load(source, mem()).use { src ->
                val stripper = PDFTextStripper()
                for (i in 1 until src.numberOfPages) {
                    stripper.startPage = i + 1
                    stripper.endPage = i + 1
                    if (regex.containsMatchIn(stripper.getText(src))) {
                        breaks.add(i)
                    }
                }
                val outs = mutableListOf<File>()
                outDir.mkdirs()
                breaks.forEachIndexed { idx, start ->
                    val end = breaks.getOrElse(idx + 1) { src.numberOfPages }
                    val out = File(outDir, "${source.nameWithoutExtension}_txt${idx + 1}.pdf")
                    PDDocument(mem()).use { chunk ->
                        for (p in start until end) chunk.importPage(src.getPage(p))
                        chunk.save(out)
                    }
                    outs.add(out)
                }
                outs
            }
        }

    // --- Compress, Deskew, Grayscale ---
    suspend fun compressOrGrayscale(
        source: File,
        outFile: File,
        quality: Int = 65,
        dpi: Int = 110,
        grayscale: Boolean = false
    ): File = withContext(Dispatchers.IO) {
        val engine = PdfRenderEngine(source, lowMemoryMode = true)
        engine.use { eng ->
            val count = eng.open().getOrThrow()
            PDDocument(mem()).use { out ->
                for (i in 0 until count) {
                    coroutineContext.ensureActive()
                    val sz = eng.getPageSize(i)
                    val targetW = ((sz.widthPx / 72f) * dpi).roundToInt().coerceIn(480, 1650)
                    val bmp = eng.renderPage(i, targetW, isThumbnail = false) ?: continue
                    val finalBmp = if (grayscale) toGrayscaleBitmap(bmp) else bmp
                    val page = PDPage(PDRectangle(sz.widthPx.toFloat(), sz.heightPx.toFloat()))
                    out.addPage(page)
                    val img = JPEGFactory.createFromImage(out, finalBmp, (quality / 100f).coerceIn(0.25f, 0.95f))
                    PDPageContentStream(out, page).use { cs ->
                        cs.drawImage(img, 0f, 0f, page.mediaBox.width, page.mediaBox.height)
                    }
                    if (finalBmp !== bmp) finalBmp.recycle()
                }
                outFile.parentFile?.mkdirs()
                out.save(outFile)
            }
        }
        outFile
    }

    private fun toGrayscaleBitmap(src: Bitmap): Bitmap {
        val out = createBitmap(src.width, src.height, Bitmap.Config.RGB_565)
        val canvas = android.graphics.Canvas(out)
        val paint = android.graphics.Paint().apply {
            colorFilter = android.graphics.ColorMatrixColorFilter(
                android.graphics.ColorMatrix().apply { setSaturation(0f) }
            )
        }
        canvas.drawBitmap(src, 0f, 0f, paint)
        return out
    }

    suspend fun deskewPdf(source: File, outFile: File, angleDeg: Float = 0f): File =
        withContext(Dispatchers.IO) {
            PDDocument.load(source, mem()).use { doc ->
                val rad = Math.toRadians(angleDeg.toDouble())
                for (i in 0 until doc.numberOfPages) {
                    val page = doc.getPage(i)
                    val box = page.mediaBox
                    val cx = box.width / 2f
                    val cy = box.height / 2f
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.PREPEND, true, true).use { cs ->
                        cs.transform(Matrix.getTranslateInstance(cx, cy))
                        cs.transform(Matrix.getRotateInstance(rad, 0f, 0f))
                        cs.transform(Matrix.getTranslateInstance(-cx, -cy))
                    }
                }
                outFile.parentFile?.mkdirs()
                doc.save(outFile)
            }
            outFile
        }

    // --- Security ---
    suspend fun encryptPdf(
        source: File,
        outFile: File,
        userPassword: String,
        ownerPassword: String,
        allowPrint: Boolean = true,
        allowCopy: Boolean = false,
        allowModify: Boolean = false
    ): File = withContext(Dispatchers.IO) {
        PDDocument.load(source, mem()).use { doc ->
            val perm = AccessPermission().apply {
                setCanPrint(allowPrint)
                setCanExtractContent(allowCopy)
                setCanModify(allowModify)
                setCanModifyAnnotations(allowModify)
            }
            val policy = StandardProtectionPolicy(ownerPassword.ifBlank { userPassword }, userPassword, perm).apply {
                encryptionKeyLength = 256
                setPreferAES(true)
            }
            doc.protect(policy)
            outFile.parentFile?.mkdirs()
            doc.save(outFile)
        }
        outFile
    }

    suspend fun unlockPdf(source: File, outFile: File, password: String): File =
        withContext(Dispatchers.IO) {
            PDDocument.load(source, password, mem()).use { doc ->
                doc.isAllSecurityToBeRemoved = true
                outFile.parentFile?.mkdirs()
                doc.save(outFile)
            }
            outFile
        }

    suspend fun watermarkPdf(
        source: File,
        outFile: File,
        text: String,
        opacity: Float = 0.25f,
        fontSize: Float = 44f,
        angleDeg: Float = 38f
    ): File = withContext(Dispatchers.IO) {
        val safe = sanitizeWinAnsi(text).ifBlank { "CONFIDENTIAL" }
        PDDocument.load(source, mem()).use { doc ->
            for (i in 0 until doc.numberOfPages) {
                val page = doc.getPage(i)
                val pw = page.mediaBox.width
                val ph = page.mediaBox.height
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    val gs = PDExtendedGraphicsState().apply {
                        nonStrokingAlphaConstant = opacity.coerceIn(0.05f, 1f)
                    }
                    cs.setGraphicsStateParameters(gs)
                    cs.setNonStrokingColor(0.35f, 0.39f, 0.48f)
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, fontSize)
                    val mat = Matrix.getRotateInstance(Math.toRadians(angleDeg.toDouble()), pw * 0.2f, ph * 0.35f)
                    cs.setTextMatrix(mat)
                    cs.showText(safe)
                    cs.endText()
                }
            }
            outFile.parentFile?.mkdirs()
            doc.save(outFile)
        }
        outFile
    }

    suspend fun flattenPdf(source: File, outFile: File): File = withContext(Dispatchers.IO) {
        PDDocument.load(source, mem()).use { doc ->
            doc.documentCatalog.acroForm?.flatten()
            for (i in 0 until doc.numberOfPages) {
                val page = doc.getPage(i)
                // Remove only flattened form widgets while preserving clickable links and content annotations
                val remaining = page.annotations.filterNot { it is PDAnnotationWidget }
                page.annotations = ArrayList(remaining)
            }
            saveAtomically(doc, outFile)
        }
    }

    // --- Page & Others ---
    suspend fun rotatePages(source: File, degrees: Int, scope: String, specificIndices: Set<Int>, outFile: File): File =
        withContext(Dispatchers.IO) {
            PDDocument.load(source, mem()).use { doc ->
                for (i in 0 until doc.numberOfPages) {
                    val page = doc.getPage(i)
                    val apply = when (scope) {
                        "odd" -> (i + 1) % 2 == 1
                        "even" -> (i + 1) % 2 == 0
                        "landscape" -> page.mediaBox.width > page.mediaBox.height
                        "portrait" -> page.mediaBox.height >= page.mediaBox.width
                        "selected" -> i in specificIndices
                        else -> true
                    }
                    if (apply) {
                        page.rotation = (page.rotation + degrees + 360) % 360
                    }
                }
                outFile.parentFile?.mkdirs()
                doc.save(outFile)
            }
            outFile
        }

    suspend fun cropPdf(source: File, marginPt: Float, outFile: File): File =
        withContext(Dispatchers.IO) {
            val m = marginPt.coerceAtLeast(0f)
            PDDocument.load(source, mem()).use { doc ->
                for (i in 0 until doc.numberOfPages) {
                    val page = doc.getPage(i)
                    val box = page.mediaBox
                    val newW = (box.width - 2 * m).coerceAtLeast(72f)
                    val newH = (box.height - 2 * m).coerceAtLeast(72f)
                    page.cropBox = PDRectangle(box.lowerLeftX + m, box.lowerLeftY + m, newW, newH)
                }
                outFile.parentFile?.mkdirs()
                doc.save(outFile)
            }
            outFile
        }

    suspend fun resizePdf(source: File, targetPreset: String, marginPt: Float, outFile: File): File =
        withContext(Dispatchers.IO) {
            val rect = when (targetPreset.uppercase()) {
                "A3" -> PDRectangle.A3
                "LETTER" -> PDRectangle.LETTER
                "LEGAL" -> PDRectangle.LEGAL
                else -> PDRectangle.A4
            }
            PDDocument.load(source, mem()).use { doc ->
                for (i in 0 until doc.numberOfPages) {
                    val page = doc.getPage(i)
                    val orig = page.mediaBox
                    val origW = orig.width.coerceAtLeast(1f)
                    val origH = orig.height.coerceAtLeast(1f)
                    val availW = (rect.width - marginPt * 2).coerceAtLeast(72f)
                    val availH = (rect.height - marginPt * 2).coerceAtLeast(72f)
                    val scale = min(availW / origW, availH / origH)
                    val tx = (rect.width - origW * scale) / 2f
                    val ty = (rect.height - origH * scale) / 2f
                    page.mediaBox = rect
                    page.cropBox = rect
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.PREPEND, true, true).use { cs ->
                        cs.transform(Matrix(scale, 0f, 0f, scale, tx, ty))
                    }
                }
                outFile.parentFile?.mkdirs()
                doc.save(outFile)
            }
            outFile
        }

    suspend fun flipPdf(source: File, horizontal: Boolean, vertical: Boolean, outFile: File): File =
        withContext(Dispatchers.IO) {
            PDDocument.load(source, mem()).use { doc ->
                for (i in 0 until doc.numberOfPages) {
                    val page = doc.getPage(i)
                    val pw = page.mediaBox.width
                    val ph = page.mediaBox.height
                    val sx = if (horizontal) -1f else 1f
                    val sy = if (vertical) -1f else 1f
                    val tx = if (horizontal) pw else 0f
                    val ty = if (vertical) ph else 0f
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.PREPEND, true, true).use { cs ->
                        cs.transform(Matrix(sx, 0f, 0f, sy, tx, ty))
                    }
                }
                outFile.parentFile?.mkdirs()
                doc.save(outFile)
            }
            outFile
        }

    suspend fun stampHeaderFooterOrNumbers(
        source: File,
        outFile: File,
        headerText: String = "",
        footerText: String = "",
        batesPrefix: String = "",
        startNumber: Int = 1,
        skipFirst: Boolean = false
    ): File = withContext(Dispatchers.IO) {
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        PDDocument.load(source, mem()).use { doc ->
            val total = doc.numberOfPages
            for (i in 0 until total) {
                if (skipFirst && i == 0) continue
                val page = doc.getPage(i)
                val pw = page.mediaBox.width
                val ph = page.mediaBox.height
                val num = startNumber + i
                fun resolve(tpl: String): String = sanitizeWinAnsi(
                    tpl.replace("{page}", num.toString())
                        .replace("{total}", total.toString())
                        .replace("{date}", dateStr)
                        .replace("{file}", source.nameWithoutExtension)
                )
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.setNonStrokingColor(0.25f, 0.29f, 0.36f)
                    if (headerText.isNotBlank()) {
                        val h = resolve(headerText)
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA, 9.5f)
                        cs.newLineAtOffset(36f, ph - 24f)
                        cs.showText(h)
                        cs.endText()
                    }
                    val foot = when {
                        batesPrefix.isNotBlank() -> "$batesPrefix${num.toString().padStart(6, '0')}"
                        footerText.isNotBlank() -> resolve(footerText)
                        else -> "Page $num of $total"
                    }
                    val footSafe = sanitizeWinAnsi(foot)
                    val footWidth = runCatching { (PDType1Font.HELVETICA.getStringWidth(footSafe) / 1000f) * 9.5f }.getOrDefault(80f)
                    val footX = (pw - 36f - footWidth).coerceAtLeast(36f)
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 9.5f)
                    cs.newLineAtOffset(footX, 20f)
                    cs.showText(footSafe)
                    cs.endText()
                }
            }
            outFile.parentFile?.mkdirs()
            doc.save(outFile)
        }
        outFile
    }

    suspend fun nUpImpose(source: File, pagesPerSheet: Int, outFile: File): File =
        withContext(Dispatchers.IO) {
            val cols = when (pagesPerSheet) {
                2 -> 2; 4 -> 2; 6 -> 3; 9 -> 3; 16 -> 4; else -> 2
            }
            val rows = max(1, (pagesPerSheet + cols - 1) / cols)
            val engine = PdfRenderEngine(source, lowMemoryMode = true)
            engine.use { eng ->
                val count = eng.open().getOrThrow()
                PDDocument(mem()).use { out ->
                    val sheetW = PDRectangle.A4.height // landscape A4
                    val sheetH = PDRectangle.A4.width
                    val cellW = sheetW / cols
                    val cellH = sheetH / rows
                    var idx = 0
                    while (idx < count) {
                        val page = PDPage(PDRectangle(sheetW, sheetH))
                        out.addPage(page)
                        PDPageContentStream(out, page).use { cs ->
                            for (slot in 0 until (cols * rows)) {
                                if (idx >= count) break
                                val r = slot / cols
                                val c = slot % cols
                                val bmp = eng.renderPage(idx, 640, isThumbnail = true)
                                if (bmp != null) {
                                    val img = JPEGFactory.createFromImage(out, bmp, 0.85f)
                                    val pad = 8f
                                    val x = c * cellW + pad
                                    val y = sheetH - (r + 1) * cellH + pad
                                    val dw = cellW - 2 * pad
                                    val dh = cellH - 2 * pad
                                    cs.drawImage(img, x, y, dw, dh)
                                    cs.setStrokingColor(0.8f, 0.82f, 0.86f)
                                    cs.setLineWidth(0.5f)
                                    cs.addRect(x, y, dw, dh)
                                    cs.stroke()
                                }
                                idx++
                            }
                        }
                    }
                    outFile.parentFile?.mkdirs()
                    out.save(outFile)
                }
            }
            outFile
        }

    suspend fun removeAnnotations(source: File, outFile: File): File = withContext(Dispatchers.IO) {
        PDDocument.load(source, mem()).use { doc ->
            for (i in 0 until doc.numberOfPages) {
                doc.getPage(i).annotations = emptyList()
            }
            outFile.parentFile?.mkdirs()
            doc.save(outFile)
        }
        outFile
    }

    suspend fun repairPdf(source: File, outFile: File): File = withContext(Dispatchers.IO) {
        PDDocument.load(source, mem()).use { doc ->
            outFile.parentFile?.mkdirs()
            doc.save(outFile)
        }
        outFile
    }

    suspend fun readMetadata(source: File): PdfMetadataInfo = withContext(Dispatchers.IO) {
        PDDocument.load(source, mem()).use { doc ->
            val info = doc.documentInformation
            PdfMetadataInfo(
                title = info.title.orEmpty(),
                author = info.author.orEmpty(),
                subject = info.subject.orEmpty(),
                keywords = info.keywords.orEmpty(),
                creator = info.creator.orEmpty()
            )
        }
    }

    suspend fun writeMetadata(source: File, info: PdfMetadataInfo, outFile: File): File =
        withContext(Dispatchers.IO) {
            PDDocument.load(source, mem()).use { doc ->
                val pdi = PDDocumentInformation().apply {
                    title = info.title
                    author = info.author
                    subject = info.subject
                    keywords = info.keywords
                    creator = info.creator.ifBlank { "PrismPDF Studio Android" }
                }
                doc.documentInformation = pdi
                outFile.parentFile?.mkdirs()
                doc.save(outFile)
            }
            outFile
        }

    suspend fun writeBookmarks(source: File, items: List<BookmarkItem>, outFile: File): File =
        withContext(Dispatchers.IO) {
            PDDocument.load(source, mem()).use { doc ->
                val outline = PDDocumentOutline()
                doc.documentCatalog.documentOutline = outline
                items.forEach { bm ->
                    if (bm.pageIndex in 0 until doc.numberOfPages) {
                        val dest = PDPageFitDestination().apply { page = doc.getPage(bm.pageIndex) }
                        val item = PDOutlineItem().apply {
                            title = bm.title
                            destination = dest
                        }
                        outline.addLast(item)
                    }
                }
                outline.openNode()
                outFile.parentFile?.mkdirs()
                doc.save(outFile)
            }
            outFile
        }

    suspend fun addFormField(source: File, spec: FormFieldSpec, outFile: File): File =
        withContext(Dispatchers.IO) {
            PDDocument.load(source, mem()).use { doc ->
                val form = doc.documentCatalog.acroForm ?: PDAcroForm(doc).also {
                    doc.documentCatalog.acroForm = it
                }
                val page = doc.getPage(spec.pageIndex.coerceIn(0, doc.numberOfPages - 1))
                val pw = page.mediaBox.width
                val ph = page.mediaBox.height
                val field = PDTextField(form).apply {
                    partialName = spec.name.ifBlank { "field_${System.currentTimeMillis() % 10000}" }
                }
                val widget = field.widgets.firstOrNull() ?: error("Unable to create form field widget.")
                widget.rectangle = PDRectangle(
                    spec.left * pw,
                    ph - (spec.top + spec.height) * ph,
                    spec.width * pw,
                    spec.height * ph
                )
                widget.page = page
                val updatedAnnots = ArrayList(page.annotations)
                updatedAnnots.add(widget)
                page.annotations = updatedAnnots
                form.fields.add(field)
                saveAtomically(doc, outFile)
            }
        }

    suspend fun imagesToPdf(images: List<File>, outFile: File, marginPt: Float = 24f): File =
        withContext(Dispatchers.IO) {
            PDDocument(mem()).use { doc ->
                images.forEach { file ->
                    coroutineContext.ensureActive()
                    val bmp = MlKitOcrEngine.decodeScaledOrientedBitmap(file, maxDimPx = 2200) ?: return@forEach
                    try {
                        val portrait = bmp.height >= bmp.width
                        val rect = if (portrait) PDRectangle.A4 else PDRectangle(PDRectangle.A4.height, PDRectangle.A4.width)
                        val page = PDPage(rect)
                        doc.addPage(page)
                        val availW = rect.width - marginPt * 2
                        val availH = rect.height - marginPt * 2
                        val scale = min(availW / bmp.width.coerceAtLeast(1), availH / bmp.height.coerceAtLeast(1))
                        val dw = bmp.width * scale
                        val dh = bmp.height * scale
                        val img = JPEGFactory.createFromImage(doc, bmp, 0.88f)
                        PDPageContentStream(doc, page).use { cs ->
                            cs.drawImage(img, (rect.width - dw) / 2f, (rect.height - dh) / 2f, dw, dh)
                        }
                    } finally {
                        bmp.recycle()
                    }
                }
                if (doc.numberOfPages == 0) error("No readable images selected.")
                saveAtomically(doc, outFile)
            }
        }

    suspend fun pdfToImages(source: File, outDir: File, format: String = "jpg", dpi: Int = 150): List<File> =
        withContext(Dispatchers.IO) {
            val outs = mutableListOf<File>()
            outDir.mkdirs()
            val ext = format.lowercase().takeIf { it in listOf("jpg", "png", "webp") } ?: "jpg"
            val compressFmt = when (ext) {
                "png" -> Bitmap.CompressFormat.PNG
                "webp" -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
                else -> Bitmap.CompressFormat.JPEG
            }
            val cleanBase = FileHelpers.sanitizeFilename(FileHelpers.stripCacheHashPrefix(source.nameWithoutExtension))
            val engine = PdfRenderEngine(source, lowMemoryMode = false)
            engine.use { eng ->
                val count = eng.open().getOrThrow()
                for (i in 0 until count) {
                    coroutineContext.ensureActive()
                    val sz = eng.getPageSize(i)
                    val targetW = ((sz.widthPx / 72f) * dpi).roundToInt().coerceIn(600, 1800)
                    val bmp = eng.renderPage(i, targetW, isThumbnail = false) ?: continue
                    val out = File(outDir, "${cleanBase}_p${i + 1}.$ext")
                    FileOutputStream(out).use { fos -> bmp.compress(compressFmt, 88, fos) }
                    outs.add(out)
                }
            }
            outs
        }

    suspend fun extractEmbeddedImages(source: File, outDir: File): List<File> =
        withContext(Dispatchers.IO) {
            val outs = mutableListOf<File>()
            outDir.mkdirs()
            val cleanBase = FileHelpers.sanitizeFilename(FileHelpers.stripCacheHashPrefix(source.nameWithoutExtension))
            PDDocument.load(source, mem()).use { doc ->
                var imgIdx = 1
                suspend fun walkResources(res: com.tom_roush.pdfbox.pdmodel.PDResources?, depth: Int) {
                    if (res == null || depth > 4) return
                    val names = runCatching { res.xObjectNames?.toList() }.getOrNull().orEmpty()
                    for (name: COSName in names) {
                        coroutineContext.ensureActive()
                        val xobj = runCatching { res.getXObject(name) }.getOrNull() ?: continue
                        when (xobj) {
                            is PDImageXObject -> {
                                val bmp = runCatching { xobj.image }.getOrNull() ?: continue
                                val out = File(outDir, "${cleanBase}_img$imgIdx.png")
                                FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
                                bmp.recycle()
                                outs.add(out)
                                imgIdx++
                            }
                            is PDFormXObject -> walkResources(xobj.resources, depth + 1)
                        }
                    }
                }
                for (i in 0 until doc.numberOfPages) {
                    coroutineContext.ensureActive()
                    walkResources(doc.getPage(i).resources, 0)
                }
            }
            outs
        }

    suspend fun extractPagesText(source: File): List<String> = withContext(Dispatchers.IO) {
        PDDocument.load(source, mem()).use { doc ->
            val stripper = PDFTextStripper()
            (0 until doc.numberOfPages).map { idx ->
                coroutineContext.ensureActive()
                stripper.startPage = idx + 1
                stripper.endPage = idx + 1
                stripper.getText(doc)
            }
        }
    }

    suspend fun pdfToTextFile(source: File, outFile: File): File = withContext(Dispatchers.IO) {
        val pages = extractPagesText(source)
        outFile.parentFile?.mkdirs()
        outFile.writeText(pages.mapIndexed { i, t -> "--- Page ${i + 1} ---\n$t" }.joinToString("\n\n"))
        outFile
    }

    suspend fun pdfToDocx(source: File, outFile: File): File = withContext(Dispatchers.IO) {
        OfficeWriters.writeDocxFromPages(extractPagesText(source), outFile)
    }

    suspend fun pdfToExcelOrCsv(source: File, outFile: File, asCsv: Boolean = false): File =
        withContext(Dispatchers.IO) {
            val pages = extractPagesText(source)
            val rows = pages.flatMapIndexed { pIdx, text ->
                text.lines().filter { it.isNotBlank() }.map { line ->
                    val cols = line.split(Regex("\\s{2,}|\\t")).filter { it.isNotBlank() }
                    listOf("P${pIdx + 1}") + cols.ifEmpty { listOf(line.trim()) }
                }
            }
            if (asCsv) OfficeWriters.writeCsvFromRows(rows, outFile)
            else OfficeWriters.writeXlsxFromRows(rows, outFile)
        }

    suspend fun pdfToPptx(source: File, outFile: File): File = withContext(Dispatchers.IO) {
        OfficeWriters.writePptxFromSlides(extractPagesText(source), outFile)
    }

    suspend fun wordOrTextToPdf(source: File, outFile: File): File = withContext(Dispatchers.IO) {
        val lines = OfficeWriters.extractTextFromDocxOrTxt(source)
        PDDocument(mem()).use { doc ->
            val fontSize = 11f
            val lineH = 15.5f
            val margin = 48f
            val pageW = PDRectangle.A4.width
            val pageH = PDRectangle.A4.height
            val maxLinesPerPage = ((pageH - 2 * margin) / lineH).toInt().coerceAtLeast(20)
            val wrapped = lines.flatMap { wrapLine(sanitizeWinAnsi(it), 82) }
            val chunks = wrapped.ifEmpty { listOf("") }.chunked(maxLinesPerPage)
            chunks.forEach { pageLines ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.setNonStrokingColor(0.08f, 0.1f, 0.14f)
                    var y = pageH - margin
                    pageLines.forEach { line ->
                        if (line.isNotEmpty()) {
                            cs.beginText()
                            cs.setFont(PDType1Font.HELVETICA, fontSize)
                            cs.newLineAtOffset(margin, y)
                            cs.showText(line)
                            cs.endText()
                        }
                        y -= lineH
                    }
                }
            }
            outFile.parentFile?.mkdirs()
            doc.save(outFile)
        }
        outFile
    }

    suspend fun renameFromFirstLine(source: File, outDir: File, prefix: String = ""): File =
        withContext(Dispatchers.IO) {
            val firstPage = extractPagesText(source).firstOrNull().orEmpty()
            val candidate = firstPage.lines().firstOrNull { it.trim().length > 2 }?.trim()?.take(48)
                ?: FileHelpers.stripCacheHashPrefix(source.nameWithoutExtension)
            val safe = FileHelpers.sanitizeFilename("${prefix}${candidate.replace(Regex("[^A-Za-z0-9_\\- ]"), "").trim().replace(" ", "_")}.pdf")
            outDir.mkdirs()
            val out = File(outDir, safe)
            source.copyTo(out, overwrite = true)
            out
        }

    private fun wrapLine(line: String, maxChars: Int): List<String> {
        if (line.length <= maxChars) return listOf(line)
        val out = mutableListOf<String>()
        var remaining = line
        while (remaining.length > maxChars) {
            val splitAt = remaining.lastIndexOf(' ', maxChars).takeIf { it > maxChars / 2 } ?: maxChars
            out.add(remaining.substring(0, splitAt).trimEnd())
            remaining = remaining.substring(splitAt).trimStart()
        }
        if (remaining.isNotEmpty()) out.add(remaining)
        return out
    }
}
