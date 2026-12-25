package com.prismpdf.studio

import com.prismpdf.studio.data.DocumentJournal
import com.prismpdf.studio.data.EditJournal
import com.prismpdf.studio.data.EditOpKind
import com.prismpdf.studio.data.PdfEditOp
import com.prismpdf.studio.pdf.OfficeWriters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.zip.ZipFile

class EditJournalAndWritersTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun journalPersistsAndRecoversAcrossProcessDeath() {
        val dir = tmp.newFolder("journals")
        val writer = EditJournal(dir)
        val op = PdfEditOp(
            id = "op-1",
            pageIndex = 2,
            kind = EditOpKind.TEXT_REPLACE,
            left = 0.1f,
            top = 0.2f,
            right = 0.5f,
            bottom = 0.25f,
            text = "Updated Invoice #42",
            originalText = "Invoice #41"
        )
        writer.write(
            DocumentJournal(
                docKey = "content://docs/invoice.pdf",
                displayName = "invoice.pdf",
                sourceUri = "content://docs/invoice.pdf",
                updatedAtMs = 123456L,
                ops = listOf(op)
            )
        )

        // Simulate fresh process restart reading same directory
        val reader = EditJournal(dir)
        val pending = reader.listPending()
        assertEquals(1, pending.size)
        val recovered = reader.read("content://docs/invoice.pdf")
        assertNotNull(recovered)
        assertEquals("Updated Invoice #42", recovered!!.ops.first().text)

        reader.clear("content://docs/invoice.pdf")
        assertNull(reader.read("content://docs/invoice.pdf"))
    }

    @Test
    fun officeWritersGenerateValidOoxmlZipsAndCsv() {
        val docx = tmp.newFile("out.docx")
        OfficeWriters.writeDocxFromPages(listOf("Hello PrismPDF", "Second page"), docx)
        assertTrue(docx.length() > 100)
        ZipFile(docx).use { z ->
            assertNotNull(z.getEntry("word/document.xml"))
            val roundtrip = OfficeWriters.extractTextFromDocxOrTxt(docx)
            assertTrue(roundtrip.any { it.contains("Hello PrismPDF") })
        }

        val xlsx = tmp.newFile("out.xlsx")
        OfficeWriters.writeXlsxFromRows(listOf(listOf("Item", "Price"), listOf("PDF", "0")), xlsx)
        ZipFile(xlsx).use { z -> assertNotNull(z.getEntry("xl/worksheets/sheet1.xml")) }

        val pptx = tmp.newFile("out.pptx")
        OfficeWriters.writePptxFromSlides(listOf("Slide 1 title"), pptx)
        ZipFile(pptx).use { z -> assertNotNull(z.getEntry("ppt/slides/slide1.xml")) }

        val csv = tmp.newFile("out.csv")
        OfficeWriters.writeCsvFromRows(listOf(listOf("A,B", "C\"D")), csv)
        assertEquals("\"A,B\",\"C\"\"D\"", csv.readText())
    }
}
