package com.whatdev.whatwidget.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import com.whatdev.whatwidget.R
import com.whatdev.whatwidget.WhatWidgetSettings
import io.github.libxposed.service.XposedService
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBar
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarDefaults
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarItem
import io.github.suqi8.coui.kmp.blur.layerBackdrop
import io.github.suqi8.coui.kmp.blur.rememberLayerBackdrop
import io.github.suqi8.coui.kmp.effect.LocalMaterialBackdrop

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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas),
    ) {
        AnimatedContent(
            targetState = selected,
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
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
                    )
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
