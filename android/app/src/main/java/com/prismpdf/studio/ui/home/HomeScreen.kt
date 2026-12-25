package com.prismpdf.studio.ui.home

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.prismpdf.studio.core.glass.GlassIconButton
import com.prismpdf.studio.core.glass.GlassSurface
import com.prismpdf.studio.core.glass.PrismCard
import com.prismpdf.studio.core.glass.PrismPrimaryButton
import com.prismpdf.studio.core.theme.PrismShapes
import com.prismpdf.studio.core.theme.PrismSpacing
import com.prismpdf.studio.core.theme.PrismTheme
import com.prismpdf.studio.core.util.FileHelpers
import com.prismpdf.studio.data.DocumentJournal
import com.prismpdf.studio.data.PdfToolSpec
import com.prismpdf.studio.data.RecentFileEntry
import com.prismpdf.studio.data.ToolCatalog
import com.prismpdf.studio.pdf.PdfRenderEngine
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Calm, liquid-glass-crowned Home screen:
 * - Large collapsing title header
 * - Floating glass search pill filtering all 43 PDF tools + recent files
 * - Recent files strip with lazy RGB_565 real PDF page thumbnails
 * - Recovery banner when crash-safe EditJournal finds unsaved edits from a killed process
 * - Categorized 43-tool hub + adaptive multi-column grid on tablets/foldables
 */
@Composable
fun HomeScreen(
    recents: List<RecentFileEntry>,
    pendingJournals: List<DocumentJournal>,
    isTabletWidth: Boolean,
    onOpenPdfPicker: () -> Unit,
    onCreateBlankPdf: () -> Unit,
    onOpenRecent: (RecentFileEntry) -> Unit,
    onRecoverJournal: (DocumentJournal) -> Unit,
    onDiscardJournal: (DocumentJournal) -> Unit,
    onSelectTool: (PdfToolSpec) -> Unit,
    onOpenSettings: () -> Unit
) {
    val colors = PrismTheme.colors
    val hazeState = rememberHazeState()
    val listState = rememberLazyListState()
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("popular") }

    val filteredTools = remember(selectedCategory, query) {
        ToolCatalog.filterByCategory(selectedCategory, query)
    }
    val filteredRecents = remember(recents, query) {
        if (query.isBlank()) recents
        else recents.filter { it.name.contains(query, ignoreCase = true) }
    }
    val isCollapsed by remember {
        derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 72 }
    }

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(hazeState),
            contentPadding = PaddingValues(
                top = topInset + 84.dp,
                bottom = bottomInset + 96.dp,
                start = PrismSpacing.md,
                end = PrismSpacing.md
            ),
            verticalArrangement = Arrangement.spacedBy(PrismSpacing.md)
        ) {
            // Large collapsing title inside scroll flow
            item(key = "title") {
                Column(modifier = Modifier.padding(top = PrismSpacing.xs)) {
                    Text(
                        text = "PrismPDF Studio",
                        style = MaterialTheme.typography.displaySmall,
                        color = colors.textPrimary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "43 offline PDF tools • Local & private",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                }
            }

            // Recovery banner if unsaved edits survived process death
            if (pendingJournals.isNotEmpty()) {
                item(key = "recovery") {
                    val journal = pendingJournals.first()
                    PrismCard(
                        modifier = Modifier.fillMaxWidth(),
                        shape = PrismShapes.card
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.accentSubtle)
                                .padding(PrismSpacing.sm),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Restore,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(PrismSpacing.xs))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Unsaved edits recovered",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "${journal.displayName} • ${journal.ops.size} pending changes",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "Discard",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.textSecondary,
                                modifier = Modifier
                                    .clip(PrismShapes.control)
                                    .clickable { onDiscardJournal(journal) }
                                    .padding(horizontal = 8.dp, vertical = 10.dp)
                            )
                            Text(
                                text = "Resume",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.accent,
                                modifier = Modifier
                                    .clip(PrismShapes.control)
                                    .clickable { onRecoverJournal(journal) }
                                    .padding(horizontal = 8.dp, vertical = 10.dp)
                            )
                        }
                    }
                }
            }

            // Quick open / blank PDF actions
            item(key = "actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(PrismSpacing.xs)
                ) {
                    PrismPrimaryButton(
                        text = "Open PDF",
                        icon = Icons.Rounded.Add,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenPdfPicker
                    )
                    PrismCard(
                        modifier = Modifier.height(PrismSpacing.minTouchTarget),
                        shape = PrismShapes.control,
                        onClick = onCreateBlankPdf
                    ) {
                        Row(
                            modifier = Modifier
                                .height(PrismSpacing.minTouchTarget)
                                .padding(horizontal = PrismSpacing.md),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NoteAdd,
                                contentDescription = null,
                                tint = colors.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Blank PDF",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.textPrimary
                            )
                        }
                    }
                }
            }

            // Recent Files as real page thumbnails
            item(key = "recents_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Recent files",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.textPrimary
                    )
                    if (recents.isNotEmpty()) {
                        Text(
                            text = if (recents.size == 1) "1 doc" else "${recents.size} docs",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textTertiary
                        )
                    }
                }
            }

            item(key = "recents_strip") {
                if (filteredRecents.isEmpty()) {
                    PrismCard(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onOpenPdfPicker
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(PrismSpacing.md),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(PrismShapes.control)
                                    .background(colors.accentSubtle),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = colors.accent
                                )
                            }
                            Spacer(Modifier.width(PrismSpacing.sm))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "No recent PDFs yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "Tap to open a document or pick any tool below.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    }
                } else {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(PrismSpacing.sm)
                    ) {
                        items(filteredRecents, key = { it.uriString + it.cachedPath }) { entry ->
                            RecentThumbnailCard(entry = entry, onClick = { onOpenRecent(entry) })
                        }
                    }
                }
            }

            // Tool categories
            item(key = "tools_header") {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Tools",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "${ToolCatalog.TOOLS.size} total",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textTertiary
                        )
                    }
                    Spacer(Modifier.height(PrismSpacing.xs))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(PrismSpacing.xs)) {
                        items(ToolCatalog.CATEGORIES, key = { it.id }) { cat ->
                            val selected = query.isBlank() && selectedCategory == cat.id
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    query = ""
                                    selectedCategory = cat.id
                                },
                                label = { Text(cat.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.accentSubtle,
                                    selectedLabelColor = colors.accent
                                )
                            )
                        }
                        item(key = "all_chip") {
                            FilterChip(
                                selected = query.isBlank() && selectedCategory == "all",
                                onClick = {
                                    query = ""
                                    selectedCategory = "all"
                                },
                                label = { Text("All 43") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = colors.accentSubtle,
                                    selectedLabelColor = colors.accent
                                )
                            )
                        }
                    }
                }
            }

            // Tool cards rendered in rows (adaptive 2 or 3 cols inside LazyColumn)
            val cols = if (isTabletWidth) 3 else 2
            val rows = filteredTools.chunked(cols)
            items(rows.size, key = { "toolrow_${selectedCategory}_${query}_$it" }) { rowIndex ->
                val rowTools = rows[rowIndex]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(PrismSpacing.xs)
                ) {
                    rowTools.forEach { tool ->
                        ToolTileCard(
                            tool = tool,
                            modifier = Modifier.weight(1f),
                            onClick = { onSelectTool(tool) }
                        )
                    }
                    repeat(cols - rowTools.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        // Subtle status bar scrim so scrolled cards never clash with clock/battery icons
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .height(topInset + 20.dp)
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        colors = listOf(colors.background.copy(alpha = 0.92f), colors.background.copy(alpha = 0f))
                    )
                )
        )

        // Floating glass top chrome: search pill + Settings button (never glass-on-glass)
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(top = topInset + PrismSpacing.xs, start = PrismSpacing.md, end = PrismSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PrismSpacing.xs)
        ) {
            GlassSurface(
                modifier = Modifier
                    .weight(1f)
                    .height(PrismSpacing.minTouchTarget),
                hazeState = hazeState,
                shape = PrismShapes.pill,
                elevation = if (isCollapsed) 10.dp else 4.dp,
                blurRadius = 20.dp,
                allowRefraction = false
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = PrismSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(PrismSpacing.xs))
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                text = "Search files & 43 tools",
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.textTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.textPrimary),
                            cursorBrush = SolidColor(colors.accent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    AnimatedVisibility(visible = query.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear search",
                            tint = colors.textSecondary,
                            modifier = Modifier
                                .size(20.dp)
                                .clickable { query = "" }
                        )
                    }
                }
            }

            GlassIconButton(
                icon = Icons.Rounded.Settings,
                contentDescription = "Open settings",
                hazeState = hazeState,
                useStandaloneGlass = true,
                onClick = onOpenSettings
            )
        }
    }
}

