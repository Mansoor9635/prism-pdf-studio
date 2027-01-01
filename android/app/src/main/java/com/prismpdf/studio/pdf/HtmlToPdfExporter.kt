package com.prismpdf.studio.pdf

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Handler
import android.os.Looper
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
 * Uses software layer + enableSlowWholeDocumentDraw + visual-state wait so detached
 * Chromium WebViews never emit solid-black or blank pages on Android 12-17.
 */
object HtmlToPdfExporter {
    @Volatile
    private var slowDrawEnabled = false

    suspend fun renderHtmlToPdf(
        context: Context,
        htmlContent: String,
        outFile: File
    ): Result<File> = withContext(Dispatchers.Main) {
        runCatching {
            if (!slowDrawEnabled) {
                runCatching { WebView.enableSlowWholeDocumentDraw() }
                slowDrawEnabled = true
            }
            val webView = WebView(context).apply {
                setBackgroundColor(Color.WHITE)
                setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                settings.javaScriptEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.blockNetworkLoads = true
                settings.loadsImagesAutomatically = false
                settings.domStorageEnabled = false
                settings.useWideViewPort = false
                settings.loadWithOverviewMode = false
                layout(0, 0, 794, 1123) // A4 at 96 DPI
            }
            val mainHandler = Handler(Looper.getMainLooper())
            suspendCancellableCoroutine { cont ->
                val finished = AtomicBoolean(false)

                fun cleanupAndFail(err: Throwable) {
                    if (finished.compareAndSet(false, true)) {
                        runCatching { webView.destroy() }
                        cont.resumeWithException(err)
                    }
                }

                fun capturePdf() {
                    if (!finished.compareAndSet(false, true)) return
                    val tmp = File(outFile.parentFile, "${outFile.name}.tmp")
                    val pdfDoc = PdfDocument()
                    try {
                        val density = webView.resources.displayMetrics.density.coerceAtLeast(1f)
                        val measureH = (webView.contentHeight * density)
                            .toInt()
                            .coerceIn(1123, 8984)
                        webView.measure(
                            View.MeasureSpec.makeMeasureSpec(794, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(measureH, View.MeasureSpec.EXACTLY)
                        )
                        webView.layout(0, 0, 794, measureH)

                        val whitePaint = Paint().apply {
                            color = Color.WHITE
                            style = Paint.Style.FILL
                        }
                        val pageHeight = 1123
                        var y = 0
                        var pageNum = 1
                        while (y < measureH && pageNum <= 25) {
                            val info = PdfDocument.PageInfo.Builder(794, pageHeight, pageNum).create()
                            val page = pdfDoc.startPage(info)
                            page.canvas.drawRect(0f, 0f, 794f, pageHeight.toFloat(), whitePaint)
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
                        // Force a layout pass and wait for Chromium's visual state commit before software capture.
                        val density = webView.resources.displayMetrics.density.coerceAtLeast(1f)
                        val measureH = (webView.contentHeight * density).toInt().coerceIn(1123, 8984)
                        webView.measure(
                            View.MeasureSpec.makeMeasureSpec(794, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(measureH, View.MeasureSpec.EXACTLY)
                        )
                        webView.layout(0, 0, 794, measureH)
                        val captured = AtomicBoolean(false)
                        val captureOnce = {
                            if (captured.compareAndSet(false, true)) {
                                capturePdf()
                            }
                        }
                        webView.postVisualStateCallback(
                            1L,
                            object : WebView.VisualStateCallback() {
                                override fun onComplete(requestId: Long) {
                                    mainHandler.postDelayed({ captureOnce() }, 120L)
                                }
                            }
                        )
                        mainHandler.postDelayed({ captureOnce() }, 600L)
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
