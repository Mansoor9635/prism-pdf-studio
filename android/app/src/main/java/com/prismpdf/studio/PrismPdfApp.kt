package com.prismpdf.studio

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class PrismPdfApp : Application() {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    var pdfBoxReady: Boolean = false
        private set

    override fun onCreate() {
        super.onCreate()
        // Initialize PdfBox resource loader off the main thread so cold start stays fast (< 2s).
        appScope.launch {
            runCatching {
                PDFBoxResourceLoader.init(applicationContext)
                pdfBoxReady = true
            }
        }
    }

    fun ensurePdfBoxInitialized() {
        if (!pdfBoxReady) {
            synchronized(this) {
                if (!pdfBoxReady) {
                    PDFBoxResourceLoader.init(applicationContext)
                    pdfBoxReady = true
                }
            }
        }
    }
}
