package com.prismpdf.studio.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prismpdf.studio.core.theme.PrismMotion
import com.prismpdf.studio.core.theme.PrismShapes
import com.prismpdf.studio.core.theme.PrismSpacing
import com.prismpdf.studio.core.theme.PrismTheme
import com.prismpdf.studio.data.DocumentJournal
import com.prismpdf.studio.data.PdfToolSpec
import com.prismpdf.studio.data.RecentFileEntry
import com.prismpdf.studio.data.ToolCatalog
import com.prismpdf.studio.ui.components.DocumentDetailsDialog
import com.prismpdf.studio.ui.components.DocumentListRow
import com.prismpdf.studio.ui.components.EmptyStateCard
import com.prismpdf.studio.ui.components.PrismIconButton
import com.prismpdf.studio.ui.components.PrismSecondaryButton
import com.prismpdf.studio.ui.components.RenameDocumentDialog
import com.prismpdf.studio.ui.components.ToolIconBadge

/**
 * Clean, action-first Home screen for PrismPDF Studio (Android):
 * - Compact brand top bar (PrismPDF Studio + "Private. Powerful. Offline." + Search & Settings)
 * - Friendly prompt ("What do you want to do?")
 * - Prominent 56dp primary "Open a PDF" CTA + quieter "Create blank PDF" secondary action
 * - Compact horizontal Recent files rows (up to 3) with "See all" and 3-dot overflow menus
 * - Compact 4-column Quick tools grid (7 customizable shortcuts + "More tools")
 */
