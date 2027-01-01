package com.prismpdf.studio.pdf

import android.content.Context
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Offline HTML -> PDF renderer powered by Android WebView + native PdfDocument.
 * Hardened against local file reads, network access, double-resume crashes, silent errors, and leaks.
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
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.blockNetworkLoads = true
                settings.loadsImagesAutomatically = false
                settings.databaseEnabled = false
                settings.domStorageEnabled = false
                layout(0, 0, 794, 1123) // A4 at 96 DPI
            }
            suspendCancellableCoroutine { cont ->
                val finished = AtomicBoolean(false)

                fun cleanupAndFail(err: Throwable) {
                    if (finished.compareAndSet(false, true)) {
                        runCatching { webView.destroy() }
                        cont.resumeWithException(err)
                    }
                }

                webView.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?
                    ) {
                        if (request?.isForMainFrame == true) {
                            cleanupAndFail(IllegalStateException("HTML render failed: ${error?.description ?: "unknown error"}"))
                        }
                    }

                    override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                        cleanupAndFail(IllegalStateException("WebView renderer terminated unexpectedly."))
                        return true
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        if (!finished.compareAndSet(false, true)) return
                        val tmp = File(outFile.parentFile, "${outFile.name}.tmp")
                        val pdfDoc = PdfDocument()
                        try {
                            val measureH = (webView.contentHeight * webView.resources.displayMetrics.density)
                                .toInt()
                                .coerceIn(1123, 8984)
                            webView.measure(
                                View.MeasureSpec.makeMeasureSpec(794, View.MeasureSpec.EXACTLY),
                                View.MeasureSpec.makeMeasureSpec(measureH, View.MeasureSpec.EXACTLY)
                            )
                            webView.layout(0, 0, 794, measureH)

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
                            FileOutputStream(tmp).use { pdfDoc.writeTo(it) }
                            if (outFile.exists()) outFile.delete()
                            if (!tmp.renameTo(outFile)) {
                                tmp.copyTo(outFile, overwrite = true)
                                tmp.delete()
                            }
                            cont.resume(outFile)
                        } catch (err: Throwable) {
                            tmp.delete()
                            cont.resumeWithException(err)
                        } finally {
                            runCatching { pdfDoc.close() }
                            runCatching { webView.destroy() }
                        }
                    }
                }
                webView.loadDataWithBaseURL(null, htmlContent, "text/html", "UTF-8", null)
                cont.invokeOnCancellation {
                    if (finished.compareAndSet(false, true)) {
                        webView.post { runCatching { webView.destroy() } }
                    }
                }
            }
        }
    }
}
