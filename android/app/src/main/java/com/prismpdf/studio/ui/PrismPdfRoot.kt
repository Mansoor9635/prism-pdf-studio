package com.prismpdf.studio.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.prismpdf.studio.core.glass.GlassCapabilities
import com.prismpdf.studio.core.theme.PrismMotion
import com.prismpdf.studio.core.theme.PrismPdfTheme
import com.prismpdf.studio.core.util.FileHelpers
import com.prismpdf.studio.data.AppPreferencesStore
import com.prismpdf.studio.data.DocumentJournal
import com.prismpdf.studio.data.EditJournal
import com.prismpdf.studio.data.PdfEditOp
import com.prismpdf.studio.data.PdfToolSpec
import com.prismpdf.studio.data.RecentFileEntry
import com.prismpdf.studio.data.ToolCatalog
import com.prismpdf.studio.data.ToolWorkspace
import com.prismpdf.studio.pdf.PdfBoxEngine
import com.prismpdf.studio.pdf.PdfRenderEngine
import com.prismpdf.studio.ui.home.HomeScreen
import com.prismpdf.studio.ui.reader.ReaderScreen
import com.prismpdf.studio.ui.settings.SettingsSheet
import com.prismpdf.studio.ui.tools.ToolWorkspaceScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

sealed interface AppRoute {
    data object Home : AppRoute
    data class Reader(
        val filePath: String,
        val displayName: String,
        val sourceUriString: String,
        val initialPage: Int,
        val initialOps: List<PdfEditOp> = emptyList(),
        val openInTextEditMode: Boolean = false
    ) : AppRoute

    data class Tool(
        val tool: PdfToolSpec,
        val initialFiles: List<File> = emptyList()
    ) : AppRoute
}

/**
 * Root Compose shell coordinating:
 * - Dynamic theme & tiered liquid glass capability detection
 * - Incoming VIEW / SEND PDF & image intents
 * - Rotation & process-death safe document recovery via SavedState + EditJournal
 * - Smooth tablet/foldable adaptive width classification
 */
