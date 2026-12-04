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
import com.whatdev.whatwidget.UpdateState
import com.whatdev.whatwidget.WhatWidgetSpec
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.squircle.SquircleShape

@Composable
internal fun AboutTab(
    colors: WhatWidgetColors,
    bottomInset: Dp,
    updateState: UpdateState,
    onCheckForUpdates: () -> Unit,
    onStartUpdate: () -> Unit,
) {
    val context = LocalContext.current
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
