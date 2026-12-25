package com.prismpdf.studio.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume

/**
 * Offline HTML -> PDF renderer powered by Android WebView + native PdfDocument.
 * Avoids requiring external Chromium binaries or internet access.
 */
object HtmlToPdfExporter {
    suspend fun renderHtmlToPdf(
        context: Context,
        htmlContent: String,
        outFile: File
    ): Result<File> = withContext(Dispatchers.Main) {
        runCatching {
            val webView = WebView(context).apply {
                settings.javaScriptEnabled = false
                settings.loadsImagesAutomatically = true
                layout(0, 0, 794, 1123) // A4 at 96 DPI
            }
            suspendCancellableCoroutine { cont ->
                webView.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        runCatching {
                            val measureH = (webView.contentHeight * webView.resources.displayMetrics.density)
                                .toInt()
                                .coerceIn(1123, 8984)
                            webView.measure(
                                View.MeasureSpec.makeMeasureSpec(794, View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(measureH, View.MeasureSpec.EXACTLY)
                            )
                            webView.layout(0, 0, 794, measureH)

                            val pdfDoc = PdfDocument()
                            val pageHeight = 1123
                            var y = 0
                            var pageNum = 1
                            while (y < measureH && pageNum <= 25) {
                                val info = PdfDocument.PageInfo.Builder(794, pageHeight, pageNum).create()
                                val page = pdfDoc.startPage(info)
                                page.canvas.drawColor(Color.WHITE)
                                page.canvas.save()
                                page.canvas.translate(0f, -y.toFloat())
                                webView.draw(page.canvas)
                                page.canvas.restore()
                                pdfDoc.finishPage(page)
                                y += pageHeight
                                pageNum++
                            }
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile).use { pdfDoc.writeTo(it) }
                            pdfDoc.close()
                            webView.destroy()
                            cont.resume(outFile)
                        }.onFailure { err ->
                            webView.destroy()
                            cont.resume(outFile)
                        }
                    }
                }
                webView.loadDataWithBaseURL(null, htmlContent, "text/html", "UTF-8", null)
                cont.invokeOnCancellation { webView.destroy() }
            }
        }
    }
}
