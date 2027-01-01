package com.prismpdf.studio.ui.tools

import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.prismpdf.studio.PrismPdfApp
import com.prismpdf.studio.core.glass.PrismCard
import com.prismpdf.studio.core.glass.PrismPrimaryButton
import com.prismpdf.studio.ui.components.PrismFilterChip
import com.prismpdf.studio.ui.components.PrismIconButton
import com.prismpdf.studio.ui.components.WorkspaceHeader
import com.prismpdf.studio.ui.components.WorkspaceStatusBanner
import com.prismpdf.studio.ui.components.prismCheckboxColors
import com.prismpdf.studio.ui.components.prismSliderColors
import com.prismpdf.studio.ui.components.prismTextFieldColors
import com.prismpdf.studio.core.theme.PrismShapes
import com.prismpdf.studio.core.theme.PrismSpacing
import com.prismpdf.studio.core.theme.PrismTheme
import com.prismpdf.studio.core.util.FileHelpers
import com.prismpdf.studio.data.BookmarkItem
import com.prismpdf.studio.data.PdfToolSpec
import com.prismpdf.studio.data.ToolInputKind
import com.prismpdf.studio.pdf.FormFieldSpec
import com.prismpdf.studio.pdf.HtmlToPdfExporter
import com.prismpdf.studio.pdf.MlKitOcrEngine
import com.prismpdf.studio.pdf.PdfBoxEngine
import com.prismpdf.studio.pdf.PdfMetadataInfo
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Unified reusable workspace covering all standalone, visual, and batch PDF tools offline.
 * Runs heavy work off the UI thread with coroutine cancellation, Save As SAF, Share,
 * and one-tap "Open in Reader" chaining for PDF outputs.
 */
