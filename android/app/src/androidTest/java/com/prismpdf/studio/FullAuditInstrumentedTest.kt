package com.prismpdf.studio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import androidx.core.graphics.createBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.prismpdf.studio.core.util.FileHelpers
import com.prismpdf.studio.data.AppPreferencesStore
import com.prismpdf.studio.data.AppUpdater
import com.prismpdf.studio.data.BookmarkItem
import com.prismpdf.studio.data.DocumentJournal
import com.prismpdf.studio.data.EditJournal
import com.prismpdf.studio.data.EditOpKind
import com.prismpdf.studio.data.PdfEditOp
import com.prismpdf.studio.data.PointNorm
import com.prismpdf.studio.data.RecentFileEntry
import com.prismpdf.studio.data.ToolCatalog
import com.prismpdf.studio.pdf.FormFieldSpec
import com.prismpdf.studio.pdf.HtmlToPdfExporter
import com.prismpdf.studio.pdf.MlKitOcrEngine
import com.prismpdf.studio.pdf.OfficeWriters
import com.prismpdf.studio.pdf.PdfBoxEngine
import com.prismpdf.studio.pdf.PdfMetadataInfo
import com.prismpdf.studio.pdf.PdfRenderEngine
import com.prismpdf.studio.pdf.PdfSearchEngine
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile

/**
 * Exhaustive on-device Android instrumented test suite exercising all 43 tools'
 * underlying engines, PdfRenderer, PdfSearchEngine, ML Kit OCR, WebView HTML->PDF,
 * OfficeWriters, EditJournal, AppPreferencesStore, FileHelpers, and AppUpdater.
 * Runs in the isolated `com.prismpdf.studio.debug` package so user data is untouched.
 */
@RunWith(AndroidJUnit4::class)
class FullAuditInstrumentedTest {
    private lateinit var ctx: Context
    private lateinit var workDir: File

    @Before
    fun setUp() {
        ctx = InstrumentationRegistry.getInstrumentation().targetContext
        PDFBoxResourceLoader.init(ctx)
        workDir = File(ctx.cacheDir, "audit_suite_${System.nanoTime()}").apply { mkdirs() }
    }

