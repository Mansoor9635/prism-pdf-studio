package com.prismpdf.studio.pdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class OcrOutput(
    val searchablePdf: File,
    val textFile: File,
    val recognizedChars: Int
)

/**
 * Offline neural OCR using bundled ML Kit Text Recognition (`16.0.1`, minSdk 23).
 * Produces BOTH a searchable PDF (invisible text layer aligned over page images) and plain `.txt`.
 */
object MlKitOcrEngine {

    /**
     * Memory-safe bitmap decoder capping longest edge to [maxDimPx] and applying EXIF rotation.
     * Prevents OOM on 48-108MP camera photos and keeps portrait scans upright.
     */
    fun decodeScaledOrientedBitmap(file: File, maxDimPx: Int = 2200): Bitmap? {
        if (!file.exists() || file.length() <= 0L) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        val maxOrig = maxOf(bounds.outWidth, bounds.outHeight)
        while ((maxOrig / sampleSize) > maxDimPx * 2) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val deg = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val needScale = maxOf(decoded.width, decoded.height) > maxDimPx
        if (deg == 0f && !needScale) return decoded

        val scale = if (needScale) maxDimPx.toFloat() / maxOf(decoded.width, decoded.height) else 1f
        val matrix = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (deg != 0f) postRotate(deg)
        }
        return runCatching {
            val transformed = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (transformed !== decoded) decoded.recycle()
            transformed
        }.getOrDefault(decoded)
    }

    private suspend fun recognizeBitmap(bitmap: Bitmap): com.google.mlkit.vision.text.Text =
        suspendCancellableCoroutine { cont ->
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val input = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(input)
                .addOnSuccessListener { result ->
                    recognizer.close()
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener { err ->
                    recognizer.close()
                    if (cont.isActive) cont.resumeWithException(err)
                }
            cont.invokeOnCancellation {
                runCatching { recognizer.close() }
            }
        }

    suspend fun runOcrOnPdfOrImages(
        inputs: List<File>,
        outPdf: File,
        outTxt: File,
        onProgress: (Float) -> Unit = {}
    ): OcrOutput = withContext(Dispatchers.IO) {
        require(inputs.isNotEmpty()) { "Select at least one PDF or image file." }
        val textBuilder = StringBuilder()
        var charCount = 0
        var pagesProcessed = 0
        var pagesFailed = 0
        var firstError: Throwable? = null

        PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { outDoc ->
            var processed = 0
            val totalEstimate = inputs.size.coerceAtLeast(1)

            inputs.forEach { file ->
                coroutineContext.ensureActive()
                val ext = file.extension.lowercase()
                if (ext == "pdf") {
                    val engine = PdfRenderEngine(file, lowMemoryMode = true)
                    engine.use { eng ->
                        val count = eng.open().getOrThrow()
                        for (i in 0 until count) {
                            coroutineContext.ensureActive()
                            val bmp = eng.renderPage(i, targetWidthPx = 1240, isThumbnail = false)
                                ?: continue
                            if (bmp.isRecycled) continue
                            val res = runCatching { recognizeBitmap(bmp) }
                            val result = res.onFailure {
                                pagesFailed++
                                if (firstError == null) firstError = it
                                Log.w("MlKitOcrEngine", "OCR failed on ${file.name} p${i + 1}: ${it.message}")
                            }.getOrNull()
                            addSearchablePage(outDoc, bmp, result)
                            pagesProcessed++
                            if (result != null) {
                                textBuilder.append("--- Page ").append(i + 1).append(" ---\n")
                                textBuilder.append(result.text).append("\n\n")
                                charCount += result.text.length
                            }
                            onProgress((((processed.toFloat() + (i + 1f) / count.coerceAtLeast(1)) / totalEstimate)).coerceIn(0f, 1f))
                        }
                    }
                } else {
                    val bmp = decodeScaledOrientedBitmap(file, maxDimPx = 1800) ?: return@forEach
                    try {
                        val res = runCatching { recognizeBitmap(bmp) }
                        val result = res.onFailure {
                            pagesFailed++
                            if (firstError == null) firstError = it
                            Log.w("MlKitOcrEngine", "OCR failed on ${file.name}: ${it.message}")
                        }.getOrNull()
                        addSearchablePage(outDoc, bmp, result)
                        pagesProcessed++
                        if (result != null) {
                            textBuilder.append(result.text).append("\n\n")
                            charCount += result.text.length
                        }
                    } finally {
                        bmp.recycle()
                    }
                }
                processed++
                onProgress((processed.toFloat() / totalEstimate).coerceIn(0f, 1f))
            }
            if (pagesProcessed == 0) {
                error("No readable pages or images found for OCR.")
            }
            if (pagesFailed == pagesProcessed) {
                firstError?.let { throw it }
            }
            PdfBoxEngine.saveAtomically(outDoc, outPdf)
        }
        outTxt.parentFile?.mkdirs()
        outTxt.writeText(textBuilder.toString(), Charsets.UTF_8)
        OcrOutput(outPdf, outTxt, charCount)
    }

    private fun addSearchablePage(
        doc: PDDocument,
        bitmap: Bitmap,
        ocr: com.google.mlkit.vision.text.Text?
    ) {
        val pw = PDRectangle.A4.width
        val ph = (pw * (bitmap.height.toFloat() / bitmap.width.coerceAtLeast(1))).coerceIn(200f, 1200f)
        val page = PDPage(PDRectangle(pw, ph))
        doc.addPage(page)

        val imageObj = JPEGFactory.createFromImage(doc, bitmap, 0.85f)
        PDPageContentStream(doc, page).use { cs ->
            cs.drawImage(imageObj, 0f, 0f, pw, ph)
            if (ocr != null) {
                cs.setRenderingMode(RenderingMode.NEITHER)
                val sx = pw / bitmap.width.coerceAtLeast(1)
                val sy = ph / bitmap.height.coerceAtLeast(1)
                ocr.textBlocks.forEach { block ->
                    block.lines.forEach { line ->
                        val box = line.boundingBox ?: return@forEach
                        val safe = PdfBoxEngine.sanitizeWinAnsi(line.text)
                        if (safe.isNotBlank()) {
                            runCatching {
                                val fontSize = (box.height() * sy * 0.85f).coerceIn(6f, 48f)
                                cs.beginText()
                                cs.setFont(PDType1Font.HELVETICA, fontSize)
                                cs.newLineAtOffset(box.left * sx, (ph - box.bottom * sy).coerceIn(2f, ph - 4f))
                                cs.showText(safe)
                                cs.endText()
                            }
                        }
                    }
                }
            }
        }
    }
}
