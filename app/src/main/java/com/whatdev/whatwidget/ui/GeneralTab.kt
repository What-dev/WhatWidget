package com.whatdev.whatwidget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whatdev.whatwidget.GridSize
import com.whatdev.whatwidget.LockScreenClockStyle
import com.whatdev.whatwidget.RootShell
import com.whatdev.whatwidget.WhatWidgetSettings
import com.whatdev.whatwidget.WhatWidgetSpec
import com.whatdev.whatwidget.WidgetAppearance
import io.github.libxposed.service.XposedService
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.SegmentButton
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

        SectionLabel("Lock Screen Widget Box")
        WidgetBoxSizeCard(
            settings = settings,
            colors = colors,
            onUpdateSettings = onUpdateSettings,
        )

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
private fun WidgetBoxSizeCard(
    settings: WhatWidgetSettings,
    colors: WhatWidgetColors,
    onUpdateSettings: (WhatWidgetSettings) -> Unit,
) {
    val styles = LockScreenClockStyle.entries
    var selectedStyle by remember { mutableStateOf(LockScreenClockStyle.START_VERTICAL) }
    val customSize = settings.containerSizes[selectedStyle.colorOsName]
    val effectiveRows = customSize?.rows ?: selectedStyle.defaultRows
    val effectiveCols = customSize?.cols ?: selectedStyle.defaultCols
    val rowOptions = (WhatWidgetSettings.MIN_GRID_ROWS..WhatWidgetSettings.MAX_GRID_ROWS).toList()
    val colOptions = (WhatWidgetSettings.MIN_GRID_COLS..WhatWidgetSettings.MAX_GRID_COLS).toList()

    fun updateSize(rows: Int, cols: Int) {
        val updated = settings.containerSizes.toMutableMap()
        updated[selectedStyle.colorOsName] = GridSize(rows, cols)
        onUpdateSettings(
            settings.copy(
                containerSizes = updated,
                containerSizesUpdatedAt = System.currentTimeMillis(),
            ),
        )
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Manually set the widget grid size per lock screen clock layout (anchored to the right side).",
                fontSize = 13.sp,
                color = colors.secondary,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (style in styles) {
                    val isSelected = style == selectedStyle
                    val override = settings.containerSizes[style.colorOsName]
                    val chipBg = when {
                        isSelected -> colors.accent
                        colors.dark -> Color(0xFF2A2A2A)
                        else -> Color(0xFFECEEEF)
                    }
                    val chipText = when {
                        isSelected -> Color.White
                        else -> colors.primary
                    }
                    val label = if (override != null) "${style.label} · ${override.label()}" else style.label
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(chipBg)
                            .clickable { selectedStyle = style }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = label,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected || override != null) FontWeight.Medium else FontWeight.Normal,
                            color = chipText,
                        )
                    }
                }
            }

            HorizontalDivider()

            Text(
                text = "Rows (${effectiveRows})",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = colors.primary,
            )
            SegmentButton(
                items = rowOptions.map { it.toString() },
                selectedIndex = (effectiveRows - WhatWidgetSettings.MIN_GRID_ROWS).coerceIn(0, rowOptions.lastIndex),
                onSelectedIndexChange = { idx -> updateSize(rowOptions[idx], effectiveCols) },
                modifier = Modifier.fillMaxWidth(),
            )

            Text(
                text = "Columns (${effectiveCols})",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = colors.primary,
            )
            SegmentButton(
                items = colOptions.map { it.toString() },
                selectedIndex = (effectiveCols - WhatWidgetSettings.MIN_GRID_COLS).coerceIn(0, colOptions.lastIndex),
                onSelectedIndexChange = { idx -> updateSize(effectiveRows, colOptions[idx]) },
                modifier = Modifier.fillMaxWidth(),
            )

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (customSize != null) {
                            "${selectedStyle.label}: ${customSize.label()} (custom)"
                        } else {
                            "${selectedStyle.label}: ${selectedStyle.defaultRows}×${selectedStyle.defaultCols} (default)"
                        },
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (customSize != null) colors.accent else colors.secondary,
                    )
                    if (settings.containerSizes.isNotEmpty()) {
                        Text(
                            text = "${settings.containerSizes.size} clock layout(s) customized",
                            fontSize = 12.sp,
                            color = colors.secondary,
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (customSize != null) {
                        Button(
                            onClick = {
                                val updated = settings.containerSizes.toMutableMap()
                                updated.remove(selectedStyle.colorOsName)
                                onUpdateSettings(
                                    settings.copy(
                                        containerSizes = updated,
                                        containerSizesUpdatedAt = System.currentTimeMillis(),
                                    ),
                                )
                            },
                        ) {
                            Text("Default", fontSize = 12.sp)
                        }
                    }
                    if (settings.containerSizes.size > 1) {
                        Button(
                            onClick = {
                                onUpdateSettings(
                                    settings.copy(
                                        containerSizes = emptyMap(),
                                        containerSizesUpdatedAt = System.currentTimeMillis(),
                                    ),
                                )
                            },
                        ) {
                            Text("Reset All", fontSize = 12.sp)
                        }
                    }
                }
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
