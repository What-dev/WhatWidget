package com.whatdev.whatwidget.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import kotlinx.coroutines.launch
import com.whatdev.whatwidget.CardShape
import com.whatdev.whatwidget.FlashlightBrightnessMode
import com.whatdev.whatwidget.GaugeColorMode
import com.whatdev.whatwidget.OtherWidgetsMode
import com.whatdev.whatwidget.ProgressMetricMode
import com.whatdev.whatwidget.ProgressSpan
import com.whatdev.whatwidget.ProgressSubtitleMode
import com.whatdev.whatwidget.SunMapThemeMode
import com.whatdev.whatwidget.TemperatureUnit
import com.whatdev.whatwidget.WalletIconStyle
import com.whatdev.whatwidget.WhatWidgetSettings
import com.whatdev.whatwidget.WidgetKind
import com.whatdev.whatwidget.WindRingColorMode
import com.whatdev.whatwidget.WindSpeedUnit
import com.whatdev.whatwidget.YearProgressStyle
import com.whatdev.whatwidget.YearTitleMode
import io.github.suqi8.coui.kmp.basic.Button
import io.github.suqi8.coui.kmp.basic.Card
import io.github.suqi8.coui.kmp.basic.HorizontalDivider
import io.github.suqi8.coui.kmp.basic.SegmentButton
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.basic.TextField

private enum class WidgetPage(val label: String, val kind: WidgetKind?) {
    TEMPERATURE("Temperature", WidgetKind.TEMPERATURE),
    SUN_PATH("Sun Path", WidgetKind.SUN_PATH),
    SUN_MAP("Sun Map", WidgetKind.SUN_MAP),
    WIND_RING("Wind Ring", WidgetKind.WIND_RING),
    WIND_COMET("Wind Comet", WidgetKind.WIND_COMET),
    WIND_BEZEL("Wind Dial", WidgetKind.WIND_BEZEL),
    WALLET("Wallet", WidgetKind.WALLET),
    YEAR_PROGRESS("Year Progress", WidgetKind.YEAR_PROGRESS),
    FLASHLIGHT("Flashlight", WidgetKind.FLASHLIGHT),
    TEXT("Text", WidgetKind.TEXT),
    OTHER("All Other", null),
}

