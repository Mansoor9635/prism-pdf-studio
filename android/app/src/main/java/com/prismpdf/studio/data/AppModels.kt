package com.prismpdf.studio.data

import com.prismpdf.studio.core.theme.AccentSource
import com.prismpdf.studio.core.theme.ThemeEngine
import com.prismpdf.studio.core.theme.ThemeMode
import kotlinx.serialization.Serializable

@Serializable
data class HistoryEntry(
    val id: String,
    val name: String,
    val cachedPath: String = "",
    val uriString: String = "",
    val actionLabel: String = "Opened",
    val sizeBytes: Long = 0L,
    val pageCount: Int = 0,
    val timestampMs: Long = System.currentTimeMillis()
)

@Serializable
data class RecentFileEntry(
    val uriString: String,
    val cachedPath: String = "",
    val name: String,
    val sizeBytes: Long = 0L,
    val pageCount: Int = 0,
    val lastOpenedMs: Long = System.currentTimeMillis(),
    val lastPage: Int = 0
)

@Serializable
data class SavedSignature(
    val id: String,
    val label: String,
    val pathPoints: List<List<PointNorm>> = emptyList(),
    val typedText: String = "",
    val colorHex: Long = 0xFF0F172AL
)

@Serializable
data class PointNorm(
    val x: Float,
    val y: Float
)

@Serializable
data class AppSettings(
    val themeModeName: String = ThemeMode.SYSTEM.name,
    val accentSourceName: String = AccentSource.PRESET.name,
    val presetAccentId: String = ThemeEngine.DEFAULT_PRESET_ID,
    val customAccentHex: String = ThemeEngine.DEFAULT_ACCENT_LABEL,
    val pinnedQuickToolIds: List<String> = DEFAULT_QUICK_TOOL_IDS,
    val favoriteToolIds: List<String> = emptyList(),
    val recentSearches: List<String> = emptyList(),
    val reduceTransparency: Boolean = false,
    val reduceMotion: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val lowRamMode: Boolean = false,
    val githubRepo: String = "Mansoor9635/prism-pdf-studio",
    val autoCheckUpdates: Boolean = false
) {
    val themeMode: ThemeMode
        get() = runCatching { ThemeMode.valueOf(themeModeName) }.getOrDefault(ThemeMode.SYSTEM)

    val accentSource: AccentSource
        get() = runCatching { AccentSource.valueOf(accentSourceName) }.getOrDefault(AccentSource.PRESET)

    companion object {
        val DEFAULT_QUICK_TOOL_IDS = listOf(
            "pdf-editor",
            "sign-pdf",
            "merge-pdf",
            "split-pdf",
            "compress-pdf",
            "pdf-to-word",
            "delete-pdf-pages"
        )
    }
}

@Serializable
data class PersistedAppState(
    val recents: List<RecentFileEntry> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val signatures: List<SavedSignature> = emptyList(),
    val settings: AppSettings = AppSettings()
)

@Serializable
enum class EditOpKind {
    HIGHLIGHT,
    UNDERLINE,
    STRIKEOUT,
    INK,
    TEXT_ADD,
    TEXT_REPLACE,
    NOTE,
    WHITEOUT,
    RECT,
    ELLIPSE,
    ARROW,
    SIGNATURE,
    STAMP
}

/**
 * Serializable edit operation stored inside the crash-safe EditJournal and applied
 * accurately to PDF coordinates (normalized [0..1] page space -> PDF points at save).
 */
@Serializable
data class PdfEditOp(
    val id: String,
    val pageIndex: Int,
    val kind: EditOpKind,
    val left: Float = 0.1f,
    val top: Float = 0.1f,
    val right: Float = 0.4f,
    val bottom: Float = 0.16f,
    val text: String = "",
    val originalText: String = "",
    val fontSizeSp: Float = 13f,
    val colorHex: Long = 0xFFFFEB3BL,
    val bgColorHex: Long = 0xFFFFFFFFL,
    val strokeWidth: Float = 2.5f,
    val opacity: Float = 1f,
    val points: List<PointNorm> = emptyList(),
    val strokes: List<List<PointNorm>> = emptyList(),
    val pageWidthPt: Float = 612f,
    val fontFamily: String = "sans",
    val fontDisplayName: String = "Helvetica",
    val bold: Boolean = false,
    val italic: Boolean = false,
    val baselineNorm: Float = 0f
)

@Serializable
data class DocumentJournal(
    val docKey: String,
    val displayName: String,
    val sourceUri: String,
    val updatedAtMs: Long,
    val ops: List<PdfEditOp>
)

@Serializable
data class BookmarkItem(
    val title: String,
    val pageIndex: Int,
    val level: Int = 0
)

@Serializable
data class SearchMatch(
    val pageIndex: Int,
    val snippet: String,
    val occurrenceInPage: Int = 0
)

@Serializable
data class AnnotationSummary(
    val id: String,
    val pageIndex: Int,
    val typeLabel: String,
    val previewText: String,
    val fromJournal: Boolean
)
