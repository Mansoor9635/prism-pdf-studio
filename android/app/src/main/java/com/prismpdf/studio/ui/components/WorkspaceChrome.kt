package com.prismpdf.studio.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CheckboxColors
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SliderColors
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.prismpdf.studio.core.theme.PrismMotion
import com.prismpdf.studio.core.theme.PrismShapes
import com.prismpdf.studio.core.theme.PrismSpacing
import com.prismpdf.studio.core.theme.PrismTheme
import com.prismpdf.studio.core.util.FileHelpers

enum class WorkspaceSaveState {
    SAVED,
    UNSAVED,
    SAVING,
    FAILED
}

/**
 * Shared theme-aware OutlinedTextField colors — prevents dark-on-dark text bugs
 * across Dark, Light, and custom accent palettes.
 */
@Composable
fun prismTextFieldColors(): TextFieldColors {
    val colors = PrismTheme.colors
    return OutlinedTextFieldDefaults.colors(
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary,
        disabledTextColor = colors.textTertiary,
        focusedContainerColor = colors.surfaceElevated,
        unfocusedContainerColor = colors.surface,
        cursorColor = colors.accent,
        focusedBorderColor = colors.accent,
        unfocusedBorderColor = colors.hairline,
        focusedLabelColor = colors.accent,
        unfocusedLabelColor = colors.textSecondary,
        focusedPlaceholderColor = colors.textTertiary,
        unfocusedPlaceholderColor = colors.textTertiary,
        focusedLeadingIconColor = colors.accent,
        unfocusedLeadingIconColor = colors.textSecondary,
        focusedTrailingIconColor = colors.textPrimary,
        unfocusedTrailingIconColor = colors.textSecondary
    )
}

@Composable
fun prismCheckboxColors(): CheckboxColors {
    val colors = PrismTheme.colors
    return CheckboxDefaults.colors(
        checkedColor = colors.accent,
        checkmarkColor = colors.onAccent,
        uncheckedColor = colors.textSecondary,
        disabledCheckedColor = colors.accentDisabled,
        disabledUncheckedColor = colors.textTertiary
    )
}

@Composable
fun prismSliderColors(): SliderColors {
    val colors = PrismTheme.colors
    return SliderDefaults.colors(
        thumbColor = colors.accent,
        activeTrackColor = colors.accent,
        inactiveTrackColor = colors.progressTrack,
        disabledThumbColor = colors.textTertiary,
        disabledActiveTrackColor = colors.textTertiary
    )
}

/**
 * Shared theme-aware FilterChip matching HomeScreen / ToolsHubScreen identity.
 */
@Composable
fun PrismFilterChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null
) {
    val colors = PrismTheme.colors
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        label = {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (selected) colors.onAccentContainer else colors.textPrimary
            )
        },
        leadingIcon = leadingIcon?.let { icon ->
            {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = if (selected) colors.onAccentContainer else colors.textSecondary
                )
            }
        },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = colors.surface,
            labelColor = colors.textPrimary,
            selectedContainerColor = colors.accentContainer,
            selectedLabelColor = colors.onAccentContainer,
            selectedLeadingIconColor = colors.onAccentContainer
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = colors.hairline,
            selectedBorderColor = colors.accentBorder
        )
    )
}

/**
 * Compact, integrated top header matching the HomeScreen's flat charcoal/light family.
 * Respects status-bar and display-cutout insets with a 1dp bottom hairline divider.
 */
