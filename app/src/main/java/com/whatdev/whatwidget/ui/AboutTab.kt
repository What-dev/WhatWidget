package com.whatdev.whatwidget.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whatdev.whatwidget.R
import com.whatdev.whatwidget.UpdateManager
import com.whatdev.whatwidget.UpdateState
import com.whatdev.whatwidget.WhatWidgetSpec
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.window.WindowDialog

@Composable
internal fun AboutTab(
    colors: WhatWidgetColors,
    bottomInset: Dp,
    updateState: UpdateState,
    onCheckForUpdates: () -> Unit,
    onSwitchBuildVariant: (Boolean) -> Unit,
    onStartUpdate: () -> Unit,
) {
    val context = LocalContext.current
    val isDebugBuild = remember(context) { UpdateManager.isDebugBuild(context) }
    var debugToggleChecked by remember { mutableStateOf(isDebugBuild) }
    var pendingSwitchToDebug by remember { mutableStateOf<Boolean?>(null) }

    LaunchedEffect(updateState) {
        if (pendingSwitchToDebug == null && (updateState is UpdateState.Error || updateState is UpdateState.UpToDate)) {
            debugToggleChecked = isDebugBuild
        }
    }

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomInset + 20.dp)),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "About",
            fontSize = 30.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.primary,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_whatwidget),
                    contentDescription = "WhatWidget",
                    modifier = Modifier.size(60.dp).clip(SquircleShape(16.dp)),
                )
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = WhatWidgetSpec.GROUP_LABEL,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                    )
                    Text(
                        text = "Version ${WhatWidgetSpec.VERSION} · ${WhatWidgetSpec.PACKAGE}",
                        fontSize = 13.sp,
                        color = colors.secondary,
                    )
                    Text(
                        text = "Custom lock screen widgets for ColorOS 17",
                        fontSize = 13.sp,
                        color = colors.secondary,
                    )
                }
            }
        }

        SectionLabel("App Updates")
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (updateState) {
                    UpdateState.Idle,
                    UpdateState.Checking,
                    -> {
                        Text(
                            text = "Checking for updates…",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.primary,
                        )
                        Text(
                            text = "Querying GitHub Releases for the latest version",
                            fontSize = 13.sp,
                            color = colors.secondary,
                        )
                    }
                    is UpdateState.UpToDate -> {
                        Text(
                            text = "Up to date · v${updateState.currentVersion}",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.okText,
                        )
                        Text(
                            text = "You're running the latest WhatWidget release.",
                            fontSize = 13.sp,
                            color = colors.secondary,
                        )
                        Button(
                            onClick = onCheckForUpdates,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Check for Updates")
                        }
                    }
                    is UpdateState.Available -> {
                        val rel = updateState.release
                        Text(
                            text = "Update available · ${rel.tagName}",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.accent,
                        )
                        if (rel.notes.isNotBlank()) {
                            Text(
                                text = rel.notes,
                                fontSize = 13.sp,
                                color = colors.secondary,
                                maxLines = 6,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            Text(
                                text = "Ready to download ${rel.apkName}",
                                fontSize = 13.sp,
                                color = colors.secondary,
                            )
                        }
                        Button(
                            onClick = onStartUpdate,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Update to ${rel.tagName}")
                        }
                    }
                    is UpdateState.Downloading -> {
                        val pct = updateState.progressPercent.coerceIn(0, 100)
                        Text(
                            text = "Downloading ${updateState.release.tagName}… $pct%",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.primary,
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(colors.divider),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction = (pct / 100f).coerceIn(0.03f, 1f))
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(colors.accent),
                            )
                        }
                    }
                    is UpdateState.ReadyToInstall -> {
                        val rel = updateState.release
                        Text(
                            text = "Downloaded ${rel.tagName}",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.okText,
                        )
                        Text(
                            text = "Tap below to open the Android system update prompt.",
                            fontSize = 13.sp,
                            color = colors.secondary,
                        )
                        Button(
                            onClick = onStartUpdate,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Install ${rel.tagName}")
                        }
                    }
                    is UpdateState.Error -> {
                        Text(
                            text = "Update check failed",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.warningText,
                        )
                        Text(
                            text = updateState.message,
                            fontSize = 13.sp,
                            color = colors.secondary,
                        )
                        Button(
                            onClick = onStartUpdate,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(if (updateState.release != null) "Retry Download" else "Try Again")
                        }
                    }
                }
                HorizontalDivider()
                SettingSwitchRow(
                    title = "Debug build",
                    subtitle = if (isDebugBuild) {
                        "Currently running Debug · toggle off to switch to Release"
                    } else {
                        "Currently running Release · toggle on to switch to Debug"
                    },
                    checked = debugToggleChecked,
                    enabled = updateState !is UpdateState.Checking && updateState !is UpdateState.Downloading,
                    colors = colors,
                    onCheckedChange = { targetDebug ->
                        if (targetDebug != isDebugBuild) {
                            debugToggleChecked = targetDebug
                            pendingSwitchToDebug = targetDebug
                        } else {
                            debugToggleChecked = isDebugBuild
                        }
                    },
                )
            }
        }

        SectionLabel("Repository & Releases")
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                AboutRow(
                    title = "GitHub · What-dev/WhatWidget",
                    subtitle = "github.com/What-dev/WhatWidget",
                    colors = colors,
                    onClick = { openUrl(WhatWidgetSpec.GITHUB_URL) },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                AboutRow(
                    title = "Releases & Downloads",
                    subtitle = "View release notes & APKs on GitHub",
                    colors = colors,
                    onClick = { openUrl(WhatWidgetSpec.RELEASES_URL) },
                )
            }
        }

        SectionLabel("Credits & Open Source")
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                AboutRow(
                    title = "immorgue/immo.yamada",
                    subtitle = "ColorOS 17 lock screen widget pipeline & Pantanal hook architecture",
                    colors = colors,
                    onClick = { openUrl("https://github.com/immorgue/immo.yamada") },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                AboutRow(
                    title = "suqi8/coui",
                    subtitle = "ColorOS Compose UI components & Liquid Glass navigation bar",
                    colors = colors,
                    onClick = { openUrl("https://github.com/suqi8/coui") },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                AboutRow(
                    title = "libxposed",
                    subtitle = "Modern Xposed API 102 framework & service bindings",
                    colors = colors,
                    onClick = { openUrl("https://github.com/libxposed") },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                AboutRow(
                    title = "License & Development",
                    subtitle = "MIT License · Built collaboratively with AI-assisted development",
                    colors = colors,
                    onClick = null,
                )
            }
        }
    }

    pendingSwitchToDebug?.let { targetDebug ->
        val targetLabel = if (targetDebug) "Debug" else "Release"
        val currentLabel = if (isDebugBuild) "Debug" else "Release"
        val detail = if (targetDebug) {
            "Debug builds are unminified and include extra logging for testing."
        } else {
            "Release builds are smaller, minified, and intended for everyday use."
        }
        WindowDialog(
            show = true,
            title = "Switch to $targetLabel Build?",
            summary = "Are you sure? This will download and install the latest $targetLabel APK from GitHub Releases, replacing your current $currentLabel build. $detail",
            onDismissRequest = {
                pendingSwitchToDebug = null
                debugToggleChecked = isDebugBuild
            },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction("No") {
                    pendingSwitchToDebug = null
                    debugToggleChecked = isDebugBuild
                },
                positive = DialogButtonBarAction("Yes") {
                    pendingSwitchToDebug = null
                    onSwitchBuildVariant(targetDebug)
                },
            )
        }
    }
}

@Composable
private fun AboutRow(
    title: String,
    subtitle: String,
    colors: WhatWidgetColors,
    onClick: (() -> Unit)?,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = title,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            color = if (onClick != null) colors.accent else colors.primary,
        )
        Text(
            text = subtitle,
            fontSize = 13.sp,
            color = colors.secondary,
        )
    }
}
