package com.prismpdf.studio.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.prismpdf.studio.core.glass.GlassCapabilities
import com.prismpdf.studio.core.theme.PrismMotion
import com.prismpdf.studio.core.theme.PrismPdfTheme
import com.prismpdf.studio.core.theme.PrismTheme
import com.prismpdf.studio.core.util.FileHelpers
import com.prismpdf.studio.data.AppPreferencesStore
import com.prismpdf.studio.data.AppSettings
import com.prismpdf.studio.data.DocumentJournal
import com.prismpdf.studio.data.EditJournal
import com.prismpdf.studio.data.HistoryEntry
import com.prismpdf.studio.data.PdfEditOp
import com.prismpdf.studio.data.PdfToolSpec
import com.prismpdf.studio.data.RecentFileEntry
import com.prismpdf.studio.data.ToolWorkspace
import com.prismpdf.studio.pdf.PdfBoxEngine
import com.prismpdf.studio.pdf.PdfRenderEngine
import com.prismpdf.studio.ui.files.FilesScreen
import com.prismpdf.studio.ui.history.HistoryScreen
import com.prismpdf.studio.ui.home.HomeScreen
import com.prismpdf.studio.ui.reader.ReaderScreen
import com.prismpdf.studio.ui.search.UniversalSearchScreen
import com.prismpdf.studio.ui.settings.AppearanceScreen
import com.prismpdf.studio.ui.settings.SettingsSheet
import com.prismpdf.studio.ui.tools.ToolWorkspaceScreen
import com.prismpdf.studio.ui.tools.ToolsHubScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class MainTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Rounded.Home),
    TOOLS("Tools", Icons.Rounded.Apps),
    FILES("Files", Icons.Rounded.Folder),
    HISTORY("History", Icons.Rounded.History)
}

sealed interface AppRoute {
    data object MainShell : AppRoute
    data object Search : AppRoute
    data object Appearance : AppRoute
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
 * - Dynamic custom theme engine (Theme mode + 12 presets + HSV/Hex custom + Android 12+ system accent)
 * - Persistent 4-tab bottom navigation (Home, Tools, Files, History) with proper back-stack & insets
 * - Universal local Search & Appearance screens
 * - Incoming VIEW / SEND PDF intents & crash-safe EditJournal recovery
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
    val snackbarHostState = remember { SnackbarHostState() }

    val glassCaps = remember(
        appState.settings.reduceTransparency,
        appState.settings.reduceMotion,
        appState.settings.lowRamMode,
        appState.settings.hapticsEnabled
    ) {
        GlassCapabilities.detect(
            context = context,
            reduceTransparency = appState.settings.reduceTransparency,
            reduceMotionOverride = appState.settings.reduceMotion,
            lowRamOverride = appState.settings.lowRamMode,
            hapticsEnabled = appState.settings.hapticsEnabled
        )
    }

    var route by remember { mutableStateOf<AppRoute>(AppRoute.MainShell) }
    var activeTab by rememberSaveable { mutableStateOf(MainTab.HOME) }
    var toolsInitialCategory by remember { mutableStateOf("all") }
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

    fun showToast(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    LaunchedEffect(Unit) {
        refreshJournals()
        if (lastOpenedPath.isNotBlank() && route is AppRoute.MainShell) {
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
                ),
                actionLabel = if (openNextInEditMode) "Edited" else "Opened"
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
        }.onFailure {
            openNextInEditMode = false
            showToast("Couldn't open this file. Try selecting another PDF.")
        }
    }

