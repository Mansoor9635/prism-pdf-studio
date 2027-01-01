package com.prismpdf.studio.ui.components

import android.graphics.BitmapFactory
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.prismpdf.studio.core.theme.PrismMotion
import com.prismpdf.studio.core.theme.PrismShapes
import com.prismpdf.studio.core.theme.PrismSpacing
import com.prismpdf.studio.core.theme.PrismTheme
import com.prismpdf.studio.core.util.FileHelpers
import com.prismpdf.studio.data.RecentFileEntry
import com.prismpdf.studio.pdf.PdfRenderEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun formatRelativeDate(timestampMs: Long): String {
    if (timestampMs <= 0L) return ""
    val diffMs = (System.currentTimeMillis() - timestampMs).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    val hours = mins / 60L
    val days = hours / 24L
    return when {
        mins < 1 -> "Just now"
        mins < 60 -> "${mins}m ago"
        hours < 24 -> "${hours}h ago"
        days == 1L -> "Yesterday"
        days < 7 -> "${days}d ago"
        else -> SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(timestampMs))
    }
}

/**
 * Compact 48dp accessible icon button with subtle press compression.
 */
@Composable
fun PrismIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color? = null,
    selected: Boolean = false,
    enabled: Boolean = true
) {
    val colors = PrismTheme.colors
    val caps = PrismTheme.glass
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !caps.reducedMotion) PrismMotion.PressScale else 1f,
        animationSpec = PrismMotion.crispSpring(),
        label = "prismIconScale"
    )
    Box(
        modifier = modifier
            .size(PrismSpacing.minTouchTarget)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(
                when {
                    selected -> colors.accentSubtle
                    pressed -> colors.surfacePressed
                    else -> Color.Transparent
                }
            )
            .semantics { this.contentDescription = contentDescription }
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint ?: when {
                !enabled -> colors.textTertiary.copy(alpha = 0.5f)
                selected -> colors.accent
                else -> colors.textPrimary
            },
            modifier = Modifier.size(22.dp)
        )
    }
}

/**
 * Compact tinted icon container derived strictly from the active theme accent.
 */