@Composable
fun WorkspaceHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    backContentDescription: String = "Back",
    onTitleClick: (() -> Unit)? = null,
    leadingStatusBadge: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val colors = PrismTheme.colors
    val topInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout).asPaddingValues()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface)
    ) {
        Spacer(Modifier.height(topInsets.calculateTopPadding()))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(PrismSpacing.topBarHeight)
                .padding(horizontal = PrismSpacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PrismIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = backContentDescription,
                onClick = onBack
            )

            val titleMod = Modifier
                .weight(1f)
                .then(
                    if (onTitleClick != null) {
                        Modifier
                            .clip(PrismShapes.control)
                            .clickable(role = Role.Button, onClick = onTitleClick)
                    } else Modifier
                )
                .padding(horizontal = PrismSpacing.xs, vertical = PrismSpacing.fine)

            Column(modifier = titleMod) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null || leadingStatusBadge != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(PrismSpacing.xs)
                    ) {
                        if (subtitle != null) {
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (leadingStatusBadge != null) {
                            leadingStatusBadge()
                        }
                    }
                }
            }

            CompositionLocalProvider(LocalContentColor provides colors.textPrimary) {
                actions()
            }
        }
        HorizontalDivider(thickness = 1.dp, color = colors.hairline)
    }
}

/**
 * Compact save-state indicator with smooth morphing transitions.
 */
@Composable
fun SaveStatusIndicator(
    state: WorkspaceSaveState,
    modifier: Modifier = Modifier
) {
    val colors = PrismTheme.colors
    val caps = PrismTheme.glass
    AnimatedContent(
        targetState = state,
        transitionSpec = {
            if (caps.reducedMotion) fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            else (fadeIn(tween(PrismMotion.FastMs, easing = PrismMotion.EaseEnter)) + scaleIn(tween(PrismMotion.FastMs), initialScale = 0.9f)) togetherWith
                (fadeOut(tween(PrismMotion.DirectMs, easing = PrismMotion.EaseExit)) + scaleOut(tween(PrismMotion.DirectMs), targetScale = 0.95f))
        },
        modifier = modifier,
        label = "saveStatusLabel"
    ) { st ->
        when (st) {
            WorkspaceSaveState.SAVING -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(10.dp), strokeWidth = 1.5.dp, color = colors.accent)
                Text("Saving…", style = MaterialTheme.typography.labelSmall, color = colors.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            WorkspaceSaveState.UNSAVED -> Text(
                "• Unsaved",
                style = MaterialTheme.typography.labelSmall,
                color = colors.warning,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            WorkspaceSaveState.FAILED -> Text(
                "• Save failed",
                style = MaterialTheme.typography.labelSmall,
                color = colors.danger,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            WorkspaceSaveState.SAVED -> Text(
                "• Saved locally",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Compact, integrated bottom action bar matching MainShell's NavigationBar surface,
 * hairline border, and navigation-bar system insets.
 */
@Composable
fun WorkspaceBottomBar(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    val colors = PrismTheme.colors
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface)
    ) {
        HorizontalDivider(thickness = 1.dp, color = colors.hairline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(horizontal = PrismSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            CompositionLocalProvider(LocalContentColor provides colors.textPrimary) {
                content()
            }
        }
        if (navBottom > 0.dp) {
            Spacer(Modifier.height(navBottom))
        }
    }
}

/**
 * Unified 48dp+ workspace toolbar action item matching the Home NavigationBar pill indicator.
 */
@Composable
fun WorkspaceToolAction(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    echoColor: Color? = null,
    tintOverride: Color? = null
) {
    val colors = PrismTheme.colors
    val caps = PrismTheme.glass
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !caps.reducedMotion) PrismMotion.PressScale else 1f,
        animationSpec = PrismMotion.crispSpring(),
        label = "wsActionScale"
    )
    val contentColor = tintOverride ?: when {
        !enabled -> colors.textTertiary.copy(alpha = 0.48f)
        selected -> colors.accent
        else -> colors.textSecondary
    }
    val pillBg by animateColorAsState(
        targetValue = if (selected) colors.navIndicator else Color.Transparent,
        animationSpec = tween(if (caps.reducedMotion) 0 else PrismMotion.FastMs, easing = PrismMotion.EaseMove),
        label = "wsActionBg"
    )
    val echoTint by animateColorAsState(
        targetValue = echoColor ?: Color.Transparent,
        animationSpec = tween(if (caps.reducedMotion) 0 else PrismMotion.StandardMs, easing = PrismMotion.EaseMove),
        label = "wsEchoTint"
    )

    Column(
        modifier = modifier
            .defaultMinSize(minWidth = 56.dp, minHeight = PrismSpacing.minTouchTarget)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(PrismShapes.control)
            .semantics { this.contentDescription = label }
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null
            ) {
                if (caps.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .clip(PrismShapes.pill)
                .background(pillBg)
                .padding(horizontal = PrismSpacing.sm, vertical = PrismSpacing.fine),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(21.dp)
            )
        }
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = if (selected) colors.accent else contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (echoColor != null) {
            Spacer(Modifier.height(1.dp))
            Box(
                modifier = Modifier
                    .width(14.dp)
                    .height(2.dp)
                    .clip(PrismShapes.pill)
                    .background(echoTint)
            )
        }
    }
}

/**
 * Compact inline search bar matching the app's unified surface & hairline style.
 */
@Composable
fun WorkspaceSearchBar(
    query: String,
    matchLabel: String,
    isSearching: Boolean,
    canNavigateHits: Boolean,
    onQueryChange: (String) -> Unit,
    onExecuteSearch: () -> Unit,
    onPrevHit: () -> Unit,
    onNextHit: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = PrismTheme.colors
    val topInsets = WindowInsets.statusBars.union(WindowInsets.displayCutout).asPaddingValues()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface)
    ) {
        Spacer(Modifier.height(topInsets.calculateTopPadding()))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(PrismSpacing.topBarHeight)
                .padding(horizontal = PrismSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(PrismShapes.input)
                    .background(colors.surfaceElevated)
                    .border(1.dp, colors.hairline, PrismShapes.input)
                    .padding(horizontal = PrismSpacing.sm),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search in document…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textTertiary
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.textPrimary),
                        cursorBrush = SolidColor(colors.accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onExecuteSearch() }),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (isSearching) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.accent)
                } else if (matchLabel.isNotBlank()) {
                    Text(
                        text = matchLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textSecondary
                    )
                }
            }
            PrismIconButton(
                icon = Icons.Rounded.KeyboardArrowUp,
                contentDescription = "Previous result",
                enabled = canNavigateHits,
                onClick = onPrevHit
            )
            PrismIconButton(
                icon = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "Next result",
                enabled = canNavigateHits,
                onClick = onNextHit
            )
            PrismIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "Close search",
                onClick = onClose
            )
        }
        HorizontalDivider(thickness = 1.dp, color = colors.hairline)
    }
}

