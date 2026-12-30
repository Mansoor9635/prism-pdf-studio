package com.prismpdf.studio.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.prismpdf.studio.core.theme.PrismShapes
import com.prismpdf.studio.core.theme.PrismSpacing
import com.prismpdf.studio.core.theme.PrismTheme
import com.prismpdf.studio.data.HistoryEntry
import com.prismpdf.studio.data.RecentFileEntry
import com.prismpdf.studio.ui.components.DocumentListRow
import com.prismpdf.studio.ui.components.EmptyStateCard
import com.prismpdf.studio.ui.components.PrismIconButton

/**
 * Activity & processed document history showing opened PDFs and tool outputs with action badges.
 * Clearing history never deletes actual PDF files on the device.
 */
@Composable
fun HistoryScreen(
    history: List<HistoryEntry>,
    onOpenEntry: (HistoryEntry) -> Unit,
    onShareEntry: (HistoryEntry) -> Unit,
    onClearHistory: () -> Unit,
    bottomContentPadding: Dp = 24.dp
) {
    val colors = PrismTheme.colors
    val caps = PrismTheme.glass
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var confirmClear by remember { mutableStateOf(false) }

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
                    text = "History",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textPrimary
                )
                Text(
                    text = "Recent reads & processed outputs",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textTertiary
                )
            }
            if (history.isNotEmpty()) {
                PrismIconButton(
                    icon = Icons.Rounded.DeleteSweep,
                    contentDescription = "Clear history",
                    onClick = { confirmClear = true }
                )
            }
        }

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
            if (history.isEmpty()) {
                item(key = "empty") {
                    EmptyStateCard(
                        icon = Icons.Rounded.History,
                        title = "No activity yet",
                        subtitle = "Documents you open, merge, compress, or convert appear here for quick reopening."
                    )
                }
            } else {
                items(history, key = { it.id }) { item ->
                    val asRecent = RecentFileEntry(
                        uriString = item.uriString,
                        cachedPath = item.cachedPath,
                        name = item.name,
                        sizeBytes = item.sizeBytes,
                        pageCount = item.pageCount,
                        lastOpenedMs = item.timestampMs
                    )
                    DocumentListRow(
                        entry = asRecent,
                        badgeLabel = item.actionLabel,
                        onOpen = { onOpenEntry(item) },
                        onShare = { onShareEntry(item) },
                        modifier = if (caps.reducedMotion) Modifier else Modifier.animateItem()
                    )
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = colors.surfaceElevated,
            titleContentColor = colors.textPrimary,
            textContentColor = colors.textSecondary,
            shape = PrismShapes.dialog,
            title = { Text("Clear history?") },
            text = { Text("This clears the activity list only. Your actual PDF files remain safe on your device.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    onClearHistory()
                }) {
                    Text("Clear", color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel", color = colors.textSecondary) }
            }
        )
    }
}
