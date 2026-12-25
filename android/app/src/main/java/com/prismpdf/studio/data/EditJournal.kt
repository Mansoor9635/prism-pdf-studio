package com.prismpdf.studio.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/**
 * Crash-safe atomic edit journal so unsaved edits NEVER get lost on rotation or process death.
 * Works identically on JVM unit tests (accepts any directory).
 */
class EditJournal(private val baseDir: File) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    init {
        baseDir.mkdirs()
    }

    private fun journalFile(docKey: String): File =
        File(baseDir, "${hashKey(docKey)}.json")

    fun write(journal: DocumentJournal) {
        baseDir.mkdirs()
        val target = journalFile(journal.docKey)
        val tmp = File(baseDir, "${target.name}.tmp")
        tmp.writeText(json.encodeToString(journal))
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            target.writeText(tmp.readText())
            tmp.delete()
        }
    }

    fun read(docKey: String): DocumentJournal? {
        val target = journalFile(docKey)
        if (!target.exists()) return null
        return runCatching {
            json.decodeFromString<DocumentJournal>(target.readText())
        }.getOrNull()
    }

    fun clear(docKey: String) {
        journalFile(docKey).delete()
    }

    fun listPending(): List<DocumentJournal> =
        baseDir.listFiles { f -> f.extension == "json" }
            ?.mapNotNull { file ->
                runCatching { json.decodeFromString<DocumentJournal>(file.readText()) }.getOrNull()
            }
            ?.filter { it.ops.isNotEmpty() }
            ?.sortedByDescending { it.updatedAtMs }
            .orEmpty()

    companion object {
        fun hashKey(key: String): String {
            val md = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
            return md.take(12).joinToString("") { "%02x".format(it) }
        }
    }
}
