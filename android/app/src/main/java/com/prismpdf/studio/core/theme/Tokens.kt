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
 * Principles:
 * - Single accent color (#0A66D6 light / #4EA1FF dark)
 * - 8dp grid with 4dp fine adjustment step
 * - Continuous rounded shapes for floating glass layers, cards, menus, inputs
 * - Document canvas stays calm and separate from chrome so text stays the hero
 * - Zero Apple fonts, icons, or assets
 */
object PrismSpacing {
    val fine = 4.dp
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 24.dp
    val xl = 32.dp
    val minTouchTarget = 48.dp
    val dockHeight = 64.dp
    val topBarHeight = 56.dp
}

object PrismShapes {
    val pill = RoundedCornerShape(percent = 50)
    val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val dock = RoundedCornerShape(28.dp)
    val dialog = RoundedCornerShape(24.dp)
    val card = RoundedCornerShape(16.dp)
    val menu = RoundedCornerShape(14.dp)
    val control = RoundedCornerShape(12.dp)
    val input = RoundedCornerShape(10.dp)
    val thumb = RoundedCornerShape(12.dp)
}

object PrismMotion {
    const val FastMs = 140
    const val StandardMs = 240
    const val SpatialMs = 340
    const val PressScale = 0.96f

    /** Fluid non-bouncy spring for sheets, dock morphing, and chrome transitions. */
    fun <T> fluidSpring() = spring<T>(
        dampingRatio = 0.84f,
        stiffness = 380f
    )

    /** Crisp micro-interaction spring for press compression and selection ticks. */
    fun <T> crispSpring() = spring<T>(
        dampingRatio = 0.90f,
        stiffness = 520f
    )

    /** Gentle settling spring for shared elements and overlays. */
    fun <T> settleSpring() = spring<T>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 320f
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
    val accentSubtle: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val shadowColor: Color,
    val pageShadowColor: Color
)

val PrismLightColors = PrismColors(
    isDark = false,
    background = Color(0xFFF3F5F8),
    readerCanvas = Color(0xFFE7EBF1),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFFAFBFD),
    surfacePressed = Color(0xFFE6ECF4),
    glassTint = Color(0xB8F8FAFD),          // 72% adaptive frost tint (readable over white/dark/photo)
    glassSolidFallback = Color(0xF0F7F9FC), // 94% solid translucent fallback for Tier 1
    glassBorder = Color(0x47FFFFFF),
    glassHighlight = Color(0xCCFFFFFF),
    hairline = Color(0x1F111827),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    textTertiary = Color(0xFF64748B),
    accent = Color(0xFF0A66D6),
    onAccent = Color(0xFFFFFFFF),
    accentSubtle = Color(0x1A0A66D6),
    success = Color(0xFF15803D),
    warning = Color(0xFFB45309),
    danger = Color(0xFFDC2626),
    shadowColor = Color(0x260F172A),
    pageShadowColor = Color(0x1E0F172A)
)

val PrismDarkColors = PrismColors(
    isDark = true,
    background = Color(0xFF0E1014),
    readerCanvas = Color(0xFF080A0D),
    surface = Color(0xFF161A21),
    surfaceElevated = Color(0xFF1D222B),
    surfacePressed = Color(0xFF262D38),
    glassTint = Color(0xBC181C24),          // 74% dark adaptive tint for high WCAG AA contrast
    glassSolidFallback = Color(0xF2171B22), // 95% solid translucent fallback for Tier 1
    glassBorder = Color(0x2EFFFFFF),
    glassHighlight = Color(0x40FFFFFF),
    hairline = Color(0x24FFFFFF),
    textPrimary = Color(0xFFF1F5F9),
    textSecondary = Color(0xFFA8B3C4),
    textTertiary = Color(0xFF7D899C),
    accent = Color(0xFF4EA1FF),
    onAccent = Color(0xFF041A33),
    accentSubtle = Color(0x264EA1FF),
    success = Color(0xFF4ADE80),
    warning = Color(0xFFFBBF24),
    danger = Color(0xFFF87171),
    shadowColor = Color(0x66000000),
    pageShadowColor = Color(0x55000000)
)
