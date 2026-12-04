package com.whatdev.whatwidget.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whatdev.whatwidget.RootShell
import com.whatdev.whatwidget.WhatWidgetSettings
import com.whatdev.whatwidget.WhatWidgetSpec
import com.whatdev.whatwidget.WidgetAppearance
import io.github.libxposed.service.XposedService
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.window.WindowDialog

@Composable
internal fun GeneralTab(
    settings: WhatWidgetSettings,
    service: XposedService?,
    maxTorchStrength: Int,
    colors: WhatWidgetColors,
    bottomInset: Dp,
    onUpdateSettings: (WhatWidgetSettings) -> Unit,
    onRequestScope: () -> Unit,
    onToast: (String) -> Unit,
) {
    var confirmRestart by remember { mutableStateOf(false) }
    var showRootRequired by remember { mutableStateOf(false) }
    var restarting by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomInset + 20.dp)),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "WhatWidget",
            fontSize = 30.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.primary,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        )

        ModuleStatusCard(service, colors, onRequestScope)

        WidgetPreviewBanner(
            settings = settings,
            maxTorchStrength = maxTorchStrength,
            colors = colors,
        )

        SectionLabel("Default Appearance")
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Applies to all widgets unless overridden individually in the Widgets tab.",
                    fontSize = 13.sp,
                    color = colors.secondary,
                )
                AppearanceEditor(
                    appearance = settings.globalAppearance,
                    colors = colors,
                    onChange = { updated -> onUpdateSettings(settings.copy(globalAppearance = updated)) },
                )
            }
        }

        SectionLabel("System & Maintenance")
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                    SettingSwitchRow(
                        title = "Lock Screen Long-Press Menu",
                        subtitle = "Press and hold on the lock screen to show a quick shortcut to Home screen & Style",
                        checked = settings.lockScreenLongPressMenu,
                        colors = colors,
                        onCheckedChange = { enabled ->
                            onUpdateSettings(settings.copy(lockScreenLongPressMenu = enabled))
                        },
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "Restart System UI",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.primary,
                        )
                        Text(
                            "Reload lock screen hooks immediately (requires root access)",
                            fontSize = 12.sp,
                            color = colors.secondary,
                        )
                    }
                    Button(
                        enabled = !restarting,
                        onClick = { confirmRestart = true },
                    ) {
                        Text(if (restarting) "Restarting…" else "Restart", fontSize = 13.sp)
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Reset Defaults", fontSize = 15.sp, fontWeight = FontWeight.Medium, color = colors.primary)
                        Text(
                            "Restore Stock ColorOS Glass & default white colors",
                            fontSize = 12.sp,
                            color = colors.secondary,
                        )
                    }
                    Button(
                        onClick = {
                            onUpdateSettings(settings.copy(globalAppearance = WidgetAppearance()))
                        },
                    ) {
                        Text("Reset", fontSize = 13.sp)
                    }
                }
            }
        }
    }

    if (confirmRestart) {
        WindowDialog(
            show = true,
            title = "Restart System UI?",
            summary = "Your screen will briefly blink while System UI reloads. Root access will be requested if WhatWidget doesn't have it yet.",
            onDismissRequest = { confirmRestart = false },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction("Cancel") { confirmRestart = false },
                positive = DialogButtonBarAction("Restart") {
                    confirmRestart = false
                    restarting = true
                    RootShell.restartSystemUi { result ->
                        restarting = false
                        when (result) {
                            RootShell.Result.SUCCESS -> onToast("System UI restarted")
                            RootShell.Result.ROOT_DENIED -> showRootRequired = true
                            RootShell.Result.FAILED -> onToast("Could not restart System UI")
                        }
                    }
                },
            )
        }
    }

    if (showRootRequired) {
        WindowDialog(
            show = true,
            title = "Root Access Required",
            summary = "WhatWidget needs root permission to restart System UI. Grant superuser access to WhatWidget in KernelSU or Magisk Manager, then try again.",
            onDismissRequest = { showRootRequired = false },
        ) {
            Button(
                onClick = { showRootRequired = false },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("OK")
            }
        }
    }
}

@Composable
private fun ModuleStatusCard(
    service: XposedService?,
    colors: WhatWidgetColors,
    onRequestScope: () -> Unit,
) {
    val scope = if (service != null) runCatching { service.scope }.getOrDefault(emptyList()) else emptyList()
    val missing = listOf(WhatWidgetSpec.SYSTEM_UI, WhatWidgetSpec.EDITOR).filter { it !in scope }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (service == null) {
                Text("Module Not Active", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = colors.warningText)
                Text(
                    "Enable WhatWidget in LSPosed with System UI and Wallpapers & Style in scope, then reboot.",
                    fontSize = 13.sp,
                    color = colors.secondary,
                )
            } else {
                Text(
                    text = if (missing.isEmpty()) "Active & Synced" else "Active — Missing Scope",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (missing.isEmpty()) colors.okText else colors.warningText,
                )
                Text(
                    text = "${service.frameworkName} ${service.frameworkVersion} · API ${service.apiVersion}",
                    fontSize = 13.sp,
                    color = colors.secondary,
                )
                if (missing.isNotEmpty()) {
                    Text(
                        text = "Missing: ${missing.joinToString()}",
                        fontSize = 13.sp,
                        color = colors.warningText,
                    )
                    Button(onClick = onRequestScope) {
                        Text("Request Scope")
                    }
                }
            }
        }
    }
}
