package com.prismpdf.studio.core.glass

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Immutable

/**
 * Tiered visual fidelity so PrismPDF Studio delivers liquid glass on modern flagships
 * while staying silky smooth on 7-year-old Android 6-11 / low-RAM devices.
 */
enum class GlassTier {
    /** API 24-30, low-RAM (< 3 GB), Battery Saver, or Reduce Transparency ON. Zero blur passes. */
    SOLID_FAST,

    /** API 31-32 or mid-tier API 33+ (3-4 GB RAM). Real Haze backdrop blur, no refraction shader. */
    FROSTED_BLUR,

    /** API 33+, >= 4 GB RAM, not low-RAM, Battery Saver off. Full blur + small-control refraction. */
    FULL_GLASS
}

@Immutable
data class GlassCapabilities(
    val tier: GlassTier,
    val totalRamMb: Long,
    val isLowRamDevice: Boolean,
    val isPowerSaveMode: Boolean,
    val reducedMotion: Boolean,
    val lowMemoryBitmapMode: Boolean,
    val hapticsEnabled: Boolean = true
) {
    val blurEnabled: Boolean get() = tier != GlassTier.SOLID_FAST
    val refractionEnabled: Boolean get() = tier == GlassTier.FULL_GLASS

    /** Memory-limited LRU cache budget for rendered page bitmaps. */
    val pageCacheMaxBytes: Int get() = computePageCacheBudgetBytes(maxHeapBytes = 0L, isLowRam = lowMemoryBitmapMode)

    companion object {
        val Default = GlassCapabilities(
            tier = GlassTier.SOLID_FAST,
            totalRamMb = 2048L,
            isLowRamDevice = false,
            isPowerSaveMode = false,
            reducedMotion = false,
            lowMemoryBitmapMode = false
        )

        /**
         * Pure function (unit-testable) for determining the glass rendering tier.
         */
        fun computeRenderTier(
            sdkInt: Int,
            totalRamMb: Long,
            isLowRamDevice: Boolean,
            isPowerSaveMode: Boolean,
            reduceTransparency: Boolean
        ): GlassTier {
            if (reduceTransparency || isPowerSaveMode || isLowRamDevice) {
                return GlassTier.SOLID_FAST
            }
            if (sdkInt < Build.VERSION_CODES.S || totalRamMb < 3072L) {
                return GlassTier.SOLID_FAST
            }
            if (sdkInt >= Build.VERSION_CODES.TIRAMISU && totalRamMb >= 4608L) {
                return GlassTier.FULL_GLASS
            }
            return GlassTier.FROSTED_BLUR
        }

        /**
         * Pure cache budget helper: min(12% heap, 48 MB) normally, min(10% heap, 24 MB) on low-RAM.
         * Never exceeds sensible limits even on 512 MB heaps or starves old 128 MB heaps.
         */
        fun computePageCacheBudgetBytes(maxHeapBytes: Long, isLowRam: Boolean): Int {
            val fallbackCap = if (isLowRam) 24L * 1024L * 1024L else 48L * 1024L * 1024L
            if (maxHeapBytes <= 0L) return fallbackCap.toInt()
            val percent = if (isLowRam) 0.10 else 0.12
            val minFloor = 8L * 1024L * 1024L
            val computed = (maxHeapBytes * percent).toLong()
            return computed.coerceIn(minFloor, fallbackCap).toInt()
        }

        fun detect(
            context: Context,
            reduceTransparency: Boolean,
            reduceMotionOverride: Boolean,
            lowRamOverride: Boolean = false,
            hapticsEnabled: Boolean = true
        ): GlassCapabilities {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            val totalRamMb = (memInfo.totalMem / (1024L * 1024L)).coerceAtLeast(1024L)
            val isLowRam = lowRamOverride || (am?.isLowRamDevice == true) || totalRamMb < 3072L

            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            val powerSave = pm?.isPowerSaveMode == true

            val animScale = runCatching {
                Settings.Global.getFloat(
                    context.contentResolver,
                    Settings.Global.ANIMATOR_DURATION_SCALE,
                    1f
                )
            }.getOrDefault(1f)

            val tier = computeRenderTier(
                sdkInt = Build.VERSION.SDK_INT,
                totalRamMb = totalRamMb,
                isLowRamDevice = isLowRam,
                isPowerSaveMode = powerSave,
                reduceTransparency = reduceTransparency
            )
            return GlassCapabilities(
                tier = tier,
                totalRamMb = totalRamMb,
                isLowRamDevice = isLowRam,
                isPowerSaveMode = powerSave,
                reducedMotion = reduceMotionOverride || animScale == 0f,
                lowMemoryBitmapMode = isLowRam || totalRamMb < 3584L,
                hapticsEnabled = hapticsEnabled
            )
        }
    }
}
