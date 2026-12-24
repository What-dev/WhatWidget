package com.whatdev.whatwidget

import android.content.SharedPreferences
import android.graphics.Color
import kotlin.math.roundToInt

/**
 * Identity, constants, and shared settings for WhatWidget across the config app and the hooked
 * ColorOS host processes (`com.android.systemui` and `com.oplus.wallpapers`).
 */
object WhatWidgetSpec {
    const val PACKAGE = "com.whatdev.whatwidget"
    const val GROUP_LABEL = "WhatWidget"
    const val TAG = "WhatWidget"
    const val VERSION = "1.6.2"
    const val GITHUB_URL = "https://github.com/What-dev/WhatWidget"
    const val RELEASES_URL = "https://github.com/What-dev/WhatWidget/releases"
    const val LATEST_RELEASE_API_URL = "https://api.github.com/repos/What-dev/WhatWidget/releases/latest"

    const val SYSTEM_UI = "com.android.systemui"
    const val EDITOR = "com.oplus.wallpapers"
    const val WIDGET_PLUGIN = "com.oplus.keyguard.style.widgets"

    /** Lock screen display area bitmask in `CardConfigInfo`. */
    const val DISPLAY_AREA_LOCK_SCREEN = 64

    /** Corner radius as a percentage of the card's short edge (matches stock ColorOS cards). */
    const val CORNER_PERCENT = 27

    /** Live lock screen cards receive cardIds above this threshold; editor previews do not. */
    const val BASE_CARD_ID = 1_000_000

    /** ColorOS Pantanal size codes verified against `CardCenterViewModel.getCardSize`. */
    const val SIZE_1X1 = 10
    const val SIZE_2X1 = 5
}

enum class WidgetKind(
    val type: Int,
    val key: String,
    val colorOsSize: Int,
    val label: String,
) {
    /** 1x1 square flashlight toggle ("WHW\x45"). */
    FLASHLIGHT(0x57485745, "flashlight", WhatWidgetSpec.SIZE_1X1, "Flashlight"),

    /** 2x1 wide custom text card ("WHW\x46"). */
    TEXT(0x57485746, "text", WhatWidgetSpec.SIZE_2X1, "Text"),

    /** 1x1 iOS complication-style open-gauge temperature widget ("WHW\x47"). */
    TEMPERATURE(0x57485747, "temperature", WhatWidgetSpec.SIZE_1X1, "Temperature"),

    /** 1x1 Wind Speed & Direction complication with Ring, Comet, and Dial styles ("WHW\x49"). */
    WIND(0x57485749, "wind", WhatWidgetSpec.SIZE_1X1, "Wind"),

    /** 1x1 sunrise/sunset solar-path wave complication ("WHW\x4C"). */
    SUN_PATH(0x5748574C, "sun_path", WhatWidgetSpec.SIZE_1X1, "Sun Path"),

    /** 2x1 Apple-styled world day/night terminator sun map ("WHW\x4D"). */
    SUN_MAP(0x5748574D, "sun_map", WhatWidgetSpec.SIZE_2X1, "Sun Map"),

    /** 1x1 Google Wallet quick-launch shortcut ("WHW\x4E"). */
    WALLET(0x5748574E, "wallet", WhatWidgetSpec.SIZE_1X1, "Wallet"),

    /** 2x1 Year / Month / Week / Day progress complication ("WHW\x4F"). */
    YEAR_PROGRESS(0x5748574F, "year_progress", WhatWidgetSpec.SIZE_2X1, "Year Progress"),

    /** 1x1 open-gauge CPU load complication with IC chip icon ("WHW\x50"). */
    CPU(0x57485750, "cpu", WhatWidgetSpec.SIZE_1X1, "CPU"),

    /** 1x1 open-gauge RAM usage complication with DIMM stick icon ("WHW\x51"). */
    RAM(0x57485751, "ram", WhatWidgetSpec.SIZE_1X1, "RAM"),

    /** 1x1 open-gauge internal storage usage complication with hard drive icon ("WHW\x52"). */
    STORAGE(0x57485752, "storage", WhatWidgetSpec.SIZE_1X1, "Storage"),

    /** 2x1 Battery time remaining & charge-time complication ("WHW\x53"). */
    BATTERY_TIME(0x57485753, "battery_time", WhatWidgetSpec.SIZE_2X1, "Battery Time"),

    /** 1x1 collapsible brightness control widget expanding to a 1x2 / 2x1 Control Center slider ("WHW\x54"). */
    BRIGHTNESS(0x57485754, "brightness", WhatWidgetSpec.SIZE_1X1, "Brightness"),

    /** 1x1 collapsible sound-mode selector expanding to a 1x2 / 2x1 Sound / Vibrate / Silent pill ("WHW\x55"). */
    SOUND_MODE(0x57485755, "sound_mode", WhatWidgetSpec.SIZE_1X1, "Sound Mode");

    val isWeather: Boolean
        get() = this == TEMPERATURE ||
                this == WIND ||
                this == SUN_PATH ||
                this == SUN_MAP

    val isSystemInfo: Boolean
        get() = this == CPU ||
                this == RAM ||
                this == STORAGE

    val url: String = "whatwidget://${WhatWidgetSpec.PACKAGE}/$key"

    companion object {
        fun fromType(type: Int): WidgetKind? = entries.firstOrNull { it.type == type }
    }
}

enum class BackgroundMode(val key: String, val label: String) {
    /** Native ColorOS 17 XCard material: dynamic wallpaper tint, glass blur, and contour glow. */
    STOCK("stock", "Stock Glass"),

    /** Pure SurfaceFlinger frosted window blur (`com.oplus.posteffect.BlurDrawable`). */
    BLUR("blur", "Pure Blur"),

    /** Custom solid (or translucent) color card background. */
    SOLID("solid", "Solid Color");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: STOCK
    }
}

enum class FlashlightBrightnessMode(val key: String, val label: String) {
    /** Keep the system / Quick Settings flashlight brightness (`setTorchMode`). */
    SYSTEM("system", "System"),

    /** Cycle through brightness steps on each tap (`Off → 1 → … → Max → Off`). */
    CYCLE("cycle", "Cycle");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

enum class CardShape(val key: String, val label: String) {
    /** Keeps ColorOS's stock squircle (leaves host corners untouched for other modules). */
    DEFAULT("default", "Default"),

    /** Circle on 1×1 widgets, pill on 2×1 widgets. */
    PILL("pill", "Circle / Pill");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

enum class OtherWidgetsMode(val key: String, val label: String) {
    /** Leaves stock and third-party lock screen widgets completely untouched. */
    UNTOUCHED("untouched", "Off"),

    /** Inherits shape & background style from General defaults. */
    GENERAL("general", "Follow General"),

    /** Uses an independent custom appearance for stock & third-party widgets. */
    CUSTOM("custom", "Custom");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: UNTOUCHED
    }
}

enum class TemperatureUnit(val key: String, val label: String) {
    CELSIUS("c", "°C"),
    FAHRENHEIT("f", "°F");

    fun convertFromCelsius(celsius: Int): Int =
        if (this == FAHRENHEIT) (celsius * 9f / 5f + 32f).roundToInt() else celsius

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: CELSIUS
    }
}

enum class WindSpeedUnit(val key: String, val label: String) {
    KMH("kmh", "km/h"),
    MPH("mph", "mph");

    fun convertFromKmh(kmh: Int): Int =
        if (this == MPH) (kmh * 0.621371f).roundToInt() else kmh

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: KMH
    }
}

enum class GaugeColorMode(val key: String, val label: String) {
    /** Data-mapped color gradient (e.g., cold→hot for temperature, calm→gale for wind). */
    DEFAULT("default", "Default"),

    /** Uses the widget's foreground/icon color. */
    FOLLOW_ICON("follow_icon", "Follow Icon"),

    /** User-customized multi-stop gradient. */
    CUSTOM_GRADIENT("custom_gradient", "Gradient");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

enum class SystemGaugeColorMode(val key: String, val label: String) {
    /** Full 270° green (0%) → yellow → orange → red (100%) load gradient bar. */
    LOAD_GRADIENT("gradient", "Load Gradient"),

    /** Uses the widget's foreground/icon color. */
    FOLLOW_ICON("follow_icon", "Follow Icon"),

    /** User-chosen custom solid gauge bar color. */
    CUSTOM("custom", "Custom Color"),

    /** User-customized multi-stop gradient. */
    CUSTOM_GRADIENT("custom_gradient", "Gradient");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: LOAD_GRADIENT
    }
}

