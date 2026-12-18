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
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.suqi8.coui.kmp.basic.Slider
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import com.whatdev.whatwidget.BatteryBarColorMode
import com.whatdev.whatwidget.BatteryDualStyle
import com.whatdev.whatwidget.BatteryTimeFormat
import com.whatdev.whatwidget.BrightnessExpandDirection
import com.whatdev.whatwidget.CardShape
import com.whatdev.whatwidget.CustomGradient
import com.whatdev.whatwidget.FlashlightBrightnessMode
import com.whatdev.whatwidget.GaugeColorMode
import com.whatdev.whatwidget.OtherWidgetsMode
import com.whatdev.whatwidget.ProgressMetricMode
import com.whatdev.whatwidget.ProgressSpan
import com.whatdev.whatwidget.ProgressSubtitleMode
import com.whatdev.whatwidget.SoundModeDndIconStyle
import com.whatdev.whatwidget.SoundModePalette
import com.whatdev.whatwidget.SunMapThemeMode
import com.whatdev.whatwidget.SystemGaugeColorMode
import com.whatdev.whatwidget.TemperatureUnit
import com.whatdev.whatwidget.WalletBackCardMode
import com.whatdev.whatwidget.WalletIconStyle
import com.whatdev.whatwidget.WhatWidgetSettings
import com.whatdev.whatwidget.WidgetKind
import com.whatdev.whatwidget.WindRingColorMode
import com.whatdev.whatwidget.WindSpeedUnit
import com.whatdev.whatwidget.WindStyle
import com.whatdev.whatwidget.YearFillColorMode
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
    WIND("Wind", WidgetKind.WIND),
    CPU("CPU", WidgetKind.CPU),
    RAM("RAM", WidgetKind.RAM),
    STORAGE("Storage", WidgetKind.STORAGE),
    BATTERY_TIME("Battery Time", WidgetKind.BATTERY_TIME),
    WALLET("Wallet", WidgetKind.WALLET),
    YEAR_PROGRESS("Year Progress", WidgetKind.YEAR_PROGRESS),
    FLASHLIGHT("Flashlight", WidgetKind.FLASHLIGHT),
    BRIGHTNESS("Brightness", WidgetKind.BRIGHTNESS),
    SOUND_MODE("Sound Mode", WidgetKind.SOUND_MODE),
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
                        WidgetPage.WIND -> WindSettings(
                            settings = settings,
                            colors = colors,
                            onUpdateSettings = onUpdateSettings,
                        )
                        WidgetPage.CPU -> SystemGaugeSettings(
                            kind = WidgetKind.CPU,
                            description = "1×1 open-gauge processor load complication with IC chip icon. Tap on lock screen to unlock and open Phone Manager.",
                            showPercent = settings.cpuShowPercent,
                            colorMode = settings.cpuGaugeColorMode,
                            customColor = settings.cpuGaugeCustomColor,
                            customGradient = settings.cpuGradient,
                            settings = settings,
                            colors = colors,
                            onShowPercentChange = { onUpdateSettings(settings.copy(cpuShowPercent = it)) },
                            onColorModeChange = { onUpdateSettings(settings.copy(cpuGaugeColorMode = it)) },
                            onCustomColorChange = { onUpdateSettings(settings.copy(cpuGaugeCustomColor = it)) },
                            onGradientChange = { onUpdateSettings(settings.copy(cpuGradient = it)) },
                            onUpdateSettings = onUpdateSettings,
                        )
                        WidgetPage.RAM -> SystemGaugeSettings(
                            kind = WidgetKind.RAM,
                            description = "1×1 open-gauge memory usage complication with RAM stick icon. Tap on lock screen to unlock and open Phone Manager.",
                            showPercent = settings.ramShowPercent,
                            colorMode = settings.ramGaugeColorMode,
                            customColor = settings.ramGaugeCustomColor,
                            customGradient = settings.ramGradient,
                            settings = settings,
                            colors = colors,
                            onShowPercentChange = { onUpdateSettings(settings.copy(ramShowPercent = it)) },
                            onColorModeChange = { onUpdateSettings(settings.copy(ramGaugeColorMode = it)) },
                            onCustomColorChange = { onUpdateSettings(settings.copy(ramGaugeCustomColor = it)) },
                            onGradientChange = { onUpdateSettings(settings.copy(ramGradient = it)) },
                            onUpdateSettings = onUpdateSettings,
                        )
                        WidgetPage.STORAGE -> SystemGaugeSettings(
                            kind = WidgetKind.STORAGE,
                            description = "1×1 open-gauge internal storage usage complication with hard drive icon. Tap on lock screen to unlock and open Storage settings.",
                            showPercent = settings.storageShowPercent,
                            colorMode = settings.storageGaugeColorMode,
                            customColor = settings.storageGaugeCustomColor,
                            customGradient = settings.storageGradient,
                            settings = settings,
                            colors = colors,
                            onShowPercentChange = { onUpdateSettings(settings.copy(storageShowPercent = it)) },
                            onColorModeChange = { onUpdateSettings(settings.copy(storageGaugeColorMode = it)) },
                            onCustomColorChange = { onUpdateSettings(settings.copy(storageGaugeCustomColor = it)) },
                            onGradientChange = { onUpdateSettings(settings.copy(storageGradient = it)) },
                            onUpdateSettings = onUpdateSettings,
                        )
                        WidgetPage.BATTERY_TIME -> BatteryTimeSettings(settings, colors, onUpdateSettings)
                        WidgetPage.WALLET -> WalletSettings(settings, colors, onUpdateSettings)
                        WidgetPage.YEAR_PROGRESS -> YearProgressSettings(settings, colors, onUpdateSettings)
                        WidgetPage.FLASHLIGHT -> FlashlightSettings(settings, maxTorchStrength, colors, onUpdateSettings)
                        WidgetPage.BRIGHTNESS -> BrightnessSettings(settings, colors, onUpdateSettings)
                        WidgetPage.SOUND_MODE -> SoundModeSettings(settings, colors, onUpdateSettings)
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

    if (settings.temperatureGaugeColor == GaugeColorMode.CUSTOM_GRADIENT) {
        GradientEditorSection(
            gradient = settings.temperatureGradient,
            defaultGradient = CustomGradient.DEFAULT_TEMPERATURE,
            colors = colors,
            onGradientChange = { onUpdateSettings(settings.copy(temperatureGradient = it)) },
        )
    }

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
    settings: WhatWidgetSettings,
    colors: WhatWidgetColors,
    onUpdateSettings: (WhatWidgetSettings) -> Unit,
) {
    Text(
        text = "1×1 wind speed and heading complication with Ring, Comet, and Dial styles.",
        fontSize = 13.sp,
        color = colors.secondary,
    )

    DropdownSelectorRow(
        title = "Style",
        options = WindStyle.entries,
        selected = settings.windStyle,
        labelOf = { it.label },
        colors = colors,
        onSelect = { onUpdateSettings(settings.copy(windStyle = it)) },
    )

    Text("Speed Unit", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.primary)
    val windUnits = WindSpeedUnit.entries
    SegmentButton(
        items = windUnits.map { it.label },
        selectedIndex = settings.windUnit.ordinal,
        onSelectedIndexChange = { idx -> onUpdateSettings(settings.copy(windUnit = windUnits[idx])) },
        modifier = Modifier.fillMaxWidth(),
    )

    if (settings.windStyle == WindStyle.RING) {
        DropdownSelectorRow(
            title = "Ring Color",
            options = WindRingColorMode.entries,
            selected = settings.windRingColorMode,
            labelOf = { it.label },
            colors = colors,
            onSelect = { onUpdateSettings(settings.copy(windRingColorMode = it)) },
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
        } else if (settings.windRingColorMode == WindRingColorMode.CUSTOM_GRADIENT) {
            GradientEditorSection(
                gradient = settings.windGradient,
                defaultGradient = CustomGradient.DEFAULT_WIND,
                colors = colors,
                onGradientChange = { onUpdateSettings(settings.copy(windGradient = it)) },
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
        if (settings.windArrowColor == GaugeColorMode.CUSTOM_GRADIENT) {
            GradientEditorSection(
                gradient = settings.windGradient,
                defaultGradient = CustomGradient.DEFAULT_WIND,
                colors = colors,
                onGradientChange = { onUpdateSettings(settings.copy(windGradient = it)) },
            )
        }
    }

    HorizontalDivider()

    WidgetOverrideSection(
        kind = WidgetKind.WIND,
        settings = settings,
        colors = colors,
        foregroundLabel = if (settings.windStyle == WindStyle.RING) {
            "Custom speed text color"
        } else {
            "Custom speed & accent color"
        },
        onUpdateSettings = onUpdateSettings,
    )
}

@Composable
private fun SystemGaugeSettings(
    kind: WidgetKind,
    description: String,
    showPercent: Boolean,
    colorMode: SystemGaugeColorMode,
    customColor: Int,
    customGradient: CustomGradient,
    settings: WhatWidgetSettings,
    colors: WhatWidgetColors,
    onShowPercentChange: (Boolean) -> Unit,
    onColorModeChange: (SystemGaugeColorMode) -> Unit,
    onCustomColorChange: (Int) -> Unit,
    onGradientChange: (CustomGradient) -> Unit,
    onUpdateSettings: (WhatWidgetSettings) -> Unit,
) {
    Text(
        text = description,
        fontSize = 13.sp,
        color = colors.secondary,
    )

    SettingSwitchRow(
        title = "Show Percent Symbol",
        subtitle = "Hide % to keep the usage number dead-center",
        checked = showPercent,
        colors = colors,
        onCheckedChange = onShowPercentChange,
    )

    DropdownSelectorRow(
        title = "Gauge Bar Color",
        options = SystemGaugeColorMode.entries,
        selected = colorMode,
        labelOf = { it.label },
        colors = colors,
        onSelect = onColorModeChange,
    )

    if (colorMode == SystemGaugeColorMode.CUSTOM) {
        ColorPickerSection(
            label = "Custom gauge bar color",
            color = customColor,
            allowAlpha = false,
            isForeground = true,
            colors = colors,
            onColorChange = onCustomColorChange,
        )
    } else if (colorMode == SystemGaugeColorMode.CUSTOM_GRADIENT) {
        GradientEditorSection(
            gradient = customGradient,
            defaultGradient = CustomGradient.DEFAULT_LOAD,
            colors = colors,
            onGradientChange = onGradientChange,
        )
    }

    HorizontalDivider()

    WidgetOverrideSection(
        kind = kind,
        settings = settings,
        colors = colors,
        foregroundLabel = "Custom text, dot & icon color",
        onUpdateSettings = onUpdateSettings,
    )
}

@Composable
private fun BatteryTimeSettings(
    settings: WhatWidgetSettings,
    colors: WhatWidgetColors,
    onUpdateSettings: (WhatWidgetSettings) -> Unit,
) {
    Text(
        text = "2×1 complication showing the phone's calculated battery time remaining, live percentage, and level bar. Automatically switches to estimated time until full with a lightning icon while charging. Tap on lock screen to unlock and open Battery settings.",
        fontSize = 13.sp,
        color = colors.secondary,
    )

    Text("Time Format", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.primary)
    val formats = BatteryTimeFormat.entries
    SegmentButton(
        items = formats.map { it.label },
        selectedIndex = settings.batteryTimeFormat.ordinal,
        onSelectedIndexChange = { idx -> onUpdateSettings(settings.copy(batteryTimeFormat = formats[idx])) },
        modifier = Modifier.fillMaxWidth(),
    )

    SettingSwitchRow(
        title = "Show Status Subtitle",
        subtitle = "Display \"Remaining\" / \"Until full\" label above the battery bar",
        checked = settings.batteryShowSubtitle,
        colors = colors,
        onCheckedChange = { onUpdateSettings(settings.copy(batteryShowSubtitle = it)) },
    )

    DropdownSelectorRow(
        title = "Progress Bar Color",
        options = BatteryBarColorMode.entries,
        selected = settings.batteryBarColorMode,
        labelOf = { it.label },
        colors = colors,
        onSelect = { onUpdateSettings(settings.copy(batteryBarColorMode = it)) },
    )

    if (settings.batteryBarColorMode == BatteryBarColorMode.CUSTOM) {
        ColorPickerSection(
            label = "Custom battery bar color",
            color = settings.batteryBarCustomColor,
            allowAlpha = false,
            isForeground = true,
            colors = colors,
            onColorChange = { onUpdateSettings(settings.copy(batteryBarCustomColor = it)) },
        )
    } else if (settings.batteryBarColorMode == BatteryBarColorMode.CUSTOM_GRADIENT) {
        GradientEditorSection(
            gradient = settings.batteryGradient,
            defaultGradient = CustomGradient.DEFAULT_BATTERY,
            colors = colors,
            onGradientChange = { onUpdateSettings(settings.copy(batteryGradient = it)) },
        )
    }

    SettingSwitchRow(
        title = "Show Connected Headphones",
        subtitle = "Display phone & Bluetooth headphones side by side when connected",
        checked = settings.batteryShowHeadphones,
        colors = colors,
        onCheckedChange = { onUpdateSettings(settings.copy(batteryShowHeadphones = it)) },
    )

    if (settings.batteryShowHeadphones) {
        Text("Dual-Device Style", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.primary)
        val dualStyles = BatteryDualStyle.entries
        SegmentButton(
            items = dualStyles.map { it.label },
            selectedIndex = settings.batteryDualStyle.ordinal,
            onSelectedIndexChange = { idx -> onUpdateSettings(settings.copy(batteryDualStyle = dualStyles[idx])) },
            modifier = Modifier.fillMaxWidth(),
        )
    }

    HorizontalDivider()

    WidgetOverrideSection(
        kind = WidgetKind.BATTERY_TIME,
        settings = settings,
        colors = colors,
        foregroundLabel = "Custom text & icon color",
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

    if (settings.walletIconStyle == WalletIconStyle.CUSTOM_GRADIENT) {
        GradientEditorSection(
            gradient = settings.walletGradient,
            defaultGradient = CustomGradient.DEFAULT_WALLET,
            colors = colors,
            onGradientChange = { onUpdateSettings(settings.copy(walletGradient = it)) },
        )

        HorizontalDivider()

        Text("Top Card Color", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.primary)
        val backModes = WalletBackCardMode.entries
        SegmentButton(
            items = backModes.map { it.label },
            selectedIndex = settings.walletBackCardMode.ordinal,
            onSelectedIndexChange = { idx ->
                onUpdateSettings(settings.copy(walletBackCardMode = backModes[idx]))
            },
            modifier = Modifier.fillMaxWidth(),
        )
        when (settings.walletBackCardMode) {
            WalletBackCardMode.FOLLOW_FIRST -> Unit

            WalletBackCardMode.CUSTOM_COLOR -> {
                ColorPickerSection(
                    label = "Top card color",
                    color = settings.walletBackCardColor,
                    allowAlpha = false,
                    isForeground = true,
                    colors = colors,
                    onColorChange = { onUpdateSettings(settings.copy(walletBackCardColor = it)) },
                )
            }

            WalletBackCardMode.CUSTOM_GRADIENT -> {
                GradientEditorSection(
                    gradient = settings.walletBackCardGradient,
                    defaultGradient = CustomGradient.DEFAULT_WALLET,
                    colors = colors,
                    onGradientChange = { onUpdateSettings(settings.copy(walletBackCardGradient = it)) },
                )
            }
        }

        SettingSwitchRow(
            title = "Custom Darkness / Opacity",
            subtitle = "Adjust top card brightness and transparency",
            checked = settings.walletBackCardAdjustDarknessOpacity,
            colors = colors,
            onCheckedChange = {
                onUpdateSettings(settings.copy(walletBackCardAdjustDarknessOpacity = it))
            },
        )
        if (settings.walletBackCardAdjustDarknessOpacity) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Darkness", fontSize = 13.sp, color = colors.secondary)
                    Text(
                        text = "${(settings.walletBackCardDarkness * 100f).roundToInt()}%",
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        color = colors.primary,
                    )
                }
                Slider(
                    value = settings.walletBackCardDarkness,
                    onValueChange = {
                        onUpdateSettings(settings.copy(walletBackCardDarkness = it.coerceIn(0f, 1f)))
                    },
                    valueRange = 0f..1f,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Opacity", fontSize = 13.sp, color = colors.secondary)
                    Text(
                        text = "${(settings.walletBackCardOpacity * 100f).roundToInt()}%",
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        color = colors.primary,
                    )
                }
                Slider(
                    value = settings.walletBackCardOpacity,
                    onValueChange = {
                        onUpdateSettings(settings.copy(walletBackCardOpacity = it.coerceIn(0f, 1f)))
                    },
                    valueRange = 0f..1f,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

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

    Text("Active Fill Color", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.primary)
    val fillModes = YearFillColorMode.entries
    SegmentButton(
        items = fillModes.map { it.label },
        selectedIndex = settings.yearFillColorMode.ordinal,
        onSelectedIndexChange = { idx -> onUpdateSettings(settings.copy(yearFillColorMode = fillModes[idx])) },
        modifier = Modifier.fillMaxWidth(),
    )
    if (settings.yearFillColorMode == YearFillColorMode.CUSTOM_SOLID) {
        ColorPickerSection(
            label = "Active dots / ticks / bar color",
            color = settings.yearFillColor,
            allowAlpha = false,
            isForeground = true,
            colors = colors,
            onColorChange = { onUpdateSettings(settings.copy(yearFillColor = it)) },
        )
    } else if (settings.yearFillColorMode == YearFillColorMode.CUSTOM_GRADIENT) {
        GradientEditorSection(
            gradient = settings.yearGradient,
            defaultGradient = CustomGradient.DEFAULT_PROGRESS,
            colors = colors,
            onGradientChange = { onUpdateSettings(settings.copy(yearGradient = it)) },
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
private fun BrightnessSettings(
    settings: WhatWidgetSettings,
    colors: WhatWidgetColors,
    onUpdateSettings: (WhatWidgetSettings) -> Unit,
) {
    Text(
        text = "1×1 sun outline whose inner fill tracks live screen brightness. Tap on the lock screen (no unlock needed) to expand into a 1×2 / 2×1 native glass Control Center pill slider.",
        fontSize = 13.sp,
        color = colors.secondary,
    )

    DropdownSelectorRow(
        title = "Expand Direction",
        options = BrightnessExpandDirection.entries,
        selected = settings.brightnessExpandDirection,
        labelOf = { it.label },
        colors = colors,
        onSelect = { onUpdateSettings(settings.copy(brightnessExpandDirection = it)) },
    )

    SettingSwitchRow(
        title = "Auto-Collapse After Adjusting",
        subtitle = "Automatically collapse back to 1×1 three seconds after releasing the slider",
        checked = settings.brightnessAutoCollapse,
        colors = colors,
        onCheckedChange = { onUpdateSettings(settings.copy(brightnessAutoCollapse = it)) },
    )

    HorizontalDivider()

    WidgetOverrideSection(
        kind = WidgetKind.BRIGHTNESS,
        settings = settings,
        colors = colors,
        foregroundLabel = "Custom sun & slider fill color",
        onUpdateSettings = onUpdateSettings,
    )
}

@Composable
private fun SoundModeSettings(
    settings: WhatWidgetSettings,
    colors: WhatWidgetColors,
    onUpdateSettings: (WhatWidgetSettings) -> Unit,
) {
    Text(
        text = "1×1 ringer state icon (Sound, Vibrate, Silent). Tap on the lock screen (no unlock needed) to expand into a Control Center-style sliding selector.",
        fontSize = 13.sp,
        color = colors.secondary,
    )

    DropdownSelectorRow(
        title = "Expand Direction",
        options = BrightnessExpandDirection.entries,
        selected = settings.soundModeExpandDirection,
        labelOf = { it.label },
        colors = colors,
        onSelect = { onUpdateSettings(settings.copy(soundModeExpandDirection = it)) },
    )

    SettingSwitchRow(
        title = "Auto-Collapse After Switching",
        subtitle = "Automatically collapse back to 1×1 three seconds after choosing a mode",
        checked = settings.soundModeAutoCollapse,
        colors = colors,
        onCheckedChange = { onUpdateSettings(settings.copy(soundModeAutoCollapse = it)) },
    )

    HorizontalDivider()

    Text("1×1 DND Icon Style", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.primary)
    val dndIconStyles = SoundModeDndIconStyle.entries
    SegmentButton(
        items = dndIconStyles.map { it.label },
        selectedIndex = settings.soundModeDndIconStyle.ordinal,
        onSelectedIndexChange = { idx -> onUpdateSettings(settings.copy(soundModeDndIconStyle = dndIconStyles[idx])) },
        modifier = Modifier.fillMaxWidth(),
    )

    HorizontalDivider()

    val palette = settings.soundModePalette
    val appearance = settings.effectiveAppearance(WidgetKind.SOUND_MODE)
    val baseFg = if (appearance.useCustomForegroundColor) appearance.foregroundColor else android.graphics.Color.WHITE
    val isLightFg = (0.299f * android.graphics.Color.red(baseFg) +
        0.587f * android.graphics.Color.green(baseFg) +
        0.114f * android.graphics.Color.blue(baseFg)) / 255f > 0.45f
    val autoTrackColor = if (isLightFg) 0x54000000 else 0x26000000
    val autoSelectedIconColor = if (isLightFg) 0xE614161A.toInt() else android.graphics.Color.WHITE
    val auto1x1DndIconColor = if (settings.soundModeDndIconStyle == SoundModeDndIconStyle.FILLED_CIRCLE) {
        android.graphics.Color.WHITE
    } else {
        SoundModePalette.DEFAULT_DND_1X1_ICON_ONLY_COLOR
    }
    val hasCustomPalette = palette != SoundModePalette()

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text("Colors", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = colors.primary)
        if (hasCustomPalette) {
            Button(
                onClick = { onUpdateSettings(settings.copy(soundModePalette = SoundModePalette())) },
                modifier = Modifier.height(30.dp),
            ) {
                Text("Reset", fontSize = 12.sp)
            }
        }
    }

    PaletteSwatchRow(
        title = "Selector Icons",
        subtitle = "Unselected selector icons & 1×1 ringer icon",
        color = palette.iconsColor ?: baseFg,
        isAuto = palette.iconsColor == null,
        allowAlpha = false,
        colors = colors,
        onColorChange = { onUpdateSettings(settings.copy(soundModePalette = palette.copy(iconsColor = it))) },
    )
    PaletteSwatchRow(
        title = "Dark Track",
        subtitle = "Inner full-pill background behind selector options",
        color = palette.trackColor ?: autoTrackColor,
        isAuto = palette.trackColor == null,
        allowAlpha = true,
        colors = colors,
        onColorChange = { onUpdateSettings(settings.copy(soundModePalette = palette.copy(trackColor = it))) },
    )
    PaletteSwatchRow(
        title = "Selector Pill",
        subtitle = "Sliding highlight behind the active mode",
        color = palette.selectorPillColor ?: baseFg,
        isAuto = palette.selectorPillColor == null,
        allowAlpha = false,
        colors = colors,
        onColorChange = { onUpdateSettings(settings.copy(soundModePalette = palette.copy(selectorPillColor = it))) },
    )
    PaletteSwatchRow(
        title = "Selected Icon",
        subtitle = "Active icon inside the sliding selector pill",
        color = palette.selectedIconColor ?: autoSelectedIconColor,
        isAuto = palette.selectedIconColor == null,
        allowAlpha = false,
        colors = colors,
        onColorChange = { onUpdateSettings(settings.copy(soundModePalette = palette.copy(selectedIconColor = it))) },
    )
    PaletteSwatchRow(
        title = "DND Cover",
        subtitle = "Expanded swipe cover tint (auto-shaded into a gradient)",
        color = palette.dndCoverColor,
        isAuto = false,
        allowAlpha = false,
        colors = colors,
        onColorChange = { onUpdateSettings(settings.copy(soundModePalette = palette.copy(dndCoverColor = it))) },
    )
    PaletteSwatchRow(
        title = "DND Cover Icon",
        subtitle = "Crescent moon icon sliding with the cover",
        color = palette.dndCoverIconColor,
        isAuto = false,
        allowAlpha = false,
        colors = colors,
        onColorChange = { onUpdateSettings(settings.copy(soundModePalette = palette.copy(dndCoverIconColor = it))) },
    )
    PaletteSwatchRow(
        title = "1×1 DND Circle Background",
        subtitle = "Filled circle behind the moon in Circle Fill mode",
        color = palette.dnd1x1CircleColor,
        isAuto = false,
        allowAlpha = false,
        colors = colors,
        onColorChange = { onUpdateSettings(settings.copy(soundModePalette = palette.copy(dnd1x1CircleColor = it))) },
    )
    PaletteSwatchRow(
        title = "1×1 DND Icon",
        subtitle = "Crescent moon in both Icon Only & Circle Fill modes",
        color = palette.dnd1x1IconColor ?: auto1x1DndIconColor,
        isAuto = palette.dnd1x1IconColor == null,
        allowAlpha = false,
        colors = colors,
        onColorChange = { onUpdateSettings(settings.copy(soundModePalette = palette.copy(dnd1x1IconColor = it))) },
    )

    HorizontalDivider()

    WidgetOverrideSection(
        kind = WidgetKind.SOUND_MODE,
        settings = settings,
        colors = colors,
        foregroundLabel = "Custom base foreground color",
        onUpdateSettings = onUpdateSettings,
    )
}

@Composable
private fun PaletteSwatchRow(
    title: String,
    subtitle: String,
    color: Int,
    isAuto: Boolean,
    allowAlpha: Boolean,
    colors: WhatWidgetColors,
    onColorChange: (Int) -> Unit,
) {
    var showDialog by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SquircleShape(12.dp))
            .clickable { showDialog = true }
            .padding(vertical = 6.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = colors.primary)
            Text(subtitle, fontSize = 12.sp, color = colors.secondary)
        }
        Text(
            text = if (isAuto) "Auto" else formatHex(color, allowAlpha),
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            color = colors.secondary,
        )
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(Color(color))
                .border(1.dp, colors.divider, CircleShape),
        )
    }

    if (showDialog) {
        ColorPickerDialog(
            title = title,
            initialColor = color,
            allowAlpha = allowAlpha,
            colors = colors,
            onDismiss = { showDialog = false },
            onConfirm = { picked ->
                showDialog = false
                onColorChange(picked)
            },
        )
    }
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
