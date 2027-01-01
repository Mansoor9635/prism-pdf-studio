package com.prismpdf.studio.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.core.graphics.createBitmap
import com.prismpdf.studio.core.glass.GlassCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext
import kotlin.math.roundToInt

data class PdfPageSize(
    val widthPx: Int,
    val heightPx: Int
) {
    val aspectRatio: Float get() = if (heightPx > 0) widthPx.toFloat() / heightPx.toFloat() else 0.77f
}

/**
 * Memory-bounded, thread-safe PdfRenderer wrapper engineered for both 120Hz flagships
 * and 7-year-old low-RAM devices (API 23+).
 *
 * Key optimizations:
 * - Strictly renders only requested visible/adjacent pages (never entire documents).
 * - LruCache bounded to min(12% heap, 48 MB) normally or min(10% heap, 24 MB) on low-RAM.
 * - Converts cached thumbnails & low-RAM pages from PdfRenderer's required ARGB_8888
 *   into RGB_565 (50% RAM savings, zero OOM crashes).
 * - Supports sharp zoomed viewport tiles (`renderTile`) without allocating giant bitmaps.
 * - Cancellable coroutine checks before and after mutex acquisition.
 */
class PdfRenderEngine(
    private val file: File,
    private val lowMemoryMode: Boolean = false
) : Closeable {

    private val mutex = Mutex()
    private var pfd: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    private val pageSizes = ConcurrentHashMap<Int, PdfPageSize>()
    @Volatile
    private var defaultPageSize = PdfPageSize(612, 792)

    private val maxCacheBytes = GlassCapabilities.computePageCacheBudgetBytes(
        maxHeapBytes = Runtime.getRuntime().maxMemory(),
        isLowRam = lowMemoryMode
    )

    private val bitmapCache = object : LruCache<String, Bitmap>(maxCacheBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    var pageCount: Int = 0
        private set

    val isOpen: Boolean get() = renderer != null

    suspend fun open(): Result<Int> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                closeLocked()
                val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val pdfRenderer = try {
                    PdfRenderer(descriptor)
                } catch (t: Throwable) {
                    runCatching { descriptor.close() }
                    throw t
                }
                pfd = descriptor
                renderer = pdfRenderer
                pageCount = pdfRenderer.pageCount
                pageSizes.clear()
                val cap = minOf(pageCount, 120)
                var fallbackSize = PdfPageSize(612, 792)
                for (i in 0 until cap) {
                    pdfRenderer.openPage(i).use { p ->
                        val sz = PdfPageSize(p.width.coerceAtLeast(1), p.height.coerceAtLeast(1))
                        if (i == 0) fallbackSize = sz
                        pageSizes[i] = sz
                    }
                }
                defaultPageSize = fallbackSize
                pageCount
            }
        }
    }

    fun getPageSize(pageIndex: Int): PdfPageSize =
        pageSizes[pageIndex] ?: defaultPageSize

    suspend fun renderPage(
        pageIndex: Int,
        targetWidthPx: Int,
        isThumbnail: Boolean = false
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (pageIndex < 0 || pageIndex >= pageCount) return@withContext null
        val clampedWidth = targetWidthPx.coerceIn(96, if (lowMemoryMode) 1440 else 2200)
        // Quantize width into 64px buckets to maximize cache hit rate on resize/orientation ticks
        val bucketWidth = if (isThumbnail) clampedWidth else ((clampedWidth + 32) / 64) * 64
        val cacheKey = "${if (isThumbnail) "t" else "p"}_${pageIndex}_$bucketWidth"

        bitmapCache.get(cacheKey)?.takeUnless { it.isRecycled }?.let { return@withContext it }
        coroutineContext.ensureActive()

        val rendered = mutex.withLock {
            coroutineContext.ensureActive()
            val r = renderer ?: return@withLock null
            bitmapCache.get(cacheKey)?.takeUnless { it.isRecycled }?.let { return@withLock it }

            r.openPage(pageIndex).use { page ->
                val aspect = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.294f
                val w = bucketWidth.coerceAtLeast(64)
                val h = (w * aspect).roundToInt().coerceIn(64, if (lowMemoryMode) 2200 else 3200)
                if (pageIndex >= 0) {
                    pageSizes[pageIndex] = PdfPageSize(page.width.coerceAtLeast(1), page.height.coerceAtLeast(1))
                }

                // PdfRenderer strictly requires ARGB_8888 target bitmap.
                val argb = createBitmap(w, h, Bitmap.Config.ARGB_8888)
                argb.eraseColor(Color.WHITE)
                page.render(argb, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                val out = if (isThumbnail || lowMemoryMode) {
                    val rgb565 = createBitmap(w, h, Bitmap.Config.RGB_565)
                    Canvas(rgb565).drawBitmap(argb, 0f, 0f, null)
                    argb.recycle()
                    rgb565
                } else {
                    argb
                }
                bitmapCache.put(cacheKey, out)
                out
            }
        }
        rendered
    }

    /**
     * Renders a crisp zoomed viewport region (tile) without allocating a full giant page bitmap.
     */
    suspend fun renderTile(
        pageIndex: Int,
        normalizedRectLeft: Float,
        normalizedRectTop: Float,
        normalizedRectRight: Float,
        normalizedRectBottom: Float,
        outWidthPx: Int
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (pageIndex < 0 || pageIndex >= pageCount) return@withContext null
        coroutineContext.ensureActive()
        mutex.withLock {
            coroutineContext.ensureActive()
            val r = renderer ?: return@withLock null
            r.openPage(pageIndex).use { page ->
                val srcW = (normalizedRectRight - normalizedRectLeft).coerceAtLeast(0.05f)
                val srcH = (normalizedRectBottom - normalizedRectTop).coerceAtLeast(0.05f)
                val w = outWidthPx.coerceIn(256, 1600)
                val aspect = (srcH * page.height) / (srcW * page.width)
                val h = (w * aspect).roundToInt().coerceIn(128, 1800)

                val bmp = createBitmap(w, h, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.WHITE)
                val scaleX = w.toFloat() / (srcW * page.width)
                val scaleY = h.toFloat() / (srcH * page.height)
                val matrix = Matrix().apply {
                    postScale(scaleX, scaleY)
                    postTranslate(-normalizedRectLeft * page.width * scaleX, -normalizedRectTop * page.height * scaleY)
                }
                page.render(bmp, Rect(0, 0, w, h), matrix, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bmp
            }
        }
    }

    suspend fun prefetch(centerPage: Int, targetWidthPx: Int) {
        val neighbors = listOf(centerPage - 1, centerPage + 1).filter { it in 0 until pageCount }
        neighbors.forEach { idx ->
            runCatching { renderPage(idx, targetWidthPx, isThumbnail = false) }
        }
    }

    fun trimMemory() {
        bitmapCache.trimToSize(maxCacheBytes / 3)
    }

    override fun close() {
        bitmapCache.evictAll()
        closeLocked()
    }

    private fun closeLocked() {
        runCatching { renderer?.close() }
        runCatching { pfd?.close() }
        renderer = null
        pfd = null
        pageCount = 0
        pageSizes.clear()
    }

    companion object {
        /** Quickly generates a lightweight RGB_565 JPEG thumbnail cached on disk for Home recent files. */
        suspend fun renderThumbnailToFile(
            pdfFile: File,
            outFile: File,
            widthPx: Int = 260
        ): Boolean = withContext(Dispatchers.IO) {
            if (outFile.exists() && outFile.length() > 512L) return@withContext true
            runCatching {
                ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                    PdfRenderer(descriptor).use { renderer ->
                        if (renderer.pageCount <= 0) return@runCatching false
                        renderer.openPage(0).use { page ->
                            val aspect = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.294f
                            val h = (widthPx * aspect).roundToInt().coerceIn(120, 480)
                            val argb = createBitmap(widthPx, h, Bitmap.Config.ARGB_8888)
                            argb.eraseColor(Color.WHITE)
                            page.render(argb, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            val rgb = createBitmap(widthPx, h, Bitmap.Config.RGB_565)
                            Canvas(rgb).drawBitmap(argb, 0f, 0f, null)
                            argb.recycle()
                            outFile.parentFile?.mkdirs()
                            val tmp = File(outFile.parentFile, "${outFile.name}.tmp")
                            FileOutputStream(tmp).use { fos ->
                                rgb.compress(Bitmap.CompressFormat.JPEG, 82, fos)
                            }
                            rgb.recycle()
                            if (outFile.exists()) outFile.delete()
                            if (!tmp.renameTo(outFile)) {
                                tmp.copyTo(outFile, overwrite = true)
                                tmp.delete()
                            }
                            true
                        }
                    }
                }
            }.getOrDefault(false)
        }
    }
}
