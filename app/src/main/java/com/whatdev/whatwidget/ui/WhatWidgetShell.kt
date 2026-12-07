package com.whatdev.whatwidget.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.whatdev.whatwidget.R
import com.whatdev.whatwidget.RootShell
import com.whatdev.whatwidget.UpdateState
import com.whatdev.whatwidget.WhatWidgetSettings
import io.github.libxposed.service.XposedService
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBar
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarDefaults
import io.github.suqi8.coui.kmp.basic.FloatingNavigationBarItem
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.blur.layerBackdrop
import io.github.suqi8.coui.kmp.blur.rememberLayerBackdrop
import io.github.suqi8.coui.kmp.effect.LocalMaterialBackdrop
import io.github.suqi8.coui.kmp.layout.DialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.window.WindowDialog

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
    var restartMenuExpanded by remember { mutableStateOf(false) }
    var confirmRestartSystemUi by remember { mutableStateOf(false) }
    var showRootRequired by remember { mutableStateOf(false) }
    var restartingSystemUi by remember { mutableStateOf(false) }
    var restartingWallpapers by remember { mutableStateOf(false) }
    val tabState = rememberSaveableStateHolder()
    val backdrop = rememberLayerBackdrop()
    val material = rememberCouiBackdrop(backdrop)
    val density = LocalDensity.current

    BackHandler(enabled = restartMenuExpanded) {
        restartMenuExpanded = false
    }

    BackHandler(enabled = !restartMenuExpanded && selected != AppTab.GENERAL) {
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

        // Tap-outside scrim when the top-right floating reload menu is expanded.
        if (restartMenuExpanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onClick = { restartMenuExpanded = false },
                    ),
            )
        }

        // Floating top-right expandable reload button (Restart System UI & Wallpapers & Style).
        FloatingRestartMenu(
            expanded = restartMenuExpanded,
            restartingSystemUi = restartingSystemUi,
            restartingWallpapers = restartingWallpapers,
            colors = colors,
            onToggle = { restartMenuExpanded = !restartMenuExpanded },
            onRestartSystemUi = {
                restartMenuExpanded = false
                confirmRestartSystemUi = true
            },
            onRestartWallpapers = {
                restartMenuExpanded = false
                restartingWallpapers = true
                RootShell.restartWallpapers { result ->
                    restartingWallpapers = false
                    when (result) {
                        RootShell.Result.SUCCESS -> onToast("Wallpapers & Style restarted")
                        RootShell.Result.ROOT_DENIED -> showRootRequired = true
                        RootShell.Result.FAILED -> onToast("Could not restart Wallpapers & Style")
                    }
                }
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.End))
                .padding(top = 12.dp, end = 16.dp),
        )
    }

    if (confirmRestartSystemUi) {
        WindowDialog(
            show = true,
            title = "Restart System UI?",
            summary = "Your screen will briefly blink while System UI reloads. Root access will be requested if WhatWidget doesn't have it yet.",
            onDismissRequest = { confirmRestartSystemUi = false },
        ) {
            DialogButtonBar(
                negative = DialogButtonBarAction("Cancel") { confirmRestartSystemUi = false },
                positive = DialogButtonBarAction("Restart") {
                    confirmRestartSystemUi = false
                    restartingSystemUi = true
                    RootShell.restartSystemUi { result ->
                        restartingSystemUi = false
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
            summary = "WhatWidget needs root permission to restart system processes. Grant superuser access to WhatWidget in KernelSU or Magisk Manager, then try again.",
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
private fun FloatingRestartMenu(
    expanded: Boolean,
    restartingSystemUi: Boolean,
    restartingWallpapers: Boolean,
    colors: WhatWidgetColors,
    onToggle: () -> Unit,
    onRestartSystemUi: () -> Unit,
    onRestartWallpapers: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val iconRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = tween(220),
        label = "reload icon rotation",
    )
    val menuShape = SquircleShape(18.dp)
    val busy = restartingSystemUi || restartingWallpapers

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .shadow(elevation = 6.dp, shape = CircleShape, clip = false)
                .clip(CircleShape)
                .background(colors.card)
                .border(1.dp, colors.divider, CircleShape)
                .clickable(enabled = !busy, onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) {
            ReloadArrowIcon(
                tint = if (expanded) colors.accent else colors.primary,
                modifier = Modifier
                    .size(20.dp)
                    .rotate(iconRotation),
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn(tween(150)) + expandVertically(tween(200), expandFrom = Alignment.Top),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(160), shrinkTowards = Alignment.Top),
        ) {
            Column(
                modifier = Modifier
                    .widthIn(min = 216.dp)
                    .shadow(elevation = 10.dp, shape = menuShape, clip = false)
                    .clip(menuShape)
                    .background(colors.card)
                    .border(1.dp, colors.divider, menuShape)
                    .padding(vertical = 4.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !restartingSystemUi, onClick = onRestartSystemUi)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = if (restartingSystemUi) "Restarting System UI…" else "Restart System UI",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.primary,
                    )
                    Text(
                        text = "Reload live lock screen hooks",
                        fontSize = 12.sp,
                        color = colors.secondary,
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 14.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !restartingWallpapers, onClick = onRestartWallpapers)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = if (restartingWallpapers) "Restarting Wallpapers…" else "Restart Wallpapers & Style",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.primary,
                    )
                    Text(
                        text = "Reload lock screen editor hooks",
                        fontSize = 12.sp,
                        color = colors.secondary,
                    )
                }
            }
        }
    }
}

@Composable
private fun ReloadArrowIcon(
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val stroke = size.minDimension * 0.115f
        val inset = stroke * 1.6f
        val diameter = size.minDimension - inset * 2f
        val radius = diameter * 0.5f
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        // Clockwise arc from bottom-right (45°) around bottom/left/top to top-right (315° / -45°).
        drawArc(
            color = tint,
            startAngle = 45f,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = Offset(cx - radius, cy - radius),
            size = Size(diameter, diameter),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        // Arrowhead at the clockwise end (-45°, top-right), pointing down-right along the tangent.
        val diag = radius * 0.7071f
        val tipX = cx + diag
        val tipY = cy - diag
        val wing = size.minDimension * 0.24f
        val head = Path().apply {
            moveTo(tipX - wing, tipY)
            lineTo(tipX, tipY)
            lineTo(tipX, tipY - wing)
        }
        drawPath(
            path = head,
            color = tint,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}
