package com.prismpdf.studio.data

import android.content.Context
import com.prismpdf.studio.core.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Lightweight atomic JSON store for recents, saved signatures, and settings.
 * Zero Room/KSP/Kapt compile-time overhead, instant cold start, resilient to corruption.
 */
class AppPreferencesStore(context: Context) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }
    private val file = File(context.filesDir, "prism_state_v1.json")
    private val tmpFile = File(context.filesDir, "prism_state_v1.json.tmp")
    private val _state = MutableStateFlow(loadSync())
    val state: StateFlow<PersistedAppState> = _state.asStateFlow()

    private fun loadSync(): PersistedAppState {
        return runCatching {
            if (!file.exists()) return PersistedAppState()
            json.decodeFromString<PersistedAppState>(file.readText())
        }.getOrDefault(PersistedAppState())
    }

    private suspend fun persist(next: PersistedAppState) {
        _state.value = next
        withContext(Dispatchers.IO) {
            runCatching {
                file.parentFile?.mkdirs()
                tmpFile.writeText(json.encodeToString(next))
                if (file.exists()) file.delete()
                tmpFile.renameTo(file)
            }
        }
    }

    suspend fun recordRecent(entry: RecentFileEntry, actionLabel: String = "Opened") {
        val current = _state.value
        val deduped = current.recents.filterNot {
            (entry.uriString.isNotBlank() && it.uriString == entry.uriString) ||
                (entry.cachedPath.isNotBlank() && it.cachedPath == entry.cachedPath)
        }
        val nextList = (listOf(entry) + deduped).take(32)
        val histEntry = HistoryEntry(
            id = "${System.currentTimeMillis()}_${entry.name.hashCode()}",
            name = entry.name,
            cachedPath = entry.cachedPath,
            uriString = entry.uriString,
            actionLabel = actionLabel,
            sizeBytes = entry.sizeBytes,
            pageCount = entry.pageCount,
            timestampMs = entry.lastOpenedMs
        )
        val nextHist = (listOf(histEntry) + current.history.filterNot {
            it.actionLabel == actionLabel && it.name == entry.name && it.cachedPath == entry.cachedPath
        }).take(60)
        persist(current.copy(recents = nextList, history = nextHist))
    }

    suspend fun recordHistoryAction(entry: HistoryEntry) {
        val current = _state.value
        val next = (listOf(entry) + current.history).take(60)
        persist(current.copy(history = next))
    }

    suspend fun clearHistory() {
        val current = _state.value
        persist(current.copy(history = emptyList()))
    }

    suspend fun renameRecent(entry: RecentFileEntry, newName: String) {
        val clean = newName.trim().ifBlank { return }
        val finalName = if (clean.lowercase().endsWith(".pdf")) clean else "$clean.pdf"
        val current = _state.value
        val updatedRecents = current.recents.map {
            if (it == entry) it.copy(name = finalName) else it
        }
        val updatedHistory = current.history.map {
            if ((entry.cachedPath.isNotBlank() && it.cachedPath == entry.cachedPath) ||
                (entry.uriString.isNotBlank() && it.uriString == entry.uriString)
            ) it.copy(name = finalName) else it
        }
        persist(current.copy(recents = updatedRecents, history = updatedHistory))
    }

    suspend fun updateRecentPage(uriString: String, cachedPath: String, lastPage: Int) {
        val current = _state.value
        val updated = current.recents.map {
            if ((uriString.isNotBlank() && it.uriString == uriString) ||
                (cachedPath.isNotBlank() && it.cachedPath == cachedPath)
            ) {
                it.copy(lastPage = lastPage, lastOpenedMs = System.currentTimeMillis())
            } else it
        }
        persist(current.copy(recents = updated))
    }

    suspend fun removeRecent(entry: RecentFileEntry) {
        val current = _state.value
        persist(current.copy(recents = current.recents.filterNot { it == entry }))
    }

    suspend fun recordRecentSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return
        val current = _state.value
        val next = (listOf(trimmed) + current.settings.recentSearches.filterNot { it.equals(trimmed, ignoreCase = true) }).take(8)
        persist(current.copy(settings = current.settings.copy(recentSearches = next)))
    }

    suspend fun clearRecentSearches() {
        val current = _state.value
        persist(current.copy(settings = current.settings.copy(recentSearches = emptyList())))
    }

    suspend fun toggleFavoriteTool(toolId: String) {
        val current = _state.value
        val favs = current.settings.favoriteToolIds
        val next = if (toolId in favs) favs - toolId else favs + toolId
        persist(current.copy(settings = current.settings.copy(favoriteToolIds = next)))
    }

    suspend fun setPinnedQuickTools(toolIds: List<String>) {
        val current = _state.value
        persist(current.copy(settings = current.settings.copy(pinnedQuickToolIds = toolIds.distinct().take(7))))
    }

    suspend fun resetAppearance() {
        val current = _state.value
        persist(
            current.copy(
                settings = current.settings.copy(
                    themeModeName = ThemeMode.SYSTEM.name,
                    accentSourceName = com.prismpdf.studio.core.theme.AccentSource.PRESET.name,
                    presetAccentId = com.prismpdf.studio.core.theme.ThemeEngine.DEFAULT_PRESET_ID,
                    customAccentHex = com.prismpdf.studio.core.theme.ThemeEngine.DEFAULT_ACCENT_LABEL
                )
            )
        )
    }

    suspend fun saveSignature(sig: SavedSignature) {
        val current = _state.value
        val next = (listOf(sig) + current.signatures.filterNot { it.id == sig.id }).take(10)
        persist(current.copy(signatures = next))
    }

    suspend fun deleteSignature(id: String) {
        val current = _state.value
        persist(current.copy(signatures = current.signatures.filterNot { it.id == id }))
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val current = _state.value
        persist(current.copy(settings = transform(current.settings)))
    }
}
