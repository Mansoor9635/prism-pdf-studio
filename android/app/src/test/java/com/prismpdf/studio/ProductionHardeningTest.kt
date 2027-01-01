package com.prismpdf.studio

import com.prismpdf.studio.core.util.FileHelpers
import com.prismpdf.studio.data.AppUpdater
import com.prismpdf.studio.data.DocumentJournal
import com.prismpdf.studio.data.EditJournal
import com.prismpdf.studio.data.EditOpKind
import com.prismpdf.studio.data.PdfEditOp
import com.prismpdf.studio.data.PointNorm
import com.prismpdf.studio.pdf.OfficeWriters
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Regression & security hardening tests covering bugs discovered in the full Android audit.
 */
class ProductionHardeningTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun sanitizeFilenameBlocksTraversalAndCapsLength() {
        assertEquals("output.pdf", FileHelpers.sanitizeFilename("   "))
        assertFalse(FileHelpers.sanitizeFilename("../../secret.pdf").contains(".."))
        assertFalse(FileHelpers.sanitizeFilename("bad/name:with*chars?.pdf").contains("/"))
        val veryLong = "a".repeat(220) + ".pdf"
        val sanitized = FileHelpers.sanitizeFilename(veryLong)
        assertTrue(sanitized.length <= 120)
        assertTrue(sanitized.endsWith(".pdf"))
    }

    @Test
    fun stripCacheHashPrefixRemovesInternalPrefixOnly() {
        assertEquals("Report.pdf", FileHelpers.stripCacheHashPrefix("a1b2c3d4e5f6_Report.pdf"))
        assertEquals("my_file.pdf", FileHelpers.stripCacheHashPrefix("my_file.pdf"))
        assertEquals("ABCDEF123456_keep.pdf", FileHelpers.stripCacheHashPrefix("ABCDEF123456_keep.pdf"))
    }

    @Test
    fun mimeTypeForExtensionCoversAllExportFormats() {
        assertEquals("application/pdf", FileHelpers.mimeTypeForExtension("pdf"))
        assertEquals("text/csv", FileHelpers.mimeTypeForExtension(".CSV"))
        assertEquals("image/webp", FileHelpers.mimeTypeForExtension("webp"))
        assertEquals(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            FileHelpers.mimeTypeForExtension("docx")
        )
        assertEquals(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            FileHelpers.mimeTypeForExtension("xlsx")
        )
        assertEquals(
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            FileHelpers.mimeTypeForExtension("pptx")
        )
    }

    @Test
    fun updaterValidatesRepoPatternStrictly() {
        assertTrue(AppUpdater.isValidRepo("Mansoor9635/prism-pdf-studio"))
        assertTrue(AppUpdater.isValidRepo("owner_1/repo.2"))
        assertFalse(AppUpdater.isValidRepo("not-a-repo"))
        assertFalse(AppUpdater.isValidRepo("a/b/c"))
        assertFalse(AppUpdater.isValidRepo("owner/repo?foo=bar"))
        assertFalse(AppUpdater.isValidRepo(""))
    }

    @Test
    fun editJournalRecoversFromCorruptedPrimaryUsingBackup() {
        val dir = tmp.newFolder("journal_bak")
        val journal = EditJournal(dir)
        val key = "content://docs/contract.pdf"
        journal.write(
            DocumentJournal(
                docKey = key,
                displayName = "contract.pdf",
                sourceUri = key,
                updatedAtMs = 1L,
                ops = listOf(PdfEditOp(id = "1", pageIndex = 0, kind = EditOpKind.TEXT_ADD, text = "v1"))
            )
        )
        // Second write creates .bak of v1
        journal.write(
            DocumentJournal(
                docKey = key,
                displayName = "contract.pdf",
                sourceUri = key,
                updatedAtMs = 2L,
                ops = listOf(PdfEditOp(id = "2", pageIndex = 0, kind = EditOpKind.TEXT_ADD, text = "v2"))
            )
        )
        // Corrupt primary .json file
        val primary = File(dir, "${EditJournal.hashKey(key)}.json")
        primary.writeText("{corrupted-json")

        val recovered = journal.read(key)
        assertNotNull("Should recover from .bak when primary is corrupted", recovered)
        assertEquals("v1", recovered!!.ops.first().text)

        journal.clear(key)
        assertNull(journal.read(key))
        assertTrue(dir.listFiles().orEmpty().isEmpty())
    }

    @Test
    fun editJournalPreservesMultiStrokeSignaturesAndLegacyJson() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val legacyJson = """{"id":"sig1","pageIndex":0,"kind":"SIGNATURE","points":[{"x":0.1,"y":0.2},{"x":0.3,"y":0.4}]}"""
        val decodedLegacy = json.decodeFromString<PdfEditOp>(legacyJson)
        assertTrue(decodedLegacy.strokes.isEmpty())
        assertEquals(2, decodedLegacy.points.size)

        val multiStroke = PdfEditOp(
            id = "sig2",
            pageIndex = 0,
            kind = EditOpKind.SIGNATURE,
            strokes = listOf(
                listOf(PointNorm(0.1f, 0.2f), PointNorm(0.2f, 0.3f)),
                listOf(PointNorm(0.5f, 0.2f), PointNorm(0.6f, 0.3f))
            )
        )
        val roundtrip = json.decodeFromString<PdfEditOp>(json.encodeToString(multiStroke))
        assertEquals(2, roundtrip.strokes.size)
        assertEquals(2, roundtrip.strokes[1].size)
    }

    @Test
    fun officeWritersPreserveLongSlidesAndRejectInvalidDocxZip() {
        val longLines = (1..40).joinToString("\n") { "Line $it of slide content" }
        val pptx = tmp.newFile("long.pptx")
        OfficeWriters.writePptxFromSlides(listOf(longLines), pptx)
        ZipFile(pptx).use { z ->
            val slideXml = z.getInputStream(z.getEntry("ppt/slides/slide1.xml")).bufferedReader().readText()
            assertTrue("Line 40 must not be silently truncated", slideXml.contains("Line 40 of slide content"))
        }

        // Valid ZIP missing word/document.xml must NOT dump raw binary bytes
        val badDocx = tmp.newFile("invalid.docx")
        ZipOutputStream(FileOutputStream(badDocx)).use { zos ->
            zos.putNextEntry(ZipEntry("other.txt"))
            zos.write("hello".toByteArray())
            zos.closeEntry()
        }
        val lines = OfficeWriters.extractTextFromDocxOrTxt(badDocx)
        assertTrue(lines.first().contains("Invalid .docx", ignoreCase = true))
    }

    @Test
    fun officeWritersStripInvalidXmlControlCharacters() {
        val docx = tmp.newFile("ctrl.docx")
        OfficeWriters.writeDocxFromPages(listOf("Safe\u0000\u000B\uFFFFText & <tag>"), docx)
        val roundtrip = OfficeWriters.extractTextFromDocxOrTxt(docx).joinToString(" ")
        assertTrue(roundtrip.contains("Safe"))
        assertTrue(roundtrip.contains("Text & <tag>"))
    }
}
