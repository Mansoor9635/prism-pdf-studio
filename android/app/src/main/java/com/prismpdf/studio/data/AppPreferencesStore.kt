package com.prismpdf.studio.data

import android.content.Context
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

    suspend fun recordRecent(entry: RecentFileEntry) {
        val current = _state.value
        val deduped = current.recents.filterNot {
            (entry.uriString.isNotBlank() && it.uriString == entry.uriString) ||
                (entry.cachedPath.isNotBlank() && it.cachedPath == entry.cachedPath)
        }
        val nextList = (listOf(entry) + deduped).take(24)
        persist(current.copy(recents = nextList))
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
