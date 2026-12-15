package com.example.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

data class GitHubReleaseInfo(
    val tagName: String,
    val releaseName: String,
    val body: String,
    val htmlUrl: String,
    val apkDownloadUrl: String?,
    val apkFileName: String?,
    val apkSizeBytes: Long,
    val publishedAt: String,
    val updateAvailable: Boolean
)

/**
 * Self-hosted in-app updater powered by GitHub Releases API (no Play Store required).
 * Checks https://api.github.com/repos/{owner}/{repo}/releases/latest, compares semantic
 * version tags against BuildConfig.VERSION_NAME, downloads the .apk asset to cache,
 * and launches Android's PackageInstaller via FileProvider.
 */
class GitHubUpdater(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
) {
    suspend fun checkLatestRelease(repoSlug: String): Result<GitHubReleaseInfo> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleaned = sanitizeRepoSlug(repoSlug)
                require(cleaned.contains("/") && cleaned.split("/").size == 2) {
                    "Enter your GitHub repository as owner/repo (e.g. myshop/printdesk)."
                }
                val request = Request.Builder()
                    .url("https://api.github.com/repos/$cleaned/releases/latest")
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "PrintDesk-Android/${BuildConfig.VERSION_NAME}")
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (response.code == 404) {
                        error("No published GitHub Release found for '$cleaned' yet.")
                    }
                    if (!response.isSuccessful) {
                        error("GitHub Releases API returned HTTP ${response.code}")
                    }
                    val json = JSONObject(raw)
                    val tag = json.optString("tag_name", "v1.0.0")
                    val name = json.optString("name", tag).ifBlank { tag }
                    val notes = json.optString("body", "").trim()
                    val htmlUrl = json.optString("html_url", "https://github.com/$cleaned/releases")
                    val publishedAt = json.optString("published_at", "")
                    val assets = json.optJSONArray("assets") ?: JSONArray()

                    var apkUrl: String? = null
                    var apkName: String? = null
                    var apkSize = 0L
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val assetName = asset.optString("name", "")
                        if (assetName.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = asset.optString("browser_download_url", "")
                            apkName = assetName
                            apkSize = asset.optLong("size", 0L)
                            break
                        }
                    }

                    GitHubReleaseInfo(
                        tagName = tag,
                        releaseName = name,
                        body = notes.ifBlank { "Bug fixes and PrintDesk improvements." },
                        htmlUrl = htmlUrl,
                        apkDownloadUrl = apkUrl?.takeIf { it.startsWith("https://") },
                        apkFileName = apkName,
                        apkSizeBytes = apkSize,
                        publishedAt = publishedAt,
                        updateAvailable = isNewerVersion(tag, BuildConfig.VERSION_NAME)
                    )
                }
            }
        }

    suspend fun downloadApk(
        context: Context,
        downloadUrl: String,
        fileName: String,
        onProgress: (Float) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(downloadUrl.startsWith("https://")) { "Only HTTPS APK downloads are allowed." }
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val safeName = fileName.replace(Regex("[^a-zA-Z0-9._\\-]"), "_").ifBlank { "printdesk_update.apk" }
            val targetFile = File(updatesDir, safeName)

            val request = Request.Builder()
                .url(downloadUrl)
                .header("User-Agent", "PrintDesk-Android/${BuildConfig.VERSION_NAME}")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("APK download failed (HTTP ${response.code})")
                val body = response.body ?: error("Empty APK response body")
                val totalBytes = body.contentLength()
                body.byteStream().use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(8 * 1024)
                        var downloaded = 0L
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0L) {
                                onProgress((downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                        output.flush()
                    }
                }
            }
            onProgress(1f)
            targetFile
        }
    }

    fun launchApkInstaller(context: Context, apkFile: File): Result<Unit> = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(permIntent)
            error("Allow 'Install unknown apps' for PrintDesk, then tap Install APK again.")
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
    }

    companion object {
        fun sanitizeRepoSlug(raw: String): String {
            return raw.trim()
                .removePrefix("https://github.com/")
                .removePrefix("http://github.com/")
                .removePrefix("github.com/")
                .trim('/')
        }

        fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
            val remoteParts = remoteTag.trimStart('v', 'V').split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
            val localParts = currentVersion.trimStart('v', 'V').split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
            val maxLen = maxOf(remoteParts.size, localParts.size)
            for (i in 0 until maxLen) {
                val r = remoteParts.getOrElse(i) { 0 }
                val l = localParts.getOrElse(i) { 0 }
                if (r > l) return true
                if (r < l) return false
            }
            return false
        }
    }
}
