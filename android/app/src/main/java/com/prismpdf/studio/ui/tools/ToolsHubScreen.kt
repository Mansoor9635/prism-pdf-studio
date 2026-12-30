package com.prismpdf.studio.ui.tools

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.prismpdf.studio.core.theme.PrismShapes
import com.prismpdf.studio.core.theme.PrismSpacing
import com.prismpdf.studio.core.theme.PrismTheme
import com.prismpdf.studio.data.PdfToolSpec
import com.prismpdf.studio.data.ToolCatalog
import com.prismpdf.studio.ui.components.EmptyStateCard
import com.prismpdf.studio.ui.components.PrismIconButton
import com.prismpdf.studio.ui.components.ToolIconBadge

/**
 * Dedicated Tools Hub displaying all 43 offline PDF tools with:
 * - Instant synonym-aware search
 * - Category filter chips (Edit & Sign, Organize, Convert, Optimize, Protect, Create, Utilities)
 * - Alphabetical sort toggle
 * - Favorite/Pin-to-Home quick tools support
 */
@Composable
fun ToolsHubScreen(
    favoriteToolIds: Set<String>,
    pinnedQuickToolIds: List<String>,
    initialCategory: String = "all",
    onSelectTool: (PdfToolSpec) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onToggleQuickPin: (String) -> Unit,
    bottomContentPadding: Dp = 24.dp
) {
    val colors = PrismTheme.colors
    val caps = PrismTheme.glass
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember(initialCategory) { mutableStateOf(initialCategory) }
    var sortAZ by remember { mutableStateOf(false) }

    val tools = remember(selectedCategory, favoriteToolIds, query, sortAZ) {
        ToolCatalog.filterForHub(selectedCategory, favoriteToolIds, query, sortAZ)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        // Header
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
                    text = "All Tools",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.textPrimary
                )
                Text(
                    text = "${ToolCatalog.TOOLS.size} offline utilities",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textTertiary
                )
            }
            PrismIconButton(
                icon = Icons.Rounded.SortByAlpha,
                contentDescription = if (sortAZ) "Sort by category order" else "Sort alphabetically",
                selected = sortAZ,
                onClick = { sortAZ = !sortAZ }
            )
        }

        // Compact inline search bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PrismSpacing.screen, vertical = PrismSpacing.xs)
                .height(PrismSpacing.searchBarHeight)
                .clip(PrismShapes.input)
                .background(colors.surface)
                .border(1.dp, colors.hairline, PrismShapes.input)
                .padding(horizontal = PrismSpacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = colors.textTertiary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(PrismSpacing.xs))
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search tools (e.g. reduce size, lock, docx)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.accent),
                    modifier = Modifier.fillMaxWidth()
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

        // Category chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = PrismSpacing.screen, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(PrismSpacing.xs)
        ) {
            items(ToolCatalog.HUB_CATEGORIES, key = { it.id }) { cat ->
                val selected = query.isBlank() && selectedCategory == cat.id
                FilterChip(
                    selected = selected,
                    onClick = {
                        query = ""
                        selectedCategory = cat.id
                    },
                    label = { Text(cat.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = colors.accentContainer,
                        selectedLabelColor = colors.onAccentContainer
                    )
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        // Tool list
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
            if (tools.isEmpty()) {
                item(key = "empty") {
                    EmptyStateCard(
                        icon = if (selectedCategory == "favorites") Icons.Rounded.StarOutline else Icons.Rounded.Search,
                        title = if (selectedCategory == "favorites") "No pinned tools yet" else "No matching tools found",
                        subtitle = if (selectedCategory == "favorites") {
                            "Tap the star icon on any tool to keep it handy here."
                        } else {
                            "Try searching with a different keyword like compress, merge, or sign."
                        },
                        actionLabel = if (query.isNotEmpty()) "Clear search" else null,
                        onAction = if (query.isNotEmpty()) ({ query = "" }) else null
                    )
                }
            } else {
                items(tools, key = { it.id }) { tool ->
                    val isFav = tool.id in favoriteToolIds
                    val isPinnedHome = tool.id in pinnedQuickToolIds
                    Row(
                        modifier = Modifier
                            .then(if (caps.reducedMotion) Modifier else Modifier.animateItem())
                            .fillMaxWidth()
                            .clip(PrismShapes.card)
                            .background(colors.surface)
                            .border(1.dp, colors.hairline, PrismShapes.card)
                            .clickable { onSelectTool(tool) }
                            .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ToolIconBadge(icon = tool.icon, size = 44.dp, iconSize = 22.dp)
                        Spacer(Modifier.width(PrismSpacing.sm))
                        Column(modifier = Modifier.weight(1f)) {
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
                        PrismIconButton(
                            icon = Icons.Rounded.PushPin,
                            contentDescription = if (isPinnedHome) "Remove ${tool.name} from Home quick tools" else "Pin ${tool.name} to Home quick tools",
                            tint = if (isPinnedHome) colors.accent else colors.textTertiary,
                            onClick = { onToggleQuickPin(tool.id) }
                        )
                        PrismIconButton(
                            icon = if (isFav) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                            contentDescription = if (isFav) "Unfavorite ${tool.name}" else "Favorite ${tool.name}",
                            tint = if (isFav) colors.accent else colors.textTertiary,
                            onClick = { onToggleFavorite(tool.id) }
                        )
                    }
                }
            }
        }
    }
}
