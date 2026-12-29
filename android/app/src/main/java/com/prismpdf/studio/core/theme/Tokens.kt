package com.prismpdf.studio.core.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Central design tokens for PrismPDF Studio (Android).
 *
 * All accent variants are derived dynamically by [ThemeEngine] so every screen,
 * dialog, sheet, toolbar, navigation bar, and PDF viewer control honors the user's
 * chosen light/dark mode and accent color.
 */
object PrismSpacing {
    val fine = 4.dp
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val screen = 20.dp
    val lg = 24.dp
    val xl = 32.dp
    val minTouchTarget = 48.dp
    val primaryButtonHeight = 56.dp
    val dockHeight = 64.dp
    val topBarHeight = 56.dp
}

object PrismShapes {
    val pill = RoundedCornerShape(percent = 50)
    val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val dock = RoundedCornerShape(28.dp)
    val dialog = RoundedCornerShape(24.dp)
    val card = RoundedCornerShape(18.dp)
    val iconBox = RoundedCornerShape(14.dp)
    val menu = RoundedCornerShape(14.dp)
    val control = RoundedCornerShape(14.dp)
    val input = RoundedCornerShape(12.dp)
    val thumb = RoundedCornerShape(10.dp)
}

object PrismMotion {
    const val FastMs = 150
    const val StandardMs = 220
    const val SpatialMs = 260
    const val PressScale = 0.97f

    /** Fluid non-bouncy spring for sheets, dock morphing, and chrome transitions. */
    fun <T> fluidSpring() = spring<T>(
        dampingRatio = 0.86f,
        stiffness = 400f
    )

    /** Crisp micro-interaction spring for press compression and selection ticks. */
    fun <T> crispSpring() = spring<T>(
        dampingRatio = 0.90f,
        stiffness = 520f
    )

    /** Gentle settling spring for overlays and switches. */
    fun <T> settleSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 340f
    )
}

@Immutable
data class PrismColors(
    val isDark: Boolean,
    val background: Color,
    val readerCanvas: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfacePressed: Color,
    val glassTint: Color,
    val glassSolidFallback: Color,
    val glassBorder: Color,
    val glassHighlight: Color,
    val hairline: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accent: Color,
    val onAccent: Color,
    val accentContainer: Color,
    val onAccentContainer: Color,
    val accentPressed: Color,
    val accentFocused: Color,
    val accentDisabled: Color,
    val accentSubtle: Color,
    val accentBorder: Color,
    val progressTrack: Color,
    val navIndicator: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val shadowColor: Color,
    val pageShadowColor: Color
)

val PrismLightColors: PrismColors = ThemeEngine.buildColors(ThemeEngine.DEFAULT_ACCENT_HEX, isDark = false)
val PrismDarkColors: PrismColors = ThemeEngine.buildColors(ThemeEngine.DEFAULT_ACCENT_HEX, isDark = true)