    fun openRecentEntry(entry: RecentFileEntry) {
        scope.launch {
            val cached = entry.cachedPath.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() }
            if (cached != null) {
                lastOpenedPath = cached.absolutePath
                lastOpenedName = entry.name
                lastOpenedUri = entry.uriString
                val journal = editJournal.read(entry.uriString.ifBlank { cached.absolutePath })
                store.recordRecent(entry.copy(lastOpenedMs = System.currentTimeMillis()), actionLabel = "Opened")
                route = AppRoute.Reader(
                    filePath = cached.absolutePath,
                    displayName = entry.name,
                    sourceUriString = entry.uriString,
                    initialPage = entry.lastPage,
                    initialOps = journal?.ops.orEmpty()
                )
            } else if (entry.uriString.isNotBlank()) {
                openUriAsReader(Uri.parse(entry.uriString))
            } else {
                showToast("File is no longer available locally.")
            }
        }
    }

    fun shareEntry(entry: RecentFileEntry) {
        val f = entry.cachedPath.takeIf { it.isNotBlank() }?.let(::File)?.takeIf { it.exists() }
        if (f != null) {
            runCatching { FileHelpers.shareFile(context, f) }
                .onFailure { showToast("Unable to share this file.") }
        } else {
            showToast("Open the file first to cache it for sharing.")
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
        } else {
            openNextInEditMode = false
        }
    }

    fun launchTool(tool: PdfToolSpec) {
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
    }

    fun createBlankPdf() {
        scope.launch {
            runCatching {
                val blank = File(FileHelpers.outputDir(context), "Blank_${System.currentTimeMillis() % 10000}.pdf")
                PdfBoxEngine.createBlankPdf(blank)
                store.recordRecent(
                    RecentFileEntry(
                        uriString = "",
                        cachedPath = blank.absolutePath,
                        name = blank.name,
                        sizeBytes = blank.length(),
                        pageCount = 1
                    ),
                    actionLabel = "Created"
                )
                lastOpenedPath = blank.absolutePath
                lastOpenedName = blank.name
                lastOpenedUri = ""
                route = AppRoute.Reader(blank.absolutePath, blank.name, "", 0)
            }.onFailure {
                showToast("Couldn't create blank PDF.")
            }
        }
    }

    PrismPdfTheme(
        themeMode = appState.settings.themeMode,
        accentSource = appState.settings.accentSource,
        presetAccentId = appState.settings.presetAccentId,
        customAccentHex = appState.settings.customAccentHex,
        glassCapabilities = glassCaps
    ) {
        val colors = PrismTheme.colors

        // Signature Motion #3: Document-to-Workspace Continuity on route transitions
        AnimatedContent(
            targetState = route,
            transitionSpec = {
                if (glassCaps.reducedMotion) {
                    fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                } else {
                    val enterSpec = tween<Float>(PrismMotion.SpatialMs, easing = PrismMotion.EaseEnter)
                    val exitSpec = tween<Float>(PrismMotion.FastMs, easing = PrismMotion.EaseExit)
                    (fadeIn(enterSpec) +
                        scaleIn(enterSpec, initialScale = PrismMotion.PageEnterScale) +
                        slideInVertically(tween(PrismMotion.SpatialMs, easing = PrismMotion.EaseEnter)) { it / 28 }) togetherWith
                        fadeOut(exitSpec)
                }
            },
            label = "rootWorkspaceTransition"
        ) { current ->
            when (current) {
                AppRoute.MainShell -> {
                    BackHandler(enabled = activeTab != MainTab.HOME) {
                        activeTab = MainTab.HOME
                    }

                    Scaffold(
                        containerColor = colors.background,
                        snackbarHost = { SnackbarHost(snackbarHostState) },
                        bottomBar = {
                            Box(modifier = Modifier.background(colors.surface)) {
                                HorizontalDivider(thickness = 1.dp, color = colors.hairline)
                                NavigationBar(
                                    containerColor = colors.surface,
                                    tonalElevation = 0.dp,
                                    windowInsets = WindowInsets.navigationBars
                                ) {
                                    MainTab.entries.forEach { tab ->
                                        val selected = activeTab == tab
                                        NavigationBarItem(
                                            selected = selected,
                                            onClick = {
                                                if (tab == MainTab.TOOLS && activeTab != MainTab.TOOLS) {
                                                    toolsInitialCategory = "all"
                                                }
                                                activeTab = tab
                                            },
                                            icon = { Icon(tab.icon, contentDescription = null) },
                                            label = { Text(tab.label) },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = colors.accent,
                                                selectedTextColor = colors.accent,
                                                indicatorColor = colors.navIndicator,
                                                unselectedIconColor = colors.textSecondary,
                                                unselectedTextColor = colors.textSecondary
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = innerPadding.calculateBottomPadding())
                        ) {
                            Crossfade(
                                targetState = activeTab,
                                animationSpec = tween(
                                    durationMillis = if (glassCaps.reducedMotion) 0 else PrismMotion.StandardMs,
                                    easing = PrismMotion.EaseMove
                                ),
                                label = "mainTabCrossfade"
                            ) { tab ->
                                when (tab) {
                                MainTab.HOME -> HomeScreen(
                                    recents = appState.recents,
                                    pendingJournals = pendingJournals,
                                    pinnedQuickToolIds = appState.settings.pinnedQuickToolIds,
                                    onOpenPdfPicker = {
                                        openNextInEditMode = false
                                        openPdfLauncher.launch(arrayOf("application/pdf"))
                                    },
                                    onCreateBlankPdf = ::createBlankPdf,
                                    onOpenRecent = ::openRecentEntry,
                                    onRenameRecent = { entry, newName ->
                                        scope.launch {
                                            store.renameRecent(entry, newName)
                                            showToast("Renamed successfully.")
                                        }
                                    },
                                    onShareRecent = ::shareEntry,
                                    onRemoveRecent = { entry ->
                                        scope.launch {
                                            store.removeRecent(entry)
                                            showToast("Removed from recent list.")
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
                                    onSelectTool = ::launchTool,
                                    onOpenAllTools = {
                                        toolsInitialCategory = "all"
                                        activeTab = MainTab.TOOLS
                                    },
                                    onOpenSeeAllRecents = { activeTab = MainTab.HISTORY },
                                    onOpenSearch = { route = AppRoute.Search },
                                    onOpenSettings = { showSettings = true },
                                    bottomContentPadding = 12.dp
                                )

                                MainTab.TOOLS -> ToolsHubScreen(
                                    favoriteToolIds = appState.settings.favoriteToolIds.toSet(),
                                    pinnedQuickToolIds = appState.settings.pinnedQuickToolIds,
                                    initialCategory = toolsInitialCategory,
                                    onSelectTool = ::launchTool,
                                    onToggleFavorite = { toolId ->
                                        scope.launch { store.toggleFavoriteTool(toolId) }
                                    },
                                    onToggleQuickPin = { toolId ->
                                        scope.launch {
                                            val cur = appState.settings.pinnedQuickToolIds
                                            val next = if (toolId in cur) {
                                                if (cur.size <= 1) cur else cur - toolId
                                            } else {
                                                (listOf(toolId) + cur).take(7)
                                            }
                                            store.setPinnedQuickTools(next)
                                            showToast(if (toolId in next) "Pinned to Home quick tools." else "Unpinned from Home.")
                                        }
                                    },
                                    bottomContentPadding = 12.dp
                                )

                                MainTab.FILES -> FilesScreen(
                                    files = appState.recents,
                                    onOpenPdfPicker = {
                                        openNextInEditMode = false
                                        openPdfLauncher.launch(arrayOf("application/pdf"))
                                    },
                                    onCreateBlankPdf = ::createBlankPdf,
                                    onOpenFile = ::openRecentEntry,
                                    onRenameFile = { entry, newName ->
                                        scope.launch {
                                            store.renameRecent(entry, newName)
                                            showToast("Renamed successfully.")
                                        }
                                    },
                                    onShareFile = ::shareEntry,
                                    onRemoveFile = { entry ->
                                        scope.launch {
                                            store.removeRecent(entry)
                                            showToast("Removed from list.")
                                        }
                                    },
                                    onOpenSearch = { route = AppRoute.Search },
                                    bottomContentPadding = 12.dp
                                )

                                MainTab.HISTORY -> HistoryScreen(
                                    history = appState.history,
                                    onOpenEntry = { h ->
                                        openRecentEntry(
                                            RecentFileEntry(
                                                uriString = h.uriString,
                                                cachedPath = h.cachedPath,
                                                name = h.name,
                                                sizeBytes = h.sizeBytes,
                                                pageCount = h.pageCount,
                                                lastOpenedMs = h.timestampMs
                                            )
                                        )
                                    },
                                    onShareEntry = { h ->
                                        shareEntry(
                                            RecentFileEntry(
                                                uriString = h.uriString,
                                                cachedPath = h.cachedPath,
                                                name = h.name,
                                                sizeBytes = h.sizeBytes,
                                                pageCount = h.pageCount,
                                                lastOpenedMs = h.timestampMs
                                            )
                                        )
                                    },
                                    onClearHistory = {
                                        scope.launch {
                                            store.clearHistory()
                                            showToast("History cleared.")
                                        }
                                    },
                                    bottomContentPadding = 12.dp
                                )
                                }
                            }
                        }
                    }
                }

                AppRoute.Search -> {
                    UniversalSearchScreen(
                        recents = appState.recents,
                        recentSearches = appState.settings.recentSearches,
                        onSelectTool = { tool ->
                            route = AppRoute.MainShell
                            launchTool(tool)
                        },
                        onOpenRecent = { entry ->
                            openRecentEntry(entry)
                        },
                        onRecordSearch = { q -> scope.launch { store.recordRecentSearch(q) } },
                        onClearRecentSearches = { scope.launch { store.clearRecentSearches() } },
                        onClose = { route = AppRoute.MainShell }
                    )
                }

                AppRoute.Appearance -> {
                    AppearanceScreen(
                        settings = appState.settings,
                        onUpdateSettings = { transform -> scope.launch { store.updateSettings(transform) } },
                        onResetAppearance = { scope.launch { store.resetAppearance() } },
                        onClose = { route = AppRoute.MainShell }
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
                            route = AppRoute.MainShell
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
                                    ),
                                    actionLabel = current.tool.name
                                )
                                lastOpenedPath = file.absolutePath
                                lastOpenedName = name
                                lastOpenedUri = ""
                                route = AppRoute.Reader(file.absolutePath, name, "", 0)
                            }
                        },
                        onClose = {
                            refreshJournals()
                            route = AppRoute.MainShell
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
                onOpenAppearance = { route = AppRoute.Appearance },
                onRestoreDefaultQuickTools = {
                    scope.launch {
                        store.setPinnedQuickTools(AppSettings.DEFAULT_QUICK_TOOL_IDS)
                    }
                },
                onDismiss = { showSettings = false }
            )
        }
    }
}
