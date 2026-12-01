package com.serhandemirel.googletvremote.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseInfo(
    val versionName: String,
    val tagName: String,
    val releaseNotes: String,
    val apkUrl: String,
    val apkName: String,
    val htmlUrl: String
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val currentVersion: String) : UpdateState
    data class UpdateAvailable(val release: ReleaseInfo, val currentVersion: String) : UpdateState
    data class Downloading(val release: ReleaseInfo, val progress: Float) : UpdateState
    data class ReadyToInstall(val release: ReleaseInfo, val apkFile: File) : UpdateState
    data class Error(val message: String) : UpdateState
}

/**
 * Compares dot-separated semantic version strings (with optional leading `v`/`V`).
 */
object VersionComparator {

    fun normalize(version: String): String =
        version.trim().removePrefix("v").removePrefix("V").trim()

    /**
     * Returns `true` if [remoteTag] represents a strictly newer version than [currentVersion].
     * Returns `false` if equal, older, or either version string is malformed.
     */
    fun isNewer(remoteTag: String, currentVersion: String): Boolean {
        val remoteSegments = parseSegments(remoteTag) ?: return false
        val currentSegments = parseSegments(currentVersion) ?: return false

        val maxLen = maxOf(remoteSegments.size, currentSegments.size)
        for (i in 0 until maxLen) {
            val r = remoteSegments.getOrElse(i) { 0 }
            val c = currentSegments.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }

    private fun parseSegments(raw: String): List<Int>? {
        val cleaned = normalize(raw)
        if (cleaned.isEmpty()) return null
        val core = cleaned.substringBefore('-').substringBefore('+')
        if (core.isEmpty()) return null
        val parts = core.split('.')
        val result = ArrayList<Int>(parts.size)
        for (part in parts) {
            if (part.isEmpty() || !part.all { it.isDigit() }) return null
            val num = part.toIntOrNull() ?: return null
            if (num < 0) return null
            result.add(num)
        }
        return result
    }
}

/**
 * Checks GitHub Releases for newer APK builds, downloads the APK to app cache with progress,
 * and creates Android `FileProvider` install intents.
 */
class AppUpdateManager(
    context: Context,
    private val repoOwner: String = "serhanco",
    private val repoName: String = "GoogleTVRemote"
) {
    private val appContext = context.applicationContext

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    fun getCurrentVersionName(): String {
        return try {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.packageManager.getPackageInfo(
                    appContext.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                appContext.packageManager.getPackageInfo(appContext.packageName, 0)
            }
            info.versionName?.takeIf { it.isNotBlank() } ?: FALLBACK_VERSION
        } catch (_: Exception) {
            FALLBACK_VERSION
        }
    }

    /**
     * Queries GitHub's `/releases/latest` API.
     * When [silent] is `true`, network/API errors leave [state] as [UpdateState.Idle] instead of
     * flashing an error banner on app startup.
     */
    suspend fun checkForUpdate(silent: Boolean = false) {
        val currentVersion = getCurrentVersionName()
        if (!silent) {
            _state.value = UpdateState.Checking
        }

        try {
            val release = withContext(Dispatchers.IO) {
                fetchLatestRelease()
            }
            if (release != null && VersionComparator.isNewer(release.tagName, currentVersion)) {
                _state.value = UpdateState.UpdateAvailable(
                    release = release,
                    currentVersion = currentVersion
                )
            } else if (!silent) {
                _state.value = UpdateState.UpToDate(currentVersion)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            if (silent) {
                if (_state.value is UpdateState.Checking) {
                    _state.value = UpdateState.Idle
                }
            } else {
                _state.value = UpdateState.Error(
                    e.message ?: "Güncelleme kontrol edilemedi"
                )
            }
        }
    }

    /**
     * Downloads the APK for [release] into `cacheDir/updates/<apkName>` and emits download progress.
     */
    suspend fun downloadUpdate(release: ReleaseInfo) {
        _state.value = UpdateState.Downloading(release = release, progress = 0f)
        try {
            val apkFile = withContext(Dispatchers.IO) {
                downloadApkToCache(release)
            }
            _state.value = UpdateState.ReadyToInstall(release = release, apkFile = apkFile)
        } catch (ce: CancellationException) {
            _state.value = UpdateState.Idle
            throw ce
        } catch (e: Exception) {
            _state.value = UpdateState.Error(
                e.message ?: "Güncelleme indirilemedi"
            )
        }
    }

    fun canInstallPackages(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
            appContext.packageManager.canRequestPackageInstalls()

    fun createUnknownSourcesSettingsIntent(): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${appContext.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun createInstallIntent(apkFile: File): Intent {
        val contentUri = FileProvider.getUriForFile(
            appContext,
            "${appContext.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun dismiss() {
        _state.value = UpdateState.Idle
    }

    private fun fetchLatestRelease(): ReleaseInfo? {
        val endpoint = "https://api.github.com/repos/$repoOwner/$repoName/releases/latest"
        val conn = openConnectionWithRedirects(endpoint, acceptHeader = "application/vnd.github+json")
        try {
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                return null
            }
            if (code !in 200..299) {
                throw IOException("GitHub API hatası (HTTP $code)")
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(body)
            val tagName = json.optString("tag_name", "").trim()
            if (tagName.isEmpty()) return null

            val assets = json.optJSONArray("assets") ?: return null
            var apkUrl: String? = null
            var apkName: String? = null
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "").trim()
                val downloadUrl = asset.optString("browser_download_url", "").trim()
                if (name.lowercase().endsWith(".apk") && downloadUrl.isNotEmpty()) {
                    apkName = name
                    apkUrl = downloadUrl
                    break
                }
            }
            if (apkUrl == null || apkName == null) return null

            return ReleaseInfo(
                versionName = VersionComparator.normalize(tagName),
                tagName = tagName,
                releaseNotes = json.optString("body", "").trim(),
                apkUrl = apkUrl,
                apkName = apkName,
                htmlUrl = json.optString("html_url", "").trim()
            )
        } finally {
            conn.disconnect()
        }
    }

    private fun downloadApkToCache(release: ReleaseInfo): File {
        val updatesDir = File(appContext.cacheDir, UPDATES_SUBDIR).apply { mkdirs() }
        val safeName = File(release.apkName).name.let {
            if (it.lowercase().endsWith(".apk")) it else "$it.apk"
        }
        val targetFile = File(updatesDir, safeName)
        val tempFile = File(updatesDir, "$safeName.tmp")
        if (tempFile.exists()) tempFile.delete()

        // Clean up older cached APKs
        updatesDir.listFiles()?.forEach { file ->
            if (file != targetFile && file != tempFile && file.name.endsWith(".apk")) {
                file.delete()
            }
        }

        val conn = openConnectionWithRedirects(release.apkUrl, acceptHeader = "application/octet-stream")
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IOException("APK indirme hatası (HTTP $code)")
            }
            val totalBytes = conn.contentLengthLong
            var downloadedBytes = 0L
            var lastReportedProgress = -1f

            BufferedInputStream(conn.inputStream).use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloadedBytes += read
                        if (totalBytes > 0L) {
                            val progress = (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                            if (progress - lastReportedProgress >= 0.01f || progress >= 1f) {
                                lastReportedProgress = progress
                                _state.value = UpdateState.Downloading(release, progress)
                            }
                        }
                    }
                    output.flush()
                }
            }

            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            return targetFile
        } catch (e: Exception) {
            if (tempFile.exists()) tempFile.delete()
            throw e
        } finally {
            conn.disconnect()
        }
    }

    private fun openConnectionWithRedirects(
        initialUrl: String,
        acceptHeader: String,
        maxRedirects: Int = 5
    ): HttpURLConnection {
        var currentUrl = initialUrl
        var redirects = 0
        while (true) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", acceptHeader)
                setRequestProperty("User-Agent", USER_AGENT)
            }
            val code = conn.responseCode
            if (code in REDIRECT_CODES && redirects < maxRedirects) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IOException("Redirect without Location header (HTTP $code)")
                }
                currentUrl = URL(URL(currentUrl), location).toString()
                redirects++
            } else {
                return conn
            }
        }
    }

    companion object {
        private const val FALLBACK_VERSION = "1.0.0"
        private const val USER_AGENT = "GoogleTVRemote-Android"
        private const val UPDATES_SUBDIR = "updates"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 30_000
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}