/**
 * Compact status/feedback card used for ToolWorkspace errors, success, and empty states.
 */
@Composable
fun WorkspaceStatusBanner(
    message: String,
    isError: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = PrismTheme.colors
    val tint = if (isError) colors.danger else colors.success
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(PrismShapes.control)
            .background(tint.copy(alpha = 0.12f))
            .border(1.dp, tint.copy(alpha = 0.35f), PrismShapes.control)
            .padding(horizontal = PrismSpacing.md, vertical = PrismSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PrismSpacing.xs)
    ) {
        Icon(
            imageVector = if (isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
fun ReaderDocumentInfoDialog(
    displayName: String,
    pageCount: Int,
    sizeBytes: Long,
    currentPage: Int,
    hasUnsavedEdits: Boolean,
    sourceLabel: String,
    onDismiss: () -> Unit
) {
    val colors = PrismTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceElevated,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        shape = PrismShapes.dialog,
        title = { Text("Document information") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoField("Filename", displayName)
                if (pageCount > 0) InfoField("Pages", "$pageCount (viewing ${currentPage + 1})")
                if (sizeBytes > 0L) InfoField("File size", FileHelpers.formatBytes(sizeBytes))
                InfoField("Status", if (hasUnsavedEdits) "Unsaved local changes" else "Saved locally")
                InfoField("Storage", sourceLabel)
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
private fun InfoField(label: String, value: String) {
    val colors = PrismTheme.colors
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = colors.textPrimary)
    }
}
