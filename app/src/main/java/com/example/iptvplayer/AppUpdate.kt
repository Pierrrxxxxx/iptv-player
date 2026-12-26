package com.example.iptvplayer

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException

internal data class AppRelease(
    val version: String,
    val tagName: String,
    val name: String,
    val body: String,
    val htmlUrl: String,
    val apkUrl: String,
    val apkSize: Long,
    val prerelease: Boolean,
)

internal sealed interface UpdateUiState {
    data object Hidden : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(
        val currentVersion: String,
        val latestTag: String?,
    ) : UpdateUiState

    data class Available(val release: AppRelease) : UpdateUiState
    data class Downloading(
        val release: AppRelease,
        val progress: Int?,
    ) : UpdateUiState

    data class NeedsPermission(
        val release: AppRelease,
        val file: File,
    ) : UpdateUiState

    data class Error(val message: String) : UpdateUiState
}

internal class AppUpdateException(message: String) : Exception(message)

internal fun currentAppVersion(context: Context): String = try {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
} catch (e: Exception) {
    "0.0.0"
}

internal data class ParsedAppVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val prerelease: List<String>,
)

internal fun parseAppVersion(raw: String): ParsedAppVersion? {
    var text = raw.trim().removePrefix("v").removePrefix("V")
    val plusIndex = text.indexOf('+')
    if (plusIndex >= 0) text = text.substring(0, plusIndex)
    val dashIndex = text.indexOf('-')
    val core = if (dashIndex >= 0) text.substring(0, dashIndex) else text
    val prereleaseText = if (dashIndex >= 0) text.substring(dashIndex + 1) else ""
    val parts = core.split('.')
    if (parts.isEmpty() || parts.size > 3) return null
    val numbers = IntArray(3)
    for (index in parts.indices) {
        numbers[index] = parts[index].toIntOrNull() ?: return null
    }
    val pre = if (prereleaseText.isBlank()) {
        emptyList()
    } else {
        prereleaseText.split('.', '-').filter { it.isNotBlank() }
    }
    return ParsedAppVersion(numbers[0], numbers[1], numbers[2], pre)
}

internal fun compareAppVersions(a: String, b: String): Int {
    val pa = parseAppVersion(a)
    val pb = parseAppVersion(b)
    if (pa == null || pb == null) {
        return a.trim().compareTo(b.trim(), ignoreCase = true)
    }
    if (pa.major != pb.major) return pa.major.compareTo(pb.major)
    if (pa.minor != pb.minor) return pa.minor.compareTo(pb.minor)
    if (pa.patch != pb.patch) return pa.patch.compareTo(pb.patch)
    if (pa.prerelease.isEmpty() && pb.prerelease.isEmpty()) return 0
    if (pa.prerelease.isEmpty()) return 1
    if (pb.prerelease.isEmpty()) return -1

    val count = maxOf(pa.prerelease.size, pb.prerelease.size)
    for (index in 0 until count) {
        val left = pa.prerelease.getOrNull(index)
        val right = pb.prerelease.getOrNull(index)
        if (left == null) return -1
        if (right == null) return 1
        val leftNumber = left.toIntOrNull()
        val rightNumber = right.toIntOrNull()
        val comparison = when {
            leftNumber != null && rightNumber != null -> leftNumber.compareTo(rightNumber)
            leftNumber != null -> -1
            rightNumber != null -> 1
            else -> left.compareTo(right, ignoreCase = true)
        }
        if (comparison != 0) return comparison
    }
    return 0
}

internal fun isRemoteVersionNewer(currentVersion: String, remoteVersion: String): Boolean =
    compareAppVersions(remoteVersion, currentVersion) > 0

internal object AppUpdateChecker {
    private const val OWNER = "Pierrrxxxxx"
    private const val REPO = "iptv-player"
    private const val USER_AGENT = "IptvPlayer"

