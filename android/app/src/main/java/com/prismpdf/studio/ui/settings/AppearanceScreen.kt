package com.prismpdf.studio.ui.settings

import android.os.Build
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.coroutines.cancellation.CancellationException
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SettingsBrightness
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.prismpdf.studio.core.theme.AccentPreset
import com.prismpdf.studio.core.theme.AccentSource
import com.prismpdf.studio.core.theme.PrismShapes
import com.prismpdf.studio.core.theme.PrismSpacing
import com.prismpdf.studio.core.theme.PrismTheme
import com.prismpdf.studio.core.theme.ThemeEngine
import com.prismpdf.studio.core.theme.ThemeMode
import com.prismpdf.studio.core.theme.ThemeEngine.toArgbLong
import com.prismpdf.studio.data.AppSettings
import com.prismpdf.studio.ui.components.PrismIconButton
import com.prismpdf.studio.ui.components.ToolIconBadge
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Complete system-wide Appearance & Personalization screen:
 * - Theme mode (System default, Light, Dark)
 * - Optional Android 12+ "Use system accent color" toggle with graceful fallback
 * - 12 curated accent color swatches with accessible names & checkmarks
 * - Advanced Custom Color Picker (HSV 2D panel + Hue slider + validated hex + WCAG contrast readout)
 * - Live miniature Theme Preview card
 * - Reset appearance (restores Prism Blue & System Default without touching documents/history)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(
    settings: AppSettings,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onResetAppearance: () -> Unit,
    onClose: () -> Unit
) {
    val colors = PrismTheme.colors
    val caps = PrismTheme.glass
    val scope = rememberCoroutineScope()
    val snackbarHost = remember { SnackbarHostState() }
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    var showCustomPicker by remember { mutableStateOf(false) }
    var backProgress by remember { mutableFloatStateOf(0f) }

    val supportsDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    PredictiveBackHandler(enabled = true) { progress ->
        try {
            progress.collect { event ->
                backProgress = if (caps.reducedMotion) 0f else event.progress
            }
            backProgress = 0f
            onClose()
        } catch (_: CancellationException) {
            backProgress = 0f
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = backProgress
                if (p > 0f) {
                    val s = 1f - (p * 0.045f)
                    scaleX = s
                    scaleY = s
                    translationX = p * 42f
                }
            }
            .background(colors.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Compact Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = topInset + PrismSpacing.xs, start = PrismSpacing.xs, end = PrismSpacing.screen, bottom = PrismSpacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PrismIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    onClick = onClose
                )
                Spacer(Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Appearance", style = MaterialTheme.typography.headlineMedium, color = colors.textPrimary)
                    Text("Applies across every screen & tool", style = MaterialTheme.typography.labelSmall, color = colors.textTertiary)
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = PrismSpacing.screen,
                    end = PrismSpacing.screen,
                    top = PrismSpacing.xs,
                    bottom = bottomInset + PrismSpacing.xl
                ),
                verticalArrangement = Arrangement.spacedBy(PrismSpacing.md)
            ) {
                // 1. Live Theme Preview Card
                item(key = "preview") {
                    LiveThemePreviewCard()
                }

                // 2. Theme Mode Selection
                item(key = "mode") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(PrismShapes.card)
                            .background(colors.surface)
                            .border(1.dp, colors.hairline, PrismShapes.card)
                            .padding(PrismSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(PrismSpacing.sm)
                    ) {
                        Text("Theme mode", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(PrismSpacing.xs)
                        ) {
                            listOf(
                                Triple(ThemeMode.SYSTEM, "System", Icons.Rounded.SettingsBrightness),
                                Triple(ThemeMode.LIGHT, "Light", Icons.Rounded.LightMode),
                                Triple(ThemeMode.DARK, "Dark", Icons.Rounded.DarkMode)
                            ).forEach { (mode, label, icon) ->
                                val selected = settings.themeMode == mode
                                FilterChip(
                                    selected = selected,
                                    onClick = { onUpdateSettings { it.copy(themeModeName = mode.name) } },
                                    label = { Text(label) },
                                    leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = colors.accentContainer,
                                        selectedLabelColor = colors.onAccentContainer,
                                        selectedLeadingIconColor = colors.onAccentContainer
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                // 3. Optional System Accent Integration
                item(key = "dynamic") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(PrismShapes.card)
                            .background(colors.surface)
                            .border(1.dp, colors.hairline, PrismShapes.card)
                            .padding(horizontal = PrismSpacing.md, vertical = PrismSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ToolIconBadge(icon = Icons.Rounded.AutoAwesome, size = 40.dp, iconSize = 20.dp)
                        Spacer(Modifier.width(PrismSpacing.sm))
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Use system accent color", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                            Text(
                                text = if (supportsDynamic) "Matches your Android wallpaper palette." else "Requires Android 12 or newer. Using chosen accent.",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.textSecondary
                            )
                        }
                        Switch(
                            checked = settings.accentSource == AccentSource.SYSTEM_DYNAMIC && supportsDynamic,
                            enabled = supportsDynamic,
                            onCheckedChange = { useSystem ->
                                onUpdateSettings {
                                    it.copy(
                                        accentSourceName = if (useSystem) AccentSource.SYSTEM_DYNAMIC.name else AccentSource.PRESET.name
                                    )
                                }
                            }
                        )
                    }
                }

                // 4. Curated 12-color Accent Palette + Custom Picker button
                item(key = "palette") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(PrismShapes.card)
                            .background(colors.surface)
                            .border(1.dp, colors.hairline, PrismShapes.card)
                            .padding(PrismSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(PrismSpacing.sm)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Accent color", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                            val activeLabel = when (settings.accentSource) {
                                AccentSource.SYSTEM_DYNAMIC -> if (supportsDynamic) "System" else "Prism Blue"
                                AccentSource.CUSTOM -> settings.customAccentHex.uppercase()
                                AccentSource.PRESET -> ThemeEngine.presetOrDefault(settings.presetAccentId).name
                            }
                            Text(activeLabel, style = MaterialTheme.typography.labelMedium, color = colors.accent)
                        }

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(PrismSpacing.sm)
                        ) {
                            ThemeEngine.PRESETS.chunked(6).forEach { rowPresets ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    rowPresets.forEach { preset ->
                                        val isSelected = settings.accentSource == AccentSource.PRESET &&
                                            settings.presetAccentId == preset.id
                                        AccentSwatchButton(
                                            preset = preset,
                                            selected = isSelected,
                                            onClick = {
                                                onUpdateSettings {
                                                    it.copy(
                                                        accentSourceName = AccentSource.PRESET.name,
                                                        presetAccentId = preset.id
                                                    )
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(2.dp))
                        val isCustom = settings.accentSource == AccentSource.CUSTOM
                        OutlinedButton(
                            onClick = { showCustomPicker = true },
                            shape = PrismShapes.control,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(PrismSpacing.minTouchTarget)
                        ) {
                            val swatchCol = Color(ThemeEngine.parseHexColor(settings.customAccentHex) ?: ThemeEngine.DEFAULT_ACCENT_HEX)
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(swatchCol)
                                    .border(1.dp, colors.hairline, CircleShape)
                            )
                            Spacer(Modifier.width(PrismSpacing.xs))
                            Icon(Icons.Rounded.Colorize, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.accent)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (isCustom) "Custom color (${settings.customAccentHex.uppercase()})" else "Custom color",
                                color = colors.textPrimary
                            )
                        }
                    }
                }

                // 5. Reset Appearance
                item(key = "reset") {
                    OutlinedButton(
                        onClick = {
                            onResetAppearance()
                            scope.launch { snackbarHost.showSnackbar("Appearance reset to Prism Blue.") }
                        },
                        shape = PrismShapes.control,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(PrismSpacing.minTouchTarget)
                    ) {
                        Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.textSecondary)
                        Spacer(Modifier.width(PrismSpacing.xs))
                        Text("Reset appearance", color = colors.textPrimary)
                    }
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHost,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottomInset + PrismSpacing.md)
        )
    }

    if (showCustomPicker) {
        val startArgb = ThemeEngine.parseHexColor(settings.customAccentHex)
            ?: ThemeEngine.presetOrDefault(settings.presetAccentId).colorHex
        CustomColorPickerDialog(
            initialArgb = startArgb,
            isDark = colors.isDark,
            onApply = { chosenArgb ->
                val hex = ThemeEngine.formatHex(chosenArgb)
                onUpdateSettings {
                    it.copy(
                        accentSourceName = AccentSource.CUSTOM.name,
                        customAccentHex = hex
                    )
                }
                showCustomPicker = false
            },
            onDismiss = { showCustomPicker = false }
        )
    }
}

