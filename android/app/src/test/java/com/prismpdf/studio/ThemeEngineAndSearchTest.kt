package com.prismpdf.studio

import com.prismpdf.studio.core.theme.AccentSource
import com.prismpdf.studio.core.theme.ThemeEngine
import com.prismpdf.studio.core.theme.ThemeEngine.toArgbLong
import com.prismpdf.studio.data.ToolCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeEngineAndSearchTest {

    @Test
    fun allTwelvePresetsPresentWithPrismBlueDefault() {
        assertEquals(12, ThemeEngine.PRESETS.size)
        assertEquals("prism_blue", ThemeEngine.PRESETS.first().id)
        assertEquals("#509CF8", ThemeEngine.PRESETS.first().hexLabel)
        assertEquals(0xFF509CF8L, ThemeEngine.PRESETS.first().colorHex)
    }

    @Test
    fun hexParserAndValidatorHandleValidAndInvalidFormats() {
        assertEquals(0xFF509CF8L, ThemeEngine.parseHexColor("#509CF8"))
        assertEquals(0xFF509CF8L, ThemeEngine.parseHexColor("509cf8"))
        assertEquals(0xFF5599FFL, ThemeEngine.parseHexColor("#59F"))
        assertEquals(0xFF10B981L, ThemeEngine.parseHexColor("#FF10B981"))

        assertNull(ThemeEngine.parseHexColor(""))
        assertNull(ThemeEngine.parseHexColor("#ZZZ"))
        assertNull(ThemeEngine.parseHexColor("#12"))
        assertNull(ThemeEngine.parseHexColor("#12345"))
        assertNotNull(ThemeEngine.validateHexError("not-a-color"))
        assertNull(ThemeEngine.validateHexError("#8B5CF6"))
    }

    @Test
    fun hsvRoundtripPreservesColorIdentity() {
        val sample = 0xFFEC4899L
        val (h, s, v) = ThemeEngine.argbToHsv(sample)
        val back = ThemeEngine.hsvToArgb(h, s, v)
        val (h2, s2, v2) = ThemeEngine.argbToHsv(back)
        assertTrue(kotlin.math.abs(h - h2) < 1.5f)
        assertTrue(kotlin.math.abs(s - s2) < 0.02f)
        assertTrue(kotlin.math.abs(v - v2) < 0.02f)
    }

    @Test
    fun extremeCustomColorsProduceAccessibleTonalVariants() {
        val extremes = listOf(
            0xFFFFFDE0L, // very light cream
            0xFF0A0D12L, // near black
            0xFF00FF00L, // ultra-saturated neon green
            0xFF509CF8L, // Prism Blue
            0xFFF59E0BL, // Amber
            0xFF64748BL  // Slate
        )
        extremes.forEach { seed ->
            listOf(false, true).forEach { isDark ->
                val palette = ThemeEngine.buildColors(seed, isDark = isDark)
                val btnContrast = ThemeEngine.contrastRatio(
                    palette.onAccent.toArgbLong(),
                    palette.accent.toArgbLong()
                )
                val surfContrast = ThemeEngine.contrastRatio(
                    palette.accent.toArgbLong(),
                    palette.surface.toArgbLong()
                )
                assertTrue(
                    "Button contrast failed for ${ThemeEngine.formatHex(seed)} dark=$isDark: $btnContrast",
                    btnContrast >= 4.5
                )
                assertTrue(
                    "Surface contrast failed for ${ThemeEngine.formatHex(seed)} dark=$isDark: $surfContrast",
                    surfContrast >= 3.5
                )
            }
        }
    }

    @Test
    fun presetPaletteAllPassAccessibility() {
        ThemeEngine.PRESETS.forEach { preset ->
            val light = ThemeEngine.buildColors(preset.colorHex, isDark = false)
            val dark = ThemeEngine.buildColors(preset.colorHex, isDark = true)
            assertTrue(ThemeEngine.contrastRatio(light.onAccent.toArgbLong(), light.accent.toArgbLong()) >= 4.5)
            assertTrue(ThemeEngine.contrastRatio(dark.onAccent.toArgbLong(), dark.accent.toArgbLong()) >= 4.5)
            assertTrue(ThemeEngine.contrastRatio(light.onAccentContainer.toArgbLong(), light.accentContainer.toArgbLong()) >= 4.5)
            assertTrue(ThemeEngine.contrastRatio(dark.onAccentContainer.toArgbLong(), dark.accentContainer.toArgbLong()) >= 4.5)
        }
    }

    @Test
    fun resolveSeedRespectsAccentSourceAndFallbacks() {
        assertEquals(0xFF10B981L, ThemeEngine.resolveSeedArgb(AccentSource.PRESET, "emerald", "#000000"))
        assertEquals(0xFF123456L, ThemeEngine.resolveSeedArgb(AccentSource.CUSTOM, "emerald", "#123456"))
        assertEquals(ThemeEngine.DEFAULT_ACCENT_HEX, ThemeEngine.resolveSeedArgb(AccentSource.CUSTOM, "emerald", "invalid"))
        assertEquals(ThemeEngine.DEFAULT_ACCENT_HEX, ThemeEngine.resolveSeedArgb(AccentSource.SYSTEM_DYNAMIC, "emerald", "#123456", null))
        assertEquals(0xFFABCDEF, ThemeEngine.resolveSeedArgb(AccentSource.SYSTEM_DYNAMIC, "emerald", "#123456", 0xFFABCDEFL))
    }

    @Test
    fun synonymSearchFindsExpectedTools() {
        assertEquals("compress-pdf", ToolCatalog.searchTools("Reduce size").first().id)
        assertEquals("merge-pdf", ToolCatalog.searchTools("Combine PDFs").first().id)
        assertEquals("delete-pdf-pages", ToolCatalog.searchTools("Remove pages").first().id)
        assertEquals("sign-pdf", ToolCatalog.searchTools("Add signature").first().id)
        assertEquals("jpg-to-pdf", ToolCatalog.searchTools("Pictures to PDF").first().id)
        assertEquals("encrypt-pdf", ToolCatalog.searchTools("Lock document").first().id)
        assertTrue(ToolCatalog.searchTools("Make PDF").isNotEmpty())
    }

    @Test
    fun all43ToolsMapToValidHubCategories() {
        assertEquals(43, ToolCatalog.TOOLS.size)
        val validIds = ToolCatalog.HUB_CATEGORIES.map { it.id }.toSet()
        ToolCatalog.TOOLS.forEach { tool ->
            assertTrue("Unmapped tool ${tool.id}", ToolCatalog.hubCategoryFor(tool) in validIds)
        }
    }
}
