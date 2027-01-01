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
    private val lock = Any()
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    init {
        baseDir.mkdirs()
    }

    private fun journalFile(docKey: String): File =
        File(baseDir, "${hashKey(docKey)}.json")

    fun write(journal: DocumentJournal) = synchronized(lock) {
        baseDir.mkdirs()
        val target = journalFile(journal.docKey)
        val tmp = File(baseDir, "${target.name}.tmp")
        val bak = File(baseDir, "${target.name}.bak")
        try {
            tmp.writeText(json.encodeToString(journal))
            if (target.exists() && target.length() > 0L) {
                runCatching { target.copyTo(bak, overwrite = true) }
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
    }

    fun read(docKey: String): DocumentJournal? = synchronized(lock) {
        val target = journalFile(docKey)
        val bak = File(baseDir, "${target.name}.bak")
        listOf(target, bak).forEach { candidate ->
            if (candidate.exists() && candidate.length() > 0L) {
                val parsed = runCatching {
                    json.decodeFromString<DocumentJournal>(candidate.readText())
                }.getOrNull()
                if (parsed != null) return parsed
            }
        }
        null
    }

    fun clear(docKey: String) = synchronized(lock) {
        val target = journalFile(docKey)
        target.delete()
        File(baseDir, "${target.name}.tmp").delete()
        File(baseDir, "${target.name}.bak").delete()
    }

    fun listPending(): List<DocumentJournal> = synchronized(lock) {
        // Clean stray interrupted temp files
        baseDir.listFiles { f -> f.extension == "tmp" }?.forEach { it.delete() }
        baseDir.listFiles { f -> f.extension == "json" }
            ?.mapNotNull { file ->
                runCatching { json.decodeFromString<DocumentJournal>(file.readText()) }.getOrNull()
            }
            ?.filter { it.ops.isNotEmpty() }
            ?.sortedByDescending { it.updatedAtMs }
            .orEmpty()
    }

    companion object {
        fun hashKey(key: String): String {
            val md = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
            return md.take(12).joinToString("") { "%02x".format(it) }
        }
    }
}
