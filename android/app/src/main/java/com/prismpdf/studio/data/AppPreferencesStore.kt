package com.prismpdf.studio.data

import android.content.Context
import android.util.Log
import com.prismpdf.studio.core.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * Lightweight atomic JSON store for recents, saved signatures, and settings.
 * Zero Room/KSP/Kapt compile-time overhead, instant cold start, mutex-serialized writes
 * with .bak recovery so concurrent updates never lose or corrupt user data.
 */
class AppPreferencesStore(context: Context) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }
    private val mutex = Mutex()
    private val file = File(context.filesDir, "prism_state_v1.json")
    private val tmpFile = File(context.filesDir, "prism_state_v1.json.tmp")
    private val bakFile = File(context.filesDir, "prism_state_v1.json.bak")
    private val _state = MutableStateFlow(loadSync())
    val state: StateFlow<PersistedAppState> = _state.asStateFlow()

    private fun loadSync(): PersistedAppState {
        listOf(file, bakFile).forEach { candidate ->
            if (candidate.exists() && candidate.length() > 0L) {
                val parsed = runCatching {
                    json.decodeFromString<PersistedAppState>(candidate.readText())
                }.onFailure {
                    Log.w("AppPreferencesStore", "Failed reading ${candidate.name}: ${it.message}")
                }.getOrNull()
                if (parsed != null) return parsed
            }
        }
        return PersistedAppState()
    }

    private suspend fun updateState(transform: (PersistedAppState) -> PersistedAppState) {
        mutex.withLock {
            val next = transform(_state.value)
            _state.value = next
            withContext(Dispatchers.IO) {
                runCatching {
                    file.parentFile?.mkdirs()
                    tmpFile.writeText(json.encodeToString(next))
                    if (file.exists() && file.length() > 0L) {
                        runCatching { file.copyTo(bakFile, overwrite = true) }
                    }
                    if (!tmpFile.renameTo(file)) {
                        tmpFile.copyTo(file, overwrite = true)
                        tmpFile.delete()
                    }
                }.onFailure {
                    Log.w("AppPreferencesStore", "Failed persisting app state: ${it.message}")
                    runCatching { tmpFile.delete() }
                }
            }
        }
    }

    suspend fun recordRecent(entry: RecentFileEntry, actionLabel: String = "Opened") {
        updateState { current ->
            val deduped = current.recents.filterNot {
                (entry.uriString.isNotBlank() && it.uriString == entry.uriString) ||
                    (entry.cachedPath.isNotBlank() && it.cachedPath == entry.cachedPath)
            }
            val nextList = (listOf(entry) + deduped).take(32)
            val histEntry = HistoryEntry(
                id = UUID.randomUUID().toString(),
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
            current.copy(recents = nextList, history = nextHist)
        }
    }

    suspend fun replaceRecentFile(
        oldCachedPath: String,
        sourceUriString: String,
        newFile: File,
        displayName: String
    ) {
        updateState { current ->
            val size = newFile.length()
            val updatedRecents = current.recents.map { r ->
                val matches = (oldCachedPath.isNotBlank() && r.cachedPath == oldCachedPath) ||
                    (sourceUriString.isNotBlank() && r.uriString == sourceUriString)
                if (matches) r.copy(cachedPath = newFile.absolutePath, name = displayName, sizeBytes = size, lastOpenedMs = System.currentTimeMillis())
                else r
            }
            current.copy(recents = updatedRecents)
        }
    }

    suspend fun recordHistoryAction(entry: HistoryEntry) {
        updateState { current ->
            val next = (listOf(entry.copy(id = entry.id.ifBlank { UUID.randomUUID().toString() })) + current.history).take(60)
            current.copy(history = next)
        }
    }

    suspend fun clearHistory() {
        updateState { it.copy(history = emptyList()) }
    }

    suspend fun renameRecent(entry: RecentFileEntry, newName: String) {
        val clean = newName.trim().ifBlank { return }
        val finalName = if (clean.lowercase().endsWith(".pdf")) clean else "$clean.pdf"
        updateState { current ->
            val updatedRecents = current.recents.map {
                if (it == entry) it.copy(name = finalName) else it
            }
            val updatedHistory = current.history.map {
                if ((entry.cachedPath.isNotBlank() && it.cachedPath == entry.cachedPath) ||
                    (entry.uriString.isNotBlank() && it.uriString == entry.uriString)
                ) it.copy(name = finalName) else it
            }
            current.copy(recents = updatedRecents, history = updatedHistory)
        }
    }

    suspend fun updateRecentPage(uriString: String, cachedPath: String, lastPage: Int) {
        updateState { current ->
            val updated = current.recents.map {
                if ((uriString.isNotBlank() && it.uriString == uriString) ||
                    (cachedPath.isNotBlank() && it.cachedPath == cachedPath)
                ) {
                    if (it.lastPage == lastPage) it
                    else it.copy(lastPage = lastPage, lastOpenedMs = System.currentTimeMillis())
                } else it
            }
            if (updated == current.recents) return@updateState current
            current.copy(recents = updated)
        }
    }

    suspend fun removeRecent(entry: RecentFileEntry) {
        updateState { current -> current.copy(recents = current.recents.filterNot { it == entry }) }
    }

    suspend fun recordRecentSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.length < 2) return
        updateState { current ->
            val next = (listOf(trimmed) + current.settings.recentSearches.filterNot { it.equals(trimmed, ignoreCase = true) }).take(8)
            current.copy(settings = current.settings.copy(recentSearches = next))
        }
    }

    suspend fun clearRecentSearches() {
        updateState { current -> current.copy(settings = current.settings.copy(recentSearches = emptyList())) }
    }

    suspend fun toggleFavoriteTool(toolId: String) {
        updateState { current ->
            val favs = current.settings.favoriteToolIds
            val next = if (toolId in favs) favs - toolId else favs + toolId
            current.copy(settings = current.settings.copy(favoriteToolIds = next))
        }
    }

    suspend fun setPinnedQuickTools(toolIds: List<String>) {
        updateState { current ->
            current.copy(settings = current.settings.copy(pinnedQuickToolIds = toolIds.distinct().take(7)))
        }
    }

    suspend fun resetAppearance() {
        updateState { current ->
            current.copy(
                settings = current.settings.copy(
                    themeModeName = ThemeMode.SYSTEM.name,
                    accentSourceName = com.prismpdf.studio.core.theme.AccentSource.PRESET.name,
                    presetAccentId = com.prismpdf.studio.core.theme.ThemeEngine.DEFAULT_PRESET_ID,
                    customAccentHex = com.prismpdf.studio.core.theme.ThemeEngine.DEFAULT_ACCENT_LABEL
                )
            )
        }
    }

    suspend fun saveSignature(sig: SavedSignature) {
        updateState { current ->
            val next = (listOf(sig) + current.signatures.filterNot { it.id == sig.id }).take(10)
            current.copy(signatures = next)
        }
    }

    suspend fun deleteSignature(id: String) {
        updateState { current -> current.copy(signatures = current.signatures.filterNot { it.id == id }) }
    }

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        updateState { current -> current.copy(settings = transform(current.settings)) }
    }
}
