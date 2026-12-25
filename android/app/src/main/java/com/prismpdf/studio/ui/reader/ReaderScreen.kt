package com.prismpdf.studio.ui.reader

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.prismpdf.studio.core.glass.DockActionItem
import com.prismpdf.studio.core.glass.GlassIconButton
import com.prismpdf.studio.core.glass.GlassPillDock
import com.prismpdf.studio.core.glass.GlassTopBarContainer
import com.prismpdf.studio.core.theme.PrismMotion
import com.prismpdf.studio.core.theme.PrismShapes
import com.prismpdf.studio.core.theme.PrismSpacing
import com.prismpdf.studio.core.theme.PrismTheme
import com.prismpdf.studio.core.util.FileHelpers
import com.prismpdf.studio.data.AnnotationSummary
import com.prismpdf.studio.data.BookmarkItem
import com.prismpdf.studio.data.DocumentJournal
import com.prismpdf.studio.data.EditJournal
import com.prismpdf.studio.data.EditOpKind
import com.prismpdf.studio.data.PdfEditOp
import com.prismpdf.studio.data.PointNorm
import com.prismpdf.studio.data.SavedSignature
import com.prismpdf.studio.data.SearchMatch
import com.prismpdf.studio.pdf.DetectedTextBlock
import com.prismpdf.studio.pdf.PdfBoxEngine
import com.prismpdf.studio.pdf.PdfRenderEngine
import com.prismpdf.studio.pdf.PdfSearchEngine
import com.prismpdf.studio.ui.signature.SignaturePadDialog
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

enum class DockMode {
    NONE,
    ANNOTATE,
    EDIT,
    PAGES
}

enum class ActiveTool {
    VIEW,
    HIGHLIGHT,
    UNDERLINE,
    STRIKEOUT,
    INK,
    NOTE,
    TEXT_EDIT,
    TEXT_ADD,
    WHITEOUT,
    RECT,
    ELLIPSE,
    ARROW,
    STAMP
}

/**
 * Edge-to-edge liquid-glass PDF Reader & Editor.
 *
 * Highlights:
 * - Auto-hides floating top & bottom glass bars while reading/scrolling; returns on single tap.
 * - Floating Bottom Dock (Annotate, Edit, Pages, Sign, Share) springs/morphs into tool options.
 * - Pinch / pan / double-tap zoom + memory-bounded LruCache + visible ±1 page prefetch.
 * - Sejda-style tap-to-edit existing text block detection (PdfBox text coordinates + font size).
 * - Crash-safe EditJournal written on EVERY edit op so rotation/process death never loses work.
 * - Adaptive tablet/foldable persistent side panel (Thumbnails, Bookmarks, Search, Comments).
 */