enum class BatteryTimeFormat(val key: String, val label: String) {
    /** Total hours and minutes, e.g. "14h 25m" or "28h 15m". */
    HOURS_MINUTES("hm", "Hours (28h 15m)"),

    /** Days and hours when >= 24h, e.g. "1d 4h", otherwise "14h 25m". */
    DAYS_HOURS("dh", "Days (1d 4h)");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: HOURS_MINUTES
    }
}

enum class BatteryBarColorMode(val key: String, val label: String) {
    /** Dynamic status color: green (>25% / charging), amber (16–25% / saver), red (<=15%). */
    BATTERY_LEVEL("level", "Battery Level"),

    /** Uses the widget's foreground/text color. */
    FOLLOW_TEXT("follow_text", "Follow Text"),

    /** User-chosen custom progress bar color. */
    CUSTOM("custom", "Custom Color"),

    /** User-customized multi-stop gradient. */
    CUSTOM_GRADIENT("custom_gradient", "Gradient");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: BATTERY_LEVEL
    }
}

enum class BatteryDualStyle(val key: String, val label: String) {
    /** Two 270° open-arc gauges side by side (Phone + Headphones/Earbuds). */
    DUAL_GAUGES("gauges", "Dual Gauges"),

    /** Two stacked inline capsule bar rows (icon + bar + %) inside the 2×1 card. */
    INLINE_BARS("inline_bars", "Inline Bars");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: DUAL_GAUGES
    }
}

enum class AudioDeviceType {
    HEADPHONES,
    EARBUDS,
}

data class ConnectedAudioBattery(
    val name: String,
    val levelPercent: Int,
    val deviceType: AudioDeviceType = AudioDeviceType.HEADPHONES,
)

enum class BrightnessExpandDirection(val key: String, val label: String) {
    /** Automatically expands into open space (up at top, down at bottom, left/right in middle). */
    AUTO("auto", "Auto"),

    /** Always expand downward into a vertical 1×2 slider. */
    DOWN("down", "Down"),

    /** Always expand upward into a vertical 1×2 slider. */
    UP("up", "Up"),

    /** Always expand leftward into a horizontal 2×1 slider. */
    LEFT("left", "Left"),

    /** Always expand rightward into a horizontal 2×1 slider. */
    RIGHT("right", "Right");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: AUTO
    }
}

enum class RingerMode(val index: Int, val label: String) {
    SOUND(0, "Sound"),
    VIBRATE(1, "Vibrate"),
    SILENT(2, "Silent");

    companion object {
        fun fromIndex(idx: Int): RingerMode = entries.firstOrNull { it.index == idx } ?: SOUND
    }
}

enum class SoundModeDndIconStyle(val key: String, val label: String) {
    ICON_ONLY("icon_only", "Icon Only"),
    FILLED_CIRCLE("filled_circle", "Circle Fill");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: ICON_ONLY
    }
}

data class SoundModePalette(
    val iconsColor: Int? = null,
    val trackColor: Int? = null,
    val selectorPillColor: Int? = null,
    val selectedIconColor: Int? = null,
    val dndCoverColor: Int = DEFAULT_DND_COVER_COLOR,
    val dndCoverIconColor: Int = Color.WHITE,
    val dnd1x1CircleColor: Int = DEFAULT_DND_1X1_CIRCLE_COLOR,
    val dnd1x1IconColor: Int? = null,
) {
    companion object {
        const val DEFAULT_DND_COVER_COLOR = 0xFF7C4DFF.toInt()
        const val DEFAULT_DND_1X1_CIRCLE_COLOR = 0xFF7C4DFF.toInt()
        const val DEFAULT_DND_1X1_ICON_ONLY_COLOR = 0xFFB388FF.toInt()
    }
}

enum class WindRingColorMode(val key: String, val label: String) {
    /** Classic orange full circular gauge. */
    ORANGE("orange", "Orange"),

    /** Speed-mapped Beaufort palette (white → green → yellow → orange → red). */
    WIND_LEVEL("wind_level", "Wind Level"),

    /** User-chosen custom ring color. */
    CUSTOM("custom", "Custom Color"),

    /** User-customized multi-stop gradient. */
    CUSTOM_GRADIENT("custom_gradient", "Gradient");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: ORANGE
    }
}

enum class SunMapThemeMode(val key: String, val label: String) {
    /** Automatically switches Light/Dark based on whether the user's location is in daylight. */
    AUTO("auto", "Auto"),

    /** Always use Apple Light map palette. */
    LIGHT("light", "Light"),

    /** Always use Apple Dark map palette. */
    DARK("dark", "Dark");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: AUTO
    }
}

enum class WalletIconStyle(val key: String, val label: String) {
    /** Translucent layered monochrome cards matching lock screen glass & foreground tint. */
    MONOCHROME("monochrome", "Monochrome"),

    /** Google Wallet-inspired multicolor peeking cards inside the wallet pocket. */
    MULTICOLOR("multicolor", "Color Cards"),

    /** User-customized multi-stop gradient across the middle card & harmonized back card. */
    CUSTOM_GRADIENT("custom_gradient", "Gradient");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: MONOCHROME
    }
}

enum class WalletBackCardMode(val key: String, val label: String) {
    /** Copies the middle card's custom gradient across the topmost peeking card. */
    FOLLOW_FIRST("follow_first", "Match Card"),

    /** Uses a solid custom color for the topmost peeking card. */
    CUSTOM_COLOR("custom", "Custom Color"),

    /** Uses an independent custom multi-stop gradient for the topmost peeking card. */
    CUSTOM_GRADIENT("custom_gradient", "Gradient");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: FOLLOW_FIRST
    }
}

enum class YearFillColorMode(val key: String, val label: String) {
    /** Uses the foreground color (or custom widget foreground). */
    DEFAULT("default", "Default"),

    /** User-chosen custom solid fill color. */
    CUSTOM_SOLID("custom", "Custom Color"),

