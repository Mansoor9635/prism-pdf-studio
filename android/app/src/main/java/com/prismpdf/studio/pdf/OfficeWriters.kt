package com.prismpdf.studio.pdf

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Ultra-lightweight pure-Kotlin OOXML / CSV / TXT writers and DOCX text extractor.
 * Avoids pulling 18+ MB of Apache POI into the Android APK while keeping real
 * Word (.docx), Excel (.xlsx), PowerPoint (.pptx), CSV, and TXT compatibility offline.
 */
object OfficeWriters {

    private fun xmlEscape(text: String): String = buildString(text.length + 16) {
        text.forEach { c ->
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                '\t', '\n', '\r' -> append(c)
                else -> if (c.code in 0x20..0xD7FF || c.code in 0xE000..0xFFFD) append(c)
            }
        }
    }

    private fun ZipOutputStream.putXml(path: String, content: String) {
        putNextEntry(ZipEntry(path))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    fun writeDocxFromPages(pageTexts: List<String>, outFile: File): File {
        outFile.parentFile?.mkdirs()
        ZipOutputStream(FileOutputStream(outFile)).use { zos ->
            zos.putXml(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
</Types>"""
            )
            zos.putXml(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""
            )
            val bodyXml = buildString {
                pageTexts.forEachIndexed { idx, pageText ->
                    val lines = pageText.lines()
                    if (lines.isEmpty()) {
                        append("<w:p><w:r><w:t></w:t></w:r></w:p>")
                    } else {
                        lines.forEach { line ->
                            append("<w:p><w:r><w:t xml:space=\"preserve\">")
                            append(xmlEscape(line))
                            append("</w:t></w:r></w:p>")
                        }
                    }
                    if (idx < pageTexts.lastIndex) {
                        append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
                    }
                }
            }
            zos.putXml(
                "word/document.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>$bodyXml<w:sectPr/></w:body>
</w:document>"""
            )
        }
        return outFile
    }

    fun writeXlsxFromRows(rows: List<List<String>>, outFile: File): File {
        outFile.parentFile?.mkdirs()
        ZipOutputStream(FileOutputStream(outFile)).use { zos ->
            zos.putXml(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>"""
            )
            zos.putXml(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""
            )
            zos.putXml(
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets><sheet name="Extracted" sheetId="1" r:id="rId1"/></sheets>
</workbook>"""
            )
            zos.putXml(
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
</Relationships>"""
            )
            val sheetRows = buildString {
                rows.forEachIndexed { rIdx, row ->
                    val rNum = rIdx + 1
                    append("<row r=\"$rNum\">")
                    row.forEachIndexed { cIdx, cell ->
                        val col = columnLetter(cIdx)
                        append("<c r=\"$col$rNum\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
                        append(xmlEscape(cell))
                        append("</t></is></c>")
                    }
                    append("</row>")
                }
            }
            zos.putXml(
                "xl/worksheets/sheet1.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <sheetData>$sheetRows</sheetData>
</worksheet>"""
            )
        }
        return outFile
    }

    fun writeCsvFromRows(rows: List<List<String>>, outFile: File): File {
        outFile.parentFile?.mkdirs()
        val content = rows.joinToString("\n") { row ->
            row.joinToString(",") { cell ->
                val escaped = cell.replace("\"", "\"\"")
                if (escaped.contains(',') || escaped.contains('"') || escaped.contains('\n')) "\"$escaped\"" else escaped
            }
        }
        outFile.writeText(content, Charsets.UTF_8)
        return outFile
    }

    fun writePptxFromSlides(slideTexts: List<String>, outFile: File): File {
        outFile.parentFile?.mkdirs()
        val slides = slideTexts.ifEmpty { listOf("Empty Presentation") }
        ZipOutputStream(FileOutputStream(outFile)).use { zos ->
            val slideOverrides = slides.indices.joinToString("") { idx ->
                "<Override PartName=\"/ppt/slides/slide${idx + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>"
            }
            zos.putXml(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>
  $slideOverrides
</Types>"""
            )
            zos.putXml(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
</Relationships>"""
            )
            val sldIdLst = slides.indices.joinToString("") { idx ->
                "<p:sldId id=\"${256 + idx}\" r:id=\"rId${idx + 1}\"/>"
            }
            zos.putXml(
                "ppt/presentation.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <p:sldIdLst>$sldIdLst</p:sldIdLst>
  <p:sldSz cx="12192000" cy="6858000"/>
</p:presentation>"""
            )
            val presRels = slides.indices.joinToString("") { idx ->
                "<Relationship Id=\"rId${idx + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide\" Target=\"slides/slide${idx + 1}.xml\"/>"
            }
            zos.putXml(
                "ppt/_rels/presentation.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">$presRels</Relationships>"""
            )
            slides.forEachIndexed { idx, txt ->
                val paragraphs = txt.lines().joinToString("") { line ->
                    "<a:p><a:r><a:rPr sz=\"1800\"/><a:t>${xmlEscape(line)}</a:t></a:r></a:p>"
                }.ifBlank { "<a:p><a:r><a:t>Page ${idx + 1}</a:t></a:r></a:p>" }
                zos.putXml(
                    "ppt/slides/slide${idx + 1}.xml",
                    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
  <p:cSld>
    <p:spTree>
      <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
      <p:grpSpPr/>
      <p:sp>
        <p:nvSpPr><p:cNvPr id="2" name="Content"/><p:cNvSpPr txBox="1"/><p:nvPr/></p:nvSpPr>
        <p:spPr><a:xfrm><a:off x="457200" y="457200"/><a:ext cx="11277600" cy="5943600"/></a:xfrm><a:prstGeom prst="rect"/></p:spPr>
        <p:txBody><a:bodyPr wrap="square"/><a:lstStyle/>$paragraphs</p:txBody>
      </p:sp>
    </p:spTree>
  </p:cSld>
</p:sld>"""
                )
            }
        }
        return outFile
    }

    private const val MAX_DOCX_XML_BYTES = 8 * 1024 * 1024

    /** Extracts clean plain text paragraphs from a `.docx` or plain text file for offline Word->PDF (ZIP-bomb safe). */
    fun extractTextFromDocxOrTxt(file: File): List<String> {
        if (file.extension.lowercase() in listOf("txt", "md", "rtf", "csv")) {
            val bytes = file.inputStream().use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                var total = 0
                while (total < MAX_DOCX_XML_BYTES) {
                    val n = input.read(buf, 0, minOf(buf.size, MAX_DOCX_XML_BYTES - total))
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    total += n
                }
                out.toByteArray()
            }
            return String(bytes, Charsets.UTF_8).lines()
        }
        return runCatching {
            ZipFile(file).use { zip ->
                val entry = zip.getEntry("word/document.xml")
                    ?: return@use listOf("Invalid .docx file: missing word/document.xml.")
                val xmlBytes = zip.getInputStream(entry).use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > MAX_DOCX_XML_BYTES) error("Document XML exceeds 8 MB safety limit.")
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                }
                val xml = String(xmlBytes, Charsets.UTF_8)
                xml.replace(Regex("</w:p>"), "\n")
                    .replace(Regex("<w:tab/>"), "    ")
                    .replace(Regex("<[^>]+>"), "")
                    .replace("&amp;", "&")
                    .replace("&lt;", "<")
                    .replace("&gt;", ">")
                    .replace("&quot;", "\"")
                    .replace("&apos;", "'")
                    .lines()
            }
        }.getOrElse {
            listOf("Unable to parse ${file.name}. Ensure the file is a valid .docx or .txt document.")
        }
    }

    private fun columnLetter(index: Int): String {
        var i = index
        val sb = StringBuilder()
        while (i >= 0) {
            sb.insert(0, ('A'.code + (i % 26)).toChar())
            i = (i / 26) - 1
        }
        return sb.toString()
    }
}
