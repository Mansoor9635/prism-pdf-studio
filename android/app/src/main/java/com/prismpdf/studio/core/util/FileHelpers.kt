package com.prismpdf.studio.core.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.DecimalFormat
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object FileHelpers {
    fun getDisplayName(context: Context, uri: Uri): String {
        if (uri.scheme == "file") {
            return uri.lastPathSegment ?: "Document.pdf"
        }
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "Document.pdf"
    }

    fun getFileSize(context: Context, uri: Uri): Long {
        if (uri.scheme == "file") {
            return uri.path?.let { File(it).length() } ?: 0L
        }
        return runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) cursor.getLong(idx) else 0L
                } else 0L
            }
        }.getOrNull() ?: 0L
    }

    fun copyUriToCache(
        context: Context,
        uri: Uri,
        subdir: String = "docs",
        preferredName: String? = null
    ): File {
        val dir = File(context.cacheDir, subdir).apply { mkdirs() }
        val safeName = sanitizeFilename(preferredName ?: getDisplayName(context, uri))
        val hash = sha256Short(uri.toString())
        val out = File(dir, "${hash}_$safeName")
        val tmp = File(dir, "${out.name}.tmp")
        try {
            val stream = context.contentResolver.openInputStream(uri)
                ?: error("Unable to open input stream for selected file.")
            stream.use { input ->
                FileOutputStream(tmp).use { output ->
                    val copied = input.copyTo(output, bufferSize = 32 * 1024)
                    if (copied <= 0L) error("Selected file is empty.")
                }
            }
            if (out.exists()) out.delete()
            if (!tmp.renameTo(out)) {
                tmp.copyTo(out, overwrite = true)
                tmp.delete()
            }
            return out
        } catch (t: Throwable) {
            tmp.delete()
            throw t
        }
    }

    fun copyFileToUri(context: Context, source: File, destUri: Uri) {
        require(source.exists() && source.length() > 0L) { "Source file is missing or empty." }
        val stream = try {
            context.contentResolver.openOutputStream(destUri, "wt")
        } catch (_: UnsupportedOperationException) {
            context.contentResolver.openOutputStream(destUri, "w")
        } catch (_: IllegalArgumentException) {
            context.contentResolver.openOutputStream(destUri, "w")
        } ?: error("Unable to write to destination location.")
        stream.use { output ->
            source.inputStream().use { input ->
                input.copyTo(output, bufferSize = 32 * 1024)
            }
            output.flush()
        }
    }

    fun mimeTypeForExtension(ext: String): String = when (ext.lowercase(Locale.ROOT).trimStart('.')) {
        "pdf" -> "application/pdf"
        "txt", "md", "log" -> "text/plain"
        "csv" -> "text/csv"
        "html", "htm" -> "text/html"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        else -> "*/*"
    }

    fun stripCacheHashPrefix(fileName: String): String =
        fileName.replace(Regex("^[0-9a-f]{12}_"), "")

    fun shareFile(context: Context, file: File, mimeType: String = mimeTypeForExtension(file.extension)) {
        require(file.exists() && file.length() > 0L) { "File is missing or empty." }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val displayTitle = stripCacheHashPrefix(file.name)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, displayTitle)
            clipData = ClipData.newRawUri(displayTitle, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share $displayTitle"))
    }

    fun outputDir(context: Context): File =
        File(context.cacheDir, "outputs").apply { mkdirs() }

    fun tempWorkDir(context: Context): File =
        File(context.cacheDir, "work").apply { mkdirs() }

    fun sanitizeFilename(name: String): String {
        val cleaned = name
            .replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
            .replace("..", "_")
            .trim()
            .trimStart('.')
            .ifBlank { "output.pdf" }
        if (cleaned.length <= 120) return cleaned
        val ext = cleaned.substringAfterLast('.', missingDelimiterValue = "").take(12)
        return if (ext.isNotEmpty() && cleaned.contains('.')) {
            val baseLimit = (119 - ext.length).coerceAtLeast(12)
            "${cleaned.substringBeforeLast('.').take(baseLimit)}.$ext"
        } else {
            cleaned.take(120)
        }
    }

    fun sha256Short(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
        return digest.take(6).joinToString("") { "%02x".format(it) }
    }

    fun sha256File(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB")
        val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        return "${DecimalFormat(if (digitGroups == 0) "#" else "#.#").format(value)} ${units[digitGroups]}"
    }

    fun clearCache(context: Context, excludePaths: Set<String> = emptySet()): Long {
        var deleted = 0L
        val excluded = excludePaths.mapNotNull { runCatching { File(it).canonicalPath }.getOrNull() }.toSet()
        listOf("docs", "outputs", "work", "thumbs", "updates").forEach { name ->
            val dir = File(context.cacheDir, name)
            if (dir.exists()) {
                dir.walkBottomUp().forEach {
                    if (it.isFile) {
                        val canon = runCatching { it.canonicalPath }.getOrNull()
                        if (canon == null || canon !in excluded) {
                            deleted += it.length()
                            it.delete()
                        }
                    }
                }
            }
        }
        return deleted
    }
}
