package com.whatdev.whatwidget

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.whatdev.whatwidget.ui.WhatWidgetColors
import com.whatdev.whatwidget.ui.WhatWidgetShell
import io.github.libxposed.service.XposedService
import io.github.suqi8.coui.kmp.theme.COUITheme
import java.io.File

class MainActivity : ComponentActivity() {
    private val app get() = application as WhatWidgetApp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val maxTorchStrength = queryMaxTorchStrength()

        setContent {
            val dark = isSystemInDarkTheme()
            val colors = remember(dark) { WhatWidgetColors(dark) }
            var settings by remember { mutableStateOf(app.readState()) }
            var service by remember { mutableStateOf(app.service) }
            var updateState by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }
            var notifiedTag by rememberSaveable { mutableStateOf("") }
            var bannerDismissedTag by rememberSaveable { mutableStateOf("") }
            var pendingApk by remember { mutableStateOf<File?>(null) }

            val unknownSourcesLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult(),
            ) {
                val apk = pendingApk
                if (apk != null && packageManager.canRequestPackageInstalls()) {
                    pendingApk = null
                    UpdateManager.triggerStandardInstall(this@MainActivity, apk)
                }
            }

            fun installApkFile(apkFile: File) {
                when (UpdateManager.triggerStandardInstall(this@MainActivity, apkFile)) {
                    UpdateManager.InstallResult.LAUNCHED -> Unit
                    UpdateManager.InstallResult.NEEDS_UNKNOWN_SOURCES_PERMISSION -> {
                        pendingApk = apkFile
                        Toast.makeText(
                            this@MainActivity,
                            "Allow installing updates from WhatWidget to continue",
                            Toast.LENGTH_LONG,
                        ).show()
                        runCatching {
                            unknownSourcesLauncher.launch(
                                UpdateManager.buildUnknownSourcesSettingsIntent(this@MainActivity),
                            )
                        }
                    }
                    UpdateManager.InstallResult.FAILED -> {
                        Toast.makeText(
                            this@MainActivity,
                            "Could not launch Android package installer",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }

            fun runUpdateCheck(manual: Boolean) {
                UpdateManager.checkForUpdates(this@MainActivity) { next ->
                    updateState = next
                    when (next) {
                        is UpdateState.Available -> {
                            if (notifiedTag != next.release.tagName) {
                                notifiedTag = next.release.tagName
                                Toast.makeText(
                                    this@MainActivity,
                                    "Update ${next.release.tagName} available — open About to install",
                                    Toast.LENGTH_LONG,
                                ).show()
                            }
                        }
                        is UpdateState.UpToDate -> {
                            if (manual) {
                                Toast.makeText(
                                    this@MainActivity,
                                    "WhatWidget is up to date (v${next.currentVersion})",
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        }
                        is UpdateState.Error -> {
                            if (manual) {
                                Toast.makeText(this@MainActivity, next.message, Toast.LENGTH_SHORT).show()
                            }
                        }
                        else -> Unit
                    }
                }
            }

            LaunchedEffect(Unit) {
                runUpdateCheck(manual = false)
            }

            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = if (dark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (dark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    },
                )
                onDispose {}
            }

            DisposableEffect(app) {
                val listener: (XposedService?) -> Unit = { svc ->
                    runOnUiThread { service = svc }
                }
                app.addListener(listener)
                onDispose { app.removeListener(listener) }
            }

            val scopeCallback = remember {
                object : XposedService.OnScopeEventListener {
                    override fun onScopeRequestApproved(approved: List<String>) {
                        runOnUiThread {
                            service = app.service
                            Toast.makeText(this@MainActivity, "Scope approved", Toast.LENGTH_SHORT).show()
                        }
                    }

                    override fun onScopeRequestFailed(message: String) {
                        runOnUiThread {
                            Toast.makeText(this@MainActivity, "Scope request failed: $message", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }

            val activeRelease = when (val s = updateState) {
                is UpdateState.Available -> s.release
                is UpdateState.ReadyToInstall -> s.release
                else -> null
            }
            val showUpdateBanner = activeRelease != null && bannerDismissedTag != activeRelease.tagName

            COUITheme(colors = colors.scheme) {
                WhatWidgetShell(
                    settings = settings,
                    service = service,
                    maxTorchStrength = maxTorchStrength,
                    colors = colors,
                    updateState = updateState,
                    showUpdateBanner = showUpdateBanner,
                    onDismissUpdateBanner = {
                        activeRelease?.let { bannerDismissedTag = it.tagName }
                    },
                    onCheckForUpdates = { runUpdateCheck(manual = true) },
                    onSwitchBuildVariant = { wantDebug ->
                        UpdateManager.fetchAndDownloadVariant(
                            context = this@MainActivity,
                            wantDebug = wantDebug,
                            onState = { updateState = it },
                            onReady = { apkFile -> installApkFile(apkFile) },
                        )
                    },
                    onStartUpdate = {
                        when (val current = updateState) {
                            is UpdateState.Available -> {
                                UpdateManager.downloadUpdate(
                                    context = this@MainActivity,
                                    release = current.release,
                                    onState = { updateState = it },
                                    onReady = { apkFile -> installApkFile(apkFile) },
                                )
                            }
                            is UpdateState.ReadyToInstall -> {
                                installApkFile(current.apkFile)
                            }
                            is UpdateState.Error -> {
                                val rel = current.release
                                if (rel != null) {
                                    UpdateManager.downloadUpdate(
                                        context = this@MainActivity,
                                        release = rel,
                                        onState = { updateState = it },
                                        onReady = { apkFile -> installApkFile(apkFile) },
                                    )
                                } else {
                                    runUpdateCheck(manual = true)
                                }
                            }
                            else -> runUpdateCheck(manual = true)
                        }
                    },
                    onUpdateSettings = { updated ->
                        settings = updated
                        app.saveState(updated)
                    },
                    onRequestScope = {
                        service?.requestScope(listOf(WhatWidgetSpec.SYSTEM_UI, WhatWidgetSpec.EDITOR), scopeCallback)
                    },
                    onToast = { msg ->
                        Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                    },
                )
            }
        }
    }

    private fun queryMaxTorchStrength(): Int = runCatching {
        val mgr = getSystemService(CameraManager::class.java) ?: return 1
        val rearId = mgr.cameraIdList.firstOrNull { id ->
            val chars = mgr.getCameraCharacteristics(id)
            chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: mgr.cameraIdList.firstOrNull { id ->
            mgr.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return 1
        (mgr.getCameraCharacteristics(rearId).get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1)
            .coerceAtLeast(1)
    }.getOrDefault(1)
}