@Composable
internal fun WidgetsTab(
    settings: WhatWidgetSettings,
    maxTorchStrength: Int,
    colors: WhatWidgetColors,
    bottomInset: Dp,
    onUpdateSettings: (WhatWidgetSettings) -> Unit,
    onToast: (String) -> Unit,
) {
    var draftText by remember(settings.text) { mutableStateOf(settings.text) }
    var selectedIdx by rememberSaveable { mutableIntStateOf(0) }
    val pages = WidgetPage.entries
    val selectedPage = pages[selectedIdx.coerceIn(0, pages.lastIndex)]

    Column(modifier = Modifier.fillMaxSize()) {
        // ---- Pinned header + live preview + widget selector (never scrolls away) ------------
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Widgets",
                fontSize = 26.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.primary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )

            WidgetPreviewBanner(
                settings = settings.copy(text = draftText),
                maxTorchStrength = maxTorchStrength,
                colors = colors,
                onlyKind = selectedPage.kind,
            )

            val chipScrollState = rememberScrollState()
            val scope = rememberCoroutineScope()
            val scrollStepPx = with(LocalDensity.current) { 180.dp.roundToPx() }
            val canScrollLeft by remember { derivedStateOf { chipScrollState.value > 2 } }
            val canScrollRight by remember {
                derivedStateOf { chipScrollState.maxValue > 0 && chipScrollState.value < chipScrollState.maxValue - 2 }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(chipScrollState),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pages.forEachIndexed { idx, page ->
                        val isSelected = idx == selectedIdx
                        val hasCustom = when (page.kind) {
                            null -> settings.otherWidgetsMode != OtherWidgetsMode.UNTOUCHED
                            else -> settings.hasOverride(page.kind)
                        }
                        WidgetSelectorChip(
                            label = if (hasCustom) "${page.label} •" else page.label,
                            selected = isSelected,
                            colors = colors,
                            onClick = { selectedIdx = idx },
                        )
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = canScrollLeft,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(150)),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight(),
                ) {
                    ScrollChevronHint(
                        directionLeft = true,
                        colors = colors,
                        onClick = {
                            scope.launch {
                                chipScrollState.animateScrollTo(
                                    (chipScrollState.value - scrollStepPx).coerceAtLeast(0),
                                )
                            }
                        },
                    )
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = canScrollRight,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(150)),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight(),
                ) {
                    ScrollChevronHint(
                        directionLeft = false,
                        colors = colors,
                        onClick = {
                            scope.launch {
                                chipScrollState.animateScrollTo(
                                    (chipScrollState.value + scrollStepPx).coerceAtMost(chipScrollState.maxValue),
                                )
                            }
                        },
                    )
                }
            }
        }

        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

        // ---- Independently scrollable settings pane for the selected widget -----------------
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = bottomInset + 20.dp)),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    when (selectedPage) {
                        WidgetPage.TEMPERATURE -> TemperatureSettings(settings, colors, onUpdateSettings)
                        WidgetPage.SUN_PATH -> SunPathSettings(settings, colors, onUpdateSettings)
                        WidgetPage.SUN_MAP -> SunMapSettings(settings, colors, onUpdateSettings)
                        WidgetPage.WIND_RING -> WindSettings(
                            kind = WidgetKind.WIND_RING,
                            description = "Full circular gauge with centered wind speed and an overhanging white heading dot. Choose classic orange, speed-mapped wind levels, or a custom ring color.",
                            settings = settings,
                            colors = colors,
                            onUpdateSettings = onUpdateSettings,
                        )
                        WidgetPage.WIND_COMET -> WindSettings(
                            kind = WidgetKind.WIND_COMET,
                            description = "Tapered speed-colored comet arc streaming into an overhanging white heading dot. Arc length and color scale with wind speed.",
                            settings = settings,
                            colors = colors,
                            onUpdateSettings = onUpdateSettings,
                        )
                        WidgetPage.WIND_BEZEL -> WindSettings(
                            kind = WidgetKind.WIND_BEZEL,
                            description = "24-tick compass bezel whose dashes fade smoothly to transparent by 130° away from the wind heading, with an orbiting speed-colored pointer.",
                            settings = settings,
                            colors = colors,
                            onUpdateSettings = onUpdateSettings,
                        )
                        WidgetPage.WALLET -> WalletSettings(settings, colors, onUpdateSettings)
                        WidgetPage.YEAR_PROGRESS -> YearProgressSettings(settings, colors, onUpdateSettings)
                        WidgetPage.FLASHLIGHT -> FlashlightSettings(settings, maxTorchStrength, colors, onUpdateSettings)
                        WidgetPage.TEXT -> TextWidgetSettings(
                            settings = settings,
                            draftText = draftText,
                            colors = colors,
                            onDraftChange = { draftText = it },
                            onUpdateSettings = onUpdateSettings,
                            onToast = onToast,
                        )
                        WidgetPage.OTHER -> OtherWidgetsSettings(settings, colors, onUpdateSettings)
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetSelectorChip(
    label: String,
    selected: Boolean,
    colors: WhatWidgetColors,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(999.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) colors.accent else colors.card)
            .border(
                width = 1.dp,
                color = if (selected) colors.accent else colors.divider,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Color.White else colors.primary,
        )
    }
}

