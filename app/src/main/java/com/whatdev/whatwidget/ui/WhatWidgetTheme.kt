package com.whatdev.whatwidget.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.whatdev.whatwidget.AudioDeviceType
import com.whatdev.whatwidget.BackgroundMode
import com.whatdev.whatwidget.BatterySnapshot
import com.whatdev.whatwidget.BrightnessSliderView
import com.whatdev.whatwidget.CardShape
import com.whatdev.whatwidget.ConnectedAudioBattery
import com.whatdev.whatwidget.RingerMode
import com.whatdev.whatwidget.RingerSelectorView
import com.whatdev.whatwidget.WeatherCondition
import com.whatdev.whatwidget.WeatherSnapshot
import com.whatdev.whatwidget.WhatWidgetCardView
import com.whatdev.whatwidget.WhatWidgetSettings
import com.whatdev.whatwidget.WidgetKind
import io.github.suqi8.coui.kmp.basic.SmallTitle
import io.github.suqi8.coui.kmp.basic.Switch
import io.github.suqi8.coui.kmp.basic.Text
import io.github.suqi8.coui.kmp.blur.LayerBackdrop
import io.github.suqi8.coui.kmp.blur.ViewBlurStyle
import io.github.suqi8.coui.kmp.blur.couiViewBlur
import io.github.suqi8.coui.kmp.effect.MaterialBackdropProvider
import io.github.suqi8.coui.kmp.squircle.SquircleShape
import io.github.suqi8.coui.kmp.theme.darkColorScheme
import io.github.suqi8.coui.kmp.theme.lightColorScheme

internal class WhatWidgetColors(val dark: Boolean) {
    val canvas = if (dark) Color.Black else Color(0xFFF0F1F2)
    val card = if (dark) Color(0xFF1A1A1A) else Color.White
    val primary = if (dark) Color(0xE6FFFFFF) else Color(0xE6000000)
    val secondary = if (dark) Color(0x8AFFFFFF) else Color(0x8A000000)
    val divider = if (dark) Color(0x2BFFFFFF) else Color(0x1A000000)
    val accent = if (dark) Color(0xFF2196F3) else Color(0xFF007AFF)
    val warningText = if (dark) Color(0xFFFFB74D) else Color(0xFFE65100)
    val okText = if (dark) Color(0xFF66BB6A) else Color(0xFF2E7D32)

    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = accent,
        primaryText = accent,
        labelTheme = accent,
        primaryTextOnPopup = accent,
        backgroundWithCard = canvas,
        surfaceWithCard = canvas,
        cardBackground = card,
        labelPrimary = primary,
        labelSecondary = secondary,
        divider = divider,
        secondaryButton = if (dark) Color(0xFF303030) else Color(0xFFECEEEF),
        sliderBackground = if (dark) Color(0xFF333333) else Color(0xFFD6D6D6),
    )
}

@Composable
internal fun rememberCouiBackdrop(backdrop: LayerBackdrop): MaterialBackdropProvider = remember(backdrop) {
    MaterialBackdropProvider { spec, shape ->
        Modifier.couiViewBlur(
            backdrop,
            ViewBlurStyle(spec.blurRadiusPx, spec.layer1, spec.mode1, spec.layer2, spec.mode2),
            shape,
        )
    }
}

@Composable
internal fun SectionLabel(title: String) {
    SmallTitle(
        text = title,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
    )
}

@Composable
internal fun SettingSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    enabled: Boolean = true,
    colors: WhatWidgetColors,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = if (enabled) colors.primary else colors.secondary,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    fontSize = 13.sp,
                    color = colors.secondary,
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}

