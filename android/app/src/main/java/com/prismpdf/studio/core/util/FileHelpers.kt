package com.prismpdf.studio.core.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.DecimalFormat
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
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(out).use { output ->
                input.copyTo(output, bufferSize = 32 * 1024)
            }
        } ?: error("Unable to open input stream for $uri")
        return out
    }

    fun copyFileToUri(context: Context, source: File, destUri: Uri) {
        context.contentResolver.openOutputStream(destUri, "wt")?.use { output ->
            source.inputStream().use { input ->
                input.copyTo(output, bufferSize = 32 * 1024)
            }
        } ?: error("Unable to write to destination URI.")
    }

    fun shareFile(context: Context, file: File, mimeType: String = "application/pdf") {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share ${file.name}"))
    }

    fun outputDir(context: Context): File =
        File(context.cacheDir, "outputs").apply { mkdirs() }

    fun tempWorkDir(context: Context): File =
        File(context.cacheDir, "work").apply { mkdirs() }

    fun sanitizeFilename(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().ifBlank { "output.pdf" }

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

    fun clearCache(context: Context): Long {
        var deleted = 0L
        listOf("docs", "outputs", "work", "thumbs").forEach { name ->
            val dir = File(context.cacheDir, name)
            if (dir.exists()) {
                dir.walkBottomUp().forEach {
                    if (it.isFile) {
                        deleted += it.length()
                        it.delete()
                    }
                }
            }
        }
        return deleted
    }
}