@Composable
private fun ScrollChevronHint(
    directionLeft: Boolean,
    colors: WhatWidgetColors,
    onClick: () -> Unit,
) {
    val gradientColors = if (directionLeft) {
        listOf(colors.canvas, colors.canvas.copy(alpha = 0.92f), Color.Transparent)
    } else {
        listOf(Color.Transparent, colors.canvas.copy(alpha = 0.92f), colors.canvas)
    }
    Box(
        modifier = Modifier
            .width(34.dp)
            .fillMaxHeight()
            .background(Brush.horizontalGradient(gradientColors))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = if (directionLeft) Alignment.CenterStart else Alignment.CenterEnd,
    ) {
        val chevronColor = colors.primary.copy(alpha = 0.78f)
        Canvas(
            modifier = Modifier
                .padding(horizontal = 3.dp)
                .size(14.dp),
        ) {
            val stroke = 2.dp.toPx()
            val midY = size.height / 2f
            val leftX = size.width * 0.30f
            val rightX = size.width * 0.70f
            val topY = size.height * 0.20f
            val botY = size.height * 0.80f
            if (directionLeft) {
                drawLine(chevronColor, Offset(rightX, topY), Offset(leftX, midY), stroke, StrokeCap.Round)
                drawLine(chevronColor, Offset(leftX, midY), Offset(rightX, botY), stroke, StrokeCap.Round)
            } else {
                drawLine(chevronColor, Offset(leftX, topY), Offset(rightX, midY), stroke, StrokeCap.Round)
                drawLine(chevronColor, Offset(rightX, midY), Offset(leftX, botY), stroke, StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun TemperatureSettings(
    settings: WhatWidgetSettings,
    colors: WhatWidgetColors,
    onUpdateSettings: (WhatWidgetSettings) -> Unit,
) {
    Text(
        text = "Open-gauge complication showing live temperature, today's low–high range, and weather icon. Tap on lock screen to open Weather.",
        fontSize = 13.sp,
        color = colors.secondary,
    )

    Text("Temperature Unit", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.primary)
    val units = TemperatureUnit.entries
    SegmentButton(
        items = units.map { it.label },
        selectedIndex = settings.temperatureUnit.ordinal,
        onSelectedIndexChange = { idx -> onUpdateSettings(settings.copy(temperatureUnit = units[idx])) },
        modifier = Modifier.fillMaxWidth(),
    )

    SettingSwitchRow(
        title = "Show Degree Symbol",
        subtitle = "Hide ° to keep the temperature number dead-center",
        checked = settings.temperatureShowDegree,
        colors = colors,
        onCheckedChange = { onUpdateSettings(settings.copy(temperatureShowDegree = it)) },
    )

    Text("Gauge Bar Color", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.primary)
    val barModes = GaugeColorMode.entries
    SegmentButton(
        items = barModes.map { it.label },
        selectedIndex = settings.temperatureGaugeColor.ordinal,
        onSelectedIndexChange = { idx -> onUpdateSettings(settings.copy(temperatureGaugeColor = barModes[idx])) },
        modifier = Modifier.fillMaxWidth(),
    )

    HorizontalDivider()

    WidgetOverrideSection(
        kind = WidgetKind.TEMPERATURE,
        settings = settings,
        colors = colors,
        foregroundLabel = "Custom temperature & icon color",
        onUpdateSettings = onUpdateSettings,
    )
}

@Composable
private fun SunPathSettings(
    settings: WhatWidgetSettings,
    colors: WhatWidgetColors,
    onUpdateSettings: (WhatWidgetSettings) -> Unit,
) {
    Text(
        text = "Solar-path wave graph tracking the sun across the horizon using ColorOS Weather sunrise & sunset times. Tap on lock screen to open Weather.",
        fontSize = 13.sp,
        color = colors.secondary,
    )

    SettingSwitchRow(
        title = "Day / Night Sky Background",
        subtitle = "Inset blue sky during daytime and starry sky at night; turn off for wave only",
        checked = settings.sunPathShowSky,
        colors = colors,
        onCheckedChange = { onUpdateSettings(settings.copy(sunPathShowSky = it)) },
    )

    val effectiveShape = settings.effectiveAppearance(WidgetKind.SUN_PATH).shape
    if (settings.sunPathShowSky && effectiveShape == CardShape.DEFAULT) {
        SettingSwitchRow(
            title = "Circular Sky Background",
            subtitle = "Keep the inset sky background round on Default squircle cards",
            checked = settings.sunPathCircularSky,
            colors = colors,
            onCheckedChange = { onUpdateSettings(settings.copy(sunPathCircularSky = it)) },
        )
    }

    SettingSwitchRow(
        title = "Night-Time Trough Graph",
        subtitle = "Shift the wave 12 hours after sunset so the night valley stays centered in view",
        checked = settings.sunPathNightGraph,
        colors = colors,
        onCheckedChange = { onUpdateSettings(settings.copy(sunPathNightGraph = it)) },
    )

    SettingSwitchRow(
        title = "Show Next Sunrise / Sunset Time",
        subtitle = "Displays upcoming sunset during the day and sunrise at night (no AM/PM)",
        checked = settings.sunPathShowTime,
        colors = colors,
        onCheckedChange = { onUpdateSettings(settings.copy(sunPathShowTime = it)) },
    )

    HorizontalDivider()

    SettingSwitchRow(
        title = "Custom Wave Line Color",
        checked = settings.sunPathCustomWaveColor,
        colors = colors,
        onCheckedChange = { onUpdateSettings(settings.copy(sunPathCustomWaveColor = it)) },
    )
    if (settings.sunPathCustomWaveColor) {
        ColorPickerSection(
            label = "Wave & horizon color",
            color = settings.sunPathWaveColor,
            allowAlpha = false,
            isForeground = true,
            colors = colors,
            onColorChange = { onUpdateSettings(settings.copy(sunPathWaveColor = it)) },
        )
    }

    SettingSwitchRow(
        title = "Custom Sun Dot Color",
        checked = settings.sunPathCustomDotColor,
        colors = colors,
        onCheckedChange = { onUpdateSettings(settings.copy(sunPathCustomDotColor = it)) },
    )
    if (settings.sunPathCustomDotColor) {
        ColorPickerSection(
            label = "Sun dot color",
            color = settings.sunPathDotColor,
            allowAlpha = false,
            isForeground = true,
            colors = colors,
            onColorChange = { onUpdateSettings(settings.copy(sunPathDotColor = it)) },
        )
    }

    if (settings.sunPathShowTime) {
        SettingSwitchRow(
            title = "Custom Time Color",
            checked = settings.sunPathCustomTimeColor,
            colors = colors,
            onCheckedChange = { onUpdateSettings(settings.copy(sunPathCustomTimeColor = it)) },
        )
        if (settings.sunPathCustomTimeColor) {
            ColorPickerSection(
                label = "Time text color",
                color = settings.sunPathTimeColor,
                allowAlpha = false,
                isForeground = true,
                colors = colors,
                onColorChange = { onUpdateSettings(settings.copy(sunPathTimeColor = it)) },
            )
        }
    }

    HorizontalDivider()

    WidgetOverrideSection(
        kind = WidgetKind.SUN_PATH,
        settings = settings,
        colors = colors,
        foregroundLabel = "Default wave, dot & time color",
        onUpdateSettings = onUpdateSettings,
    )
}

@Composable
private fun SunMapSettings(
    settings: WhatWidgetSettings,
    colors: WhatWidgetColors,
    onUpdateSettings: (WhatWidgetSettings) -> Unit,
) {
    Text(
        text = "2×1 world day/night terminator map. Auto mode switches between Light and Dark styling based on whether your location is in daylight. Tap on lock screen to open Weather.",
        fontSize = 13.sp,
        color = colors.secondary,
    )

    Text("Map Appearance", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.primary)
    val themeModes = SunMapThemeMode.entries
    SegmentButton(
        items = themeModes.map { it.label },
        selectedIndex = settings.sunMapThemeMode.ordinal,
        onSelectedIndexChange = { idx -> onUpdateSettings(settings.copy(sunMapThemeMode = themeModes[idx])) },
        modifier = Modifier.fillMaxWidth(),
    )

    SettingSwitchRow(
        title = "Show Location Dot",
        subtitle = "Breathing green beacon at your ColorOS Weather city coordinates",
        checked = settings.sunMapShowLocationDot,
        colors = colors,
        onCheckedChange = { onUpdateSettings(settings.copy(sunMapShowLocationDot = it)) },
    )

    SettingSwitchRow(
        title = "Show Sun Marker",
        subtitle = "Glowing sun indicator at the current subsolar point",
        checked = settings.sunMapShowSunMarker,
        colors = colors,
        onCheckedChange = { onUpdateSettings(settings.copy(sunMapShowSunMarker = it)) },
    )

    HorizontalDivider()

    WidgetOverrideSection(
        kind = WidgetKind.SUN_MAP,
        settings = settings,
        colors = colors,
        foregroundLabel = "Custom foreground color",
        onUpdateSettings = onUpdateSettings,
    )
}

@Composable
private fun WindSettings(
    kind: WidgetKind,
    description: String,
    settings: WhatWidgetSettings,
    colors: WhatWidgetColors,
    onUpdateSettings: (WhatWidgetSettings) -> Unit,
) {
    Text(text = description, fontSize = 13.sp, color = colors.secondary)

    Text("Speed Unit", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.primary)
    val windUnits = WindSpeedUnit.entries
    SegmentButton(
        items = windUnits.map { it.label },
        selectedIndex = settings.windUnit.ordinal,
        onSelectedIndexChange = { idx -> onUpdateSettings(settings.copy(windUnit = windUnits[idx])) },
        modifier = Modifier.fillMaxWidth(),
    )

    if (kind == WidgetKind.WIND_RING) {
        Text("Ring Color", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.primary)
        val ringModes = WindRingColorMode.entries
        SegmentButton(
            items = ringModes.map { it.label },
            selectedIndex = settings.windRingColorMode.ordinal,
            onSelectedIndexChange = { idx -> onUpdateSettings(settings.copy(windRingColorMode = ringModes[idx])) },
            modifier = Modifier.fillMaxWidth(),
        )
        if (settings.windRingColorMode == WindRingColorMode.CUSTOM) {
            ColorPickerSection(
                label = "Custom ring color",
                color = settings.windRingCustomColor,
                allowAlpha = false,
                isForeground = true,
                colors = colors,
                onColorChange = { onUpdateSettings(settings.copy(windRingCustomColor = it)) },
            )
        }
    } else {
        Text("Accent Color", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.primary)
        val colorModes = GaugeColorMode.entries
        SegmentButton(
            items = colorModes.map { it.label },
            selectedIndex = settings.windArrowColor.ordinal,
            onSelectedIndexChange = { idx -> onUpdateSettings(settings.copy(windArrowColor = colorModes[idx])) },
            modifier = Modifier.fillMaxWidth(),
        )
    }

    HorizontalDivider()

    WidgetOverrideSection(
        kind = kind,
        settings = settings,
        colors = colors,
        foregroundLabel = if (kind == WidgetKind.WIND_RING) "Custom speed text color" else "Custom speed & accent color",
        onUpdateSettings = onUpdateSettings,
    )
}

@Composable
private fun WalletSettings(
    settings: WhatWidgetSettings,
    colors: WhatWidgetColors,
    onUpdateSettings: (WhatWidgetSettings) -> Unit,
) {
    Text(
        text = "1×1 quick-launch shortcut that prompts fingerprint/PIN unlock and opens Google Wallet.",
        fontSize = 13.sp,
        color = colors.secondary,
    )

    Text("Icon Style", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.primary)
    val styles = WalletIconStyle.entries
    SegmentButton(
        items = styles.map { it.label },
        selectedIndex = settings.walletIconStyle.ordinal,
        onSelectedIndexChange = { idx -> onUpdateSettings(settings.copy(walletIconStyle = styles[idx])) },
        modifier = Modifier.fillMaxWidth(),
    )

    HorizontalDivider()

    WidgetOverrideSection(
        kind = WidgetKind.WALLET,
        settings = settings,
        colors = colors,
        foregroundLabel = "Custom wallet icon color",
        onUpdateSettings = onUpdateSettings,
    )
}

@Composable
private fun YearProgressSettings(
    settings: WhatWidgetSettings,
    colors: WhatWidgetColors,
    onUpdateSettings: (WhatWidgetSettings) -> Unit,
) {
    Text(
        text = "2×1 progress complication tracking the Year, Month, Week, or Day. Every option works interchangeably across all three styles. Tap on lock screen to open Calendar.",
        fontSize = 13.sp,
        color = colors.secondary,
    )

    DropdownSelectorRow(
        title = "Style",
        options = YearProgressStyle.entries,
        selected = settings.yearProgressStyle,
        labelOf = { it.label },
        colors = colors,
        onSelect = { onUpdateSettings(settings.copy(yearProgressStyle = it)) },
    )

    DropdownSelectorRow(
        title = "Time Span",
        options = ProgressSpan.entries,
        selected = settings.yearProgressSpan,
        labelOf = { it.label },
        colors = colors,
        onSelect = { onUpdateSettings(settings.copy(yearProgressSpan = it)) },
    )

    DropdownSelectorRow(
        title = "Title Format",
        options = YearTitleMode.entries,
        selected = settings.yearTitleMode,
        labelOf = { it.label },
        colors = colors,
        onSelect = { onUpdateSettings(settings.copy(yearTitleMode = it)) },
    )

    DropdownSelectorRow(
        title = "Top-Right Readout",
        options = ProgressMetricMode.entries,
        selected = settings.yearMetricMode,
        labelOf = { it.label },
        colors = colors,
        onSelect = { onUpdateSettings(settings.copy(yearMetricMode = it)) },
    )

    DropdownSelectorRow(
        title = "Subtitle Counter",
        options = ProgressSubtitleMode.entries,
        selected = settings.yearSubtitleMode,
        labelOf = { it.label },
        colors = colors,
        onSelect = { onUpdateSettings(settings.copy(yearSubtitleMode = it)) },
    )

    HorizontalDivider()

    SettingSwitchRow(
        title = "Custom Active Fill Color",
        checked = settings.yearCustomFillColor,
        colors = colors,
        onCheckedChange = { onUpdateSettings(settings.copy(yearCustomFillColor = it)) },
    )
    if (settings.yearCustomFillColor) {
        ColorPickerSection(
            label = "Active dots / ticks / bar color",
            color = settings.yearFillColor,
            allowAlpha = false,
            isForeground = true,
            colors = colors,
            onColorChange = { onUpdateSettings(settings.copy(yearFillColor = it)) },
        )
    }

    SettingSwitchRow(
        title = "Custom Unfilled Track Color",
        checked = settings.yearCustomTrackColor,
        colors = colors,
        onCheckedChange = { onUpdateSettings(settings.copy(yearCustomTrackColor = it)) },
    )
    if (settings.yearCustomTrackColor) {
        ColorPickerSection(
            label = "Unfilled track color",
            color = settings.yearTrackColor,
            allowAlpha = true,
            isForeground = false,
            colors = colors,
            onColorChange = { onUpdateSettings(settings.copy(yearTrackColor = it)) },
        )
    }

    SettingSwitchRow(
        title = "Custom Text Color",
        checked = settings.yearCustomTextColor,
        colors = colors,
        onCheckedChange = { onUpdateSettings(settings.copy(yearCustomTextColor = it)) },
    )
    if (settings.yearCustomTextColor) {
        ColorPickerSection(
            label = "Title, readout & subtitle color",
            color = settings.yearTextColor,
            allowAlpha = false,
            isForeground = true,
            colors = colors,
            onColorChange = { onUpdateSettings(settings.copy(yearTextColor = it)) },
        )
    }

    HorizontalDivider()

    WidgetOverrideSection(
        kind = WidgetKind.YEAR_PROGRESS,
        settings = settings,
        colors = colors,
        foregroundLabel = "Default foreground color",
        onUpdateSettings = onUpdateSettings,
    )
}

@Composable
private fun <T> DropdownSelectorRow(
    title: String,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    colors: WhatWidgetColors,
    onSelect: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val triggerShape = RoundedCornerShape(12.dp)
    val menuShape = SquircleShape(16.dp)
    val density = LocalDensity.current

    Box(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(triggerShape)
                .clickable { expanded = true }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = colors.primary,
            )
            Row(
                modifier = Modifier
                    .clip(triggerShape)
                    .background(colors.canvas)
                    .border(1.dp, colors.divider, triggerShape)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = labelOf(selected),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.accent,
                )
                Text(
                    text = "▾",
                    fontSize = 13.sp,
                    color = colors.secondary,
                )
            }
        }

        if (expanded) {
            Popup(
                alignment = Alignment.TopEnd,
                offset = IntOffset(0, with(density) { 44.dp.roundToPx() }),
                onDismissRequest = { expanded = false },
                properties = PopupProperties(focusable = true),
            ) {
                Column(
                    modifier = Modifier
                        .width(230.dp)
                        .clip(menuShape)
                        .background(colors.card)
                        .border(1.dp, colors.divider, menuShape)
                        .padding(vertical = 6.dp),
                ) {
                    options.forEach { option ->
                        val isSelected = option == selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    expanded = false
                                    onSelect(option)
                                }
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = labelOf(option),
                                fontSize = 14.sp,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isSelected) colors.accent else colors.primary,
                            )
                            if (isSelected) {
                                Text(
                                    text = "✓",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.accent,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FlashlightSettings(
    settings: WhatWidgetSettings,
    maxTorchStrength: Int,
    colors: WhatWidgetColors,
    onUpdateSettings: (WhatWidgetSettings) -> Unit,
) {
    Text("Brightness Behavior", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.primary)
    val modes = FlashlightBrightnessMode.entries
    SegmentButton(
        items = modes.map { it.label },
        selectedIndex = settings.flashlightMode.ordinal,
        onSelectedIndexChange = { idx -> onUpdateSettings(settings.copy(flashlightMode = modes[idx])) },
        modifier = Modifier.fillMaxWidth(),
    )

    when (settings.flashlightMode) {
        FlashlightBrightnessMode.SYSTEM -> {
            Text(
                text = "Sticks to the flashlight brightness already set by ColorOS / Quick Settings.",
                fontSize = 13.sp,
                color = colors.secondary,
            )
        }
        FlashlightBrightnessMode.CYCLE -> {
            Text(
                text = if (maxTorchStrength > 1) {
                    "Each tap steps brightness (Off → 1 → … → $maxTorchStrength → Off)."
                } else {
                    "This device reports 1 brightness level; tapping toggles ON/OFF."
                },
                fontSize = 13.sp,
                color = colors.secondary,
            )
            if (maxTorchStrength > 1) {
                SettingSwitchRow(
                    title = "Quick-Off After 3 Seconds",
                    subtitle = "If already ON for more than 3s, a single tap turns it straight off instead of cycling",
                    checked = settings.flashlightCycleQuickOff,
                    colors = colors,
                    onCheckedChange = { quickOff ->
                        onUpdateSettings(settings.copy(flashlightCycleQuickOff = quickOff))
                    },
                )
            }
        }
    }

    HorizontalDivider()

    WidgetOverrideSection(
        kind = WidgetKind.FLASHLIGHT,
        settings = settings,
        colors = colors,
        foregroundLabel = "Custom flashlight icon color",
        onUpdateSettings = onUpdateSettings,
    )
}

@Composable
private fun TextWidgetSettings(
    settings: WhatWidgetSettings,
    draftText: String,
    colors: WhatWidgetColors,
    onDraftChange: (String) -> Unit,
    onUpdateSettings: (WhatWidgetSettings) -> Unit,
    onToast: (String) -> Unit,
) {
    TextField(
        value = draftText,
        onValueChange = { onDraftChange(it.take(WhatWidgetSettings.TEXT_LIMIT)) },
        modifier = Modifier.fillMaxWidth(),
        label = "Widget text",
        useLabelAsPlaceholder = true,
        maxLines = 3,
    )
    Button(
        onClick = {
            onUpdateSettings(settings.copy(text = draftText))
            onToast("Text applied")
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text("Apply Text")
    }

    HorizontalDivider()

    WidgetOverrideSection(
        kind = WidgetKind.TEXT,
        settings = settings,
        colors = colors,
        foregroundLabel = "Custom text color",
        onUpdateSettings = onUpdateSettings,
    )
}

@Composable
private fun OtherWidgetsSettings(
    settings: WhatWidgetSettings,
    colors: WhatWidgetColors,
    onUpdateSettings: (WhatWidgetSettings) -> Unit,
) {
    val otherModes = OtherWidgetsMode.entries
    Text(
        text = "Applies to stock and third-party 1×1 & 2×1 lock screen widgets.",
        fontSize = 13.sp,
        color = colors.secondary,
    )
    SegmentButton(
        items = otherModes.map { it.label },
        selectedIndex = settings.otherWidgetsMode.ordinal,
        onSelectedIndexChange = { idx ->
            val mode = otherModes[idx]
            val nextAppearance = if (mode == OtherWidgetsMode.CUSTOM) {
                settings.otherWidgetsAppearance ?: settings.globalAppearance
            } else {
                settings.otherWidgetsAppearance
            }
            onUpdateSettings(
                settings.copy(
                    otherWidgetsMode = mode,
                    otherWidgetsAppearance = nextAppearance,
                ),
            )
        },
        modifier = Modifier.fillMaxWidth(),
    )
    when (settings.otherWidgetsMode) {
        OtherWidgetsMode.UNTOUCHED -> {
            Text(
                text = "Leaving stock & third-party lock screen widgets untouched.",
                fontSize = 13.sp,
                color = colors.secondary,
            )
        }
        OtherWidgetsMode.GENERAL -> {
            Text(
                text = "Inheriting shape & background style from General.",
                fontSize = 13.sp,
                color = colors.secondary,
            )
        }
        OtherWidgetsMode.CUSTOM -> {
            val current = settings.otherWidgetsAppearance ?: settings.globalAppearance
            HorizontalDivider()
            AppearanceEditor(
                appearance = current,
                colors = colors,
                showForeground = false,
                onChange = { updated ->
                    onUpdateSettings(settings.copy(otherWidgetsAppearance = updated))
                },
            )
        }
    }
}

@Composable
private fun WidgetOverrideSection(
    kind: WidgetKind,
    settings: WhatWidgetSettings,
    colors: WhatWidgetColors,
    foregroundLabel: String,
    onUpdateSettings: (WhatWidgetSettings) -> Unit,
) {
    val hasOverride = settings.hasOverride(kind)
    SettingSwitchRow(
        title = "Override Default Appearance",
        subtitle = if (hasOverride) {
            "Using custom appearance for ${kind.label} only"
        } else {
            "Inheriting shape, background & colors from General"
        },
        checked = hasOverride,
        colors = colors,
        onCheckedChange = { enabled ->
            val nextOverrides = settings.overrides.toMutableMap()
            if (enabled) {
                nextOverrides[kind] = settings.globalAppearance
            } else {
                nextOverrides.remove(kind)
            }
            onUpdateSettings(settings.copy(overrides = nextOverrides))
        },
    )

    if (hasOverride) {
        val current = settings.overrides[kind] ?: settings.globalAppearance
        AppearanceEditor(
            appearance = current,
            colors = colors,
            foregroundLabel = foregroundLabel,
            onChange = { updated ->
                val nextOverrides = settings.overrides.toMutableMap()
                nextOverrides[kind] = updated
                onUpdateSettings(settings.copy(overrides = nextOverrides))
            },
        )
    }
}
