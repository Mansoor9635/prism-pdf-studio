package com.prismpdf.studio.ui.reader

import android.graphics.Bitmap
import androidx.activity.compose.PredictiveBackHandler
import kotlin.coroutines.cancellation.CancellationException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.prismpdf.studio.PrismPdfApp
import com.prismpdf.studio.core.theme.PrismMotion
import com.prismpdf.studio.core.theme.PrismShapes
import com.prismpdf.studio.core.theme.PrismSpacing
import com.prismpdf.studio.core.theme.PrismTheme
import com.prismpdf.studio.ui.components.PrismIconButton
import com.prismpdf.studio.ui.components.ReaderDocumentInfoDialog
import com.prismpdf.studio.ui.components.SaveStatusIndicator
import com.prismpdf.studio.ui.components.WorkspaceBottomBar
import com.prismpdf.studio.ui.components.WorkspaceHeader
import com.prismpdf.studio.ui.components.WorkspaceSaveState
import com.prismpdf.studio.ui.components.WorkspaceSearchBar
import com.prismpdf.studio.ui.components.WorkspaceToolAction
import com.prismpdf.studio.ui.components.prismTextFieldColors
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

enum class DockMode {
    NONE,
    ANNOTATE,
    EDIT,
    PAGES,
    SIGN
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
    startInTextEditMode: Boolean = false,
    startInSignMode: Boolean = false,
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
    var dockMode by remember {
        mutableStateOf(
            when {
                startInSignMode -> DockMode.SIGN
                startInTextEditMode -> DockMode.EDIT
                else -> DockMode.NONE
            }
        )
    }
    var activeTool by remember { mutableStateOf(if (startInTextEditMode) ActiveTool.TEXT_EDIT else ActiveTool.VIEW) }
    var inkColor by remember { mutableLongStateOf(0xFF0A66D6L) }
    var highlightColor by remember { mutableLongStateOf(0xFFFFEB3BL) }
    var strokeWidthPt by remember { mutableFloatStateOf(2.8f) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showDocInfo by remember { mutableStateOf(false) }
    var searchBarOpen by remember { mutableStateOf(false) }
    var activeSearchIdx by remember { mutableIntStateOf(0) }
    var saveFailed by remember { mutableStateOf(false) }
    var showPageBadge by remember { mutableStateOf(false) }

    var zoomScale by remember { mutableFloatStateOf(1f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }
    var showZoomBadge by remember { mutableStateOf(false) }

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

    fun persistJournal() {
        hasUnsavedEdits = editOps.isNotEmpty()
        if (hasUnsavedEdits) saveFailed = false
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

    // Live Sejda-style direct on-page inline text editor state
    var inlineEditor by remember { mutableStateOf<InlineTextEditorState?>(null) }
    var detectedBlocksByPage by remember(activeFile) { mutableStateOf<Map<Int, List<DetectedTextBlock>>>(emptyMap()) }
    var pendingNote by remember { mutableStateOf<Triple<Int, Float, Float>?>(null) }
    var dialogTextDraft by remember { mutableStateOf("") }
    var isSaving by remember { mutableStateOf(false) }
    var savedFlash by remember { mutableStateOf(false) }
    var zoomAnimJob by remember { mutableStateOf<Job?>(null) }

    fun commitInlineEditor() {
        val state = inlineEditor ?: return
        val op = PdfEditOp(
            id = state.existingOpId ?: UUID.randomUUID().toString(),
            pageIndex = state.pageIndex,
            kind = if (state.isReplace) EditOpKind.TEXT_REPLACE else EditOpKind.TEXT_ADD,
            left = state.left,
            top = state.top,
            right = state.right,
            bottom = state.bottom,
            text = state.text,
            originalText = state.originalText,
            fontSizeSp = state.fontSizePt,
            colorHex = state.colorHex,
            bgColorHex = state.bgColorHex,
            pageWidthPt = state.pageWidthPt,
            fontFamily = state.fontFamily,
            fontDisplayName = state.fontDisplayName,
            bold = state.bold,
            italic = state.italic,
            baselineNorm = state.baselineNorm
        )
        val existingIdx = editOps.indexOfFirst { it.id == op.id }
        if (existingIdx >= 0) {
            if (!state.isReplace && state.text.isBlank()) {
                editOps.removeAt(existingIdx)
            } else {
                editOps[existingIdx] = op
            }
            redoStack.clear()
            persistJournal()
        } else if (state.isReplace || state.text.isNotBlank()) {
            pushEdit(op)
        }
        inlineEditor = null
    }

    fun deleteInlineEditorTarget() {
        val state = inlineEditor ?: return
        if (state.isReplace) {
            // Erase original PDF text cleanly with sampled background cover
            val op = PdfEditOp(
                id = state.existingOpId ?: UUID.randomUUID().toString(),
                pageIndex = state.pageIndex,
                kind = EditOpKind.TEXT_REPLACE,
                left = state.left,
                top = state.top,
                right = state.right,
                bottom = state.bottom,
                text = "",
                originalText = state.originalText,
                fontSizeSp = state.fontSizePt,
                colorHex = state.colorHex,
                bgColorHex = state.bgColorHex,
                pageWidthPt = state.pageWidthPt,
                fontFamily = state.fontFamily,
                fontDisplayName = state.fontDisplayName,
                bold = state.bold,
                italic = state.italic,
                baselineNorm = state.baselineNorm
            )
            val idx = editOps.indexOfFirst { it.id == op.id }
            if (idx >= 0) editOps[idx] = op else editOps.add(op)
            redoStack.clear()
            persistJournal()
        } else if (state.existingOpId != null) {
            editOps.removeAll { it.id == state.existingOpId }
            persistJournal()
        }
        inlineEditor = null
    }

    // Prefetch detected text spans for visible page(s) whenever Edit Text mode is active
    LaunchedEffect(activeTool, currentPage, activeFile, activePassword, pageCount) {
        if (activeTool == ActiveTool.TEXT_EDIT && pageCount > 0) {
            val targets = listOf(currentPage, currentPage + 1).filter { it in 0 until pageCount }
            targets.forEach { p ->
                if (!detectedBlocksByPage.containsKey(p)) {
                    withContext(Dispatchers.IO) {
                        (context.applicationContext as? PrismPdfApp)?.ensurePdfBoxInitialized()
                    }
                    val blocks = PdfSearchEngine.detectTextBlocks(activeFile, p, activePassword)
                    detectedBlocksByPage = detectedBlocksByPage + (p to blocks)
                }
            }
        }
    }

    // Document metadata panels
    var bookmarks by remember { mutableStateOf<List<BookmarkItem>>(emptyList()) }
    var pdfAnnotations by remember { mutableStateOf<List<AnnotationSummary>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<SearchMatch>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var searchJob by remember { mutableStateOf<Job?>(null) }

    // Export via SAF Save As
    val saveAsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        if (destUri != null) {
            scope.launch {
                isSaving = true
                saveFailed = false
                runCatching {
                    val out = File(FileHelpers.outputDir(context), "edited_${FileHelpers.sanitizeFilename(displayName)}")
                    if (editOps.isNotEmpty()) {
                        withContext(Dispatchers.IO) {
                            (context.applicationContext as? PrismPdfApp)?.ensurePdfBoxInitialized()
                        }
                        PdfBoxEngine.applyEdits(activeFile, out, editOps.toList(), activePassword)
                    } else {
                        activeFile.copyTo(out, overwrite = true)
                    }
                    FileHelpers.copyFileToUri(context, out, destUri)
                    editJournal.clear(docKey)
                    hasUnsavedEdits = false
                    savedFlash = true
                    snackbarHostState.showSnackbar("Saved to device successfully.")
                }.onFailure {
                    saveFailed = true
                    snackbarHostState.showSnackbar("Save failed: ${it.message}")
                }
                isSaving = false
                if (savedFlash) {
                    scope.launch {
                        kotlinx.coroutines.delay(1600L)
                        savedFlash = false
                    }
                }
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
            // Load bookmarks & annotations asynchronously (guarantee PdfBox resource loader ready first)
            launch {
                withContext(Dispatchers.IO) {
                    (context.applicationContext as? PrismPdfApp)?.ensurePdfBoxInitialized()
                }
                bookmarks = PdfSearchEngine.readBookmarks(activeFile, activePassword)
            }
            launch {
                withContext(Dispatchers.IO) {
                    (context.applicationContext as? PrismPdfApp)?.ensurePdfBoxInitialized()
                }
                pdfAnnotations = PdfSearchEngine.readAnnotations(activeFile, activePassword)
            }
        }.onFailure { err ->
            eng.close()
            if (err is SecurityException || err.message?.contains("password", ignoreCase = true) == true) {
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
        engine?.prefetch(currentPage, targetWidthPx = 1080)
        // Debounce last-page persistence so fast scrolling through 500+ pages doesn't thrash flash storage
        kotlinx.coroutines.delay(500L)
        onUpdateLastPage(currentPage)
    }

    // Auto-hide chrome smoothly only in plain reading mode; show contextual page pill only on multi-page PDFs
    LaunchedEffect(listState.isScrollInProgress, activeTool, dockMode, pageCount, inlineEditor) {
        if (listState.isScrollInProgress) {
            if (pageCount > 1) showPageBadge = true
            if (activeTool == ActiveTool.VIEW && dockMode == DockMode.NONE && !searchBarOpen && inlineEditor == null) {
                chromeVisible = false
            }
        } else if (showPageBadge) {
            kotlinx.coroutines.delay(1400L)
            showPageBadge = false
        }
    }

    LaunchedEffect(dockMode, inlineEditor) {
        if (dockMode != DockMode.NONE || inlineEditor != null) {
            chromeVisible = true
        }
    }

    LaunchedEffect(zoomScale) {
        if (zoomScale > 1.02f) {
            showZoomBadge = true
            kotlinx.coroutines.delay(1400L)
            showZoomBadge = false
        } else {
            showZoomBadge = false
        }
    }

    val latestActiveTool by rememberUpdatedState(activeTool)
    val latestInlineEditor by rememberUpdatedState(inlineEditor)

    var backProgress by remember { mutableFloatStateOf(0f) }

    // Predictive back: dismiss inline search/editor/sheets/modes first, animate swipe-back when exiting Reader
    val exitingReader = inlineEditor == null && !showSheet && !searchBarOpen && activeTool == ActiveTool.VIEW && dockMode == DockMode.NONE
    PredictiveBackHandler(enabled = true) { progress ->
        try {
            progress.collect { event ->
                backProgress = if (exitingReader && !caps.reducedMotion) event.progress else 0f
            }
            backProgress = 0f
            when {
                inlineEditor != null -> commitInlineEditor()
                searchBarOpen -> searchBarOpen = false
                showSheet -> showSheet = false
                activeTool != ActiveTool.VIEW -> {
                    activeTool = ActiveTool.VIEW
                    dockMode = DockMode.NONE
                }
                dockMode != DockMode.NONE -> dockMode = DockMode.NONE
                else -> onClose()
            }
        } catch (_: CancellationException) {
            backProgress = 0f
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

    Row(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = backProgress
                if (p > 0f) {
                    val s = 1f - (p * 0.04f)
                    scaleX = s
                    scaleY = s
                    translationX = p * 42f
                }
            }
            .background(colors.readerCanvas)
    ) {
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
                    onJumpToPage = { p ->
                scope.launch {
                    if (caps.reducedMotion) listState.scrollToItem(p) else listState.animateScrollToItem(p)
                }
            },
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

        // Main reader workspace (integrated header -> edge-to-edge PDF canvas -> integrated bottom bar)
        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            val saveStateEnum = when {
                isSaving -> WorkspaceSaveState.SAVING
                saveFailed -> WorkspaceSaveState.FAILED
                hasUnsavedEdits -> WorkspaceSaveState.UNSAVED
                else -> WorkspaceSaveState.SAVED
            }

            // Compact Integrated Header (or inline Search Bar when searching)
            AnimatedVisibility(
                visible = chromeVisible || searchBarOpen,
                enter = if (caps.reducedMotion) fadeIn(tween(0)) else fadeIn(tween(PrismMotion.FastMs, easing = PrismMotion.EaseEnter)),
                exit = if (caps.reducedMotion) fadeOut(tween(0)) else fadeOut(tween(PrismMotion.DirectMs, easing = PrismMotion.EaseExit))
            ) {
                if (searchBarOpen) {
                    val matchLbl = when {
                        isSearching -> ""
                        searchQuery.isBlank() -> ""
                        searchResults.isEmpty() -> "0/0"
                        else -> "${activeSearchIdx + 1}/${searchResults.size}"
                    }
                    WorkspaceSearchBar(
                        query = searchQuery,
                        matchLabel = matchLbl,
                        isSearching = isSearching,
                        canNavigateHits = searchResults.isNotEmpty(),
                        onQueryChange = { q ->
                            searchQuery = q
                            searchJob?.cancel()
                            if (q.isBlank()) {
                                searchResults = emptyList()
                                activeSearchIdx = 0
                            }
                        },
                        onExecuteSearch = {
                            if (searchQuery.isNotBlank()) {
                                searchJob?.cancel()
                                isSearching = true
                                searchJob = scope.launch {
                                    withContext(Dispatchers.IO) {
                                        (context.applicationContext as? PrismPdfApp)?.ensurePdfBoxInitialized()
                                    }
                                    searchResults = runCatching {
                                        PdfSearchEngine.search(activeFile, searchQuery, activePassword)
                                    }.getOrDefault(emptyList())
                                    activeSearchIdx = 0
                                    isSearching = false
                                    searchResults.firstOrNull()?.let { hit ->
                                        if (caps.reducedMotion) listState.scrollToItem(hit.pageIndex)
                                        else listState.animateScrollToItem(hit.pageIndex)
                                    }
                                }
                            }
                        },
                        onPrevHit = {
                            if (searchResults.isNotEmpty()) {
                                activeSearchIdx = if (activeSearchIdx > 0) activeSearchIdx - 1 else searchResults.lastIndex
                                val hit = searchResults[activeSearchIdx]
                                scope.launch {
                                    if (caps.reducedMotion) listState.scrollToItem(hit.pageIndex)
                                    else listState.animateScrollToItem(hit.pageIndex)
                                }
                            }
                        },
                        onNextHit = {
                            if (searchResults.isNotEmpty()) {
                                activeSearchIdx = (activeSearchIdx + 1) % searchResults.size
                                val hit = searchResults[activeSearchIdx]
                                scope.launch {
                                    if (caps.reducedMotion) listState.scrollToItem(hit.pageIndex)
                                    else listState.animateScrollToItem(hit.pageIndex)
                                }
                            }
                        },
                        onClose = { searchBarOpen = false }
                    )
                } else {
                    WorkspaceHeader(
                        title = displayName,
                        subtitle = if (pageCount > 0) "Page ${currentPage + 1} of $pageCount" else "Opening…",
                        onBack = onClose,
                        backContentDescription = "Back to Home",
                        onTitleClick = { showDocInfo = true },
                        leadingStatusBadge = {
                            SaveStatusIndicator(state = saveStateEnum)
                        }
                    ) {
                        PrismIconButton(
                            icon = Icons.Rounded.Search,
                            contentDescription = "Search document",
                            onClick = { searchBarOpen = true }
                        )
                        PrismIconButton(
                            icon = Icons.Rounded.GridView,
                            contentDescription = "Pages and bookmarks",
                            onClick = {
                                sheetTab = ReaderSheetTab.THUMBNAILS
                                if (isTabletWidth) showTabletPanel = !showTabletPanel else showSheet = true
                            }
                        )
                        if (hasUnsavedEdits || isSaving || savedFlash) {
                            AnimatedContent(
                                targetState = when {
                                    isSaving -> 1
                                    savedFlash -> 2
                                    else -> 0
                                },
                                transitionSpec = {
                                    if (caps.reducedMotion) fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                                    else (fadeIn(tween(PrismMotion.FastMs, easing = PrismMotion.EaseEnter)) + scaleIn(tween(PrismMotion.FastMs), initialScale = 0.78f)) togetherWith
                                        (fadeOut(tween(PrismMotion.DirectMs, easing = PrismMotion.EaseExit)) + scaleOut(tween(PrismMotion.DirectMs), targetScale = 0.85f))
                                },
                                label = "saveStateMorph"
                            ) { saveState ->
                                when (saveState) {
                                    1 -> Box(modifier = Modifier.size(PrismSpacing.minTouchTarget), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = colors.accent)
                                    }
                                    2 -> PrismIconButton(
                                        icon = Icons.Rounded.Check,
                                        contentDescription = "Saved",
                                        enabled = false,
                                        tint = colors.success,
                                        onClick = {}
                                    )
                                    else -> PrismIconButton(
                                        icon = Icons.Rounded.Save,
                                        contentDescription = "Save PDF",
                                        enabled = pageCount > 0,
                                        tint = colors.accent,
                                        onClick = { saveAsLauncher.launch(displayName.ifBlank { "edited.pdf" }) }
                                    )
                                }
                            }
                        }
                        Box {
                            PrismIconButton(
                                icon = Icons.Rounded.MoreVert,
                                contentDescription = "Document options",
                                onClick = { showOverflowMenu = true }
                            )
                            DropdownMenu(
                                expanded = showOverflowMenu,
                                onDismissRequest = { showOverflowMenu = false },
                                containerColor = colors.surfaceElevated
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Document info", color = colors.textPrimary) },
                                    leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null, tint = colors.textSecondary) },
                                    onClick = { showOverflowMenu = false; showDocInfo = true }
                                )
                                DropdownMenuItem(
                                    text = { Text("Fit width (100%)", color = colors.textPrimary) },
                                    leadingIcon = { Icon(Icons.Rounded.FitScreen, contentDescription = null, tint = colors.textSecondary) },
                                    onClick = {
                                        showOverflowMenu = false
                                        zoomScale = 1f
                                        panOffset = Offset.Zero
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Immersive reading", color = colors.textPrimary) },
                                    leadingIcon = { Icon(Icons.Rounded.Fullscreen, contentDescription = null, tint = colors.textSecondary) },
                                    onClick = {
                                        showOverflowMenu = false
                                        chromeVisible = false
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Save a copy…", color = colors.textPrimary) },
                                    leadingIcon = { Icon(Icons.Rounded.SaveAs, contentDescription = null, tint = colors.textSecondary) },
                                    onClick = {
                                        showOverflowMenu = false
                                        saveAsLauncher.launch(displayName.ifBlank { "edited.pdf" })
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Share PDF", color = colors.textPrimary) },
                                    leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null, tint = colors.textSecondary) },
                                    onClick = {
                                        showOverflowMenu = false
                                        scope.launch {
                                            val shareTarget = if (editOps.isNotEmpty()) {
                                                val out = File(FileHelpers.outputDir(context), FileHelpers.sanitizeFilename(displayName))
                                                runCatching { PdfBoxEngine.applyEdits(activeFile, out, editOps.toList(), activePassword) }.getOrDefault(activeFile)
                                            } else activeFile
                                            FileHelpers.shareFile(context, shareTarget)
                                        }
                                    }
                                )
                                if (editOps.isNotEmpty()) {
                                    HorizontalDivider(color = colors.hairline)
                                    DropdownMenuItem(
                                        text = { Text("Undo last edit", color = colors.textPrimary) },
                                        leadingIcon = { Icon(Icons.Rounded.Undo, contentDescription = null, tint = colors.textSecondary) },
                                        onClick = {
                                            showOverflowMenu = false
                                            if (editOps.isNotEmpty()) {
                                                redoStack.add(editOps.removeAt(editOps.lastIndex))
                                                persistJournal()
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Keep status bar clear even when chrome is hidden in immersive reading mode
            if (!chromeVisible && !searchBarOpen) {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(topInset)
                        .background(colors.readerCanvas)
                )
            }

            // Slim docked tool hint banner beneath header (never covers PDF text or flashes "VIEW")
            AnimatedVisibility(
                visible = chromeVisible && !searchBarOpen && activeTool != ActiveTool.VIEW && inlineEditor == null,
                enter = if (caps.reducedMotion) fadeIn(tween(0)) else fadeIn(tween(PrismMotion.FastMs, easing = PrismMotion.EaseEnter)),
                exit = if (caps.reducedMotion) fadeOut(tween(0)) else fadeOut(tween(PrismMotion.DirectMs, easing = PrismMotion.EaseExit))
            ) {
                val hintText = when (activeTool) {
                    ActiveTool.VIEW -> ""
                    ActiveTool.TEXT_EDIT -> when {
                        !detectedBlocksByPage.containsKey(currentPage) -> "Scanning text layer…"
                        detectedBlocksByPage[currentPage].isNullOrEmpty() -> "No editable text layer on this page — tap to add text"
                        else -> "Tap outlined text to edit inline"
                    }
                    ActiveTool.TEXT_ADD -> "Tap page to add text"
                    ActiveTool.INK -> "Draw directly on the page"
                    ActiveTool.HIGHLIGHT -> "Tap page to highlight"
                    ActiveTool.UNDERLINE -> "Tap page to underline"
                    ActiveTool.STRIKEOUT -> "Tap page to strike out"
                    ActiveTool.NOTE -> "Tap page to place note"
                    ActiveTool.WHITEOUT -> "Tap page to whiteout"
                    ActiveTool.RECT -> "Tap page to place rectangle"
                    ActiveTool.ELLIPSE -> "Tap page to place ellipse"
                    ActiveTool.ARROW -> "Tap page to place arrow"
                    ActiveTool.STAMP -> "Tap page to place stamp"
                }
                if (hintText.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.accentContainer)
                            .padding(horizontal = PrismSpacing.md, vertical = PrismSpacing.fine),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = hintText,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onAccentContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                val density = LocalDensity.current
                val viewportWidthPx = with(density) { maxWidth.toPx() }.toInt().coerceIn(360, 1800)
                val viewportHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(240f)
                val imeBottomPx = WindowInsets.ime.getBottom(density)
                val imeBottomDp = with(density) { imeBottomPx.toDp() }
                val barReservePx = with(density) { 84.dp.toPx() }

                // Keep tapped inline text box scrolled cleanly above the keyboard + formatting bar (even on 1-page PDFs)
                val inlineKey = inlineEditor?.let { "${it.pageIndex}_${it.existingOpId ?: ""}_${it.left}_${it.top}" }
                LaunchedEffect(inlineKey, imeBottomPx) {
                    val live = inlineEditor ?: return@LaunchedEffect
                    if (imeBottomPx == 0) {
                        kotlinx.coroutines.delay(90L)
                    }
                    val pageAspect = engine?.getPageSize(live.pageIndex)?.aspectRatio?.coerceIn(0.4f, 2.2f) ?: 0.77f
                    val pageWidthPx = (viewportWidthPx - with(density) { 8.dp.toPx() }).coerceAtLeast(100f)
                    val pageHeightPx = pageWidthPx / pageAspect
                    val targetCenterYPx = ((live.top + live.bottom) * 0.5f) * pageHeightPx
                    val effectiveVisibleH = (viewportHeightPx - imeBottomPx - barReservePx).coerceAtLeast(140f)
                    if (zoomScale > 1.05f) {
                        // Reset gently to fit-width when opening inline editor so text box coordinates stay fully visible
                        zoomScale = 1f
                        panOffset = Offset.Zero
                    }
                    val desiredOffset = (targetCenterYPx - (effectiveVisibleH * 0.44f)).roundToInt().coerceAtLeast(0)
                    if (caps.reducedMotion) {
                        listState.scrollToItem(live.pageIndex, desiredOffset)
                    } else {
                        listState.animateScrollToItem(live.pageIndex, desiredOffset)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .background(colors.readerCanvas)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                var wasMultiTouch = false
                                var isSingleFingerPanning = false
                                var panAccum = Offset.Zero
                                val touchSlop = viewConfiguration.touchSlop

                                do {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val pressedCount = event.changes.count { it.pressed }

                                    if (pressedCount >= 2) {
                                        if (!wasMultiTouch) {
                                            wasMultiTouch = true
                                            isSingleFingerPanning = false
                                            // Cancel any in-progress single-finger ink stroke if user begins pinching
                                            if (activeInkPoints.isNotEmpty()) {
                                                activeInkPoints = emptyList()
                                                activeInkPage = -1
                                            }
                                        }
                                        val zoomChange = event.calculateZoom()
                                        val panChange = event.calculatePan()
                                        val centroid = event.calculateCentroid(useCurrent = true)
                                        if (zoomChange != 1f || panChange != Offset.Zero) {
                                            zoomAnimJob?.cancel()
                                            val prevScale = zoomScale
                                            val nextScale = (prevScale * zoomChange).coerceIn(1f, 5f)
                                            val ratio = nextScale / prevScale.coerceAtLeast(0.01f)
                                            zoomScale = nextScale
                                            panOffset = if (nextScale <= 1.02f) {
                                                Offset.Zero
                                            } else {
                                                val center = Offset(size.width / 2f, size.height / 2f)
                                                val focalOffset = centroid - center
                                                val anchoredX = (panOffset.x - focalOffset.x) * ratio + focalOffset.x + panChange.x
                                                val anchoredY = (panOffset.y - focalOffset.y) * ratio + focalOffset.y + panChange.y
                                                val maxX = (size.width * (nextScale - 1f)) / 2f
                                                val maxY = (size.height * (nextScale - 1f)) / 2f
                                                Offset(
                                                    anchoredX.coerceIn(-maxX, maxX),
                                                    anchoredY.coerceIn(-maxY, maxY)
                                                )
                                            }
                                        }
                                        // Consume on Initial pass so LazyColumn/PdfPageCard never steal the pinch or fire a stray tap
                                        event.changes.forEach { it.consume() }
                                    } else if (wasMultiTouch) {
                                        // Drain the final lifted finger after a pinch so it never triggers tap or ink
                                        event.changes.forEach { it.consume() }
                                    } else if (
                                        pressedCount == 1 &&
                                        zoomScale > 1.02f &&
                                        latestActiveTool != ActiveTool.INK &&
                                        latestInlineEditor == null
                                    ) {
                                        val panChange = event.calculatePan()
                                        panAccum += panChange
                                        if (!isSingleFingerPanning && panAccum.getDistance() > touchSlop) {
                                            isSingleFingerPanning = true
                                        }
                                        if (isSingleFingerPanning) {
                                            val maxX = (size.width * (zoomScale - 1f)) / 2f
                                            val maxY = (size.height * (zoomScale - 1f)) / 2f
                                            panOffset = Offset(
                                                (panOffset.x + panChange.x).coerceIn(-maxX, maxX),
                                                (panOffset.y + panChange.y).coerceIn(-maxY, maxY)
                                            )
                                            event.changes.forEach { it.consume() }
                                        }
                                    }
                                } while (event.changes.any { it.pressed })

                                if (zoomScale <= 1.02f && (zoomScale != 1f || panOffset != Offset.Zero)) {
                                    zoomScale = 1f
                                    panOffset = Offset.Zero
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
                            userScrollEnabled = zoomScale <= 1.02f && activeTool != ActiveTool.INK,
                            contentPadding = PaddingValues(
                                top = 6.dp,
                                bottom = if (inlineEditor != null) imeBottomDp + 180.dp else 12.dp,
                                start = 4.dp,
                                end = 4.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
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
                                val pageBlocks = detectedBlocksByPage[pageIdx].orEmpty()
                                val pageInlineState = inlineEditor?.takeIf { it.pageIndex == pageIdx }
                                val editingBlockRef = pageInlineState?.takeIf { it.isReplace }?.let { st ->
                                    pageBlocks.firstOrNull { it.left == st.left && it.top == st.top }
                                }
                                PdfPageCard(
                                    engine = engine,
                                    pageIndex = pageIdx,
                                    targetWidthPx = viewportWidthPx,
                                    pageOps = pageOps,
                                    detectedBlocks = pageBlocks,
                                    showTextBlockOutlines = activeTool == ActiveTool.TEXT_EDIT,
                                    inlineEditorState = pageInlineState,
                                    editingReplaceBox = editingBlockRef,
                                    activeInkPoints = if (activeInkPage == pageIdx) activeInkPoints else emptyList(),
                                    activeInkColor = inkColor,
                                    activeTool = activeTool,
                                    onInlineEditorChange = { inlineEditor = it },
                                    onInlineEditorCommit = { commitInlineEditor() },
                                    onInlineEditorDelete = { deleteInlineEditorTarget() },
                                    onInlineEditorCancel = { inlineEditor = null },
                                    onSingleTap = { normX, normY, renderedBmp ->
                                        // Commit any currently active inline editor if tapping elsewhere
                                        if (inlineEditor != null) {
                                            commitInlineEditor()
                                        }
                                        when (activeTool) {
                                            ActiveTool.VIEW -> if (dockMode == DockMode.NONE) chromeVisible = !chromeVisible
                                            ActiveTool.TEXT_EDIT -> {
                                                // 1. Re-edit an already-placed text overlay directly in place (no duplicate stacking!)
                                                val hitOp = pageOps.lastOrNull {
                                                    (it.kind == EditOpKind.TEXT_REPLACE || it.kind == EditOpKind.TEXT_ADD) &&
                                                        normX in (it.left - 0.02f)..(it.right + 0.06f) &&
                                                        normY in (it.top - 0.02f)..(it.bottom + 0.02f)
                                                }
                                                if (hitOp != null) {
                                                    inlineEditor = InlineTextEditorState(
                                                        pageIndex = pageIdx,
                                                        existingOpId = hitOp.id,
                                                        isReplace = hitOp.kind == EditOpKind.TEXT_REPLACE,
                                                        left = hitOp.left,
                                                        top = hitOp.top,
                                                        right = hitOp.right,
                                                        bottom = hitOp.bottom,
                                                        baselineNorm = hitOp.baselineNorm,
                                                        pageWidthPt = hitOp.pageWidthPt,
                                                        originalText = hitOp.originalText,
                                                        text = hitOp.text,
                                                        fontSizePt = hitOp.fontSizeSp,
                                                        fontFamily = hitOp.fontFamily,
                                                        fontDisplayName = hitOp.fontDisplayName,
                                                        bold = hitOp.bold,
                                                        italic = hitOp.italic,
                                                        colorHex = hitOp.colorHex,
                                                        bgColorHex = hitOp.bgColorHex
                                                    )
                                                } else {
                                                    scope.launch {
                                                        val blocks = detectedBlocksByPage[pageIdx]
                                                            ?: run {
                                                                withContext(Dispatchers.IO) {
                                                                    (context.applicationContext as? PrismPdfApp)?.ensurePdfBoxInitialized()
                                                                }
                                                                PdfSearchEngine.detectTextBlocks(activeFile, pageIdx, activePassword)
                                                                    .also { detectedBlocksByPage = detectedBlocksByPage + (pageIdx to it) }
                                                            }
                                                        val hit = blocks.firstOrNull {
                                                            normX in (it.left - 0.025f)..(it.right + 0.025f) &&
                                                                normY in (it.top - 0.018f)..(it.bottom + 0.018f)
                                                        }
                                                        if (hit != null) {
                                                            val sampledBg = PdfSearchEngine.sampleBackgroundColor(
                                                                renderedBmp, hit.left, hit.top, hit.right, hit.bottom
                                                            )
                                                            val textCol = PdfSearchEngine.ensureReadableTextColor(hit.colorHex, sampledBg)
                                                            inlineEditor = InlineTextEditorState(
                                                                pageIndex = pageIdx,
                                                                isReplace = true,
                                                                left = hit.left,
                                                                top = hit.top,
                                                                right = hit.right,
                                                                bottom = hit.bottom,
                                                                baselineNorm = hit.baselineNorm,
                                                                pageWidthPt = hit.pageWidthPt,
                                                                originalText = hit.text,
                                                                text = hit.text,
                                                                fontSizePt = hit.fontSizePt,
                                                                fontFamily = hit.fontFamily,
                                                                fontDisplayName = hit.fontDisplayName,
                                                                bold = hit.bold,
                                                                italic = hit.italic,
                                                                colorHex = textCol,
                                                                bgColorHex = sampledBg
                                                            )
                                                        } else {
                                                            val pagePtW = engine?.getPageSize(pageIdx)?.widthPx?.toFloat()?.takeIf { it > 100f } ?: 612f
                                                            val sampledBg = PdfSearchEngine.sampleBackgroundColor(
                                                                renderedBmp, normX, normY, (normX + 0.05f).coerceAtMost(0.98f), (normY + 0.03f).coerceAtMost(0.98f)
                                                            )
                                                            val textCol = PdfSearchEngine.ensureReadableTextColor(inkColor, sampledBg)
                                                            inlineEditor = InlineTextEditorState(
                                                                pageIndex = pageIdx,
                                                                isReplace = false,
                                                                left = normX.coerceIn(0.03f, 0.8f),
                                                                top = normY.coerceIn(0.03f, 0.9f),
                                                                right = (normX + 0.28f).coerceAtMost(0.97f),
                                                                bottom = (normY + 0.04f).coerceAtMost(0.97f),
                                                                baselineNorm = 0f,
                                                                pageWidthPt = pagePtW,
                                                                originalText = "",
                                                                text = "",
                                                                fontSizePt = 13f,
                                                                fontFamily = "sans",
                                                                fontDisplayName = "Helvetica",
                                                                bold = false,
                                                                italic = false,
                                                                colorHex = textCol,
                                                                bgColorHex = sampledBg
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            ActiveTool.TEXT_ADD -> {
                                                val pagePtW = engine?.getPageSize(pageIdx)?.widthPx?.toFloat()?.takeIf { it > 100f } ?: 612f
                                                val sampledBg = PdfSearchEngine.sampleBackgroundColor(
                                                    renderedBmp, normX, normY, (normX + 0.05f).coerceAtMost(0.98f), (normY + 0.03f).coerceAtMost(0.98f)
                                                )
                                                val textCol = PdfSearchEngine.ensureReadableTextColor(inkColor, sampledBg)
                                                inlineEditor = InlineTextEditorState(
                                                    pageIndex = pageIdx,
                                                    isReplace = false,
                                                    left = normX.coerceIn(0.03f, 0.8f),
                                                    top = normY.coerceIn(0.03f, 0.9f),
                                                    right = (normX + 0.28f).coerceAtMost(0.97f),
                                                    bottom = (normY + 0.04f).coerceAtMost(0.97f),
                                                    baselineNorm = 0f,
                                                    pageWidthPt = pagePtW,
                                                    originalText = "",
                                                    text = "",
                                                    fontSizePt = 13f,
                                                    fontFamily = "sans",
                                                    fontDisplayName = "Helvetica",
                                                    bold = false,
                                                    italic = false,
                                                    colorHex = textCol,
                                                    bgColorHex = sampledBg
                                                )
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
                                        val targetZoom = if (zoomScale > 1.2f) 1f else 2.2f
                                        zoomAnimJob?.cancel()
                                        if (caps.reducedMotion) {
                                            zoomScale = targetZoom
                                            if (targetZoom == 1f) panOffset = Offset.Zero
                                        } else {
                                            val startZoom = zoomScale
                                            val startPan = panOffset
                                            zoomAnimJob = scope.launch {
                                                animate(
                                                    initialValue = startZoom,
                                                    targetValue = targetZoom,
                                                    animationSpec = tween(PrismMotion.FastMs, easing = PrismMotion.EaseMove)
                                                ) { v, _ ->
                                                    zoomScale = v
                                                    if (targetZoom == 1f) {
                                                        val span = targetZoom - startZoom
                                                        val frac = if (kotlin.math.abs(span) > 0.001f) ((v - startZoom) / span).coerceIn(0f, 1f) else 1f
                                                        panOffset = startPan * (1f - frac)
                                                    }
                                                }
                                                if (targetZoom == 1f) panOffset = Offset.Zero
                                            }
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
                                                    strokeWidth = strokeWidthPt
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

                // Contextual zoom badge while pinching or zoomed (tap to reset to 100%)
                androidx.compose.animation.AnimatedVisibility(
                    visible = showZoomBadge && zoomScale > 1.02f,
                    enter = fadeIn(tween(if (caps.reducedMotion) 0 else PrismMotion.FastMs)),
                    exit = fadeOut(tween(if (caps.reducedMotion) 0 else PrismMotion.StandardMs)),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(top = PrismSpacing.xs, start = PrismSpacing.xs)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(PrismShapes.pill)
                            .background(colors.surfaceElevated.copy(alpha = 0.94f))
                            .border(1.dp, colors.hairline, PrismShapes.pill)
                            .clickable {
                                zoomAnimJob?.cancel()
                                zoomScale = 1f
                                panOffset = Offset.Zero
                            }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "${(zoomScale * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textPrimary
                        )
                    }
                }

                // Contextual subtle page indicator (multi-page PDFs only — header already shows "Page 1 of 1")
                androidx.compose.animation.AnimatedVisibility(
                    visible = showPageBadge && pageCount > 1,
                    enter = fadeIn(tween(if (caps.reducedMotion) 0 else PrismMotion.FastMs)),
                    exit = fadeOut(tween(if (caps.reducedMotion) 0 else PrismMotion.StandardMs)),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = PrismSpacing.xs, end = PrismSpacing.xs)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(PrismShapes.pill)
                            .background(colors.surfaceElevated.copy(alpha = 0.94f))
                            .border(1.dp, colors.hairline, PrismShapes.pill)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "${currentPage + 1} / $pageCount",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.textPrimary
                        )
                    }
                }

                // Sejda-style floating font / style / color toolbar positioned cleanly above the keyboard or nav bar
                inlineEditor?.let { liveState ->
                    InlineTextFormatBar(
                        state = liveState,
                        onChange = { inlineEditor = it },
                        onCommit = { commitInlineEditor() },
                        onDelete = { deleteInlineEditorTarget() },
                        onCancel = { inlineEditor = null },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(
                                bottom = maxOf(imeBottomDp, bottomInset) + 8.dp,
                                start = PrismSpacing.xs,
                                end = PrismSpacing.xs
                            )
                    )
                }

                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp)
                )
            }
            }

            // Compact, Integrated Bottom Action Bar matching MainShell's NavigationBar
            androidx.compose.animation.AnimatedVisibility(
                visible = chromeVisible && pageCount > 0 && inlineEditor == null,
                enter = if (caps.reducedMotion) fadeIn(tween(0)) else fadeIn(tween(PrismMotion.FastMs, easing = PrismMotion.EaseEnter)),
                exit = if (caps.reducedMotion) fadeOut(tween(0)) else fadeOut(tween(PrismMotion.DirectMs, easing = PrismMotion.EaseExit))
            ) {
                WorkspaceBottomBar {
                    AnimatedContent(
                        targetState = dockMode,
                        transitionSpec = {
                            if (caps.reducedMotion) fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                            else (fadeIn(tween(PrismMotion.FastMs, delayMillis = 75, easing = PrismMotion.EaseEnter)) +
                                slideInVertically(tween(PrismMotion.FastMs, delayMillis = 75, easing = PrismMotion.EaseEnter)) { it / 6 }) togetherWith
                                fadeOut(tween(70, easing = PrismMotion.EaseExit))
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = "workspaceContextualToolbar"
                    ) { mode ->
                        when (mode) {
                            DockMode.NONE -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    WorkspaceToolAction(Icons.Rounded.Draw, "Annotate", false, { dockMode = DockMode.ANNOTATE })
                                    WorkspaceToolAction(Icons.Rounded.Edit, "Edit", false, { dockMode = DockMode.EDIT })
                                    WorkspaceToolAction(Icons.Rounded.Layers, "Pages", false, { dockMode = DockMode.PAGES })
                                    WorkspaceToolAction(Icons.Rounded.HistoryEdu, "Sign", false, { dockMode = DockMode.SIGN })
                                    WorkspaceToolAction(
                                        Icons.Rounded.Share,
                                        "Share",
                                        false,
                                        {
                                            scope.launch {
                                                val shareTarget = if (editOps.isNotEmpty()) {
                                                    val out = File(FileHelpers.outputDir(context), FileHelpers.sanitizeFilename(displayName))
                                                    runCatching { PdfBoxEngine.applyEdits(activeFile, out, editOps.toList(), activePassword) }.getOrDefault(activeFile)
                                                } else activeFile
                                                FileHelpers.shareFile(context, shareTarget)
                                            }
                                        }
                                    )
                                }
                            }

                            DockMode.ANNOTATE -> {
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(horizontal = PrismSpacing.xs),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(PrismSpacing.fine)
                                ) {
                                    item {
                                        PrismIconButton(Icons.Rounded.Close, "Back to workspace", { activeTool = ActiveTool.VIEW; dockMode = DockMode.NONE })
                                    }
                                    item { WorkspaceToolAction(Icons.Rounded.Gesture, "Pen", activeTool == ActiveTool.INK, { activeTool = ActiveTool.INK }, echoColor = Color(inkColor)) }
                                    item { WorkspaceToolAction(Icons.Rounded.Highlight, "Highlight", activeTool == ActiveTool.HIGHLIGHT, { activeTool = ActiveTool.HIGHLIGHT }, echoColor = Color(highlightColor)) }
                                    item { WorkspaceToolAction(Icons.Rounded.FormatUnderlined, "Underline", activeTool == ActiveTool.UNDERLINE, { activeTool = ActiveTool.UNDERLINE }, echoColor = Color(inkColor)) }
                                    item { WorkspaceToolAction(Icons.Rounded.StrikethroughS, "Strike", activeTool == ActiveTool.STRIKEOUT, { activeTool = ActiveTool.STRIKEOUT }, echoColor = Color(inkColor)) }
                                    item {
                                        WorkspaceToolAction(
                                            Icons.Rounded.AutoFixOff,
                                            "Eraser",
                                            false,
                                            enabled = editOps.any { it.kind in setOf(EditOpKind.INK, EditOpKind.HIGHLIGHT, EditOpKind.UNDERLINE, EditOpKind.STRIKEOUT, EditOpKind.NOTE) },
                                            onClick = {
                                                val idx = editOps.indexOfLast { it.kind in setOf(EditOpKind.INK, EditOpKind.HIGHLIGHT, EditOpKind.UNDERLINE, EditOpKind.STRIKEOUT, EditOpKind.NOTE) }
                                                if (idx >= 0) {
                                                    redoStack.add(editOps.removeAt(idx))
                                                    persistJournal()
                                                }
                                            }
                                        )
                                    }
                                    item { WorkspaceToolAction(Icons.Rounded.Comment, "Comment", activeTool == ActiveTool.NOTE, { activeTool = ActiveTool.NOTE }) }
                                    item {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 6.dp),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            listOf(0xFF0A66D6L, 0xFFDC2626L, 0xFF15803DL, 0xFF0F172AL).forEach { hex ->
                                                Box(
                                                    modifier = Modifier
                                                        .size(24.dp)
                                                        .clip(CircleShape)
                                                        .background(Color(hex))
                                                        .border(
                                                            width = if (inkColor == hex) 2.5.dp else 1.dp,
                                                            color = if (inkColor == hex) colors.accent else colors.hairline,
                                                            shape = CircleShape
                                                        )
                                                        .clickable { inkColor = hex }
                                                )
                                            }
                                        }
                                    }
                                    item {
                                        val nextW = when {
                                            strokeWidthPt < 2.2f -> 2.8f
                                            strokeWidthPt < 4.0f -> 5.0f
                                            else -> 1.6f
                                        }
                                        val wLbl = when {
                                            strokeWidthPt < 2.2f -> "Thin"
                                            strokeWidthPt < 4.0f -> "Med"
                                            else -> "Bold"
                                        }
                                        WorkspaceToolAction(Icons.Rounded.LineWeight, wLbl, false, { strokeWidthPt = nextW })
                                    }
                                    item {
                                        WorkspaceToolAction(Icons.Rounded.Undo, "Undo", false, enabled = editOps.isNotEmpty(), onClick = {
                                            if (editOps.isNotEmpty()) { redoStack.add(editOps.removeAt(editOps.lastIndex)); persistJournal() }
                                        })
                                    }
                                    item {
                                        WorkspaceToolAction(Icons.Rounded.Redo, "Redo", false, enabled = redoStack.isNotEmpty(), onClick = {
                                            if (redoStack.isNotEmpty()) { editOps.add(redoStack.removeAt(redoStack.lastIndex)); persistJournal() }
                                        })
                                    }
                                }
                            }

                            DockMode.EDIT -> {
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(horizontal = PrismSpacing.xs),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(PrismSpacing.fine)
                                ) {
                                    item { PrismIconButton(Icons.Rounded.Close, "Back to workspace", { activeTool = ActiveTool.VIEW; dockMode = DockMode.NONE }) }
                                    item { WorkspaceToolAction(Icons.Rounded.TextFields, "Edit text", activeTool == ActiveTool.TEXT_EDIT, { activeTool = ActiveTool.TEXT_EDIT }) }
                                    item { WorkspaceToolAction(Icons.Rounded.Title, "Add text", activeTool == ActiveTool.TEXT_ADD, { activeTool = ActiveTool.TEXT_ADD }) }
                                    item { WorkspaceToolAction(Icons.Rounded.AutoFixNormal, "Whiteout", activeTool == ActiveTool.WHITEOUT, { activeTool = ActiveTool.WHITEOUT }) }
                                    item { WorkspaceToolAction(Icons.Rounded.CropSquare, "Rect", activeTool == ActiveTool.RECT, { activeTool = ActiveTool.RECT }) }
                                    item { WorkspaceToolAction(Icons.Rounded.Circle, "Ellipse", activeTool == ActiveTool.ELLIPSE, { activeTool = ActiveTool.ELLIPSE }) }
                                    item { WorkspaceToolAction(Icons.Rounded.NorthEast, "Arrow", activeTool == ActiveTool.ARROW, { activeTool = ActiveTool.ARROW }) }
                                    item { WorkspaceToolAction(Icons.Rounded.Verified, "Stamp", activeTool == ActiveTool.STAMP, { activeTool = ActiveTool.STAMP }) }
                                    item {
                                        WorkspaceToolAction(Icons.Rounded.Undo, "Undo", false, enabled = editOps.isNotEmpty(), onClick = {
                                            if (editOps.isNotEmpty()) { redoStack.add(editOps.removeAt(editOps.lastIndex)); persistJournal() }
                                        })
                                    }
                                    item {
                                        WorkspaceToolAction(Icons.Rounded.Redo, "Redo", false, enabled = redoStack.isNotEmpty(), onClick = {
                                            if (redoStack.isNotEmpty()) { editOps.add(redoStack.removeAt(redoStack.lastIndex)); persistJournal() }
                                        })
                                    }
                                }
                            }

                            DockMode.PAGES -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    PrismIconButton(Icons.Rounded.Close, "Back to workspace", { dockMode = DockMode.NONE })
                                    WorkspaceToolAction(Icons.Rounded.GridView, "Thumbnails", false, {
                                        sheetTab = ReaderSheetTab.THUMBNAILS
                                        if (isTabletWidth) showTabletPanel = true else showSheet = true
                                    })
                                    WorkspaceToolAction(Icons.Rounded.RotateRight, "Rotate", false, enabled = pageCount > 0, onClick = {
                                        scope.launch {
                                            val out = File(FileHelpers.tempWorkDir(context), "rot_${System.currentTimeMillis()}.pdf")
                                            runCatching {
                                                PdfBoxEngine.rotatePages(activeFile, 90, "selected", setOf(currentPage), out)
                                                activeFile = out
                                                onDocumentReplaced(out, displayName)
                                                snackbarHostState.showSnackbar("Rotated page ${currentPage + 1} by 90°.")
                                            }.onFailure {
                                                snackbarHostState.showSnackbar("Rotate failed: ${it.message}")
                                            }
                                        }
                                    })
                                    WorkspaceToolAction(Icons.Rounded.DeleteOutline, "Delete", false, enabled = pageCount > 1, onClick = {
                                        scope.launch {
                                            val out = File(FileHelpers.tempWorkDir(context), "del_${System.currentTimeMillis()}.pdf")
                                            runCatching {
                                                PdfBoxEngine.deletePages(activeFile, setOf(currentPage), out)
                                                activeFile = out
                                                onDocumentReplaced(out, displayName)
                                                snackbarHostState.showSnackbar("Deleted page ${currentPage + 1}.")
                                            }.onFailure {
                                                snackbarHostState.showSnackbar("Delete failed: ${it.message}")
                                            }
                                        }
                                    })
                                }
                            }

                            DockMode.SIGN -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceEvenly
                                ) {
                                    PrismIconButton(Icons.Rounded.Close, "Back to workspace", { dockMode = DockMode.NONE })
                                    WorkspaceToolAction(Icons.Rounded.Draw, "Create", false, { showSignatureDialog = true })
                                    WorkspaceToolAction(
                                        Icons.Rounded.HistoryEdu,
                                        if (savedSignatures.isEmpty()) "Saved (0)" else "Saved (${savedSignatures.size})",
                                        false,
                                        { showSignatureDialog = true }
                                    )
                                    WorkspaceToolAction(Icons.Rounded.Check, "Done", false, { dockMode = DockMode.NONE })
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDocInfo) {
        ReaderDocumentInfoDialog(
            displayName = displayName,
            pageCount = pageCount,
            sizeBytes = activeFile.length(),
            currentPage = currentPage,
            hasUnsavedEdits = hasUnsavedEdits,
            sourceLabel = if (sourceUriString.isBlank()) "Local offline document" else "Opened via Android file picker",
            onDismiss = { showDocInfo = false }
        )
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
                    withContext(Dispatchers.IO) {
                        (context.applicationContext as? PrismPdfApp)?.ensurePdfBoxInitialized()
                    }
                    searchResults = runCatching {
                        PdfSearchEngine.search(activeFile, searchQuery, activePassword)
                    }.getOrDefault(emptyList())
                    isSearching = false
                }
            },
            onJumpToPage = { p ->
                scope.launch {
                    if (caps.reducedMotion) listState.scrollToItem(p) else listState.animateScrollToItem(p)
                }
            },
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
                val mappedStrokes = sig.pathPoints
                    .filter { it.size >= 2 }
                    .map { stroke -> stroke.map { PointNorm(0.55f + it.x * 0.34f, 0.72f + it.y * 0.14f) } }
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
                        points = mappedStrokes.firstOrNull().orEmpty(),
                        strokes = mappedStrokes
                    )
                )
                if (caps.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                showSignatureDialog = false
                scope.launch { snackbarHostState.showSnackbar("Signature placed on page ${currentPage + 1}.") }
            }
        )
    }

    pendingNote?.let { (pageIdx, nx, ny) ->
        AlertDialog(
            onDismissRequest = { pendingNote = null },
            containerColor = colors.surfaceElevated,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            shape = PrismShapes.dialog,
            title = { Text("Add sticky note") },
            text = {
                OutlinedTextField(
                    value = dialogTextDraft,
                    onValueChange = { dialogTextDraft = it },
                    placeholder = { Text("Comment or note...") },
                    colors = prismTextFieldColors(),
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
                }) { Text("Add note", color = colors.accent) }
            },
            dismissButton = {
                TextButton(onClick = { pendingNote = null }) { Text("Cancel", color = colors.textSecondary) }
            }
        )
    }

    if (passwordPromptVisible) {
        AlertDialog(
            onDismissRequest = {
                passwordPromptVisible = false
                onClose()
            },
            containerColor = colors.surfaceElevated,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            shape = PrismShapes.dialog,
            title = { Text("Password protected PDF") },
            text = {
                OutlinedTextField(
                    value = passwordDraft,
                    onValueChange = { passwordDraft = it },
                    label = { Text("Enter password") },
                    singleLine = true,
                    colors = prismTextFieldColors(),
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
                }) { Text("Unlock", color = colors.accent) }
            },
            dismissButton = {
                TextButton(onClick = {
                    passwordPromptVisible = false
                    onClose()
                }) { Text("Cancel", color = colors.textSecondary) }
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
    detectedBlocks: List<DetectedTextBlock>,
    showTextBlockOutlines: Boolean,
    inlineEditorState: InlineTextEditorState?,
    editingReplaceBox: DetectedTextBlock?,
    activeInkPoints: List<PointNorm>,
    activeInkColor: Long,
    activeTool: ActiveTool,
    onInlineEditorChange: (InlineTextEditorState) -> Unit,
    onInlineEditorCommit: () -> Unit,
    onInlineEditorDelete: () -> Unit,
    onInlineEditorCancel: () -> Unit,
    onSingleTap: (Float, Float, Bitmap?) -> Unit,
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
            .shadow(elevation = 2.dp, shape = RectangleShape, ambientColor = colors.pageShadowColor, spotColor = colors.pageShadowColor)
            .background(Color.White)
            .onSizeChanged { cardSize = it }
            .pointerInput(activeTool, pageOps, bitmap) {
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
                                (offset.y / cardSize.height.coerceAtLeast(1)).coerceIn(0f, 1f),
                                bitmap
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
            detectedBlocks = detectedBlocks,
            showTextBlockOutlines = showTextBlockOutlines,
            editingOpId = inlineEditorState?.existingOpId,
            editingReplaceBox = editingReplaceBox,
            activeInkPoints = activeInkPoints,
            activeInkColor = activeInkColor,
            modifier = Modifier.fillMaxSize()
        )
        if (inlineEditorState != null) {
            Box(modifier = Modifier.fillMaxSize()) {
                InlineTextEditorOverlay(
                    state = inlineEditorState,
                    cardSize = cardSize,
                    onChange = onInlineEditorChange,
                    onCommit = onInlineEditorCommit,
                    onDelete = onInlineEditorDelete,
                    onCancel = onInlineEditorCancel
                )
            }
        }
    }
}