    /** User-customized multi-stop gradient. */
    CUSTOM_GRADIENT("custom_gradient", "Gradient");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

data class GradientStop(
    val position: Float,
    val color: Int,
)

data class CustomGradient(
    val stops: List<GradientStop>,
) {
    fun normalized(): CustomGradient {
        val sorted = stops
            .map { GradientStop(it.position.coerceIn(0f, 1f), it.color) }
            .sortedBy { it.position }
            .take(MAX_STOPS)
        return when {
            sorted.size >= MIN_STOPS -> CustomGradient(sorted)
            sorted.size == 1 -> CustomGradient(
                listOf(GradientStop(0f, sorted[0].color), GradientStop(1f, sorted[0].color)),
            )
            else -> DEFAULT_PROGRESS
        }
    }

    fun sample(t: Float): Int {
        val list = normalized().stops
        val x = t.coerceIn(0f, 1f)
        if (x <= list.first().position) return list.first().color
        if (x >= list.last().position) return list.last().color
        for (i in 0 until list.lastIndex) {
            val a = list[i]
            val b = list[i + 1]
            if (x <= b.position) {
                val span = b.position - a.position
                val frac = if (span <= 0.0001f) 0f else ((x - a.position) / span).coerceIn(0f, 1f)
                return lerpArgb(a.color, b.color, frac)
            }
        }
        return list.last().color
    }

    fun toLinearColorsAndPositions(): Pair<IntArray, FloatArray> {
        val list = normalized().stops
        val colors = ArrayList<Int>(list.size + 2)
        val positions = ArrayList<Float>(list.size + 2)
        if (list.first().position > 0.001f) {
            colors += list.first().color
            positions += 0f
        }
        for (stop in list) {
            colors += stop.color
            positions += stop.position
        }
        if (list.last().position < 0.999f) {
            colors += list.last().color
            positions += 1f
        }
        return colors.toIntArray() to positions.toFloatArray()
    }

    fun toOpenArcSweepColorsAndPositions(
        startFrac: Float = 0.125f,
        endFrac: Float = 0.875f,
    ): Pair<IntArray, FloatArray> {
        val list = normalized().stops
        val span = endFrac - startFrac
        val colors = IntArray(list.size + 2)
        val positions = FloatArray(list.size + 2)
        colors[0] = list.first().color
        positions[0] = 0f
        for (i in list.indices) {
            colors[i + 1] = list[i].color
            positions[i + 1] = (startFrac + list[i].position * span).coerceIn(startFrac, endFrac)
        }
        colors[colors.lastIndex] = list.last().color
        positions[positions.lastIndex] = 1f
        return colors to positions
    }

    fun toFullRingSweepColorsAndPositions(): Pair<IntArray, FloatArray> {
        val list = normalized().stops
        val colors = IntArray(list.size + 1)
        val positions = FloatArray(list.size + 1)
        for (i in list.indices) {
            colors[i] = list[i].color
            positions[i] = (list[i].position * 0.88f).coerceIn(0f, 0.88f)
        }
        colors[colors.lastIndex] = list.first().color
        positions[positions.lastIndex] = 1f
        return colors to positions
    }

    fun spaceEvenly(): CustomGradient {
        val list = normalized().stops
        val lastIdx = list.lastIndex.coerceAtLeast(1)
        return CustomGradient(
            list.mapIndexed { idx, stop ->
                GradientStop(idx.toFloat() / lastIdx.toFloat(), stop.color)
            },
        )
    }

    fun encode(): String = normalized().stops.joinToString(",") { stop ->
        String.format(java.util.Locale.US, "%.3f:%08X", stop.position, stop.color)
    }

    companion object {
        const val MIN_STOPS = 2
        const val MAX_STOPS = 6

        val DEFAULT_TEMPERATURE = CustomGradient(
            listOf(
                GradientStop(0.00f, 0xFF3DA5FF.toInt()),
                GradientStop(0.33f, 0xFF5EE38A.toInt()),
                GradientStop(0.66f, 0xFFFFD147.toInt()),
                GradientStop(1.00f, 0xFFFF5A36.toInt()),
            ),
        )

        val DEFAULT_LOAD = CustomGradient(
            listOf(
                GradientStop(0.00f, 0xFF34C759.toInt()),
                GradientStop(0.50f, 0xFFFFD60A.toInt()),
                GradientStop(0.78f, 0xFFFF9500.toInt()),
                GradientStop(1.00f, 0xFFFF3B30.toInt()),
            ),
        )

        val DEFAULT_WIND = CustomGradient(
            listOf(
                GradientStop(0.00f, 0xFF6EC6FF.toInt()),
                GradientStop(0.38f, 0xFF6EE7B7.toInt()),
                GradientStop(0.72f, 0xFFFFD166.toInt()),
                GradientStop(1.00f, 0xFFFF595E.toInt()),
            ),
        )

        val DEFAULT_WALLET = CustomGradient(
            listOf(
                GradientStop(0.00f, 0xFFEA4335.toInt()),
                GradientStop(0.52f, 0xFFFBBC04.toInt()),
                GradientStop(1.00f, 0xFF34A853.toInt()),
            ),
        )

        val DEFAULT_BATTERY = CustomGradient(
            listOf(
                GradientStop(0.00f, 0xFF34C759.toInt()),
                GradientStop(0.55f, 0xFF30D158.toInt()),
                GradientStop(1.00f, 0xFF64D2FF.toInt()),
            ),
        )

        val DEFAULT_PROGRESS = CustomGradient(
            listOf(
                GradientStop(0.00f, 0xFF38BDF8.toInt()),
                GradientStop(0.50f, 0xFF818CF8.toInt()),
                GradientStop(1.00f, 0xFFC084FC.toInt()),
            ),
        )

        val PRESETS: List<Pair<String, CustomGradient>> = listOf(
            "Aurora" to CustomGradient(
                listOf(
                    GradientStop(0.00f, 0xFF34D399.toInt()),
                    GradientStop(0.50f, 0xFF38BDF8.toInt()),
                    GradientStop(1.00f, 0xFFA855F7.toInt()),
                ),
            ),
            "Sunset" to CustomGradient(
                listOf(
                    GradientStop(0.00f, 0xFFFF5F6D.toInt()),
                    GradientStop(0.50f, 0xFFFF9966.toInt()),
                    GradientStop(1.00f, 0xFFFFC371.toInt()),
                ),
            ),
            "Ocean" to CustomGradient(
                listOf(
                    GradientStop(0.00f, 0xFF0EA5E9.toInt()),
                    GradientStop(0.55f, 0xFF2563EB.toInt()),
                    GradientStop(1.00f, 0xFF6366F1.toInt()),
                ),
            ),
            "Neon" to CustomGradient(
                listOf(
                    GradientStop(0.00f, 0xFF22D3EE.toInt()),
                    GradientStop(0.50f, 0xFFC084FC.toInt()),
                    GradientStop(1.00f, 0xFFF472B6.toInt()),
                ),
            ),
            "Candy" to CustomGradient(
                listOf(
                    GradientStop(0.00f, 0xFFFF6B9D.toInt()),
                    GradientStop(0.50f, 0xFFFFC75F.toInt()),
                    GradientStop(1.00f, 0xFF4FD1C5.toInt()),
                ),
            ),
        )

        fun decode(raw: String?, fallback: CustomGradient): CustomGradient {
            if (raw.isNullOrBlank()) return fallback
            val parsed = raw.split(',').mapNotNull { token ->
                val colon = token.indexOf(':')
                if (colon <= 0 || colon >= token.lastIndex) return@mapNotNull null
                val pos = token.substring(0, colon).trim().toFloatOrNull() ?: return@mapNotNull null
                val argb = token.substring(colon + 1).trim().toLongOrNull(16)?.toInt() ?: return@mapNotNull null
                GradientStop(pos.coerceIn(0f, 1f), argb)
            }
            return if (parsed.size >= MIN_STOPS) CustomGradient(parsed).normalized() else fallback
        }

        private fun lerpArgb(start: Int, end: Int, t: Float): Int {
            val f = t.coerceIn(0f, 1f)
            val a = (Color.alpha(start) + (Color.alpha(end) - Color.alpha(start)) * f).roundToInt().coerceIn(0, 255)
            val r = (Color.red(start) + (Color.red(end) - Color.red(start)) * f).roundToInt().coerceIn(0, 255)
            val g = (Color.green(start) + (Color.green(end) - Color.green(start)) * f).roundToInt().coerceIn(0, 255)
            val b = (Color.blue(start) + (Color.blue(end) - Color.blue(start)) * f).roundToInt().coerceIn(0, 255)
            return Color.argb(a, r, g, b)
        }
    }
}

enum class YearProgressStyle(val key: String, val label: String) {
    DOT_MATRIX("dots", "Dot Matrix"),
    VERTICAL_TICKS("ticks", "Vertical Ticks"),
    PROGRESS_BAR("bar", "Progress Bar");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: DOT_MATRIX
    }
}

enum class WindStyle(val key: String, val label: String) {
    RING("ring", "Ring"),
    COMET("comet", "Comet"),
    DIAL("dial", "Dial");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: RING
    }
}

enum class ProgressSpan(val key: String, val label: String) {
    YEAR("year", "Year"),
    MONTH("month", "Month"),
    WEEK("week", "Week"),
    DAY("day", "Day");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: YEAR
    }
}

enum class YearTitleMode(val key: String, val label: String) {
    AUTO("auto", "Auto"),
    SHORT("short", "Short (Year / Month)"),
    THIS_PERIOD("this_period", "This year / month"),
    SPECIFIC("specific", "Specific (2026 / Dec)");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: AUTO
    }
}

enum class ProgressMetricMode(val key: String, val label: String) {
    PERCENT("percent", "Percentage (67%)"),
    DECIMAL("decimal", "Decimal (67.4%)"),
    REMAINING("remaining", "Remaining (26d left)");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: PERCENT
    }
}

enum class ProgressSubtitleMode(val key: String, val label: String) {
    AUTO("auto", "Auto"),
    ELAPSED("elapsed", "Elapsed (339/365 days)"),
    REMAINING("remaining", "Remaining (26 days left)"),
    OFF("off", "Hidden");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: AUTO
    }
}

/** ColorOS 17 lock screen clock layouts (`com.oplus.keyguard.config.ClockStyle`). */
enum class LockScreenClockStyle(
    val colorOsName: String,
    val label: String,
    val defaultRows: Int,
    val defaultCols: Int,
) {
    ALL_CLOCKS("ALL_CLOCKS", "All Clocks", 2, 2),
    START_VERTICAL("START_VERTICAL_SINGLE_CLOCK", "Vertical Left", 2, 2),
    CENTER_HORIZONTAL("CENTER_HORIZONTAL_SINGLE_CLOCK", "Horizontal Center", 1, 4),
    START_HORIZONTAL("START_HORIZONTAL_SINGLE_CLOCK", "Horizontal Left", 2, 4),
    END_HORIZONTAL("END_HORIZONTAL_SINGLE_CLOCK", "Horizontal Right", 1, 4),
    CENTER_VERTICAL("CENTER_VERTICAL_SINGLE_CLOCK", "Vertical Center", 2, 2),
    END_VERTICAL("END_VERTICAL_SINGLE_CLOCK", "Vertical Right", 2, 2),
    HORIZONTAL_DUAL("HORIZONTAL_DUAL_CLOCK", "Dual Horizontal", 1, 4),
    VERTICAL_DUAL("VERTICAL_DUAL_CLOCK", "Dual Vertical", 2, 2);
}

