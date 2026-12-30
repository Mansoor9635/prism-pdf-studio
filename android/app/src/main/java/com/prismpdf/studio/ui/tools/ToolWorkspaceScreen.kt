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
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import com.prismpdf.studio.core.glass.GlassIconButton
import com.prismpdf.studio.core.glass.GlassTopBarContainer
import com.prismpdf.studio.core.glass.PrismCard
import com.prismpdf.studio.core.glass.PrismPrimaryButton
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

/**
 * Unified reusable workspace covering all standalone, visual, and batch PDF tools offline.
 * Runs heavy work off the UI thread with coroutine cancellation, Save As SAF, Share,
 * and one-tap "Open in Reader" chaining for PDF outputs.
 */
@Composable
fun ToolWorkspaceScreen(
    tool: PdfToolSpec,
    initialFiles: List<File> = emptyList(),
    onOpenInReader: (File, String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val colors = PrismTheme.colors
    val caps = PrismTheme.glass
    val scope = rememberCoroutineScope()
    val hazeState = rememberHazeState()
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
                uris.forEach { uri ->
                    runCatching { FileHelpers.copyUriToCache(context, uri, subdir = "docs") }
                        .onSuccess { selectedFiles.add(it) }
                }
            }
        }
    }

    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { destUri ->
        val src = saveTargetFile ?: outputFiles.firstOrNull()
        if (destUri != null && src != null) {
            scope.launch {
                runCatching {
                    FileHelpers.copyFileToUri(context, src, destUri)
                    statusMessage = "Saved ${src.name} to device."
                }.onFailure { errorMessage = it.message }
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

    fun runTool() {
        val needsFile = tool.id != "html-to-pdf"
        if (needsFile && selectedFiles.isEmpty()) {
            errorMessage = "Please select at least one input file first."
            return
        }
        errorMessage = null
        statusMessage = null
        outputFiles.clear()
        isRunning = true
        progress = 0.08f
        activeJob = scope.launch {
            runCatching {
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
                            parseOneBasedIndices(pageRangeText).ifEmpty { listOf(0) },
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
                            parseOneBasedIndices(pageRangeText).ifEmpty { listOf(0) },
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
                        PdfBoxEngine.compressOrGrayscale(f, File(outDir, "cmp_${f.name}"), quality.toInt(), dpi.toInt(), grayscale)
                    }
                    "deskew-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.deskewPdf(f, File(outDir, "deskew_${f.name}"), skewAngle)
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
                        PdfBoxEngine.encryptPdf(f, File(outDir, "protected_${f.name}"), password, password, allowPrint, allowCopy)
                    }
                    "unlock-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.unlockPdf(f, File(outDir, "unlocked_${f.name}"), password)
                    }
                    "watermark-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.watermarkPdf(f, File(outDir, "wm_${f.name}"), watermarkText, watermarkOpacity)
                    }
                    "flatten-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.flattenPdf(f, File(outDir, "flat_${f.name}"))
                    }
                    "pdf-to-word" -> selectedFiles.map { f ->
                        PdfBoxEngine.pdfToDocx(f, File(outDir, "${f.nameWithoutExtension}.docx"))
                    }
                    "pdf-to-excel" -> selectedFiles.map { f ->
                        PdfBoxEngine.pdfToExcelOrCsv(f, File(outDir, "${f.nameWithoutExtension}.${if (exportCsv) "csv" else "xlsx"}"), exportCsv)
                    }
                    "pdf-to-ppt" -> selectedFiles.map { f ->
                        PdfBoxEngine.pdfToPptx(f, File(outDir, "${f.nameWithoutExtension}.pptx"))
                    }
                    "pdf-to-jpg" -> selectedFiles.flatMap { f ->
                        PdfBoxEngine.pdfToImages(f, File(outDir, "imgs_${f.nameWithoutExtension}"), imageFormat, dpi.toInt())
                    }
                    "extract-text-from-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.pdfToTextFile(f, File(outDir, "${f.nameWithoutExtension}.txt"))
                    }
                    "html-to-pdf" -> {
                        val markup = first?.readText() ?: htmlMarkup
                        listOf(HtmlToPdfExporter.renderHtmlToPdf(context, markup, File(outDir, "html_$stamp.pdf")).getOrThrow())
                    }
                    "jpg-to-pdf" -> listOf(
                        PdfBoxEngine.imagesToPdf(selectedFiles.toList(), File(outDir, "images_$stamp.pdf"))
                    )
                    "word-to-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.wordOrTextToPdf(f, File(outDir, "${f.nameWithoutExtension}.pdf"))
                    }
                    "bates-numbering-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.stampHeaderFooterOrNumbers(f, File(outDir, "bates_${f.name}"), batesPrefix = batesPrefix)
                    }
                    "pdf-bookmarks" -> {
                        val items = bookmarkLines.lines().mapNotNull { line ->
                            val parts = line.split(':', limit = 2)
                            if (parts.size == 2) {
                                BookmarkItem(parts[0].trim(), (parts[1].trim().toIntOrNull() ?: 1) - 1)
                            } else null
                        }
                        listOf(PdfBoxEngine.writeBookmarks(first!!, items, File(outDir, "bookmarked_${first.name}")))
                    }
                    "crop-pdf" -> listOf(
                        PdfBoxEngine.cropPdf(first!!, cropMarginPt, File(outDir, "cropped_${first.name}"))
                    )
                    "edit-pdf-metadata" -> listOf(
                        PdfBoxEngine.writeMetadata(
                            first!!,
                            PdfMetadataInfo(metaTitle, metaAuthor, metaSubject),
                            File(outDir, "meta_${first.name}")
                        )
                    )
                    "extract-images-from-pdf" -> PdfBoxEngine.extractEmbeddedImages(first!!, File(outDir, "emb_$stamp"))
                    "flip-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.flipPdf(f, flipH, flipV, File(outDir, "flip_${f.name}"))
                    }
                    "grayscale-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.compressOrGrayscale(f, File(outDir, "gray_${f.name}"), quality = 80, dpi = 130, grayscale = true)
                    }
                    "header-footer-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.stampHeaderFooterOrNumbers(f, File(outDir, "hf_${f.name}"), headerText = headerText, footerText = footerText)
                    }
                    "n-up-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.nUpImpose(f, nUpCount, File(outDir, "nup_${f.name}"))
                    }
                    "page-numbers-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.stampHeaderFooterOrNumbers(f, File(outDir, "num_${f.name}"), footerText = "Page {page} of {total}")
                    }
                    "rename-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.renameFromFirstLine(f, File(outDir, "renamed_$stamp"))
                    }
                    "repair-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.repairPdf(f, File(outDir, "repaired_${f.name}"))
                    }
                    "resize-pdf" -> selectedFiles.map { f ->
                        PdfBoxEngine.resizePdf(f, resizePreset, cropMarginPt, File(outDir, "resized_${f.name}"))
                    }
                    "rotate-pdf-pages" -> listOf(
                        PdfBoxEngine.rotatePages(
                            first!!,
                            rotateDeg,
                            rotateScope,
                            parseOneBasedIndices(pageRangeText).toSet(),
                            File(outDir, "rotated_${first.name}")
                        )
                    )
                    "delete-pdf-annotations" -> selectedFiles.map { f ->
                        PdfBoxEngine.removeAnnotations(f, File(outDir, "clean_${f.name}"))
                    }
                    "pdf-forms" -> listOf(
                        PdfBoxEngine.addFormField(
                            first!!,
                            FormFieldSpec(0, formFieldName, 0.1f, 0.2f, 0.45f, 0.055f),
                            File(outDir, "form_${first.name}")
                        )
                    )
                    else -> listOf(first!!)
                }
                outputFiles.addAll(results)
                progress = 1f
                statusMessage = "Done — created ${results.size} file${if (results.size == 1) "" else "s"} offline."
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

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(hazeState)
                .verticalScroll(rememberScrollState())
                .padding(
                    top = topInset + 76.dp,
                    bottom = bottomInset + 32.dp,
                    start = PrismSpacing.md,
                    end = PrismSpacing.md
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
                                    Text(file.name, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                    when (tool.id) {
                        "delete-pdf-pages", "extract-pdf-pages", "organize-pdf" -> {
                            OutlinedTextField(pageRangeText, { pageRangeText = it }, label = { Text("Pages (e.g. 1,3-5)") }, modifier = Modifier.fillMaxWidth())
                        }
                        "merge-pdf" -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = duplexPad, onCheckedChange = { duplexPad = it })
                                Text("Pad odd PDFs for double-sided printing", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        "alternate-mix-pdf" -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = reverseSecond, onCheckedChange = { reverseSecond = it })
                                Text("Reverse second file (duplex scan backs)", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        "split-pdf" -> {
                            OutlinedTextField(splitEveryN, { splitEveryN = it }, label = { Text("Split every N pages") }, modifier = Modifier.fillMaxWidth())
                        }
                        "split-pdf-by-size" -> {
                            OutlinedTextField(splitMaxKb, { splitMaxKb = it }, label = { Text("Max part size (KB)") }, modifier = Modifier.fillMaxWidth())
                        }
                        "split-pdf-by-text" -> {
                            OutlinedTextField(splitPattern, { splitPattern = it }, label = { Text("Keyword or Regex pattern") }, modifier = Modifier.fillMaxWidth())
                        }
                        "split-pdf-down-the-middle" -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = !splitHorizontal, onClick = { splitHorizontal = false }, label = { Text("Vertical") })
                                FilterChip(selected = splitHorizontal, onClick = { splitHorizontal = true }, label = { Text("Horizontal") })
                                FilterChip(selected = splitRtl, onClick = { splitRtl = !splitRtl }, label = { Text("RTL") })
                            }
                        }
                        "compress-pdf", "pdf-to-jpg" -> {
                            Text("DPI: ${dpi.toInt()}", style = MaterialTheme.typography.labelMedium)
                            Slider(value = dpi, onValueChange = { dpi = it }, valueRange = 72f..240f)
                            if (tool.id == "compress-pdf") {
                                Text("JPEG Quality: ${quality.toInt()}%", style = MaterialTheme.typography.labelMedium)
                                Slider(value = quality, onValueChange = { quality = it }, valueRange = 30f..92f)
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = grayscale, onCheckedChange = { grayscale = it })
                                    Text("Convert to grayscale", style = MaterialTheme.typography.bodyMedium)
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("jpg", "png", "webp").forEach { fmt ->
                                        FilterChip(selected = imageFormat == fmt, onClick = { imageFormat = fmt }, label = { Text(fmt.uppercase()) })
                                    }
                                }
                            }
                        }
                        "deskew-pdf" -> {
                            Text("Straighten angle: ${String.format("%.1f", skewAngle)}°", style = MaterialTheme.typography.labelMedium)
                            Slider(value = skewAngle, onValueChange = { skewAngle = it }, valueRange = -10f..10f)
                        }
                        "encrypt-pdf", "unlock-pdf" -> {
                            OutlinedTextField(password, { password = it }, label = { Text("Password") }, modifier = Modifier.fillMaxWidth())
                            if (tool.id == "encrypt-pdf") {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = allowPrint, onCheckedChange = { allowPrint = it })
                                    Text("Allow printing", style = MaterialTheme.typography.bodyMedium)
                                    Spacer(Modifier.width(12.dp))
                                    Checkbox(checked = allowCopy, onCheckedChange = { allowCopy = it })
                                    Text("Allow copying", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                        "watermark-pdf" -> {
                            OutlinedTextField(watermarkText, { watermarkText = it }, label = { Text("Watermark text") }, modifier = Modifier.fillMaxWidth())
                            Text("Opacity: ${(watermarkOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                            Slider(value = watermarkOpacity, onValueChange = { watermarkOpacity = it }, valueRange = 0.08f..0.85f)
                        }
                        "header-footer-pdf" -> {
                            OutlinedTextField(headerText, { headerText = it }, label = { Text("Header ({page}, {total}, {date}, {file})") }, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(footerText, { footerText = it }, label = { Text("Footer") }, modifier = Modifier.fillMaxWidth())
                        }
                        "bates-numbering-pdf" -> {
                            OutlinedTextField(batesPrefix, { batesPrefix = it }, label = { Text("Bates prefix") }, modifier = Modifier.fillMaxWidth())
                        }
                        "rotate-pdf-pages" -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(90, 180, 270).forEach { d ->
                                    FilterChip(selected = rotateDeg == d, onClick = { rotateDeg = d }, label = { Text("$d°") })
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("all", "odd", "even", "landscape").forEach { sc ->
                                    FilterChip(selected = rotateScope == sc, onClick = { rotateScope = sc }, label = { Text(sc) })
                                }
                            }
                        }
                        "crop-pdf", "resize-pdf" -> {
                            if (tool.id == "resize-pdf") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("A4", "A3", "LETTER", "LEGAL").forEach { p ->
                                        FilterChip(selected = resizePreset == p, onClick = { resizePreset = p }, label = { Text(p) })
                                    }
                                }
                            }
                            Text("Margin: ${cropMarginPt.toInt()} pt", style = MaterialTheme.typography.labelMedium)
                            Slider(value = cropMarginPt, onValueChange = { cropMarginPt = it }, valueRange = 0f..96f)
                        }
                        "flip-pdf" -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = flipH, onCheckedChange = { flipH = it })
                                Text("Horizontal mirror")
                                Spacer(Modifier.width(12.dp))
                                Checkbox(checked = flipV, onCheckedChange = { flipV = it })
                                Text("Vertical mirror")
                            }
                        }
                        "n-up-pdf" -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(2, 4, 6, 9, 16).forEach { n ->
                                    FilterChip(selected = nUpCount == n, onClick = { nUpCount = n }, label = { Text("${n}-up") })
                                }
                            }
                        }
                        "pdf-to-excel" -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = !exportCsv, onClick = { exportCsv = false }, label = { Text(".XLSX") })
                                FilterChip(selected = exportCsv, onClick = { exportCsv = true }, label = { Text(".CSV") })
                            }
                        }
                        "html-to-pdf" -> {
                            OutlinedTextField(htmlMarkup, { htmlMarkup = it }, label = { Text("HTML markup (or choose a file above)") }, minLines = 4, modifier = Modifier.fillMaxWidth())
                        }
                        "pdf-bookmarks" -> {
                            OutlinedTextField(bookmarkLines, { bookmarkLines = it }, label = { Text("Title:Page (one per line)") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                        }
                        "edit-pdf-metadata" -> {
                            OutlinedTextField(metaTitle, { metaTitle = it }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(metaAuthor, { metaAuthor = it }, label = { Text("Author") }, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(metaSubject, { metaSubject = it }, label = { Text("Subject") }, modifier = Modifier.fillMaxWidth())
                        }
                        "pdf-forms" -> {
                            OutlinedTextField(formFieldName, { formFieldName = it }, label = { Text("New text field name") }, modifier = Modifier.fillMaxWidth())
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
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            errorMessage?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.danger)
            }
            statusMessage?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.success)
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
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(file.name, style = MaterialTheme.typography.labelLarge, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(FileHelpers.formatBytes(file.length()), style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
                                }
                                if (file.extension.lowercase() == "pdf") {
                                    GlassIconButton(
                                        icon = Icons.Rounded.OpenInNew,
                                        contentDescription = "Open in reader",
                                        onClick = { onOpenInReader(file, file.name) }
                                    )
                                }
                                GlassIconButton(
                                    icon = Icons.Rounded.Save,
                                    contentDescription = "Save file",
                                    onClick = {
                                        saveTargetFile = file
                                        saveLauncher.launch(file.name)
                                    }
                                )
                                GlassIconButton(
                                    icon = Icons.Rounded.Share,
                                    contentDescription = "Share file",
                                    onClick = {
                                        val mime = when (file.extension.lowercase()) {
                                            "pdf" -> "application/pdf"
                                            "txt" -> "text/plain"
                                            "csv" -> "text/csv"
                                            "jpg", "jpeg" -> "image/jpeg"
                                            "png" -> "image/png"
                                            else -> "*/*"
                                        }
                                        FileHelpers.shareFile(context, file, mime)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Floating glass top bar
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = topInset + PrismSpacing.xs, start = PrismSpacing.sm, end = PrismSpacing.sm)
        ) {
            GlassTopBarContainer(hazeState = hazeState) {
                GlassIconButton(
                    icon = Icons.Rounded.ArrowBack,
                    contentDescription = "Back",
                    onClick = {
                        activeJob?.cancel()
                        onClose()
                    }
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = tool.name,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