@Composable
private fun AccentSwatchButton(
    preset: AccentPreset,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = PrismTheme.colors
    val caps = PrismTheme.glass
    val fill = Color(preset.colorHex)
    val checkTint = Color(ThemeEngine.bestOnColor(preset.colorHex))
    val ringColor by animateColorAsState(
        targetValue = if (selected) colors.textPrimary else Color.Transparent,
        animationSpec = tween(if (caps.reducedMotion) 0 else com.prismpdf.studio.core.theme.PrismMotion.FastMs, easing = com.prismpdf.studio.core.theme.PrismMotion.EaseEnter),
        label = "swatchRing"
    )
    val ringScale by animateFloatAsState(
        targetValue = if (selected || caps.reducedMotion) 1f else 0.94f,
        animationSpec = tween(if (caps.reducedMotion) 0 else com.prismpdf.studio.core.theme.PrismMotion.FastMs, easing = com.prismpdf.studio.core.theme.PrismMotion.EaseMove),
        label = "swatchScale"
    )

    Box(
        modifier = Modifier
            .size(PrismSpacing.minTouchTarget)
            .clip(CircleShape)
            .border(
                width = if (selected) 2.5.dp else 0.dp,
                color = ringColor,
                shape = CircleShape
            )
            .padding(4.dp)
            .clip(CircleShape)
            .background(fill)
            .border(1.dp, Color(0x28000000), CircleShape)
            .semantics {
                contentDescription = "${preset.name} ${preset.hexLabel}"
                this.selected = selected
            }
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        val enterDur = if (caps.reducedMotion) 0 else com.prismpdf.studio.core.theme.PrismMotion.FastMs
        val exitDur = if (caps.reducedMotion) 0 else com.prismpdf.studio.core.theme.PrismMotion.DirectMs
        AnimatedVisibility(
            visible = selected,
            enter = if (caps.reducedMotion) fadeIn(tween(0)) else fadeIn(tween(enterDur, easing = com.prismpdf.studio.core.theme.PrismMotion.EaseEnter)) + scaleIn(tween(enterDur, easing = com.prismpdf.studio.core.theme.PrismMotion.EaseEnter), initialScale = 0.72f),
            exit = if (caps.reducedMotion) fadeOut(tween(0)) else fadeOut(tween(exitDur, easing = com.prismpdf.studio.core.theme.PrismMotion.EaseExit)) + scaleOut(tween(exitDur), targetScale = 0.8f)
        ) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = null,
                tint = checkTint,
                modifier = Modifier.size((20f * ringScale).dp)
            )
        }
    }
}

