package com.prismpdf.studio.core.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

enum class AccentSource {
    PRESET,
    CUSTOM,
    SYSTEM_DYNAMIC
}

@Immutable
data class AccentPreset(
    val id: String,
    val name: String,
    val colorHex: Long,
    val hexLabel: String
)

/**
 * Pure-Kotlin WCAG contrast calculator, hex validator, HSV color converter,
 * and dynamic light/dark tonal palette engine.
 *
 * Zero extra dependencies; deterministic and 100% unit-testable on the JVM.
 */
object ThemeEngine {
    const val DEFAULT_PRESET_ID = "prism_blue"
    const val DEFAULT_ACCENT_HEX = 0xFF509CF8L
    const val DEFAULT_ACCENT_LABEL = "#509CF8"

    val PRESETS: List<AccentPreset> = listOf(
        AccentPreset("prism_blue", "Prism Blue", 0xFF509CF8L, "#509CF8"),
        AccentPreset("indigo", "Indigo", 0xFF6366F1L, "#6366F1"),
        AccentPreset("purple", "Purple", 0xFF8B5CF6L, "#8B5CF6"),
        AccentPreset("violet", "Violet", 0xFFA855F7L, "#A855F7"),
        AccentPreset("pink", "Pink", 0xFFEC4899L, "#EC4899"),
        AccentPreset("rose", "Rose", 0xFFF43F5EL, "#F43F5E"),
        AccentPreset("coral", "Coral", 0xFFF97316L, "#F97316"),
        AccentPreset("amber", "Amber", 0xFFF59E0BL, "#F59E0B"),
        AccentPreset("emerald", "Emerald", 0xFF10B981L, "#10B981"),
        AccentPreset("teal", "Teal", 0xFF14B8A6L, "#14B8A6"),
        AccentPreset("cyan", "Cyan", 0xFF06B6D4L, "#06B6D4"),
        AccentPreset("slate", "Slate", 0xFF64748BL, "#64748B")
    )

    val PRESET_BY_ID: Map<String, AccentPreset> = PRESETS.associateBy { it.id }

    fun presetOrDefault(id: String): AccentPreset = PRESET_BY_ID[id] ?: PRESETS.first()

    /**
     * Parses `#RGB`, `RGB`, `#RRGGBB`, `RRGGBB`, or `#AARRGGBB` into opaque `0xFFRRGGBB` Long.
     * Returns null when malformed.
     */
    fun parseHexColor(raw: String): Long? {
        val clean = raw.trim().removePrefix("#").uppercase()
        if (!clean.matches(Regex("^[0-9A-F]+$"))) return null
        val rgbHex = when (clean.length) {
            3 -> clean.map { "$it$it" }.joinToString("")
            6 -> clean
            8 -> clean.substring(2) // Ignore alpha channel for accent consistency
            else -> return null
        }
        return (0xFFL shl 24) or rgbHex.toLong(16)
    }

    fun formatHex(argb: Long): String {
        val r = (argb shr 16) and 0xFFL
        val g = (argb shr 8) and 0xFFL
        val b = argb and 0xFFL
        return "#%02X%02X%02X".format(r, g, b)
    }

    fun validateHexError(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return "Enter a color code like #509CF8."
        return if (parseHexColor(trimmed) == null) {
            "Enter a valid color code (e.g. #509CF8 or #59F)."
        } else null
    }