private fun previewTimeMs(hour: Int, minute: Int): Long =
    java.util.Calendar.getInstance().apply {
        set(java.util.Calendar.HOUR_OF_DAY, hour)
        set(java.util.Calendar.MINUTE, minute)
        set(java.util.Calendar.SECOND, 0)
        set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

private val PREVIEW_WEATHER_SAMPLES = listOf(
    WeatherSnapshot(
        currentC = 3, lowC = -7, highC = 4, condition = WeatherCondition.PARTLY_CLOUDY,
        windSpeedKmh = 14, windDegrees = 225,
        sunriseMs = previewTimeMs(6, 42), sunsetMs = previewTimeMs(18, 3),
        latitude = 40.71, longitude = -74.01, previewNowMs = previewTimeMs(15, 25),
    ),
    WeatherSnapshot(
        currentC = 19, lowC = 11, highC = 23, condition = WeatherCondition.CLEAR,
        isNight = true, windSpeedKmh = 2, windDegrees = 180,
        sunriseMs = previewTimeMs(6, 42), sunsetMs = previewTimeMs(18, 3),
        latitude = 40.71, longitude = -74.01, previewNowMs = previewTimeMs(22, 30),
    ),
    WeatherSnapshot(
        currentC = 8, lowC = 4, highC = 13, condition = WeatherCondition.CLEAR,
        isNight = true, windSpeedKmh = 11, windDegrees = 90,
        sunriseMs = previewTimeMs(6, 42), sunsetMs = previewTimeMs(18, 3),
        latitude = 40.71, longitude = -74.01, previewNowMs = previewTimeMs(0, 20),
    ),
    WeatherSnapshot(
        currentC = 31, lowC = 22, highC = 34, condition = WeatherCondition.CLEAR,
        windSpeedKmh = 28, windDegrees = 315,
        sunriseMs = previewTimeMs(6, 15), sunsetMs = previewTimeMs(19, 45),
        latitude = 40.71, longitude = -74.01, previewNowMs = previewTimeMs(12, 30),
    ),
    WeatherSnapshot(
        currentC = 14, lowC = 10, highC = 19, condition = WeatherCondition.RAIN,
        windSpeedKmh = 46, windDegrees = 45,
        sunriseMs = previewTimeMs(6, 42), sunsetMs = previewTimeMs(18, 3),
        latitude = 40.71, longitude = -74.01, previewNowMs = previewTimeMs(9, 20),
    ),
    WeatherSnapshot(
        currentC = -9, lowC = -15, highC = -4, condition = WeatherCondition.SNOW,
        isNight = true, windSpeedKmh = 68, windDegrees = 135,
        sunriseMs = previewTimeMs(7, 10), sunsetMs = previewTimeMs(17, 18),
        latitude = 40.71, longitude = -74.01, previewNowMs = previewTimeMs(4, 10),
    ),
    WeatherSnapshot(
        currentC = 16, lowC = 12, highC = 21, condition = WeatherCondition.THUNDERSTORM,
        windSpeedKmh = 54, windDegrees = 270,
        sunriseMs = previewTimeMs(6, 42), sunsetMs = previewTimeMs(18, 3),
        latitude = 40.71, longitude = -74.01, previewNowMs = previewTimeMs(17, 15),
    ),
)

private val PREVIEW_SYSTEM_PERCENT_SAMPLES = listOf<Int?>(null, 18, 56, 91)

private val PREVIEW_BATTERY_SAMPLES = listOf(
    BatterySnapshot(
        levelPercent = 74,
        isCharging = false,
        isPlugged = false,
        isFull = false,
        remainingMs = (14 * 60L + 25L) * 60_000L,
    ),
    BatterySnapshot(
        levelPercent = 82,
        isCharging = true,
        isPlugged = true,
        isFull = false,
        remainingMs = 35L * 60_000L,
        audioDevice = ConnectedAudioBattery("WH-1000XM5", 65, AudioDeviceType.HEADPHONES),
    ),
    BatterySnapshot(
        levelPercent = 54,
        isCharging = false,
        isPlugged = false,
        isFull = false,
        remainingMs = (9 * 60L + 40L) * 60_000L,
        audioDevice = ConnectedAudioBattery("OnePlus Buds", 20, AudioDeviceType.EARBUDS),
    ),
    BatterySnapshot(
        levelPercent = 68,
        isCharging = true,
        isPlugged = true,
        isFull = false,
        remainingMs = 35L * 60_000L,
    ),
    BatterySnapshot(
        levelPercent = 92,
        isCharging = false,
        isPlugged = false,
        isFull = false,
        remainingMs = (28 * 60L + 15L) * 60_000L,
    ),
    BatterySnapshot(
        levelPercent = 14,
        isCharging = false,
        isPlugged = false,
        isFull = false,
        isPowerSave = true,
        remainingMs = (1 * 60L + 12L) * 60_000L,
    ),
    BatterySnapshot(
        levelPercent = 100,
        isCharging = false,
        isPlugged = true,
        isFull = true,
        remainingMs = null,
    ),
)

@Composable
internal fun WidgetPreviewBanner(
    settings: WhatWidgetSettings,
    maxTorchStrength: Int,
    colors: WhatWidgetColors,
    onlyKind: WidgetKind? = null,
    showCaption: Boolean = true,
) {
    var previewTorchOn by remember { mutableStateOf(false) }
    var previewTorchLevel by remember { mutableIntStateOf(1) }
    var previewWeatherIdx by remember { mutableIntStateOf(0) }
    var previewYearIdx by remember { mutableIntStateOf(0) }
    var previewCpuIdx by remember { mutableIntStateOf(0) }
    var previewRamIdx by remember { mutableIntStateOf(0) }
    var previewStorageIdx by remember { mutableIntStateOf(0) }
    var previewBatteryIdx by remember { mutableIntStateOf(0) }
    var previewBrightness by remember { mutableFloatStateOf(0.65f) }
    var previewRingerMode by remember { mutableStateOf(RingerMode.SOUND) }
    var previewDndEnabled by remember { mutableStateOf(false) }

    val previewYearSamples = remember {
        listOf(
            null, // Live current date/time
            java.util.Calendar.getInstance().apply { set(2026, 2, 25, 14, 30, 0) }.timeInMillis, // ~23%
            java.util.Calendar.getInstance().apply { set(2026, 8, 2, 16, 0, 0) }.timeInMillis,   // ~67%
            java.util.Calendar.getInstance().apply { set(2026, 11, 14, 18, 0, 0) }.timeInMillis, // ~95%
        )
    }

    val kinds = remember(onlyKind) {
        if (onlyKind != null) {
            listOf(onlyKind)
        } else {
            listOf(
                WidgetKind.TEMPERATURE,
                WidgetKind.SUN_PATH,
                WidgetKind.SUN_MAP,
                WidgetKind.WIND,
                WidgetKind.CPU,
                WidgetKind.RAM,
                WidgetKind.STORAGE,
                WidgetKind.BATTERY_TIME,
                WidgetKind.WALLET,
                WidgetKind.YEAR_PROGRESS,
                WidgetKind.FLASHLIGHT,
                WidgetKind.BRIGHTNESS,
                WidgetKind.SOUND_MODE,
                WidgetKind.TEXT,
            )
        }
    }
    val focused = onlyKind != null
    val cardHeight = if (focused) 92.dp else 76.dp
    val wideWidth = if (focused) 188.dp else 156.dp

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (focused) 124.dp else 132.dp)
                .clip(SquircleShape(24.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF2B6CE0), Color(0xFF8E5BD8), Color(0xFFFF8A65)),
                    ),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = if (focused) {
                    Modifier.padding(horizontal = 16.dp)
                } else {
                    Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (kind in kinds) {
                    val cardMod = if (kind == WidgetKind.TEXT ||
                        kind == WidgetKind.SUN_MAP ||
                        kind == WidgetKind.YEAR_PROGRESS ||
                        kind == WidgetKind.BATTERY_TIME
                    ) {
                        Modifier.width(wideWidth).height(cardHeight)
                    } else {
                        Modifier.size(cardHeight)
                    }
                    // Key on kind so switching selected widget in focused mode recreates the preview view.
                    androidx.compose.runtime.key(kind) {
                        AndroidView(
                            factory = { ctx ->
                                WhatWidgetCardView(ctx, kind).apply {
                                    when {
                                        kind == WidgetKind.FLASHLIGHT -> {
                                            isClickable = true
                                            setOnClickListener {
                                                if (!previewTorchOn) {
                                                    previewTorchOn = true
                                                    previewTorchLevel = 1
                                                } else if (previewTorchLevel < maxTorchStrength) {
                                                    previewTorchLevel += 1
                                                } else {
                                                    previewTorchOn = false
                                                }
                                                setTorchState(previewTorchOn, previewTorchLevel, maxTorchStrength)
                                            }
                                        }
                                        kind.isWeather -> {
                                            isClickable = true
                                            setOnClickListener {
                                                previewWeatherIdx = (previewWeatherIdx + 1) % PREVIEW_WEATHER_SAMPLES.size
                                                setWeather(PREVIEW_WEATHER_SAMPLES[previewWeatherIdx])
                                            }
                                        }
                                        kind == WidgetKind.YEAR_PROGRESS -> {
                                            isClickable = true
                                            setOnClickListener {
                                                previewYearIdx = (previewYearIdx + 1) % previewYearSamples.size
                                                setPreviewTimeMs(previewYearSamples[previewYearIdx])
                                            }
                                        }
                                        kind == WidgetKind.CPU -> {
                                            isClickable = true
                                            setOnClickListener {
                                                previewCpuIdx = (previewCpuIdx + 1) % PREVIEW_SYSTEM_PERCENT_SAMPLES.size
                                                setPreviewPercent(PREVIEW_SYSTEM_PERCENT_SAMPLES[previewCpuIdx])
                                            }
                                        }
                                        kind == WidgetKind.RAM -> {
                                            isClickable = true
                                            setOnClickListener {
                                                previewRamIdx = (previewRamIdx + 1) % PREVIEW_SYSTEM_PERCENT_SAMPLES.size
                                                setPreviewPercent(PREVIEW_SYSTEM_PERCENT_SAMPLES[previewRamIdx])
                                            }
                                        }
                                        kind == WidgetKind.STORAGE -> {
                                            isClickable = true
                                            setOnClickListener {
                                                previewStorageIdx =
                                                    (previewStorageIdx + 1) % PREVIEW_SYSTEM_PERCENT_SAMPLES.size
                                                setPreviewPercent(PREVIEW_SYSTEM_PERCENT_SAMPLES[previewStorageIdx])
                                            }
                                        }
                                        kind == WidgetKind.BATTERY_TIME -> {
                                            isClickable = true
                                            setOnClickListener {
                                                previewBatteryIdx =
                                                    (previewBatteryIdx + 1) % PREVIEW_BATTERY_SAMPLES.size
                                                setPreviewBattery(PREVIEW_BATTERY_SAMPLES[previewBatteryIdx])
                                            }
                                        }
                                        kind == WidgetKind.BRIGHTNESS -> {
                                            isClickable = true
                                            setOnClickListener {
                                                previewBrightness = when {
                                                    previewBrightness < 0.30f -> 0.65f
                                                    previewBrightness < 0.80f -> 1.00f
                                                    else -> 0.20f
                                                }
                                                setBrightness(previewBrightness)
                                            }
                                        }
                                        kind == WidgetKind.SOUND_MODE -> {
                                            isClickable = true
                                            setOnClickListener {
                                                if (previewDndEnabled) {
                                                    previewDndEnabled = false
                                                    setDndEnabled(false)
                                                } else if (previewRingerMode == RingerMode.SILENT) {
                                                    previewDndEnabled = true
                                                    setDndEnabled(true)
                                                } else {
                                                    previewRingerMode = RingerMode.fromIndex((previewRingerMode.index + 1) % 3)
                                                    setRingerMode(previewRingerMode)
                                                }
                                            }
                                        }
                                    }
                                }
                            },
                            update = { view ->
                                view.render(settings)
                                when {
                                    kind == WidgetKind.FLASHLIGHT ->
                                        view.setTorchState(previewTorchOn, previewTorchLevel, maxTorchStrength)
                                    kind.isWeather ->
                                        view.setWeather(PREVIEW_WEATHER_SAMPLES[previewWeatherIdx])
                                    kind == WidgetKind.YEAR_PROGRESS ->
                                        view.setPreviewTimeMs(previewYearSamples[previewYearIdx])
                                    kind == WidgetKind.CPU ->
                                        view.setPreviewPercent(PREVIEW_SYSTEM_PERCENT_SAMPLES[previewCpuIdx])
                                    kind == WidgetKind.RAM ->
                                        view.setPreviewPercent(PREVIEW_SYSTEM_PERCENT_SAMPLES[previewRamIdx])
                                    kind == WidgetKind.STORAGE ->
                                        view.setPreviewPercent(PREVIEW_SYSTEM_PERCENT_SAMPLES[previewStorageIdx])
                                    kind == WidgetKind.BATTERY_TIME ->
                                        view.setPreviewBattery(PREVIEW_BATTERY_SAMPLES[previewBatteryIdx])
                                    kind == WidgetKind.BRIGHTNESS ->
                                        view.setBrightness(previewBrightness)
                                    kind == WidgetKind.SOUND_MODE -> {
                                        view.setRingerMode(previewRingerMode)
                                        view.setDndEnabled(previewDndEnabled)
                                    }
                                }
                            },
                            modifier = cardMod,
                        )
                    }
                    // In focused Brightness preview, also show the draggable expanded slider right beside the 1×1 icon.
                    if (focused && kind == WidgetKind.BRIGHTNESS) {
                        val appearance = settings.effectiveAppearance(WidgetKind.BRIGHTNESS)
                        val sliderShape = if (appearance.shape == CardShape.PILL) {
                            androidx.compose.foundation.shape.RoundedCornerShape(999.dp)
                        } else {
                            SquircleShape(24.dp)
                        }
                        val bgTint = if (appearance.backgroundMode == BackgroundMode.SOLID) {
                            Color(appearance.solidBackgroundColor)
                        } else {
                            Color(0x52FFFFFF)
                        }
                        Box(
                            modifier = Modifier
                                .width(wideWidth)
                                .height(cardHeight)
                                .clip(sliderShape)
                                .background(bgTint),
                        ) {
                            AndroidView(
                                factory = { ctx ->
                                    BrightnessSliderView(ctx, isHorizontal = true).apply {
                                        onBrightnessDrag = { previewBrightness = it }
                                        onBrightnessCommit = { previewBrightness = it }
                                    }
                                },
                                update = { slider ->
                                    val fg = if (appearance.useCustomForegroundColor) appearance.foregroundColor else null
                                    slider.setCustomForeground(fg)
                                    slider.setBrightness(previewBrightness)
                                },
                                modifier = Modifier.matchParentSize(),
                            )
                        }
                    }
                    // In focused Sound Mode preview, show the live interactive 2×1 selector beside the 1×1 icon.
                    if (focused && kind == WidgetKind.SOUND_MODE) {
                        val appearance = settings.effectiveAppearance(WidgetKind.SOUND_MODE)
                        val selectorShape = if (appearance.shape == CardShape.PILL) {
                            androidx.compose.foundation.shape.RoundedCornerShape(999.dp)
                        } else {
                            SquircleShape(24.dp)
                        }
                        val bgTint = if (appearance.backgroundMode == BackgroundMode.SOLID) {
                            Color(appearance.solidBackgroundColor)
                        } else {
                            Color(0x52FFFFFF)
                        }
                        Box(
                            modifier = Modifier
                                .width(wideWidth)
                                .height(cardHeight)
                                .clip(selectorShape)
                                .background(bgTint),
                        ) {
                            AndroidView(
                                factory = { ctx ->
                                    RingerSelectorView(ctx).apply {
                                        setOrientation(horizontal = true)
                                        onModeChanged = { previewRingerMode = it }
                                        onDndChanged = { previewDndEnabled = it }
                                    }
                                },
                                update = { selector ->
                                    val fg = if (appearance.useCustomForegroundColor) appearance.foregroundColor else null
                                    selector.setCustomForeground(fg)
                                    selector.setPalette(settings.soundModePalette)
                                    selector.setRingerMode(previewRingerMode, animate = true)
                                    selector.setDndEnabled(previewDndEnabled, animate = true)
                                },
                                modifier = Modifier.matchParentSize(),
                            )
                        }
                    }
                }
            }
        }
        if (showCaption) {
            Text(
                text = if (focused) {
                    "Tap preview to cycle sample states · real ColorOS glass renders on lock screen"
                } else {
                    "Scroll & tap widgets to preview states · real ColorOS glass renders on lock screen"
                },
                fontSize = 12.sp,
                color = colors.secondary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}
