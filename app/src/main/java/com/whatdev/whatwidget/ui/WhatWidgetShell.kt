package com.whatdev.whatwidget.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whatdev.whatwidget.R
import com.whatdev.whatwidget.UpdateState
import com.whatdev.whatwidget.WhatWidgetSettings
import io.github.libxposed.service.XposedService
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBar
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarDefaults
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarItem
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.blur.layerBackdrop
import io.github.suqi8.coui.kmp.blur.rememberLayerBackdrop
import io.github.suqi8.coui.kmp.effect.LocalMaterialBackdrop
import io.github.suqi8.coui.kmp.squircle.SquircleShape

internal enum class AppTab(val label: String, val iconRes: Int) {
    GENERAL("General", R.drawable.ic_tab_general),
    WIDGETS("Widgets", R.drawable.ic_tab_widgets),
    ABOUT("About", R.drawable.ic_tab_about),
}

private val DockMargin = 10.dp

@Composable
internal fun WhatWidgetShell(
    settings: WhatWidgetSettings,
    service: XposedService?,
    maxTorchStrength: Int,
    colors: WhatWidgetColors,
    updateState: UpdateState,
    showUpdateBanner: Boolean,
    onDismissUpdateBanner: () -> Unit,
    onCheckForUpdates: () -> Unit,
    onSwitchBuildVariant: (Boolean) -> Unit,
    onStartUpdate: () -> Unit,
    onUpdateSettings: (WhatWidgetSettings) -> Unit,
    onRequestScope: () -> Unit,
    onToast: (String) -> Unit,
) {
    var selected by rememberSaveable { mutableStateOf(AppTab.GENERAL) }
    var dockSpace by remember { mutableStateOf(76.dp) }
    val tabState = rememberSaveableStateHolder()
    val backdrop = rememberLayerBackdrop()
    val material = rememberCouiBackdrop(backdrop)
    val density = LocalDensity.current

    BackHandler(enabled = selected != AppTab.GENERAL) {
        selected = AppTab.GENERAL
    }

    val bannerTag = when (updateState) {
        is UpdateState.Available -> updateState.release.tagName
        is UpdateState.ReadyToInstall -> updateState.release.tagName
        else -> null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
        ) {
            AnimatedVisibility(
                visible = showUpdateBanner && bannerTag != null && selected != AppTab.ABOUT,
                enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { -it / 2 },
                exit = fadeOut(tween(150)) + slideOutVertically(tween(180)) { -it / 2 },
            ) {
                val shape = SquircleShape(18.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 2.dp)
                        .clip(shape)
                        .background(colors.card)
                        .border(1.dp, colors.accent.copy(alpha = 0.45f), shape)
                        .clickable {
                            onDismissUpdateBanner()
                            selected = AppTab.ABOUT
                        }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Update ${bannerTag.orEmpty()} available",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.accent,
                        )
                        Text(
                            text = "Tap to open About when you're ready to update",
                            fontSize = 12.sp,
                            color = colors.secondary,
                        )
                    }
                    Text(
                        text = "Later",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.secondary,
                        modifier = Modifier
                            .clickable(onClick = onDismissUpdateBanner)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            }

            AnimatedContent(
                targetState = selected,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = {
                    val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
                    (fadeIn(tween(170)) + slideInHorizontally(tween(220)) { direction * it / 12 }) togetherWith
                        (fadeOut(tween(150)) + slideOutHorizontally(tween(220)) { -direction * it / 12 })
                },
                label = "whatwidget tabs",
            ) { tab ->
                tabState.SaveableStateProvider(tab.name) {
                    when (tab) {
                        AppTab.GENERAL -> GeneralTab(
                            settings = settings,
                            service = service,
                            maxTorchStrength = maxTorchStrength,
                            colors = colors,
                            bottomInset = dockSpace,
                            onUpdateSettings = onUpdateSettings,
                            onRequestScope = onRequestScope,
                            onToast = onToast,
                        )
                        AppTab.WIDGETS -> WidgetsTab(
                            settings = settings,
                            maxTorchStrength = maxTorchStrength,
                            colors = colors,
                            bottomInset = dockSpace,
                            onUpdateSettings = onUpdateSettings,
                            onToast = onToast,
                        )
                        AppTab.ABOUT -> AboutTab(
                            colors = colors,
                            bottomInset = dockSpace,
                            updateState = updateState,
                            onCheckForUpdates = onCheckForUpdates,
                            onSwitchBuildVariant = onSwitchBuildVariant,
                            onStartUpdate = onStartUpdate,
                        )
                    }
                }
            }
        }

        // ColorOS 17 Liquid Glass floating bottom navigation bar.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(bottom = DockMargin)
                .onSizeChanged { dockSpace = with(density) { it.height.toDp() } + DockMargin },
        ) {
            CompositionLocalProvider(LocalMaterialBackdrop provides material) {
                FloatingNavigationBar(
                    materialEffect = true,
                    defaultWindowInsetsPadding = false,
                    horizontalOutSidePadding = 12.dp,
                ) {
                    AppTab.entries.forEach { tab ->
                        FloatingNavigationBarItem(
                            selected = selected == tab,
                            icon = ImageVector.vectorResource(tab.iconRes),
                            label = tab.label,
                            onClick = { selected = tab },
                            colors = FloatingNavigationBarDefaults.itemColors(
                                selectedColor = colors.accent,
                            ),
                        )
                    }
                }
            }
        }
    }
}