    suspend fun fetchLatestRelease(): AppRelease? = withContext(Dispatchers.IO) {
        val endpoint = "https://api.github.com/repos/$OWNER/$REPO/releases?per_page=30"
        val connection = try {
            URL(endpoint).openConnection() as HttpURLConnection
        } catch (e: Exception) {
            throw AppUpdateException("Tidak dapat membuka koneksi ke GitHub.")
        }
        connection.requestMethod = "GET"
        connection.connectTimeout = 15_000
        connection.readTimeout = 20_000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", USER_AGENT)
        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                throw AppUpdateException("GitHub API mengembalikan HTTP $status.")
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseReleases(body)
        } finally {
            connection.disconnect()
        }
    }

    private fun parseReleases(body: String): AppRelease? {
        try {
            val array = JSONArray(body)
            val releases = mutableListOf<AppRelease>()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                if (item.optBoolean("draft", false)) continue
                val tagName = item.optString("tag_name").trim()
                if (tagName.isEmpty()) continue
                val assets = item.optJSONArray("assets") ?: continue
                var apkUrl: String? = null
                var apkSize = 0L
                for (assetIndex in 0 until assets.length()) {
                    val asset = assets.optJSONObject(assetIndex) ?: continue
                    val assetName = asset.optString("name")
                    if (!assetName.endsWith(".apk", ignoreCase = true)) continue
                    apkUrl = asset.optString("browser_download_url").takeIf { it.isNotBlank() }
                    apkSize = asset.optLong("size", 0L)
                    if (apkUrl != null) break
                }
                if (apkUrl == null) continue
                val version = tagName.removePrefix("v").removePrefix("V")
                releases += AppRelease(
                    version = version,
                    tagName = tagName,
                    name = item.optString("name", tagName).ifBlank { tagName },
                    body = item.optString("body", "").trim(),
                    htmlUrl = item.optString("html_url", ""),
                    apkUrl = apkUrl,
                    apkSize = apkSize,
                    prerelease = item.optBoolean("prerelease", false),
                )
            }
            return releases.maxWithOrNull { a, b -> compareAppVersions(a.version, b.version) }
        } catch (e: JSONException) {
            throw AppUpdateException("Respons daftar rilis dari GitHub tidak valid.")
        }
    }

    suspend fun downloadApk(
        context: Context,
        release: AppRelease,
        onProgress: (Int?) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val directory = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(directory, "update.apk")
        if (target.exists()) target.delete()

        val connection = try {
            (URL(release.apkUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 30_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "*/*")
            }
        } catch (e: Exception) {
            throw AppUpdateException("Tidak dapat membuka koneksi download.")
        }

        try {
            val status = connection.responseCode
            if (status !in 200..299) {
                throw AppUpdateException("Download APK gagal (HTTP $status).")
            }
            val total = connection.contentLength.toLong()
            var downloaded = 0L
            var lastPercent = -1
            connection.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (total > 0) {
                            val percent = ((downloaded * 100) / total).toInt().coerceIn(0, 100)
                            if (percent != lastPercent) {
                                lastPercent = percent
                                withContext(Dispatchers.Main) { onProgress(percent) }
                            }
                        }
                    }
                }
            }
            if (target.length() <= 0L) {
                throw AppUpdateException("File APK hasil download kosong.")
            }
            withContext(Dispatchers.Main) { onProgress(100) }
            target
        } catch (e: CancellationException) {
            throw e
        } catch (e: AppUpdateException) {
            throw e
        } catch (e: Exception) {
            throw AppUpdateException("Gagal mengunduh APK update.")
        } finally {
            connection.disconnect()
        }
    }

    fun needsInstallPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    fun openInstaller(context: Context, file: File): Boolean = try {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        true
    } catch (e: Exception) {
        false
    }

    fun formatSize(bytes: Long): String? = if (bytes > 0L) {
        String.format(Locale.US, "%.2f MB", bytes / 1024.0 / 1024.0)
    } else {
        null
    }
}