    private fun makeTextPdf(
        name: String,
        pages: List<String>,
        cropBox: PDRectangle? = null,
        includeImages: Boolean = false,
        includeLink: Boolean = false
    ): File {
        val out = File(workDir, name)
        PDDocument().use { doc ->
            pages.forEachIndexed { idx, body ->
                val page = PDPage(PDRectangle.LETTER)
                if (cropBox != null) page.cropBox = cropBox
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    if (idx == 0) {
                        // Dark navy banner with white bold text (tests contrast/color detection)
                        cs.setNonStrokingColor(0.05f, 0.19f, 0.42f)
                        cs.addRect(48f, 700f, 516f, 28f)
                        cs.fill()
                        cs.beginText()
                        cs.setNonStrokingColor(1f, 1f, 1f)
                        cs.setFont(PDType1Font.HELVETICA_BOLD, 12f)
                        cs.newLineAtOffset(58f, 710f)
                        cs.showText("Section Header White Text")
                        cs.endText()
                    }
                    cs.setNonStrokingColor(0.08f, 0.08f, 0.08f)
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 11f)
                    cs.setLeading(16f)
                    cs.newLineAtOffset(52f, 665f)
                    body.lines().forEach { line ->
                        cs.showText(PdfBoxEngine.sanitizeWinAnsi(line))
                        cs.newLine()
                    }
                    cs.endText()
                    if (includeImages) {
                        val bmp = createBitmap(240, 120, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(Color.rgb(220, 60 + idx * 10, 80))
                        val img = JPEGFactory.createFromImage(doc, bmp, 0.85f)
                        cs.drawImage(img, 52f, 400f, 240f, 120f)
                        bmp.recycle()
                    }
                }
                if (includeLink && idx == 0) {
                    val link = PDAnnotationLink().apply {
                        rectangle = PDRectangle(52f, 650f, 120f, 18f)
                        action = PDActionURI().apply { uri = "https://example.com" }
                    }
                    page.annotations.add(link)
                }
            }
            doc.save(out)
        }
        return out
    }

    private fun makeScannedImagePdf(name: String, textLines: List<String>): File {
        val bmp = createBitmap(1240, 1754, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 46f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        var y = 180f
        textLines.forEach {
            canvas.drawText(it, 90f, y, paint)
            y += 78f
            paint.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            paint.textSize = 36f
        }
        val out = File(workDir, name)
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            val img = JPEGFactory.createFromImage(doc, bmp, 0.9f)
            PDPageContentStream(doc, page).use { cs ->
                cs.drawImage(img, 0f, 0f, PDRectangle.A4.width, PDRectangle.A4.height)
            }
            doc.save(out)
        }
        bmp.recycle()
        return out
    }

    private fun assertValidPdf(file: File, expectedPages: Int? = null) {
        runBlocking {
            assertTrue("Missing or empty PDF: ${file.name}", file.exists() && file.length() > 0L)
            PdfRenderEngine(file, lowMemoryMode = true).use { eng ->
                val count = eng.open().getOrThrow()
                if (expectedPages != null) {
                    assertEquals("Unexpected page count in ${file.name}", expectedPages, count)
                } else {
                    assertTrue("PDF has 0 pages: ${file.name}", count > 0)
                }
                val bmp = eng.renderPage(0, targetWidthPx = 420)
                assertNotNull("Failed rendering page 0 of ${file.name}", bmp)
            }
        }
    }

    @Test
    fun t01_catalogCountAndBlankRender() = runBlocking {
        assertEquals(43, ToolCatalog.TOOLS.size)
        val blank = PdfBoxEngine.createBlankPdf(File(workDir, "blank.pdf"))
        assertValidPdf(blank, expectedPages = 1)
        PdfRenderEngine(blank, lowMemoryMode = false).use { eng ->
            assertEquals(1, eng.open().getOrThrow())
            val tile = eng.renderTile(
                pageIndex = 0,
                normalizedRectLeft = 0.1f,
                normalizedRectTop = 0.1f,
                normalizedRectRight = 0.6f,
                normalizedRectBottom = 0.6f,
                outWidthPx = 300
            )
            assertNotNull(tile)
            eng.prefetch(0, 480)
            val thumb = eng.renderPage(0, 180, isThumbnail = true)
            assertNotNull(thumb)
            assertEquals(Bitmap.Config.RGB_565, thumb!!.config)
        }
    }

    @Test
    fun t02_mergeAndAlternateMix() = runBlocking {
        val a = makeTextPdf("a.pdf", listOf("Doc A page 1", "Doc A page 2", "Doc A page 3"))
        val b = makeTextPdf("b.pdf", listOf("Doc B page 1", "Doc B page 2"))
        val merged = PdfBoxEngine.mergeFiles(listOf(a, b), File(workDir, "merged.pdf"), padEvenForDuplex = false)
        assertValidPdf(merged, 5)
        val mergedDuplex = PdfBoxEngine.mergeFiles(listOf(a, b), File(workDir, "merged_duplex.pdf"), padEvenForDuplex = true)
        assertValidPdf(mergedDuplex, 6) // A (3p) padded to 4p + B (2p) = 6p
        val mixed = PdfBoxEngine.alternateMix(listOf(a, b), File(workDir, "mixed.pdf"), reverseSecond = true)
        assertValidPdf(mixed, 5)
    }

    @Test
    fun t03_organizeDeleteExtract() = runBlocking {
        val src = makeTextPdf("five.pdf", (1..5).map { "PageMarker$it" })
        val organized = PdfBoxEngine.organizePages(src, listOf(4, 0, 2), mapOf(0 to 90), File(workDir, "org.pdf"))
        assertValidPdf(organized, 3)
        val orgText = PdfBoxEngine.extractPagesText(organized)
        assertTrue("orgText[0]='${orgText[0]}'", orgText[0].contains("PageMarker5"))
        // Note: pdfbox-android PDFTextStripper splits 90-degree rotated text across newlines
        // by visual Y axis; verify content and actual page rotation independently.
        assertTrue("orgText[1]='${orgText[1]}'", orgText[1].replace(Regex("\\s+"), "").contains("PageMarker1"))
        assertTrue("orgText[2]='${orgText[2]}'", orgText[2].contains("PageMarker3"))
        PDDocument.load(organized).use { d ->
            assertEquals(0, d.getPage(0).rotation)
            assertEquals(90, d.getPage(1).rotation)
            assertEquals(0, d.getPage(2).rotation)
        }
        val deleted = PdfBoxEngine.deletePages(src, setOf(1, 3), File(workDir, "del.pdf"))
        assertValidPdf(deleted, 3)
        val extracted = PdfBoxEngine.extractPages(src, listOf(1, 3), File(workDir, "ext.pdf"))
        assertValidPdf(extracted, 2)
    }

    @Test
    fun t04_splitAllFiveModes() = runBlocking {
        val src = makeTextPdf("split_src.pdf", (1..6).map { "Chapter_${(it + 1) / 2}\nBody line $it" })
        val every2 = PdfBoxEngine.splitEveryN(src, 2, File(workDir, "sp_n"))
        assertEquals(3, every2.size)
        every2.forEach { assertValidPdf(it, 2) }

        val bookmarked = PdfBoxEngine.writeBookmarks(
            src,
            listOf(BookmarkItem("Ch 1", 0), BookmarkItem("Ch 2", 3)),
            File(workDir, "sp_bm_src.pdf")
        )
        val byBm = PdfBoxEngine.splitByBookmarks(bookmarked, File(workDir, "sp_bm"))
        assertEquals(2, byBm.size)
        assertValidPdf(byBm[0], 3)
        assertValidPdf(byBm[1], 3)

        val halfV = PdfBoxEngine.splitInHalf(src, File(workDir, "half_v.pdf"), horizontal = false, rtl = false)
        assertValidPdf(halfV, 12)
        val halfH = PdfBoxEngine.splitInHalf(src, File(workDir, "half_h.pdf"), horizontal = true, rtl = true)
        assertValidPdf(halfH, 12)

        val imgSrc = makeTextPdf("big_split.pdf", (1..4).map { "ImgPage $it" }, includeImages = true)
        val bySize = PdfBoxEngine.splitBySize(imgSrc, maxBytes = 12_000L, outDir = File(workDir, "sp_size"))
        assertTrue("splitBySize produced no parts", bySize.isNotEmpty())
        bySize.forEach { assertValidPdf(it) }

        val byText = PdfBoxEngine.splitByText(src, "Chapter_\\d+", File(workDir, "sp_text"))
        assertTrue("splitByText expected >=2 parts, got ${byText.size}", byText.size >= 2)
        byText.forEach { assertValidPdf(it) }
    }

    @Test
    fun t05_compressGrayscaleDeskew() = runBlocking {
        val src = makeTextPdf("img_src.pdf", listOf("Compress me", "Page 2"), includeImages = true)
        val cmp = PdfBoxEngine.compressOrGrayscale(src, File(workDir, "cmp.pdf"), quality = 55, dpi = 100, grayscale = false)
        assertValidPdf(cmp, 2)
        val gray = PdfBoxEngine.compressOrGrayscale(src, File(workDir, "gray.pdf"), quality = 70, dpi = 120, grayscale = true)
        assertValidPdf(gray, 2)
        val deskew = PdfBoxEngine.deskewPdf(src, File(workDir, "deskew.pdf"), angleDeg = 1.5f)
        assertValidPdf(deskew, 2)
    }

    @Test
    fun t06_encryptAndUnlock() = runBlocking {
        val src = makeTextPdf("sec.pdf", listOf("Confidential line"))
        val enc = PdfBoxEngine.encryptPdf(src, File(workDir, "enc.pdf"), "pass123", "owner456", allowPrint = true, allowCopy = false)
        assertTrue(PdfBoxEngine.isPasswordProtected(enc))
        assertFalse(PdfBoxEngine.isPasswordProtected(src))
        val wrongFailed = runCatching { PdfBoxEngine.unlockPdf(enc, File(workDir, "bad.pdf"), "wrong") }.isFailure
        assertTrue("Wrong password must fail unlock", wrongFailed)
        val unlocked = PdfBoxEngine.unlockPdf(enc, File(workDir, "unl.pdf"), "pass123")
        assertFalse(PdfBoxEngine.isPasswordProtected(unlocked))
        assertValidPdf(unlocked, 1)
    }

    @Test
    fun t07_watermarkFormFlattenRemoveAnnotations() = runBlocking {
        val src = makeTextPdf("wm_src.pdf", listOf("Form & Link Test"), includeLink = true)
        val wm = PdfBoxEngine.watermarkPdf(src, File(workDir, "wm.pdf"), "DRAFT COPY", opacity = 0.35f)
        assertValidPdf(wm, 1)

        val withForm = PdfBoxEngine.addFormField(
            src,
            FormFieldSpec(pageIndex = 0, name = "FullName", left = 0.1f, top = 0.3f, width = 0.5f, height = 0.06f),
            File(workDir, "form.pdf")
        )
        assertValidPdf(withForm, 1)
        val flattened = PdfBoxEngine.flattenPdf(withForm, File(workDir, "flat.pdf"))
        assertValidPdf(flattened, 1)
        PDDocument.load(flattened).use { doc ->
            // Non-widget link annotation must be preserved after flatten
            assertTrue("Expected link annotation preserved", doc.getPage(0).annotations.any { it is PDAnnotationLink })
        }
        val noAnnots = PdfBoxEngine.removeAnnotations(flattened, File(workDir, "clean.pdf"))
        assertValidPdf(noAnnots, 1)
        PDDocument.load(noAnnots).use { doc ->
            assertEquals(0, doc.getPage(0).annotations.size)
        }
    }

    @Test
    fun t08_rotateCropResizeFlip() = runBlocking {
        val src = makeTextPdf("geom.pdf", listOf("Page 1", "Page 2", "Page 3"))
        val rotOdd = PdfBoxEngine.rotatePages(src, 90, "odd", emptySet(), File(workDir, "rot.pdf"))
        assertValidPdf(rotOdd, 3)
        PDDocument.load(rotOdd).use { doc ->
            assertEquals(90, doc.getPage(0).rotation)
            assertEquals(0, doc.getPage(1).rotation)
            assertEquals(90, doc.getPage(2).rotation)
        }
        val cropped = PdfBoxEngine.cropPdf(src, 36f, File(workDir, "crop.pdf"))
        assertValidPdf(cropped, 3)
        val resizedA4 = PdfBoxEngine.resizePdf(src, "A4", 12f, File(workDir, "a4.pdf"))
        assertValidPdf(resizedA4, 3)
        val resizedLetter = PdfBoxEngine.resizePdf(src, "Letter", 0f, File(workDir, "letter.pdf"))
        assertValidPdf(resizedLetter, 3)
        val flipped = PdfBoxEngine.flipPdf(src, horizontal = true, vertical = false, File(workDir, "flip.pdf"))
        assertValidPdf(flipped, 3)
    }

    @Test
    fun t09_headerFooterBatesPageNumbersNUp() = runBlocking {
        val src = makeTextPdf("hf_src.pdf", (1..4).map { "Body $it" })
        val hf = PdfBoxEngine.stampHeaderFooterOrNumbers(
            src,
            File(workDir, "hf.pdf"),
            headerText = "PrismPDF Audit",
            footerText = "Page {page} of {total}",
            batesPrefix = "BAT-",
            startNumber = 10,
            skipFirst = true
        )
        assertValidPdf(hf, 4)
        val nUp2 = PdfBoxEngine.nUpImpose(src, 2, File(workDir, "nup2.pdf"))
        assertValidPdf(nUp2, 2)
        val nUp4 = PdfBoxEngine.nUpImpose(src, 4, File(workDir, "nup4.pdf"))
        assertValidPdf(nUp4, 1)
    }

    @Test
    fun t10_metadataBookmarksRepairRename() = runBlocking {
        val src = makeTextPdf("meta_src.pdf", listOf("Invoice_2027_009\nDetails here", "Second page"))
        val metaOut = PdfBoxEngine.writeMetadata(
            src,
            PdfMetadataInfo(title = "Audit Title", author = "QA Bot", subject = "Testing", keywords = "k1,k2"),
            File(workDir, "meta.pdf")
        )
        val read = PdfBoxEngine.readMetadata(metaOut)
        assertEquals("Audit Title", read.title)
        assertEquals("QA Bot", read.author)

        val bmOut = PdfBoxEngine.writeBookmarks(src, listOf(BookmarkItem("Intro", 0), BookmarkItem("Page Two", 1)), File(workDir, "bm.pdf"))
        val bms = PdfSearchEngine.readBookmarks(bmOut)
        assertEquals(2, bms.size)
        assertEquals("Intro", bms[0].title)

        val repaired = PdfBoxEngine.repairPdf(src, File(workDir, "repaired.pdf"))
        assertValidPdf(repaired, 2)

        val renamed = PdfBoxEngine.renameFromFirstLine(src, File(workDir, "renamed_dir"), prefix = "doc_")
        assertTrue("Expected sanitized renamed PDF: ${renamed.name}", renamed.exists() && renamed.name.startsWith("doc_") && renamed.extension == "pdf")
        assertValidPdf(renamed, 2)
    }

    @Test
    fun t11_imagesToPdfPdfToImagesAndExtract() = runBlocking {
        val jpg = File(workDir, "large.jpg")
        val png = File(workDir, "sample.png")
        createBitmap(3200, 2400, Bitmap.Config.ARGB_8888).also { bmp ->
            Canvas(bmp).drawColor(Color.rgb(30, 120, 210))
            FileOutputStream(jpg).use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            bmp.recycle()
        }
        createBitmap(800, 600, Bitmap.Config.ARGB_8888).also { bmp ->
            Canvas(bmp).drawColor(Color.rgb(40, 190, 100))
            FileOutputStream(png).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
        }
        val imgPdf = PdfBoxEngine.imagesToPdf(listOf(jpg, png), File(workDir, "from_imgs.pdf"))
        assertValidPdf(imgPdf, 2)

        val jpgOut = PdfBoxEngine.pdfToImages(imgPdf, File(workDir, "to_jpg"), format = "jpg", dpi = 96)
        assertEquals(2, jpgOut.size)
        val pngOut = PdfBoxEngine.pdfToImages(imgPdf, File(workDir, "to_png"), format = "png", dpi = 96)
        assertEquals(2, pngOut.size)
        val webpOut = PdfBoxEngine.pdfToImages(imgPdf, File(workDir, "to_webp"), format = "webp", dpi = 96)
        assertEquals(2, webpOut.size)

        val extracted = PdfBoxEngine.extractEmbeddedImages(imgPdf, File(workDir, "emb"))
        assertTrue("Expected >=2 embedded images, got ${extracted.size}", extracted.size >= 2)

        val blank = PdfBoxEngine.createBlankPdf(File(workDir, "empty_for_emb.pdf"))
        val none = PdfBoxEngine.extractEmbeddedImages(blank, File(workDir, "emb_empty"))
        assertEquals(0, none.size)
    }

    @Test
    fun t12_officeConversionsAndRoundTrip() = runBlocking {
        val longLines = (1..40).map { "Line $it | Qty=$it | Total=${it * 10}.00" }.joinToString("\n")
        val src = makeTextPdf("office_src.pdf", listOf("Quarterly Summary\n$longLines"))

        val txt = PdfBoxEngine.pdfToTextFile(src, File(workDir, "out.txt"))
        assertTrue(txt.readText().contains("Line 40"))

        val docx = PdfBoxEngine.pdfToDocx(src, File(workDir, "out.docx"))
        ZipFile(docx).use { z -> assertTrue(z.getEntry("word/document.xml") != null) }

        val xlsx = PdfBoxEngine.pdfToExcelOrCsv(src, File(workDir, "out.xlsx"), asCsv = false)
        ZipFile(xlsx).use { z -> assertTrue(z.getEntry("xl/worksheets/sheet1.xml") != null) }

        val csv = PdfBoxEngine.pdfToExcelOrCsv(src, File(workDir, "out.csv"), asCsv = true)
        assertTrue(csv.readText().contains("Line 40"))

        val pptx = PdfBoxEngine.pdfToPptx(src, File(workDir, "out.pptx"))
        ZipFile(pptx).use { z ->
            val xml = z.getInputStream(z.getEntry("ppt/slides/slide1.xml")).bufferedReader().readText()
            assertTrue("PPTX must retain line 40 without 24-line truncation", xml.contains("Line 40"))
        }

        val backFromDocx = PdfBoxEngine.wordOrTextToPdf(docx, File(workDir, "roundtrip.pdf"))
        assertValidPdf(backFromDocx, 1)
        val backFromTxt = PdfBoxEngine.wordOrTextToPdf(txt, File(workDir, "from_txt.pdf"))
        assertValidPdf(backFromTxt, 1)

        val badDocx = File(workDir, "corrupt.docx").apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5)) }
        val badMsg = OfficeWriters.extractTextFromDocxOrTxt(badDocx).joinToString(" ")
        assertTrue("Invalid .docx must return readable error message, got '$badMsg'", badMsg.lowercase().contains("unable") || badMsg.lowercase().contains("invalid"))
    }

    @Test
    fun t13_htmlToPdfOffline() = runBlocking {
        val out = File(workDir, "from_html.pdf")
        val res = HtmlToPdfExporter.renderHtmlToPdf(
            ctx,
            "<html><body style='font-family:sans-serif;padding:24px'><h1>PrismPDF HTML Test</h1><p>Offline WebView render verified.</p><script>window.x=1;</script></body></html>",
            out
        )
        assertTrue("HTML to PDF failed: ${res.exceptionOrNull()}", res.isSuccess)
        PdfRenderEngine(out, lowMemoryMode = false).use { eng ->
            val count = eng.open().getOrThrow()
            assertTrue("Expected >=1 page", count >= 1)
            val bmp = eng.renderPage(0, targetWidthPx = 420)
            assertNotNull(bmp)
            var whitePx = 0
            var darkPx = 0
            val total = bmp!!.width * bmp.height
            for (y in 0 until bmp.height step 2) {
                for (x in 0 until bmp.width step 2) {
                    val c = bmp.getPixel(x, y)
                    val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
                    if (r > 235 && g > 235 && b > 235) whitePx++
                    else if (r < 80 && g < 80 && b < 80) darkPx++
                }
            }
            val sampled = (total / 4).coerceAtLeast(1)
            assertTrue("HTML PDF page must have white background (whitePx=$whitePx/$sampled, darkPx=$darkPx)", whitePx > sampled / 2)
            assertTrue("HTML PDF page must render visible dark text (whitePx=$whitePx, darkPx=$darkPx)", darkPx > 40)
        }
    }

    @Test
    fun t14_mlKitOcrScannedPdf() = runBlocking {
        val scan = makeScannedImagePdf(
            "scan_receipt.pdf",
            listOf("PRISMPDF RECEIPT 2027", "Invoice Number: INV-9942", "Total Due: USD 149.99")
        )
        val outPdf = File(workDir, "ocr_out.pdf")
        val outTxt = File(workDir, "ocr_out.txt")
        val ocr = MlKitOcrEngine.runOcrOnPdfOrImages(listOf(scan), outPdf, outTxt)
        assertValidPdf(ocr.searchablePdf, 1)
        assertTrue("OCR text file should be non-empty", ocr.textFile.exists() && ocr.recognizedChars > 10)
        val lowered = ocr.textFile.readText().lowercase()
        assertTrue("OCR missed expected keyword in '$lowered'", lowered.contains("receipt") || lowered.contains("invoice") || lowered.contains("149"))
    }

    @Test
    fun t15_applyEditsAllOpsOnNonZeroCropBox() = runBlocking {
        val cropBox = PDRectangle(36f, 48f, 540f, 696f)
        val src = makeTextPdf("cropbox.pdf", listOf("Editable Target Line"), cropBox = cropBox)
        val ops = listOf(
            PdfEditOp(id = "1", pageIndex = 0, kind = EditOpKind.HIGHLIGHT, left = 0.1f, top = 0.2f, right = 0.4f, bottom = 0.24f, colorHex = 0xFFFFEB3BL),
            PdfEditOp(id = "2", pageIndex = 0, kind = EditOpKind.UNDERLINE, left = 0.1f, top = 0.26f, right = 0.4f, bottom = 0.27f, colorHex = 0xFF0A66D6L),
            PdfEditOp(id = "3", pageIndex = 0, kind = EditOpKind.STRIKEOUT, left = 0.1f, top = 0.30f, right = 0.4f, bottom = 0.31f, colorHex = 0xFFD93025L),
            PdfEditOp(id = "4", pageIndex = 0, kind = EditOpKind.RECT, left = 0.1f, top = 0.35f, right = 0.4f, bottom = 0.43f, colorHex = 0xFF1E8E3EL),
            PdfEditOp(id = "5", pageIndex = 0, kind = EditOpKind.ELLIPSE, left = 0.5f, top = 0.35f, right = 0.75f, bottom = 0.43f, colorHex = 0xFF8E24AAL),
            PdfEditOp(id = "6", pageIndex = 0, kind = EditOpKind.ARROW, left = 0.1f, top = 0.5f, right = 0.5f, bottom = 0.54f, colorHex = 0xFF0A66D6L),
            PdfEditOp(id = "7", pageIndex = 0, kind = EditOpKind.WHITEOUT, left = 0.1f, top = 0.56f, right = 0.4f, bottom = 0.59f, colorHex = 0xFFFFFFFFL),
            PdfEditOp(id = "8", pageIndex = 0, kind = EditOpKind.TEXT_ADD, left = 0.12f, top = 0.58f, right = 0.52f, bottom = 0.63f, text = "Added Stamp Text", fontSizeSp = 12f, colorHex = 0xFF000000L),
            PdfEditOp(id = "9", pageIndex = 0, kind = EditOpKind.STAMP, left = 0.6f, top = 0.58f, right = 0.85f, bottom = 0.64f, text = "APPROVED", colorHex = 0xFF1E8E3EL),
            PdfEditOp(id = "10", pageIndex = 0, kind = EditOpKind.NOTE, left = 0.8f, top = 0.2f, right = 0.85f, bottom = 0.25f, text = "Audit note", colorHex = 0xFFF9AB00L),
            PdfEditOp(
                id = "11", pageIndex = 0, kind = EditOpKind.INK, left = 0.1f, top = 0.7f, right = 0.4f, bottom = 0.8f, colorHex = 0xFF0A66D6L,
                points = listOf(PointNorm(0.1f, 0.7f), PointNorm(0.25f, 0.74f), PointNorm(0.35f, 0.72f))
            ),
            PdfEditOp(
                id = "12", pageIndex = 0, kind = EditOpKind.SIGNATURE, left = 0.5f, top = 0.7f, right = 0.85f, bottom = 0.8f, colorHex = 0xFF111827L,
                strokes = listOf(
                    listOf(PointNorm(0.5f, 0.74f), PointNorm(0.6f, 0.72f)),
                    listOf(PointNorm(0.72f, 0.74f), PointNorm(0.84f, 0.71f))
                )
            )
        )
        val edited = PdfBoxEngine.applyEdits(src, File(workDir, "edited_crop.pdf"), ops)
        assertValidPdf(edited, 1)
        val text = PdfBoxEngine.extractPagesText(edited).first()
        assertTrue(text.contains("Added Stamp Text"))
    }

    @Test
    fun t16_searchAndTextBlockDetection() = runBlocking {
        val multi = makeTextPdf("search50.pdf", (1..50).map { "Page $it marker PrismAuditMarker$it" })
        val matches = PdfSearchEngine.search(multi, "PrismAuditMarker42")
        assertEquals(1, matches.size)
        assertEquals(41, matches[0].pageIndex)

        PdfSearchEngine.clearTextBlockCache()
        val blocks = PdfSearchEngine.detectTextBlocks(multi, 0)
        assertTrue("Expected detected blocks on page 0", blocks.isNotEmpty())
        val banner = blocks.firstOrNull { it.text.contains("Section Header") }
        assertNotNull("Banner white text must be detected", banner)
        assertTrue("Banner text should be bold", banner!!.bold)
        assertEquals("White banner text color must resolve near 0xFFFFFF", 0xFFFFFFFFL, banner.colorHex)

        val scan = makeScannedImagePdf("scan_empty_text.pdf", listOf("Image Only"))
        val scanBlocks = PdfSearchEngine.detectTextBlocks(scan, 0)
        assertEquals(0, scanBlocks.size)
    }

    @Test
    fun t17_corruptedFileAndFdLeakSafety() = runBlocking {
        val corrupt = File(workDir, "corrupt.pdf").apply { writeText("%PDF-1.7\n1 0 obj << /Broken") }
        repeat(20) {
            PdfRenderEngine(corrupt, lowMemoryMode = true).use { eng ->
                assertTrue("Corrupt PDF must fail open()", eng.open().isFailure)
            }
        }
        val empty = File(workDir, "zero.pdf").apply { writeBytes(ByteArray(0)) }
        val copyFailed = runCatching {
            FileHelpers.copyUriToCache(ctx, Uri.fromFile(empty), subdir = "audit_empty")
        }.isFailure
        assertTrue("Empty file must be rejected by copyUriToCache", copyFailed)
    }

    @Test
    fun t18_storeAndJournalConcurrency() = runBlocking {
        val store = AppPreferencesStore(ctx)
        coroutineScope {
            (1..12).map { i ->
                async {
                    store.recordRecent(
                        RecentFileEntry(
                            uriString = "content://audit/$i",
                            cachedPath = File(workDir, "f$i.pdf").absolutePath,
                            name = "f$i.pdf",
                            sizeBytes = i * 100L,
                            pageCount = i
                        )
                    )
                }
            }.awaitAll()
        }
        val names = store.state.value.recents.map { it.name }.toSet()
        assertTrue("All concurrent recents should persist cleanly", (1..12).all { "f$it.pdf" in names })

        val journal = EditJournal(File(workDir, "journals"))
        val op = PdfEditOp(id = "j1", pageIndex = 0, kind = EditOpKind.TEXT_ADD, left = 0.1f, top = 0.1f, right = 0.4f, bottom = 0.15f, text = "Crash safe")
        val now = System.currentTimeMillis()
        journal.write(DocumentJournal(docKey = "doc_key", displayName = "test.pdf", sourceUri = "", updatedAtMs = now, ops = listOf(op)))
        journal.write(DocumentJournal(docKey = "doc_key", displayName = "test.pdf", sourceUri = "", updatedAtMs = now + 1, ops = listOf(op, op.copy(id = "j2"))))
        assertEquals(2, journal.read("doc_key")?.ops?.size)
        journal.clear("doc_key")
        assertEquals(0, journal.listPending().size)
    }

    @Test
    fun t19_appUpdaterSecurity() = runBlocking {
        assertTrue(AppUpdater.isValidRepo("Mansoor9635/prism-pdf-studio"))
        assertFalse(AppUpdater.isValidRepo("bad repo/../hack"))
        assertTrue(AppUpdater.compareVersions("v1.6.1", "1.6.0") > 0)
        assertEquals(0, AppUpdater.compareVersions("1.6.0", "v1.6.0"))
        val httpBlocked = AppUpdater.downloadAndInstallApk(
            ctx,
            "http://example.com/app.apk",
            "app.apk",
            onProgress = {}
        )
        assertTrue("HTTP APK URL must be blocked", httpBlocked.isFailure)
    }
}
