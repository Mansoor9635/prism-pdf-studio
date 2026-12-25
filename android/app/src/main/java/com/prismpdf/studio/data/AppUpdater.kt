package com.prismpdf.studio.data

import android.content.Context
import android.content.Intent
import android.net.Uri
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
    val releaseNotes: String,
    val htmlUrl: String
)

/**
 * Optional GitHub Releases updater checking for standalone Android `.apk` assets.
 * Runs only on explicit user request (or opt-in toggle); zero tracking or analytics.
 */
object AppUpdater {
    private val json = Json { ignoreUnknownKeys = true }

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
            require(repo.contains("/")) { "Invalid GitHub repository format (expected owner/repo)." }
            val url = URL("https://api.github.com/repos/${repo.trim()}/releases/latest")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "PrismPDFStudio-Android/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code != 200) {
                error("GitHub returned HTTP $code. Check repository visibility or rate limit.")
            }
            val body = conn.inputStream.bufferedReader().readText()
            conn.disconnect()

            val obj = json.parseToJsonElement(body).jsonObject
            val tag = obj["tag_name"]?.jsonPrimitive?.content.orEmpty()
            val notes = obj["body"]?.jsonPrimitive?.content.orEmpty()
            val htmlUrl = obj["html_url"]?.jsonPrimitive?.content.orEmpty()
            val assets = obj["assets"]?.jsonArray.orEmpty()
            val apkAsset = assets
                .map { it.jsonObject }
                .firstOrNull { asset ->
                    val name = asset["name"]?.jsonPrimitive?.content.orEmpty().lowercase()
                    name.endsWith(".apk") && (name.contains("universal") || name.contains("arm64") || !name.contains("debug"))
                } ?: assets.map { it.jsonObject }.firstOrNull {
                    it["name"]?.jsonPrimitive?.content.orEmpty().lowercase().endsWith(".apk")
                }

            val current = BuildConfig.VERSION_NAME.substringBefore('-')
            ReleaseUpdateInfo(
                latestVersion = tag.removePrefix("v"),
                currentVersion = current,
                hasUpdate = compareVersions(tag, current) > 0,
                apkDownloadUrl = apkAsset?.get("browser_download_url")?.jsonPrimitive?.content,
                apkName = apkAsset?.get("name")?.jsonPrimitive?.content,
                releaseNotes = notes.take(600),
                htmlUrl = htmlUrl
            )
        }
    }

    suspend fun downloadAndInstallApk(
        context: Context,
        downloadUrl: String,
        apkName: String,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val outDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val outFile = File(outDir, FileHelpers.sanitizeFilename(apkName))
            val conn = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 30000
                instanceFollowRedirects = true
            }
            val total = conn.contentLengthLong.coerceAtLeast(1L)
            var downloaded = 0L
            conn.inputStream.use { input ->
                outFile.outputStream().use { output ->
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
            conn.disconnect()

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
