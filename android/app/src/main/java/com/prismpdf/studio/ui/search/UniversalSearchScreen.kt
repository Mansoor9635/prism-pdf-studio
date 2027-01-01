package com.prismpdf.studio.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.prismpdf.studio.core.theme.PrismShapes
import com.prismpdf.studio.core.theme.PrismSpacing
import com.prismpdf.studio.core.theme.PrismTheme
import com.prismpdf.studio.data.PdfToolSpec
import com.prismpdf.studio.data.RecentFileEntry
import com.prismpdf.studio.data.ToolCatalog
import com.prismpdf.studio.ui.components.DocumentListRow
import com.prismpdf.studio.ui.components.EmptyStateCard
import com.prismpdf.studio.ui.components.PrismIconButton
import com.prismpdf.studio.ui.components.ToolIconBadge

/**
 * Fast, 100% local Universal Search covering:
 * - All 43 PDF tools with synonym matching ("Reduce size" -> Compress, "Lock document" -> Protect, etc.)
 * - Recent document filenames
 * - Persistent recent search chips
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UniversalSearchScreen(
    recents: List<RecentFileEntry>,
    recentSearches: List<String>,
    onSelectTool: (PdfToolSpec) -> Unit,
    onOpenRecent: (RecentFileEntry) -> Unit,
    onRecordSearch: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onClose: () -> Unit
) {
    val colors = PrismTheme.colors
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val focusRequester = remember { FocusRequester() }
    var query by remember { mutableStateOf("") }

    BackHandler(onBack = onClose)

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val matchingTools = remember(query) {
        if (query.isBlank()) emptyList() else ToolCatalog.searchTools(query)
    }
    val matchingDocs = remember(query, recents) {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) emptyList()
        else recents.filter { it.name.lowercase().contains(needle) }.distinctBy { "${it.uriString}|${it.cachedPath}" }
    }

    val suggestions = listOf("Reduce size", "Combine PDFs", "Add signature", "Remove pages", "Lock document", "Pictures to PDF")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = topInset + PrismSpacing.xs, start = PrismSpacing.xs, end = PrismSpacing.screen, bottom = PrismSpacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PrismIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back",
                onClick = onClose
            )
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(PrismSpacing.searchBarHeight)
                    .clip(PrismShapes.input)
                    .background(colors.surface)
                    .border(1.dp, colors.accentBorder, PrismShapes.input)
                    .padding(horizontal = PrismSpacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(PrismSpacing.xs))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search tools or documents",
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
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onRecordSearch(query) }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )
                }
                if (query.isNotEmpty()) {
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

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = PrismSpacing.screen,
                end = PrismSpacing.screen,
                top = PrismSpacing.xs,
                bottom = bottomInset + PrismSpacing.lg
            ),
            verticalArrangement = Arrangement.spacedBy(PrismSpacing.sm)
        ) {
            if (query.isBlank()) {
                if (recentSearches.isNotEmpty()) {
                    item(key = "recent_searches") {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Recent searches", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                                TextButton(onClick = onClearRecentSearches) {
                                    Text("Clear", color = colors.textSecondary)
                                }
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(PrismSpacing.xs),
                                verticalArrangement = Arrangement.spacedBy(PrismSpacing.xs)
                            ) {
                                recentSearches.forEach { term ->
                                    AssistChip(
                                        onClick = { query = term },
                                        label = { Text(term, color = colors.textPrimary) },
                                        leadingIcon = { Icon(Icons.Rounded.History, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(16.dp)) },
                                        colors = AssistChipDefaults.assistChipColors(containerColor = colors.surface),
                                        border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = colors.hairline)
                                    )
                                }
                            }
                        }
                    }
                }
                item(key = "try_queries") {
                    Column {
                        Spacer(Modifier.height(4.dp))
                        Text("Try searching for", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                        Spacer(Modifier.height(PrismSpacing.xs))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(PrismSpacing.xs),
                            verticalArrangement = Arrangement.spacedBy(PrismSpacing.xs)
                        ) {
                            suggestions.forEach { term ->
                                AssistChip(
                                    onClick = {
                                        query = term
                                        onRecordSearch(term)
                                    },
                                    label = { Text(term, color = colors.textPrimary) },
                                    colors = AssistChipDefaults.assistChipColors(containerColor = colors.surface),
                                    border = AssistChipDefaults.assistChipBorder(enabled = true, borderColor = colors.hairline)
                                )
                            }
                        }
                    }
                }
            } else if (matchingTools.isEmpty() && matchingDocs.isEmpty()) {
                item(key = "no_results") {
                    EmptyStateCard(
                        icon = Icons.Rounded.Search,
                        title = "No matching tools or documents",
                        subtitle = "No results found for \"$query\". Try another keyword such as compress, merge, or sign."
                    )
                }
            } else {
                if (matchingTools.isNotEmpty()) {
                    item(key = "tools_header") {
                        Text(
                            text = "Tools (${matchingTools.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textSecondary
                        )
                    }
                    items(matchingTools, key = { "srch_tool_${it.id}" }) { tool ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(PrismShapes.card)
                                .background(colors.surface)
                                .border(1.dp, colors.hairline, PrismShapes.card)
                                .clickable {
                                    onRecordSearch(query)
                                    onSelectTool(tool)
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ToolIconBadge(icon = tool.icon, size = 40.dp, iconSize = 20.dp)
                            Spacer(Modifier.width(PrismSpacing.sm))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tool.name, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                                Text(
                                    tool.subtitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                if (matchingDocs.isNotEmpty()) {
                    item(key = "docs_header") {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Documents (${matchingDocs.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.textSecondary
                        )
                    }
                    items(matchingDocs, key = { "srch_doc_${it.uriString}_${it.cachedPath}" }) { entry ->
                        DocumentListRow(
                            entry = entry,
                            onOpen = {
                                onRecordSearch(query)
                                onOpenRecent(entry)
                            }
                        )
                    }
                }
            }
        }
    }
}