@Composable
fun HomeScreen(
    recents: List<RecentFileEntry>,
    pendingJournals: List<DocumentJournal>,
    pinnedQuickToolIds: List<String>,
    onOpenPdfPicker: () -> Unit,
    onCreateBlankPdf: () -> Unit,
    onOpenRecent: (RecentFileEntry) -> Unit,
    onRenameRecent: (RecentFileEntry, String) -> Unit,
    onShareRecent: (RecentFileEntry) -> Unit,
    onRemoveRecent: (RecentFileEntry) -> Unit,
    onRecoverJournal: (DocumentJournal) -> Unit,
    onDiscardJournal: (DocumentJournal) -> Unit,
    onSelectTool: (PdfToolSpec) -> Unit,
    onOpenAllTools: () -> Unit,
    onOpenSeeAllRecents: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    bottomContentPadding: androidx.compose.ui.unit.Dp = 24.dp
) {
    val colors = PrismTheme.colors
    val caps = PrismTheme.glass
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    var renameTarget by remember { mutableStateOf<RecentFileEntry?>(null) }
    var detailsTarget by remember { mutableStateOf<RecentFileEntry?>(null) }

    val quickTools = remember(pinnedQuickToolIds) {
        val resolved = pinnedQuickToolIds.mapNotNull { ToolCatalog.BY_ID[it] }
        if (resolved.size >= 7) resolved.take(7)
        else (resolved + ToolCatalog.TOOLS.filterNot { t -> resolved.any { it.id == t.id } }).take(7)
    }

    val topRecents = remember(recents) { recents.take(3) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        // Compact Top App Bar (no oversized brand hero)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.background)
                .padding(
                    top = topInset + PrismSpacing.xs,
                    start = PrismSpacing.screen,
                    end = PrismSpacing.xs,
                    bottom = PrismSpacing.xs
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Subtle precision document mark in active accent color
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(colors.accent),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Description,
                    contentDescription = null,
                    tint = colors.onAccent,
                    modifier = Modifier.size(19.dp)
                )
            }
            Spacer(Modifier.width(PrismSpacing.sm))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "PrismPDF Studio",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Private. Powerful. Offline.",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textTertiary,
                    maxLines = 1
                )
            }
            PrismIconButton(
                icon = Icons.Rounded.Search,
                contentDescription = "Search tools and documents",
                onClick = onOpenSearch
            )
            PrismIconButton(
                icon = Icons.Rounded.Settings,
                contentDescription = "Open settings",
                onClick = onOpenSettings
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = PrismSpacing.screen,
                end = PrismSpacing.screen,
                top = PrismSpacing.xs,
                bottom = bottomContentPadding + PrismSpacing.md
            ),
            verticalArrangement = Arrangement.spacedBy(PrismSpacing.lg)
        ) {
            // Crash-safe recovery banner (only when pending edits exist)
            if (pendingJournals.isNotEmpty()) {
                item(key = "recovery") {
                    val journal = pendingJournals.first()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(PrismShapes.card)
                            .background(colors.accentContainer)
                            .border(1.dp, colors.accentBorder, PrismShapes.card)
                            .padding(horizontal = PrismSpacing.sm, vertical = PrismSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Restore,
                            contentDescription = null,
                            tint = colors.onAccentContainer,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(PrismSpacing.xs))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Unsaved edits recovered",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.onAccentContainer
                            )
                            Text(
                                text = "${journal.displayName} • ${journal.ops.size} changes",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onAccentContainer.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(onClick = { onDiscardJournal(journal) }) {
                            Text("Discard", color = colors.onAccentContainer.copy(alpha = 0.78f))
                        }
                        TextButton(onClick = { onRecoverJournal(journal) }) {
                            Text("Resume", color = colors.onAccentContainer, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            // Action-oriented welcome + primary & secondary document CTAs
            item(key = "hero_actions") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "What do you want to do?",
                        style = MaterialTheme.typography.headlineMedium,
                        color = colors.textPrimary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Get started with your documents.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary
                    )
                    Spacer(Modifier.height(PrismSpacing.md))

                    // Primary full-width 56dp accent CTA
                    val openInteraction = remember { MutableInteractionSource() }
                    val openPressed by openInteraction.collectIsPressedAsState()
                    val openScale by animateFloatAsState(
                        targetValue = if (openPressed && !caps.reducedMotion) PrismMotion.PressScale else 1f,
                        animationSpec = PrismMotion.crispSpring(),
                        label = "openPdfPress"
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(PrismSpacing.primaryButtonHeight)
                            .graphicsLayer {
                                scaleX = openScale
                                scaleY = openScale
                            }
                            .clip(PrismShapes.card)
                            .background(if (openPressed) colors.accentPressed else colors.accent)
                            .clickable(
                                role = Role.Button,
                                interactionSource = openInteraction,
                                indication = null,
                                onClick = onOpenPdfPicker
                            )
                            .padding(horizontal = PrismSpacing.lg),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = colors.onAccent,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(PrismSpacing.sm))
                        Text(
                            text = "Open a PDF",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onAccent
                        )
                    }

                    Spacer(Modifier.height(PrismSpacing.xs))

                    // Quieter secondary action
                    PrismSecondaryButton(
                        text = "Create blank PDF",
                        icon = Icons.Rounded.NoteAdd,
                        onClick = onCreateBlankPdf,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(PrismSpacing.secondaryButtonHeight)
                    )
                }
            }

            // Recent files section (grouped tightly so header and rows share an 8dp rhythm)
            item(key = "recents_section") {
                Column(verticalArrangement = Arrangement.spacedBy(PrismSpacing.xs)) {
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
                                text = "See all",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.accent,
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 40.dp)
                                    .clip(PrismShapes.control)
                                    .clickable(onClick = onOpenSeeAllRecents)
                                    .padding(horizontal = PrismSpacing.xs, vertical = PrismSpacing.xs)
                            )
                        }
                    }

                    if (topRecents.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.Rounded.Description,
                            title = "Your documents live here",
                            subtitle = "Open a PDF from your device to start editing, signing or organizing it.",
                            actionLabel = "Open PDF",
                            onAction = onOpenPdfPicker
                        )
                    } else {
                        topRecents.forEach { entry ->
                            DocumentListRow(
                                entry = entry,
                                onOpen = { onOpenRecent(entry) },
                                onRename = { renameTarget = entry },
                                onShare = { onShareRecent(entry) },
                                onDetails = { detailsTarget = entry },
                                onRemove = { onRemoveRecent(entry) }
                            )
                        }
                    }
                }
            }

            // Quick tools section (compact 4-column adaptive icon grid)
            item(key = "quick_tools") {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Quick tools",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "All ${ToolCatalog.TOOLS.size} tools",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.accent,
                            modifier = Modifier
                                .defaultMinSize(minHeight = 40.dp)
                                .clip(PrismShapes.control)
                                .clickable(onClick = onOpenAllTools)
                                .padding(horizontal = PrismSpacing.xs, vertical = PrismSpacing.xs)
                        )
                    }
                    Spacer(Modifier.height(PrismSpacing.xs))

                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val cols = when {
                            maxWidth >= 600.dp -> 4
                            maxWidth < 330.dp -> 3
                            else -> 4
                        }
                        val itemsList: List<Pair<String, Pair<ImageVector, () -> Unit>>> =
                            quickTools.map { tool ->
                                ToolCatalog.quickLabel(tool) to (tool.icon to { onSelectTool(tool) })
                            } + ("More tools" to (Icons.Rounded.Apps to onOpenAllTools))

                        val rows = itemsList.chunked(cols)
                        Column(verticalArrangement = Arrangement.spacedBy(PrismSpacing.xs)) {
                            rows.forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(PrismSpacing.xs)
                                ) {
                                    row.forEach { (label, pair) ->
                                        QuickToolTile(
                                            label = label,
                                            icon = pair.first,
                                            isMoreTile = label == "More tools",
                                            onClick = pair.second,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    repeat(cols - row.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        RenameDocumentDialog(
            currentName = target.name,
            onConfirm = { newName ->
                onRenameRecent(target, newName)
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

@Composable
private fun QuickToolTile(
    label: String,
    icon: ImageVector,
    isMoreTile: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = PrismTheme.colors
    val caps = PrismTheme.glass
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !caps.reducedMotion) PrismMotion.PressScale else 1f,
        animationSpec = PrismMotion.crispSpring(),
        label = "quickToolPress"
    )

    Column(
        modifier = modifier
            .defaultMinSize(minHeight = 82.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(PrismShapes.card)
            .background(if (pressed) colors.surfacePressed else colors.surface)
            .border(1.dp, if (pressed) colors.accentBorder else colors.hairline, PrismShapes.card)
            .clickable(
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = PrismSpacing.fine, vertical = PrismSpacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        ToolIconBadge(
            icon = icon,
            size = 40.dp,
            iconSize = 20.dp,
            highlighted = isMoreTile
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 12.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.Medium
            ),
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