@Composable
fun ToolWorkspaceScreen(
    tool: PdfToolSpec,
    initialFiles: List<File> = emptyList(),
    onToolCompleted: (List<File>) -> Unit = {},
    onOpenInReader: (File, String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val colors = PrismTheme.colors
    val caps = PrismTheme.glass
    val scope = rememberCoroutineScope()
    var backProgress by remember { mutableFloatStateOf(0f) }

    val selectedFiles = remember { mutableStateListOf<File>().apply { addAll(initialFiles) } }
    val outputFiles = remember { mutableStateListOf<File>() }
    var isRunning by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var activeJob by remember { mutableStateOf<Job?>(null) }

    // Tool-specific options
    var pageRangeText by remember { mutableStateOf("1-2") }
    var splitEveryN by remember { mutableStateOf("2") }
    var splitMaxKb by remember { mutableStateOf("500") }
    var splitPattern by remember { mutableStateOf("Chapter|Invoice|Page") }
    var splitHorizontal by remember { mutableStateOf(false) }
    var splitRtl by remember { mutableStateOf(false) }
    var duplexPad by remember { mutableStateOf(false) }
    var reverseSecond by remember { mutableStateOf(true) }
    var quality by remember { mutableFloatStateOf(65f) }
    var dpi by remember { mutableFloatStateOf(110f) }
    var grayscale by remember { mutableStateOf(false) }
    var skewAngle by remember { mutableFloatStateOf(0f) }
    var password by remember { mutableStateOf("") }
    var allowPrint by remember { mutableStateOf(true) }
    var allowCopy by remember { mutableStateOf(false) }
    var watermarkText by remember { mutableStateOf("CONFIDENTIAL") }
    var watermarkOpacity by remember { mutableFloatStateOf(0.28f) }
    var headerText by remember { mutableStateOf("{file} • {date}") }
    var footerText by remember { mutableStateOf("Page {page} of {total}") }
    var batesPrefix by remember { mutableStateOf("DOC-") }
    var rotateDeg by remember { mutableIntStateOf(90) }
    var rotateScope by remember { mutableStateOf("all") }
    var cropMarginPt by remember { mutableFloatStateOf(24f) }
    var resizePreset by remember { mutableStateOf("A4") }
    var flipH by remember { mutableStateOf(true) }
    var flipV by remember { mutableStateOf(false) }
    var nUpCount by remember { mutableIntStateOf(4) }
    var imageFormat by remember { mutableStateOf("jpg") }
    var exportCsv by remember { mutableStateOf(false) }
    var htmlMarkup by remember {
        mutableStateOf("<html><body style='font-family:sans-serif;padding:24px'><h1>PrismPDF Document</h1><p>Rendered offline via Android WebView.</p></body></html>")
    }
    var bookmarkLines by remember { mutableStateOf("Cover:1\nSummary:2") }
    var metaTitle by remember { mutableStateOf("") }
    var metaAuthor by remember { mutableStateOf("") }
    var metaSubject by remember { mutableStateOf("") }
    var formFieldName by remember { mutableStateOf("FullName") }
    var formPageNum by remember { mutableStateOf("1") }
    var saveTargetFile by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(tool.id, selectedFiles.size) {
        if (tool.id == "edit-pdf-metadata" && selectedFiles.isNotEmpty()) {
            runCatching { PdfBoxEngine.readMetadata(selectedFiles.first()) }.onSuccess {
                metaTitle = it.title
                metaAuthor = it.author
                metaSubject = it.subject
            }
        }
    }

    val mimeTypes = when (tool.inputKind) {
        ToolInputKind.IMAGES -> arrayOf("image/*")
        ToolInputKind.PDF_OR_IMAGE -> arrayOf("application/pdf", "image/*")
        ToolInputKind.HTML -> arrayOf("text/html", "text/plain")
        ToolInputKind.WORD -> arrayOf(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "text/plain",
            "application/rtf"
        )
        else -> arrayOf("application/pdf")
    }

    val pickSingle = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { FileHelpers.copyUriToCache(context, uri, subdir = "docs") }
                    .onSuccess { file ->
                        selectedFiles.clear()
                        selectedFiles.add(file)
                    }
                    .onFailure { errorMessage = it.message }
            }
        }
    }

    val pickMultiple = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val failed = mutableListOf<String>()
                uris.forEach { uri ->
                    runCatching {
                        withContext(Dispatchers.IO) {
                            FileHelpers.copyUriToCache(context, uri, subdir = "docs")
                        }
                    }.onSuccess { selectedFiles.add(it) }
                        .onFailure { failed.add(it.message ?: "unreadable file") }
                }
                if (failed.isNotEmpty()) {
                    errorMessage = "Could not import ${failed.size} file(s): ${failed.first()}"
                }
            }
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { destUri ->
        val src = saveTargetFile ?: outputFiles.firstOrNull()
        if (destUri != null && src != null) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        FileHelpers.copyFileToUri(context, src, destUri)
                    }
                    statusMessage = "Saved ${FileHelpers.stripCacheHashPrefix(src.name)} to device."
                }.onFailure { errorMessage = it.message ?: "Failed to save file." }
            }
        }
    }

    PredictiveBackHandler(enabled = true) { progressFlow ->
        try {
            progressFlow.collect { event ->
                backProgress = if (caps.reducedMotion) 0f else event.progress
            }
            backProgress = 0f
            activeJob?.cancel()
            onClose()
        } catch (_: CancellationException) {
            backProgress = 0f
        }
    }

    fun parseOneBasedIndices(spec: String): List<Int> {
        val out = mutableListOf<Int>()
        spec.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { part ->
            if (part.contains('-')) {
                val (a, b) = part.split('-', limit = 2)
                val start = a.trim().toIntOrNull()
                val end = b.trim().toIntOrNull()
                if (start != null && end != null && start <= end) {
                    for (p in start..end) out.add((p - 1).coerceAtLeast(0))
                }
            } else {
                part.toIntOrNull()?.let { out.add((it - 1).coerceAtLeast(0)) }
            }
        }
        return out.distinct()
    }

    fun cleanBase(file: File): String =
        FileHelpers.sanitizeFilename(FileHelpers.stripCacheHashPrefix(file.nameWithoutExtension)).removeSuffix(".pdf")

    fun cleanFile(file: File): String =
        FileHelpers.sanitizeFilename(FileHelpers.stripCacheHashPrefix(file.name))

    fun runTool() {
        val needsFile = tool.id != "html-to-pdf"
        if (needsFile && selectedFiles.isEmpty()) {
            errorMessage = "Please select at least one input file first."
            return
        }
        if (needsFile && selectedFiles.any { !it.exists() }) {
            errorMessage = "One or more selected files are no longer available. Please pick them again."
            return
        }
        when (tool.id) {
            "encrypt-pdf" -> if (password.isBlank()) {
                errorMessage = "Enter a password to protect the PDF."
                return
            }
            "split-pdf-by-text" -> if (splitPattern.isBlank() || runCatching { Regex(splitPattern) }.isFailure) {
                errorMessage = "Enter a valid keyword or regular expression pattern."
                return
            }
            "delete-pdf-pages", "extract-pdf-pages", "organize-pdf" -> if (parseOneBasedIndices(pageRangeText).isEmpty()) {
                errorMessage = "Enter valid page numbers or ranges (for example: 1,3-5)."
                return
            }
            "pdf-bookmarks" -> {
                val parsedCount = bookmarkLines.lines().count { line ->
                    val parts = line.split(':', limit = 2)
                    parts.size == 2 && parts[0].trim().isNotEmpty() && (parts[1].trim().toIntOrNull() ?: 0) >= 1
                }
                if (parsedCount == 0) {
                    errorMessage = "Enter at least one bookmark line in Title:Page format (for example: Intro:1)."
                    return
                }
            }
        }
        errorMessage = null
        statusMessage = null
        outputFiles.clear()
        isRunning = true
        progress = 0.08f
        activeJob = scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    (context.applicationContext as? PrismPdfApp)?.ensurePdfBoxInitialized()
                }
                val outDir = FileHelpers.outputDir(context)
                val stamp = System.currentTimeMillis() % 100000
                val first = selectedFiles.firstOrNull()
                val results: List<File> = when (tool.id) {
                    "merge-pdf" -> listOf(
                        PdfBoxEngine.mergeFiles(selectedFiles.toList(), File(outDir, "merged_$stamp.pdf"), duplexPad)
                    )
                    "alternate-mix-pdf" -> listOf(
                        PdfBoxEngine.alternateMix(selectedFiles.toList(), File(outDir, "mixed_$stamp.pdf"), reverseSecond)
                    )
                    "organize-pdf" -> listOf(
                        PdfBoxEngine.organizePages(
                            first!!,
                            parseOneBasedIndices(pageRangeText),
                            mapOf(),
                            File(outDir, "organized_$stamp.pdf")
                        )
                    )
                    "delete-pdf-pages" -> listOf(
                        PdfBoxEngine.deletePages(
                            first!!,
                            parseOneBasedIndices(pageRangeText).toSet(),
                            File(outDir, "deleted_$stamp.pdf")
                        )
                    )
                    "extract-pdf-pages" -> listOf(
                        PdfBoxEngine.extractPages(
                            first!!,
                            parseOneBasedIndices(pageRangeText),
                            File(outDir, "extracted_$stamp.pdf")
                        )
                    )
                    "split-pdf" -> PdfBoxEngine.splitEveryN(first!!, splitEveryN.toIntOrNull() ?: 2, File(outDir, "split_$stamp"))
                    "split-pdf-by-outline" -> PdfBoxEngine.splitByBookmarks(first!!, File(outDir, "chapters_$stamp"))
                    "split-pdf-down-the-middle" -> listOf(
                        PdfBoxEngine.splitInHalf(first!!, File(outDir, "half_$stamp.pdf"), splitHorizontal, splitRtl)
                    )
                    "split-pdf-by-size" -> PdfBoxEngine.splitBySize(
                        first!!,
                        (splitMaxKb.toLongOrNull() ?: 500L) * 1024L,
                        File(outDir, "bysize_$stamp")
                    )
                    "split-pdf-by-text" -> PdfBoxEngine.splitByText(first!!, splitPattern, File(outDir, "bytext_$stamp"))
                    "compress-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.compressOrGrayscale(f, File(outDir, "cmp_${cleanFile(f)}"), quality.toInt(), dpi.toInt(), grayscale)
                    }
                    "deskew-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.deskewPdf(f, File(outDir, "deskew_${cleanFile(f)}"), skewAngle)
                    }
                    "ocr-pdf" -> {
                        val ocr = MlKitOcrEngine.runOcrOnPdfOrImages(
                            inputs = selectedFiles.toList(),
                            outPdf = File(outDir, "ocr_$stamp.pdf"),
                            outTxt = File(outDir, "ocr_$stamp.txt"),
                            onProgress = { progress = it }
                        )
                        listOf(ocr.searchablePdf, ocr.textFile)
                    }
                    "encrypt-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.encryptPdf(f, File(outDir, "protected_${cleanFile(f)}"), password, password, allowPrint, allowCopy)
                    }
                    "unlock-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.unlockPdf(f, File(outDir, "unlocked_${cleanFile(f)}"), password)
                    }
                    "watermark-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.watermarkPdf(f, File(outDir, "wm_${cleanFile(f)}"), watermarkText, watermarkOpacity)
                    }
                    "flatten-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.flattenPdf(f, File(outDir, "flat_${cleanFile(f)}"))
                    }
                    "pdf-to-word" -> selectedFiles.map { f ->
                        PdfBoxEngine.pdfToDocx(f, File(outDir, "${cleanBase(f)}.docx"))
                    }
                    "pdf-to-excel" -> selectedFiles.map { f ->
                        PdfBoxEngine.pdfToExcelOrCsv(f, File(outDir, "${cleanBase(f)}.${if (exportCsv) "csv" else "xlsx"}"), exportCsv)
                    }
                    "pdf-to-ppt" -> selectedFiles.map { f ->
                        PdfBoxEngine.pdfToPptx(f, File(outDir, "${cleanBase(f)}.pptx"))
                    }
                    "pdf-to-jpg" -> selectedFiles.flatMap { f ->
                        PdfBoxEngine.pdfToImages(f, File(outDir, "imgs_${cleanBase(f)}"), imageFormat, dpi.toInt())
                    }
                    "extract-text-from-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.pdfToTextFile(f, File(outDir, "${cleanBase(f)}.txt"))
                    }
                    "html-to-pdf" -> {
                        val markup = withContext(Dispatchers.IO) {
                            if (first != null) {
                                if (first.length() > 4 * 1024 * 1024L) error("HTML file exceeds 4 MB safety limit.")
                                first.readText(Charsets.UTF_8)
                            } else htmlMarkup
                        }
                        listOf(HtmlToPdfExporter.renderHtmlToPdf(context, markup, File(outDir, "html_$stamp.pdf")).getOrThrow())
                    }
                    "jpg-to-pdf" -> listOf(
                        PdfBoxEngine.imagesToPdf(selectedFiles.toList(), File(outDir, "images_$stamp.pdf"))
                    )
                    "word-to-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.wordOrTextToPdf(f, File(outDir, "${cleanBase(f)}.pdf"))
                    }
                    "bates-numbering-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.stampHeaderFooterOrNumbers(f, File(outDir, "bates_${cleanFile(f)}"), batesPrefix = batesPrefix)
                    }
                    "pdf-bookmarks" -> {
                        val items = bookmarkLines.lines().mapNotNull { line ->
                            val parts = line.split(':', limit = 2)
                            val pg = if (parts.size == 2) parts[1].trim().toIntOrNull() else null
                            if (parts.size == 2 && parts[0].trim().isNotEmpty() && pg != null && pg >= 1) {
                                BookmarkItem(parts[0].trim(), pg - 1)
                            } else null
                        }
                        listOf(PdfBoxEngine.writeBookmarks(first!!, items, File(outDir, "bookmarked_${cleanFile(first)}")))
                    }
                    "crop-pdf" -> listOf(
                        PdfBoxEngine.cropPdf(first!!, cropMarginPt, File(outDir, "cropped_${cleanFile(first)}"))
                    )
                    "edit-pdf-metadata" -> listOf(
                        PdfBoxEngine.writeMetadata(
                            first!!,
                            PdfMetadataInfo(metaTitle, metaAuthor, metaSubject),
                            File(outDir, "meta_${cleanFile(first)}")
                        )
                    )
                    "extract-images-from-pdf" -> PdfBoxEngine.extractEmbeddedImages(first!!, File(outDir, "emb_$stamp"))
                    "flip-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.flipPdf(f, flipH, flipV, File(outDir, "flip_${cleanFile(f)}"))
                    }
                    "grayscale-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.compressOrGrayscale(f, File(outDir, "gray_${cleanFile(f)}"), quality = 80, dpi = 130, grayscale = true)
                    }
                    "header-footer-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.stampHeaderFooterOrNumbers(f, File(outDir, "hf_${cleanFile(f)}"), headerText = headerText, footerText = footerText)
                    }
                    "n-up-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.nUpImpose(f, nUpCount, File(outDir, "nup_${cleanFile(f)}"))
                    }
                    "page-numbers-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.stampHeaderFooterOrNumbers(f, File(outDir, "num_${cleanFile(f)}"), footerText = "Page {page} of {total}")
                    }
                    "rename-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.renameFromFirstLine(f, File(outDir, "renamed_$stamp"))
                    }
                    "repair-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.repairPdf(f, File(outDir, "repaired_${cleanFile(f)}"))
                    }
                    "resize-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.resizePdf(f, resizePreset, cropMarginPt, File(outDir, "resized_${cleanFile(f)}"))
                    }
                    "rotate-pdf-pages" -> listOf(
                        PdfBoxEngine.rotatePages(
                            first!!,
                            rotateDeg,
                            rotateScope,
                            parseOneBasedIndices(pageRangeText).toSet(),
                            File(outDir, "rotated_${cleanFile(first)}")
                        )
                    )
                    "delete-pdf-annotations" -> selectedFiles.map { f ->
                        PdfBoxEngine.removeAnnotations(f, File(outDir, "clean_${cleanFile(f)}"))
                    }
                    "pdf-forms" -> listOf(
                        PdfBoxEngine.addFormField(
                            first!!,
                            FormFieldSpec((formPageNum.toIntOrNull() ?: 1).coerceAtLeast(1) - 1, formFieldName, 0.1f, 0.2f, 0.45f, 0.055f),
                            File(outDir, "form_${cleanFile(first)}")
                        )
                    )
                    else -> error("Tool '${tool.id}' is not supported.")
                }
                if (results.isEmpty()) {
                    statusMessage = if (tool.id == "extract-images-from-pdf") {
                        "No embedded images were found in this PDF."
                    } else {
                        "Finished, but no output files were produced."
                    }
                } else {
                    outputFiles.addAll(results)
                    progress = 1f
                    statusMessage = "Done — created ${results.size} file${if (results.size == 1) "" else "s"} offline."
                    onToolCompleted(results)
                }
            }.onFailure { err ->
                if (err is CancellationException) {
                    statusMessage = "Cancelled."
                } else {
                    errorMessage = err.message ?: "Operation failed. Check that the input file is valid."
                }
            }
            isRunning = false
        }
    }

    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = backProgress
                if (p > 0f) {
                    val s = 1f - (p * 0.045f)
                    scaleX = s
                    scaleY = s
                    translationX = p * 42f
                }
            }
            .background(colors.background)
    ) {
        WorkspaceHeader(
            title = tool.name,
            subtitle = "Offline tool",
            onBack = {
                activeJob?.cancel()
                onClose()
            }
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(
                    start = PrismSpacing.screen,
                    end = PrismSpacing.screen,
                    top = PrismSpacing.md,
                    bottom = bottomInset + PrismSpacing.xl
                ),
            verticalArrangement = Arrangement.spacedBy(PrismSpacing.md)
        ) {
            Text(
                text = tool.subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.textSecondary
            )

            // File selection card
            PrismCard(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(PrismSpacing.md)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (tool.multiple) "Input files (${selectedFiles.size})" else "Input file",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary
                        )
                        OutlinedButton(onClick = {
                            if (tool.multiple) pickMultiple.launch(mimeTypes) else pickSingle.launch(mimeTypes)
                        }) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (selectedFiles.isEmpty()) "Choose" else "Add")
                        }
                    }
                    if (selectedFiles.isNotEmpty()) {
                        Spacer(Modifier.height(PrismSpacing.xs))
                        selectedFiles.forEachIndexed { idx, file ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Description, contentDescription = null, tint = colors.accent, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(FileHelpers.stripCacheHashPrefix(file.name), style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(FileHelpers.formatBytes(file.length()), style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
                                }
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Remove file",
                                    tint = colors.textTertiary,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clickable { selectedFiles.removeAt(idx) }
                                )
                            }
                        }
                    }
                }
            }

            // Tool-specific options panel
            PrismCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(PrismSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(PrismSpacing.xs)
                ) {
                    Text("Options", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    val fieldColors = prismTextFieldColors()
                    val checkColors = prismCheckboxColors()
                    val sliderColors = prismSliderColors()
                    when (tool.id) {
                        "delete-pdf-pages", "extract-pdf-pages", "organize-pdf" -> {
                            OutlinedTextField(pageRangeText, { pageRangeText = it }, label = { Text("Pages (e.g. 1,3-5)") }, colors = fieldColors, modifier = Modifier.fillMaxWidth())
                        }
                        "merge-pdf" -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = duplexPad, onCheckedChange = { duplexPad = it }, colors = checkColors)
                                Text("Pad odd PDFs for double-sided printing", style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                            }
                        }
                        "alternate-mix-pdf" -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = reverseSecond, onCheckedChange = { reverseSecond = it }, colors = checkColors)
                                Text("Reverse second file (duplex scan backs)", style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                            }
                        }
                        "split-pdf" -> {
                            OutlinedTextField(splitEveryN, { splitEveryN = it }, label = { Text("Split every N pages") }, colors = fieldColors, modifier = Modifier.fillMaxWidth())
                        }
                        "split-pdf-by-size" -> {
                            OutlinedTextField(splitMaxKb, { splitMaxKb = it }, label = { Text("Max part size (KB)") }, colors = fieldColors, modifier = Modifier.fillMaxWidth())
                        }
                        "split-pdf-by-text" -> {
                            OutlinedTextField(splitPattern, { splitPattern = it }, label = { Text("Keyword or Regex pattern") }, colors = fieldColors, modifier = Modifier.fillMaxWidth())
                        }
                        "split-pdf-down-the-middle" -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PrismFilterChip(selected = !splitHorizontal, onClick = { splitHorizontal = false }, label = "Vertical")
                                PrismFilterChip(selected = splitHorizontal, onClick = { splitHorizontal = true }, label = "Horizontal")
                                PrismFilterChip(selected = splitRtl, onClick = { splitRtl = !splitRtl }, label = "RTL")
                            }
                        }
                        "compress-pdf", "pdf-to-jpg" -> {
                            Text("DPI: ${dpi.toInt()}", style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
                            Slider(value = dpi, onValueChange = { dpi = it }, valueRange = 72f..240f, colors = sliderColors)
                            if (tool.id == "compress-pdf") {
                                Text("JPEG Quality: ${quality.toInt()}%", style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
                                Slider(value = quality, onValueChange = { quality = it }, valueRange = 30f..92f, colors = sliderColors)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = grayscale, onCheckedChange = { grayscale = it }, colors = checkColors)
                                    Text("Convert to grayscale", style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("jpg", "png", "webp").forEach { fmt ->
                                        PrismFilterChip(selected = imageFormat == fmt, onClick = { imageFormat = fmt }, label = fmt.uppercase())
                                    }
                                }
                            }
                        }
                        "deskew-pdf" -> {
                            Text("Straighten angle: ${String.format(Locale.US, "%.1f", skewAngle)}°", style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
                            Slider(value = skewAngle, onValueChange = { skewAngle = it }, valueRange = -10f..10f, colors = sliderColors)
                        }
                        "encrypt-pdf", "unlock-pdf" -> {
                            OutlinedTextField(password, { password = it }, label = { Text("Password") }, colors = fieldColors, modifier = Modifier.fillMaxWidth())
                            if (tool.id == "encrypt-pdf") {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = allowPrint, onCheckedChange = { allowPrint = it }, colors = checkColors)
                                    Text("Allow printing", style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                                    Spacer(Modifier.width(12.dp))
                                    Checkbox(checked = allowCopy, onCheckedChange = { allowCopy = it }, colors = checkColors)
                                    Text("Allow copying", style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                                }
                            }
                        }
                        "watermark-pdf" -> {
                            OutlinedTextField(watermarkText, { watermarkText = it }, label = { Text("Watermark text") }, colors = fieldColors, modifier = Modifier.fillMaxWidth())
                            Text("Opacity: ${(watermarkOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
                            Slider(value = watermarkOpacity, onValueChange = { watermarkOpacity = it }, valueRange = 0.08f..0.85f, colors = sliderColors)
                        }
                        "header-footer-pdf" -> {
                            OutlinedTextField(headerText, { headerText = it }, label = { Text("Header ({page}, {total}, {date}, {file})") }, colors = fieldColors, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(footerText, { footerText = it }, label = { Text("Footer") }, colors = fieldColors, modifier = Modifier.fillMaxWidth())
                        }
                        "bates-numbering-pdf" -> {
                            OutlinedTextField(batesPrefix, { batesPrefix = it }, label = { Text("Bates prefix") }, colors = fieldColors, modifier = Modifier.fillMaxWidth())
                        }
                        "rotate-pdf-pages" -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(90, 180, 270).forEach { d ->
                                    PrismFilterChip(selected = rotateDeg == d, onClick = { rotateDeg = d }, label = "$d°")
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("all", "odd", "even", "landscape").forEach { sc ->
                                    PrismFilterChip(selected = rotateScope == sc, onClick = { rotateScope = sc }, label = sc.replaceFirstChar { it.uppercase() })
                                }
                            }
                        }
                        "crop-pdf", "resize-pdf" -> {
                            if (tool.id == "resize-pdf") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("A4", "A3", "LETTER", "LEGAL").forEach { p ->
                                        PrismFilterChip(selected = resizePreset == p, onClick = { resizePreset = p }, label = p)
                                    }
                                }
                            }
                            Text("Margin: ${cropMarginPt.toInt()} pt", style = MaterialTheme.typography.labelMedium, color = colors.textPrimary)
                            Slider(value = cropMarginPt, onValueChange = { cropMarginPt = it }, valueRange = 0f..96f, colors = sliderColors)
                        }
                        "flip-pdf" -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = flipH, onCheckedChange = { flipH = it }, colors = checkColors)
                                Text("Horizontal mirror", style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                                Spacer(Modifier.width(12.dp))
                                Checkbox(checked = flipV, onCheckedChange = { flipV = it }, colors = checkColors)
                                Text("Vertical mirror", style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
                            }
                        }
                        "n-up-pdf" -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(2, 4, 6, 9, 16).forEach { n ->
                                    PrismFilterChip(selected = nUpCount == n, onClick = { nUpCount = n }, label = "${n}-up")
                                }
                            }
                        }
                        "pdf-to-excel" -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PrismFilterChip(selected = !exportCsv, onClick = { exportCsv = false }, label = ".XLSX")
                                PrismFilterChip(selected = exportCsv, onClick = { exportCsv = true }, label = ".CSV")
                            }
                        }
                        "html-to-pdf" -> {
                            OutlinedTextField(htmlMarkup, { htmlMarkup = it }, label = { Text("HTML markup (or choose a file above)") }, colors = fieldColors, minLines = 4, modifier = Modifier.fillMaxWidth())
                        }
                        "pdf-bookmarks" -> {
                            OutlinedTextField(bookmarkLines, { bookmarkLines = it }, label = { Text("Title:Page (one per line)") }, colors = fieldColors, minLines = 3, modifier = Modifier.fillMaxWidth())
                        }
                        "edit-pdf-metadata" -> {
                            OutlinedTextField(metaTitle, { metaTitle = it }, label = { Text("Title") }, colors = fieldColors, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(metaAuthor, { metaAuthor = it }, label = { Text("Author") }, colors = fieldColors, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(metaSubject, { metaSubject = it }, label = { Text("Subject") }, colors = fieldColors, modifier = Modifier.fillMaxWidth())
                        }
                        "pdf-forms" -> {
                            OutlinedTextField(formFieldName, { formFieldName = it }, label = { Text("New text field name") }, colors = fieldColors, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(formPageNum, { formPageNum = it.filter(Char::isDigit) }, label = { Text("Page number (1-based)") }, colors = fieldColors, modifier = Modifier.fillMaxWidth())
                        }
                        else -> {
                            Text("Ready to process offline on this device.", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                        }
                    }
                }
            }

            PrismPrimaryButton(
                text = if (isRunning) "Processing..." else "Run ${tool.name}",
                icon = tool.icon,
                enabled = !isRunning,
                modifier = Modifier.fillMaxWidth(),
                onClick = ::runTool
            )

            if (isRunning) {
                if (tool.id == "ocr-pdf" && progress > 0.08f) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = colors.accent,
                        trackColor = colors.progressTrack
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = colors.accent,
                        trackColor = colors.progressTrack
                    )
                }
            }

            errorMessage?.let {
                WorkspaceStatusBanner(message = it, isError = true)
            }
            statusMessage?.let {
                WorkspaceStatusBanner(message = it, isError = false)
            }

            if (outputFiles.isNotEmpty()) {
                PrismCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(PrismSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Output (${outputFiles.size})", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                        outputFiles.forEach { file ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(PrismShapes.control)
                                    .background(colors.surfaceElevated)
                                    .border(1.dp, colors.hairline, PrismShapes.control)
                                    .padding(start = PrismSpacing.sm, top = PrismSpacing.xs, bottom = PrismSpacing.xs, end = PrismSpacing.fine),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(file.name, style = MaterialTheme.typography.labelLarge, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(FileHelpers.formatBytes(file.length()), style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
                                }
                                if (file.extension.lowercase() == "pdf") {
                                    PrismIconButton(
                                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = "Open in reader",
                                        onClick = { onOpenInReader(file, file.name) }
                                    )
                                }
                                PrismIconButton(
                                    icon = Icons.Rounded.Save,
                                    contentDescription = "Save file",
                                    onClick = {
                                        saveTargetFile = file
                                        saveLauncher.launch(file.name)
                                    }
                                )
                                PrismIconButton(
                                    icon = Icons.Rounded.Share,
                                    contentDescription = "Share file",
                                    onClick = {
                                        val mime = FileHelpers.mimeTypeForExtension(file.extension)
                                        runCatching { FileHelpers.shareFile(context, file, mime) }
                                            .onFailure { errorMessage = it.message ?: "Unable to share this file." }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