@Composable
fun PrismPdfRoot(
    isTabletWidth: Boolean,
    incomingUri: Uri?,
    onIncomingUriConsumed: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { AppPreferencesStore(context) }
    val appState by store.state.collectAsState()
    val editJournal = remember { EditJournal(File(context.filesDir, "journals")) }

    val glassCaps = remember(
        appState.settings.reduceTransparency,
        appState.settings.reduceMotion,
        appState.settings.lowRamMode
    ) {
        GlassCapabilities.detect(
            context = context,
            reduceTransparency = appState.settings.reduceTransparency,
            reduceMotionOverride = appState.settings.reduceMotion,
            lowRamOverride = appState.settings.lowRamMode
        )
    }

    var route by remember { mutableStateOf<AppRoute>(AppRoute.Home) }
    var lastOpenedPath by rememberSaveable { mutableStateOf("") }
    var lastOpenedName by rememberSaveable { mutableStateOf("") }
    var lastOpenedUri by rememberSaveable { mutableStateOf("") }
    var openNextInEditMode by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var pendingJournals by remember { mutableStateOf<List<DocumentJournal>>(emptyList()) }

    fun refreshJournals() {
        scope.launch(Dispatchers.IO) {
            val found = editJournal.listPending()
            withContext(Dispatchers.Main) { pendingJournals = found }
        }
    }

    LaunchedEffect(Unit) {
        refreshJournals()
        // Reopen last active document seamlessly after configuration change/process recreation
        if (lastOpenedPath.isNotBlank() && route is AppRoute.Home) {
            val f = File(lastOpenedPath)
            if (f.exists()) {
                val journal = editJournal.read(lastOpenedUri.ifBlank { lastOpenedPath })
                route = AppRoute.Reader(
                    filePath = f.absolutePath,
                    displayName = lastOpenedName.ifBlank { f.name },
                    sourceUriString = lastOpenedUri,
                    initialPage = appState.recents.firstOrNull { it.cachedPath == f.absolutePath }?.lastPage ?: 0,
                    initialOps = journal?.ops.orEmpty()
                )
            }
        }
    }

    suspend fun openUriAsReader(uri: Uri) {
        runCatching {
            val display = FileHelpers.getDisplayName(context, uri)
            val cached = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                FileHelpers.copyUriToCache(context, uri, subdir = "docs", preferredName = display)
            }
            val pageCount = runCatching {
                PdfRenderEngine(cached, lowMemoryMode = true).use { eng ->
                    eng.open().getOrDefault(0)
                }
            }.getOrDefault(0)
            store.recordRecent(
                RecentFileEntry(
                    uriString = uri.toString(),
                    cachedPath = cached.absolutePath,
                    name = display,
                    sizeBytes = cached.length(),
                    pageCount = pageCount
                )
            )
            lastOpenedPath = cached.absolutePath
            lastOpenedName = display
            lastOpenedUri = uri.toString()
            val journal = editJournal.read(uri.toString())
            val startEdit = openNextInEditMode
            openNextInEditMode = false
            route = AppRoute.Reader(
                filePath = cached.absolutePath,
                displayName = display,
                sourceUriString = uri.toString(),
                initialPage = 0,
                initialOps = journal?.ops.orEmpty(),
                openInTextEditMode = startEdit
            )
        }
    }

    LaunchedEffect(incomingUri) {
        if (incomingUri != null) {
            openUriAsReader(incomingUri)
            onIncomingUriConsumed()
        }
    }

    val openPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch { openUriAsReader(uri) }
        }
    }

    PrismPdfTheme(
        themeMode = appState.settings.themeMode,
        glassCapabilities = glassCaps
    ) {
        Crossfade(
            targetState = route,
            animationSpec = tween(if (glassCaps.reducedMotion) 0 else PrismMotion.StandardMs),
            label = "rootCrossfade"
        ) { current ->
            when (current) {
                AppRoute.Home -> {
                    HomeScreen(
                        recents = appState.recents,
                        pendingJournals = pendingJournals,
                        isTabletWidth = isTabletWidth,
                        onOpenPdfPicker = { openPdfLauncher.launch(arrayOf("application/pdf")) },
                        onCreateBlankPdf = {
                            scope.launch {
                                val blank = File(FileHelpers.outputDir(context), "Blank_${System.currentTimeMillis() % 10000}.pdf")
                                PdfBoxEngine.createBlankPdf(blank)
                                store.recordRecent(
                                    RecentFileEntry(
                                        uriString = "",
                                        cachedPath = blank.absolutePath,
                                        name = blank.name,
                                        sizeBytes = blank.length(),
                                        pageCount = 1
                                    )
                                )
                                lastOpenedPath = blank.absolutePath
                                lastOpenedName = blank.name
                                lastOpenedUri = ""
                                route = AppRoute.Reader(blank.absolutePath, blank.name, "", 0)
                            }
                        },
                        onOpenRecent = { entry ->
                            scope.launch {
                                val cached = entry.cachedPath.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() }
                                if (cached != null) {
                                    lastOpenedPath = cached.absolutePath
                                    lastOpenedName = entry.name
                                    lastOpenedUri = entry.uriString
                                    val journal = editJournal.read(entry.uriString.ifBlank { cached.absolutePath })
                                    route = AppRoute.Reader(
                                        filePath = cached.absolutePath,
                                        displayName = entry.name,
                                        sourceUriString = entry.uriString,
                                        initialPage = entry.lastPage,
                                        initialOps = journal?.ops.orEmpty()
                                    )
                                } else if (entry.uriString.isNotBlank()) {
                                    openUriAsReader(Uri.parse(entry.uriString))
                                }
                            }
                        },
                        onRecoverJournal = { journal ->
                            val matchingRecent = appState.recents.firstOrNull {
                                (journal.sourceUri.isNotBlank() && it.uriString == journal.sourceUri) ||
                                    it.cachedPath == journal.docKey
                            }
                            val file = matchingRecent?.cachedPath?.let(::File)?.takeIf { it.exists() }
                                ?: File(journal.docKey).takeIf { it.exists() }
                            if (file != null) {
                                route = AppRoute.Reader(
                                    filePath = file.absolutePath,
                                    displayName = journal.displayName,
                                    sourceUriString = journal.sourceUri,
                                    initialPage = matchingRecent?.lastPage ?: 0,
                                    initialOps = journal.ops
                                )
                            } else {
                                editJournal.clear(journal.docKey)
                                refreshJournals()
                            }
                        },
                        onDiscardJournal = { journal ->
                            editJournal.clear(journal.docKey)
                            refreshJournals()
                        },
                        onSelectTool = { tool ->
                            when (tool.workspace) {
                                ToolWorkspace.EDITOR -> {
                                    openNextInEditMode = true
                                    openPdfLauncher.launch(arrayOf("application/pdf"))
                                }
                                ToolWorkspace.FILL_SIGN -> {
                                    openNextInEditMode = false
                                    openPdfLauncher.launch(arrayOf("application/pdf"))
                                }
                                else -> {
                                    route = AppRoute.Tool(tool = tool)
                                }
                            }
                        },
                        onOpenSettings = { showSettings = true }
                    )
                }

                is AppRoute.Reader -> {
                    ReaderScreen(
                        sourceFile = File(current.filePath),
                        displayName = current.displayName,
                        sourceUriString = current.sourceUriString,
                        initialPage = current.initialPage,
                        lowMemoryBitmapMode = glassCaps.lowMemoryBitmapMode,
                        savedSignatures = appState.signatures,
                        editJournal = editJournal,
                        initialOps = current.initialOps,
                        startInTextEditMode = current.openInTextEditMode,
                        isTabletWidth = isTabletWidth,
                        onSaveSignature = { sig -> scope.launch { store.saveSignature(sig) } },
                        onDeleteSignature = { id -> scope.launch { store.deleteSignature(id) } },
                        onUpdateLastPage = { page ->
                            scope.launch { store.updateRecentPage(current.sourceUriString, current.filePath, page) }
                        },
                        onDocumentReplaced = { file, name ->
                            lastOpenedPath = file.absolutePath
                            lastOpenedName = name
                        },
                        onClose = {
                            lastOpenedPath = ""
                            lastOpenedName = ""
                            lastOpenedUri = ""
                            refreshJournals()
                            route = AppRoute.Home
                        }
                    )
                }

                is AppRoute.Tool -> {
                    ToolWorkspaceScreen(
                        tool = current.tool,
                        initialFiles = current.initialFiles,
                        onOpenInReader = { file, name ->
                            scope.launch {
                                val count = runCatching {
                                    PdfRenderEngine(file, lowMemoryMode = true).use { it.open().getOrDefault(0) }
                                }.getOrDefault(0)
                                store.recordRecent(
                                    RecentFileEntry(
                                        uriString = "",
                                        cachedPath = file.absolutePath,
                                        name = name,
                                        sizeBytes = file.length(),
                                        pageCount = count
                                    )
                                )
                                lastOpenedPath = file.absolutePath
                                lastOpenedName = name
                                lastOpenedUri = ""
                                route = AppRoute.Reader(file.absolutePath, name, "", 0)
                            }
                        },
                        onClose = {
                            refreshJournals()
                            route = AppRoute.Home
                        }
                    )
                }
            }
        }

        if (showSettings) {
            SettingsSheet(
                settings = appState.settings,
                capabilities = glassCaps,
                onUpdateSettings = { transform -> scope.launch { store.updateSettings(transform) } },
                onDismiss = { showSettings = false }
            )
        }
    }
}
