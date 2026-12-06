package com.whatdev.whatwidget

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

internal data class ReleaseInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val notes: String,
    val apkName: String,
    val apkUrl: String,
    val htmlUrl: String,
)

internal sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val currentVersion: String) : UpdateState
    data class Available(val release: ReleaseInfo) : UpdateState
    data class Downloading(val release: ReleaseInfo, val progressPercent: Int) : UpdateState
    data class ReadyToInstall(val release: ReleaseInfo, val apkFile: File) : UpdateState
    data class Error(val message: String, val release: ReleaseInfo? = null) : UpdateState
}

/**
 * Checks GitHub Releases for newer WhatWidget versions, downloads the matching APK (release vs
 * debug) into the app cache, and launches the standard Android system package installer.
 */
internal object UpdateManager {
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "WhatWidget-Updater").apply { isDaemon = true }
    }

    enum class InstallResult {
        LAUNCHED,
        NEEDS_UNKNOWN_SOURCES_PERMISSION,
        FAILED,
    }

    fun installedVersionName(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: WhatWidgetSpec.VERSION
    }.getOrDefault(WhatWidgetSpec.VERSION)

    fun isDebugBuild(context: Context): Boolean =
        (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

    fun checkForUpdates(context: Context, onState: (UpdateState) -> Unit) {
        val appContext = context.applicationContext
        val currentVersion = installedVersionName(appContext)
        val wantDebug = isDebugBuild(appContext)

        onState(UpdateState.Checking)
        io.execute {
            val nextState = runCatching {
                val release = fetchLatestRelease(wantDebug = wantDebug, allowFallback = true)
                if (release != null && isNewerVersion(release.versionName, currentVersion)) {
                    UpdateState.Available(release)
                } else {
                    cleanCachedApks(appContext)
                    UpdateState.UpToDate(currentVersion)
                }
            }.getOrElse { err ->
                UpdateState.Error(err.message ?: "Could not reach GitHub Releases")
            }
            main.post { onState(nextState) }
        }
    }

    fun fetchAndDownloadVariant(
        context: Context,
        wantDebug: Boolean,
        onState: (UpdateState) -> Unit,
        onReady: (File) -> Unit,
    ) {
        val appContext = context.applicationContext
        onState(UpdateState.Checking)
        io.execute {
            runCatching {
                fetchLatestRelease(wantDebug = wantDebug, allowFallback = false)
                    ?: error("No ${if (wantDebug) "debug" else "release"} APK found in the latest GitHub Release")
            }.onSuccess { release ->
                main.post {
                    downloadUpdate(
                        context = appContext,
                        release = release,
                        onState = onState,
                        onReady = onReady,
                    )
                }
            }.onFailure { err ->
                main.post {
                    onState(UpdateState.Error(err.message ?: "Could not reach GitHub Releases"))
                }
            }
        }
    }

    private fun fetchLatestRelease(wantDebug: Boolean, allowFallback: Boolean): ReleaseInfo? {
        val jsonText = fetchText(WhatWidgetSpec.LATEST_RELEASE_API_URL)
        val json = JSONObject(jsonText)
        val tagName = json.optString("tag_name", "").trim()
        if (tagName.isEmpty()) error("No release tag found")

        val remoteVersion = tagName.removePrefix("v").removePrefix("V").trim()
        val title = json.optString("name", tagName).ifBlank { tagName }
        val notes = json.optString("body", "").trim()
        val htmlUrl = json.optString("html_url", WhatWidgetSpec.RELEASES_URL)

        val assets = json.optJSONArray("assets")
        var chosenName: String? = null
        var chosenUrl: String? = null
        var fallbackName: String? = null
        var fallbackUrl: String? = null

        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val url = asset.optString("browser_download_url", "")
                if (!name.endsWith(".apk", ignoreCase = true) || url.isBlank()) continue
                if (fallbackUrl == null) {
                    fallbackName = name
                    fallbackUrl = url
                }
                val lower = name.lowercase()
                val matchesVariant = if (wantDebug) {
                    "debug" in lower
                } else {
                    "release" in lower || "debug" !in lower
                }
                if (matchesVariant && chosenUrl == null) {
                    chosenName = name
                    chosenUrl = url
                }
            }
        }

        val finalName = chosenName ?: if (allowFallback) fallbackName else null
        val finalUrl = chosenUrl ?: if (allowFallback) fallbackUrl else null
        if (finalName == null || finalUrl == null) return null

        return ReleaseInfo(
            tagName = tagName,
            versionName = remoteVersion,
            title = title,
            notes = notes,
            apkName = finalName,
            apkUrl = finalUrl,
            htmlUrl = htmlUrl,
        )
    }

    fun downloadUpdate(
        context: Context,
        release: ReleaseInfo,
        onState: (UpdateState) -> Unit,
        onReady: (File) -> Unit,
    ) {
        val appContext = context.applicationContext
        onState(UpdateState.Downloading(release, 0))
        io.execute {
            runCatching {
                val updatesDir = File(appContext.cacheDir, "updates").apply { mkdirs() }
                updatesDir.listFiles()?.forEach { it.delete() }
                val targetFile = File(updatesDir, release.apkName.replace(Regex("[^A-Za-z0-9._-]"), "_"))

                val conn = openFollowingRedirects(release.apkUrl, accept = "application/octet-stream")
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) error("HTTP $code while downloading update")
                    val totalBytes = conn.contentLengthLong
                    conn.inputStream.use { input ->
                        FileOutputStream(targetFile).use { output ->
                            val buffer = ByteArray(16 * 1024)
                            var downloaded = 0L
                            var lastReported = -1
                            while (true) {
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                if (totalBytes > 0L) {
                                    val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                    if (pct != lastReported) {
                                        lastReported = pct
                                        main.post { onState(UpdateState.Downloading(release, pct)) }
                                    }
                                }
                            }
                            output.fd.sync()
                        }
                    }
                } finally {
                    conn.disconnect()
                }
                if (!targetFile.exists() || targetFile.length() == 0L) {
                    error("Downloaded APK was empty")
                }
                targetFile
            }.onSuccess { apkFile ->
                main.post {
                    onState(UpdateState.ReadyToInstall(release, apkFile))
                    onReady(apkFile)
                }
            }.onFailure { err ->
                main.post {
                    onState(UpdateState.Error(err.message ?: "Download failed", release))
                }
            }
        }
    }

    fun triggerStandardInstall(context: Context, apkFile: File): InstallResult {
        if (!apkFile.exists()) return InstallResult.FAILED
        if (!context.packageManager.canRequestPackageInstalls()) {
            return InstallResult.NEEDS_UNKNOWN_SOURCES_PERMISSION
        }
        return runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            InstallResult.LAUNCHED
        }.getOrElse { InstallResult.FAILED }
    }

    fun buildUnknownSourcesSettingsIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        )

    private fun cleanCachedApks(context: Context) {
        runCatching {
            File(context.cacheDir, "updates").listFiles()?.forEach { it.delete() }
        }
    }

    private fun fetchText(urlString: String): String {
        val conn = openFollowingRedirects(urlString, accept = "application/vnd.github+json")
        return try {
            val code = conn.responseCode
            if (code !in 200..299) error("GitHub API returned HTTP $code")
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun openFollowingRedirects(urlString: String, accept: String): HttpURLConnection {
        var currentUrl = urlString
        repeat(6) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = true
                connectTimeout = 12_000
                readTimeout = 20_000
                requestMethod = "GET"
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", "WhatWidget/${WhatWidgetSpec.VERSION}")
            }
            val code = conn.responseCode
            if (code in intArrayOf(301, 302, 303, 307, 308)) {
                val loc = conn.getHeaderField("Location")
                conn.disconnect()
                if (loc.isNullOrBlank()) error("Redirect missing Location header")
                currentUrl = URL(URL(currentUrl), loc).toString()
            } else {
                return conn
            }
        }
        error("Too many redirects")
    }

    internal fun isNewerVersion(remote: String, local: String): Boolean {
        val rCore = remote.substringBefore('-').substringBefore('+')
        val lCore = local.substringBefore('-').substringBefore('+')
        val rParts = rCore.split('.').map { it.toIntOrNull() ?: 0 }
        val lParts = lCore.split('.').map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val rv = rParts.getOrElse(i) { 0 }
            val lv = lParts.getOrElse(i) { 0 }
            if (rv != lv) return rv > lv
        }
        // Same numeric version: a stable release is newer than a pre-release (-beta, -rc, etc.).
        val rPre = '-' in remote
        val lPre = '-' in local
        return !rPre && lPre
    }
}
