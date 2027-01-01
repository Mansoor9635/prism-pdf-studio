package com.prismpdf.studio.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.prismpdf.studio.BuildConfig
import com.prismpdf.studio.core.glass.GlassCapabilities
import com.prismpdf.studio.core.glass.PrismPrimaryButton
import com.prismpdf.studio.core.theme.AccentSource
import com.prismpdf.studio.core.theme.PrismShapes
import com.prismpdf.studio.core.theme.PrismSpacing
import com.prismpdf.studio.core.theme.PrismTheme
import com.prismpdf.studio.core.theme.ThemeEngine
import com.prismpdf.studio.core.util.FileHelpers
import com.prismpdf.studio.data.AppSettings
import com.prismpdf.studio.data.AppUpdater
import com.prismpdf.studio.data.ReleaseUpdateInfo
import com.prismpdf.studio.ui.components.ToolIconBadge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    settings: AppSettings,
    capabilities: GlassCapabilities,
    protectedCachePaths: Set<String> = emptySet(),
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onOpenAppearance: () -> Unit,
    onRestoreDefaultQuickTools: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = PrismTheme.colors
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var cacheMessage by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var updateInfo by remember { mutableStateOf<ReleaseUpdateInfo?>(null) }
    var updateError by remember { mutableStateOf<String?>(null) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var downloading by remember { mutableStateOf(false) }

    val activeAccentSummary = when (settings.accentSource) {
        AccentSource.SYSTEM_DYNAMIC -> "System accent"
        AccentSource.CUSTOM -> "Custom ${settings.customAccentHex.uppercase()}"
        AccentSource.PRESET -> ThemeEngine.presetOrDefault(settings.presetAccentId).name
    }
    val modeLabel = settings.themeMode.name.lowercase().replaceFirstChar { it.uppercase() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = PrismShapes.sheet,
        containerColor = colors.surfaceElevated,
        scrimColor = colors.shadowColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = PrismSpacing.screen)
                .padding(bottom = PrismSpacing.xl)
        ) {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.headlineMedium,
                color = colors.textPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Active glass tier: ${capabilities.tier.name.replace('_', ' ')} • ${capabilities.totalRamMb} MB RAM",
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary
            )

            Spacer(Modifier.height(PrismSpacing.md))

            // Dedicated Appearance Personalization entry
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(PrismShapes.card)
                    .background(colors.surface)
                    .border(1.dp, colors.hairline, PrismShapes.card)
                    .clickable {
                        onDismiss()
                        onOpenAppearance()
                    }
                    .padding(PrismSpacing.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToolIconBadge(icon = Icons.Rounded.Palette, size = 44.dp, iconSize = 22.dp)
                Spacer(Modifier.width(PrismSpacing.sm))
                Column(modifier = Modifier.weight(1f)) {
                    Text("Appearance", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
                    Text("$modeLabel • $activeAccentSummary", style = MaterialTheme.typography.labelSmall, color = colors.textSecondary)
                }
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(colors.accent)
                )
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = colors.textTertiary)
            }

            Spacer(Modifier.height(PrismSpacing.xs))
            TextButton(onClick = {
                onRestoreDefaultQuickTools()
                cacheMessage = "Home quick tools restored to defaults."
            }) {
                Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Restore default Home quick tools")
            }

            Spacer(Modifier.height(PrismSpacing.xs))
            HorizontalDivider(color = colors.hairline)
            Spacer(Modifier.height(PrismSpacing.sm))

            SettingToggleRow(
                title = "Reduce transparency",
                subtitle = "Replaces frosted blur with fast solid surfaces for readability & battery life.",
                checked = settings.reduceTransparency,
                onCheckedChange = { checked -> onUpdateSettings { it.copy(reduceTransparency = checked) } }
            )
            SettingToggleRow(
                title = "Reduce motion",
                subtitle = "Minimizes spring transitions and press animations.",
                checked = settings.reduceMotion,
                onCheckedChange = { checked -> onUpdateSettings { it.copy(reduceMotion = checked) } }
            )
            SettingToggleRow(
                title = "Haptic feedback",
                subtitle = "Subtle tactile confirmation on taps, dock actions, and signing.",
                checked = settings.hapticsEnabled,
                onCheckedChange = { checked -> onUpdateSettings { it.copy(hapticsEnabled = checked) } }
            )
            SettingToggleRow(
                title = "Low-RAM bitmap mode",
                subtitle = "Uses RGB_565 page cache capped at 24 MB for older Android devices.",
                checked = settings.lowRamMode,
                onCheckedChange = { checked -> onUpdateSettings { it.copy(lowRamMode = checked) } }
            )

            Spacer(Modifier.height(PrismSpacing.sm))
            HorizontalDivider(color = colors.hairline)
            Spacer(Modifier.height(PrismSpacing.md))

            Text("Updates & Storage", style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Installed version: v${BuildConfig.VERSION_NAME} • Repo: ${settings.githubRepo}",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary
            )
            Spacer(Modifier.height(PrismSpacing.sm))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(PrismSpacing.xs)
            ) {
                OutlinedButton(
                    modifier = Modifier
                        .weight(1f)
                        .height(PrismSpacing.minTouchTarget),
                    onClick = {
                        scope.launch {
                            val freed = withContext(Dispatchers.IO) {
                                FileHelpers.clearCache(context, excludePaths = protectedCachePaths)
                            }
                            cacheMessage = "Cleared ${FileHelpers.formatBytes(freed)} of cached temp files."
                        }
                    }
                ) {
                    Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Clear cache")
                }

                PrismPrimaryButton(
                    text = if (checking) "Checking..." else "Check update",
                    icon = Icons.Rounded.SystemUpdate,
                    enabled = !checking && !downloading,
                    modifier = Modifier.weight(1f),
                    onClick = {
                        checking = true
                        updateError = null
                        updateInfo = null
                        scope.launch {
                            AppUpdater.checkForUpdates(settings.githubRepo)
                                .onSuccess { updateInfo = it }
                                .onFailure { updateError = it.message ?: "Unable to check GitHub Releases." }
                            checking = false
                        }
                    }
                )
            }

            if (checking) {
                Spacer(Modifier.height(PrismSpacing.xs))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = colors.accent)
                    Spacer(Modifier.width(8.dp))
                    Text("Contacting GitHub Releases...", style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
                }
            }

            cacheMessage?.let {
                Spacer(Modifier.height(PrismSpacing.xs))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.success)
            }

            updateError?.let {
                Spacer(Modifier.height(PrismSpacing.xs))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.danger)
            }

            updateInfo?.let { info ->
                Spacer(Modifier.height(PrismSpacing.sm))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(PrismShapes.card)
                        .background(colors.surface)
                        .border(1.dp, colors.hairline, PrismShapes.card)
                        .padding(PrismSpacing.sm)
                ) {
                    Text(
                        text = if (info.hasUpdate) "New version v${info.latestVersion} available" else "You're up to date (v${info.latestVersion})",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (info.hasUpdate) colors.accent else colors.success
                    )
                    if (info.hasUpdate && info.apkDownloadUrl != null && info.apkName != null) {
                        Spacer(Modifier.height(PrismSpacing.xs))
                        if (downloading) {
                            LinearProgressIndicator(
                                progress = { downloadProgress },
                                color = colors.accent,
                                trackColor = colors.progressTrack,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            PrismPrimaryButton(
                                text = "Download & install ${info.apkName}",
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    downloading = true
                                    scope.launch {
                                        AppUpdater.downloadAndInstallApk(
                                            context = context,
                                            downloadUrl = info.apkDownloadUrl,
                                            apkName = info.apkName,
                                            sha256Url = info.sha256DownloadUrl,
                                            onProgress = { downloadProgress = it }
                                        ).onFailure {
                                            updateError = it.message ?: "APK download failed."
                                        }
                                        downloading = false
                                    }
                                }
                            )
                        }
                    } else if (info.hasUpdate) {
                        Text(
                            text = "No Android APK asset is attached to v${info.latestVersion} yet.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.textSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = PrismTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = PrismSpacing.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = PrismSpacing.sm)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = colors.textPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = colors.textSecondary)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = colors.onAccent,
                checkedTrackColor = colors.accent,
                uncheckedThumbColor = colors.textSecondary,
                uncheckedTrackColor = colors.surface,
                uncheckedBorderColor = colors.hairline
            )
        )
    }
}
