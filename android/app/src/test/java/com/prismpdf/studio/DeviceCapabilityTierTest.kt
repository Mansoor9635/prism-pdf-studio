package com.prismpdf.studio

import com.prismpdf.studio.core.glass.GlassCapabilities
import com.prismpdf.studio.core.glass.GlassTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceCapabilityTierTest {

    @Test
    fun flagshipApi33PlusGetsFullGlass() {
        val tier = GlassCapabilities.computeRenderTier(
            sdkInt = 35,
            totalRamMb = 8192L,
            isLowRamDevice = false,
            isPowerSaveMode = false,
            reduceTransparency = false
        )
        assertEquals(GlassTier.FULL_GLASS, tier)
    }

    @Test
    fun api31OrMidRamGetsFrostedBlur() {
        assertEquals(
            GlassTier.FROSTED_BLUR,
            GlassCapabilities.computeRenderTier(
                sdkInt = 31,
                totalRamMb = 6144L,
                isLowRamDevice = false,
                isPowerSaveMode = false,
                reduceTransparency = false
            )
        )
        assertEquals(
            GlassTier.FROSTED_BLUR,
            GlassCapabilities.computeRenderTier(
                sdkInt = 34,
                totalRamMb = 3584L,
                isLowRamDevice = false,
                isPowerSaveMode = false,
                reduceTransparency = false
            )
        )
    }

    @Test
    fun oldAndroid7YearsAgoGetsSolidFast() {
        // Android 9 (API 28) / 10 (API 29) / 11 (API 30)
        assertEquals(
            GlassTier.SOLID_FAST,
            GlassCapabilities.computeRenderTier(
                sdkInt = 28,
                totalRamMb = 4096L,
                isLowRamDevice = false,
                isPowerSaveMode = false,
                reduceTransparency = false
            )
        )
        // Android 6 (API 23) low RAM
        assertEquals(
            GlassTier.SOLID_FAST,
            GlassCapabilities.computeRenderTier(
                sdkInt = 23,
                totalRamMb = 2048L,
                isLowRamDevice = true,
                isPowerSaveMode = false,
                reduceTransparency = false
            )
        )
    }

    @Test
    fun reduceTransparencyAndPowerSaveForceSolidFast() {
        assertEquals(
            GlassTier.SOLID_FAST,
            GlassCapabilities.computeRenderTier(
                sdkInt = 37,
                totalRamMb = 12288L,
                isLowRamDevice = false,
                isPowerSaveMode = false,
                reduceTransparency = true
            )
        )
        assertEquals(
            GlassTier.SOLID_FAST,
            GlassCapabilities.computeRenderTier(
                sdkInt = 37,
                totalRamMb = 12288L,
                isLowRamDevice = false,
                isPowerSaveMode = true,
                reduceTransparency = false
            )
        )
    }

    @Test
    fun pageCacheBudgetStaysBounded() {
        val highRam = GlassCapabilities.computePageCacheBudgetBytes(512L * 1024 * 1024, isLowRam = false)
        assertEquals(48 * 1024 * 1024, highRam)

        val lowRam = GlassCapabilities.computePageCacheBudgetBytes(512L * 1024 * 1024, isLowRam = true)
        assertEquals(24 * 1024 * 1024, lowRam)

        val tinyHeap = GlassCapabilities.computePageCacheBudgetBytes(128L * 1024 * 1024, isLowRam = true)
        assertTrue(tinyHeap in (8 * 1024 * 1024)..(24 * 1024 * 1024))
    }
}
