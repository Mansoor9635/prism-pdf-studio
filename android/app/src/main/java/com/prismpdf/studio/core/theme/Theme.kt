package com.prismpdf.studio.core.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.prismpdf.studio.core.glass.GlassCapabilities
import com.prismpdf.studio.core.theme.ThemeEngine.toArgbLong

val LocalPrismColors = staticCompositionLocalOf { PrismLightColors }
val LocalGlassCapabilities = staticCompositionLocalOf { GlassCapabilities.Default }

private fun buildTypography() = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.4).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
        letterSpacing = (-0.15).sp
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
        fontSize = 14.sp,
        lineHeight = 20.sp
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
        fontSize = 12.sp,
        lineHeight = 15.sp,
        fontFeatureSettings = "tnum"
    )
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Composable
fun PrismPdfTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    accentSource: AccentSource = AccentSource.PRESET,
    presetAccentId: String = ThemeEngine.DEFAULT_PRESET_ID,
    customAccentHex: String = ThemeEngine.DEFAULT_ACCENT_LABEL,
    glassCapabilities: GlassCapabilities = GlassCapabilities.Default,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val dynamicSeedArgb: Long? = if (
        accentSource == AccentSource.SYSTEM_DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    ) {
        runCatching {
            val scheme = if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            scheme.primary.toArgbLong()
        }.getOrNull()
    } else null

    val prismColors = remember(useDark, accentSource, presetAccentId, customAccentHex, dynamicSeedArgb) {
        val seed = ThemeEngine.resolveSeedArgb(
            source = accentSource,
            presetId = presetAccentId,
            customHex = customAccentHex,
            dynamicAccentArgb = dynamicSeedArgb
        )
        ThemeEngine.buildColors(seedArgb = seed, isDark = useDark)
    }

    val m3Scheme = remember(prismColors) {
        if (prismColors.isDark) {
            darkColorScheme(
                primary = prismColors.accent,
                onPrimary = prismColors.onAccent,
                primaryContainer = prismColors.accentContainer,
                onPrimaryContainer = prismColors.onAccentContainer,
                secondary = prismColors.accent,
                onSecondary = prismColors.onAccent,
                secondaryContainer = prismColors.accentContainer,
                onSecondaryContainer = prismColors.onAccentContainer,
                tertiary = prismColors.accent,
                onTertiary = prismColors.onAccent,
                background = prismColors.background,
                onBackground = prismColors.textPrimary,
                surface = prismColors.surface,
                onSurface = prismColors.textPrimary,
                surfaceVariant = prismColors.surfaceElevated,
                onSurfaceVariant = prismColors.textSecondary,
                surfaceContainerLowest = prismColors.background,
                surfaceContainerLow = prismColors.surface,
                surfaceContainer = prismColors.surface,
                surfaceContainerHigh = prismColors.surfaceElevated,
                surfaceContainerHighest = prismColors.surfacePressed,
                outline = prismColors.hairline,
                outlineVariant = prismColors.hairline,
                error = prismColors.danger
            )
        } else {
            lightColorScheme(
                primary = prismColors.accent,
                onPrimary = prismColors.onAccent,
                primaryContainer = prismColors.accentContainer,
                onPrimaryContainer = prismColors.onAccentContainer,
                secondary = prismColors.accent,
                onSecondary = prismColors.onAccent,
                secondaryContainer = prismColors.accentContainer,
                onSecondaryContainer = prismColors.onAccentContainer,
                tertiary = prismColors.accent,
                onTertiary = prismColors.onAccent,
                background = prismColors.background,
                onBackground = prismColors.textPrimary,
                surface = prismColors.surface,
                onSurface = prismColors.textPrimary,
                surfaceVariant = prismColors.surfaceElevated,
                onSurfaceVariant = prismColors.textSecondary,
                surfaceContainerLowest = prismColors.background,
                surfaceContainerLow = prismColors.surface,
                surfaceContainer = prismColors.surface,
                surfaceContainerHigh = prismColors.surfaceElevated,
                surfaceContainerHighest = prismColors.surfacePressed,
                outline = prismColors.hairline,
                outlineVariant = prismColors.hairline,
                error = prismColors.danger
            )
        }
    }

    // Keep system status bar & navigation bar icons legible on instant theme switches (no recreate!)
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !useDark
            controller.isAppearanceLightNavigationBars = !useDark
        }
    }

    CompositionLocalProvider(
        LocalPrismColors provides prismColors,
        LocalGlassCapabilities provides glassCapabilities,
        LocalContentColor provides prismColors.textPrimary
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