    /** Relative WCAG 2.1 luminance in [0.0, 1.0]. */
    fun relativeLuminance(argb: Long): Double {
        fun channel(v: Long): Double {
            val s = (v and 0xFFL) / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        val r = channel(argb shr 16)
        val g = channel(argb shr 8)
        val b = channel(argb)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /** WCAG 2.1 contrast ratio in [1.0, 21.0]. */
    fun contrastRatio(fgArgb: Long, bgArgb: Long): Double {
        val l1 = relativeLuminance(fgArgb)
        val l2 = relativeLuminance(bgArgb)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    /** Picks crisp white or deep black foreground with highest WCAG contrast. */
    fun bestOnColor(bgArgb: Long): Long {
        val white = 0xFFFFFFFFL
        val dark = 0xFF000000L
        return if (contrastRatio(white, bgArgb) >= contrastRatio(dark, bgArgb)) white else dark
    }

    /** Pure-Kotlin RGB [0xFFRRGGBB] -> HSV triple (hue [0..360), sat [0..1], val [0..1]). */
    fun argbToHsv(argb: Long): Triple<Float, Float, Float> {
        val r = ((argb shr 16) and 0xFFL) / 255f
        val g = ((argb shr 8) and 0xFFL) / 255f
        val b = (argb and 0xFFL) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC

        val hue = when {
            delta < 1e-5f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }

        val sat = if (maxC < 1e-5f) 0f else delta / maxC
        return Triple(hue, sat.coerceIn(0f, 1f), maxC.coerceIn(0f, 1f))
    }

    /** Pure-Kotlin HSV -> opaque ARGB `0xFFRRGGBB` Long. */
    fun hsvToArgb(hue: Float, sat: Float, value: Float): Long {
        val h = ((hue % 360f) + 360f) % 360f
        val s = sat.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1f - kotlin.math.abs(((h / 60f) % 2f) - 1f))
        val m = v - c
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
    }

    fun blendArgb(base: Long, target: Long, fraction: Float): Long {
        val t = fraction.coerceIn(0f, 1f)
        val r1 = ((base shr 16) and 0xFFL).toFloat()
        val g1 = ((base shr 8) and 0xFFL).toFloat()
        val b1 = (base and 0xFFL).toFloat()
        val r2 = ((target shr 16) and 0xFFL).toFloat()
        val g2 = ((target shr 8) and 0xFFL).toFloat()
        val b2 = (target and 0xFFL).toFloat()
        val r = (r1 + (r2 - r1) * t).roundToInt().coerceIn(0, 255)
        val g = (g1 + (g2 - g1) * t).roundToInt().coerceIn(0, 255)
        val b = (b1 + (b2 - b1) * t).roundToInt().coerceIn(0, 255)
        return (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
    }

    /**
     * Adjusts an arbitrary user seed color so it hits readable WCAG contrast on the active surface
     * without stripping the user's hue identity.
     */
    fun deriveAccessibleAccent(seedArgb: Long, isDark: Boolean, surfaceArgb: Long): Long {
        val (h, s, v) = argbToHsv(seedArgb)
        var candidate = if (isDark) {
            hsvToArgb(h, s.coerceAtMost(0.88f), v.coerceAtLeast(0.72f))
        } else {
            hsvToArgb(h, s.coerceAtMost(0.95f), v.coerceAtMost(0.78f))
        }
        var guard = 0
        while (contrastRatio(candidate, surfaceArgb) < 3.6 && guard < 12) {
            candidate = if (isDark) {
                blendArgb(candidate, 0xFFFFFFFFL, 0.14f)
            } else {
                blendArgb(candidate, 0xFF0A0F18L, 0.14f)
            }
            guard++
        }
        // Ensure foreground button text hits WCAG AA (>= 4.5:1) even for mid-luminance hues
        if (contrastRatio(bestOnColor(candidate), candidate) < 4.5) {
            candidate = if (isDark) {
                blendArgb(candidate, 0xFFFFFFFFL, 0.12f)
            } else {
                blendArgb(candidate, 0xFF000000L, 0.12f)
            }
        }
        return candidate
    }

    /** Derives a complete accessible [PrismColors] token palette from any seed accent ARGB. */
    fun buildColors(seedArgb: Long, isDark: Boolean): PrismColors {
        val bgHex = if (isDark) 0xFF101216L else 0xFFF4F6F9L
        val surfaceHex = if (isDark) 0xFF1A1E24L else 0xFFFFFFFFL
        val elevatedHex = if (isDark) 0xFF252B34L else 0xFFFAFBFDL
        val pressedSurfaceHex = if (isDark) 0xFF2E3540L else 0xFFE9EEF5L
        val borderHex = if (isDark) 0xFF303641L else 0xFFDCE2EBL

        val accentArgb = deriveAccessibleAccent(seedArgb, isDark = isDark, surfaceArgb = surfaceHex)
        val onAccentArgb = bestOnColor(accentArgb)
        val accentPressedArgb = if (isDark) blendArgb(accentArgb, 0xFFFFFFFFL, 0.16f) else blendArgb(accentArgb, 0xFF000000L, 0.16f)
        val accentContainerArgb = if (isDark) {
            blendArgb(surfaceHex, accentArgb, 0.22f)
        } else {
            blendArgb(surfaceHex, accentArgb, 0.12f)
        }
        val onAccentContainerArgb = if (isDark) {
            val light = blendArgb(accentArgb, 0xFFFFFFFFL, 0.35f)
            if (contrastRatio(light, accentContainerArgb) >= 4.5) light else 0xFFF1F5F9L
        } else {
            var dark = blendArgb(accentArgb, 0xFF0A0F18L, 0.30f)
            var guard = 0
            while (contrastRatio(dark, accentContainerArgb) < 4.5 && guard < 10) {
                dark = blendArgb(dark, 0xFF0A0F18L, 0.18f)
                guard++
            }
            dark
        }
        val accentSubtle = Color(accentArgb).copy(alpha = if (isDark) 0.20f else 0.12f)
        val accentDisabled = Color(accentArgb).copy(alpha = 0.38f)
        val accentBorder = Color(accentArgb).copy(alpha = if (isDark) 0.55f else 0.45f)
        val progressTrack = Color(accentArgb).copy(alpha = if (isDark) 0.24f else 0.18f)

        return PrismColors(
            isDark = isDark,
            background = Color(bgHex),
            readerCanvas = if (isDark) Color(0xFF0A0C10) else Color(0xFFE6EAF0),
            surface = Color(surfaceHex),
            surfaceElevated = Color(elevatedHex),
            surfacePressed = Color(pressedSurfaceHex),
            glassTint = if (isDark) Color(0xC2181C24) else Color(0xC8F7F9FC),
            glassSolidFallback = if (isDark) Color(0xF51A1E24) else Color(0xF7FFFFFF),
            glassBorder = if (isDark) Color(0x30FFFFFF) else Color(0x52FFFFFF),
            glassHighlight = if (isDark) Color(0x3DFFFFFF) else Color(0xCCFFFFFF),
            hairline = Color(borderHex),
            textPrimary = if (isDark) Color(0xFFF1F5F9) else Color(0xFF0F172A),
            textSecondary = if (isDark) Color(0xFF9CA8BA) else Color(0xFF475569),
            textTertiary = if (isDark) Color(0xFF778395) else Color(0xFF64748B),
            accent = Color(accentArgb),
            onAccent = Color(onAccentArgb),
            accentContainer = Color(accentContainerArgb),
            onAccentContainer = Color(onAccentContainerArgb),
            accentPressed = Color(accentPressedArgb),
            accentFocused = Color(accentArgb).copy(alpha = 0.85f),
            accentDisabled = accentDisabled,
            accentSubtle = accentSubtle,
            accentBorder = accentBorder,
            progressTrack = progressTrack,
            navIndicator = accentSubtle,
            success = if (isDark) Color(0xFF4ADE80) else Color(0xFF15803D),
            warning = if (isDark) Color(0xFFFBBF24) else Color(0xFFB45309),
            danger = if (isDark) Color(0xFFF87171) else Color(0xFFDC2626),
            shadowColor = if (isDark) Color(0x66000000) else Color(0x220F172A),
            pageShadowColor = if (isDark) Color(0x55000000) else Color(0x1C0F172A)
        )
    }

    /** Convenience helper resolving the user's raw seed accent color ARGB without Compose context. */
    fun resolveSeedArgb(
        source: AccentSource,
        presetId: String,
        customHex: String,
        dynamicAccentArgb: Long? = null
    ): Long = when (source) {
        AccentSource.SYSTEM_DYNAMIC -> dynamicAccentArgb ?: DEFAULT_ACCENT_HEX
        AccentSource.CUSTOM -> parseHexColor(customHex) ?: DEFAULT_ACCENT_HEX
        AccentSource.PRESET -> presetOrDefault(presetId).colorHex
    }

    fun Color.toArgbLong(): Long = (this.toArgb().toLong() and 0xFFFFFFFFL)
}
