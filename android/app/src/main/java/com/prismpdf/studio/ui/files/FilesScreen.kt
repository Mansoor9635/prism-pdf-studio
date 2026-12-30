package com.prismpdf.studio.ui.files

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.prismpdf.studio.core.theme.PrismSpacing
import com.prismpdf.studio.core.theme.PrismTheme
import com.prismpdf.studio.data.RecentFileEntry
import com.prismpdf.studio.ui.components.DocumentDetailsDialog
import com.prismpdf.studio.ui.components.DocumentListRow
import com.prismpdf.studio.ui.components.EmptyStateCard
import com.prismpdf.studio.ui.components.PrismIconButton
import com.prismpdf.studio.ui.components.PrismSecondaryButton
import com.prismpdf.studio.ui.components.RenameDocumentDialog
import java.io.File

private enum class FileSort(val label: String) {
    RECENT("Recent"),
    NAME("Name"),
    SIZE("Size")
}

/**
 * Local Documents screen listing all accessible cached/imported PDFs safely under scoped storage,
 * with sort controls, Rename / Share / Details / Remove actions, and direct SAF browse button.
 */
@Composable
fun FilesScreen(
    files: List<RecentFileEntry>,
    onOpenPdfPicker: () -> Unit,
    onCreateBlankPdf: () -> Unit,
    onOpenFile: (RecentFileEntry) -> Unit,
    onRenameFile: (RecentFileEntry, String) -> Unit,
    onShareFile: (RecentFileEntry) -> Unit,
    onRemoveFile: (RecentFileEntry) -> Unit,
    onOpenSearch: () -> Unit,
    bottomContentPadding: Dp = 24.dp
) {
    val colors = PrismTheme.colors
    val caps = PrismTheme.glass
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var sort by remember { mutableStateOf(FileSort.RECENT) }
    var renameTarget by remember { mutableStateOf<RecentFileEntry?>(null) }
    var detailsTarget by remember { mutableStateOf<RecentFileEntry?>(null) }

    val availableFiles = remember(files, sort) {
        val offlineOrLinked = files.filter {
            it.uriString.isNotBlank() || (it.cachedPath.isNotBlank() && File(it.cachedPath).exists())
        }
        when (sort) {
            FileSort.RECENT -> offlineOrLinked.sortedByDescending { it.lastOpenedMs }
            FileSort.NAME -> offlineOrLinked.sortedBy { it.name.lowercase() }
            FileSort.SIZE -> offlineOrLinked.sortedByDescending { it.sizeBytes }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    top = topInset + PrismSpacing.xs,
                    start = PrismSpacing.screen,
                    end = PrismSpacing.xs,
                    bottom = PrismSpacing.xs
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Files",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textPrimary
                )
                Text(
                    text = "${availableFiles.size} accessible ${if (availableFiles.size == 1) "document" else "documents"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textTertiary
                )
            }
            PrismIconButton(
                icon = Icons.Rounded.Search,
                contentDescription = "Search documents",
                onClick = onOpenSearch
            )
        }

        // Quick browse & blank creation row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PrismSpacing.screen, vertical = PrismSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(PrismSpacing.xs)
        ) {
            PrismSecondaryButton(
                text = "Browse device",
                icon = Icons.Rounded.FolderOpen,
                onClick = onOpenPdfPicker,
                modifier = Modifier.weight(1f)
            )
            PrismSecondaryButton(
                text = "Blank PDF",
                icon = Icons.Rounded.NoteAdd,
                onClick = onCreateBlankPdf,
                modifier = Modifier.weight(1f)
            )
        }

        // Sort filter chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PrismSpacing.screen),
            horizontalArrangement = Arrangement.spacedBy(PrismSpacing.xs)
        ) {
            FileSort.entries.forEach { option ->
                FilterChip(
                    selected = sort == option,
                    onClick = { sort = option },
                    label = { Text(option.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.accentContainer,
                        selectedLabelColor = colors.onAccentContainer
                    )
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = PrismSpacing.screen,
                end = PrismSpacing.screen,
                top = 4.dp,
                bottom = bottomContentPadding + PrismSpacing.lg
            ),
            verticalArrangement = Arrangement.spacedBy(PrismSpacing.xs)
        ) {
            if (availableFiles.isEmpty()) {
                item(key = "empty") {
                    EmptyStateCard(
                        icon = Icons.Rounded.FolderOpen,
                        title = "No files added yet",
                        subtitle = "Pick a PDF from your device or create a blank document to work completely offline.",
                        actionLabel = "Open a PDF",
                        onAction = onOpenPdfPicker
                    )
                }
            } else {
                items(availableFiles, key = { "file_${it.uriString}_${it.cachedPath}" }) { entry ->
                    DocumentListRow(
                        entry = entry,
                        onOpen = { onOpenFile(entry) },
                        onRename = { renameTarget = entry },
                        onShare = { onShareFile(entry) },
                        onDetails = { detailsTarget = entry },
                        onRemove = { onRemoveFile(entry) },
                        modifier = if (caps.reducedMotion) Modifier else Modifier.animateItem()
                    )
                }
            }
        }
    }

    renameTarget?.let { target ->
        RenameDocumentDialog(
            currentName = target.name,
            onConfirm = { newName ->
                onRenameFile(target, newName)
                renameTarget = null
            },
            onDismiss = { renameTarget = null }
        )
    }

    detailsTarget?.let { target ->
        DocumentDetailsDialog(
            entry = target,
            onDismiss = { detailsTarget = null }
        )
    }
}
