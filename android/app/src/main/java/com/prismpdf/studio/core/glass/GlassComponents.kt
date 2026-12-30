package com.prismpdf.studio.core.glass

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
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
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass

/**
 * Floating-layer-only liquid glass surface.
 *
 * Strictly enforces:
 * - Tier 3 (FULL_GLASS): Haze blur + saturation/tint + specular 1dp edge highlight + soft shadow,
 *   plus optional Haze refraction shader ONLY on small pill/circle controls (`allowRefraction = true`).
 * - Tier 2 (FROSTED_BLUR): Haze blur + adaptive tint + specular border (no refraction shader).
 * - Tier 1 (SOLID_FAST): Fast translucent solid fill + hairline border + subtle shadow (zero GPU blur).
 *
 * Never nest glass on glass.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    shape: Shape = PrismShapes.dock,
    elevation: Dp = 8.dp,
    blurRadius: Dp = 20.dp,
    allowRefraction: Boolean = false,
    tintOverride: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val colors = PrismTheme.colors
    val caps = PrismTheme.glass
    val tint = tintOverride ?: colors.glassTint

    val edgeBrush = remember(colors.isDark, colors.glassHighlight, colors.glassBorder) {
        Brush.verticalGradient(
            colors = listOf(colors.glassHighlight, colors.glassBorder, colors.hairline)
        )
    }

    val effectModifier = when {
        hazeState != null && allowRefraction && caps.refractionEnabled -> {
            Modifier.hazeGlass(
                input = HazeInput.Sources(hazeState),
                style = GlassStyle.regular.then {
                    tint(tint.copy(alpha = (tint.alpha * 0.85f).coerceIn(0.45f, 0.85f)))
                }
            )
        }
        hazeState != null && caps.blurEnabled -> {
            val blurStyle = remember(blurRadius, tint, colors.isDark) {
                HazeBlurStyle {
                    blurRadius(blurRadius)
                    noiseFactor(if (colors.isDark) 0.04f else 0.025f)
                    colorEffects(listOf(HazeColorEffect.tint(tint)))
                }
            }
            Modifier.hazeBlur(
                input = HazeInput.Sources(hazeState),
                style = blurStyle
            )
        }
        else -> {
            Modifier.background(colors.glassSolidFallback, shape)
        }
    }

    val shadowMod = if (elevation > 0.dp) {
        Modifier.shadow(
            elevation = if (caps.blurEnabled) elevation else (elevation * 0.6f),
            shape = shape,
            clip = false,
            ambientColor = colors.shadowColor,
            spotColor = colors.shadowColor
        )
    } else Modifier

    Box(
        modifier = modifier
            .then(shadowMod)
            .clip(shape)
            .then(effectModifier)
            .border(width = 1.dp, brush = edgeBrush, shape = shape),
        contentAlignment = Alignment.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides colors.textPrimary) {
            content()
        }
    }
}

/**
 * Pressable glass pill/circle button with 0.96f compression spring, light haptics,
 * and minimum 48dp touch target. Enables refraction only on Tier 3 small controls.
 */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    size: Dp = 44.dp,
    useStandaloneGlass: Boolean = false,
    tint: Color? = null
) {
    val colors = PrismTheme.colors
    val caps = PrismTheme.glass
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !caps.reducedMotion) PrismMotion.PressScale else 1f,
        animationSpec = PrismMotion.crispSpring(),
        label = "iconPress"
    )

    val iconTint = tint ?: when {
        !enabled -> colors.textTertiary.copy(alpha = 0.5f)
        selected -> colors.accent
        else -> colors.textPrimary
    }

    val clickMod = Modifier
        .defaultMinSize(minWidth = PrismSpacing.minTouchTarget, minHeight = PrismSpacing.minTouchTarget)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .semantics { this.contentDescription = contentDescription }
        .clickable(
            enabled = enabled,
            role = Role.Button,
            interactionSource = interactionSource,
            indication = null
        ) {
            if (caps.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        }

    if (useStandaloneGlass) {
        GlassSurface(
            modifier = modifier
                .size(size.coerceAtLeast(PrismSpacing.minTouchTarget))
                .then(clickMod),
            hazeState = hazeState,
            shape = CircleShape,
            elevation = 6.dp,
            allowRefraction = true,
            tintOverride = if (selected) colors.accentSubtle.copy(alpha = 0.9f) else null
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(22.dp)
            )
        }
    } else {
        Box(
            modifier = modifier
                .size(size.coerceAtLeast(PrismSpacing.minTouchTarget))
                .clip(CircleShape)
                .background(if (selected) colors.accentSubtle else Color.Transparent)
                .then(clickMod),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

/**
 * Floating pill dock container used by the Reader's morphing bottom dock.
 */
@Composable
fun GlassPillDock(
    hazeState: HazeState?,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    GlassSurface(
        modifier = modifier.height(PrismSpacing.dockHeight),
        hazeState = hazeState,
        shape = PrismShapes.dock,
        elevation = 12.dp,
        blurRadius = 24.dp,
        allowRefraction = false,
        tintOverride = PrismTheme.colors.glassTint.copy(alpha = if (PrismTheme.colors.isDark) 0.82f else 0.86f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = PrismSpacing.xs),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}

/**
 * Tactile dock action item with vertical icon + label and press compression.
 */
@Composable
fun DockActionItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    echoColor: Color? = null
) {
    val colors = PrismTheme.colors
    val caps = PrismTheme.glass
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !caps.reducedMotion) PrismMotion.PressScale else 1f,
        animationSpec = PrismMotion.crispSpring(),
        label = "dockPress"
    )
    val contentColor = if (selected) colors.accent else colors.textPrimary
    val echoDotColor by animateColorAsState(
        targetValue = echoColor ?: Color.Transparent,
        animationSpec = tween(if (caps.reducedMotion) 0 else PrismMotion.StandardMs, easing = PrismMotion.EaseMove),
        label = "dockInkEcho"
    )

    Column(
        modifier = modifier
            .defaultMinSize(minWidth = 56.dp, minHeight = PrismSpacing.minTouchTarget)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(PrismShapes.control)
            .background(if (selected) colors.accentSubtle else Color.Transparent)
            .clickable(
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null
            ) {
                if (caps.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (echoColor != null) {
            Spacer(Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .width(14.dp)
                    .height(2.5.dp)
                    .clip(PrismShapes.pill)
                    .background(echoDotColor)
            )
        }
    }
}

/**
 * Primary solid accent button (zero glass-on-glass inside sheets/dialogs).
 */
@Composable
fun PrismPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val colors = PrismTheme.colors
    val caps = PrismTheme.glass
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && !caps.reducedMotion) PrismMotion.PressScale else 1f,
        animationSpec = PrismMotion.crispSpring(),
        label = "btnPress"
    )

    Row(
        modifier = modifier
            .defaultMinSize(minHeight = PrismSpacing.minTouchTarget)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(PrismShapes.control)
            .background(if (enabled) colors.accent else colors.textTertiary.copy(alpha = 0.25f))
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interactionSource,
                indication = null
            ) {
                if (caps.hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onClick()
            }
            .padding(horizontal = PrismSpacing.md, vertical = PrismSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.onAccent,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(PrismSpacing.xs))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) colors.onAccent else colors.textTertiary
        )
    }
}

/**
 * Solid secondary card surface (never glass-on-glass).
 */
@Composable
fun PrismCard(
    modifier: Modifier = Modifier,
    shape: Shape = PrismShapes.card,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = PrismTheme.colors
    val caps = PrismTheme.glass
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null && !caps.reducedMotion) 0.98f else 1f,
        animationSpec = PrismMotion.crispSpring(),
        label = "cardPress"
    )

    val clickMod = if (onClick != null) {
        Modifier.clickable(
            role = Role.Button,
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        )
    } else Modifier

    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(colors.surface, shape)
            .border(1.dp, colors.hairline, shape)
            .then(clickMod),
        content = {
            CompositionLocalProvider(LocalContentColor provides colors.textPrimary) {
                content()
            }
        }
    )
}

/**
 * Compact header bar used inside floating top chrome.
 */
@Composable
fun GlassTopBarContainer(
    hazeState: HazeState?,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit
) {
    GlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .height(PrismSpacing.topBarHeight),
        hazeState = hazeState,
        shape = PrismShapes.pill,
        elevation = 8.dp,
        blurRadius = 22.dp,
        allowRefraction = false
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PrismSpacing.fine),
            verticalAlignment = Alignment.CenterVertically,
            content = content
        )
    }
}