@Composable
fun ReaderScreen(
    sourceFile: File,
    displayName: String,
    sourceUriString: String,
    initialPage: Int,
    lowMemoryBitmapMode: Boolean,
    savedSignatures: List<SavedSignature>,
    editJournal: EditJournal,
    initialOps: List<PdfEditOp>,
    isTabletWidth: Boolean,
    onSaveSignature: (SavedSignature) -> Unit,
    onDeleteSignature: (String) -> Unit,
    onUpdateLastPage: (Int) -> Unit,
    onDocumentReplaced: (File, String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val colors = PrismTheme.colors
    val caps = PrismTheme.glass
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val hazeState = rememberHazeState()
    val snackbarHostState = remember { SnackbarHostState() }

    val docKey = sourceUriString.ifBlank { sourceFile.absolutePath }
    var activeFile by remember(sourceFile) { mutableStateOf(sourceFile) }
    var activePassword by remember { mutableStateOf("") }
    var passwordPromptVisible by remember { mutableStateOf(false) }
    var passwordDraft by remember { mutableStateOf("") }

    var engine by remember { mutableStateOf<PdfRenderEngine?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialPage.coerceAtLeast(0))
    val currentPage by remember {
        derivedStateOf { listState.firstVisibleItemIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0)) }
    }

    var chromeVisible by remember { mutableStateOf(true) }
    var dockMode by remember { mutableStateOf(DockMode.NONE) }
    var activeTool by remember { mutableStateOf(ActiveTool.VIEW) }
    var inkColor by remember { mutableLongStateOf(0xFF0A66D6L) }
    var highlightColor by remember { mutableLongStateOf(0xFFFFEB3BL) }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    var showSheet by remember { mutableStateOf(false) }
    var showTabletPanel by remember { mutableStateOf(isTabletWidth) }
    var sheetTab by remember { mutableStateOf(ReaderSheetTab.THUMBNAILS) }
    var showSignatureDialog by remember { mutableStateOf(false) }

    // Non-destructive editable journal + Undo/Redo stack
    val editOps = remember(docKey) { mutableStateListOf<PdfEditOp>().apply { addAll(initialOps) } }
    val redoStack = remember(docKey) { mutableStateListOf<PdfEditOp>() }
    var activeInkPoints by remember { mutableStateOf<List<PointNorm>>(emptyList()) }
    var activeInkPage by remember { mutableIntStateOf(-1) }
    var hasUnsavedEdits by remember(docKey) { mutableStateOf(initialOps.isNotEmpty()) }

    // Text edit dialog state
    var pendingTextEdit by remember { mutableStateOf<Pair<Int, DetectedTextBlock>?>(null) }
    var pendingTextAdd by remember { mutableStateOf<Triple<Int, Float, Float>?>(null) }
    var pendingNote by remember { mutableStateOf<Triple<Int, Float, Float>?>(null) }
    var dialogTextDraft by remember { mutableStateOf("") }
    var isSaving by remember { mutableStateOf(false) }

    // Document metadata panels
    var bookmarks by remember { mutableStateOf<List<BookmarkItem>>(emptyList()) }
    var pdfAnnotations by remember { mutableStateOf<List<AnnotationSummary>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<SearchMatch>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var searchJob by remember { mutableStateOf<Job?>(null) }

    fun persistJournal() {
        hasUnsavedEdits = editOps.isNotEmpty()
        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
            if (editOps.isEmpty()) {
                editJournal.clear(docKey)
            } else {
                editJournal.write(
                    DocumentJournal(
                        docKey = docKey,
                        displayName = displayName,
                        sourceUri = sourceUriString,
                        updatedAtMs = System.currentTimeMillis(),
                        ops = editOps.toList()
                    )
                )
            }
        }
    }

    fun pushEdit(op: PdfEditOp) {
        editOps.add(op)
        redoStack.clear()
        persistJournal()
    }

    // Export via SAF Save As
    val saveAsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        if (destUri != null) {
            scope.launch {
                isSaving = true
                runCatching {
                    val out = File(FileHelpers.outputDir(context), "edited_${FileHelpers.sanitizeFilename(displayName)}")
                    if (editOps.isNotEmpty()) {
                        PdfBoxEngine.applyEdits(activeFile, out, editOps.toList(), activePassword)
                    } else {
                        activeFile.copyTo(out, overwrite = true)
                    }
                    FileHelpers.copyFileToUri(context, out, destUri)
                    editJournal.clear(docKey)
                    hasUnsavedEdits = false
                    snackbarHostState.showSnackbar("Saved to device successfully.")
                }.onFailure {
                    snackbarHostState.showSnackbar("Save failed: ${it.message}")
                }
                isSaving = false
            }
        }
    }

    // Open & manage PdfRenderEngine lifecycle
    LaunchedEffect(activeFile, activePassword, lowMemoryBitmapMode) {
        isLoading = true
        loadError = null
        engine?.close()
        val eng = PdfRenderEngine(activeFile, lowMemoryMode = lowMemoryBitmapMode)
        val res = eng.open()
        res.onSuccess { count ->
            engine = eng
            pageCount = count
            isLoading = false
            // Load bookmarks & annotations asynchronously
            launch { bookmarks = PdfSearchEngine.readBookmarks(activeFile, activePassword) }
            launch { pdfAnnotations = PdfSearchEngine.readAnnotations(activeFile, activePassword) }
        }.onFailure { err ->
            eng.close()
            if (err.message?.contains("password", ignoreCase = true) == true) {
                passwordPromptVisible = true
                isLoading = false
            } else {
                loadError = err.message ?: "Unable to open this PDF file."
                isLoading = false
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            searchJob?.cancel()
            engine?.close()
        }
    }

    LaunchedEffect(currentPage) {
        onUpdateLastPage(currentPage)
        engine?.prefetch(currentPage, targetWidthPx = 1080)
    }

    // Auto-hide chrome smoothly when scrolling while in VIEW mode
    LaunchedEffect(listState.isScrollInProgress, activeTool) {
        if (listState.isScrollInProgress && activeTool == ActiveTool.VIEW && dockMode == DockMode.NONE) {
            chromeVisible = false
        }
    }

    // Predictive back: collapse tool mode first before exiting Reader
    BackHandler(enabled = true) {
        when {
            showSheet -> showSheet = false
            activeTool != ActiveTool.VIEW -> {
                activeTool = ActiveTool.VIEW
                dockMode = DockMode.NONE
            }
            dockMode != DockMode.NONE -> dockMode = DockMode.NONE
            else -> onClose()
        }
    }

    val combinedAnnotations = remember(pdfAnnotations, editOps.size) {
        val journalItems = editOps.map {
            AnnotationSummary(
                id = it.id,
                pageIndex = it.pageIndex,
                typeLabel = it.kind.name.replace('_', ' '),
                previewText = it.text.ifBlank { it.originalText.ifBlank { "Markup overlay" } },
                fromJournal = true
            )
        }
        journalItems + pdfAnnotations
    }

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Row(modifier = Modifier.fillMaxSize().background(colors.readerCanvas)) {
        // Persistent side panel on tablets / foldables
        if (isTabletWidth && showTabletPanel && pageCount > 0) {
            Box(
                modifier = Modifier
                    .width(300.dp)
                    .fillMaxHeight()
                    .background(colors.surfaceElevated)
                    .border(width = 1.dp, color = colors.hairline)
                    .padding(top = topInset + PrismSpacing.xs)
            ) {
                ReaderNavigatorContent(
                    activeTab = sheetTab,
                    onSelectTab = { sheetTab = it },
                    engine = engine,
                    pageCount = pageCount,
                    currentPage = currentPage,
                    bookmarks = bookmarks,
                    annotations = combinedAnnotations,
                    searchQuery = searchQuery,
                    searchResults = searchResults,
                    isSearching = isSearching,
                    onSearchQueryChange = { searchQuery = it },
                    onExecuteSearch = {
                        searchJob?.cancel()
                        isSearching = true
                        searchJob = scope.launch {
                            searchResults = runCatching {
                                PdfSearchEngine.search(activeFile, searchQuery, activePassword)
                            }.getOrDefault(emptyList())
                            isSearching = false
                        }
                    },
                    onJumpToPage = { p -> scope.launch { listState.animateScrollToItem(p) } },
                    onRotatePage = { pageIdx ->
                        scope.launch {
                            val out = File(FileHelpers.tempWorkDir(context), "rot_${System.currentTimeMillis()}.pdf")
                            runCatching {
                                PdfBoxEngine.rotatePages(activeFile, 90, "selected", setOf(pageIdx), out)
                                activeFile = out
                                onDocumentReplaced(out, displayName)
                            }.onFailure {
                                snackbarHostState.showSnackbar("Rotate failed: ${it.message}")
                            }
                        }
                    },
                    onDeletePage = { pageIdx ->
                        scope.launch {
                            val out = File(FileHelpers.tempWorkDir(context), "del_${System.currentTimeMillis()}.pdf")
                            runCatching {
                                PdfBoxEngine.deletePages(activeFile, setOf(pageIdx), out)
                                activeFile = out
                                onDocumentReplaced(out, displayName)
                            }.onFailure {
                                snackbarHostState.showSnackbar("Delete failed: ${it.message}")
                            }
                        }
                    },
                    onDeleteJournalAnnotation = { id ->
                        editOps.removeAll { it.id == id }
                        persistJournal()
                    },
                    onClose = { showTabletPanel = false },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        // Main reader viewport
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxHeight()) {
            val density = LocalDensity.current
            val viewportWidthPx = with(density) { maxWidth.toPx() }.toInt().coerceIn(360, 1800)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(hazeState)
                    .pointerInput(activeTool) {
                        if (activeTool == ActiveTool.VIEW) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (zoomScale * zoom).coerceIn(1f, 4f)
                                zoomScale = nextScale
                                panOffset = if (nextScale <= 1.02f) {
                                    Offset.Zero
                                } else {
                                    val maxX = (size.width * (nextScale - 1f)) / 2f
                                    val maxY = (size.height * (nextScale - 1f)) / 2f
                                    Offset(
                                        (panOffset.x + pan.x).coerceIn(-maxX, maxX),
                                        (panOffset.y + pan.y).coerceIn(-maxY, maxY)
                                    )
                                }
                            }
                        }
                    }
            ) {
                when {
                    isLoading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator(color = colors.accent)
                                Spacer(Modifier.height(PrismSpacing.xs))
                                Text("Opening document...", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                            }
                        }
                    }
                    loadError != null -> {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(PrismSpacing.lg),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = colors.danger, modifier = Modifier.size(40.dp))
                                Spacer(Modifier.height(PrismSpacing.xs))
                                Text("Could not open PDF", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)
                                Spacer(Modifier.height(4.dp))
                                Text(loadError.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                                Spacer(Modifier.height(PrismSpacing.md))
                                TextButton(onClick = onClose) { Text("Back to Home") }
                            }
                        }
                    }
                    else -> {
                        LazyColumn(
                            state = listState,
                            userScrollEnabled = zoomScale <= 1.05f && activeTool != ActiveTool.INK,
                            contentPadding = PaddingValues(
                                top = topInset + 72.dp,
                                bottom = bottomInset + 104.dp,
                                start = 12.dp,
                                end = 12.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = zoomScale
                                    scaleY = zoomScale
                                    translationX = panOffset.x
                                    translationY = panOffset.y
                                }
                        ) {
                            items(pageCount, key = { it }) { pageIdx ->
                                val pageOps = editOps.filter { it.pageIndex == pageIdx }
                                PdfPageCard(
                                    engine = engine,
                                    pageIndex = pageIdx,
                                    targetWidthPx = viewportWidthPx,
                                    pageOps = pageOps,
                                    activeInkPoints = if (activeInkPage == pageIdx) activeInkPoints else emptyList(),
                                    activeInkColor = inkColor,
                                    activeTool = activeTool,
                                    onSingleTap = { normX, normY ->
                                        when (activeTool) {
                                            ActiveTool.VIEW -> chromeVisible = !chromeVisible
                                            ActiveTool.TEXT_EDIT -> {
                                                scope.launch {
                                                    val blocks = PdfSearchEngine.detectTextBlocks(activeFile, pageIdx, activePassword)
                                                    val hit = blocks.firstOrNull {
                                                        normX in (it.left - 0.03f)..(it.right + 0.03f) &&
                                                            normY in (it.top - 0.02f)..(it.bottom + 0.02f)
                                                    }
                                                    if (hit != null) {
                                                        dialogTextDraft = hit.text
                                                        pendingTextEdit = pageIdx to hit
                                                    } else {
                                                        dialogTextDraft = ""
                                                        pendingTextAdd = Triple(pageIdx, normX, normY)
                                                    }
                                                }
                                            }
                                            ActiveTool.TEXT_ADD -> {
                                                dialogTextDraft = ""
                                                pendingTextAdd = Triple(pageIdx, normX, normY)
                                            }
                                            ActiveTool.NOTE -> {
                                                dialogTextDraft = ""
                                                pendingNote = Triple(pageIdx, normX, normY)
                                            }
                                            ActiveTool.HIGHLIGHT -> {
                                                pushEdit(
                                                    PdfEditOp(
                                                        id = UUID.randomUUID().toString(),
                                                        pageIndex = pageIdx,
                                                        kind = EditOpKind.HIGHLIGHT,
                                                        left = (normX - 0.16f).coerceIn(0.02f, 0.85f),
                                                        top = (normY - 0.015f).coerceIn(0.02f, 0.94f),
                                                        right = (normX + 0.16f).coerceIn(0.15f, 0.98f),
                                                        bottom = (normY + 0.015f).coerceIn(0.05f, 0.98f),
                                                        colorHex = highlightColor,
                                                        opacity = 0.4f
                                                    )
                                                )
                                            }
                                            ActiveTool.UNDERLINE -> {
                                                pushEdit(
                                                    PdfEditOp(
                                                        id = UUID.randomUUID().toString(),
                                                        pageIndex = pageIdx,
                                                        kind = EditOpKind.UNDERLINE,
                                                        left = (normX - 0.14f).coerceIn(0.02f, 0.85f),
                                                        top = (normY - 0.01f).coerceIn(0.02f, 0.94f),
                                                        right = (normX + 0.14f).coerceIn(0.15f, 0.98f),
                                                        bottom = (normY + 0.012f).coerceIn(0.05f, 0.98f),
                                                        colorHex = inkColor
                                                    )
                                                )
                                            }
                                            ActiveTool.STRIKEOUT -> {
                                                pushEdit(
                                                    PdfEditOp(
                                                        id = UUID.randomUUID().toString(),
                                                        pageIndex = pageIdx,
                                                        kind = EditOpKind.STRIKEOUT,
                                                        left = (normX - 0.14f).coerceIn(0.02f, 0.85f),
                                                        top = (normY - 0.01f).coerceIn(0.02f, 0.94f),
                                                        right = (normX + 0.14f).coerceIn(0.15f, 0.98f),
                                                        bottom = (normY + 0.01f).coerceIn(0.05f, 0.98f),
                                                        colorHex = 0xFFDC2626L
                                                    )
                                                )
                                            }
                                            ActiveTool.WHITEOUT -> {
                                                pushEdit(
                                                    PdfEditOp(
                                                        id = UUID.randomUUID().toString(),
                                                        pageIndex = pageIdx,
                                                        kind = EditOpKind.WHITEOUT,
                                                        left = (normX - 0.12f).coerceIn(0.02f, 0.88f),
                                                        top = (normY - 0.02f).coerceIn(0.02f, 0.94f),
                                                        right = (normX + 0.12f).coerceIn(0.12f, 0.98f),
                                                        bottom = (normY + 0.02f).coerceIn(0.06f, 0.98f),
                                                        bgColorHex = 0xFFFFFFFFL
                                                    )
                                                )
                                            }
                                            ActiveTool.RECT -> {
                                                pushEdit(
                                                    PdfEditOp(
                                                        id = UUID.randomUUID().toString(),
                                                        pageIndex = pageIdx,
                                                        kind = EditOpKind.RECT,
                                                        left = (normX - 0.12f).coerceIn(0.02f, 0.85f),
                                                        top = (normY - 0.05f).coerceIn(0.02f, 0.9f),
                                                        right = (normX + 0.12f).coerceIn(0.15f, 0.98f),
                                                        bottom = (normY + 0.05f).coerceIn(0.08f, 0.98f),
                                                        colorHex = inkColor
                                                    )
                                                )
                                            }
                                            ActiveTool.ELLIPSE -> {
                                                pushEdit(
                                                    PdfEditOp(
                                                        id = UUID.randomUUID().toString(),
                                                        pageIndex = pageIdx,
                                                        kind = EditOpKind.ELLIPSE,
                                                        left = (normX - 0.1f).coerceIn(0.02f, 0.85f),
                                                        top = (normY - 0.05f).coerceIn(0.02f, 0.9f),
                                                        right = (normX + 0.1f).coerceIn(0.15f, 0.98f),
                                                        bottom = (normY + 0.05f).coerceIn(0.08f, 0.98f),
                                                        colorHex = inkColor
                                                    )
                                                )
                                            }
                                            ActiveTool.ARROW -> {
                                                pushEdit(
                                                    PdfEditOp(
                                                        id = UUID.randomUUID().toString(),
                                                        pageIndex = pageIdx,
                                                        kind = EditOpKind.ARROW,
                                                        left = (normX - 0.1f).coerceIn(0.02f, 0.85f),
                                                        top = (normY - 0.04f).coerceIn(0.02f, 0.9f),
                                                        right = (normX + 0.1f).coerceIn(0.15f, 0.98f),
                                                        bottom = (normY + 0.04f).coerceIn(0.08f, 0.98f),
                                                        colorHex = inkColor
                                                    )
                                                )
                                            }
                                            ActiveTool.STAMP -> {
                                                pushEdit(
                                                    PdfEditOp(
                                                        id = UUID.randomUUID().toString(),
                                                        pageIndex = pageIdx,
                                                        kind = EditOpKind.STAMP,
                                                        left = (normX - 0.12f).coerceIn(0.02f, 0.72f),
                                                        top = (normY - 0.025f).coerceIn(0.02f, 0.92f),
                                                        right = (normX + 0.12f).coerceIn(0.24f, 0.98f),
                                                        bottom = (normY + 0.025f).coerceIn(0.07f, 0.98f),
                                                        text = "APPROVED",
                                                        colorHex = 0xFF15803DL,
                                                        fontSizeSp = 12f
                                                    )
                                                )
                                            }
                                            ActiveTool.INK -> Unit
                                        }
                                    },
                                    onDoubleTap = {
                                        if (zoomScale > 1.2f) {
                                            zoomScale = 1f
                                            panOffset = Offset.Zero
                                        } else {
                                            zoomScale = 2.2f
                                        }
                                    },
                                    onInkStart = { x, y ->
                                        activeInkPage = pageIdx
                                        activeInkPoints = listOf(PointNorm(x, y))
                                    },
                                    onInkMove = { x, y ->
                                        if (activeInkPage == pageIdx) {
                                            activeInkPoints = activeInkPoints + PointNorm(x, y)
                                        }
                                    },
                                    onInkEnd = {
                                        if (activeInkPage == pageIdx && activeInkPoints.size >= 2) {
                                            pushEdit(
                                                PdfEditOp(
                                                    id = UUID.randomUUID().toString(),
                                                    pageIndex = pageIdx,
                                                    kind = EditOpKind.INK,
                                                    points = activeInkPoints,
                                                    colorHex = inkColor,
                                                    strokeWidth = 2.8f
                                                )
                                            )
                                        }
                                        activeInkPoints = emptyList()
                                        activeInkPage = -1
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Subtle top scrim so scrolled PDF text never clashes with system status bar icons
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(topInset + 16.dp)
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            colors = listOf(colors.readerCanvas.copy(alpha = 0.90f), colors.readerCanvas.copy(alpha = 0f))
                        )
                    )
            )

            // Floating glass Top Bar (auto-hides on read/scroll)
            androidx.compose.animation.AnimatedVisibility(
                visible = chromeVisible,
                enter = if (caps.reducedMotion) fadeIn() else slideInVertically(PrismMotion.fluidSpring()) { -it } + fadeIn(),
                exit = if (caps.reducedMotion) fadeOut() else slideOutVertically(PrismMotion.fluidSpring()) { -it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = topInset + PrismSpacing.xs, start = PrismSpacing.sm, end = PrismSpacing.sm)
            ) {
                GlassTopBarContainer(hazeState = hazeState) {
                    GlassIconButton(
                        icon = Icons.Rounded.ArrowBack,
                        contentDescription = "Back to Home",
                        onClick = onClose
                    )
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text(
                            text = displayName + if (hasUnsavedEdits) " •" else "",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (pageCount > 0) "Page ${currentPage + 1} of $pageCount" else "Loading...",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textSecondary
                        )
                    }
                    if (editOps.isNotEmpty() || redoStack.isNotEmpty()) {
                        GlassIconButton(
                            icon = Icons.Rounded.Undo,
                            contentDescription = "Undo edit",
                            enabled = editOps.isNotEmpty(),
                            onClick = {
                                if (editOps.isNotEmpty()) {
                                    val last = editOps.removeAt(editOps.lastIndex)
                                    redoStack.add(last)
                                    persistJournal()
                                }
                            }
                        )
                    }
                    GlassIconButton(
                        icon = Icons.Rounded.Search,
                        contentDescription = "Search document",
                        onClick = {
                            sheetTab = ReaderSheetTab.SEARCH
                            if (isTabletWidth) showTabletPanel = true else showSheet = true
                        }
                    )
                    GlassIconButton(
                        icon = Icons.Rounded.GridView,
                        contentDescription = "Pages and bookmarks",
                        onClick = {
                            sheetTab = ReaderSheetTab.THUMBNAILS
                            if (isTabletWidth) showTabletPanel = !showTabletPanel else showSheet = true
                        }
                    )
                    GlassIconButton(
                        icon = Icons.Rounded.Save,
                        contentDescription = "Save PDF",
                        enabled = !isSaving && pageCount > 0,
                        tint = if (hasUnsavedEdits) colors.accent else null,
                        onClick = { saveAsLauncher.launch(displayName.ifBlank { "edited.pdf" }) }
                    )
                }
            }

            // Floating Morphing Bottom Dock (Annotate, Edit, Pages, Sign, Share)
            androidx.compose.animation.AnimatedVisibility(
                visible = chromeVisible && pageCount > 0,
                enter = if (caps.reducedMotion) fadeIn() else slideInVertically(PrismMotion.fluidSpring()) { it } + fadeIn(),
                exit = if (caps.reducedMotion) fadeOut() else slideOutVertically(PrismMotion.fluidSpring()) { it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomInset + PrismSpacing.sm, start = PrismSpacing.sm, end = PrismSpacing.sm)
            ) {
                GlassPillDock(hazeState = hazeState) {
                    AnimatedContent(
                        targetState = dockMode,
                        transitionSpec = {
                            fadeIn() togetherWith fadeOut()
                        },
                        label = "morphDock"
                    ) { mode ->
                        when (mode) {
                            DockMode.NONE -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    DockActionItem(
                                        icon = Icons.Rounded.Draw,
                                        label = "Annotate",
                                        selected = false,
                                        onClick = { dockMode = DockMode.ANNOTATE }
                                    )
                                    DockActionItem(
                                        icon = Icons.Rounded.Edit,
                                        label = "Edit",
                                        selected = false,
                                        onClick = { dockMode = DockMode.EDIT }
                                    )
                                    DockActionItem(
                                        icon = Icons.Rounded.Layers,
                                        label = "Pages",
                                        selected = false,
                                        onClick = {
                                            sheetTab = ReaderSheetTab.THUMBNAILS
                                            if (isTabletWidth) showTabletPanel = true else showSheet = true
                                        }
                                    )
                                    DockActionItem(
                                        icon = Icons.Rounded.HistoryEdu,
                                        label = "Sign",
                                        selected = false,
                                        onClick = { showSignatureDialog = true }
                                    )
                                    DockActionItem(
                                        icon = Icons.Rounded.Share,
                                        label = "Share",
                                        selected = false,
                                        onClick = {
                                            scope.launch {
                                                val shareTarget = if (editOps.isNotEmpty()) {
                                                    val out = File(FileHelpers.outputDir(context), FileHelpers.sanitizeFilename(displayName))
                                                    runCatching {
                                                        PdfBoxEngine.applyEdits(activeFile, out, editOps.toList(), activePassword)
                                                    }.getOrDefault(activeFile)
                                                } else activeFile
                                                FileHelpers.shareFile(context, shareTarget)
                                            }
                                        }
                                    )
                                }
                            }

                            DockMode.ANNOTATE -> {
                                LazyRow(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    item {
                                        GlassIconButton(
                                            icon = Icons.Rounded.Close,
                                            contentDescription = "Exit annotate mode",
                                            onClick = {
                                                activeTool = ActiveTool.VIEW
                                                dockMode = DockMode.NONE
                                            }
                                        )
                                    }
                                    item {
                                        DockActionItem(Icons.Rounded.Highlight, "Highlight", activeTool == ActiveTool.HIGHLIGHT, { activeTool = ActiveTool.HIGHLIGHT })
                                    }
                                    item {
                                        DockActionItem(Icons.Rounded.FormatUnderlined, "Underline", activeTool == ActiveTool.UNDERLINE, { activeTool = ActiveTool.UNDERLINE })
                                    }
                                    item {
                                        DockActionItem(Icons.Rounded.StrikethroughS, "Strike", activeTool == ActiveTool.STRIKEOUT, { activeTool = ActiveTool.STRIKEOUT })
                                    }
                                    item {
                                        DockActionItem(Icons.Rounded.Gesture, "Ink", activeTool == ActiveTool.INK, { activeTool = ActiveTool.INK })
                                    }
                                    item {
                                        DockActionItem(Icons.Rounded.Comment, "Note", activeTool == ActiveTool.NOTE, { activeTool = ActiveTool.NOTE })
                                    }
                                    item {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 6.dp),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            listOf(0xFF0A66D6L, 0xFFDC2626L, 0xFF15803DL, 0xFF0F172AL).forEach { hex ->
                                                Box(
                                                    modifier = Modifier
                                                        .size(22.dp)
                                                        .clip(CircleShape)
                                                        .background(Color(hex))
                                                        .border(
                                                            width = if (inkColor == hex) 2.dp else 1.dp,
                                                            color = if (inkColor == hex) colors.textPrimary else Color.Transparent,
                                                            shape = CircleShape
                                                        )
                                                        .clickable { inkColor = hex }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            DockMode.EDIT -> {
                                LazyRow(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    item {
                                        GlassIconButton(
                                            icon = Icons.Rounded.Close,
                                            contentDescription = "Exit edit mode",
                                            onClick = {
                                                activeTool = ActiveTool.VIEW
                                                dockMode = DockMode.NONE
                                            }
                                        )
                                    }
                                    item {
                                        DockActionItem(Icons.Rounded.TextFields, "Edit Text", activeTool == ActiveTool.TEXT_EDIT, { activeTool = ActiveTool.TEXT_EDIT })
                                    }
                                    item {
                                        DockActionItem(Icons.Rounded.Title, "Add Text", activeTool == ActiveTool.TEXT_ADD, { activeTool = ActiveTool.TEXT_ADD })
                                    }
                                    item {
                                        DockActionItem(Icons.Rounded.AutoFixNormal, "Whiteout", activeTool == ActiveTool.WHITEOUT, { activeTool = ActiveTool.WHITEOUT })
                                    }
                                    item {
                                        DockActionItem(Icons.Rounded.CropSquare, "Rect", activeTool == ActiveTool.RECT, { activeTool = ActiveTool.RECT })
                                    }
                                    item {
                                        DockActionItem(Icons.Rounded.Circle, "Ellipse", activeTool == ActiveTool.ELLIPSE, { activeTool = ActiveTool.ELLIPSE })
                                    }
                                    item {
                                        DockActionItem(Icons.Rounded.NorthEast, "Arrow", activeTool == ActiveTool.ARROW, { activeTool = ActiveTool.ARROW })
                                    }
                                    item {
                                        DockActionItem(Icons.Rounded.Verified, "Stamp", activeTool == ActiveTool.STAMP, { activeTool = ActiveTool.STAMP })
                                    }
                                }
                            }

                            DockMode.PAGES -> Unit
                        }
                    }
                }
            }

            // Active tool subtle hint pill
            androidx.compose.animation.AnimatedVisibility(
                visible = activeTool != ActiveTool.VIEW && chromeVisible,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = topInset + 72.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(PrismShapes.pill)
                        .background(colors.accent)
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = when (activeTool) {
                            ActiveTool.TEXT_EDIT -> "Tap existing text to edit inline"
                            ActiveTool.INK -> "Draw directly on the page"
                            else -> "${activeTool.name.replace('_', ' ')} — tap page to place"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onAccent
                    )
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = bottomInset + 84.dp)
            )
        }
    }

    // Draggable phone bottom sheet (Thumbnails, Bookmarks, Search, Comments)
    if (showSheet && !isTabletWidth) {
        ReaderNavigatorSheet(
            activeTab = sheetTab,
            onSelectTab = { sheetTab = it },
            engine = engine,
            pageCount = pageCount,
            currentPage = currentPage,
            bookmarks = bookmarks,
            annotations = combinedAnnotations,
            searchQuery = searchQuery,
            searchResults = searchResults,
            isSearching = isSearching,
            onSearchQueryChange = { searchQuery = it },
            onExecuteSearch = {
                searchJob?.cancel()
                isSearching = true
                searchJob = scope.launch {
                    searchResults = runCatching {
                        PdfSearchEngine.search(activeFile, searchQuery, activePassword)
                    }.getOrDefault(emptyList())
                    isSearching = false
                }
            },
            onJumpToPage = { p -> scope.launch { listState.animateScrollToItem(p) } },
            onRotatePage = { pageIdx ->
                scope.launch {
                    val out = File(FileHelpers.tempWorkDir(context), "rot_${System.currentTimeMillis()}.pdf")
                    runCatching {
                        PdfBoxEngine.rotatePages(activeFile, 90, "selected", setOf(pageIdx), out)
                        activeFile = out
                        onDocumentReplaced(out, displayName)
                    }
                }
            },
            onDeletePage = { pageIdx ->
                scope.launch {
                    val out = File(FileHelpers.tempWorkDir(context), "del_${System.currentTimeMillis()}.pdf")
                    runCatching {
                        PdfBoxEngine.deletePages(activeFile, setOf(pageIdx), out)
                        activeFile = out
                        onDocumentReplaced(out, displayName)
                    }
                }
            },
            onDeleteJournalAnnotation = { id ->
                editOps.removeAll { it.id == id }
                persistJournal()
            },
            onDismiss = { showSheet = false }
        )
    }

    // Signature dialog
    if (showSignatureDialog) {
        SignaturePadDialog(
            savedSignatures = savedSignatures,
            onDismiss = { showSignatureDialog = false },
            onDeleteSignature = onDeleteSignature,
            onUseSignature = { sig, shouldPersist ->
                if (shouldPersist) onSaveSignature(sig)
                val firstStroke = sig.pathPoints.flatten()
                val mappedPoints = if (firstStroke.isNotEmpty()) {
                    firstStroke.map { PointNorm(0.55f + it.x * 0.34f, 0.72f + it.y * 0.14f) }
                } else emptyList()
                pushEdit(
                    PdfEditOp(
                        id = UUID.randomUUID().toString(),
                        pageIndex = currentPage,
                        kind = EditOpKind.SIGNATURE,
                        left = 0.55f,
                        top = 0.74f,
                        right = 0.90f,
                        bottom = 0.86f,
                        text = sig.typedText,
                        fontSizeSp = 22f,
                        colorHex = sig.colorHex,
                        strokeWidth = 2.6f,
                        points = mappedPoints
                    )
                )
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                showSignatureDialog = false
                scope.launch { snackbarHostState.showSnackbar("Signature placed on page ${currentPage + 1}.") }
            }
        )
    }

    // Sejda-style inline text edit dialog
    pendingTextEdit?.let { (pageIdx, block) ->
        AlertDialog(
            onDismissRequest = { pendingTextEdit = null },
            title = { Text("Edit text (${block.fontName.substringAfter('+').take(18)})") },
            text = {
                OutlinedTextField(
                    value = dialogTextDraft,
                    onValueChange = { dialogTextDraft = it },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pushEdit(
                        PdfEditOp(
                            id = UUID.randomUUID().toString(),
                            pageIndex = pageIdx,
                            kind = EditOpKind.TEXT_REPLACE,
                            left = block.left,
                            top = block.top,
                            right = block.right,
                            bottom = block.bottom,
                            text = dialogTextDraft,
                            originalText = block.text,
                            fontSizeSp = block.fontSizePt,
                            colorHex = 0xFF0F172AL,
                            bgColorHex = 0xFFFFFFFFL
                        )
                    )
                    pendingTextEdit = null
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { pendingTextEdit = null }) { Text("Cancel") }
            }
        )
    }

    pendingTextAdd?.let { (pageIdx, nx, ny) ->
        AlertDialog(
            onDismissRequest = { pendingTextAdd = null },
            title = { Text("Add text") },
            text = {
                OutlinedTextField(
                    value = dialogTextDraft,
                    onValueChange = { dialogTextDraft = it },
                    placeholder = { Text("Type text to insert...") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (dialogTextDraft.isNotBlank()) {
                        pushEdit(
                            PdfEditOp(
                                id = UUID.randomUUID().toString(),
                                pageIndex = pageIdx,
                                kind = EditOpKind.TEXT_ADD,
                                left = nx.coerceIn(0.03f, 0.8f),
                                top = ny.coerceIn(0.03f, 0.9f),
                                right = (nx + 0.35f).coerceAtMost(0.98f),
                                bottom = (ny + 0.05f).coerceAtMost(0.97f),
                                text = dialogTextDraft,
                                fontSizeSp = 13f,
                                colorHex = inkColor
                            )
                        )
                    }
                    pendingTextAdd = null
                }) { Text("Insert") }
            },
            dismissButton = {
                TextButton(onClick = { pendingTextAdd = null }) { Text("Cancel") }
            }
        )
    }

    pendingNote?.let { (pageIdx, nx, ny) ->
        AlertDialog(
            onDismissRequest = { pendingNote = null },
            title = { Text("Add sticky note") },
            text = {
                OutlinedTextField(
                    value = dialogTextDraft,
                    onValueChange = { dialogTextDraft = it },
                    placeholder = { Text("Comment or note...") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pushEdit(
                        PdfEditOp(
                            id = UUID.randomUUID().toString(),
                            pageIndex = pageIdx,
                            kind = EditOpKind.NOTE,
                            left = nx.coerceIn(0.03f, 0.9f),
                            top = ny.coerceIn(0.03f, 0.9f),
                            right = (nx + 0.06f).coerceAtMost(0.98f),
                            bottom = (ny + 0.06f).coerceAtMost(0.98f),
                            text = dialogTextDraft,
                            colorHex = 0xFFFDE047L
                        )
                    )
                    pendingNote = null
                }) { Text("Add note") }
            },
            dismissButton = {
                TextButton(onClick = { pendingNote = null }) { Text("Cancel") }
            }
        )
    }

    if (passwordPromptVisible) {
        AlertDialog(
            onDismissRequest = {
                passwordPromptVisible = false
                onClose()
            },
            title = { Text("Password protected PDF") },
            text = {
                OutlinedTextField(
                    value = passwordDraft,
                    onValueChange = { passwordDraft = it },
                    label = { Text("Enter password") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    activePassword = passwordDraft
                    passwordPromptVisible = false
                    scope.launch {
                        val unlocked = File(FileHelpers.tempWorkDir(context), "unlocked_${System.currentTimeMillis()}.pdf")
                        runCatching {
                            PdfBoxEngine.unlockPdf(activeFile, unlocked, passwordDraft)
                            activeFile = unlocked
                        }.onFailure {
                            loadError = "Incorrect password or unsupported encryption."
                        }
                    }
                }) { Text("Unlock") }
            },
            dismissButton = {
                TextButton(onClick = {
                    passwordPromptVisible = false
                    onClose()
                }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun PdfPageCard(
    engine: PdfRenderEngine?,
    pageIndex: Int,
    targetWidthPx: Int,
    pageOps: List<PdfEditOp>,
    activeInkPoints: List<PointNorm>,
    activeInkColor: Long,
    activeTool: ActiveTool,
    onSingleTap: (Float, Float) -> Unit,
    onDoubleTap: () -> Unit,
    onInkStart: (Float, Float) -> Unit,
    onInkMove: (Float, Float) -> Unit,
    onInkEnd: () -> Unit
) {
    val colors = PrismTheme.colors
    var bitmap by remember(engine, pageIndex, targetWidthPx) { mutableStateOf<Bitmap?>(null) }
    var cardSize by remember { mutableStateOf(IntSize(1, 1)) }
    val aspect = remember(engine, pageIndex) {
        engine?.getPageSize(pageIndex)?.aspectRatio ?: 0.77f
    }

    LaunchedEffect(engine, pageIndex, targetWidthPx) {
        bitmap = engine?.renderPage(pageIndex, targetWidthPx, isThumbnail = false)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspect.coerceIn(0.4f, 2.2f))
            .shadow(elevation = 4.dp, shape = PrismShapes.thumb, ambientColor = colors.pageShadowColor, spotColor = colors.pageShadowColor)
            .clip(PrismShapes.thumb)
            .background(Color.White)
            .onSizeChanged { cardSize = it }
            .pointerInput(activeTool) {
                if (activeTool == ActiveTool.INK) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            onInkStart(
                                (offset.x / cardSize.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                (offset.y / cardSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            )
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            onInkMove(
                                (change.position.x / cardSize.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                (change.position.y / cardSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            )
                        },
                        onDragEnd = { onInkEnd() }
                    )
                } else {
                    detectTapGestures(
                        onTap = { offset ->
                            onSingleTap(
                                (offset.x / cardSize.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                (offset.y / cardSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                            )
                        },
                        onDoubleTap = { onDoubleTap() }
                    )
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val current = bitmap
        if (current != null && !current.isRecycled) {
            Image(
                bitmap = current.asImageBitmap(),
                contentDescription = "Page ${pageIndex + 1}",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )
        }
        PageEditOverlayCanvas(
            ops = pageOps,
            activeInkPoints = activeInkPoints,
            activeInkColor = activeInkColor,
            modifier = Modifier.fillMaxSize()
        )
    }
}
