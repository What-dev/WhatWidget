package com.whatdev.whatwidget

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.whatdev.whatwidget.ui.WhatWidgetColors
import com.whatdev.whatwidget.ui.WhatWidgetShell
import io.github.libxposed.service.XposedService
import io.github.suqi8.coui.kmp.theme.COUITheme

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

            COUITheme(colors = colors.scheme) {
                WhatWidgetShell(
                    settings = settings,
                    service = service,
                    maxTorchStrength = maxTorchStrength,
                    colors = colors,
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
