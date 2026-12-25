package com.prismpdf.studio.pdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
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

    private suspend fun recognizeBitmap(bitmap: Bitmap): com.google.mlkit.vision.text.Text =
        suspendCancellableCoroutine { cont ->
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val input = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(input)
                .addOnSuccessListener { result ->
                    recognizer.close()
                    cont.resume(result)
                }
                .addOnFailureListener { err ->
                    recognizer.close()
                    cont.resumeWithException(err)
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
        val textBuilder = StringBuilder()
        var charCount = 0
        PDDocument(MemoryUsageSetting.setupTempFileOnly()).use { outDoc ->
            var processed = 0
            val totalEstimate = inputs.size.coerceAtLeast(1)

            inputs.forEach { file ->
                val ext = file.extension.lowercase()
                if (ext == "pdf") {
                    val engine = PdfRenderEngine(file, lowMemoryMode = true)
                    engine.use { eng ->
                        val count = eng.open().getOrThrow()
                        for (i in 0 until count) {
                            val bmp = eng.renderPage(i, targetWidthPx = 1240, isThumbnail = false)
                                ?: continue
                            val result = runCatching { recognizeBitmap(bmp) }.getOrNull()
                            addSearchablePage(outDoc, bmp, result)
                            if (result != null) {
                                textBuilder.append("--- Page ").append(i + 1).append(" ---\n")
                                textBuilder.append(result.text).append("\n\n")
                                charCount += result.text.length
                            }
                            onProgress((i + 1f) / count.coerceAtLeast(1) / totalEstimate + processed.toFloat() / totalEstimate)
                        }
                    }
                } else {
                    val bmp = BitmapFactory.decodeFile(file.absolutePath) ?: return@forEach
                    val result = runCatching { recognizeBitmap(bmp) }.getOrNull()
                    addSearchablePage(outDoc, bmp, result)
                    if (result != null) {
                        textBuilder.append(result.text).append("\n\n")
                        charCount += result.text.length
                    }
                    bmp.recycle()
                }
                processed++
                onProgress(processed.toFloat() / totalEstimate)
            }
            outPdf.parentFile?.mkdirs()
            outDoc.save(outPdf)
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