data class GridSize(val rows: Int, val cols: Int) {
    fun label(): String = "${rows}×${cols}"
}

data class BatterySnapshot(
    val levelPercent: Int,
    val isCharging: Boolean,
    val isPlugged: Boolean,
    val isFull: Boolean,
    val isPowerSave: Boolean = false,
    /** Phone-calculated discharge time remaining (unplugged) or charge time until full (charging), in ms. */
    val remainingMs: Long? = null,
    /** True when plugged in for >=60s with no measurable net charge gain or system estimate. */
    val isSlowCharging: Boolean = false,
    /** True only when the current process lacks BATTERY_STATS permission for discharge estimates. */
    val permissionDenied: Boolean = false,
    /** Connected Bluetooth headphones/earbuds battery info, if any audio device is connected. */
    val audioDevice: ConnectedAudioBattery? = null,
)

data class WeatherSnapshot(
    val currentC: Int,
    val lowC: Int,
    val highC: Int,
    val condition: WeatherCondition,
    val isNight: Boolean = false,
    val windSpeedKmh: Int = 0,
    val windDegrees: Int = 0,
    val sunriseMs: Long = 0L,
    val sunsetMs: Long = 0L,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val previewNowMs: Long? = null,
)

enum class WeatherCondition {
    CLEAR,
    PARTLY_CLOUDY,
    CLOUDY,
    RAIN,
    THUNDERSTORM,
    SNOW,
    FOG,
    WINDY,
}

data class WidgetAppearance(
    val backgroundMode: BackgroundMode = BackgroundMode.STOCK,
    val shape: CardShape = CardShape.DEFAULT,
    val contourGlow: Boolean = true,
    val solidBackgroundColor: Int = DEFAULT_SOLID_BG,
    val useCustomForegroundColor: Boolean = false,
    val foregroundColor: Int = Color.WHITE,
) {
    fun writeTo(editor: SharedPreferences.Editor, prefix: String): SharedPreferences.Editor = editor
        .putString("${prefix}style", backgroundMode.key)
        .putString("${prefix}shape", shape.key)
        .putBoolean("${prefix}contour_glow", contourGlow)
        .putInt("${prefix}solid_bg", solidBackgroundColor)
        .putBoolean("${prefix}custom_fg", useCustomForegroundColor)
        .putInt("${prefix}fg_color", foregroundColor)

    companion object {
        const val DEFAULT_SOLID_BG = 0xCC1E222B.toInt()

        fun read(prefs: SharedPreferences, prefix: String): WidgetAppearance = WidgetAppearance(
            backgroundMode = BackgroundMode.of(prefs.getString("${prefix}style", null)),
            shape = CardShape.of(prefs.getString("${prefix}shape", null)),
            contourGlow = prefs.getBoolean("${prefix}contour_glow", true),
            solidBackgroundColor = prefs.getInt("${prefix}solid_bg", DEFAULT_SOLID_BG),
            useCustomForegroundColor = prefs.getBoolean("${prefix}custom_fg", false),
            foregroundColor = prefs.getInt("${prefix}fg_color", Color.WHITE),
        )
    }
}

