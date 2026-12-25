package com.prismpdf.studio.core.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.prismpdf.studio.core.glass.GlassCapabilities

val LocalPrismColors = staticCompositionLocalOf { PrismLightColors }
val LocalGlassCapabilities = staticCompositionLocalOf { GlassCapabilities.Default }

private fun buildTypography() = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.25).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum"
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum"
    )
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Composable
fun PrismPdfTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    glassCapabilities: GlassCapabilities = GlassCapabilities.Default,
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val prismColors = if (useDark) PrismDarkColors else PrismLightColors
    val m3Scheme = if (useDark) {
        darkColorScheme(
            primary = prismColors.accent,
            onPrimary = prismColors.onAccent,
            primaryContainer = prismColors.accentSubtle,
            onPrimaryContainer = prismColors.accent,
            secondary = prismColors.accent,
            onSecondary = prismColors.onAccent,
            secondaryContainer = prismColors.accentSubtle,
            onSecondaryContainer = prismColors.accent,
            background = prismColors.background,
            onBackground = prismColors.textPrimary,
            surface = prismColors.surface,
            onSurface = prismColors.textPrimary,
            surfaceVariant = prismColors.surfaceElevated,
            onSurfaceVariant = prismColors.textSecondary,
            outline = prismColors.hairline,
            error = prismColors.danger
        )
    } else {
        lightColorScheme(
            primary = prismColors.accent,
            onPrimary = prismColors.onAccent,
            primaryContainer = prismColors.accentSubtle,
            onPrimaryContainer = prismColors.accent,
            secondary = prismColors.accent,
            onSecondary = prismColors.onAccent,
            secondaryContainer = prismColors.accentSubtle,
            onSecondaryContainer = prismColors.accent,
            background = prismColors.background,
            onBackground = prismColors.textPrimary,
            surface = prismColors.surface,
            onSurface = prismColors.textPrimary,
            surfaceVariant = prismColors.surfaceElevated,
            onSurfaceVariant = prismColors.textSecondary,
            outline = prismColors.hairline,
            error = prismColors.danger
        )
    }

    CompositionLocalProvider(
        LocalPrismColors provides prismColors,
        LocalGlassCapabilities provides glassCapabilities
    ) {
        MaterialTheme(
            colorScheme = m3Scheme,
            typography = buildTypography(),
            content = content
        )
    }
}

object PrismTheme {
    val colors: PrismColors
        @Composable get() = LocalPrismColors.current

    val glass: GlassCapabilities
        @Composable get() = LocalGlassCapabilities.current
}
