package com.prismpdf.studio.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.prismpdf.studio.BuildConfig
import com.prismpdf.studio.core.util.FileHelpers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseUpdateInfo(
    val latestVersion: String,
    val currentVersion: String,
    val hasUpdate: Boolean,
    val apkDownloadUrl: String?,
    val apkName: String?,
    val sha256DownloadUrl: String? = null,
    val releaseNotes: String,
    val htmlUrl: String
)

/**
 * Optional GitHub Releases updater checking for standalone Android `.apk` assets.
 * Enforces HTTPS, HTTP status validation, atomic download, SHA-256 integrity checks,
 * and Android 8+ install-unknown-apps checks. Runs only on explicit user action.
 */
object AppUpdater {
    private val json = Json { ignoreUnknownKeys = true }
    private val repoRegex = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")

    fun isValidRepo(repo: String): Boolean = repoRegex.matches(repo.trim())

    fun compareVersions(remote: String, current: String): Int {
        val cleanRemote = remote.trim().removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val cleanCurrent = current.trim().removePrefix("v").substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(cleanRemote.size, cleanCurrent.size)
        for (i in 0 until maxLen) {
            val a = cleanRemote.getOrElse(i) { 0 }
            val b = cleanCurrent.getOrElse(i) { 0 }
            if (a != b) return a.compareTo(b)
        }
        return 0
    }

    suspend fun checkForUpdates(repo: String): Result<ReleaseUpdateInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = repo.trim()
            require(isValidRepo(trimmed)) { "Invalid GitHub repository format (expected owner/repo)." }
            val url = URL("https://api.github.com/repos/$trimmed/releases/latest")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "PrismPDFStudio-Android/${BuildConfig.VERSION_NAME}")
            }
            val body = try {
                val code = conn.responseCode
                if (code !in 200..299) {
                    error("GitHub returned HTTP $code. Check repository visibility or rate limit.")
                }
                conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }

            val obj = json.parseToJsonElement(body).jsonObject
            val tag = obj["tag_name"]?.jsonPrimitive?.content.orEmpty()
            val notes = obj["body"]?.jsonPrimitive?.content.orEmpty()
            val htmlUrl = obj["html_url"]?.jsonPrimitive?.content.orEmpty()
            val assets = obj["assets"]?.jsonArray.orEmpty().map { it.jsonObject }
            val apkAsset = assets.firstOrNull { asset ->
                val name = asset["name"]?.jsonPrimitive?.content.orEmpty().lowercase()
                name.endsWith(".apk") && name.contains("universal")
            } ?: assets.firstOrNull { asset ->
                val name = asset["name"]?.jsonPrimitive?.content.orEmpty().lowercase()
                name.endsWith(".apk") && name.contains("arm64")
            } ?: assets.firstOrNull {
                val name = it["name"]?.jsonPrimitive?.content.orEmpty().lowercase()
                name.endsWith(".apk") && !name.contains("debug")
            } ?: assets.firstOrNull {
                it["name"]?.jsonPrimitive?.content.orEmpty().lowercase().endsWith(".apk")
            }

            val apkName = apkAsset?.get("name")?.jsonPrimitive?.content
            val shaAsset = apkName?.let { target ->
                assets.firstOrNull {
                    it["name"]?.jsonPrimitive?.content.equals("$target.sha256", ignoreCase = true)
                }
            }

            val current = BuildConfig.VERSION_NAME.substringBefore('-')
            ReleaseUpdateInfo(
                latestVersion = tag.removePrefix("v"),
                currentVersion = current,
                hasUpdate = compareVersions(tag, current) > 0,
                apkDownloadUrl = apkAsset?.get("browser_download_url")?.jsonPrimitive?.content,
                apkName = apkName,
                sha256DownloadUrl = shaAsset?.get("browser_download_url")?.jsonPrimitive?.content,
                releaseNotes = notes.take(600),
                htmlUrl = htmlUrl
            )
        }
    }

    suspend fun downloadAndInstallApk(
        context: Context,
        downloadUrl: String,
        apkName: String,
        sha256Url: String? = null,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val parsedUrl = URL(downloadUrl)
            require(parsedUrl.protocol.equals("https", ignoreCase = true)) {
                "Blocked insecure APK download (HTTPS required)."
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(permIntent) }
                error("Enable \"Install unknown apps\" for PrismPDF Studio, then tap install again.")
            }

            val outDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val outFile = File(outDir, FileHelpers.sanitizeFilename(apkName))
            val tmpFile = File(outDir, "${outFile.name}.tmp")
            val conn = (parsedUrl.openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 30000
                instanceFollowRedirects = true
            }
            try {
                val code = conn.responseCode
                if (code !in 200..299) error("Download failed (HTTP $code).")
                if (!conn.url.protocol.equals("https", ignoreCase = true)) {
                    error("Redirected to non-HTTPS URL; download aborted.")
                }
                val total = conn.contentLengthLong.coerceAtLeast(1L)
                var downloaded = 0L
                conn.inputStream.use { input ->
                    tmpFile.outputStream().use { output ->
                        val buf = ByteArray(16 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            output.write(buf, 0, n)
                            downloaded += n
                            onProgress((downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                        }
                    }
                }
                if (downloaded < 1024L) error("Downloaded APK is incomplete.")
            } catch (t: Throwable) {
                tmpFile.delete()
                throw t
            } finally {
                conn.disconnect()
            }

            // Verify SHA-256 integrity whenever release publishes a matching .sha256 sidecar
            if (!sha256Url.isNullOrBlank()) {
                val shaParsed = URL(sha256Url)
                require(shaParsed.protocol.equals("https", ignoreCase = true)) { "Checksum URL must use HTTPS." }
                val shaConn = (shaParsed.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                    instanceFollowRedirects = true
                }
                val expectedHash = try {
                    if (shaConn.responseCode in 200..299) {
                        shaConn.inputStream.bufferedReader().use { it.readText() }
                            .trim().split(Regex("\\s+")).firstOrNull()?.lowercase()
                    } else null
                } finally {
                    shaConn.disconnect()
                }
                if (!expectedHash.isNullOrBlank() && expectedHash.matches(Regex("^[0-9a-f]{64}$"))) {
                    val actualHash = FileHelpers.sha256File(tmpFile).lowercase()
                    if (actualHash != expectedHash) {
                        tmpFile.delete()
                        error("APK checksum verification failed. Please retry the download.")
                    }
                }
            }

            if (outFile.exists()) outFile.delete()
            if (!tmpFile.renameTo(outFile)) {
                tmpFile.copyTo(outFile, overwrite = true)
                tmpFile.delete()
            }

            val uri: Uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
            outFile
        }
    }
}