@Composable
fun ToolIconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 22.dp,
    highlighted: Boolean = false
) {
    val colors = PrismTheme.colors
    Box(
        modifier = modifier
            .size(size)
            .clip(PrismShapes.iconBox)
            .background(if (highlighted) colors.accent else colors.accentSubtle),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (highlighted) colors.onAccent else colors.accent,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Compact horizontal document row used on Home (Recent files), Files, and History.
 * Includes a lazy RGB_565 mini-thumbnail, real metadata only, and a 3-dot overflow menu.
 */
@Composable
fun DocumentListRow(
    entry: RecentFileEntry,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    onRename: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    onDetails: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    badgeLabel: String? = null
) {
    val context = LocalContext.current
    val colors = PrismTheme.colors
    val caps = PrismTheme.glass
    var menuExpanded by remember { mutableStateOf(false) }
    var thumb by remember(entry.cachedPath) { mutableStateOf<android.graphics.Bitmap?>(null) }

    LaunchedEffect(entry.cachedPath) {
        if (entry.cachedPath.isNotBlank()) {
            thumb = withContext(Dispatchers.IO) {
                val src = File(entry.cachedPath)
                if (!src.exists()) return@withContext null
                val thumbFile = File(context.cacheDir, "thumbs/${FileHelpers.sha256Short(entry.cachedPath)}_sm.jpg")
                PdfRenderEngine.renderThumbnailToFile(src, thumbFile, widthPx = 128)
                if (thumbFile.exists()) BitmapFactory.decodeFile(thumbFile.absolutePath) else null
            }
        }
    }

    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !caps.reducedMotion) 0.985f else 1f,
        animationSpec = PrismMotion.crispSpring(),
        label = "docRowPress"
    )

    val metaParts = remember(entry.pageCount, entry.sizeBytes, entry.lastOpenedMs, badgeLabel) {
        buildList {
            if (!badgeLabel.isNullOrBlank()) add(badgeLabel)
            if (entry.pageCount > 0) add("${entry.pageCount} ${if (entry.pageCount == 1) "page" else "pages"}")
            if (entry.sizeBytes > 0L) add(FileHelpers.formatBytes(entry.sizeBytes))
            val rel = formatRelativeDate(entry.lastOpenedMs)
            if (rel.isNotBlank()) add(rel)
        }.joinToString(" • ")
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(PrismShapes.card)
            .background(if (pressed) colors.surfacePressed else colors.surface)
            .border(1.dp, colors.hairline, PrismShapes.card)
            .clickable(
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null,
                onClick = onOpen
            )
            .padding(start = PrismSpacing.sm, top = PrismSpacing.sm, bottom = PrismSpacing.sm, end = PrismSpacing.fine),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Compact PDF thumbnail or fallback icon
        Box(
            modifier = Modifier
                .width(40.dp)
                .height(52.dp)
                .clip(PrismShapes.thumb)
                .background(colors.readerCanvas)
                .border(0.75.dp, colors.hairline, PrismShapes.thumb),
            contentAlignment = Alignment.Center
        ) {
            val bmp = thumb
            val thumbAlpha by animateFloatAsState(
                targetValue = if (bmp != null && !bmp.isRecycled) 1f else 0f,
                animationSpec = tween(if (caps.reducedMotion) 0 else PrismMotion.StandardMs, easing = PrismMotion.EaseEnter),
                label = "thumbReveal"
            )
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = thumbAlpha }
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Description,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        Spacer(Modifier.width(PrismSpacing.sm))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.titleMedium,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (metaParts.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = metaParts,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (onRename != null || onShare != null || onDetails != null || onRemove != null) {
            Box {
                PrismIconButton(
                    icon = Icons.Rounded.MoreVert,
                    contentDescription = "Options for ${entry.name}",
                    onClick = { menuExpanded = true },
                    tint = colors.textSecondary
                )
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    containerColor = colors.surfaceElevated
                ) {
                    DropdownMenuItem(
                        text = { Text("Open") },
                        leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                        onClick = {
                            menuExpanded = false
                            onOpen()
                        }
                    )
                    if (onRename != null) {
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            leadingIcon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onRename()
                            }
                        )
                    }
                    if (onShare != null) {
                        DropdownMenuItem(
                            text = { Text("Share") },
                            leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onShare()
                            }
                        )
                    }
                    if (onDetails != null) {
                        DropdownMenuItem(
                            text = { Text("Details") },
                            leadingIcon = { Icon(Icons.Rounded.Info, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onDetails()
                            }
                        )
                    }
                    if (onRemove != null) {
                        DropdownMenuItem(
                            text = { Text("Remove from recent", color = colors.danger) },
                            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = colors.danger) },
                            onClick = {
                                menuExpanded = false
                                onRemove()
                            }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Clean minimal empty state used across Home, Files, History, and Search.
 */
@Composable
fun EmptyStateCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val colors = PrismTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(PrismShapes.card)
            .background(colors.surface)
            .border(1.dp, colors.hairline, PrismShapes.card)
            .padding(horizontal = PrismSpacing.lg, vertical = PrismSpacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ToolIconBadge(icon = icon, size = 48.dp, iconSize = 24.dp)
        Spacer(Modifier.height(PrismSpacing.sm))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = colors.textPrimary
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(PrismSpacing.sm))
            TextButton(onClick = onAction) {
                Text(actionLabel, color = colors.accent, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun RenameDocumentDialog(
    currentName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = PrismTheme.colors
    var draft by remember(currentName) { mutableStateOf(currentName.removeSuffix(".pdf").removeSuffix(".PDF")) }
    val valid = draft.trim().isNotEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        shape = PrismShapes.dialog,
        title = { Text("Rename document") },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                label = { Text("Display name") },
                singleLine = true,
                suffix = { Text(".pdf", color = colors.textSecondary) },
                colors = prismTextFieldColors(),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = { onConfirm(draft.trim()) }) {
                Text("Save", color = if (valid) colors.accent else colors.textTertiary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = colors.textSecondary) }
        }
    )
}

@Composable
fun DocumentDetailsDialog(
    entry: RecentFileEntry,
    onDismiss: () -> Unit
) {
    val colors = PrismTheme.colors
    val fullDate = remember(entry.lastOpenedMs) {
        if (entry.lastOpenedMs > 0L) {
            SimpleDateFormat("MMM d, yyyy 'at' h:mm a", Locale.getDefault()).format(Date(entry.lastOpenedMs))
        } else "Unknown"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        shape = PrismShapes.dialog,
        title = { Text("Document details") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DetailRow("Filename", entry.name)
                if (entry.pageCount > 0) DetailRow("Pages", "${entry.pageCount}")
                if (entry.sizeBytes > 0L) DetailRow("Size", FileHelpers.formatBytes(entry.sizeBytes))
                DetailRow("Last opened", fullDate)
                DetailRow("Storage", if (entry.cachedPath.isNotBlank()) "Available offline on device" else "Linked via system picker")
                if (entry.lastPage > 0) DetailRow("Last read page", "${entry.lastPage + 1}")
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close", color = colors.accent)
            }
        }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    val colors = PrismTheme.colors
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
    }
}

/**
 * Tactile outlined/neutral secondary button matching the 56dp height rhythm.
 */
@Composable
fun PrismSecondaryButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = PrismTheme.colors
    val caps = PrismTheme.glass
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !caps.reducedMotion) PrismMotion.PressScale else 1f,
        animationSpec = PrismMotion.crispSpring(),
        label = "secBtnScale"
    )
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = PrismSpacing.minTouchTarget)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(PrismShapes.control)
            .background(if (pressed) colors.surfacePressed else colors.surface)
            .border(1.dp, if (pressed) colors.accentBorder else colors.hairline, PrismShapes.control)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = PrismSpacing.md, vertical = PrismSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (enabled) colors.accent else colors.textTertiary,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(PrismSpacing.xs))
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) colors.textPrimary else colors.textTertiary
        )
    }
}