/**
 * Miniature live preview showing how the active theme & accent affect primary/secondary buttons,
 * active tab, selected nav item, selected tool icon, progress indicator, and surface contrast.
 */
@Composable
private fun LiveThemePreviewCard() {
    val colors = PrismTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(PrismShapes.card)
            .background(colors.surface)
            .border(1.dp, colors.hairline, PrismShapes.card)
            .padding(PrismSpacing.md),
        verticalArrangement = Arrangement.spacedBy(PrismSpacing.sm)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Live preview", style = MaterialTheme.typography.labelLarge, color = colors.textSecondary)
            Row(
                modifier = Modifier
                    .clip(PrismShapes.pill)
                    .background(colors.accentContainer)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(colors.accent))
                Spacer(Modifier.width(6.dp))
                Text("Active tab", style = MaterialTheme.typography.labelSmall, color = colors.onAccentContainer)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(PrismSpacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(PrismShapes.control)
                    .background(colors.accent),
                contentAlignment = Alignment.Center
            ) {
                Text("Primary", style = MaterialTheme.typography.labelLarge, color = colors.onAccent)
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(PrismShapes.control)
                    .background(colors.background)
                    .border(1.dp, colors.hairline, PrismShapes.control),
                contentAlignment = Alignment.Center
            ) {
                Text("Secondary", style = MaterialTheme.typography.labelLarge, color = colors.accent)
            }
            ToolIconBadge(icon = Icons.Rounded.Description, size = 38.dp, iconSize = 19.dp)
        }

        LinearProgressIndicator(
            progress = { 0.65f },
            color = colors.accent,
            trackColor = colors.progressTrack,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(PrismShapes.pill)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(PrismShapes.control)
                .background(colors.background)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .clip(PrismShapes.pill)
                    .background(colors.navIndicator)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Home, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Home", style = MaterialTheme.typography.labelSmall, color = colors.accent)
            }
            Text("Primary text", style = MaterialTheme.typography.labelSmall, color = colors.textPrimary)
            Text("Muted", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
        }
    }
}