data class WhatWidgetSettings(
    val globalAppearance: WidgetAppearance = WidgetAppearance(),
    val otherWidgetsMode: OtherWidgetsMode = OtherWidgetsMode.UNTOUCHED,
    val otherWidgetsAppearance: WidgetAppearance? = null,
    val overrides: Map<WidgetKind, WidgetAppearance> = emptyMap(),
    val text: String = DEFAULT_TEXT,
    val flashlightMode: FlashlightBrightnessMode = FlashlightBrightnessMode.SYSTEM,
    val flashlightCycleQuickOff: Boolean = true,
    val temperatureUnit: TemperatureUnit = TemperatureUnit.CELSIUS,
    val temperatureShowDegree: Boolean = true,
    val temperatureGaugeColor: GaugeColorMode = GaugeColorMode.DEFAULT,
    val temperatureGradient: CustomGradient = CustomGradient.DEFAULT_TEMPERATURE,
    val windStyle: WindStyle = WindStyle.RING,
    val windUnit: WindSpeedUnit = WindSpeedUnit.KMH,
    val windArrowColor: GaugeColorMode = GaugeColorMode.DEFAULT,
    val windRingColorMode: WindRingColorMode = WindRingColorMode.ORANGE,
    val windRingCustomColor: Int = DEFAULT_WIND_RING_ORANGE,
    val windGradient: CustomGradient = CustomGradient.DEFAULT_WIND,
    val sunPathShowSky: Boolean = true,
    val sunPathCircularSky: Boolean = false,
    val sunPathNightGraph: Boolean = true,
    val sunPathShowTime: Boolean = true,
    val sunPathCustomWaveColor: Boolean = false,
    val sunPathWaveColor: Int = Color.WHITE,
    val sunPathCustomDotColor: Boolean = false,
    val sunPathDotColor: Int = Color.WHITE,
    val sunPathCustomTimeColor: Boolean = false,
    val sunPathTimeColor: Int = Color.WHITE,
    val sunMapThemeMode: SunMapThemeMode = SunMapThemeMode.AUTO,
    val sunMapShowLocationDot: Boolean = true,
    val sunMapShowSunMarker: Boolean = true,
    val walletIconStyle: WalletIconStyle = WalletIconStyle.MONOCHROME,
    val walletGradient: CustomGradient = CustomGradient.DEFAULT_WALLET,
    val walletBackCardMode: WalletBackCardMode = WalletBackCardMode.FOLLOW_FIRST,
    val walletBackCardAdjustDarknessOpacity: Boolean = false,
    val walletBackCardDarkness: Float = 0.30f,
    val walletBackCardOpacity: Float = 1.0f,
    val walletBackCardColor: Int = DEFAULT_WALLET_BACK_BLUE,
    val walletBackCardGradient: CustomGradient = CustomGradient.DEFAULT_WALLET,
    val yearProgressStyle: YearProgressStyle = YearProgressStyle.DOT_MATRIX,
    val yearProgressSpan: ProgressSpan = ProgressSpan.YEAR,
    val yearTitleMode: YearTitleMode = YearTitleMode.AUTO,
    val yearMetricMode: ProgressMetricMode = ProgressMetricMode.PERCENT,
    val yearSubtitleMode: ProgressSubtitleMode = ProgressSubtitleMode.AUTO,
    val yearFillColorMode: YearFillColorMode = YearFillColorMode.DEFAULT,
    val yearFillColor: Int = Color.WHITE,
    val yearGradient: CustomGradient = CustomGradient.DEFAULT_PROGRESS,
    val yearCustomTrackColor: Boolean = false,
    val yearTrackColor: Int = DEFAULT_YEAR_TRACK,
    val yearCustomTextColor: Boolean = false,
    val yearTextColor: Int = Color.WHITE,
    val cpuShowPercent: Boolean = true,
    val cpuGaugeColorMode: SystemGaugeColorMode = SystemGaugeColorMode.LOAD_GRADIENT,
    val cpuGaugeCustomColor: Int = DEFAULT_SYSTEM_GAUGE_GREEN,
    val cpuGradient: CustomGradient = CustomGradient.DEFAULT_LOAD,
    val ramShowPercent: Boolean = true,
    val ramGaugeColorMode: SystemGaugeColorMode = SystemGaugeColorMode.LOAD_GRADIENT,
    val ramGaugeCustomColor: Int = DEFAULT_SYSTEM_GAUGE_GREEN,
    val ramGradient: CustomGradient = CustomGradient.DEFAULT_LOAD,
    val storageShowPercent: Boolean = true,
    val storageGaugeColorMode: SystemGaugeColorMode = SystemGaugeColorMode.LOAD_GRADIENT,
    val storageGaugeCustomColor: Int = DEFAULT_SYSTEM_GAUGE_GREEN,
    val storageGradient: CustomGradient = CustomGradient.DEFAULT_LOAD,
    val batteryTimeFormat: BatteryTimeFormat = BatteryTimeFormat.HOURS_MINUTES,
    val batteryShowSubtitle: Boolean = true,
    val batteryBarColorMode: BatteryBarColorMode = BatteryBarColorMode.BATTERY_LEVEL,
    val batteryBarCustomColor: Int = DEFAULT_SYSTEM_GAUGE_GREEN,
    val batteryGradient: CustomGradient = CustomGradient.DEFAULT_BATTERY,
    val batteryShowHeadphones: Boolean = true,
    val batteryDualStyle: BatteryDualStyle = BatteryDualStyle.DUAL_GAUGES,
    val brightnessExpandDirection: BrightnessExpandDirection = BrightnessExpandDirection.AUTO,
    val brightnessAutoCollapse: Boolean = true,
    val soundModeExpandDirection: BrightnessExpandDirection = BrightnessExpandDirection.AUTO,
    val soundModeAutoCollapse: Boolean = true,
    val soundModeDndIconStyle: SoundModeDndIconStyle = SoundModeDndIconStyle.ICON_ONLY,
    val soundModePalette: SoundModePalette = SoundModePalette(),
    val lockScreenLongPressMenu: Boolean = true,
    val containerSizes: Map<String, GridSize> = emptyMap(),
    val containerSizesUpdatedAt: Long = 0L,
) {
    fun hasOverride(kind: WidgetKind): Boolean = kind in overrides

    fun effectiveOtherWidgetsAppearance(): WidgetAppearance? = when (otherWidgetsMode) {
        OtherWidgetsMode.UNTOUCHED -> null
        OtherWidgetsMode.GENERAL -> globalAppearance
        OtherWidgetsMode.CUSTOM -> otherWidgetsAppearance ?: globalAppearance
    }

    fun effectiveAppearance(kind: WidgetKind): WidgetAppearance = overrides[kind] ?: globalAppearance

    fun displayText(): String = text.ifBlank { DEFAULT_TEXT }

    fun writeTo(editor: SharedPreferences.Editor): SharedPreferences.Editor {
        editor.putString(KEY_TEXT, text)
        editor.putString(KEY_FLASHLIGHT_MODE, flashlightMode.key)
        editor.putBoolean(KEY_FLASHLIGHT_QUICK_OFF, flashlightCycleQuickOff)
        editor.putString(KEY_TEMP_UNIT, temperatureUnit.key)
        editor.putBoolean(KEY_TEMP_SHOW_DEGREE, temperatureShowDegree)
        editor.putString(KEY_TEMP_GAUGE_COLOR, temperatureGaugeColor.key)
        editor.putString(KEY_TEMP_GRADIENT, temperatureGradient.encode())
        editor.putString(KEY_WIND_STYLE, windStyle.key)
        editor.putString(KEY_WIND_UNIT, windUnit.key)
        editor.putString(KEY_WIND_ARROW_COLOR, windArrowColor.key)
        editor.putString(KEY_WIND_RING_COLOR_MODE, windRingColorMode.key)
        editor.putInt(KEY_WIND_RING_CUSTOM_COLOR, windRingCustomColor)
        editor.putString(KEY_WIND_GRADIENT, windGradient.encode())
        editor.putBoolean(KEY_SUN_SHOW_SKY, sunPathShowSky)
        editor.putBoolean(KEY_SUN_CIRCULAR_SKY, sunPathCircularSky)
        editor.putBoolean(KEY_SUN_NIGHT_GRAPH, sunPathNightGraph)
        editor.putBoolean(KEY_SUN_SHOW_TIME, sunPathShowTime)
        editor.putBoolean(KEY_SUN_CUSTOM_WAVE, sunPathCustomWaveColor)
        editor.putInt(KEY_SUN_WAVE_COLOR, sunPathWaveColor)
        editor.putBoolean(KEY_SUN_CUSTOM_DOT, sunPathCustomDotColor)
        editor.putInt(KEY_SUN_DOT_COLOR, sunPathDotColor)
        editor.putBoolean(KEY_SUN_CUSTOM_TIME, sunPathCustomTimeColor)
        editor.putInt(KEY_SUN_TIME_COLOR, sunPathTimeColor)
        editor.putString(KEY_SUN_MAP_THEME, sunMapThemeMode.key)
        editor.putBoolean(KEY_SUN_MAP_SHOW_DOT, sunMapShowLocationDot)
        editor.putBoolean(KEY_SUN_MAP_SHOW_SUN, sunMapShowSunMarker)
        editor.putString(KEY_WALLET_ICON_STYLE, walletIconStyle.key)
        editor.putString(KEY_WALLET_GRADIENT, walletGradient.encode())
        editor.putString(KEY_WALLET_BACK_CARD_MODE, walletBackCardMode.key)
        editor.putBoolean(KEY_WALLET_BACK_CARD_ADJUST, walletBackCardAdjustDarknessOpacity)
        editor.putFloat(KEY_WALLET_BACK_CARD_DARKNESS, walletBackCardDarkness.coerceIn(0f, 1f))
        editor.putFloat(KEY_WALLET_BACK_CARD_OPACITY, walletBackCardOpacity.coerceIn(0f, 1f))
        editor.putInt(KEY_WALLET_BACK_CARD_COLOR, walletBackCardColor)
        editor.putString(KEY_WALLET_BACK_CARD_GRADIENT, walletBackCardGradient.encode())
        editor.putString(KEY_YEAR_STYLE, yearProgressStyle.key)
        editor.putString(KEY_YEAR_SPAN, yearProgressSpan.key)
        editor.putString(KEY_YEAR_TITLE, yearTitleMode.key)
        editor.putString(KEY_YEAR_METRIC, yearMetricMode.key)
        editor.putString(KEY_YEAR_SUBTITLE, yearSubtitleMode.key)
        editor.putString(KEY_YEAR_FILL_COLOR_MODE, yearFillColorMode.key)
        editor.putBoolean(KEY_YEAR_CUSTOM_FILL, yearFillColorMode == YearFillColorMode.CUSTOM_SOLID)
        editor.putInt(KEY_YEAR_FILL_COLOR, yearFillColor)
        editor.putString(KEY_YEAR_GRADIENT, yearGradient.encode())
        editor.putBoolean(KEY_YEAR_CUSTOM_TRACK, yearCustomTrackColor)
        editor.putInt(KEY_YEAR_TRACK_COLOR, yearTrackColor)
        editor.putBoolean(KEY_YEAR_CUSTOM_TEXT, yearCustomTextColor)
        editor.putInt(KEY_YEAR_TEXT_COLOR, yearTextColor)
        editor.putBoolean(KEY_CPU_SHOW_PERCENT, cpuShowPercent)
        editor.putString(KEY_CPU_GAUGE_COLOR_MODE, cpuGaugeColorMode.key)
        editor.putInt(KEY_CPU_GAUGE_CUSTOM_COLOR, cpuGaugeCustomColor)
        editor.putString(KEY_CPU_GRADIENT, cpuGradient.encode())
        editor.putBoolean(KEY_RAM_SHOW_PERCENT, ramShowPercent)
        editor.putString(KEY_RAM_GAUGE_COLOR_MODE, ramGaugeColorMode.key)
        editor.putInt(KEY_RAM_GAUGE_CUSTOM_COLOR, ramGaugeCustomColor)
        editor.putString(KEY_RAM_GRADIENT, ramGradient.encode())
        editor.putBoolean(KEY_STORAGE_SHOW_PERCENT, storageShowPercent)
        editor.putString(KEY_STORAGE_GAUGE_COLOR_MODE, storageGaugeColorMode.key)
        editor.putInt(KEY_STORAGE_GAUGE_CUSTOM_COLOR, storageGaugeCustomColor)
        editor.putString(KEY_STORAGE_GRADIENT, storageGradient.encode())
        editor.putString(KEY_BATTERY_TIME_FORMAT, batteryTimeFormat.key)
        editor.putBoolean(KEY_BATTERY_SHOW_SUBTITLE, batteryShowSubtitle)
        editor.putString(KEY_BATTERY_BAR_COLOR_MODE, batteryBarColorMode.key)
        editor.putInt(KEY_BATTERY_BAR_CUSTOM_COLOR, batteryBarCustomColor)
        editor.putString(KEY_BATTERY_GRADIENT, batteryGradient.encode())
        editor.putBoolean(KEY_BATTERY_SHOW_HEADPHONES, batteryShowHeadphones)
        editor.putString(KEY_BATTERY_DUAL_STYLE, batteryDualStyle.key)
        editor.putString(KEY_BRIGHTNESS_EXPAND_DIR, brightnessExpandDirection.key)
        editor.putBoolean(KEY_BRIGHTNESS_AUTO_COLLAPSE, brightnessAutoCollapse)
        editor.putString(KEY_SOUND_MODE_EXPAND_DIR, soundModeExpandDirection.key)
        editor.putBoolean(KEY_SOUND_MODE_AUTO_COLLAPSE, soundModeAutoCollapse)
        editor.putString(KEY_SOUND_MODE_DND_ICON_STYLE, soundModeDndIconStyle.key)
        putNullableInt(editor, KEY_SOUND_MODE_ICONS_COLOR, soundModePalette.iconsColor)
        putNullableInt(editor, KEY_SOUND_MODE_TRACK_COLOR, soundModePalette.trackColor)
        putNullableInt(editor, KEY_SOUND_MODE_PILL_COLOR, soundModePalette.selectorPillColor)
        putNullableInt(editor, KEY_SOUND_MODE_SELECTED_ICON_COLOR, soundModePalette.selectedIconColor)
        editor.putInt(KEY_SOUND_MODE_DND_COVER_COLOR, soundModePalette.dndCoverColor)
        editor.putInt(KEY_SOUND_MODE_DND_COVER_ICON_COLOR, soundModePalette.dndCoverIconColor)
        editor.putInt(KEY_SOUND_MODE_DND_1X1_CIRCLE_COLOR, soundModePalette.dnd1x1CircleColor)
        putNullableInt(editor, KEY_SOUND_MODE_DND_1X1_ICON_COLOR, soundModePalette.dnd1x1IconColor)
        editor.putBoolean(KEY_LOCKSCREEN_LONG_PRESS, lockScreenLongPressMenu)
        editor.putString(KEY_CONTAINER_SIZES, encodeContainerSizes(containerSizes))
        editor.putLong(KEY_CONTAINER_SIZES_TS, containerSizesUpdatedAt)
        editor.putString(KEY_OTHER_WIDGETS_MODE, otherWidgetsMode.key)
        editor.putBoolean(KEY_OTHER_WIDGETS_OVERRIDE, otherWidgetsMode == OtherWidgetsMode.CUSTOM)
        otherWidgetsAppearance?.writeTo(editor, OTHER_WIDGETS_PREFIX)
        globalAppearance.writeTo(editor, prefix = "")
        for (kind in WidgetKind.entries) {
            val override = overrides[kind]
            val prefix = "widget_${kind.key}_"
            editor.putBoolean("${prefix}override", override != null)
            override?.writeTo(editor, prefix)
        }
        return editor
    }

    companion object {
        const val PREFERENCES = "whatwidget"
        const val KEY_TEXT = "text"
        const val KEY_FLASHLIGHT_MODE = "flashlight_mode"
        const val KEY_FLASHLIGHT_QUICK_OFF = "flashlight_cycle_quick_off"
        const val KEY_TEMP_UNIT = "temperature_unit"
        const val KEY_TEMP_SHOW_DEGREE = "temperature_show_degree"
        const val KEY_TEMP_GAUGE_COLOR = "temperature_gauge_color"
        const val KEY_TEMP_GRADIENT = "temperature_gradient"
        const val KEY_WIND_STYLE = "wind_style"
        const val KEY_WIND_UNIT = "wind_unit"
        const val KEY_WIND_ARROW_COLOR = "wind_arrow_color"
        const val KEY_WIND_RING_COLOR_MODE = "wind_ring_color_mode"
        const val KEY_WIND_RING_CUSTOM_COLOR = "wind_ring_custom_color"
        const val KEY_WIND_GRADIENT = "wind_gradient"
        const val KEY_SUN_SHOW_SKY = "sun_path_show_sky"
        const val KEY_SUN_CIRCULAR_SKY = "sun_path_circular_sky"
        const val KEY_SUN_NIGHT_GRAPH = "sun_path_night_graph"
        const val KEY_SUN_SHOW_TIME = "sun_path_show_time"
        const val KEY_SUN_CUSTOM_WAVE = "sun_path_custom_wave_color"
        const val KEY_SUN_WAVE_COLOR = "sun_path_wave_color"
        const val KEY_SUN_CUSTOM_DOT = "sun_path_custom_dot_color"
        const val KEY_SUN_DOT_COLOR = "sun_path_dot_color"
        const val KEY_SUN_CUSTOM_TIME = "sun_path_custom_time_color"
        const val KEY_SUN_TIME_COLOR = "sun_path_time_color"
        const val KEY_SUN_MAP_THEME = "sun_map_theme_mode"
        const val KEY_SUN_MAP_SHOW_DOT = "sun_map_show_location_dot"
        const val KEY_SUN_MAP_SHOW_SUN = "sun_map_show_sun_marker"
        const val KEY_WALLET_ICON_STYLE = "wallet_icon_style"
        const val KEY_WALLET_GRADIENT = "wallet_gradient"
        const val KEY_WALLET_BACK_CARD_MODE = "wallet_back_card_mode"
        const val KEY_WALLET_BACK_CARD_ADJUST = "wallet_back_card_adjust"
        const val KEY_WALLET_BACK_CARD_DARKER = "wallet_back_card_darker"
        const val KEY_WALLET_BACK_CARD_DARKNESS = "wallet_back_card_darkness"
        const val KEY_WALLET_BACK_CARD_OPACITY = "wallet_back_card_opacity"
        const val KEY_WALLET_BACK_CARD_COLOR = "wallet_back_card_color"
        const val KEY_WALLET_BACK_CARD_GRADIENT = "wallet_back_card_gradient"
        const val DEFAULT_WALLET_BACK_BLUE = 0xFF4285F4.toInt()
        const val KEY_YEAR_STYLE = "year_progress_style"
        const val KEY_YEAR_SPAN = "year_progress_span"
        const val KEY_YEAR_TITLE = "year_progress_title"
        const val KEY_YEAR_METRIC = "year_progress_metric"
        const val KEY_YEAR_SUBTITLE = "year_progress_subtitle"
        const val KEY_YEAR_FILL_COLOR_MODE = "year_progress_fill_color_mode"
        const val KEY_YEAR_CUSTOM_FILL = "year_progress_custom_fill"
        const val KEY_YEAR_FILL_COLOR = "year_progress_fill_color"
        const val KEY_YEAR_GRADIENT = "year_progress_gradient"
        const val KEY_YEAR_CUSTOM_TRACK = "year_progress_custom_track"
        const val KEY_YEAR_TRACK_COLOR = "year_progress_track_color"
        const val KEY_YEAR_CUSTOM_TEXT = "year_progress_custom_text"
        const val KEY_YEAR_TEXT_COLOR = "year_progress_text_color"
        const val KEY_CPU_SHOW_PERCENT = "cpu_show_percent"
        const val KEY_CPU_GAUGE_COLOR_MODE = "cpu_gauge_color_mode"
        const val KEY_CPU_GAUGE_CUSTOM_COLOR = "cpu_gauge_custom_color"
        const val KEY_CPU_GRADIENT = "cpu_gradient"
        const val KEY_RAM_SHOW_PERCENT = "ram_show_percent"
        const val KEY_RAM_GAUGE_COLOR_MODE = "ram_gauge_color_mode"
        const val KEY_RAM_GAUGE_CUSTOM_COLOR = "ram_gauge_custom_color"
        const val KEY_RAM_GRADIENT = "ram_gradient"
        const val KEY_STORAGE_SHOW_PERCENT = "storage_show_percent"
        const val KEY_STORAGE_GAUGE_COLOR_MODE = "storage_gauge_color_mode"
        const val KEY_STORAGE_GAUGE_CUSTOM_COLOR = "storage_gauge_custom_color"
        const val KEY_STORAGE_GRADIENT = "storage_gradient"
        const val KEY_BATTERY_TIME_FORMAT = "battery_time_format"
        const val KEY_BATTERY_SHOW_SUBTITLE = "battery_show_subtitle"
        const val KEY_BATTERY_BAR_COLOR_MODE = "battery_bar_color_mode"
        const val KEY_BATTERY_BAR_CUSTOM_COLOR = "battery_bar_custom_color"
        const val KEY_BATTERY_GRADIENT = "battery_gradient"
        const val KEY_BATTERY_SHOW_HEADPHONES = "battery_show_headphones"
        const val KEY_BATTERY_DUAL_STYLE = "battery_dual_style"
        const val KEY_BRIGHTNESS_EXPAND_DIR = "brightness_expand_direction"
        const val KEY_BRIGHTNESS_AUTO_COLLAPSE = "brightness_auto_collapse"
        const val KEY_SOUND_MODE_EXPAND_DIR = "sound_mode_expand_direction"
        const val KEY_SOUND_MODE_AUTO_COLLAPSE = "sound_mode_auto_collapse"
        const val KEY_SOUND_MODE_DND_ICON_STYLE = "sound_mode_dnd_icon_style"
        const val KEY_SOUND_MODE_ICONS_COLOR = "sound_mode_icons_color"
        const val KEY_SOUND_MODE_TRACK_COLOR = "sound_mode_track_color"
        const val KEY_SOUND_MODE_PILL_COLOR = "sound_mode_pill_color"
        const val KEY_SOUND_MODE_SELECTED_ICON_COLOR = "sound_mode_selected_icon_color"
        const val KEY_SOUND_MODE_DND_COVER_COLOR = "sound_mode_dnd_cover_color"
        const val KEY_SOUND_MODE_DND_COVER_ICON_COLOR = "sound_mode_dnd_cover_icon_color"
        const val KEY_SOUND_MODE_DND_1X1_CIRCLE_COLOR = "sound_mode_dnd_1x1_circle_color"
        const val KEY_SOUND_MODE_DND_1X1_ICON_COLOR = "sound_mode_dnd_1x1_icon_color"

        private fun putNullableInt(editor: SharedPreferences.Editor, key: String, value: Int?) {
            if (value == null) editor.remove(key) else editor.putInt(key, value)
        }

        private fun getNullableInt(prefs: SharedPreferences, key: String): Int? =
            if (prefs.contains(key)) prefs.getInt(key, 0) else null
        const val KEY_LOCKSCREEN_LONG_PRESS = "lockscreen_long_press_menu"
        const val KEY_CONTAINER_SIZES = "widget_container_sizes"
        const val KEY_CONTAINER_SIZES_TS = "widget_container_sizes_ts"
        const val DEFAULT_YEAR_TRACK = 0x38FFFFFF
        const val DEFAULT_SYSTEM_GAUGE_GREEN = 0xFF34C759.toInt()
        const val OTHER_WIDGETS_PREFIX = "other_widgets_"
        const val KEY_OTHER_WIDGETS_MODE = "${OTHER_WIDGETS_PREFIX}mode"
        const val KEY_OTHER_WIDGETS_OVERRIDE = "${OTHER_WIDGETS_PREFIX}override"
        const val DEFAULT_WIND_RING_ORANGE = 0xFFFF9500.toInt()
        const val DEFAULT_TEXT = "WhatWidget"
        const val TEXT_LIMIT = 80
        const val MIN_GRID_ROWS = 1
        const val MAX_GRID_ROWS = 6
        const val MIN_GRID_COLS = 1
        const val MAX_GRID_COLS = 6

        fun encodeContainerSizes(sizes: Map<String, GridSize>): String =
            sizes.entries.joinToString(";") { (style, size) -> "$style=${size.rows}x${size.cols}" }

        fun decodeContainerSizes(raw: String?): Map<String, GridSize> {
            if (raw.isNullOrBlank()) return emptyMap()
            val result = LinkedHashMap<String, GridSize>()
            for (entry in raw.split(';')) {
                val eq = entry.indexOf('=')
                if (eq <= 0) continue
                val style = entry.substring(0, eq).trim()
                val dims = entry.substring(eq + 1).trim().split('x')
                if (dims.size != 2) continue
                val r = dims[0].toIntOrNull() ?: continue
                val c = dims[1].toIntOrNull() ?: continue
                if (r in MIN_GRID_ROWS..MAX_GRID_ROWS && c in MIN_GRID_COLS..MAX_GRID_COLS) {
                    result[style] = GridSize(r, c)
                }
            }
            return result
        }

        fun read(prefs: SharedPreferences?): WhatWidgetSettings {
            if (prefs == null) return WhatWidgetSettings()
            return runCatching {
                val global = WidgetAppearance.read(prefs, prefix = "")
                val otherMode = if (prefs.contains(KEY_OTHER_WIDGETS_MODE)) {
                    OtherWidgetsMode.of(prefs.getString(KEY_OTHER_WIDGETS_MODE, null))
                } else if (prefs.getBoolean(KEY_OTHER_WIDGETS_OVERRIDE, false)) {
                    OtherWidgetsMode.CUSTOM
                } else {
                    OtherWidgetsMode.UNTOUCHED
                }
                val otherAppearance = if (otherMode == OtherWidgetsMode.CUSTOM ||
                    prefs.getBoolean(KEY_OTHER_WIDGETS_OVERRIDE, false)
                ) {
                    WidgetAppearance.read(prefs, OTHER_WIDGETS_PREFIX)
                } else {
                    null
                }
                val overrides = buildMap {
                    for (kind in WidgetKind.entries) {
                        val prefix = "widget_${kind.key}_"
                        if (prefs.getBoolean("${prefix}override", false)) {
                            put(kind, WidgetAppearance.read(prefs, prefix))
                        }
                    }
                }
                WhatWidgetSettings(
                    globalAppearance = global,
                    otherWidgetsMode = otherMode,
                    otherWidgetsAppearance = otherAppearance,
                    overrides = overrides,
                    text = prefs.getString(KEY_TEXT, null) ?: DEFAULT_TEXT,
                    flashlightMode = FlashlightBrightnessMode.of(prefs.getString(KEY_FLASHLIGHT_MODE, null)),
                    flashlightCycleQuickOff = prefs.getBoolean(KEY_FLASHLIGHT_QUICK_OFF, true),
                    temperatureUnit = TemperatureUnit.of(prefs.getString(KEY_TEMP_UNIT, null)),
                    temperatureShowDegree = prefs.getBoolean(KEY_TEMP_SHOW_DEGREE, true),
                    temperatureGaugeColor = GaugeColorMode.of(prefs.getString(KEY_TEMP_GAUGE_COLOR, null)),
                    temperatureGradient = CustomGradient.decode(
                        prefs.getString(KEY_TEMP_GRADIENT, null),
                        CustomGradient.DEFAULT_TEMPERATURE,
                    ),
                    windStyle = WindStyle.of(prefs.getString(KEY_WIND_STYLE, null)),
                    windUnit = WindSpeedUnit.of(prefs.getString(KEY_WIND_UNIT, null)),
                    windArrowColor = GaugeColorMode.of(prefs.getString(KEY_WIND_ARROW_COLOR, null)),
                    windRingColorMode = WindRingColorMode.of(prefs.getString(KEY_WIND_RING_COLOR_MODE, null)),
                    windRingCustomColor = prefs.getInt(KEY_WIND_RING_CUSTOM_COLOR, DEFAULT_WIND_RING_ORANGE),
                    windGradient = CustomGradient.decode(
                        prefs.getString(KEY_WIND_GRADIENT, null),
                        CustomGradient.DEFAULT_WIND,
                    ),
                    sunPathShowSky = prefs.getBoolean(KEY_SUN_SHOW_SKY, true),
                    sunPathCircularSky = prefs.getBoolean(KEY_SUN_CIRCULAR_SKY, false),
                    sunPathNightGraph = prefs.getBoolean(KEY_SUN_NIGHT_GRAPH, true),
                    sunPathShowTime = prefs.getBoolean(KEY_SUN_SHOW_TIME, true),
                    sunPathCustomWaveColor = prefs.getBoolean(KEY_SUN_CUSTOM_WAVE, false),
                    sunPathWaveColor = prefs.getInt(KEY_SUN_WAVE_COLOR, Color.WHITE),
                    sunPathCustomDotColor = prefs.getBoolean(KEY_SUN_CUSTOM_DOT, false),
                    sunPathDotColor = prefs.getInt(KEY_SUN_DOT_COLOR, Color.WHITE),
                    sunPathCustomTimeColor = prefs.getBoolean(KEY_SUN_CUSTOM_TIME, false),
                    sunPathTimeColor = prefs.getInt(KEY_SUN_TIME_COLOR, Color.WHITE),
                    sunMapThemeMode = SunMapThemeMode.of(prefs.getString(KEY_SUN_MAP_THEME, null)),
                    sunMapShowLocationDot = prefs.getBoolean(KEY_SUN_MAP_SHOW_DOT, true),
                    sunMapShowSunMarker = prefs.getBoolean(KEY_SUN_MAP_SHOW_SUN, true),
                    walletIconStyle = WalletIconStyle.of(prefs.getString(KEY_WALLET_ICON_STYLE, null)),
                    walletGradient = CustomGradient.decode(
                        prefs.getString(KEY_WALLET_GRADIENT, null),
                        CustomGradient.DEFAULT_WALLET,
                    ),
                    walletBackCardMode = WalletBackCardMode.of(prefs.getString(KEY_WALLET_BACK_CARD_MODE, null)),
                    walletBackCardAdjustDarknessOpacity = prefs.getBoolean(KEY_WALLET_BACK_CARD_ADJUST, false),
                    walletBackCardDarkness = if (prefs.contains(KEY_WALLET_BACK_CARD_DARKNESS)) {
                        prefs.getFloat(KEY_WALLET_BACK_CARD_DARKNESS, 0.30f).coerceIn(0f, 1f)
                    } else if (prefs.getBoolean(KEY_WALLET_BACK_CARD_DARKER, true)) {
                        0.30f
                    } else {
                        0f
                    },
                    walletBackCardOpacity = prefs.getFloat(KEY_WALLET_BACK_CARD_OPACITY, 1.0f).coerceIn(0f, 1f),
                    walletBackCardColor = prefs.getInt(KEY_WALLET_BACK_CARD_COLOR, DEFAULT_WALLET_BACK_BLUE),
                    walletBackCardGradient = CustomGradient.decode(
                        prefs.getString(KEY_WALLET_BACK_CARD_GRADIENT, null),
                        CustomGradient.DEFAULT_WALLET,
                    ),
                    yearProgressStyle = YearProgressStyle.of(prefs.getString(KEY_YEAR_STYLE, null)),
                    yearProgressSpan = ProgressSpan.of(prefs.getString(KEY_YEAR_SPAN, null)),
                    yearTitleMode = YearTitleMode.of(prefs.getString(KEY_YEAR_TITLE, null)),
                    yearMetricMode = ProgressMetricMode.of(prefs.getString(KEY_YEAR_METRIC, null)),
                    yearSubtitleMode = ProgressSubtitleMode.of(prefs.getString(KEY_YEAR_SUBTITLE, null)),
                    yearFillColorMode = if (prefs.contains(KEY_YEAR_FILL_COLOR_MODE)) {
                        YearFillColorMode.of(prefs.getString(KEY_YEAR_FILL_COLOR_MODE, null))
                    } else if (prefs.getBoolean(KEY_YEAR_CUSTOM_FILL, false)) {
                        YearFillColorMode.CUSTOM_SOLID
                    } else {
                        YearFillColorMode.DEFAULT
                    },
                    yearFillColor = prefs.getInt(KEY_YEAR_FILL_COLOR, Color.WHITE),
                    yearGradient = CustomGradient.decode(
                        prefs.getString(KEY_YEAR_GRADIENT, null),
                        CustomGradient.DEFAULT_PROGRESS,
                    ),
                    yearCustomTrackColor = prefs.getBoolean(KEY_YEAR_CUSTOM_TRACK, false),
                    yearTrackColor = prefs.getInt(KEY_YEAR_TRACK_COLOR, DEFAULT_YEAR_TRACK),
                    yearCustomTextColor = prefs.getBoolean(KEY_YEAR_CUSTOM_TEXT, false),
                    yearTextColor = prefs.getInt(KEY_YEAR_TEXT_COLOR, Color.WHITE),
                    cpuShowPercent = prefs.getBoolean(KEY_CPU_SHOW_PERCENT, true),
                    cpuGaugeColorMode = SystemGaugeColorMode.of(prefs.getString(KEY_CPU_GAUGE_COLOR_MODE, null)),
                    cpuGaugeCustomColor = prefs.getInt(KEY_CPU_GAUGE_CUSTOM_COLOR, DEFAULT_SYSTEM_GAUGE_GREEN),
                    cpuGradient = CustomGradient.decode(
                        prefs.getString(KEY_CPU_GRADIENT, null),
                        CustomGradient.DEFAULT_LOAD,
                    ),
                    ramShowPercent = prefs.getBoolean(KEY_RAM_SHOW_PERCENT, true),
                    ramGaugeColorMode = SystemGaugeColorMode.of(prefs.getString(KEY_RAM_GAUGE_COLOR_MODE, null)),
                    ramGaugeCustomColor = prefs.getInt(KEY_RAM_GAUGE_CUSTOM_COLOR, DEFAULT_SYSTEM_GAUGE_GREEN),
                    ramGradient = CustomGradient.decode(
                        prefs.getString(KEY_RAM_GRADIENT, null),
                        CustomGradient.DEFAULT_LOAD,
                    ),
                    storageShowPercent = prefs.getBoolean(KEY_STORAGE_SHOW_PERCENT, true),
                    storageGaugeColorMode = SystemGaugeColorMode.of(prefs.getString(KEY_STORAGE_GAUGE_COLOR_MODE, null)),
                    storageGaugeCustomColor = prefs.getInt(KEY_STORAGE_GAUGE_CUSTOM_COLOR, DEFAULT_SYSTEM_GAUGE_GREEN),
                    storageGradient = CustomGradient.decode(
                        prefs.getString(KEY_STORAGE_GRADIENT, null),
                        CustomGradient.DEFAULT_LOAD,
                    ),
                    batteryTimeFormat = BatteryTimeFormat.of(prefs.getString(KEY_BATTERY_TIME_FORMAT, null)),
                    batteryShowSubtitle = prefs.getBoolean(KEY_BATTERY_SHOW_SUBTITLE, true),
                    batteryBarColorMode = BatteryBarColorMode.of(prefs.getString(KEY_BATTERY_BAR_COLOR_MODE, null)),
                    batteryBarCustomColor = prefs.getInt(KEY_BATTERY_BAR_CUSTOM_COLOR, DEFAULT_SYSTEM_GAUGE_GREEN),
                    batteryGradient = CustomGradient.decode(
                        prefs.getString(KEY_BATTERY_GRADIENT, null),
                        CustomGradient.DEFAULT_BATTERY,
                    ),
                    batteryShowHeadphones = prefs.getBoolean(KEY_BATTERY_SHOW_HEADPHONES, true),
                    batteryDualStyle = BatteryDualStyle.of(prefs.getString(KEY_BATTERY_DUAL_STYLE, null)),
                    brightnessExpandDirection = BrightnessExpandDirection.of(prefs.getString(KEY_BRIGHTNESS_EXPAND_DIR, null)),
                    brightnessAutoCollapse = prefs.getBoolean(KEY_BRIGHTNESS_AUTO_COLLAPSE, true),
                    soundModeExpandDirection = BrightnessExpandDirection.of(prefs.getString(KEY_SOUND_MODE_EXPAND_DIR, null)),
                    soundModeAutoCollapse = prefs.getBoolean(KEY_SOUND_MODE_AUTO_COLLAPSE, true),
                    soundModeDndIconStyle = SoundModeDndIconStyle.of(prefs.getString(KEY_SOUND_MODE_DND_ICON_STYLE, null)),
                    soundModePalette = SoundModePalette(
                        iconsColor = getNullableInt(prefs, KEY_SOUND_MODE_ICONS_COLOR),
                        trackColor = getNullableInt(prefs, KEY_SOUND_MODE_TRACK_COLOR),
                        selectorPillColor = getNullableInt(prefs, KEY_SOUND_MODE_PILL_COLOR),
                        selectedIconColor = getNullableInt(prefs, KEY_SOUND_MODE_SELECTED_ICON_COLOR),
                        dndCoverColor = prefs.getInt(
                            KEY_SOUND_MODE_DND_COVER_COLOR,
                            SoundModePalette.DEFAULT_DND_COVER_COLOR,
                        ),
                        dndCoverIconColor = prefs.getInt(KEY_SOUND_MODE_DND_COVER_ICON_COLOR, Color.WHITE),
                        dnd1x1CircleColor = prefs.getInt(
                            KEY_SOUND_MODE_DND_1X1_CIRCLE_COLOR,
                            SoundModePalette.DEFAULT_DND_1X1_CIRCLE_COLOR,
                        ),
                        dnd1x1IconColor = getNullableInt(prefs, KEY_SOUND_MODE_DND_1X1_ICON_COLOR),
                    ),
                    lockScreenLongPressMenu = prefs.getBoolean(KEY_LOCKSCREEN_LONG_PRESS, true),
                    containerSizes = decodeContainerSizes(prefs.getString(KEY_CONTAINER_SIZES, null)),
                    containerSizesUpdatedAt = prefs.getLong(KEY_CONTAINER_SIZES_TS, 0L),
                )
            }.getOrDefault(WhatWidgetSettings())
        }
    }
}
