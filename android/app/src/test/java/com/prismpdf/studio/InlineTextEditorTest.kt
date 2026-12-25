package com.prismpdf.studio

import com.prismpdf.studio.pdf.PdfSearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InlineTextEditorTest {

    @Test
    fun resolvesPdfSubsetFontMetadataAccurately() {
        val timesBi = PdfSearchEngine.resolveFontMetadata("ABCDEF+TimesNewRomanPS-BoldItalicMT")
        assertEquals("serif", timesBi.family)
        assertTrue(timesBi.bold)
        assertTrue(timesBi.italic)
        assertEquals("TimesNewRoman", timesBi.displayName)

        val mono = PdfSearchEngine.resolveFontMetadata("XYZWQR+CourierNewPS-BoldMT")
        assertEquals("mono", mono.family)
        assertTrue(mono.bold)
        assertFalse(mono.italic)

        val sans = PdfSearchEngine.resolveFontMetadata("Helvetica")
        assertEquals("sans", sans.family)
        assertFalse(sans.bold)
        assertFalse(sans.italic)
        assertEquals("Helvetica", sans.displayName)
    }

    @Test
    fun ensuresReadableTextContrastAgainstSampledBackground() {
        // White text on dark blue banner stays white
        val onBlue = PdfSearchEngine.ensureReadableTextColor(0xFFFFFFFFL, 0xFF0A66D6L)
        assertEquals(0xFFFFFFFFL, onBlue)

        // Accidental dark text on dark banner flips to white for legibility
        val fixedDarkOnBlue = PdfSearchEngine.ensureReadableTextColor(0xFF0F172AL, 0xFF0A1426L)
        assertEquals(0xFFFFFFFFL, fixedDarkOnBlue)

        // Accidental white text on white paper flips to dark slate
        val fixedWhiteOnWhite = PdfSearchEngine.ensureReadableTextColor(0xFFFFFFFFL, 0xFFFFFFFFL)
        assertEquals(0xFF0F172AL, fixedWhiteOnWhite)

        // Blue text on white paper stays blue
        val blueOnWhite = PdfSearchEngine.ensureReadableTextColor(0xFF0A66D6L, 0xFFFFFFFFL)
        assertEquals(0xFF0A66D6L, blueOnWhite)
    }
}