/**
 * Lightweight native Compose HSV + Hex Custom Color Picker dialog with WCAG contrast check.
 * Cancelling leaves the previously active theme untouched.
 */
@Composable
fun CustomColorPickerDialog(
    initialArgb: Long,
    isDark: Boolean,
    onApply: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = PrismTheme.colors
    val initHsv = remember(initialArgb) { ThemeEngine.argbToHsv(initialArgb) }
    var hue by remember { mutableFloatStateOf(initHsv.first) }
    var sat by remember { mutableFloatStateOf(initHsv.second) }
    var value by remember { mutableFloatStateOf(initHsv.third) }
    var rawArgb by remember { mutableLongStateOf(initialArgb) }
    var hexText by remember { mutableStateOf(ThemeEngine.formatHex(initialArgb)) }
    var hexError by remember { mutableStateOf<String?>(null) }

    val previewDerived = remember(rawArgb, isDark) {
        ThemeEngine.buildColors(rawArgb, isDark)
    }
    val surfaceArgb = colors.surface.toArgbLong()
    val buttonContrast = remember(previewDerived) {
        ThemeEngine.contrastRatio(previewDerived.onAccent.toArgbLong(), previewDerived.accent.toArgbLong())
    }
    val surfaceContrast = remember(previewDerived, surfaceArgb) {
        ThemeEngine.contrastRatio(previewDerived.accent.toArgbLong(), surfaceArgb)
    }

    fun updateFromHsv(nextH: Float, nextS: Float, nextV: Float) {
        hue = nextH.coerceIn(0f, 360f)
        sat = nextS.coerceIn(0f, 1f)
        value = nextV.coerceIn(0f, 1f)
        val c = ThemeEngine.hsvToArgb(hue, sat, value)
        rawArgb = c
        hexText = ThemeEngine.formatHex(c)
        hexError = null
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PrismSpacing.screen),
            shape = PrismShapes.dialog,
            color = colors.surfaceElevated,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier.padding(PrismSpacing.md),
                verticalArrangement = Arrangement.spacedBy(PrismSpacing.sm)
            ) {
                Text("Custom accent color", style = MaterialTheme.typography.titleLarge, color = colors.textPrimary)

                // Saturation / Brightness 2D gradient pad
                val huePure = Color(ThemeEngine.hsvToArgb(hue, 1f, 1f))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(168.dp)
                        .clip(PrismShapes.card)
                        .border(1.dp, colors.hairline, PrismShapes.card)
                        .pointerInput(hue) {
                            detectTapGestures { offset ->
                                updateFromHsv(hue, offset.x / size.width.coerceAtLeast(1), 1f - offset.y / size.height.coerceAtLeast(1))
                            }
                        }
                        .pointerInput(hue) {
                            detectDragGestures { change, _ ->
                                change.consume()
                                updateFromHsv(hue, change.position.x / size.width.coerceAtLeast(1), 1f - change.position.y / size.height.coerceAtLeast(1))
                            }
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        drawRect(brush = Brush.horizontalGradient(listOf(Color.White, huePure)))
                        drawRect(brush = Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                        val cx = sat * size.width
                        val cy = (1f - value) * size.height
                        drawCircle(color = Color.White, radius = 12f, center = Offset(cx, cy), style = Stroke(width = 3f))
                        drawCircle(color = Color.Black, radius = 14f, center = Offset(cx, cy), style = Stroke(width = 1.5f))
                    }
                }

                // Clean custom rainbow Hue bar with crisp white thumb (zero overlapping M3 track)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .pointerInput(sat, value) {
                            detectTapGestures { offset ->
                                val fraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                updateFromHsv(fraction * 360f, sat, value)
                            }
                        }
                        .pointerInput(sat, value) {
                            detectDragGestures { change, _ ->
                                change.consume()
                                val fraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                updateFromHsv(fraction * 360f, sat, value)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(18.dp)
                    ) {
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                listOf(
                                    Color(0xFFFF0000),
                                    Color(0xFFFFFF00),
                                    Color(0xFF00FF00),
                                    Color(0xFF00FFFF),
                                    Color(0xFF0000FF),
                                    Color(0xFFFF00FF),
                                    Color(0xFFFF0000)
                                )
                            ),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f, size.height / 2f)
                        )
                        val thumbX = (hue / 360f).coerceIn(0f, 1f) * size.width
                        val thumbY = size.height / 2f
                        drawCircle(color = huePure, radius = size.height * 0.62f, center = Offset(thumbX, thumbY))
                        drawCircle(color = Color.White, radius = size.height * 0.68f, center = Offset(thumbX, thumbY), style = Stroke(width = 5f))
                        drawCircle(color = Color(0x44000000), radius = size.height * 0.72f, center = Offset(thumbX, thumbY), style = Stroke(width = 1.5f))
                    }
                }

                // Hex input + swatch preview
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(PrismSpacing.sm)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(PrismShapes.control)
                            .background(previewDerived.accent)
                            .border(1.dp, colors.hairline, PrismShapes.control),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("Aa", color = previewDerived.onAccent, fontWeight = FontWeight.SemiBold)
                    }
                    OutlinedTextField(
                        value = hexText,
                        onValueChange = { input ->
                            hexText = input.take(9)
                            val parsed = ThemeEngine.parseHexColor(input)
                            if (parsed != null) {
                                hexError = null
                                rawArgb = parsed
                                val (h, s, v) = ThemeEngine.argbToHsv(parsed)
                                hue = h; sat = s; value = v
                            } else {
                                hexError = ThemeEngine.validateHexError(input)
                            }
                        },
                        label = { Text("Hex color") },
                        singleLine = true,
                        isError = hexError != null,
                        supportingText = hexError?.let { msg -> { Text(msg) } },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Auto-accessible contrast confirmation
                Text(
                    text = "Contrast: %.1f:1 button · %.1f:1 on surface (auto-tuned for readability)".format(
                        buttonContrast,
                        surfaceContrast
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (buttonContrast >= 4.5 && surfaceContrast >= 3.0) colors.success else colors.warning
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Spacer(Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .clip(PrismShapes.control)
                            .background(if (hexError == null) previewDerived.accent else colors.accentDisabled)
                            .clickable(enabled = hexError == null) { onApply(rawArgb) }
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                    ) {
                        Text("Apply", color = previewDerived.onAccent, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}