@Composable
private fun RecentThumbnailCard(
    entry: RecentFileEntry,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val colors = PrismTheme.colors
    var thumbBitmap by remember(entry.cachedPath) { mutableStateOf<android.graphics.Bitmap?>(null) }

    LaunchedEffect(entry.cachedPath) {
        if (entry.cachedPath.isNotBlank()) {
            thumbBitmap = withContext(Dispatchers.IO) {
                val src = File(entry.cachedPath)
                if (!src.exists()) return@withContext null
                val thumbFile = File(context.cacheDir, "thumbs/${FileHelpers.sha256Short(entry.cachedPath)}.jpg")
                PdfRenderEngine.renderThumbnailToFile(src, thumbFile, widthPx = 240)
                if (thumbFile.exists()) BitmapFactory.decodeFile(thumbFile.absolutePath) else null
            }
        }
    }

    PrismCard(
        modifier = Modifier.width(132.dp),
        shape = PrismShapes.card,
        onClick = onClick
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.77f)
                .background(colors.readerCanvas),
            contentAlignment = Alignment.Center
        ) {
            val bmp = thumbBitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Preview of ${entry.name}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Description,
                    contentDescription = null,
                    tint = colors.textTertiary,
                    modifier = Modifier.size(32.dp)
                )
            }
            if (entry.pageCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(PrismShapes.pill)
                        .background(colors.glassSolidFallback)
                        .border(0.5.dp, colors.hairline, PrismShapes.pill)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "${entry.pageCount}p",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textPrimary
                    )
                }
            }
        }
        Column(modifier = Modifier.padding(horizontal = PrismSpacing.xs, vertical = 8.dp)) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.labelLarge,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = FileHelpers.formatBytes(entry.sizeBytes),
                style = MaterialTheme.typography.labelSmall,
                color = colors.textTertiary,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ToolTileCard(
    tool: PdfToolSpec,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = PrismTheme.colors
    PrismCard(
        modifier = modifier,
        shape = PrismShapes.card,
        onClick = onClick
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(PrismSpacing.sm)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(PrismShapes.control)
                    .background(colors.accentSubtle),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = tool.icon,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.height(PrismSpacing.xs))
            Text(
                text = tool.name,
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = tool.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
