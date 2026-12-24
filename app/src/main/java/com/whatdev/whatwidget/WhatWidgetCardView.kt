package com.whatdev.whatwidget

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.asin
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin

/** A background drawable that owns native SurfaceFlinger resources and must be released. */
interface ReleasableDrawable {
    fun release()
}

/**
 * Lock screen card view used for every [WidgetKind], rendered both inside ColorOS host processes
 * (`com.android.systemui`, `com.oplus.wallpapers`) and as a live preview inside WhatWidget.
 *
 * Built purely in code because host processes cannot inflate layouts or drawables from our APK.
 */
@SuppressLint("ViewConstructor")
class WhatWidgetCardView(
    context: Context,
    val kind: WidgetKind,
    private val preferences: SharedPreferences? = null,
    private val isAod: Boolean = false,
    private val systemBackground: ((target: View, appearance: WidgetAppearance) -> Drawable?)? = null,
) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private val textView: TextView?
    private val flashlightView: FlashlightGlyphView?
    private val walletView: WalletGlyphView?
    private val temperatureView: TemperatureGaugeView?
    private val windView: WindSpeedView?
    private val sunPathView: SunPathView?
    private val sunMapView: SunMapView?
    private val yearProgressView: YearProgressView?
    private val systemGaugeView: SystemGaugeView?
    private val batteryTimeView: BatteryTimeView?
    private val brightnessView: BrightnessGlyphView?
    private val ringerView: RingerGlyphView?
    private var state = WhatWidgetSettings.read(preferences)
    private var materialLayer: View? = null
    private var backgroundAttempts = 0
    private var registered = false
    private var attachHooks: (() -> (() -> Unit))? = null
    private var detachCleanup: (() -> Unit)? = null

    private val retryBackground = Runnable { updateBackground() }
    private val refreshPreferences = Runnable {
        if (isAttachedToWindow) render(WhatWidgetSettings.read(preferences))
    }

    // Held as a strong reference: SharedPreferences stores listeners weakly.
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        removeCallbacks(refreshPreferences)
        post(refreshPreferences)
    }

    init {
        layoutParams = ViewGroup.LayoutParams(MATCH, MATCH)
        clipChildren = false
        clipToPadding = false
        // ColorOS lock screen and picker already clip cards to their smooth outline;
        // only the standalone in-app preview clips itself.
        if (systemBackground == null) {
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, cornerRadius(view, currentShape()))
                }
            }
            clipToOutline = true
        }

        when (kind) {
            WidgetKind.FLASHLIGHT -> {
                textView = null
                walletView = null
                temperatureView = null
                windView = null
                sunPathView = null
                sunMapView = null
                yearProgressView = null
                systemGaugeView = null
                batteryTimeView = null
                brightnessView = null
                ringerView = null
                flashlightView = FlashlightGlyphView(context, isAod).also { view ->
                    view.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                    addView(view, LayoutParams(MATCH, MATCH))
                }
                contentDescription = kind.label
            }

            WidgetKind.WALLET -> {
                textView = null
                flashlightView = null
                temperatureView = null
                windView = null
                sunPathView = null
                sunMapView = null
                yearProgressView = null
                systemGaugeView = null
                batteryTimeView = null
                brightnessView = null
                ringerView = null
                walletView = WalletGlyphView(context, isAod).also { view ->
                    view.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                    addView(view, LayoutParams(MATCH, MATCH))
                }
                contentDescription = "Google Wallet"
            }

            WidgetKind.TEXT -> {
                flashlightView = null
                walletView = null
                temperatureView = null
                windView = null
                sunPathView = null
                sunMapView = null
                yearProgressView = null
                systemGaugeView = null
                batteryTimeView = null
                brightnessView = null
                ringerView = null
                textView = TextView(context).apply {
                    gravity = Gravity.CENTER
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    maxLines = 3
                    ellipsize = TextUtils.TruncateAt.END
                    includeFontPadding = false
                    val horizontal = (12 * density).roundToInt()
                    val vertical = (6 * density).roundToInt()
                    setPaddingRelative(horizontal, vertical, horizontal, vertical)
                    setAutoSizeTextTypeUniformWithConfiguration(11, 22, 1, TypedValue.COMPLEX_UNIT_SP)
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }.also { addView(it, LayoutParams(MATCH, MATCH)) }
            }

            WidgetKind.TEMPERATURE -> {
                textView = null
                flashlightView = null
                walletView = null
                windView = null
                sunPathView = null
                sunMapView = null
                yearProgressView = null
                systemGaugeView = null
                batteryTimeView = null
                brightnessView = null
                ringerView = null
                temperatureView = TemperatureGaugeView(context, isAod).also { view ->
                    view.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                    addView(view, LayoutParams(MATCH, MATCH))
                }
                contentDescription = kind.label
            }

            WidgetKind.WIND -> {
                textView = null
                flashlightView = null
                walletView = null
                temperatureView = null
                sunPathView = null
                sunMapView = null
                yearProgressView = null
                systemGaugeView = null
                batteryTimeView = null
                brightnessView = null
                ringerView = null
                windView = WindSpeedView(context, isAod).also { view ->
                    view.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                    addView(view, LayoutParams(MATCH, MATCH))
                }
                contentDescription = kind.label
            }

            WidgetKind.SUN_PATH -> {
                textView = null
                flashlightView = null
                walletView = null
                temperatureView = null
                windView = null
                sunMapView = null
                yearProgressView = null
                systemGaugeView = null
                batteryTimeView = null
                brightnessView = null
                ringerView = null
                sunPathView = SunPathView(context, isAod).also { view ->
                    view.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                    addView(view, LayoutParams(MATCH, MATCH))
                }
                contentDescription = kind.label
            }

            WidgetKind.SUN_MAP -> {
                textView = null
                flashlightView = null
                walletView = null
                temperatureView = null
                windView = null
                sunPathView = null
                yearProgressView = null
                systemGaugeView = null
                batteryTimeView = null
                brightnessView = null
                ringerView = null
                sunMapView = SunMapView(context, isAod).also { view ->
                    view.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                    addView(view, LayoutParams(MATCH, MATCH))
                }
                contentDescription = kind.label
            }

            WidgetKind.YEAR_PROGRESS -> {
                textView = null
                flashlightView = null
                walletView = null
                temperatureView = null
                windView = null
                sunPathView = null
                sunMapView = null
                systemGaugeView = null
                batteryTimeView = null
                brightnessView = null
                ringerView = null
                yearProgressView = YearProgressView(context, isAod).also { view ->
                    view.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                    addView(view, LayoutParams(MATCH, MATCH))
                }
                contentDescription = kind.label
            }

            WidgetKind.CPU,
            WidgetKind.RAM,
            WidgetKind.STORAGE,
                -> {
                textView = null
                flashlightView = null
                walletView = null
                temperatureView = null
                windView = null
                sunPathView = null
                sunMapView = null
                yearProgressView = null
                batteryTimeView = null
                brightnessView = null
                ringerView = null
                systemGaugeView = SystemGaugeView(context, kind, isAod) { pct ->
                    contentDescription = if (pct != null) "${kind.label} $pct%" else kind.label
                }.also { view ->
                    view.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                    addView(view, LayoutParams(MATCH, MATCH))
                }
                contentDescription = kind.label
            }

            WidgetKind.BATTERY_TIME -> {
                textView = null
                flashlightView = null
                walletView = null
                temperatureView = null
                windView = null
                sunPathView = null
                sunMapView = null
                yearProgressView = null
                systemGaugeView = null
                brightnessView = null
                ringerView = null
                batteryTimeView = BatteryTimeView(context, isAod) { description ->
                    contentDescription = description
                }.also { view ->
                    view.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                    addView(view, LayoutParams(MATCH, MATCH))
                }
                contentDescription = kind.label
            }

            WidgetKind.BRIGHTNESS -> {
                textView = null
                flashlightView = null
                walletView = null
                temperatureView = null
                windView = null
                sunPathView = null
                sunMapView = null
                yearProgressView = null
                systemGaugeView = null
                batteryTimeView = null
                ringerView = null
                brightnessView = BrightnessGlyphView(context, isAod).also { view ->
                    view.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                    addView(view, LayoutParams(MATCH, MATCH))
                }
                contentDescription = kind.label
            }

            WidgetKind.SOUND_MODE -> {
                textView = null
                flashlightView = null
                walletView = null
                temperatureView = null
                windView = null
                sunPathView = null
                sunMapView = null
                yearProgressView = null
                systemGaugeView = null
                batteryTimeView = null
                brightnessView = null
                ringerView = RingerGlyphView(context, isAod).also { view ->
                    view.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                    addView(view, LayoutParams(MATCH, MATCH))
                }
                contentDescription = kind.label
            }
        }

        applyForeground()
        applyText()
        if (systemBackground == null) updateBackground()
    }

    /** Registers a lifecycle callback invoked on attach; its returned lambda runs on detach. */
    fun bindAttachLifecycle(onAttach: () -> (() -> Unit)) {
        attachHooks = onAttach
        if (isAttachedToWindow && detachCleanup == null) {
            detachCleanup = runCatching { onAttach() }.getOrNull()
        }
    }

    /** Updates the visual ON/OFF and brightness-level state of the flashlight widget. */
    fun setTorchState(on: Boolean, level: Int = 1, maxLevel: Int = 1) {
        val view = flashlightView ?: return
        view.setTorchState(on, level, maxLevel)
        contentDescription = when {
            !on -> "${kind.label}, Off"
            maxLevel > 1 -> "${kind.label}, On, level $level of $maxLevel"
            else -> "${kind.label}, On"
        }
    }

    fun isTorchOn(): Boolean = flashlightView?.isTorchOn() == true

    /** Sets an optional preview timestamp override for the 2×1 Year Progress widget. */
    fun setPreviewTimeMs(epochMs: Long?) {
        yearProgressView?.setPreviewTimeMs(epochMs)
    }

    /** Sets an optional preview percentage override (`null` = live device metric) for System Info gauges. */
    fun setPreviewPercent(percent: Int?) {
        systemGaugeView?.setPreviewPercent(percent)
    }

    /** Sets an optional preview snapshot override (`null` = live device battery) for Battery Time. */
    fun setPreviewBattery(snapshot: BatterySnapshot?) {
        batteryTimeView?.setPreviewBattery(snapshot)
    }

    /** Updates the brightness fraction (`0f..1f`) rendered as the sun core infill on the 1×1 widget. */
    fun setBrightness(fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        brightnessView?.setBrightness(clamped)
        if (kind == WidgetKind.BRIGHTNESS) {
            contentDescription = "${kind.label}, ${(clamped * 100f).roundToInt()}%"
        }
    }

    private var lastRingerMode: RingerMode = RingerMode.SOUND
    private var lastDndEnabled: Boolean = false

    /** Updates the active ringer mode rendered on the 1×1 Sound Mode widget. */
    fun setRingerMode(mode: RingerMode) {
        lastRingerMode = mode
        ringerView?.setRingerMode(mode)
        updateSoundModeDescription()
    }

    /** Updates the Do Not Disturb state rendered on the 1×1 Sound Mode widget. */
    fun setDndEnabled(enabled: Boolean) {
        lastDndEnabled = enabled
        ringerView?.setDndEnabled(enabled)
        updateSoundModeDescription()
    }

    private fun updateSoundModeDescription() {
        if (kind == WidgetKind.SOUND_MODE) {
            contentDescription = if (lastDndEnabled) {
                "${kind.label}, Do Not Disturb"
            } else {
                "${kind.label}, ${lastRingerMode.label}"
            }
        }
    }

    /** Updates the live weather data rendered by the 1×1 Temperature and Wind complications. */
    fun setWeather(snapshot: WeatherSnapshot?) {
        temperatureView?.let { view ->
            view.setWeather(snapshot)
            contentDescription = if (snapshot == null) {
                kind.label
            } else {
                val unit = state.temperatureUnit
                "${unit.convertFromCelsius(snapshot.currentC)}${unit.label}, low ${unit.convertFromCelsius(snapshot.lowC)}, high ${
                    unit.convertFromCelsius(
                        snapshot.highC
                    )
                }"
            }
        }
        windView?.let { view ->
            view.setWeather(snapshot)
            contentDescription = if (snapshot == null) {
                kind.label
            } else {
                val unit = state.windUnit
                "Wind ${unit.convertFromKmh(snapshot.windSpeedKmh)} ${unit.label}"
            }
        }
        sunPathView?.let { view ->
            view.setWeather(snapshot)
            contentDescription = kind.label
        }
        sunMapView?.let { view ->
            view.setWeather(snapshot)
            contentDescription = kind.label
        }
    }

    fun currentShape(): CardShape = state.effectiveAppearance(kind).shape

    fun render(newState: WhatWidgetSettings) {
        val oldAppearance = state.effectiveAppearance(kind)
        val newAppearance = newState.effectiveAppearance(kind)
        val shapeChanged = oldAppearance.shape != newAppearance.shape
        val backgroundChanged =
            shapeChanged ||
                    oldAppearance.backgroundMode != newAppearance.backgroundMode ||
                    oldAppearance.contourGlow != newAppearance.contourGlow ||
                    oldAppearance.solidBackgroundColor != newAppearance.solidBackgroundColor
        state = newState
        applyForeground()
        applyText()
        if (shapeChanged) {
            invalidateOutline()
            invalidateHostOutlines()
        }
        if (backgroundChanged) {
            removeMaterialLayer()
            invalidateBackground()
        }
    }

    private fun invalidateHostOutlines() {
        var current = parent
        var depth = 0
        while (current is View && depth < 4) {
            current.invalidateOutline()
            if (current is ViewGroup) {
                for (i in 0 until current.childCount) {
                    val sibling = current.getChildAt(i)
                    if (sibling !== this) sibling.invalidateOutline()
                }
            }
            current = current.parent
            depth++
        }
    }

    private fun applyForeground() {
        val appearance = state.effectiveAppearance(kind)
        val customColor = if (appearance.useCustomForegroundColor) appearance.foregroundColor else null
        textView?.setTextColor(
            when {
                customColor != null && isAod -> dimColor(customColor, 0.78f)
                customColor != null -> customColor
                isAod -> 0xD9FFFFFF.toInt()
                else -> Color.WHITE
            },
        )
        flashlightView?.setCustomForeground(customColor)
        flashlightView?.setShape(appearance.shape)
        walletView?.setStyle(
            customForeground = customColor,
            iconStyle = state.walletIconStyle,
            customGradient = state.walletGradient,
            backCardMode = state.walletBackCardMode,
            backCardAdjust = state.walletBackCardAdjustDarknessOpacity,
            backCardDarkness = state.walletBackCardDarkness,
            backCardOpacity = state.walletBackCardOpacity,
            backCardColor = state.walletBackCardColor,
            backCardGradient = state.walletBackCardGradient,
        )
        temperatureView?.setStyle(
            customForeground = customColor,
            unit = state.temperatureUnit,
            showDegree = state.temperatureShowDegree,
            gaugeColorMode = state.temperatureGaugeColor,
            customGradient = state.temperatureGradient,
        )
        windView?.setStyle(
            style = state.windStyle,
            customForeground = customColor,
            unit = state.windUnit,
            accentColorMode = state.windArrowColor,
            ringColorMode = state.windRingColorMode,
            ringCustomColor = state.windRingCustomColor,
            customGradient = state.windGradient,
        )
        sunPathView?.setStyle(
            shape = appearance.shape,
            customForeground = customColor,
            showSky = state.sunPathShowSky,
            circularSky = state.sunPathCircularSky,
            nightGraph = state.sunPathNightGraph,
            showTime = state.sunPathShowTime,
            waveColor = if (state.sunPathCustomWaveColor) state.sunPathWaveColor else null,
            dotColor = if (state.sunPathCustomDotColor) state.sunPathDotColor else null,
            timeColor = if (state.sunPathCustomTimeColor) state.sunPathTimeColor else null,
        )
        sunMapView?.setStyle(
            shape = appearance.shape,
            themeMode = state.sunMapThemeMode,
            showLocationDot = state.sunMapShowLocationDot,
            showSunMarker = state.sunMapShowSunMarker,
        )
        yearProgressView?.setStyle(
            shape = appearance.shape,
            customForeground = customColor,
            style = state.yearProgressStyle,
            span = state.yearProgressSpan,
            titleMode = state.yearTitleMode,
            metricMode = state.yearMetricMode,
            subtitleMode = state.yearSubtitleMode,
            fillColorMode = state.yearFillColorMode,
            fillColor = state.yearFillColor,
            fillGradient = state.yearGradient,
            trackColor = if (state.yearCustomTrackColor) state.yearTrackColor else null,
            textColor = if (state.yearCustomTextColor) state.yearTextColor else null,
        )
        systemGaugeView?.let { view ->
            when (kind) {
                WidgetKind.CPU -> view.setStyle(
                    customForeground = customColor,
                    showPercent = state.cpuShowPercent,
                    colorMode = state.cpuGaugeColorMode,
                    customBarColor = state.cpuGaugeCustomColor,
                    customGradient = state.cpuGradient,
                )
                WidgetKind.RAM -> view.setStyle(
                    customForeground = customColor,
                    showPercent = state.ramShowPercent,
                    colorMode = state.ramGaugeColorMode,
                    customBarColor = state.ramGaugeCustomColor,
                    customGradient = state.ramGradient,
                )
                WidgetKind.STORAGE -> view.setStyle(
                    customForeground = customColor,
                    showPercent = state.storageShowPercent,
                    colorMode = state.storageGaugeColorMode,
                    customBarColor = state.storageGaugeCustomColor,
                    customGradient = state.storageGradient,
                )
                else -> Unit
            }
        }
        batteryTimeView?.setStyle(
            shape = appearance.shape,
            customForeground = customColor,
            timeFormat = state.batteryTimeFormat,
            showSubtitle = state.batteryShowSubtitle,
            barColorMode = state.batteryBarColorMode,
            barCustomColor = state.batteryBarCustomColor,
            customGradient = state.batteryGradient,
            showHeadphones = state.batteryShowHeadphones,
            dualStyle = state.batteryDualStyle,
        )
        brightnessView?.setCustomForeground(customColor)
        ringerView?.setCustomForeground(customColor)
        ringerView?.setDndAppearance(state.soundModeDndIconStyle, state.soundModePalette)
    }

    private fun applyText() {
        val view = textView ?: return
        val value = state.displayText()
        if (view.text?.toString() != value) view.text = value
        contentDescription = value
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isClickable && !isAod) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> animate().scaleX(0.93f).scaleY(0.93f).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    animate().scaleX(1f).scaleY(1f).setDuration(140).start()
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        preferences?.let { prefs ->
            if (!registered) {
                registered = runCatching { prefs.registerOnSharedPreferenceChangeListener(listener) }.isSuccess
            }
            render(WhatWidgetSettings.read(prefs))
        }
        if (detachCleanup == null) {
            attachHooks?.let { detachCleanup = runCatching { it() }.getOrNull() }
        }
        invalidateBackground()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(retryBackground)
        removeCallbacks(refreshPreferences)
        detachCleanup?.let { runCatching { it() } }
        detachCleanup = null
        // CRITICAL: release native SurfaceFlinger blur layers to prevent leaks.
        materialLayer?.replaceBackground(null)
        if (registered) {
            runCatching { preferences?.unregisterOnSharedPreferenceChangeListener(listener) }
            registered = false
        }
        super.onDetachedFromWindow()
    }

    /** Rebuilds the glass background (wallpaper colour, stroke setting, or card size changed). */
    fun invalidateBackground() {
        backgroundAttempts = 0
        removeCallbacks(retryBackground)
        updateBackground()
    }

    private fun updateBackground() {
        val appearance = state.effectiveAppearance(kind)
        val factory = systemBackground
        if (factory == null) {
            background = previewBackground(appearance)
            return
        }
        if (!isAttachedToWindow) return

        val target = materialLayer ?: FrameLayout(context).also { layer ->
            layer.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            layer.addOnLayoutChangeListener { v, l, t, r, b, oldL, oldT, oldR, oldB ->
                if ((r - l != oldR - oldL || b - t != oldB - oldT) && v === materialLayer && isAttachedToWindow) {
                    invalidateBackground()
                }
            }
            addView(layer, 0, LayoutParams(MATCH, MATCH))
            materialLayer = layer
        }

        if (target.width <= 0 || target.height <= 0) return
        val material = runCatching { factory(target, appearance) }.getOrNull()
        if (material != null) {
            target.replaceBackground(material)
            return
        }

        val existing = target.background
        if (existing == null || existing is GradientDrawable) {
            target.replaceBackground(GradientDrawable().apply {
                setColor(FALLBACK_TINT)
                cornerRadius = cornerRadius(target, appearance.shape)
            })
        }
        if (++backgroundAttempts <= MAX_ATTEMPTS) postDelayed(retryBackground, RETRY_MS)
    }

    private fun previewBackground(appearance: WidgetAppearance): GradientDrawable = GradientDrawable().apply {
        cornerRadius = cornerRadius(this@WhatWidgetCardView, appearance.shape)
        when (appearance.backgroundMode) {
            BackgroundMode.STOCK -> {
                setColor(0x40FFFFFF)
                if (appearance.contourGlow) setStroke((1.3f * density).roundToInt(), 0x99FFFFFF.toInt())
            }

            BackgroundMode.BLUR -> setColor(0x33000000)
            BackgroundMode.SOLID -> setColor(appearance.solidBackgroundColor)
        }
    }

    private fun removeMaterialLayer() {
        val layer = materialLayer ?: return
        materialLayer = null
        layer.replaceBackground(null)
        removeView(layer)
    }

    private fun View.replaceBackground(drawable: Drawable?) {
        val old = background
        if (old === drawable) return
        (old as? ReleasableDrawable)?.release()
        background = drawable
    }

    companion object {
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val MAX_ATTEMPTS = 12
        private const val RETRY_MS = 250L
        private const val FALLBACK_TINT = 0x66303030

        fun cornerRadius(view: View, shape: CardShape = CardShape.DEFAULT): Float {
            val side = min(view.width, view.height).toFloat()
            return if (shape == CardShape.PILL) side * 0.5f else side * WhatWidgetSpec.CORNER_PERCENT / 100f
        }

        internal fun dimColor(color: Int, factor: Float): Int {
            val a = (Color.alpha(color) * factor).roundToInt().coerceIn(0, 255)
            return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
        }
    }
}

/**
 * Programmatically drawn flashlight icon for 1x1 cards. Renders cleanly inside SystemUI and
 * Wallpapers without requiring module APK resource loading.
 */
@SuppressLint("ViewConstructor")
private class FlashlightGlyphView(
    context: Context,
    private val isAod: Boolean,
) : View(context) {
    private var torchOn = false
    private var level = 1
    private var maxLevel = 1
    private var customForeground: Int? = null
    private var shape: CardShape = CardShape.DEFAULT

    private val activeOverlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val switchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val headPath = Path()
    private val bodyRect = RectF()
    private val switchRect = RectF()

    fun setTorchState(on: Boolean, level: Int, maxLevel: Int) {
        if (torchOn == on && this.level == level && this.maxLevel == maxLevel) return
        torchOn = on
        this.level = level.coerceAtLeast(1)
        this.maxLevel = maxLevel.coerceAtLeast(1)
        invalidate()
    }

    fun setCustomForeground(color: Int?) {
        if (customForeground == color) return
        customForeground = color
        invalidate()
    }

    fun setShape(newShape: CardShape) {
        if (shape == newShape) return
        shape = newShape
        invalidate()
    }

    fun isTorchOn(): Boolean = torchOn

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val side = min(w, h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val baseFg = customForeground ?: Color.WHITE

        // Subtle bright highlight when the flashlight is active (skipped on AOD).
        if (torchOn && !isAod) {
            val radius = if (shape == CardShape.PILL) side * 0.5f else side * WhatWidgetSpec.CORNER_PERCENT / 100f
            activeOverlayPaint.color = WhatWidgetCardView.dimColor(baseFg, 0.24f)
            bodyRect.set(0f, 0f, w, h)
            canvas.drawRoundRect(bodyRect, radius, radius, activeOverlayPaint)
        }

        val iconColor = when {
            isAod -> WhatWidgetCardView.dimColor(baseFg, 0.70f)
            torchOn -> baseFg
            else -> WhatWidgetCardView.dimColor(baseFg, 0.85f)
        }
        bodyPaint.color = iconColor
        rayPaint.color = iconColor
        switchPaint.color = if (torchOn && !isAod) 0xCC1C1E22.toInt() else 0x801C1E22.toInt()

        val showDots = torchOn && !isAod && maxLevel in 2..6
        val unit = side * (if (showDots) 0.44f else 0.48f)
        val topY = cy - unit * when {
            showDots -> 0.30f
            torchOn && !isAod -> 0.24f
            else -> 0.42f
        }

        // Draw beam rays above the lamp head when ON (length gently scales with brightness level).
        if (torchOn && !isAod) {
            val intensity = if (maxLevel > 1) (level.toFloat() / maxLevel.toFloat()).coerceIn(0.35f, 1f) else 1f
            rayPaint.strokeWidth = unit * 0.085f
            val rayBaseY = topY - unit * 0.14f
            val rayLen = unit * (0.13f + 0.09f * intensity)
            canvas.drawLine(cx, rayBaseY, cx, rayBaseY - rayLen * 1.15f, rayPaint)
            canvas.drawLine(
                cx - unit * 0.24f, rayBaseY + unit * 0.03f,
                cx - unit * 0.37f, rayBaseY - rayLen * 0.85f,
                rayPaint,
            )
            canvas.drawLine(
                cx + unit * 0.24f, rayBaseY + unit * 0.03f,
                cx + unit * 0.37f, rayBaseY - rayLen * 0.85f,
                rayPaint,
            )
        }

        // Lamp head cap.
        val headHalfW = unit * 0.30f
        val neckHalfW = unit * 0.18f
        val capH = unit * 0.14f
        val neckH = unit * 0.14f
        val headBottomY = topY + capH + neckH
        val capCorner = unit * 0.05f

        headPath.reset()
        bodyRect.set(cx - headHalfW, topY, cx + headHalfW, topY + capH)
        headPath.addRoundRect(bodyRect, capCorner, capCorner, Path.Direction.CW)
        canvas.drawPath(headPath, bodyPaint)

        // Tapered neck.
        headPath.reset()
        headPath.moveTo(cx - headHalfW * 0.92f, topY + capH - unit * 0.01f)
        headPath.lineTo(cx + headHalfW * 0.92f, topY + capH - unit * 0.01f)
        headPath.lineTo(cx + neckHalfW, headBottomY)
        headPath.lineTo(cx - neckHalfW, headBottomY)
        headPath.close()
        canvas.drawPath(headPath, bodyPaint)

        // Handle body.
        val bodyBottomY = topY + unit * 0.84f
        val bodyCorner = unit * 0.09f
        bodyRect.set(cx - neckHalfW, headBottomY - unit * 0.03f, cx + neckHalfW, bodyBottomY)
        canvas.drawRoundRect(bodyRect, bodyCorner, bodyCorner, bodyPaint)

        // Power switch pill.
        val switchHalfW = unit * 0.045f
        val switchTop = headBottomY + unit * 0.12f
        val switchBottom = switchTop + unit * 0.17f
        switchRect.set(cx - switchHalfW, switchTop, cx + switchHalfW, switchBottom)
        canvas.drawRoundRect(switchRect, switchHalfW, switchHalfW, switchPaint)

        // Subtle brightness level dots below the handle when multi-level torch is ON.
        if (showDots) {
            val dotRadius = side * 0.026f
            val spacing = dotRadius * 3.2f
            val totalW = (maxLevel - 1) * spacing
            val startX = cx - totalW * 0.5f
            val dotY = bodyBottomY + side * 0.09f
            for (i in 1..maxLevel) {
                dotPaint.color = if (i <= level) iconColor else WhatWidgetCardView.dimColor(baseFg, 0.30f)
                canvas.drawCircle(startX + (i - 1) * spacing, dotY, dotRadius, dotPaint)
            }
        }
    }
}

/**
 * Programmatically drawn 1×1 Google Wallet card-holder icon with negative-space layered cards
 * and a curved thumb-scoop pocket. Supports frosted Monochrome (matching lock screen glass) and
 * Color Cards modes.
 */
@SuppressLint("ViewConstructor")
private class WalletGlyphView(
    context: Context,
    private val isAod: Boolean,
) : View(context) {
    private var customForeground: Int? = null
    private var iconStyle: WalletIconStyle = WalletIconStyle.MONOCHROME
    private var customGradient: CustomGradient = CustomGradient.DEFAULT_WALLET
    private var backCardMode: WalletBackCardMode = WalletBackCardMode.FOLLOW_FIRST
    private var backCardAdjust: Boolean = false
    private var backCardDarkness: Float = 0.30f
    private var backCardOpacity: Float = 1.0f
    private var backCardColor: Int = WhatWidgetSettings.DEFAULT_WALLET_BACK_BLUE
    private var backCardGradient: CustomGradient = CustomGradient.DEFAULT_WALLET

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val pocketPath = Path()
    private val pocketGapMask = Path()
    private val midCardPath = Path()
    private val midCardGapMask = Path()
    private val backCardPath = Path()
    private val tmpRect = RectF()

    fun setStyle(
        customForeground: Int?,
        iconStyle: WalletIconStyle,
        customGradient: CustomGradient,
        backCardMode: WalletBackCardMode,
        backCardAdjust: Boolean,
        backCardDarkness: Float,
        backCardOpacity: Float,
        backCardColor: Int,
        backCardGradient: CustomGradient,
    ) {
        if (this.customForeground == customForeground &&
            this.iconStyle == iconStyle &&
            this.customGradient == customGradient &&
            this.backCardMode == backCardMode &&
            this.backCardAdjust == backCardAdjust &&
            this.backCardDarkness == backCardDarkness &&
            this.backCardOpacity == backCardOpacity &&
            this.backCardColor == backCardColor &&
            this.backCardGradient == backCardGradient
        ) return
        this.customForeground = customForeground
        this.iconStyle = iconStyle
        this.customGradient = customGradient
        this.backCardMode = backCardMode
        this.backCardAdjust = backCardAdjust
        this.backCardDarkness = backCardDarkness
        this.backCardOpacity = backCardOpacity
        this.backCardColor = backCardColor
        this.backCardGradient = backCardGradient
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val side = min(w, h)
        if (side <= 0f) return

        val cx = w * 0.5f
        val cy = h * 0.5f
        val baseFg = customForeground ?: Color.WHITE

        val iconW = side * 0.49f
        val iconH = side * 0.42f
        val left = cx - iconW * 0.5f
        val right = cx + iconW * 0.5f
        val top = cy - iconH * 0.49f
        val bottom = top + iconH

        val gap = side * 0.020f
        val pocketTop = top + iconH * 0.30f
        val pocketCorner = iconW * 0.21f
        val scoopHalfW = iconW * 0.24f
        val scoopDepth = iconH * 0.115f

        buildPocketShape(pocketPath, left, pocketTop, right, bottom, pocketCorner, cx, scoopHalfW, scoopDepth)
        buildPocketShape(
            pocketGapMask,
            left - gap,
            pocketTop - gap,
            right + gap,
            bottom + gap,
            pocketCorner,
            cx,
            scoopHalfW,
            scoopDepth,
        )

        // Middle peeking card (subtracting the curved pocket + negative-space gap).
        val midInset = iconW * 0.055f
        val midTop = top + iconH * 0.145f
        val cardCorner = iconW * 0.15f
        midCardPath.reset()
        tmpRect.set(left + midInset, midTop, right - midInset, bottom - pocketCorner * 0.5f)
        midCardPath.addRoundRect(tmpRect, cardCorner, cardCorner, Path.Direction.CW)
        midCardPath.op(pocketGapMask, Path.Op.DIFFERENCE)

        midCardGapMask.reset()
        tmpRect.set(left + midInset - gap, midTop - gap, right - midInset + gap, bottom)
        midCardGapMask.addRoundRect(tmpRect, cardCorner, cardCorner, Path.Direction.CW)

        // Back peeking card (subtracting both the middle card gap and pocket gap).
        val backInset = iconW * 0.115f
        val backCorner = iconW * 0.14f
        backCardPath.reset()
        tmpRect.set(left + backInset, top, right - backInset, bottom - pocketCorner)
        backCardPath.addRoundRect(tmpRect, backCorner, backCorner, Path.Direction.CW)
        backCardPath.op(midCardGapMask, Path.Op.DIFFERENCE)
        backCardPath.op(pocketGapMask, Path.Op.DIFFERENCE)

        val multicolor = iconStyle == WalletIconStyle.MULTICOLOR && !isAod
        val customGrad = iconStyle == WalletIconStyle.CUSTOM_GRADIENT && !isAod

        // 1. Back card (topmost card)
        when {
            isAod -> {
                paint.shader = null
                paint.color = WhatWidgetCardView.dimColor(baseFg, 0.36f)
            }
            multicolor -> {
                paint.shader = null
                paint.color = WALLET_BLUE
            }
            customGrad && backCardMode == WalletBackCardMode.FOLLOW_FIRST -> {
                val (rawColors, positions) = customGradient.toLinearColorsAndPositions()
                val backColors = if (backCardAdjust) {
                    IntArray(rawColors.size) { i -> adjustRgbAndAlpha(rawColors[i], backCardDarkness, backCardOpacity) }
                } else {
                    rawColors
                }
                paint.shader = LinearGradient(
                    left + backInset, top, right - backInset, top,
                    backColors, positions, Shader.TileMode.CLAMP,
                )
                paint.color = Color.WHITE
            }
            customGrad && backCardMode == WalletBackCardMode.CUSTOM_GRADIENT -> {
                val (rawColors, positions) = backCardGradient.toLinearColorsAndPositions()
                val backColors = if (backCardAdjust) {
                    IntArray(rawColors.size) { i -> adjustRgbAndAlpha(rawColors[i], backCardDarkness, backCardOpacity) }
                } else {
                    rawColors
                }
                paint.shader = LinearGradient(
                    left + backInset, top, right - backInset, top,
                    backColors, positions, Shader.TileMode.CLAMP,
                )
                paint.color = Color.WHITE
            }
            customGrad -> {
                paint.shader = null
                paint.color = if (backCardAdjust) {
                    adjustRgbAndAlpha(backCardColor, backCardDarkness, backCardOpacity)
                } else {
                    backCardColor
                }
            }
            else -> {
                paint.shader = null
                paint.color = WhatWidgetCardView.dimColor(baseFg, 0.46f)
            }
        }
        canvas.drawPath(backCardPath, paint)
        paint.shader = null

        // 2. Middle card
        if (multicolor) {
            paint.shader = LinearGradient(
                left + midInset, midTop, right - midInset, midTop,
                intArrayOf(WALLET_RED, WALLET_YELLOW, WALLET_GREEN),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP,
            )
            paint.color = Color.WHITE
        } else if (customGrad) {
            val (colors, positions) = customGradient.toLinearColorsAndPositions()
            paint.shader = LinearGradient(
                left + midInset, midTop, right - midInset, midTop,
                colors, positions, Shader.TileMode.CLAMP,
            )
            paint.color = Color.WHITE
        } else {
            paint.shader = null
            paint.color = WhatWidgetCardView.dimColor(baseFg, if (isAod) 0.54f else 0.70f)
        }
        canvas.drawPath(midCardPath, paint)
        paint.shader = null

        // 3. Front curved wallet pocket
        paint.color = WhatWidgetCardView.dimColor(baseFg, if (isAod) 0.72f else 0.90f)
        canvas.drawPath(pocketPath, paint)
    }

    private fun buildPocketShape(
        out: Path,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        corner: Float,
        cx: Float,
        scoopHalfW: Float,
        scoopDepth: Float,
    ) {
        out.reset()
        val r = corner.coerceAtMost(min((right - left) * 0.5f, (bottom - top) * 0.5f))
        val scoopStart = (cx - scoopHalfW).coerceAtLeast(left + r)
        val scoopEnd = (cx + scoopHalfW).coerceAtMost(right - r)

        out.moveTo(left + r, top)
        out.lineTo(scoopStart, top)
        out.cubicTo(
            scoopStart + scoopHalfW * 0.42f, top,
            cx - scoopHalfW * 0.45f, top + scoopDepth,
            cx, top + scoopDepth,
        )
        out.cubicTo(
            cx + scoopHalfW * 0.45f, top + scoopDepth,
            scoopEnd - scoopHalfW * 0.42f, top,
            scoopEnd, top,
        )
        out.lineTo(right - r, top)
        tmpRect.set(right - 2f * r, top, right, top + 2f * r)
        out.arcTo(tmpRect, -90f, 90f, false)
        out.lineTo(right, bottom - r)
        tmpRect.set(right - 2f * r, bottom - 2f * r, right, bottom)
        out.arcTo(tmpRect, 0f, 90f, false)
        out.lineTo(left + r, bottom)
        tmpRect.set(left, bottom - 2f * r, left + 2f * r, bottom)
        out.arcTo(tmpRect, 90f, 90f, false)
        out.lineTo(left, top + r)
        tmpRect.set(left, top, left + 2f * r, top + 2f * r)
        out.arcTo(tmpRect, 180f, 90f, false)
        out.close()
    }

    private fun adjustRgbAndAlpha(color: Int, darkness: Float, opacity: Float): Int {
        val rgbScale = 1f - darkness.coerceIn(0f, 1f)
        val alpha = (Color.alpha(color) * opacity.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return Color.argb(
            alpha,
            (Color.red(color) * rgbScale).roundToInt().coerceIn(0, 255),
            (Color.green(color) * rgbScale).roundToInt().coerceIn(0, 255),
            (Color.blue(color) * rgbScale).roundToInt().coerceIn(0, 255),
        )
    }

    private companion object {
        const val WALLET_BLUE = 0xFF4285F4.toInt()
        const val WALLET_RED = 0xFFEA4335.toInt()
        const val WALLET_YELLOW = 0xFFFBBC04.toInt()
        const val WALLET_GREEN = 0xFF34A853.toInt()
    }
}

/**
 * Programmatically drawn iOS "Open Gauge Image" circular weather complication for 1×1 cards.
 * Displays the current temperature in the center, today's low-to-high temperature range along a
 * 270° open arc with a range indicator dot, and a vector weather condition icon in the bottom gap.
 */
@SuppressLint("ViewConstructor")
private class TemperatureGaugeView(
    context: Context,
    private val isAod: Boolean,
) : View(context) {
    private var snapshot: WeatherSnapshot? = null
    private var customForeground: Int? = null
    private var unit: TemperatureUnit = TemperatureUnit.CELSIUS
    private var showDegree: Boolean = true
    private var gaugeColorMode: GaugeColorMode = GaugeColorMode.DEFAULT
    private var customGradient: CustomGradient = CustomGradient.DEFAULT_TEMPERATURE

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val gaugePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val tempPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val iconFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val iconStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val arcRect = RectF()
    private val iconPath = Path()
    private val gradientMatrix = Matrix()

    fun setWeather(weather: WeatherSnapshot?) {
        if (snapshot == weather) return
        snapshot = weather
        invalidate()
    }

    fun setStyle(
        customForeground: Int?,
        unit: TemperatureUnit,
        showDegree: Boolean,
        gaugeColorMode: GaugeColorMode,
        customGradient: CustomGradient,
    ) {
        if (this.customForeground == customForeground &&
            this.unit == unit &&
            this.showDegree == showDegree &&
            this.gaugeColorMode == gaugeColorMode &&
            this.customGradient == customGradient
        ) return
        this.customForeground = customForeground
        this.unit = unit
        this.showDegree = showDegree
        this.gaugeColorMode = gaugeColorMode
        this.customGradient = customGradient
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val side = min(w, h)
        if (side <= 0f) return

        val cx = w * 0.5f
        val cy = h * 0.5f
        val strokeW = side * 0.088f
        val pad = side * 0.125f + strokeW * 0.5f
        val radius = (side * 0.5f) - pad
        arcRect.set(cx - radius, cy - radius, cx + radius, cy + radius)

        val baseFg = customForeground ?: Color.WHITE
        val fgColor = if (isAod) WhatWidgetCardView.dimColor(baseFg, 0.78f) else baseFg

        // Subtle background track along the 270° open arc (135° -> 405°, gap at 6 o'clock).
        trackPaint.strokeWidth = strokeW
        trackPaint.color = WhatWidgetCardView.dimColor(fgColor, if (isAod) 0.16f else 0.22f)
        canvas.drawArc(arcRect, START_ANGLE, SWEEP_ANGLE, false, trackPaint)

        // Active colored gauge bar.
        val weather = snapshot
        gaugePaint.strokeWidth = strokeW
        when {
            isAod -> {
                gaugePaint.shader = null
                gaugePaint.color = WhatWidgetCardView.dimColor(fgColor, 0.45f)
            }
            gaugeColorMode == GaugeColorMode.CUSTOM_GRADIENT -> {
                val (colors, positions) = customGradient.toOpenArcSweepColorsAndPositions()
                val shader = SweepGradient(cx, cy, colors, positions)
                gradientMatrix.reset()
                gradientMatrix.setRotate(GAP_CENTER_ANGLE, cx, cy)
                shader.setLocalMatrix(gradientMatrix)
                gaugePaint.color = Color.WHITE
                gaugePaint.shader = shader
            }
            gaugeColorMode == GaugeColorMode.FOLLOW_ICON || weather == null -> {
                gaugePaint.shader = null
                gaugePaint.color = fgColor
            }
            else -> {
                // Place the SweepGradient 0°/360° seam at 90° (center of the empty bottom gap)
                // so both rounded end caps at 135° (0.125) and 405° (0.875) get pure end colors
                // with zero seam bleed.
                val colors = buildTempGradientColors(weather.lowC, weather.highC)
                val positions = floatArrayOf(0f, 0.125f, 0.3125f, 0.50f, 0.6875f, 0.875f, 1f)
                val shader = SweepGradient(cx, cy, colors, positions)
                gradientMatrix.reset()
                gradientMatrix.setRotate(GAP_CENTER_ANGLE, cx, cy)
                shader.setLocalMatrix(gradientMatrix)
                gaugePaint.color = Color.WHITE
                gaugePaint.shader = shader
            }
        }
        canvas.drawArc(arcRect, START_ANGLE, SWEEP_ANGLE, false, gaugePaint)

        // Overhanging white indicator dot (no dark outline, matching Wind Ring & Wind Comet).
        if (weather != null) {
            val span = (weather.highC - weather.lowC).toFloat()
            val fraction = if (span <= 0.5f) 0.5f else ((weather.currentC - weather.lowC) / span).coerceIn(0f, 1f)
            val angleRad = Math.toRadians((START_ANGLE + SWEEP_ANGLE * fraction).toDouble())
            val dotX = cx + (radius * cos(angleRad)).toFloat()
            val dotY = cy + (radius * sin(angleRad)).toFloat()

            dotPaint.color = fgColor
            canvas.drawCircle(dotX, dotY, strokeW * 0.64f, dotPaint)
        }

        // Center current temperature label.
        val suffix = if (showDegree) "°" else ""
        val label = if (weather != null) "${unit.convertFromCelsius(weather.currentC)}$suffix" else "--$suffix"
        val sizeFactor = when {
            label.length >= 4 -> 0.24f
            label.length == 3 -> 0.29f
            else -> 0.33f
        }
        tempPaint.color = fgColor
        tempPaint.textSize = side * sizeFactor
        val fm = tempPaint.fontMetrics
        val textBaseline = cy - side * 0.015f - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(label, cx, textBaseline, tempPaint)

        // Bottom gap weather icon nestled in the 90° opening at 6 o'clock.
        val iconSize = side * 0.24f
        val iconCy = cy + radius * 0.84f
        drawWeatherIcon(
            canvas = canvas,
            cx = cx,
            cy = iconCy,
            size = iconSize,
            condition = weather?.condition ?: WeatherCondition.PARTLY_CLOUDY,
            isNight = weather?.isNight == true,
            color = fgColor,
        )
    }

    private fun drawWeatherIcon(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        condition: WeatherCondition,
        isNight: Boolean,
        color: Int,
    ) {
        iconFillPaint.color = color
        iconStrokePaint.color = color
        iconStrokePaint.strokeWidth = size * 0.11f

        when (condition) {
            WeatherCondition.CLEAR -> {
                if (isNight) drawMoon(canvas, cx, cy, size * 0.44f) else drawSun(canvas, cx, cy, size * 0.46f)
            }

            WeatherCondition.PARTLY_CLOUDY -> {
                val accentCx = cx + size * 0.18f
                val accentCy = cy - size * 0.16f
                if (isNight) {
                    drawMoon(canvas, accentCx, accentCy, size * 0.26f)
                } else {
                    drawSun(canvas, accentCx, accentCy, size * 0.28f)
                }
                drawCloud(canvas, cx - size * 0.06f, cy + size * 0.12f, size * 0.78f)
            }

            WeatherCondition.CLOUDY -> {
                drawCloud(canvas, cx, cy + size * 0.04f, size * 0.90f)
            }

            WeatherCondition.RAIN -> {
                drawCloud(canvas, cx, cy - size * 0.10f, size * 0.82f)
                iconStrokePaint.strokeWidth = size * 0.095f
                val topY = cy + size * 0.22f
                val botY = cy + size * 0.42f
                for (dx in floatArrayOf(-0.22f, 0f, 0.22f)) {
                    val x = cx + size * dx
                    canvas.drawLine(x, topY, x - size * 0.07f, botY, iconStrokePaint)
                }
            }

            WeatherCondition.THUNDERSTORM -> {
                drawCloud(canvas, cx, cy - size * 0.12f, size * 0.82f)
                iconPath.reset()
                iconPath.moveTo(cx + size * 0.05f, cy + size * 0.10f)
                iconPath.lineTo(cx - size * 0.10f, cy + size * 0.30f)
                iconPath.lineTo(cx + size * 0.01f, cy + size * 0.30f)
                iconPath.lineTo(cx - size * 0.06f, cy + size * 0.48f)
                iconPath.lineTo(cx + size * 0.13f, cy + size * 0.25f)
                iconPath.lineTo(cx + size * 0.02f, cy + size * 0.25f)
                iconPath.close()
                canvas.drawPath(iconPath, iconFillPaint)
            }

            WeatherCondition.SNOW -> {
                drawCloud(canvas, cx, cy - size * 0.12f, size * 0.82f)
                val dotR = size * 0.065f
                canvas.drawCircle(cx - size * 0.20f, cy + size * 0.30f, dotR, iconFillPaint)
                canvas.drawCircle(cx, cy + size * 0.38f, dotR, iconFillPaint)
                canvas.drawCircle(cx + size * 0.20f, cy + size * 0.30f, dotR, iconFillPaint)
            }

            WeatherCondition.FOG -> {
                drawCloud(canvas, cx, cy - size * 0.14f, size * 0.78f)
                iconStrokePaint.strokeWidth = size * 0.095f
                canvas.drawLine(
                    cx - size * 0.34f,
                    cy + size * 0.24f,
                    cx + size * 0.34f,
                    cy + size * 0.24f,
                    iconStrokePaint
                )
                canvas.drawLine(
                    cx - size * 0.24f,
                    cy + size * 0.40f,
                    cx + size * 0.24f,
                    cy + size * 0.40f,
                    iconStrokePaint
                )
            }

            WeatherCondition.WINDY -> {
                iconStrokePaint.strokeWidth = size * 0.11f
                canvas.drawLine(
                    cx - size * 0.38f,
                    cy - size * 0.12f,
                    cx + size * 0.26f,
                    cy - size * 0.12f,
                    iconStrokePaint
                )
                canvas.drawLine(
                    cx - size * 0.28f,
                    cy + size * 0.08f,
                    cx + size * 0.38f,
                    cy + size * 0.08f,
                    iconStrokePaint
                )
                canvas.drawLine(
                    cx - size * 0.18f,
                    cy + size * 0.28f,
                    cx + size * 0.20f,
                    cy + size * 0.28f,
                    iconStrokePaint
                )
            }
        }
    }

    private fun drawSun(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val coreR = radius * 0.54f
        canvas.drawCircle(cx, cy, coreR, iconFillPaint)
        iconStrokePaint.strokeWidth = radius * 0.18f
        val inner = radius * 0.76f
        val outer = radius * 1.02f
        for (i in 0 until 8) {
            val angle = Math.toRadians(i * 45.0)
            val cosA = cos(angle).toFloat()
            val sinA = sin(angle).toFloat()
            canvas.drawLine(cx + inner * cosA, cy + inner * sinA, cx + outer * cosA, cy + outer * sinA, iconStrokePaint)
        }
    }

    private fun drawMoon(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        iconPath.reset()
        val full = Path().apply { addCircle(cx, cy, radius, Path.Direction.CW) }
        val cutout =
            Path().apply { addCircle(cx + radius * 0.42f, cy - radius * 0.24f, radius * 0.86f, Path.Direction.CW) }
        iconPath.op(full, cutout, Path.Op.DIFFERENCE)
        canvas.drawPath(iconPath, iconFillPaint)
    }

    private fun drawCloud(canvas: Canvas, cx: Float, cy: Float, width: Float) {
        val h = width * 0.56f
        val baseY = cy + h * 0.34f
        val rLeft = width * 0.21f
        val rMid = width * 0.27f
        val rRight = width * 0.18f
        canvas.drawCircle(cx - width * 0.24f, baseY - rLeft, rLeft, iconFillPaint)
        canvas.drawCircle(cx - width * 0.02f, baseY - rMid * 1.15f, rMid, iconFillPaint)
        canvas.drawCircle(cx + width * 0.25f, baseY - rRight, rRight, iconFillPaint)
        canvas.drawRoundRect(
            cx - width * 0.45f,
            baseY - rRight * 1.6f,
            cx + width * 0.43f,
            baseY,
            rRight,
            rRight,
            iconFillPaint,
        )
    }

    private fun buildTempGradientColors(lowC: Int, highC: Int): IntArray {
        val lo = lowC.toFloat()
        val hi = if (highC <= lowC) lo + 6f else highC.toFloat()
        val c0 = colorForTempC(lo)
        val c1 = colorForTempC(lo + (hi - lo) * 0.25f)
        val c2 = colorForTempC(lo + (hi - lo) * 0.50f)
        val c3 = colorForTempC(lo + (hi - lo) * 0.75f)
        val c4 = colorForTempC(hi)
        return intArrayOf(c0, c0, c1, c2, c3, c4, c4)
    }

    private fun colorForTempC(tempC: Float): Int {
        if (tempC <= TEMP_STOPS.first()) return TEMP_COLORS.first()
        if (tempC >= TEMP_STOPS.last()) return TEMP_COLORS.last()
        for (i in 0 until TEMP_STOPS.lastIndex) {
            val t0 = TEMP_STOPS[i]
            val t1 = TEMP_STOPS[i + 1]
            if (tempC in t0..t1) {
                val f = (tempC - t0) / (t1 - t0)
                return lerpColor(TEMP_COLORS[i], TEMP_COLORS[i + 1], f)
            }
        }
        return TEMP_COLORS.last()
    }

    private fun lerpColor(start: Int, end: Int, t: Float): Int {
        val a = (Color.alpha(start) + (Color.alpha(end) - Color.alpha(start)) * t).roundToInt()
        val r = (Color.red(start) + (Color.red(end) - Color.red(start)) * t).roundToInt()
        val g = (Color.green(start) + (Color.green(end) - Color.green(start)) * t).roundToInt()
        val b = (Color.blue(start) + (Color.blue(end) - Color.blue(start)) * t).roundToInt()
        return Color.argb(a, r, g, b)
    }

    private fun adjustRgbAndAlpha(color: Int, darkness: Float, opacity: Float): Int {
        val rgbScale = 1f - darkness.coerceIn(0f, 1f)
        val alpha = (Color.alpha(color) * opacity.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return Color.argb(
            alpha,
            (Color.red(color) * rgbScale).roundToInt().coerceIn(0, 255),
            (Color.green(color) * rgbScale).roundToInt().coerceIn(0, 255),
            (Color.blue(color) * rgbScale).roundToInt().coerceIn(0, 255),
        )
    }

    private companion object {
        const val GAP_CENTER_ANGLE = 90f
        const val START_ANGLE = 135f
        const val SWEEP_ANGLE = 270f

        val TEMP_STOPS = floatArrayOf(-15f, -5f, 4f, 12f, 20f, 28f, 36f)
        val TEMP_COLORS = intArrayOf(
            0xFF4F6DFF.toInt(), // Deep icy blue (<= -15°C)
            0xFF38BDF8.toInt(), // Freezing sky blue (-5°C)
            0xFF22D3EE.toInt(), // Cool cyan (4°C)
            0xFF34D399.toInt(), // Mild mint/green (12°C)
            0xFFFACC15.toInt(), // Warm yellow (20°C)
            0xFFFB923C.toInt(), // Hot orange (28°C)
            0xFFEF4444.toInt(), // Extreme red (>= 36°C)
        )
    }
}

/**
 * Programmatically drawn 1×1 Wind Speed & Direction complications:
 *  - [WindStyle.RING]: Full 360° orange circular gauge + centered speed + overhanging white heading dot.
 *  - [WindStyle.COMET]: Tapered speed-colored comet tailwind ring + overhanging white heading dot.
 *  - [WindStyle.DIAL]: 24-tick compass bezel fading smoothly to transparent by 130° + orbiting pointer.
 */
@SuppressLint("ViewConstructor")
private class WindSpeedView(
    context: Context,
    private val isAod: Boolean,
) : View(context) {
    private var snapshot: WeatherSnapshot? = null
    private var style: WindStyle = WindStyle.RING
    private var customForeground: Int? = null
    private var unit: WindSpeedUnit = WindSpeedUnit.KMH
    private var accentColorMode: GaugeColorMode = GaugeColorMode.DEFAULT
    private var ringColorMode: WindRingColorMode = WindRingColorMode.ORANGE
    private var ringCustomColor: Int = RING_ORANGE
    private var customGradient: CustomGradient = CustomGradient.DEFAULT_WIND
    private val ringGradientMatrix = Matrix()

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val speedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val unitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val arrowPath = Path()

    fun setWeather(weather: WeatherSnapshot?) {
        if (snapshot == weather) return
        snapshot = weather
        invalidate()
    }

    fun setStyle(
        style: WindStyle,
        customForeground: Int?,
        unit: WindSpeedUnit,
        accentColorMode: GaugeColorMode,
        ringColorMode: WindRingColorMode,
        ringCustomColor: Int,
        customGradient: CustomGradient,
    ) {
        if (this.style == style &&
            this.customForeground == customForeground &&
            this.unit == unit &&
            this.accentColorMode == accentColorMode &&
            this.ringColorMode == ringColorMode &&
            this.ringCustomColor == ringCustomColor &&
            this.customGradient == customGradient
        ) return
        this.style = style
        this.customForeground = customForeground
        this.unit = unit
        this.accentColorMode = accentColorMode
        this.ringColorMode = ringColorMode
        this.ringCustomColor = ringCustomColor
        this.customGradient = customGradient
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val side = min(w, h)
        if (side <= 0f) return

        val baseFg = customForeground ?: Color.WHITE
        val fgColor = if (isAod) WhatWidgetCardView.dimColor(baseFg, 0.78f) else baseFg
        val weather = snapshot
        val flowDegrees = if (weather != null) (weather.windDegrees + 180) % 360 else 0

        when (style) {
            WindStyle.RING -> drawCompassRing(canvas, w, h, side, fgColor, weather, flowDegrees)
            WindStyle.COMET -> drawCometRing(canvas, w, h, side, fgColor, weather, flowDegrees)
            WindStyle.DIAL -> drawCompassBezel(canvas, w, h, side, fgColor, weather, flowDegrees)
        }
    }

    /** Full 360° orange circular gauge, centered speed numeral, and overhanging white heading dot. */
    private fun drawCompassRing(
        canvas: Canvas,
        w: Float,
        h: Float,
        side: Float,
        fgColor: Int,
        weather: WeatherSnapshot?,
        flowDegrees: Int,
    ) {
        val cx = w * 0.5f
        val cy = h * 0.5f
        val strokeW = side * 0.088f
        val ringR = (side * 0.5f) - (side * 0.125f + strokeW * 0.5f)

        ringPaint.strokeWidth = strokeW
        when {
            isAod -> {
                ringPaint.shader = null
                ringPaint.color = WhatWidgetCardView.dimColor(fgColor, 0.45f)
            }
            ringColorMode == WindRingColorMode.CUSTOM_GRADIENT -> {
                val (colors, positions) = customGradient.toFullRingSweepColorsAndPositions()
                val shader = SweepGradient(cx, cy, colors, positions)
                ringGradientMatrix.reset()
                ringGradientMatrix.setRotate(-90f, cx, cy)
                shader.setLocalMatrix(ringGradientMatrix)
                ringPaint.color = Color.WHITE
                ringPaint.shader = shader
            }
            ringColorMode == WindRingColorMode.WIND_LEVEL -> {
                ringPaint.shader = null
                ringPaint.color = if (weather != null) {
                    colorForWindKmh(weather.windSpeedKmh.toFloat().coerceAtLeast(0f))
                } else {
                    fgColor
                }
            }
            ringColorMode == WindRingColorMode.CUSTOM -> {
                ringPaint.shader = null
                ringPaint.color = ringCustomColor
            }
            else -> {
                ringPaint.shader = null
                ringPaint.color = RING_ORANGE
            }
        }
        canvas.drawCircle(cx, cy, ringR, ringPaint)
        ringPaint.shader = null

        // Centered, overhanging white heading dot with no black outline (thicker than the ring stroke).
        if (weather != null) {
            val angleRad = Math.toRadians((flowDegrees - 90).toDouble())
            val dotX = cx + (ringR * cos(angleRad)).toFloat()
            val dotY = cy + (ringR * sin(angleRad)).toFloat()
            fillPaint.color = if (isAod) WhatWidgetCardView.dimColor(Color.WHITE, 0.78f) else Color.WHITE
            canvas.drawCircle(dotX, dotY, strokeW * 0.72f, fillPaint)
        }

        // Bold speed number only, dead-center.
        val speedText = if (weather != null) unit.convertFromKmh(weather.windSpeedKmh).toString() else "--"
        speedPaint.textAlign = Paint.Align.CENTER
        speedPaint.color = fgColor
        speedPaint.textSize = side * if (speedText.length >= 3) 0.27f else 0.34f
        val fm = speedPaint.fontMetrics
        canvas.drawText(speedText, cx, cy - (fm.ascent + fm.descent) * 0.5f, speedPaint)
    }

    /** Tapered speed-colored comet arc streaming into an overhanging white heading dot. */
    private fun drawCometRing(
        canvas: Canvas,
        w: Float,
        h: Float,
        side: Float,
        fgColor: Int,
        weather: WeatherSnapshot?,
        flowDegrees: Int,
    ) {
        val cx = w * 0.5f
        val cy = h * 0.5f
        val strokeW = side * 0.082f
        val ringR = (side * 0.5f) - (side * 0.125f + strokeW * 0.5f)

        // Faint 360° track.
        ringPaint.strokeWidth = strokeW
        ringPaint.color = WhatWidgetCardView.dimColor(fgColor, if (isAod) 0.14f else 0.18f)
        canvas.drawCircle(cx, cy, ringR, ringPaint)

        // 4 subtle inner cardinal ticks (North brighter).
        ringPaint.strokeWidth = side * 0.015f
        val tickIn = ringR - strokeW * 0.92f
        val tickOut = ringR - strokeW * 0.56f
        for (i in 0 until 4) {
            val a = Math.toRadians((i * 90 - 90).toDouble())
            val ca = cos(a).toFloat()
            val sa = sin(a).toFloat()
            ringPaint.color = WhatWidgetCardView.dimColor(fgColor, if (i == 0) 0.72f else 0.32f)
            canvas.drawLine(cx + tickIn * ca, cy + tickIn * sa, cx + tickOut * ca, cy + tickOut * sa, ringPaint)
        }

        // Tapered comet tail sweeping clockwise into flowDegrees (arc length scales with speed).
        if (weather != null) {
            val kmh = weather.windSpeedKmh.toFloat().coerceAtLeast(0f)
            val useCustomGrad = !isAod && accentColorMode == GaugeColorMode.CUSTOM_GRADIENT
            val accentColor = when {
                isAod -> WhatWidgetCardView.dimColor(fgColor, 0.65f)
                accentColorMode == GaugeColorMode.FOLLOW_ICON -> fgColor
                useCustomGrad -> customGradient.sample(1f)
                else -> colorForWindKmh(kmh)
            }
            val tailSpan = 28f + (min(kmh, 70f) / 70f) * 145f
            val steps = 44
            for (i in 0 until steps) {
                val t = i.toFloat() / (steps - 1)
                val aRad = Math.toRadians((flowDegrees - tailSpan * (1f - t) - 90f).toDouble())
                val px = cx + (ringR * cos(aRad)).toFloat()
                val py = cy + (ringR * sin(aRad)).toFloat()
                val segR = strokeW * (0.18f + 0.34f * t)
                val alphaFactor = 0.08f + 0.92f * t.pow(1.35f)
                val segColor = if (useCustomGrad) customGradient.sample(t) else accentColor
                fillPaint.color = WhatWidgetCardView.dimColor(segColor, alphaFactor)
                canvas.drawCircle(px, py, segR, fillPaint)
            }

            // Overhanging white heading dot with no black outline.
            val headRad = Math.toRadians((flowDegrees - 90).toDouble())
            val dotX = cx + (ringR * cos(headRad)).toFloat()
            val dotY = cy + (ringR * sin(headRad)).toFloat()
            fillPaint.color = fgColor
            canvas.drawCircle(dotX, dotY, strokeW * 0.64f, fillPaint)
        }

        drawCenteredSpeedAndUnit(canvas, cx, cy, side, fgColor, weather)
    }

    /** 24-tick watch bezel whose dashes fade smoothly to transparent by 130°, plus orbiting pointer. */
    private fun drawCompassBezel(
        canvas: Canvas,
        w: Float,
        h: Float,
        side: Float,
        fgColor: Int,
        weather: WeatherSnapshot?,
        flowDegrees: Int,
    ) {
        val cx = w * 0.5f
        val cy = h * 0.5f
        val ringR = side * 0.375f
        val kmh = weather?.windSpeedKmh?.toFloat()?.coerceAtLeast(0f) ?: 0f
        val useCustomGrad = !isAod && accentColorMode == GaugeColorMode.CUSTOM_GRADIENT
        val accentColor = when {
            isAod -> fgColor
            accentColorMode == GaugeColorMode.FOLLOW_ICON || weather == null -> fgColor
            useCustomGrad -> customGradient.sample(1f)
            else -> colorForWindKmh(kmh)
        }

        // 36 radial ticks (every 10°) fading smoothly to 0 alpha at 130° away from the wind heading.
        val fadeCutoff = 130f
        val colorSpread = 42f + (min(kmh, 70f) / 70f) * 78f
        for (i in 0 until 36) {
            val tickDeg = i * 10f
            val diff = abs(((tickDeg - flowDegrees + 180f) % 360f + 360f) % 360f - 180f)
            if (diff >= fadeCutoff) continue

            val fade = (1f - diff / fadeCutoff).pow(1.5f)
            val isCard = (i % 9 == 0)
            val rOut = ringR + side * if (isCard) 0.025f else 0.015f
            val rIn = ringR - side * if (isCard) 0.036f else 0.022f
            val aRad = Math.toRadians((tickDeg - 90f).toDouble())
            val ca = cos(aRad).toFloat()
            val sa = sin(aRad).toFloat()

            val baseTickColor = if (diff < colorSpread) {
                val targetAccent = if (useCustomGrad) {
                    customGradient.sample(1f - diff / colorSpread)
                } else {
                    accentColor
                }
                lerpColor(fgColor, targetAccent, (1f - diff / colorSpread).pow(0.65f))
            } else {
                fgColor
            }
            val maxAlpha = if (isCard) 0.95f else 0.78f
            ringPaint.strokeWidth = side * if (isCard) 0.015f else 0.010f
            ringPaint.color = WhatWidgetCardView.dimColor(baseTickColor, fade * maxAlpha)
            canvas.drawLine(cx + rIn * ca, cy + rIn * sa, cx + rOut * ca, cy + rOut * sa, ringPaint)
        }

        // Miniature outward-pointing pointer pip hugging the bezel at flowDegrees.
        if (weather != null) {
            val pr = side * 0.075f
            val baseR = ringR - side * 0.012f
            arrowPath.reset()
            arrowPath.moveTo(baseR + pr * 1.15f, 0f)
            arrowPath.lineTo(baseR - pr * 0.45f, pr * 0.72f)
            arrowPath.lineTo(baseR - pr * 0.15f, 0f)
            arrowPath.lineTo(baseR - pr * 0.45f, -pr * 0.72f)
            arrowPath.close()

            canvas.save()
            canvas.translate(cx, cy)
            canvas.rotate((flowDegrees - 90).toFloat())
            fillPaint.color = accentColor
            canvas.drawPath(arrowPath, fillPaint)
            canvas.restore()
        }

        drawCenteredSpeedAndUnit(canvas, cx, cy, side, fgColor, weather)
    }

    private fun drawCenteredSpeedAndUnit(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        side: Float,
        fgColor: Int,
        weather: WeatherSnapshot?,
    ) {
        val speedText = if (weather != null) unit.convertFromKmh(weather.windSpeedKmh).toString() else "--"
        speedPaint.textAlign = Paint.Align.CENTER
        unitPaint.textAlign = Paint.Align.CENTER

        speedPaint.color = fgColor
        speedPaint.textSize = side * if (speedText.length >= 3) 0.23f else 0.28f
        val sfm = speedPaint.fontMetrics
        canvas.drawText(speedText, cx, cy - side * 0.055f - (sfm.ascent + sfm.descent) * 0.5f, speedPaint)

        unitPaint.color = WhatWidgetCardView.dimColor(fgColor, if (isAod) 0.65f else 0.76f)
        unitPaint.textSize = side * 0.102f
        val ufm = unitPaint.fontMetrics
        canvas.drawText(unit.label, cx, cy + side * 0.145f - (ufm.ascent + ufm.descent) * 0.5f, unitPaint)
    }

    private fun colorForWindKmh(kmh: Float): Int {
        if (kmh <= WIND_STOPS.first()) return WIND_COLORS.first()
        if (kmh >= WIND_STOPS.last()) return WIND_COLORS.last()
        for (i in 0 until WIND_STOPS.lastIndex) {
            val s0 = WIND_STOPS[i]
            val s1 = WIND_STOPS[i + 1]
            if (kmh in s0..s1) {
                val f = (kmh - s0) / (s1 - s0)
                return lerpColor(WIND_COLORS[i], WIND_COLORS[i + 1], f)
            }
        }
        return WIND_COLORS.last()
    }

    private fun lerpColor(start: Int, end: Int, t: Float): Int {
        val a = (Color.alpha(start) + (Color.alpha(end) - Color.alpha(start)) * t).roundToInt()
        val r = (Color.red(start) + (Color.red(end) - Color.red(start)) * t).roundToInt()
        val g = (Color.green(start) + (Color.green(end) - Color.green(start)) * t).roundToInt()
        val b = (Color.blue(start) + (Color.blue(end) - Color.blue(start)) * t).roundToInt()
        return Color.argb(a, r, g, b)
    }

    private fun adjustRgbAndAlpha(color: Int, darkness: Float, opacity: Float): Int {
        val rgbScale = 1f - darkness.coerceIn(0f, 1f)
        val alpha = (Color.alpha(color) * opacity.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return Color.argb(
            alpha,
            (Color.red(color) * rgbScale).roundToInt().coerceIn(0, 255),
            (Color.green(color) * rgbScale).roundToInt().coerceIn(0, 255),
            (Color.blue(color) * rgbScale).roundToInt().coerceIn(0, 255),
        )
    }

    private companion object {
        const val RING_ORANGE = 0xFFFF9500.toInt()
        val WIND_STOPS = floatArrayOf(0f, 4f, 15f, 30f, 48f, 68f)
        val WIND_COLORS = intArrayOf(
            0xFFFFFFFF.toInt(), // Calm / none (0–4 km/h)
            0xFFFFFFFF.toInt(), // Very low (4 km/h)
            0xFF4ADE80.toInt(), // Light breeze (15 km/h) — green
            0xFFFACC15.toInt(), // Moderate (30 km/h) — yellow
            0xFFFB923C.toInt(), // Strong (48 km/h) — orange
            0xFFEF4444.toInt(), // Very high / gale (68+ km/h) — red
        )
    }
}

/**
 * Programmatically drawn 1×1 Sunrise / Sunset Solar-Path complication:
 *  - Optional inset Day (blue sky) / Night (starry sky) backdrop matching the card shape.
 *  - Exaggerated continuous cosine solar wave crossing a crisp horizontal horizon line.
 *  - Glowing sun dot positioned at the real current time relative to today's sunrise & sunset.
 *  - Optional next sunrise/sunset time (e.g. `6:03`, no AM/PM) tucked below the horizon.
 */
@SuppressLint("ViewConstructor")
private class SunPathView(
    context: Context,
    private val isAod: Boolean,
) : View(context) {
    private var snapshot: WeatherSnapshot? = null
    private var shape: CardShape = CardShape.DEFAULT
    private var customForeground: Int? = null
    private var showSky: Boolean = true
    private var circularSky: Boolean = false
    private var nightGraph: Boolean = true
    private var showTime: Boolean = true
    private var waveColor: Int? = null
    private var dotColor: Int? = null
    private var timeColor: Int? = null

    private val skyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val horizonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    private val clipPath = Path()
    private val wavePath = Path()
    private val innerRect = RectF()

    private val minuteTick = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) return
            invalidate()
            postDelayed(this, TICK_MS)
        }
    }

    fun setWeather(weather: WeatherSnapshot?) {
        if (snapshot == weather) return
        snapshot = weather
        invalidate()
    }

    fun setStyle(
        shape: CardShape,
        customForeground: Int?,
        showSky: Boolean,
        circularSky: Boolean,
        nightGraph: Boolean,
        showTime: Boolean,
        waveColor: Int?,
        dotColor: Int?,
        timeColor: Int?,
    ) {
        if (this.shape == shape &&
            this.customForeground == customForeground &&
            this.showSky == showSky &&
            this.circularSky == circularSky &&
            this.nightGraph == nightGraph &&
            this.showTime == showTime &&
            this.waveColor == waveColor &&
            this.dotColor == dotColor &&
            this.timeColor == timeColor
        ) return
        this.shape = shape
        this.customForeground = customForeground
        this.showSky = showSky
        this.circularSky = circularSky
        this.nightGraph = nightGraph
        this.showTime = showTime
        this.waveColor = waveColor
        this.dotColor = dotColor
        this.timeColor = timeColor
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!isAod && snapshot?.previewNowMs == null) {
            removeCallbacks(minuteTick)
            postDelayed(minuteTick, TICK_MS)
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(minuteTick)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val side = min(w, h)
        if (side <= 0f) return

        val inset = side * 0.068f
        innerRect.set(inset, inset, w - inset, h - inset)
        val innerW = innerRect.width()
        val innerH = innerRect.height()
        val innerSide = min(innerW, innerH)
        if (innerSide <= 0f) return

        val innerRadius = if (shape == CardShape.PILL || circularSky) {
            innerSide * 0.5f
        } else {
            (WhatWidgetCardView.cornerRadius(this, shape) - inset).coerceAtLeast(0f)
        }

        val solar = computeSolarState(snapshot, nightGraph)
        val baseFg = customForeground ?: Color.WHITE
        val resolvedWave = applyAod(waveColor ?: baseFg)
        val resolvedDot = applyAod(dotColor ?: baseFg)
        val resolvedTime = applyAod(timeColor ?: baseFg)

        clipPath.reset()
        clipPath.addRoundRect(innerRect, innerRadius, innerRadius, Path.Direction.CW)

        canvas.save()
        canvas.clipPath(clipPath)

        // 1. Optional Day (blue sky) / Night (starry sky) inset backdrop (omitted on AOD).
        if (showSky && !isAod) {
            skyPaint.shader = if (solar.isDay) {
                LinearGradient(
                    innerRect.left, innerRect.top,
                    innerRect.left, innerRect.bottom,
                    DAY_SKY_TOP, DAY_SKY_BOTTOM,
                    Shader.TileMode.CLAMP,
                )
            } else {
                LinearGradient(
                    innerRect.left, innerRect.top,
                    innerRect.left, innerRect.bottom,
                    NIGHT_SKY_TOP, NIGHT_SKY_BOTTOM,
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(innerRect, skyPaint)
            skyPaint.shader = null

            if (!solar.isDay) {
                for (i in STARS.indices step 3) {
                    val xf = STARS[i]
                    val yf = STARS[i + 1]
                    if (solar.useNightGraph && showTime && xf in 0.28f..0.72f && yf in 0.11f..0.34f) {
                        continue
                    }
                    val sx = innerRect.left + xf * innerW
                    val sy = innerRect.top + yf * innerH
                    val sr = innerSide * STARS[i + 2]
                    starPaint.color = 0xD8E4EEFF.toInt()
                    canvas.drawCircle(sx, sy, sr, starPaint)
                }
            }
        }

        // 2. Exaggerated continuous cosine solar wave + horizontal horizon line.
        // At night (when nightGraph is enabled), the wave shifts 12h (sign = -1f) so Sunset (0.25) ->
        // Solar Midnight valley (0.50) -> Sunrise (0.75) stays centered in full view.
        val horizonY = innerRect.top + innerH * when {
            solar.useNightGraph && showTime -> 0.45f
            solar.useNightGraph -> 0.46f
            showTime -> 0.49f
            else -> 0.55f
        }
        val waveAmp = innerH * when {
            solar.useNightGraph && showTime -> 0.315f
            solar.useNightGraph -> 0.365f
            showTime -> 0.325f
            else -> 0.375f
        }
        val waveSign = if (solar.useNightGraph) -1f else 1f

        horizonPaint.strokeWidth = innerSide * 0.017f
        horizonPaint.color = WhatWidgetCardView.dimColor(
            resolvedWave,
            if (showSky && !isAod) 0.72f else 0.56f,
        )
        canvas.drawLine(innerRect.left, horizonY, innerRect.right, horizonY, horizonPaint)

        // Sample slightly past [0, 1] so the wave enters & exits the circular clip cleanly as a
        // continuing periodic wave section.
        wavePath.reset()
        val steps = 96
        val tStart = -0.14f
        val tEnd = 1.14f
        for (i in 0..steps) {
            val t = tStart + (tEnd - tStart) * (i.toFloat() / steps)
            val x = innerRect.left + t * innerW
            val y = horizonY + waveSign * waveAmp * cos(2.0 * PI * t).toFloat()
            if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
        }

        wavePaint.strokeWidth = innerSide * 0.056f

        // Above horizon: bright during the day, softer dusk/dawn wings on the night graph.
        canvas.save()
        canvas.clipRect(innerRect.left, innerRect.top, innerRect.right, horizonY)
        wavePaint.color = if (solar.useNightGraph) {
            WhatWidgetCardView.dimColor(resolvedWave, if (isAod) 0.34f else 0.50f)
        } else {
            resolvedWave
        }
        canvas.drawPath(wavePath, wavePaint)
        canvas.restore()

        // Below horizon: softer during the day, bright featured trough on the night graph.
        canvas.save()
        canvas.clipRect(innerRect.left, horizonY, innerRect.right, innerRect.bottom)
        wavePaint.color = if (solar.useNightGraph) {
            WhatWidgetCardView.dimColor(resolvedWave, if (isAod) 0.78f else 0.94f)
        } else {
            WhatWidgetCardView.dimColor(resolvedWave, if (isAod) 0.36f else 0.54f)
        }
        canvas.drawPath(wavePath, wavePaint)
        canvas.restore()

        // 3. Glowing sun dot at the current solar progress along the wave.
        val dotX = innerRect.left + solar.progress * innerW
        val dotY = horizonY + waveSign * waveAmp * cos(2.0 * PI * solar.progress).toFloat()
        val dotR = innerSide * 0.070f

        if (!isAod) {
            val glowR = dotR * 2.35f
            glowPaint.shader = RadialGradient(
                dotX, dotY, glowR,
                intArrayOf(
                    WhatWidgetCardView.dimColor(resolvedDot, 0.78f),
                    WhatWidgetCardView.dimColor(resolvedDot, 0.25f),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(dotX, dotY, glowR, glowPaint)
            glowPaint.shader = null
        }

        dotPaint.color = resolvedDot
        canvas.drawCircle(dotX, dotY, dotR, dotPaint)

        // 4. Optional next sunrise/sunset time (e.g. "6:03", no AM/PM): tucked below the horizon
        // during the day, or centered in the open starry dome above the horizon on the night graph.
        if (showTime) {
            timePaint.textSize = innerSide * 0.175f
            val fm = timePaint.fontMetrics
            val timeFrac = if (solar.useNightGraph) 0.23f else 0.80f
            val baselineY = innerRect.top + innerH * timeFrac - (fm.ascent + fm.descent) * 0.5f
            if (!isAod) {
                timePaint.color = 0x55000000
                canvas.drawText(solar.nextEventTime, innerRect.centerX(), baselineY + innerSide * 0.012f, timePaint)
            }
            timePaint.color = resolvedTime
            canvas.drawText(solar.nextEventTime, innerRect.centerX(), baselineY, timePaint)
        }

        canvas.restore()
    }

    private fun applyAod(color: Int): Int =
        if (isAod) WhatWidgetCardView.dimColor(color, 0.75f) else color

    private data class SolarState(
        val progress: Float,
        val isDay: Boolean,
        val useNightGraph: Boolean,
        val nextEventTime: String,
    )

    private fun computeSolarState(weather: WeatherSnapshot?, enableNightGraph: Boolean): SolarState {
        val nowMs = weather?.previewNowMs ?: System.currentTimeMillis()
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val startOfDayMs = (cal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val defaultSunriseMs = startOfDayMs + 6L * HOUR_MS + 30L * MIN_MS
        val defaultSunsetMs = startOfDayMs + 18L * HOUR_MS + 30L * MIN_MS

        var sunriseMs = if (weather != null && weather.sunriseMs > 0L) weather.sunriseMs else defaultSunriseMs
        var sunsetMs = if (weather != null && weather.sunsetMs > 0L) weather.sunsetMs else defaultSunsetMs

        // Normalize stale provider sunrise/sunset timestamps onto the current calendar day.
        if (sunriseMs < startOfDayMs || sunriseMs >= startOfDayMs + DAY_MS) {
            sunriseMs = alignTimeOfDay(sunriseMs, startOfDayMs)
        }
        if (sunsetMs < startOfDayMs || sunsetMs >= startOfDayMs + DAY_MS) {
            sunsetMs = alignTimeOfDay(sunsetMs, startOfDayMs)
        }
        if (sunsetMs <= sunriseMs) {
            sunriseMs = defaultSunriseMs
            sunsetMs = defaultSunsetMs
        }

        val isDay = nowMs in sunriseMs until sunsetMs
        val useNightGraph = !isDay && enableNightGraph

        val progress = if (useNightGraph) {
            // Map the full continuous night [sunset -> midnight -> next sunrise] onto [0.25 .. 0.75]
            // so the dot glides smoothly across midnight with zero jump and never clips off-screen.
            val nightFraction = if (nowMs >= sunsetMs) {
                val nextSunriseMs = sunriseMs + DAY_MS
                val span = (nextSunriseMs - sunsetMs).coerceAtLeast(MIN_MS).toFloat()
                ((nowMs - sunsetMs).toFloat() / span).coerceIn(0f, 1f)
            } else {
                val prevSunsetMs = sunsetMs - DAY_MS
                val span = (sunriseMs - prevSunsetMs).coerceAtLeast(MIN_MS).toFloat()
                ((nowMs - prevSunsetMs).toFloat() / span).coerceIn(0f, 1f)
            }
            0.25f + 0.50f * nightFraction
        } else {
            // Daytime (or static noon-centered mode): sunrise at 0.25, noon at 0.50, sunset at 0.75.
            when {
                nowMs < sunriseMs -> {
                    val span = (sunriseMs - startOfDayMs).coerceAtLeast(MIN_MS).toFloat()
                    0.25f * ((nowMs - startOfDayMs).toFloat() / span).coerceIn(0f, 1f)
                }

                nowMs <= sunsetMs -> {
                    val span = (sunsetMs - sunriseMs).coerceAtLeast(MIN_MS).toFloat()
                    0.25f + 0.50f * ((nowMs - sunriseMs).toFloat() / span).coerceIn(0f, 1f)
                }

                else -> {
                    val endOfDayMs = startOfDayMs + DAY_MS
                    val span = (endOfDayMs - sunsetMs).coerceAtLeast(MIN_MS).toFloat()
                    0.75f + 0.25f * ((nowMs - sunsetMs).toFloat() / span).coerceIn(0f, 1f)
                }
            }
        }

        val nextEventMs = if (isDay) sunsetMs else sunriseMs
        return SolarState(
            progress = progress.coerceIn(0.02f, 0.98f),
            isDay = isDay,
            useNightGraph = useNightGraph,
            nextEventTime = formatHourMinute12h(nextEventMs),
        )
    }

    private fun alignTimeOfDay(epochMs: Long, startOfDayMs: Long): Long {
        val c = Calendar.getInstance().apply { timeInMillis = epochMs }
        val offsetMs = c.get(Calendar.HOUR_OF_DAY) * HOUR_MS +
                c.get(Calendar.MINUTE) * MIN_MS +
                c.get(Calendar.SECOND) * 1000L
        return startOfDayMs + offsetMs
    }

    private fun formatHourMinute12h(epochMs: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = epochMs }
        val h12 = c.get(Calendar.HOUR).let { if (it == 0) 12 else it }
        val m = c.get(Calendar.MINUTE)
        return "$h12:${m.toString().padStart(2, '0')}"
    }

    private fun adjustRgbAndAlpha(color: Int, darkness: Float, opacity: Float): Int {
        val rgbScale = 1f - darkness.coerceIn(0f, 1f)
        val alpha = (Color.alpha(color) * opacity.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return Color.argb(
            alpha,
            (Color.red(color) * rgbScale).roundToInt().coerceIn(0, 255),
            (Color.green(color) * rgbScale).roundToInt().coerceIn(0, 255),
            (Color.blue(color) * rgbScale).roundToInt().coerceIn(0, 255),
        )
    }

    private companion object {
        const val TICK_MS = 60_000L
        const val MIN_MS = 60_000L
        const val HOUR_MS = 60L * MIN_MS
        const val DAY_MS = 24L * HOUR_MS

        const val DAY_SKY_TOP = 0xFF2E8CEEL.toInt()
        const val DAY_SKY_BOTTOM = 0xFF89CBFBL.toInt()
        const val NIGHT_SKY_TOP = 0xFF0B1026L.toInt()
        const val NIGHT_SKY_BOTTOM = 0xFF1E2A54L.toInt()

        // Deterministic starfield (xFrac, yFrac, radiusFrac) concentrated in the upper night sky.
        val STARS = floatArrayOf(
            0.22f, 0.18f, 0.009f,
            0.34f, 0.12f, 0.012f,
            0.48f, 0.10f, 0.008f,
            0.64f, 0.14f, 0.011f,
            0.78f, 0.21f, 0.009f,
            0.16f, 0.31f, 0.008f,
            0.29f, 0.26f, 0.010f,
            0.71f, 0.28f, 0.012f,
            0.84f, 0.35f, 0.008f,
            0.41f, 0.34f, 0.007f,
            0.57f, 0.38f, 0.009f,
            0.24f, 0.42f, 0.007f,
            0.76f, 0.44f, 0.008f,
            0.46f, 0.56f, 0.007f,
            0.56f, 0.53f, 0.008f,
        )
    }
}

/**
 * Programmatically drawn 2×1 Apple-styled World Day/Night Sun Map complication:
 *  - Equirectangular vector continents rendered purely in code.
 *  - Real-time astronomical twilight & night shadow (deeply dimmed where dark, normal where sunlit).
 *  - Auto Light / Dark map theme based on daylight at the user's location (from ColorOS Weather).
 *  - Small Apple-green user location dot with a smooth breathing glow animation.
 */
@SuppressLint("ViewConstructor")
private class SunMapView(
    context: Context,
    private val isAod: Boolean,
) : View(context) {
    private var snapshot: WeatherSnapshot? = null
    private var shape: CardShape = CardShape.DEFAULT
    private var themeMode: SunMapThemeMode = SunMapThemeMode.AUTO
    private var showLocationDot: Boolean = true
    private var showSunMarker: Boolean = true

    private var breathePhase: Float = 0.5f
    private var breatheAnimator: ValueAnimator? = null

    private var cachedShadowBitmap: Bitmap? = null
    private var cachedShadowMinute: Long = Long.MIN_VALUE
    private var cachedShadowDark: Boolean = false

    private val oceanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val landFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val landStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val shadowBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    private val clipPath = Path()
    private val landPath = Path()
    private val innerRect = RectF()
    private val shadowPixels = IntArray(SHADOW_W * SHADOW_H)

    private val minuteTick = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) return
            invalidate()
            postDelayed(this, TICK_MS)
        }
    }

    fun setWeather(weather: WeatherSnapshot?) {
        if (snapshot == weather) return
        snapshot = weather
        invalidate()
    }

    fun setStyle(
        shape: CardShape,
        themeMode: SunMapThemeMode,
        showLocationDot: Boolean,
        showSunMarker: Boolean,
    ) {
        if (this.shape == shape &&
            this.themeMode == themeMode &&
            this.showLocationDot == showLocationDot &&
            this.showSunMarker == showSunMarker
        ) return
        this.shape = shape
        this.themeMode = themeMode
        this.showLocationDot = showLocationDot
        this.showSunMarker = showSunMarker
        updateBreatheAnimation()
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!isAod && snapshot?.previewNowMs == null) {
            removeCallbacks(minuteTick)
            postDelayed(minuteTick, TICK_MS)
        }
        updateBreatheAnimation()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(minuteTick)
        stopBreatheAnimation()
        cachedShadowBitmap?.recycle()
        cachedShadowBitmap = null
        cachedShadowMinute = Long.MIN_VALUE
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateBreatheAnimation()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateBreatheAnimation()
    }

    private fun updateBreatheAnimation() {
        val shouldRun = !isAod && showLocationDot && isAttachedToWindow &&
                windowVisibility == VISIBLE && visibility == VISIBLE
        if (shouldRun) {
            val anim = breatheAnimator
            if (anim == null) {
                breatheAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = BREATHE_DURATION_MS
                    repeatCount = ValueAnimator.INFINITE
                    repeatMode = ValueAnimator.REVERSE
                    interpolator = AccelerateDecelerateInterpolator()
                    addUpdateListener {
                        breathePhase = it.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            } else if (!anim.isStarted) {
                anim.start()
            }
        } else {
            stopBreatheAnimation()
        }
    }

    private fun stopBreatheAnimation() {
        breatheAnimator?.cancel()
        breatheAnimator = null
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val shortSide = min(w, h)
        if (shortSide <= 0f) return

        // Uniform glass border around the map with exact concentric corner radii (outerR - inset).
        val inset = shortSide * 0.068f
        innerRect.set(inset, inset, w - inset, h - inset)
        val innerW = innerRect.width()
        val innerH = innerRect.height()
        if (innerW <= 0f || innerH <= 0f) return

        val outerRadius = WhatWidgetCardView.cornerRadius(this, shape)
        val innerRadius = (outerRadius - inset).coerceAtLeast(0f)
        clipPath.reset()
        clipPath.addRoundRect(innerRect, innerRadius, innerRadius, Path.Direction.CW)

        val nowMs = snapshot?.previewNowMs ?: System.currentTimeMillis()
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = nowMs }
        val dayOfYear = utcCal.get(Calendar.DAY_OF_YEAR).toDouble()
        val utcHours = utcCal.get(Calendar.HOUR_OF_DAY) +
                utcCal.get(Calendar.MINUTE) / 60.0 +
                utcCal.get(Calendar.SECOND) / 3600.0

        // Solar declination (radians) and subsolar longitude (degrees in [-180, 180]).
        val declDeg = -23.44 * cos(2.0 * PI * (dayOfYear + 10.0) / 365.24)
        val declRad = Math.toRadians(declDeg)
        val b = 2.0 * PI * (dayOfYear - 81.0) / 365.0
        val eotMin = 9.87 * sin(2.0 * b) - 7.53 * cos(b) - 1.5 * sin(b)
        val rawSunLon = (12.0 - (utcHours + eotMin / 60.0)) * 15.0
        val sunLon = ((rawSunLon + 180.0) % 360.0 + 360.0) % 360.0 - 180.0

        // Resolve user coordinates from ColorOS Weather resident_city (fallback: local timezone longitude).
        val userLat = snapshot?.latitude ?: 40.0
        val userLon = snapshot?.longitude ?: run {
            val offsetHours = TimeZone.getDefault().getOffset(nowMs) / 3_600_000.0
            (offsetHours * 15.0).coerceIn(-180.0, 180.0)
        }

        val userSinAlt = sin(Math.toRadians(userLat)) * sin(declRad) +
                cos(Math.toRadians(userLat)) * cos(declRad) * cos(Math.toRadians(userLon - sunLon))
        val isDark = when (themeMode) {
            SunMapThemeMode.AUTO -> userSinAlt < 0.0
            SunMapThemeMode.LIGHT -> false
            SunMapThemeMode.DARK -> true
        }

        canvas.save()
        canvas.clipPath(clipPath)

        // 1. Ocean backdrop (omitted on AOD for OLED burn-in safety).
        if (!isAod) {
            oceanPaint.shader = LinearGradient(
                innerRect.left, innerRect.top, innerRect.left, innerRect.bottom,
                if (isDark) DARK_OCEAN_TOP else LIGHT_OCEAN_TOP,
                if (isDark) DARK_OCEAN_BOTTOM else LIGHT_OCEAN_BOTTOM,
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(innerRect, oceanPaint)
            oceanPaint.shader = null
        }

        // 2. Smoothly flowing vector continents (closed midpoint quadratic Bezier smoothing).
        landFillPaint.color = when {
            isAod -> 0x33FFFFFF
            isDark -> DARK_LAND_FILL
            else -> LIGHT_LAND_FILL
        }
        landStrokePaint.color = when {
            isAod -> 0x70FFFFFF
            isDark -> DARK_LAND_STROKE
            else -> LIGHT_LAND_STROKE
        }
        landStrokePaint.strokeWidth = (min(innerW, innerH) * 0.0055f).coerceAtLeast(0.8f)

        for (poly in CONTINENTS) {
            buildSmoothClosedPath(poly, innerRect, landPath)
            if (!isAod) canvas.drawPath(landPath, landFillPaint)
            canvas.drawPath(landPath, landStrokePaint)
        }

        // 3. Smooth astronomical twilight & deep night shadow overlay.
        if (!isAod) {
            val minuteBucket = nowMs / 60_000L
            val shadow = getOrBuildShadowBitmap(minuteBucket, isDark, declRad, sunLon)
            canvas.drawBitmap(shadow, null, innerRect, shadowBitmapPaint)
        }

        // 4. Optional subsolar sun marker.
        if (showSunMarker && !isAod) {
            val sx = projectX(sunLon.toFloat(), innerRect)
            val sy = projectY(declDeg.toFloat(), innerRect)
            val sunR = innerH * 0.036f
            val sunGlowR = sunR * 2.6f
            glowPaint.shader = RadialGradient(
                sx, sy, sunGlowR,
                intArrayOf(0xB8FFD44D.toInt(), 0x38FFD44D, Color.TRANSPARENT),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(sx, sy, sunGlowR, glowPaint)
            glowPaint.shader = null

            dotPaint.color = 0xFFFFCC00.toInt()
            canvas.drawCircle(sx, sy, sunR, dotPaint)
        }

        // 5. Small Apple-green user location dot with smooth breathing glow.
        if (showLocationDot) {
            val ux = projectX(userLon.toFloat(), innerRect)
            val uy = projectY(userLat.toFloat(), innerRect)
            val dotGreen = if (isDark) APPLE_GREEN_DARK else APPLE_GREEN_LIGHT
            val outerR = innerH * 0.034f
            val innerR = innerH * 0.023f

            if (!isAod) {
                val glowR = outerR * (1.85f + 1.55f * breathePhase)
                val peakAlpha = 0.28f + 0.50f * breathePhase
                glowPaint.shader = RadialGradient(
                    ux, uy, glowR,
                    intArrayOf(
                        WhatWidgetCardView.dimColor(dotGreen, peakAlpha),
                        WhatWidgetCardView.dimColor(dotGreen, peakAlpha * 0.35f),
                        Color.TRANSPARENT,
                    ),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP,
                )
                canvas.drawCircle(ux, uy, glowR, glowPaint)
                glowPaint.shader = null
            }

            dotPaint.color = if (isAod) 0xB3FFFFFF.toInt() else Color.WHITE
            canvas.drawCircle(ux, uy, outerR, dotPaint)
            dotPaint.color = if (isAod) WhatWidgetCardView.dimColor(dotGreen, 0.72f) else dotGreen
            canvas.drawCircle(ux, uy, innerR, dotPaint)
        }

        canvas.restore()
    }

    private fun buildSmoothClosedPath(poly: FloatArray, rect: RectF, outPath: Path) {
        outPath.reset()
        val count = poly.size / 2
        if (count < 3) return
        val lastX = projectX(poly[(count - 1) * 2], rect)
        val lastY = projectY(poly[(count - 1) * 2 + 1], rect)
        val firstX = projectX(poly[0], rect)
        val firstY = projectY(poly[1], rect)
        outPath.moveTo((lastX + firstX) * 0.5f, (lastY + firstY) * 0.5f)
        for (i in 0 until count) {
            val cx = projectX(poly[i * 2], rect)
            val cy = projectY(poly[i * 2 + 1], rect)
            val next = (i + 1) % count
            val nx = projectX(poly[next * 2], rect)
            val ny = projectY(poly[next * 2 + 1], rect)
            outPath.quadTo(cx, cy, (cx + nx) * 0.5f, (cy + ny) * 0.5f)
        }
        outPath.close()
    }

    private fun getOrBuildShadowBitmap(
        minuteBucket: Long,
        isDark: Boolean,
        declRad: Double,
        sunLon: Double,
    ): Bitmap {
        val existing = cachedShadowBitmap
        if (existing != null && cachedShadowMinute == minuteBucket && cachedShadowDark == isDark) {
            return existing
        }
        val bmp = existing ?: Bitmap.createBitmap(SHADOW_W, SHADOW_H, Bitmap.Config.ARGB_8888).also {
            cachedShadowBitmap = it
        }
        val sinD = sin(declRad)
        val cosD = cos(declRad)
        val maxAlpha = if (isDark) 0.86f else 0.76f
        val r = if (isDark) 1 else 6
        val g = if (isDark) 2 else 11
        val b = if (isDark) 6 else 26

        var idx = 0
        for (gy in 0 until SHADOW_H) {
            val lat = LAT_TOP - (gy + 0.5) / SHADOW_H * LAT_SPAN
            val latRad = Math.toRadians(lat)
            val sinL = sin(latRad)
            val cosL = cos(latRad)
            for (gx in 0 until SHADOW_W) {
                val lon = -180.0 + (gx + 0.5) / SHADOW_W * 360.0
                val sinAlt = (sinL * sinD + cosL * cosD * cos(Math.toRadians(lon - sunLon))).coerceIn(-1.0, 1.0)
                val altDeg = Math.toDegrees(asin(sinAlt))
                val alpha = when {
                    altDeg >= 1.5 -> 0
                    altDeg <= -18.0 -> (maxAlpha * 255f).roundToInt()
                    else -> {
                        val f = ((1.5 - altDeg) / 19.5).toFloat()
                        val smooth = f * f * (3f - 2f * f)
                        (maxAlpha * smooth * 255f).roundToInt().coerceIn(0, 255)
                    }
                }
                shadowPixels[idx++] = Color.argb(alpha, r, g, b)
            }
        }
        bmp.setPixels(shadowPixels, 0, SHADOW_W, 0, 0, SHADOW_W, SHADOW_H)
        cachedShadowMinute = minuteBucket
        cachedShadowDark = isDark
        return bmp
    }

    private fun projectX(lonDeg: Float, rect: RectF): Float =
        rect.left + ((lonDeg + 180f) / 360f) * rect.width()

    private fun projectY(latDeg: Float, rect: RectF): Float =
        rect.top + ((LAT_TOP_F - latDeg) / LAT_SPAN_F) * rect.height()

    private fun adjustRgbAndAlpha(color: Int, darkness: Float, opacity: Float): Int {
        val rgbScale = 1f - darkness.coerceIn(0f, 1f)
        val alpha = (Color.alpha(color) * opacity.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return Color.argb(
            alpha,
            (Color.red(color) * rgbScale).roundToInt().coerceIn(0, 255),
            (Color.green(color) * rgbScale).roundToInt().coerceIn(0, 255),
            (Color.blue(color) * rgbScale).roundToInt().coerceIn(0, 255),
        )
    }

    private companion object {
        const val TICK_MS = 60_000L
        const val BREATHE_DURATION_MS = 1900L
        const val SHADOW_W = 140
        const val SHADOW_H = 70
        const val LAT_TOP = 84.0
        const val LAT_SPAN = 160.0 // 84°N down to 76°S
        const val LAT_TOP_F = 84f
        const val LAT_SPAN_F = 160f

        // Apple Light palette (bright daylight, deep night contrast).
        const val LIGHT_OCEAN_TOP = 0xFFB4D4F7.toInt()
        const val LIGHT_OCEAN_BOTTOM = 0xFFD0E7FC.toInt()
        const val LIGHT_LAND_FILL = 0xFFF8FAFD.toInt()
        const val LIGHT_LAND_STROKE = 0xC09BB6D6.toInt()

        // Apple Dark palette (deep obsidian ocean, crisp cool-slate daylight land, near-black night).
        const val DARK_OCEAN_TOP = 0xFF0C111B.toInt()
        const val DARK_OCEAN_BOTTOM = 0xFF121A28.toInt()
        const val DARK_LAND_FILL = 0xFF4E5D75.toInt()
        const val DARK_LAND_STROKE = 0x996C7E99.toInt()

        // Apple HIG system green.
        const val APPLE_GREEN_LIGHT = 0xFF34C759.toInt()
        const val APPLE_GREEN_DARK = 0xFF30D158.toInt()

        // Simplified equirectangular world continent polygons: interleaved (lon, lat) degrees.
        val CONTINENTS: Array<FloatArray> = arrayOf(
            // North America
            floatArrayOf(
                -168f, 66f, -162f, 70f, -156f, 71f, -141f, 70f, -130f, 70f, -120f, 69f, -110f, 68f,
                -95f, 69f, -88f, 68f, -82f, 65f, -78f, 62f, -64f, 60f, -55f, 52f, -60f, 46f,
                -67f, 45f, -70f, 42f, -75f, 38f, -76f, 35f, -81f, 31f, -80f, 25f, -82f, 25f,
                -83f, 29f, -89f, 30f, -97f, 26f, -97f, 22f, -95f, 19f, -90f, 21f, -87f, 21f,
                -88f, 16f, -83f, 15f, -83f, 10f, -78f, 8f, -80f, 8f, -85f, 10f, -92f, 14f,
                -105f, 20f, -110f, 24f, -114f, 31f, -117f, 32f, -121f, 35f, -124f, 40f, -124f, 48f,
                -130f, 54f, -138f, 59f, -148f, 60f, -154f, 58f, -162f, 55f, -166f, 60f, -165f, 64f,
            ),
            // Canadian Arctic — Victoria & Banks combined western islands
            floatArrayOf(
                -124f, 72f, -118f, 74f, -108f, 74f, -102f, 72f, -103f, 69f, -114f, 69f, -123f, 70f,
            ),
            // Canadian Arctic — Baffin & Foxe Basin combined eastern island mass
            floatArrayOf(
                -86f, 71f, -82f, 74f, -73f, 73f, -64f, 67f, -65f, 63f, -72f, 63f, -78f, 66f, -84f, 69f,
            ),
            // Canadian High Arctic — Ellesmere, Devon & Queen Elizabeth combined northern cap
            floatArrayOf(
                -115f, 76f, -100f, 79f, -84f, 82f, -68f, 82f, -69f, 78f, -78f, 75f, -95f, 75f, -112f, 75f,
            ),
            // Greenland
            floatArrayOf(
                -44f,
                60f,
                -52f,
                65f,
                -55f,
                72f,
                -68f,
                77f,
                -60f,
                82f,
                -35f,
                83f,
                -18f,
                81f,
                -19f,
                74f,
                -24f,
                70f,
                -38f,
                65f
            ),
            // Svalbard & Novaya Zemlya (northern Eurasian Arctic balance)
            floatArrayOf(11f, 77f, 16f, 80f, 26f, 80f, 24f, 77f, 15f, 76f),
            floatArrayOf(53f, 71f, 56f, 75f, 66f, 77f, 68f, 75f, 58f, 71f),
            // Caribbean
            floatArrayOf(-85f, 22f, -80f, 23f, -74f, 20f, -77f, 20f, -83f, 22f),
            // South America
            floatArrayOf(
                -78f, 9f, -72f, 12f, -62f, 10f, -50f, 1f, -35f, -6f, -38f, -13f, -40f, -22f,
                -48f, -26f, -53f, -34f, -58f, -38f, -65f, -43f, -68f, -52f, -69f, -55f, -74f, -52f,
                -73f, -42f, -71f, -30f, -70f, -18f, -76f, -14f, -81f, -5f, -80f, 1f, -78f, 5f,
            ),
            // Great Britain & Ireland
            floatArrayOf(-6f, 50f, -5f, 54f, -6f, 58f, -2f, 58f, 1f, 53f, 1f, 51f),
            // Iceland
            floatArrayOf(-24f, 64f, -22f, 66f, -14f, 66f, -14f, 64f),
            // Eurasia
            floatArrayOf(
                -9f, 37f, -9f, 43f, -2f, 43f, -4f, 48f, 2f, 51f, 8f, 54f, 10f, 57f, 5f, 60f,
                8f, 64f, 16f, 69f, 28f, 71f, 33f, 69f, 41f, 66f, 44f, 68f, 60f, 70f, 72f, 73f,
                90f, 74f, 105f, 77f, 125f, 73f, 145f, 71f, 168f, 69f, 179f, 66f, 170f, 60f, 162f, 60f,
                158f, 52f, 154f, 56f, 142f, 54f, 140f, 46f, 131f, 43f, 129f, 35f, 126f, 38f, 122f, 40f,
                120f, 35f, 122f, 30f, 119f, 24f, 110f, 20f, 108f, 16f, 109f, 11f, 104f, 10f, 100f, 13f,
                103f, 1f, 100f, 6f, 97f, 16f, 92f, 21f, 88f, 22f, 80f, 13f, 77f, 8f, 73f, 19f,
                68f, 24f, 61f, 25f, 56f, 27f, 50f, 30f, 52f, 24f, 59f, 22f, 52f, 15f, 44f, 13f,
                40f, 20f, 35f, 28f, 32f, 31f, 36f, 36f, 27f, 37f, 26f, 41f, 23f, 37f, 19f, 40f,
                14f, 45f, 16f, 40f, 12f, 42f, 8f, 44f, 3f, 42f, -5f, 36f,
            ),
            // Africa
            floatArrayOf(
                -17f, 15f, -16f, 21f, -10f, 30f, -6f, 36f, 3f, 37f, 11f, 37f, 11f, 33f, 20f, 32f,
                25f, 31f, 32f, 31f, 35f, 26f, 40f, 18f, 43f, 12f, 51f, 12f, 49f, 5f, 41f, -2f,
                40f, -11f, 35f, -19f, 33f, -26f, 26f, -34f, 18f, -34f, 15f, -26f, 12f, -17f, 12f, -6f,
                9f, 4f, 2f, 6f, -8f, 5f, -15f, 11f,
            ),
            // Madagascar
            floatArrayOf(49f, -12f, 50f, -16f, 47f, -25f, 44f, -25f, 44f, -18f, 48f, -13f),
            // Japan
            floatArrayOf(
                130f,
                31f,
                132f,
                34f,
                137f,
                35f,
                141f,
                38f,
                145f,
                44f,
                141f,
                45f,
                139f,
                39f,
                135f,
                35f,
                130f,
                33f
            ),
            // Philippines
            floatArrayOf(120f, 18f, 123f, 14f, 126f, 7f, 122f, 7f, 120f, 14f),
            // Sumatra
            floatArrayOf(95f, 5f, 100f, 2f, 105f, -6f, 103f, -6f, 97f, 1f),
            // Java
            floatArrayOf(106f, -6f, 114f, -8f, 114f, -9f, 106f, -7f),
            // Borneo
            floatArrayOf(109f, 2f, 115f, 6f, 119f, 5f, 117f, -3f, 111f, -3f),
            // Papua New Guinea
            floatArrayOf(131f, -2f, 141f, -2f, 150f, -10f, 147f, -10f, 139f, -8f, 133f, -4f),
            // Australia
            floatArrayOf(
                114f, -22f, 122f, -17f, 130f, -12f, 136f, -12f, 136f, -15f, 142f, -11f, 146f, -18f,
                153f, -26f, 151f, -34f, 147f, -38f, 139f, -36f, 131f, -32f, 123f, -34f, 115f, -34f, 113f, -26f,
            ),
            // New Zealand
            floatArrayOf(173f, -35f, 178f, -38f, 175f, -41f, 170f, -46f, 167f, -46f, 172f, -41f, 174f, -37f),
            // Antarctica
            floatArrayOf(
                -180f, -73f, -150f, -75f, -120f, -73f, -90f, -72f, -63f, -64f, -57f, -64f, -55f, -72f,
                -30f, -74f, 0f, -70f, 35f, -69f, 70f, -68f, 110f, -66f, 145f, -67f, 170f, -72f,
                180f, -73f, 180f, -90f, -180f, -90f,
            ),
        )
    }
}

/**
 * Programmatically drawn 2×1 Year / Month / Week / Day progress complication supporting three
 * interchangeable visual styles:
 *  - [YearProgressStyle.DOT_MATRIX]: 13×4 (52-week) or span-adapted circular dot grid.
 *  - [YearProgressStyle.VERTICAL_TICKS]: Dense horizontal row of rounded vertical tick bars.
 *  - [YearProgressStyle.PROGRESS_BAR]: Smooth rounded capsule progress bar.
 */
@SuppressLint("ViewConstructor")
private class YearProgressView(
    context: Context,
    private val isAod: Boolean,
) : View(context) {
    private var shape: CardShape = CardShape.DEFAULT
    private var customForeground: Int? = null
    private var style: YearProgressStyle = YearProgressStyle.DOT_MATRIX
    private var span: ProgressSpan = ProgressSpan.YEAR
    private var titleMode: YearTitleMode = YearTitleMode.AUTO
    private var metricMode: ProgressMetricMode = ProgressMetricMode.PERCENT
    private var subtitleMode: ProgressSubtitleMode = ProgressSubtitleMode.AUTO
    private var fillColorMode: YearFillColorMode = YearFillColorMode.DEFAULT
    private var fillColor: Int? = null
    private var fillGradient: CustomGradient = CustomGradient.DEFAULT_PROGRESS
    private var trackColor: Int? = null
    private var textColor: Int? = null
    private var previewTimeMs: Long? = null

    private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val metricPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val shapePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val barRect = RectF()

    private val minuteTick = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) return
            invalidate()
            postDelayed(this, TICK_MS)
        }
    }

    fun setPreviewTimeMs(epochMs: Long?) {
        if (previewTimeMs == epochMs) return
        previewTimeMs = epochMs
        invalidate()
    }

    fun setStyle(
        shape: CardShape,
        customForeground: Int?,
        style: YearProgressStyle,
        span: ProgressSpan,
        titleMode: YearTitleMode,
        metricMode: ProgressMetricMode,
        subtitleMode: ProgressSubtitleMode,
        fillColorMode: YearFillColorMode,
        fillColor: Int?,
        fillGradient: CustomGradient,
        trackColor: Int?,
        textColor: Int?,
    ) {
        if (this.shape == shape &&
            this.customForeground == customForeground &&
            this.style == style &&
            this.span == span &&
            this.titleMode == titleMode &&
            this.metricMode == metricMode &&
            this.subtitleMode == subtitleMode &&
            this.fillColorMode == fillColorMode &&
            this.fillColor == fillColor &&
            this.fillGradient == fillGradient &&
            this.trackColor == trackColor &&
            this.textColor == textColor
        ) return
        this.shape = shape
        this.customForeground = customForeground
        this.style = style
        this.span = span
        this.titleMode = titleMode
        this.metricMode = metricMode
        this.subtitleMode = subtitleMode
        this.fillColorMode = fillColorMode
        this.fillColor = fillColor
        this.fillGradient = fillGradient
        this.trackColor = trackColor
        this.textColor = textColor
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!isAod && previewTimeMs == null) {
            removeCallbacks(minuteTick)
            postDelayed(minuteTick, TICK_MS)
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(minuteTick)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val data = computeProgressData(previewTimeMs ?: System.currentTimeMillis())
        val baseFg = customForeground ?: Color.WHITE
        val resolvedText = applyAod(textColor ?: baseFg)
        val useFillGradient = !isAod && fillColorMode == YearFillColorMode.CUSTOM_GRADIENT
        val solidFillBase = when (fillColorMode) {
            YearFillColorMode.CUSTOM_SOLID -> fillColor ?: baseFg
            YearFillColorMode.CUSTOM_GRADIENT -> fillGradient.sample(0.5f)
            YearFillColorMode.DEFAULT -> baseFg
        }
        val resolvedFill = applyAod(solidFillBase)
        val resolvedTrack = applyAod(
            trackColor ?: WhatWidgetCardView.dimColor(
                if (fillColorMode == YearFillColorMode.CUSTOM_SOLID) (fillColor ?: baseFg) else baseFg,
                if (isAod) 0.16f else 0.24f,
            ),
        )
        //change padding based on CardShape
        val padX = h * if (shape == CardShape.PILL) 0.24f else 0.16f
        val right = w - padX
        if (right <= padX) return

        val showSubtitle = when (subtitleMode) {
            ProgressSubtitleMode.AUTO -> style == YearProgressStyle.PROGRESS_BAR
            ProgressSubtitleMode.OFF -> false
            ProgressSubtitleMode.ELAPSED,
            ProgressSubtitleMode.REMAINING,
                -> true
        }

        // Header row: title (left) + readout (right).
        titlePaint.textSize = h * 0.175f
        titlePaint.color = resolvedText
        val titleFm = titlePaint.fontMetrics
        val headerTop = h * if (showSubtitle) 0.13f else 0.15f
        val titleBaseline = headerTop - titleFm.ascent
        canvas.drawText(data.title, padX, titleBaseline, titlePaint)

        metricPaint.textSize = h * 0.170f
        metricPaint.color = if (style == YearProgressStyle.VERTICAL_TICKS) {
            WhatWidgetCardView.dimColor(resolvedText, 0.78f)
        } else {
            WhatWidgetCardView.dimColor(resolvedText, 0.90f)
        }
        canvas.drawText(data.metricText, right, titleBaseline, metricPaint)

        // Optional interchangeable subtitle counter (works on all 3 styles).
        if (showSubtitle && data.subtitleText.isNotEmpty()) {
            subtitlePaint.textSize = h * 0.120f
            subtitlePaint.color = WhatWidgetCardView.dimColor(resolvedText, 0.68f)
            val subFm = subtitlePaint.fontMetrics
            val subBaseline = titleBaseline + titleFm.descent + h * 0.03f - subFm.ascent
            canvas.drawText(data.subtitleText, padX, subBaseline, subtitlePaint)
        }

        when (style) {
            YearProgressStyle.DOT_MATRIX -> drawDotMatrix(
                canvas = canvas,
                left = padX,
                right = right,
                top = h * if (showSubtitle) 0.54f else 0.46f,
                bottom = h * 0.85f,
                fraction = data.fraction,
                fill = resolvedFill,
                track = resolvedTrack,
                gradient = if (useFillGradient) fillGradient else null,
            )

            YearProgressStyle.VERTICAL_TICKS -> drawVerticalTicks(
                canvas = canvas,
                left = padX,
                right = right,
                top = h * if (showSubtitle) 0.56f else 0.49f,
                bottom = h * 0.85f,
                fraction = data.fraction,
                fill = resolvedFill,
                track = resolvedTrack,
                gradient = if (useFillGradient) fillGradient else null,
            )

            YearProgressStyle.PROGRESS_BAR -> drawProgressBar(
                canvas = canvas,
                left = padX,
                right = right,
                centerY = h * if (showSubtitle) 0.75f else 0.67f,
                barHeight = h * 0.165f,
                fraction = data.fraction,
                fill = resolvedFill,
                track = resolvedTrack,
                gradient = if (useFillGradient) fillGradient else null,
            )
        }
    }

    private fun drawDotMatrix(
        canvas: Canvas,
        left: Float,
        right: Float,
        top: Float,
        bottom: Float,
        fraction: Float,
        fill: Int,
        track: Int,
        gradient: CustomGradient?,
    ) {
        val (cols, rows) = when (span) {
            ProgressSpan.YEAR -> 13 to 4   // 52 weeks
            ProgressSpan.MONTH -> 10 to 3  // 30 days
            ProgressSpan.WEEK -> 7 to 1    // 7 days
            ProgressSpan.DAY -> 12 to 2    // 24 hours
        }
        val total = cols * rows
        val lit = (fraction * total).roundToInt().coerceIn(0, total)
        val availW = right - left
        val availH = (bottom - top).coerceAtLeast(1f)
        val stepX = if (cols > 1) availW / (cols - 1) else 0f
        val stepY = if (rows > 1) availH / (rows - 1) else 0f
        val dotR = when (rows) {
            1 -> min(stepX * 0.28f, availH * 0.34f)
            2 -> min(stepX * 0.30f, stepY * 0.32f)
            else -> min(stepX * 0.31f, stepY * 0.34f)
        }.coerceAtLeast(1.5f)

        val startX = left + dotR
        val endX = right - dotR
        val effStepX = if (cols > 1) (endX - startX) / (cols - 1) else 0f
        val startY = if (rows == 1) (top + bottom) * 0.5f else top + dotR
        val endY = if (rows == 1) startY else bottom - dotR
        val effStepY = if (rows > 1) (endY - startY) / (rows - 1) else 0f

        shapePaint.shader = null
        var idx = 0
        for (r in 0 until rows) {
            val cy = startY + r * effStepY
            for (c in 0 until cols) {
                val cx = if (cols == 1) (left + right) * 0.5f else startX + c * effStepX
                shapePaint.color = if (idx < lit) {
                    if (gradient != null) {
                        val xFrac = if (cols <= 1) 0.5f else c.toFloat() / (cols - 1).toFloat()
                        gradient.sample(xFrac)
                    } else {
                        fill
                    }
                } else {
                    track
                }
                canvas.drawCircle(cx, cy, dotR, shapePaint)
                idx++
            }
        }
    }

    private fun drawVerticalTicks(
        canvas: Canvas,
        left: Float,
        right: Float,
        top: Float,
        bottom: Float,
        fraction: Float,
        fill: Int,
        track: Int,
        gradient: CustomGradient?,
    ) {
        val count = when (span) {
            ProgressSpan.YEAR -> 52
            ProgressSpan.MONTH -> 31
            ProgressSpan.WEEK -> 28
            ProgressSpan.DAY -> 48
        }
        val lit = (fraction * count).roundToInt().coerceIn(0, count)
        val availW = right - left
        val barW = (availW / count * 0.44f).coerceAtLeast(1.5f)
        val radius = barW * 0.5f
        val startX = left + radius
        val endX = right - radius
        val step = if (count > 1) (endX - startX) / (count - 1) else 0f

        shapePaint.shader = null
        for (i in 0 until count) {
            val cx = startX + i * step
            shapePaint.color = if (i < lit) {
                if (gradient != null) {
                    val xFrac = if (count <= 1) 0.5f else i.toFloat() / (count - 1).toFloat()
                    gradient.sample(xFrac)
                } else {
                    fill
                }
            } else {
                track
            }
            barRect.set(cx - radius, top, cx + radius, bottom)
            canvas.drawRoundRect(barRect, radius, radius, shapePaint)
        }
    }

    private fun drawProgressBar(
        canvas: Canvas,
        left: Float,
        right: Float,
        centerY: Float,
        barHeight: Float,
        fraction: Float,
        fill: Int,
        track: Int,
        gradient: CustomGradient?,
    ) {
        val top = centerY - barHeight * 0.5f
        val bottom = centerY + barHeight * 0.5f
        val radius = barHeight * 0.5f

        shapePaint.shader = null
        shapePaint.color = track
        barRect.set(left, top, right, bottom)
        canvas.drawRoundRect(barRect, radius, radius, shapePaint)

        val totalW = right - left
        val fillW = (totalW * fraction).coerceIn(if (fraction > 0f) barHeight else 0f, totalW)
        if (fillW > 0f) {
            if (gradient != null) {
                val (colors, positions) = gradient.toLinearColorsAndPositions()
                shapePaint.shader = LinearGradient(
                    left, top, right, top,
                    colors, positions, Shader.TileMode.CLAMP,
                )
                shapePaint.color = Color.WHITE
            } else {
                shapePaint.shader = null
                shapePaint.color = fill
            }
            barRect.set(left, top, left + fillW, bottom)
            canvas.drawRoundRect(barRect, radius, radius, shapePaint)
            shapePaint.shader = null
        }
    }

    private fun applyAod(color: Int): Int =
        if (isAod) WhatWidgetCardView.dimColor(color, 0.72f) else color

    private data class ProgressData(
        val title: String,
        val metricText: String,
        val subtitleText: String,
        val fraction: Float,
    )

    private fun computeProgressData(nowMs: Long): ProgressData {
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val hourFrac = (cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)) / 1440f

        val elapsedUnits: Int
        val totalUnits: Int
        val remainingUnits: Int
        val unitShort: String
        val unitPlural: String
        val fraction: Float

        when (span) {
            ProgressSpan.YEAR -> {
                val day = cal.get(Calendar.DAY_OF_YEAR)
                val total = cal.getActualMaximum(Calendar.DAY_OF_YEAR).coerceAtLeast(365)
                elapsedUnits = day
                totalUnits = total
                remainingUnits = (total - day).coerceAtLeast(0)
                unitShort = "d"
                unitPlural = "days"
                fraction = ((day - 1 + hourFrac) / total.toFloat()).coerceIn(0f, 1f)
            }

            ProgressSpan.MONTH -> {
                val day = cal.get(Calendar.DAY_OF_MONTH)
                val total = cal.getActualMaximum(Calendar.DAY_OF_MONTH).coerceAtLeast(28)
                elapsedUnits = day
                totalUnits = total
                remainingUnits = (total - day).coerceAtLeast(0)
                unitShort = "d"
                unitPlural = "days"
                fraction = ((day - 1 + hourFrac) / total.toFloat()).coerceIn(0f, 1f)
            }

            ProgressSpan.WEEK -> {
                val dow = cal.get(Calendar.DAY_OF_WEEK) // 1..7
                val first = cal.firstDayOfWeek
                val dayIdx = ((dow - first + 7) % 7) + 1
                elapsedUnits = dayIdx
                totalUnits = 7
                remainingUnits = (7 - dayIdx).coerceAtLeast(0)
                unitShort = "d"
                unitPlural = "days"
                fraction = ((dayIdx - 1 + hourFrac) / 7f).coerceIn(0f, 1f)
            }

            ProgressSpan.DAY -> {
                val hour = cal.get(Calendar.HOUR_OF_DAY)
                elapsedUnits = hour
                totalUnits = 24
                remainingUnits = (24 - hour).coerceAtLeast(0)
                unitShort = "h"
                unitPlural = "hours"
                fraction = hourFrac.coerceIn(0f, 1f)
            }
        }

        val resolvedTitleMode = if (titleMode == YearTitleMode.AUTO) {
            if (style == YearProgressStyle.VERTICAL_TICKS) YearTitleMode.THIS_PERIOD else YearTitleMode.SHORT
        } else {
            titleMode
        }
        val title = when (resolvedTitleMode) {
            YearTitleMode.AUTO,
            YearTitleMode.SHORT,
                -> span.label

            YearTitleMode.THIS_PERIOD -> when (span) {
                ProgressSpan.YEAR -> "This year"
                ProgressSpan.MONTH -> "This month"
                ProgressSpan.WEEK -> "This week"
                ProgressSpan.DAY -> "Today"
            }

            YearTitleMode.SPECIFIC -> when (span) {
                ProgressSpan.YEAR -> cal.get(Calendar.YEAR).toString()
                ProgressSpan.MONTH -> cal.getDisplayName(Calendar.MONTH, Calendar.LONG, Locale.getDefault()) ?: "Month"
                ProgressSpan.WEEK -> "Week ${cal.get(Calendar.WEEK_OF_YEAR)}"
                ProgressSpan.DAY -> cal.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.LONG, Locale.getDefault())
                    ?: "Today"
            }
        }

        val pct = fraction * 100f
        val metricText = when (metricMode) {
            ProgressMetricMode.PERCENT -> "${pct.roundToInt()}%"
            ProgressMetricMode.DECIMAL -> String.format(Locale.US, "%.1f%%", pct)
            ProgressMetricMode.REMAINING -> "${remainingUnits}${unitShort} left"
        }

        val subtitleText = when (subtitleMode) {
            ProgressSubtitleMode.OFF -> ""
            ProgressSubtitleMode.AUTO,
            ProgressSubtitleMode.ELAPSED,
                -> "$elapsedUnits/$totalUnits $unitPlural"

            ProgressSubtitleMode.REMAINING -> "$remainingUnits $unitPlural left"
        }

        return ProgressData(title, metricText, subtitleText, fraction)
    }

    private fun adjustRgbAndAlpha(color: Int, darkness: Float, opacity: Float): Int {
        val rgbScale = 1f - darkness.coerceIn(0f, 1f)
        val alpha = (Color.alpha(color) * opacity.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return Color.argb(
            alpha,
            (Color.red(color) * rgbScale).roundToInt().coerceIn(0, 255),
            (Color.green(color) * rgbScale).roundToInt().coerceIn(0, 255),
            (Color.blue(color) * rgbScale).roundToInt().coerceIn(0, 255),
        )
    }

    private companion object {
        const val TICK_MS = 60_000L
    }
}

/**
 * Programmatically drawn 1×1 System Info open-gauge complications ([WidgetKind.CPU],
 * [WidgetKind.RAM], and [WidgetKind.STORAGE]).
 *
 * Matches [TemperatureGaugeView]'s 270° open arc (`135°..405°`), green-to-red load gradient,
 * overhanging indicator dot, centered percentage readout, and 6-o'clock hardware glyph.
 */
private class SystemGaugeView(
    context: Context,
    private val kind: WidgetKind,
    private val isAod: Boolean,
    private val onPercentChanged: (Int?) -> Unit,
) : View(context) {
    private var livePercent: Int? = null
    private var previewPercent: Int? = null
    private var unsubscribe: (() -> Unit)? = null

    private var customForeground: Int? = null
    private var showPercent: Boolean = true
    private var colorMode: SystemGaugeColorMode = SystemGaugeColorMode.LOAD_GRADIENT
    private var customBarColor: Int = WhatWidgetSettings.DEFAULT_SYSTEM_GAUGE_GREEN
    private var customGradient: CustomGradient = CustomGradient.DEFAULT_LOAD

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val gaugePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val iconFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val iconStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val arcRect = RectF()
    private val iconRect = RectF()
    private val iconPath = Path()
    private val notchPath = Path()
    private val gradientMatrix = Matrix()

    fun setPreviewPercent(percent: Int?) {
        val clamped = percent?.coerceIn(0, 100)
        if (previewPercent == clamped) return
        previewPercent = clamped
        syncSubscription()
        notifyAndInvalidate()
    }

    fun setStyle(
        customForeground: Int?,
        showPercent: Boolean,
        colorMode: SystemGaugeColorMode,
        customBarColor: Int,
        customGradient: CustomGradient,
    ) {
        if (this.customForeground == customForeground &&
            this.showPercent == showPercent &&
            this.colorMode == colorMode &&
            this.customBarColor == customBarColor &&
            this.customGradient == customGradient
        ) return
        this.customForeground = customForeground
        this.showPercent = showPercent
        this.colorMode = colorMode
        this.customBarColor = customBarColor
        this.customGradient = customGradient
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (isAod && previewPercent == null) {
            SystemInfoMonitor.sampleOnce(context) { snapshot ->
                livePercent = snapshot.percentFor(kind)
                notifyAndInvalidate()
            }
        } else {
            syncSubscription()
        }
    }

    override fun onDetachedFromWindow() {
        stopObserving()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        syncSubscription(isVisible)
    }

    private fun syncSubscription(currentlyVisible: Boolean = isShown) {
        val shouldObserve = !isAod && previewPercent == null && isAttachedToWindow && currentlyVisible
        if (shouldObserve) {
            if (unsubscribe == null) {
                unsubscribe = SystemInfoMonitor.observe(context) { snapshot ->
                    val next = snapshot.percentFor(kind)
                    if (livePercent != next) {
                        livePercent = next
                        notifyAndInvalidate()
                    }
                }
            }
        } else {
            stopObserving()
        }
    }

    private fun stopObserving() {
        unsubscribe?.invoke()
        unsubscribe = null
    }

    private fun notifyAndInvalidate() {
        onPercentChanged(previewPercent ?: livePercent)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val side = min(w, h)
        if (side <= 0f) return

        val cx = w * 0.5f
        val cy = h * 0.5f
        val strokeW = side * 0.088f
        val pad = side * 0.125f + strokeW * 0.5f
        val radius = (side * 0.5f) - pad
        arcRect.set(cx - radius, cy - radius, cx + radius, cy + radius)

        val baseFg = customForeground ?: Color.WHITE
        val fgColor = if (isAod) WhatWidgetCardView.dimColor(baseFg, 0.78f) else baseFg

        // Subtle background track along the 270° open arc (135° -> 405°, gap at 6 o'clock).
        trackPaint.strokeWidth = strokeW
        trackPaint.color = WhatWidgetCardView.dimColor(fgColor, if (isAod) 0.16f else 0.22f)
        canvas.drawArc(arcRect, START_ANGLE, SWEEP_ANGLE, false, trackPaint)

        val pct = previewPercent ?: livePercent
        val fraction = ((pct ?: 0).coerceIn(0, 100)) / 100f

        // Active gauge bar.
        gaugePaint.strokeWidth = strokeW
        when {
            isAod -> {
                gaugePaint.shader = null
                gaugePaint.color = WhatWidgetCardView.dimColor(fgColor, 0.45f)
                canvas.drawArc(arcRect, START_ANGLE, SWEEP_ANGLE, false, gaugePaint)
            }

            colorMode == SystemGaugeColorMode.LOAD_GRADIENT -> {
                // Place the SweepGradient 0°/360° seam at 90° (center of the empty bottom gap)
                // so 135° (0%) gets pure green and 405° (100%) gets pure red with zero cap bleed.
                val shader = SweepGradient(cx, cy, LOAD_GRADIENT_COLORS, LOAD_GRADIENT_POSITIONS)
                gradientMatrix.reset()
                gradientMatrix.setRotate(GAP_CENTER_ANGLE, cx, cy)
                shader.setLocalMatrix(gradientMatrix)
                gaugePaint.color = Color.WHITE
                gaugePaint.shader = shader
                canvas.drawArc(arcRect, START_ANGLE, SWEEP_ANGLE, false, gaugePaint)
            }

            colorMode == SystemGaugeColorMode.CUSTOM_GRADIENT -> {
                val (colors, positions) = customGradient.toOpenArcSweepColorsAndPositions()
                val shader = SweepGradient(cx, cy, colors, positions)
                gradientMatrix.reset()
                gradientMatrix.setRotate(GAP_CENTER_ANGLE, cx, cy)
                shader.setLocalMatrix(gradientMatrix)
                gaugePaint.color = Color.WHITE
                gaugePaint.shader = shader
                canvas.drawArc(arcRect, START_ANGLE, SWEEP_ANGLE, false, gaugePaint)
            }

            else -> {
                gaugePaint.shader = null
                gaugePaint.color = if (colorMode == SystemGaugeColorMode.CUSTOM) customBarColor else fgColor
                if (pct != null && fraction > 0.005f) {
                    canvas.drawArc(arcRect, START_ANGLE, SWEEP_ANGLE * fraction, false, gaugePaint)
                }
            }
        }

        // Overhanging indicator dot riding along the 270° arc (matching TemperatureGaugeView).
        if (pct != null) {
            val angleRad = Math.toRadians((START_ANGLE + SWEEP_ANGLE * fraction).toDouble())
            val dotX = cx + (radius * cos(angleRad)).toFloat()
            val dotY = cy + (radius * sin(angleRad)).toFloat()
            dotPaint.color = fgColor
            canvas.drawCircle(dotX, dotY, strokeW * 0.64f, dotPaint)
        }

        // Centered usage percentage label.
        val suffix = if (showPercent) "%" else ""
        val label = if (pct != null) "$pct$suffix" else "--$suffix"
        val sizeFactor = when {
            label.length >= 4 -> 0.215f
            label.length == 3 -> 0.25f
            else -> 0.29f
        }
        valuePaint.color = fgColor
        valuePaint.textSize = side * sizeFactor
        val maxTextWidth = (radius - strokeW * 0.72f) * 1.88f
        val measuredWidth = valuePaint.measureText(label)
        if (measuredWidth > maxTextWidth && measuredWidth > 0f) {
            valuePaint.textSize *= (maxTextWidth / measuredWidth)
        }
        val fm = valuePaint.fontMetrics
        val textBaseline = cy - side * 0.015f - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(label, cx, textBaseline, valuePaint)

        // Bottom 6-o'clock gap hardware icon.
        val iconSize = side * 0.24f
        val iconCy = cy + radius * 0.84f
        when (kind) {
            WidgetKind.CPU -> drawCpuChipIcon(canvas, cx, iconCy, iconSize, fgColor)
            WidgetKind.RAM -> drawRamStickIcon(canvas, cx, iconCy, iconSize, fgColor)
            WidgetKind.STORAGE -> drawHardDriveIcon(canvas, cx, iconCy, iconSize, fgColor)
            else -> Unit
        }
    }

    private fun drawCpuChipIcon(canvas: Canvas, cx: Float, cy: Float, size: Float, color: Int) {
        iconFillPaint.color = color
        iconStrokePaint.color = color

        // Outer IC package square.
        val bodyHalf = size * 0.30f
        val bodyCorner = size * 0.085f
        iconStrokePaint.strokeWidth = size * 0.092f
        iconRect.set(cx - bodyHalf, cy - bodyHalf, cx + bodyHalf, cy + bodyHalf)
        canvas.drawRoundRect(iconRect, bodyCorner, bodyCorner, iconStrokePaint)

        // Inner silicon die square.
        val dieHalf = size * 0.135f
        val dieCorner = size * 0.035f
        iconRect.set(cx - dieHalf, cy - dieHalf, cx + dieHalf, cy + dieHalf)
        canvas.drawRoundRect(iconRect, dieCorner, dieCorner, iconFillPaint)

        // 3 pins along each of the 4 edges.
        iconStrokePaint.strokeWidth = size * 0.082f
        val pinInner = bodyHalf + size * 0.02f
        val pinOuter = size * 0.47f
        for (offset in CHIP_PIN_OFFSETS) {
            val d = size * offset
            // Top & bottom pins
            canvas.drawLine(cx + d, cy - pinInner, cx + d, cy - pinOuter, iconStrokePaint)
            canvas.drawLine(cx + d, cy + pinInner, cx + d, cy + pinOuter, iconStrokePaint)
            // Left & right pins
            canvas.drawLine(cx - pinInner, cy + d, cx - pinOuter, cy + d, iconStrokePaint)
            canvas.drawLine(cx + pinInner, cy + d, cx + pinOuter, cy + d, iconStrokePaint)
        }
    }

    private fun drawRamStickIcon(canvas: Canvas, cx: Float, cy: Float, size: Float, color: Int) {
        iconFillPaint.color = color
        iconStrokePaint.color = color

        // Horizontal DIMM PCB outline with subtle side keyway notches.
        val halfW = size * 0.50f
        val top = cy - size * 0.25f
        val bottom = cy + size * 0.17f
        val corner = size * 0.065f
        val notchY = (top + bottom) * 0.5f
        val notchR = size * 0.065f

        iconPath.reset()
        iconRect.set(cx - halfW, top, cx + halfW, bottom)
        iconPath.addRoundRect(iconRect, corner, corner, Path.Direction.CW)
        notchPath.reset()
        notchPath.addCircle(cx - halfW, notchY, notchR, Path.Direction.CW)
        notchPath.addCircle(cx + halfW, notchY, notchR, Path.Direction.CW)
        iconPath.op(notchPath, Path.Op.DIFFERENCE)

        iconStrokePaint.strokeWidth = size * 0.085f
        canvas.drawPath(iconPath, iconStrokePaint)

        // 3 memory IC chips across the PCB.
        val chipHalfW = size * 0.072f
        val chipTop = top + size * 0.115f
        val chipBot = bottom - size * 0.115f
        val chipCorner = size * 0.022f
        for (offset in RAM_CHIP_OFFSETS) {
            val chipCx = cx + size * offset
            iconRect.set(chipCx - chipHalfW, chipTop, chipCx + chipHalfW, chipBot)
            canvas.drawRoundRect(iconRect, chipCorner, chipCorner, iconFillPaint)
        }

        // Bottom edge contact pin ticks.
        iconStrokePaint.strokeWidth = size * 0.08f
        val pinTop = bottom + size * 0.02f
        val pinBot = cy + size * 0.33f
        for (offset in RAM_PIN_OFFSETS) {
            val x = cx + size * offset
            canvas.drawLine(x, pinTop, x, pinBot, iconStrokePaint)
        }
    }

    private fun drawHardDriveIcon(canvas: Canvas, cx: Float, cy: Float, size: Float, color: Int) {
        iconFillPaint.color = color
        iconStrokePaint.color = color

        // Upright rounded hard drive casing.
        val halfW = size * 0.37f
        val halfH = size * 0.45f
        val corner = size * 0.105f
        iconStrokePaint.strokeWidth = size * 0.09f
        iconRect.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
        canvas.drawRoundRect(iconRect, corner, corner, iconStrokePaint)

        // Upper magnetic platter ring + central spindle dot.
        val platterCy = cy - size * 0.085f
        val platterR = size * 0.195f
        iconStrokePaint.strokeWidth = size * 0.078f
        canvas.drawCircle(cx, platterCy, platterR, iconStrokePaint)
        canvas.drawCircle(cx, platterCy, size * 0.05f, iconFillPaint)

        // Bottom-left actuator head sweep line.
        iconStrokePaint.strokeWidth = size * 0.078f
        canvas.drawLine(
            cx - size * 0.21f,
            cy + size * 0.15f,
            cx - size * 0.08f,
            platterCy + size * 0.08f,
            iconStrokePaint,
        )

        // Bottom front bay slot & status LED dot.
        val bayY = cy + size * 0.285f
        iconStrokePaint.strokeWidth = size * 0.082f
        canvas.drawLine(cx - size * 0.21f, bayY, cx + size * 0.05f, bayY, iconStrokePaint)
        canvas.drawCircle(cx + size * 0.20f, bayY, size * 0.048f, iconFillPaint)
    }

    private fun adjustRgbAndAlpha(color: Int, darkness: Float, opacity: Float): Int {
        val rgbScale = 1f - darkness.coerceIn(0f, 1f)
        val alpha = (Color.alpha(color) * opacity.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return Color.argb(
            alpha,
            (Color.red(color) * rgbScale).roundToInt().coerceIn(0, 255),
            (Color.green(color) * rgbScale).roundToInt().coerceIn(0, 255),
            (Color.blue(color) * rgbScale).roundToInt().coerceIn(0, 255),
        )
    }

    private companion object {
        const val GAP_CENTER_ANGLE = 90f
        const val START_ANGLE = 135f
        const val SWEEP_ANGLE = 270f

        val LOAD_GRADIENT_POSITIONS = floatArrayOf(0f, 0.125f, 0.3125f, 0.50f, 0.6875f, 0.875f, 1f)
        val LOAD_GRADIENT_COLORS = intArrayOf(
            0xFF34C759.toInt(), // 0% seam guard (green)
            0xFF34C759.toInt(), // 0% start cap at 135° (green)
            0xFFA3E635.toInt(), // 25% (lime-green)
            0xFFFACC15.toInt(), // 50% top center (golden yellow)
            0xFFFB923C.toInt(), // 75% (warm orange)
            0xFFEF4444.toInt(), // 100% end cap at 405° (red)
            0xFFEF4444.toInt(), // 100% seam guard (red)
        )

        val CHIP_PIN_OFFSETS = floatArrayOf(-0.165f, 0f, 0.165f)
        val RAM_CHIP_OFFSETS = floatArrayOf(-0.24f, 0f, 0.24f)
        val RAM_PIN_OFFSETS = floatArrayOf(-0.28f, -0.095f, 0.095f, 0.28f)
    }
}

/**
 * Programmatically drawn 2×1 Battery Time Remaining complication ([WidgetKind.BATTERY_TIME]).
 *
 * Displays the phone's OS-calculated remaining battery duration (or estimated time until full
 * with a lightning icon while charging), live battery percentage, and a capsule level bar.
 */
private class BatteryTimeView(
    context: Context,
    private val isAod: Boolean,
    private val onDescriptionChanged: (String) -> Unit,
) : View(context) {
    private var liveSnapshot: BatterySnapshot? = null
    private var previewSnapshot: BatterySnapshot? = null
    private var unsubscribe: (() -> Unit)? = null

    private var shape: CardShape = CardShape.DEFAULT
    private var customForeground: Int? = null
    private var timeFormat: BatteryTimeFormat = BatteryTimeFormat.HOURS_MINUTES
    private var showSubtitle: Boolean = true
    private var barColorMode: BatteryBarColorMode = BatteryBarColorMode.BATTERY_LEVEL
    private var barCustomColor: Int = WhatWidgetSettings.DEFAULT_SYSTEM_GAUGE_GREEN
    private var customGradient: CustomGradient = CustomGradient.DEFAULT_BATTERY
    private var showHeadphones: Boolean = true
    private var dualStyle: BatteryDualStyle = BatteryDualStyle.DUAL_GAUGES

    private val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val percentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.RIGHT
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val gaugeValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }
    private val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.LEFT
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val trackArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val activeArcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val rect = RectF()
    private val boltPath = Path()
    private val iconPath = Path()
    private val gradientMatrix = Matrix()

    fun setPreviewBattery(snapshot: BatterySnapshot?) {
        if (previewSnapshot == snapshot) return
        previewSnapshot = snapshot
        syncSubscription()
        notifyAndInvalidate()
    }

    fun setStyle(
        shape: CardShape,
        customForeground: Int?,
        timeFormat: BatteryTimeFormat,
        showSubtitle: Boolean,
        barColorMode: BatteryBarColorMode,
        barCustomColor: Int,
        customGradient: CustomGradient,
        showHeadphones: Boolean,
        dualStyle: BatteryDualStyle,
    ) {
        if (this.shape == shape &&
            this.customForeground == customForeground &&
            this.timeFormat == timeFormat &&
            this.showSubtitle == showSubtitle &&
            this.barColorMode == barColorMode &&
            this.barCustomColor == barCustomColor &&
            this.customGradient == customGradient &&
            this.showHeadphones == showHeadphones &&
            this.dualStyle == dualStyle
        ) return
        this.shape = shape
        this.customForeground = customForeground
        this.timeFormat = timeFormat
        this.showSubtitle = showSubtitle
        this.barColorMode = barColorMode
        this.barCustomColor = barCustomColor
        this.customGradient = customGradient
        this.showHeadphones = showHeadphones
        this.dualStyle = dualStyle
        notifyAndInvalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (isAod && previewSnapshot == null) {
            BatteryTimeMonitor.sampleOnce(context) { snapshot ->
                liveSnapshot = snapshot
                notifyAndInvalidate()
            }
        } else {
            syncSubscription()
        }
    }

    override fun onDetachedFromWindow() {
        stopObserving()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        syncSubscription(isVisible)
    }

    private fun syncSubscription(currentlyVisible: Boolean = isShown) {
        val shouldObserve = !isAod && previewSnapshot == null && isAttachedToWindow && currentlyVisible
        if (shouldObserve) {
            if (unsubscribe == null) {
                unsubscribe = BatteryTimeMonitor.observe(context) { snapshot ->
                    if (liveSnapshot != snapshot) {
                        liveSnapshot = snapshot
                        notifyAndInvalidate()
                    }
                }
            }
        } else {
            stopObserving()
        }
    }

    private fun stopObserving() {
        unsubscribe?.invoke()
        unsubscribe = null
    }

    private fun notifyAndInvalidate() {
        val snap = previewSnapshot ?: liveSnapshot
        val desc = if (snap == null) {
            "Battery Time"
        } else {
            val audio = if (showHeadphones) snap.audioDevice else null
            if (audio != null) {
                "Phone ${snap.levelPercent}%, ${audio.name} ${audio.levelPercent}%"
            } else {
                val timePart = buildPrimaryText(snap)
                val subPart = buildSubtitleText(snap)
                "Battery ${snap.levelPercent}%, $timePart, $subPart"
            }
        }
        onDescriptionChanged(desc)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val snap = previewSnapshot ?: liveSnapshot
        val baseFg = customForeground ?: Color.WHITE
        val fgColor = if (isAod) WhatWidgetCardView.dimColor(baseFg, 0.78f) else baseFg

        val audio = if (showHeadphones) snap?.audioDevice else null
        if (snap != null && audio != null) {
            when (dualStyle) {
                BatteryDualStyle.DUAL_GAUGES -> drawDualGauges(canvas, w, h, snap, audio, fgColor)
                BatteryDualStyle.INLINE_BARS -> drawInlineBars(canvas, w, h, snap, audio, fgColor)
            }
            return
        }

        val padX = h * if (shape == CardShape.PILL) 0.24f else 0.16f
        val right = w - padX
        if (right <= padX) return

        val barColor = resolveBarColor(snap, fgColor)
        val trackColor = WhatWidgetCardView.dimColor(fgColor, if (isAod) 0.16f else 0.24f)

        val subText = if (showSubtitle) buildSubtitleText(snap) else ""
        val hasSubtitle = subText.isNotEmpty()

        // Header row: [Battery/Lightning Icon] + Hero Time Remaining (left) | Battery % (right).
        val headerTop = h * if (hasSubtitle) 0.13f else 0.18f
        timePaint.color = fgColor
        timePaint.textSize = h * 0.215f
        val heroFm = timePaint.fontMetrics
        val textBaseline = headerTop - heroFm.ascent
        val rowCenterY = textBaseline + (heroFm.ascent + heroFm.descent) * 0.5f

        val percentText = if (snap != null) "${snap.levelPercent}%" else "--%"
        percentPaint.color = WhatWidgetCardView.dimColor(fgColor, 0.90f)
        percentPaint.textSize = h * 0.185f
        val percentWidth = percentPaint.measureText(percentText)
        canvas.drawText(percentText, right, textBaseline, percentPaint)

        // Leading status glyph (charging lightning bolt vs. horizontal battery icon).
        val timeStartX: Float
        if (snap?.isCharging == true) {
            val boltW = h * 0.135f
            val boltH = h * 0.21f
            val boltColor = if (!isAod && barColorMode != BatteryBarColorMode.FOLLOW_TEXT) barColor else fgColor
            drawLightningBolt(canvas, padX + boltW * 0.5f, rowCenterY, boltW, boltH, boltColor)
            timeStartX = padX + boltW + h * 0.055f
        } else {
            val battW = h * 0.235f
            val battH = h * 0.138f
            val nubW = h * 0.026f
            drawBatteryGlyph(
                canvas = canvas,
                left = padX,
                centerY = rowCenterY,
                bodyW = battW,
                bodyH = battH,
                nubW = nubW,
                levelFraction = (snap?.levelPercent ?: 0) / 100f,
                outlineColor = fgColor,
                fillColor = barColor,
            )
            timeStartX = padX + battW + nubW + h * 0.06f
        }

        val primaryText = buildPrimaryText(snap)
        val maxPrimaryWidth = (right - timeStartX - percentWidth - h * 0.075f).coerceAtLeast(h * 0.35f)
        val measuredPrimary = timePaint.measureText(primaryText)
        if (measuredPrimary > maxPrimaryWidth && measuredPrimary > 0f) {
            timePaint.textSize *= (maxPrimaryWidth / measuredPrimary)
        }
        canvas.drawText(primaryText, timeStartX, textBaseline, timePaint)

        // Optional status subtitle row ("Remaining" / "Until full" / "Fully charged").
        if (hasSubtitle) {
            subtitlePaint.color = WhatWidgetCardView.dimColor(fgColor, 0.70f)
            subtitlePaint.textSize = h * 0.125f
            val maxSubW = right - padX
            val measuredSub = subtitlePaint.measureText(subText)
            if (measuredSub > maxSubW && measuredSub > 0f) {
                subtitlePaint.textSize *= (maxSubW / measuredSub)
            }
            val subFm = subtitlePaint.fontMetrics
            val subBaseline = textBaseline + heroFm.descent + h * 0.03f - subFm.ascent
            canvas.drawText(subText, padX, subBaseline, subtitlePaint)
        }

        // Bottom capsule battery level bar.
        val barCenterY = h * if (hasSubtitle) 0.76f else 0.69f
        val barHeight = h * 0.165f
        val barRadius = barHeight * 0.5f
        val barTop = barCenterY - barRadius
        val barBottom = barCenterY + barRadius

        fillPaint.shader = null
        fillPaint.color = trackColor
        rect.set(padX, barTop, right, barBottom)
        canvas.drawRoundRect(rect, barRadius, barRadius, fillPaint)

        val levelFraction = ((snap?.levelPercent ?: 0).coerceIn(0, 100)) / 100f
        if (levelFraction > 0f) {
            val fillWidth = ((right - padX) * levelFraction).coerceAtLeast(barHeight).coerceAtMost(right - padX)
            if (!isAod && barColorMode == BatteryBarColorMode.CUSTOM_GRADIENT) {
                val (colors, positions) = customGradient.toLinearColorsAndPositions()
                fillPaint.shader = LinearGradient(
                    padX, barTop, right, barTop,
                    colors, positions, Shader.TileMode.CLAMP,
                )
                fillPaint.color = Color.WHITE
            } else {
                fillPaint.shader = null
                fillPaint.color = barColor
            }
            rect.set(padX, barTop, padX + fillWidth, barBottom)
            canvas.drawRoundRect(rect, barRadius, barRadius, fillPaint)
            fillPaint.shader = null
        }
    }

    private fun drawDualGauges(
        canvas: Canvas,
        w: Float,
        h: Float,
        snap: BatterySnapshot,
        audio: ConnectedAudioBattery,
        fgColor: Int,
    ) {
        // Match 1×1 open-gauge complications (TemperatureGaugeView / SystemGaugeView) 1:1 in
        // diameter, stroke thickness (0.088f), padding (0.125f), icon scale (0.24f), and font size.
        val padX = h * if (shape == CardShape.PILL) 0.08f else 0.0f
        val availW = (w - 2f * padX).coerceAtLeast(1f)
        val halfW = availW * 0.5f
        val side = min(h, halfW)
        if (side <= 0f) return

        val strokeW = side * 0.088f
        val pad = side * 0.125f + strokeW * 0.5f
        val radius = (side * 0.5f) - pad
        val cy = h * 0.5f
        val leftCx = padX + halfW * 0.5f
        val rightCx = padX + halfW * 1.5f
        val iconSize = side * 0.24f
        val iconCy = cy + radius * 0.84f

        val phoneColor = resolveDeviceBarColor(
            percent = snap.levelPercent,
            isChargingOrFull = snap.isCharging || snap.isFull,
            isPowerSave = snap.isPowerSave,
            fgColor = fgColor,
        )
        drawSingleOpenGauge(
            canvas = canvas,
            cx = leftCx,
            cy = cy,
            side = side,
            strokeW = strokeW,
            radius = radius,
            percent = snap.levelPercent,
            fgColor = fgColor,
            deviceBarColor = phoneColor,
        )
        drawPhoneIcon(
            canvas = canvas,
            cx = leftCx,
            cy = iconCy,
            size = iconSize,
            color = fgColor,
            charging = snap.isCharging || snap.isFull,
            boltColor = if (!isAod && barColorMode != BatteryBarColorMode.FOLLOW_TEXT) phoneColor else fgColor,
        )

        val audioColor = resolveDeviceBarColor(
            percent = audio.levelPercent,
            isChargingOrFull = false,
            isPowerSave = false,
            fgColor = fgColor,
        )
        drawSingleOpenGauge(
            canvas = canvas,
            cx = rightCx,
            cy = cy,
            side = side,
            strokeW = strokeW,
            radius = radius,
            percent = audio.levelPercent,
            fgColor = fgColor,
            deviceBarColor = audioColor,
        )
        when (audio.deviceType) {
            AudioDeviceType.EARBUDS -> drawEarbudsIcon(canvas, rightCx, iconCy, iconSize, fgColor)
            AudioDeviceType.HEADPHONES -> drawHeadphonesIcon(canvas, rightCx, iconCy, iconSize, fgColor)
        }
    }

    private fun drawSingleOpenGauge(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        side: Float,
        strokeW: Float,
        radius: Float,
        percent: Int,
        fgColor: Int,
        deviceBarColor: Int,
    ) {
        rect.set(cx - radius, cy - radius, cx + radius, cy + radius)
        trackArcPaint.strokeWidth = strokeW
        trackArcPaint.color = WhatWidgetCardView.dimColor(fgColor, if (isAod) 0.16f else 0.22f)
        canvas.drawArc(rect, 135f, 270f, false, trackArcPaint)

        val fraction = (percent.coerceIn(0, 100)) / 100f
        if (fraction > 0.005f) {
            activeArcPaint.strokeWidth = strokeW
            if (!isAod && barColorMode == BatteryBarColorMode.CUSTOM_GRADIENT) {
                val (colors, positions) = customGradient.toOpenArcSweepColorsAndPositions()
                val shader = SweepGradient(cx, cy, colors, positions)
                gradientMatrix.reset()
                gradientMatrix.setRotate(90f, cx, cy)
                shader.setLocalMatrix(gradientMatrix)
                activeArcPaint.color = Color.WHITE
                activeArcPaint.shader = shader
            } else {
                activeArcPaint.shader = null
                activeArcPaint.color = if (isAod) WhatWidgetCardView.dimColor(fgColor, 0.45f) else deviceBarColor
            }
            canvas.drawArc(rect, 135f, 270f * fraction, false, activeArcPaint)
            activeArcPaint.shader = null
        }

        val label = "${percent.coerceIn(0, 100)}%"
        val sizeFactor = when {
            label.length >= 4 -> 0.215f
            label.length == 3 -> 0.25f
            else -> 0.29f
        }
        gaugeValuePaint.color = fgColor
        gaugeValuePaint.textSize = side * sizeFactor
        val maxTextWidth = radius * 1.48f
        val measuredWidth = gaugeValuePaint.measureText(label)
        if (measuredWidth > maxTextWidth && measuredWidth > 0f) {
            gaugeValuePaint.textSize *= (maxTextWidth / measuredWidth)
        }
        val fm = gaugeValuePaint.fontMetrics
        val baseline = cy - side * 0.015f - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(label, cx, baseline, gaugeValuePaint)
    }

    private fun drawInlineBars(
        canvas: Canvas,
        w: Float,
        h: Float,
        snap: BatterySnapshot,
        audio: ConnectedAudioBattery,
        fgColor: Int,
    ) {
        val padX = h * if (shape == CardShape.PILL) 0.24f else 0.16f
        val right = w - padX
        if (right <= padX) return

        val iconSize = h * 0.21f
        val iconCx = padX + iconSize * 0.5f
        percentPaint.textSize = h * 0.185f
        val pctColW = percentPaint.measureText("100%") + h * 0.08f
        val barLeft = padX + iconSize + h * 0.10f
        val barRight = right - pctColW
        val barH = h * 0.145f
        val trackColor = WhatWidgetCardView.dimColor(fgColor, if (isAod) 0.16f else 0.22f)

        val phoneColor = resolveDeviceBarColor(
            percent = snap.levelPercent,
            isChargingOrFull = snap.isCharging || snap.isFull,
            isPowerSave = snap.isPowerSave,
            fgColor = fgColor,
        )
        val row1Cy = h * 0.34f
        drawPhoneIcon(
            canvas = canvas,
            cx = iconCx,
            cy = row1Cy,
            size = iconSize,
            color = fgColor,
            charging = snap.isCharging || snap.isFull,
            boltColor = if (!isAod && barColorMode != BatteryBarColorMode.FOLLOW_TEXT) phoneColor else fgColor,
        )
        drawInlineRowBar(
            canvas = canvas,
            barLeft = barLeft,
            barRight = barRight,
            right = right,
            centerY = row1Cy,
            barH = barH,
            percent = snap.levelPercent,
            fgColor = fgColor,
            trackColor = trackColor,
            barColor = phoneColor,
        )

        val audioColor = resolveDeviceBarColor(
            percent = audio.levelPercent,
            isChargingOrFull = false,
            isPowerSave = false,
            fgColor = fgColor,
        )
        val row2Cy = h * 0.66f
        when (audio.deviceType) {
            AudioDeviceType.EARBUDS -> drawEarbudsIcon(canvas, iconCx, row2Cy, iconSize, fgColor)
            AudioDeviceType.HEADPHONES -> drawHeadphonesIcon(canvas, iconCx, row2Cy, iconSize, fgColor)
        }
        drawInlineRowBar(
            canvas = canvas,
            barLeft = barLeft,
            barRight = barRight,
            right = right,
            centerY = row2Cy,
            barH = barH,
            percent = audio.levelPercent,
            fgColor = fgColor,
            trackColor = trackColor,
            barColor = audioColor,
        )
    }

    private fun drawInlineRowBar(
        canvas: Canvas,
        barLeft: Float,
        barRight: Float,
        right: Float,
        centerY: Float,
        barH: Float,
        percent: Int,
        fgColor: Int,
        trackColor: Int,
        barColor: Int,
    ) {
        val clampedPct = percent.coerceIn(0, 100)
        val barRadius = barH * 0.5f
        val barTop = centerY - barRadius
        val barBottom = centerY + barRadius

        if (barRight > barLeft + barH) {
            fillPaint.shader = null
            fillPaint.color = trackColor
            rect.set(barLeft, barTop, barRight, barBottom)
            canvas.drawRoundRect(rect, barRadius, barRadius, fillPaint)

            val fraction = clampedPct / 100f
            if (fraction > 0f) {
                val totalW = barRight - barLeft
                val fillW = (totalW * fraction).coerceIn(barH, totalW)
                if (!isAod && barColorMode == BatteryBarColorMode.CUSTOM_GRADIENT) {
                    val (colors, positions) = customGradient.toLinearColorsAndPositions()
                    fillPaint.shader = LinearGradient(
                        barLeft, barTop, barRight, barTop,
                        colors, positions, Shader.TileMode.CLAMP,
                    )
                    fillPaint.color = Color.WHITE
                } else {
                    fillPaint.shader = null
                    fillPaint.color = barColor
                }
                rect.set(barLeft, barTop, barLeft + fillW, barBottom)
                canvas.drawRoundRect(rect, barRadius, barRadius, fillPaint)
                fillPaint.shader = null
            }
        }

        percentPaint.color = fgColor
        percentPaint.textSize = barH / 0.145f * 0.185f
        val fm = percentPaint.fontMetrics
        val baseline = centerY - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText("$clampedPct%", right, baseline, percentPaint)
    }

    private fun drawPhoneIcon(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        color: Int,
        charging: Boolean,
        boltColor: Int,
    ) {
        val bodyW = size * 0.54f
        val bodyH = size * 0.88f
        val left = cx - bodyW * 0.5f
        val top = cy - bodyH * 0.5f
        val right = cx + bodyW * 0.5f
        val bottom = cy + bodyH * 0.5f
        val corner = size * 0.11f

        strokePaint.color = color
        strokePaint.strokeWidth = size * 0.105f
        rect.set(left, top, right, bottom)
        canvas.drawRoundRect(rect, corner, corner, strokePaint)

        // Subtle speaker / island pill at top edge.
        strokePaint.strokeWidth = size * 0.08f
        canvas.drawLine(
            cx - bodyW * 0.18f,
            top + bodyH * 0.18f,
            cx + bodyW * 0.18f,
            top + bodyH * 0.18f,
            strokePaint,
        )

        if (charging) {
            drawLightningBolt(canvas, cx, cy + bodyH * 0.04f, size * 0.30f, size * 0.44f, boltColor)
        }
    }

    private fun drawHeadphonesIcon(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        color: Int,
    ) {
        val bandR = size * 0.38f
        val bandCy = cy + size * 0.02f

        strokePaint.color = color
        strokePaint.strokeWidth = size * 0.105f
        rect.set(cx - bandR, bandCy - bandR, cx + bandR, bandCy + bandR)
        canvas.drawArc(rect, 180f, 180f, false, strokePaint)

        // Left & right earcups.
        val cupW = size * 0.21f
        val cupH = size * 0.34f
        val cupTop = bandCy + size * 0.02f
        val cupBot = cupTop + cupH
        val cupCorner = cupW * 0.45f

        fillPaint.shader = null
        fillPaint.color = color
        rect.set(cx - bandR - cupW * 0.35f, cupTop, cx - bandR + cupW * 0.65f, cupBot)
        canvas.drawRoundRect(rect, cupCorner, cupCorner, fillPaint)
        rect.set(cx + bandR - cupW * 0.65f, cupTop, cx + bandR + cupW * 0.35f, cupBot)
        canvas.drawRoundRect(rect, cupCorner, cupCorner, fillPaint)
    }

    private fun drawEarbudsIcon(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        color: Int,
    ) {
        fillPaint.shader = null
        fillPaint.color = color
        strokePaint.color = color
        strokePaint.strokeWidth = size * 0.125f

        val offset = size * 0.21f
        val headR = size * 0.165f
        val headCy = cy - size * 0.14f
        val stemTop = headCy + headR * 0.55f
        val stemBot = cy + size * 0.34f

        // Left earbud head + stem
        canvas.drawCircle(cx - offset, headCy, headR, fillPaint)
        canvas.drawLine(cx - offset + headR * 0.20f, stemTop, cx - offset + headR * 0.20f, stemBot, strokePaint)

        // Right earbud head + stem
        canvas.drawCircle(cx + offset, headCy, headR, fillPaint)
        canvas.drawLine(cx + offset - headR * 0.20f, stemTop, cx + offset - headR * 0.20f, stemBot, strokePaint)
    }

    private fun resolveDeviceBarColor(
        percent: Int,
        isChargingOrFull: Boolean,
        isPowerSave: Boolean,
        fgColor: Int,
    ): Int {
        if (isAod) return WhatWidgetCardView.dimColor(fgColor, 0.58f)
        return when (barColorMode) {
            BatteryBarColorMode.FOLLOW_TEXT -> fgColor
            BatteryBarColorMode.CUSTOM -> barCustomColor
            BatteryBarColorMode.CUSTOM_GRADIENT -> customGradient.sample(0.5f)
            BatteryBarColorMode.BATTERY_LEVEL -> when {
                isChargingOrFull -> COLOR_GREEN
                percent <= 15 -> COLOR_RED
                percent <= 25 || isPowerSave -> COLOR_AMBER
                else -> COLOR_GREEN
            }
        }
    }

    private fun resolveBarColor(snap: BatterySnapshot?, fgColor: Int): Int {
        if (isAod) return WhatWidgetCardView.dimColor(fgColor, 0.58f)
        return when (barColorMode) {
            BatteryBarColorMode.FOLLOW_TEXT -> fgColor
            BatteryBarColorMode.CUSTOM -> barCustomColor
            BatteryBarColorMode.CUSTOM_GRADIENT -> customGradient.sample(0.5f)
            BatteryBarColorMode.BATTERY_LEVEL -> when {
                snap == null -> COLOR_GREEN
                snap.isCharging || snap.isFull -> COLOR_GREEN
                snap.levelPercent <= 15 -> COLOR_RED
                snap.levelPercent <= 25 || snap.isPowerSave -> COLOR_AMBER
                else -> COLOR_GREEN
            }
        }
    }

    private fun buildPrimaryText(snap: BatterySnapshot?): String {
        if (snap == null) return "--"
        if (snap.isFull) return "Full"
        if (snap.isCharging) {
            val ms = snap.remainingMs
            return when {
                ms != null && ms > 0L -> {
                    val dur = formatDuration(ms, timeFormat)
                    if (showSubtitle) dur else "$dur to full"
                }
                snap.isSlowCharging -> "Slow charging"
                else -> "Charging"
            }
        }
        val ms = snap.remainingMs
        return if (ms != null && ms > 0L) {
            formatDuration(ms, timeFormat)
        } else if (snap.permissionDenied) {
            "--"
        } else {
            "Calculating…"
        }
    }

    private fun buildSubtitleText(snap: BatterySnapshot?): String {
        if (snap == null) return "Battery"
        if (snap.isFull) return "Fully charged"
        if (snap.isCharging) {
            return when {
                snap.remainingMs != null && snap.remainingMs > 0L -> "Until full"
                snap.isSlowCharging -> ""
                else -> "Estimating charge time…"
            }
        }
        return when {
            snap.remainingMs != null && snap.remainingMs > 0L ->
                if (snap.isPowerSave) "Power Saver · Remaining" else "Remaining"
            snap.permissionDenied -> "Live estimate on lock screen"
            else -> "Estimating usage…"
        }
    }

    private fun drawBatteryGlyph(
        canvas: Canvas,
        left: Float,
        centerY: Float,
        bodyW: Float,
        bodyH: Float,
        nubW: Float,
        levelFraction: Float,
        outlineColor: Int,
        fillColor: Int,
    ) {
        val strokeW = (bodyH * 0.145f).coerceAtLeast(1.5f)
        val top = centerY - bodyH * 0.5f
        val bottom = centerY + bodyH * 0.5f
        val right = left + bodyW
        val corner = bodyH * 0.24f

        strokePaint.color = outlineColor
        strokePaint.strokeWidth = strokeW
        rect.set(left + strokeW * 0.5f, top + strokeW * 0.5f, right - strokeW * 0.5f, bottom - strokeW * 0.5f)
        canvas.drawRoundRect(rect, corner, corner, strokePaint)

        // Positive terminal nub on right side.
        val nubH = bodyH * 0.44f
        fillPaint.color = WhatWidgetCardView.dimColor(outlineColor, 0.85f)
        rect.set(right + strokeW * 0.35f, centerY - nubH * 0.5f, right + strokeW * 0.35f + nubW, centerY + nubH * 0.5f)
        canvas.drawRoundRect(rect, nubW * 0.5f, nubW * 0.5f, fillPaint)

        // Proportional inner level fill.
        val inset = strokeW * 1.35f
        val innerLeft = left + inset
        val innerRight = right - inset
        val innerMaxW = (innerRight - innerLeft).coerceAtLeast(0f)
        if (levelFraction > 0f && innerMaxW > 0f) {
            val fillW = (innerMaxW * levelFraction).coerceAtLeast(strokeW * 1.1f).coerceAtMost(innerMaxW)
            val innerCorner = (corner * 0.45f).coerceAtLeast(1f)
            fillPaint.color = fillColor
            rect.set(innerLeft, top + inset, innerLeft + fillW, bottom - inset)
            canvas.drawRoundRect(rect, innerCorner, innerCorner, fillPaint)
        }
    }

    private fun drawLightningBolt(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        w: Float,
        h: Float,
        color: Int,
    ) {
        boltPath.reset()
        boltPath.moveTo(cx + w * 0.14f, cy - h * 0.50f)
        boltPath.lineTo(cx - w * 0.46f, cy + h * 0.06f)
        boltPath.lineTo(cx - w * 0.04f, cy + h * 0.06f)
        boltPath.lineTo(cx - w * 0.16f, cy + h * 0.50f)
        boltPath.lineTo(cx + w * 0.46f, cy - h * 0.06f)
        boltPath.lineTo(cx + w * 0.04f, cy - h * 0.06f)
        boltPath.close()
        fillPaint.color = color
        canvas.drawPath(boltPath, fillPaint)
    }

    private fun adjustRgbAndAlpha(color: Int, darkness: Float, opacity: Float): Int {
        val rgbScale = 1f - darkness.coerceIn(0f, 1f)
        val alpha = (Color.alpha(color) * opacity.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return Color.argb(
            alpha,
            (Color.red(color) * rgbScale).roundToInt().coerceIn(0, 255),
            (Color.green(color) * rgbScale).roundToInt().coerceIn(0, 255),
            (Color.blue(color) * rgbScale).roundToInt().coerceIn(0, 255),
        )
    }

    private companion object {
        const val COLOR_GREEN = 0xFF34C759.toInt()
        const val COLOR_AMBER = 0xFFFFB300.toInt()
        const val COLOR_RED = 0xFFFF3B30.toInt()

        fun formatDuration(ms: Long, format: BatteryTimeFormat): String {
            val totalMins = (ms / 60_000L).coerceAtLeast(1L)
            if (totalMins < 60L) return "${totalMins}m"
            val totalHours = totalMins / 60L
            val mins = totalMins % 60L
            if (format == BatteryTimeFormat.DAYS_HOURS && totalHours >= 24L) {
                val days = totalHours / 24L
                val remHours = totalHours % 24L
                return if (remHours == 0L) "${days}d" else "${days}d ${remHours}h"
            }
            return if (mins == 0L) "${totalHours}h" else "${totalHours}h ${mins}m"
        }
    }
}

/**
 * Programmatically drawn 1×1 Brightness complication ([WidgetKind.BRIGHTNESS]) when collapsed:
 * crisp sun outline (stroked center circle + 8 rounded rays) with vertical bottom-to-top infill
 * inside the sun's core proportional to the current screen brightness (`0f..1f`).
 */
private class BrightnessGlyphView(
    context: Context,
    private val isAod: Boolean,
) : View(context) {
    private var brightness: Float = 0.65f
    private var customForeground: Int? = null

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val coreClipPath = Path()

    fun setBrightness(fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        if (abs(brightness - clamped) < 0.002f) return
        brightness = clamped
        invalidate()
    }

    fun setCustomForeground(color: Int?) {
        if (customForeground == color) return
        customForeground = color
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val side = min(w, h)
        if (side <= 0f) return

        val cx = w * 0.5f
        val cy = h * 0.5f
        val baseFg = customForeground ?: Color.WHITE
        val fgColor = if (isAod) WhatWidgetCardView.dimColor(baseFg, 0.78f) else baseFg

        val coreR = side * 0.165f
        val ringStroke = side * 0.048f
        val innerR = (coreR - ringStroke * 0.35f).coerceAtLeast(1f)

        // Vertical bottom-to-top brightness infill clipped inside the sun's center circle.
        if (brightness > 0.005f) {
            fillPaint.color = fgColor
            val fillTop = (cy + innerR) - (2f * innerR * brightness)
            coreClipPath.reset()
            coreClipPath.addCircle(cx, cy, innerR, Path.Direction.CW)
            canvas.save()
            canvas.clipPath(coreClipPath)
            canvas.drawRect(cx - innerR, fillTop, cx + innerR, cy + innerR, fillPaint)
            canvas.restore()
        }

        // Crisp sun outline circle.
        strokePaint.color = fgColor
        strokePaint.strokeWidth = ringStroke
        canvas.drawCircle(cx, cy, coreR, strokePaint)

        // 8 evenly spaced rounded rays around the sun.
        strokePaint.strokeWidth = side * 0.050f
        val rayInner = side * 0.255f
        val rayOuter = side * 0.345f
        for (i in 0 until 8) {
            val rad = Math.toRadians(i * 45.0)
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            canvas.drawLine(
                cx + rayInner * cosA,
                cy + rayInner * sinA,
                cx + rayOuter * cosA,
                cy + rayOuter * sinA,
                strokePaint,
            )
        }
    }
}

/**
 * Control Center-style pill brightness slider rendered inside the expanded `1×2` (vertical) or
 * `2×1` (horizontal) native glass overlay—and in the in-app interactive preview.
 */
@SuppressLint("ViewConstructor")
internal class BrightnessSliderView(
    context: Context,
    private val isHorizontal: Boolean = false,
) : View(context) {
    private var brightness: Float = 0.65f
    private var customForeground: Int? = null
    private var atBoundary: Int = 0 // -1 at 0%, +1 at 100%, 0 in between

    var onDragStart: (() -> Unit)? = null
    var onBrightnessDrag: ((Float) -> Unit)? = null
    var onBrightnessCommit: ((Float) -> Unit)? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val iconFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val iconStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val trackRect = RectF()
    private val pillPath = Path()

    fun setBrightness(fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        if (abs(brightness - clamped) < 0.002f) return
        brightness = clamped
        invalidate()
    }

    fun setCustomForeground(color: Int?) {
        if (customForeground == color) return
        customForeground = color
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val shortSide = min(w, h)
        if (shortSide <= 0f) return

        val pad = shortSide * 0.155f
        trackRect.set(pad, pad, w - pad, h - pad)
        val trackW = trackRect.width()
        val trackH = trackRect.height()
        if (trackW <= 0f || trackH <= 0f) return

        val pillR = min(trackW, trackH) * 0.5f
        val fillColor = customForeground ?: Color.WHITE

        // Translucent recessed pill track (matches ColorOS Control Center slider track).
        trackPaint.color = 0x4D181E2A
        canvas.drawRoundRect(trackRect, pillR, pillR, trackPaint)

        // Bright bottom-to-top (or left-to-right) fill clipped cleanly to the pill outline.
        if (brightness > 0.003f) {
            fillPaint.color = fillColor
            pillPath.reset()
            pillPath.addRoundRect(trackRect, pillR, pillR, Path.Direction.CW)
            canvas.save()
            canvas.clipPath(pillPath)
            if (isHorizontal) {
                canvas.drawRect(
                    trackRect.left,
                    trackRect.top,
                    trackRect.left + trackW * brightness,
                    trackRect.bottom,
                    fillPaint,
                )
            } else {
                canvas.drawRect(
                    trackRect.left,
                    trackRect.bottom - trackH * brightness,
                    trackRect.right,
                    trackRect.bottom,
                    fillPaint,
                )
            }
            canvas.restore()
        }

        // Small sun icon anchored near the bottom (vertical) or left (horizontal) pill cap.
        val iconCx = if (isHorizontal) trackRect.left + pillR else trackRect.centerX()
        val iconCy = if (isHorizontal) trackRect.centerY() else trackRect.bottom - pillR
        val iconRadius = pillR * 0.44f
        val fillCoversIcon = brightness >= (pillR / if (isHorizontal) trackW else trackH) * 0.92f
        val iconColor = if (fillCoversIcon) {
            contrastingIconColor(fillColor)
        } else {
            fillColor
        }
        drawMiniSun(canvas, iconCx, iconCy, iconRadius, iconColor, rayRotationDeg = brightness * 225f)
    }

    private fun drawMiniSun(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        color: Int,
        rayRotationDeg: Float,
    ) {
        iconFillPaint.color = color
        iconStrokePaint.color = color
        iconStrokePaint.strokeWidth = radius * 0.21f
        canvas.drawCircle(cx, cy, radius * 0.48f, iconFillPaint)
        val inner = radius * 0.74f
        val outer = radius * 1.04f
        for (i in 0 until 8) {
            val rad = Math.toRadians(i * 45.0 + rayRotationDeg)
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            canvas.drawLine(cx + inner * cosA, cy + inner * sinA, cx + outer * cosA, cy + outer * sinA, iconStrokePaint)
        }
    }

    private fun contrastingIconColor(bg: Int): Int {
        val lum = (0.299f * Color.red(bg) + 0.587f * Color.green(bg) + 0.114f * Color.blue(bg)) / 255f
        return if (lum > 0.55f) 0xD91A1A1A.toInt() else Color.WHITE
    }

    private fun fractionFor(x: Float, y: Float, w: Float, h: Float): Float {
        val shortSide = min(w, h)
        if (shortSide <= 0f) return brightness
        val pad = shortSide * 0.155f
        val left = pad
        val top = pad
        val right = (w - pad).coerceAtLeast(left + 1f)
        val bottom = (h - pad).coerceAtLeast(top + 1f)
        return if (isHorizontal) {
            ((x - left) / (right - left)).coerceIn(0f, 1f)
        } else {
            ((bottom - y) / (bottom - top)).coerceIn(0f, 1f)
        }
    }

    /** Begins live scrubbing from a drag-and-hold gesture that started on the collapsed 1×1 card. */
    fun beginExternalScrub(localX: Float, localY: Float, targetW: Float, targetH: Float) {
        onDragStart?.invoke()
        val next = fractionFor(localX, localY, targetW, targetH)
        brightness = next
        atBoundary = boundaryOf(next)
        invalidate()
        onBrightnessDrag?.invoke(next)
    }

    /** Updates live scrubbing from a drag-and-hold gesture using target-rect local coordinates. */
    fun updateExternalScrub(localX: Float, localY: Float, targetW: Float, targetH: Float) {
        val next = fractionFor(localX, localY, targetW, targetH)
        val nextBound = boundaryOf(next)
        if (nextBound != 0 && nextBound != atBoundary) {
            performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
        }
        atBoundary = nextBound
        brightness = next
        invalidate()
        onBrightnessDrag?.invoke(next)
    }

    /** Commits live scrubbing when the drag-and-hold finger lifts. */
    fun endExternalScrub(localX: Float, localY: Float, targetW: Float, targetH: Float) {
        val next = fractionFor(localX, localY, targetW, targetH)
        brightness = next
        atBoundary = 0
        invalidate()
        onBrightnessCommit?.invoke(next)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val w = width.toFloat()
        val h = height.toFloat()
        if (min(w, h) <= 0f) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                onDragStart?.invoke()
                val next = fractionFor(event.x, event.y, w, h)
                brightness = next
                atBoundary = boundaryOf(next)
                invalidate()
                onBrightnessDrag?.invoke(next)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val next = fractionFor(event.x, event.y, w, h)
                val nextBound = boundaryOf(next)
                if (nextBound != 0 && nextBound != atBoundary) {
                    performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                }
                atBoundary = nextBound
                brightness = next
                invalidate()
                onBrightnessDrag?.invoke(next)
                return true
            }

            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL,
                -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                val next = fractionFor(event.x, event.y, w, h)
                brightness = next
                atBoundary = 0
                invalidate()
                onBrightnessCommit?.invoke(next)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun boundaryOf(f: Float): Int = when {
        f <= 0.005f -> -1
        f >= 0.995f -> 1
        else -> 0
    }
}

/**
 * Shared pure-code vector drawer for [RingerMode.SOUND], [RingerMode.VIBRATE], and
 * [RingerMode.SILENT], with optional selection micro-animation progress (`0f..1f`).
 */
private object RingerIconDrawer {
    private val bellPath = Path()
    private val arcRect = RectF()
    private val phoneRect = RectF()
    private val clearXfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)

    fun drawCrescentMoon(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        color: Int,
        fillPaint: Paint,
        animProgress: Float = 1f,
    ) {
        val t = animProgress.coerceIn(0f, 1f)
        val animating = t < 0.999f
        val inv = 1f - t
        val tiltDeg = if (animating) -18f * inv * inv else 0f
        val scale = if (animating) {
            if (t < 0.62f) {
                0.72f + (t / 0.62f) * 0.34f
            } else {
                1.06f - ((t - 0.62f) / 0.38f) * 0.06f
            }
        } else {
            1f
        }

        val pad = size * 0.62f
        val layerId = canvas.saveLayer(cx - pad, cy - pad, cx + pad, cy + pad, null)
        if (animating) {
            canvas.translate(cx, cy)
            canvas.rotate(tiltDeg)
            canvas.scale(scale, scale)
            canvas.translate(-cx, -cy)
        }

        val r = size * 0.36f
        fillPaint.xfermode = null
        fillPaint.color = color
        canvas.drawCircle(cx, cy, r, fillPaint)

        // Offset cutout circle carves a balanced iOS/ColorOS-style crescent facing upper-right.
        fillPaint.xfermode = clearXfermode
        canvas.drawCircle(cx + r * 0.44f, cy - r * 0.34f, r * 0.84f, fillPaint)
        fillPaint.xfermode = null
        canvas.restoreToCount(layerId)
    }

    fun draw(
        canvas: Canvas,
        mode: RingerMode,
        cx: Float,
        cy: Float,
        size: Float,
        color: Int,
        fillPaint: Paint,
        strokePaint: Paint,
        animProgress: Float = 1f,
    ) {
        val t = animProgress.coerceIn(0f, 1f)
        val animating = t < 0.999f
        when (mode) {
            RingerMode.SOUND -> drawSound(canvas, cx, cy, size, color, fillPaint, strokePaint, t, animating)
            RingerMode.VIBRATE -> drawVibrate(canvas, cx, cy, size, color, fillPaint, strokePaint, t, animating)
            RingerMode.SILENT -> drawSilent(canvas, cx, cy, size, color, fillPaint, strokePaint, t, animating)
        }
    }

    private fun drawBell(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        color: Int,
        fillPaint: Paint,
        tiltDeg: Float = 0f,
    ) {
        canvas.save()
        if (abs(tiltDeg) > 0.05f) {
            canvas.rotate(tiltDeg, cx, cy - size * 0.34f)
        }
        fillPaint.color = color

        // Top rounded finial arch seamlessly nestled into the dome
        canvas.drawCircle(cx, cy - size * 0.315f, size * 0.064f, fillPaint)

        // Smooth domed bell with softly rounded bottom skirt corners
        bellPath.reset()
        val topY = cy - size * 0.295f
        val shoulderX = size * 0.232f
        val waistY = cy + size * 0.01f
        val skirtX = size * 0.342f
        val lipY = cy + size * 0.20f
        val flareY = cy + size * 0.132f
        val lipR = size * 0.068f

        bellPath.moveTo(cx, topY)
        bellPath.cubicTo(
            cx + shoulderX * 0.72f, topY,
            cx + shoulderX, cy - size * 0.22f,
            cx + shoulderX, waistY,
        )
        bellPath.cubicTo(
            cx + shoulderX, cy + size * 0.095f,
            cx + skirtX - size * 0.032f, flareY,
            cx + skirtX - size * 0.008f, lipY - lipR * 0.68f,
        )
        bellPath.cubicTo(
            cx + skirtX + size * 0.014f, lipY - lipR * 0.12f,
            cx + skirtX - size * 0.014f, lipY,
            cx + skirtX - lipR, lipY,
        )
        bellPath.lineTo(cx - skirtX + lipR, lipY)
        bellPath.cubicTo(
            cx - skirtX + size * 0.014f, lipY,
            cx - skirtX - size * 0.014f, lipY - lipR * 0.12f,
            cx - skirtX + size * 0.008f, lipY - lipR * 0.68f,
        )
        bellPath.cubicTo(
            cx - skirtX + size * 0.032f, flareY,
            cx - shoulderX, cy + size * 0.095f,
            cx - shoulderX, waistY,
        )
        bellPath.cubicTo(
            cx - shoulderX, cy - size * 0.22f,
            cx - shoulderX * 0.72f, topY,
            cx, topY,
        )
        bellPath.close()
        canvas.drawPath(bellPath, fillPaint)

        // Separated solid half-circle clapper below a crisp horizontal gap
        val clapperR = size * 0.105f
        val clapperY = cy + size * 0.265f
        arcRect.set(cx - clapperR, clapperY - clapperR, cx + clapperR, clapperY + clapperR)
        canvas.drawArc(arcRect, 0f, 180f, true, fillPaint)
        canvas.restore()
    }

    private fun drawSound(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        color: Int,
        fillPaint: Paint,
        strokePaint: Paint,
        t: Float,
        animating: Boolean,
    ) {
        val swingDeg = if (animating) {
            (sin(t * 3.0 * PI) * (1f - t) * 18.0).toFloat()
        } else {
            0f
        }
        drawBell(canvas, cx, cy, size, color, fillPaint, swingDeg)

        val waveBoost = if (animating) (sin(t * PI) * 0.045f).toFloat() else 0f
        val waveAlpha = if (animating) (0.54f + 0.30f * sin(t * PI)).toFloat() else 0.54f
        val waveCy = cy - size * 0.11f
        strokePaint.strokeWidth = size * 0.052f
        strokePaint.color = WhatWidgetCardView.dimColor(color, waveAlpha)

        // Inner pair of muted curved sound-wave arcs flanking the upper dome
        val rInner = size * (0.335f + waveBoost)
        arcRect.set(cx - rInner, waveCy - rInner, cx + rInner, waveCy + rInner)
        canvas.drawArc(arcRect, -42f, 54f, false, strokePaint)
        canvas.drawArc(arcRect, 168f, 54f, false, strokePaint)

        // Outer pair of muted curved sound-wave arcs
        val rOuter = size * (0.435f + waveBoost * 1.3f)
        arcRect.set(cx - rOuter, waveCy - rOuter, cx + rOuter, waveCy + rOuter)
        canvas.drawArc(arcRect, -45f, 61f, false, strokePaint)
        canvas.drawArc(arcRect, 164f, 61f, false, strokePaint)
    }

    private fun drawVibrate(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        color: Int,
        fillPaint: Paint,
        strokePaint: Paint,
        t: Float,
        animating: Boolean,
    ) {
        val buzzDx = if (animating) {
            (sin(t * 6.0 * PI) * (1f - t) * size * 0.085f).toFloat()
        } else {
            0f
        }
        val phoneW = size * 0.36f
        val phoneH = size * 0.64f
        val corner = size * 0.088f
        val strokeW = size * 0.068f
        val pLeft = cx + buzzDx - phoneW * 0.5f
        val pTop = cy - phoneH * 0.5f
        val pRight = cx + buzzDx + phoneW * 0.5f
        val pBottom = cy + phoneH * 0.5f

        strokePaint.color = color
        strokePaint.strokeWidth = strokeW
        phoneRect.set(pLeft, pTop, pRight, pBottom)
        canvas.drawRoundRect(phoneRect, corner, corner, strokePaint)

        // Top notch tab connected to top inner bezel
        val notchW = phoneW * 0.44f
        val notchH = size * 0.068f
        val notchR = notchH * 0.5f
        fillPaint.color = color
        phoneRect.set(
            cx + buzzDx - notchW * 0.5f,
            pTop + strokeW * 0.25f,
            cx + buzzDx + notchW * 0.5f,
            pTop + strokeW * 0.25f + notchH,
        )
        canvas.drawRoundRect(phoneRect, notchR, notchR, fillPaint)

        // Bottom home indicator bar
        val barW = phoneW * 0.38f
        strokePaint.strokeWidth = size * 0.044f
        canvas.drawLine(
            cx + buzzDx - barW * 0.5f,
            pBottom - size * 0.105f,
            cx + buzzDx + barW * 0.5f,
            pBottom - size * 0.105f,
            strokePaint,
        )

        // Muted concentric vibration wave arcs on both sides
        val waveSpread = if (animating) (sin(t * 2.0 * PI) * 0.035f).toFloat() else 0f
        strokePaint.strokeWidth = size * 0.052f
        strokePaint.color = WhatWidgetCardView.dimColor(color, 0.56f)

        val rInner = size * (0.315f + waveSpread)
        arcRect.set(cx - rInner, cy - rInner, cx + rInner, cy + rInner)
        canvas.drawArc(arcRect, -29f, 58f, false, strokePaint)
        canvas.drawArc(arcRect, 151f, 58f, false, strokePaint)

        val rOuter = size * (0.425f + waveSpread * 1.3f)
        arcRect.set(cx - rOuter, cy - rOuter, cx + rOuter, cy + rOuter)
        canvas.drawArc(arcRect, -34f, 68f, false, strokePaint)
        canvas.drawArc(arcRect, 146f, 68f, false, strokePaint)
    }

    private fun drawSilent(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        color: Int,
        fillPaint: Paint,
        strokePaint: Paint,
        t: Float,
        animating: Boolean,
    ) {
        val recoilDeg = if (animating) (-sin(t * PI) * 7.0).toFloat() else 0f
        val slashFrac = if (animating) (t / 0.65f).coerceIn(0f, 1f) else 1f

        val pad = size * 0.58f
        val layerId = canvas.saveLayer(cx - pad, cy - pad, cx + pad, cy + pad, null)
        drawBell(canvas, cx, cy, size, color, fillPaint, recoilDeg)

        val x1 = cx - size * 0.355f
        val y1 = cy - size * 0.345f
        val x2 = x1 + (size * 0.71f) * slashFrac
        val y2 = y1 + (size * 0.69f) * slashFrac

        if (slashFrac > 0.02f) {
            strokePaint.xfermode = clearXfermode
            strokePaint.strokeWidth = size * 0.135f
            canvas.drawLine(x1, y1, x2, y2, strokePaint)
            strokePaint.xfermode = null

            strokePaint.color = color
            strokePaint.strokeWidth = size * 0.064f
            canvas.drawLine(x1, y1, x2, y2, strokePaint)
        }
        canvas.restoreToCount(layerId)
    }
}

/**
 * Programmatically drawn 1×1 Sound Mode complication ([WidgetKind.SOUND_MODE]) when collapsed.
 */
@SuppressLint("ViewConstructor")
private class RingerGlyphView(
    context: Context,
    private val isAod: Boolean,
) : View(context) {
    private var mode: RingerMode = RingerMode.SOUND
    private var dndEnabled: Boolean = false
    private var customForeground: Int? = null
    private var dndIconStyle: SoundModeDndIconStyle = SoundModeDndIconStyle.ICON_ONLY
    private var palette: SoundModePalette = SoundModePalette()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    fun setRingerMode(mode: RingerMode) {
        if (this.mode == mode) return
        this.mode = mode
        invalidate()
    }

    fun setDndEnabled(enabled: Boolean) {
        if (this.dndEnabled == enabled) return
        this.dndEnabled = enabled
        invalidate()
    }

    fun setCustomForeground(color: Int?) {
        if (customForeground == color) return
        customForeground = color
        invalidate()
    }

    fun setDndAppearance(style: SoundModeDndIconStyle, palette: SoundModePalette) {
        if (this.dndIconStyle == style && this.palette == palette) return
        this.dndIconStyle = style
        this.palette = palette
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val side = min(w, h)
        if (side <= 0f) return

        val cx = w * 0.5f
        val cy = h * 0.5f
        val baseFg = customForeground ?: Color.WHITE
        val fgColor = if (isAod) WhatWidgetCardView.dimColor(baseFg, 0.78f) else baseFg
        if (dndEnabled) {
            when (dndIconStyle) {
                SoundModeDndIconStyle.ICON_ONLY -> {
                    val rawMoon = palette.dnd1x1IconColor ?: SoundModePalette.DEFAULT_DND_1X1_ICON_ONLY_COLOR
                    val moonColor = if (isAod) fgColor else rawMoon
                    RingerIconDrawer.drawCrescentMoon(
                        canvas = canvas,
                        cx = cx,
                        cy = cy,
                        size = side * 0.66f,
                        color = moonColor,
                        fillPaint = fillPaint,
                    )
                }
                SoundModeDndIconStyle.FILLED_CIRCLE -> {
                    val circleColor = if (isAod) {
                        WhatWidgetCardView.dimColor(fgColor, 0.26f)
                    } else {
                        palette.dnd1x1CircleColor
                    }
                    fillPaint.xfermode = null
                    fillPaint.color = circleColor
                    canvas.drawCircle(cx, cy, side * 0.36f, fillPaint)

                    val rawMoon = palette.dnd1x1IconColor ?: Color.WHITE
                    val moonColor = if (isAod) fgColor else rawMoon
                    RingerIconDrawer.drawCrescentMoon(
                        canvas = canvas,
                        cx = cx,
                        cy = cy,
                        size = side * 0.46f,
                        color = moonColor,
                        fillPaint = fillPaint,
                    )
                }
            }
        } else {
            val rawIcon = palette.iconsColor ?: baseFg
            val iconColor = if (isAod) WhatWidgetCardView.dimColor(rawIcon, 0.78f) else rawIcon
            RingerIconDrawer.draw(
                canvas = canvas,
                mode = mode,
                cx = cx,
                cy = cy,
                size = side * 0.66f,
                color = iconColor,
                fillPaint = fillPaint,
                strokePaint = strokePaint,
            )
        }
    }
}

/**
 * Control Center-style 3-stop sliding selector (`Sound` / `Vibrate` / `Silent`) with:
 *  - Full-pill inner track (never rounded square),
 *  - iOS-style rubber-band overscroll, thumb squish-stretch, and spring overshoot wiggle,
 *  - Smooth proximity-interpolated icon color & scale transitions,
 *  - Cross-axis swipe toward either long side to pull/peel a progressive frosted-blur-to-solid
 *    DND curtain strictly over the inner selector track, with a rigidly sliding crescent moon.
 */
@SuppressLint("ViewConstructor")
internal class RingerSelectorView(
    context: Context,
    private val isAod: Boolean = false,
) : View(context) {
    private enum class DragAxis { NONE, PRIMARY, CROSS }

    private var selectedMode: RingerMode = RingerMode.SOUND
    private var dndEnabled: Boolean = false
    private var isHorizontal: Boolean = false
    private var customForeground: Int? = null
    private var palette: SoundModePalette = SoundModePalette()

    // Continuous physics state
    private var thumbPos: Float = 0f       // 0f..2f (with damped overscroll outside [0, 2])
    private var pullStretch: Float = 0f    // -1f..1f stretch along track axis
    private var touchLift: Float = 0f      // 0f..1f tactile expansion on press
    private var iconAnimProgress: Float = 1f
    private var animatedMode: RingerMode = RingerMode.SOUND

    // DND curtain state
    private var dndCoverProgress: Float = 0f // 0f = revealed (OFF), 1f = covered (ON)
    private var dndSwipeDir: Int = 1         // +1 = right/down, -1 = left/up
    private var dndPeeling: Boolean = false  // true when peeling away an active curtain
    private var moonAnimProgress: Float = 1f

    private var snapAnimator: ValueAnimator? = null
    private var liftAnimator: ValueAnimator? = null
    private var iconAnimator: ValueAnimator? = null
    private var dndCoverAnimator: ValueAnimator? = null
    private var moonAnimator: ValueAnimator? = null

    // Gesture state
    private var isDragging = false
    private var hasDragged = false
    private var dragAxis = DragAxis.NONE
    private var downX = 0f
    private var downY = 0f
    private var lastMoveX = 0f
    private var lastMoveY = 0f
    private var crossPivot = 0f
    private var primaryPivot = 0f
    private var downPos = 0f
    private var lastTouchPos = 0f
    private var lastDetent = 0
    private var pullDismissArmed = false
    private var dndThresholdCrossed = false

    var onModeChanged: ((RingerMode) -> Unit)? = null
    var onDndChanged: ((Boolean) -> Unit)? = null
    var onInteractionStart: (() -> Unit)? = null
    var onInteractionEnd: (() -> Unit)? = null
    var onRubberBandChange: ((axisDelta: Float, stretch: Float) -> Unit)? = null
    var onPullDismiss: (() -> Unit)? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val trackRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val curtainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private val iconFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val iconStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val trackRect = RectF()
    private val thumbRect = RectF()
    private val trackClipPath = Path()
    private val solidCurtainBounds = RectF()
    private var lastSolidCoverColor = 0
    private var solidCurtainHorizontal = false

    // Hardware-accelerated frosted blur nodes for progressive see-through -> blur -> solid cover.
    private val selectorContentNode = RenderNode("ringer_selector_content")
    private val blurredContentNode = RenderNode("ringer_selector_blurred")
    private var lastBlurPx = -1f

    fun setOrientation(horizontal: Boolean) {
        if (isHorizontal == horizontal) return
        isHorizontal = horizontal
        invalidate()
    }

    fun setCustomForeground(color: Int?) {
        if (customForeground == color) return
        customForeground = color
        invalidate()
    }

    fun setPalette(palette: SoundModePalette) {
        if (this.palette == palette) return
        this.palette = palette
        solidCurtainBounds.setEmpty()
        invalidate()
    }

    fun setRingerMode(mode: RingerMode, animate: Boolean = false) {
        val changed = this.selectedMode != mode
        this.selectedMode = mode
        if (!isDragging) {
            if (animate && changed) {
                triggerIconAnimation(mode)
                animateSnapTo(mode.index.toFloat())
            } else {
                snapAnimator?.cancel()
                thumbPos = mode.index.toFloat()
                pullStretch = 0f
                if (changed) {
                    animatedMode = mode
                    iconAnimProgress = 1f
                }
                invalidate()
            }
        }
    }

    fun setDndEnabled(enabled: Boolean, animate: Boolean = false) {
        val changed = this.dndEnabled != enabled
        this.dndEnabled = enabled
        if (isDragging && dragAxis == DragAxis.CROSS) return
        val target = if (enabled) 1f else 0f
        if (animate && (changed || abs(dndCoverProgress - target) > 0.01f)) {
            dndPeeling = !enabled
            if (enabled) triggerMoonAnimation()
            animateDndCoverTo(target)
        } else {
            dndCoverAnimator?.cancel()
            dndCoverProgress = target
            dndPeeling = false
            moonAnimProgress = 1f
            invalidate()
        }
    }

    override fun onDetachedFromWindow() {
        snapAnimator?.cancel()
        liftAnimator?.cancel()
        iconAnimator?.cancel()
        dndCoverAnimator?.cancel()
        moonAnimator?.cancel()
        selectorContentNode.discardDisplayList()
        blurredContentNode.discardDisplayList()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val shortSide = min(w, h)
        if (shortSide <= 0f) return

        val baseFg = customForeground ?: Color.WHITE
        val fgColor = if (isAod) WhatWidgetCardView.dimColor(baseFg, 0.78f) else baseFg
        val lightFg = luminance(fgColor) > 0.45f

        // Full-pill inner track (never rounded square).
        val inset = shortSide * 0.105f
        val tLeft = inset
        val tTop = inset
        val tRight = (w - inset).coerceAtLeast(tLeft + 2f)
        val tBottom = (h - inset).coerceAtLeast(tTop + 2f)
        val tW = tRight - tLeft
        val tH = tBottom - tTop
        val trackRadius = min(tW, tH) * 0.5f

        trackRect.set(tLeft, tTop, tRight, tBottom)
        trackClipPath.reset()
        trackClipPath.addRoundRect(trackRect, trackRadius, trackRadius, Path.Direction.CW)

        val innerPad = min(tW, tH) * 0.075f
        val slotW: Float
        val slotH: Float
        if (isHorizontal) {
            slotW = (tW - innerPad * 2f) / 3f
            slotH = tH - innerPad * 2f
        } else {
            slotW = tW - innerPad * 2f
            slotH = (tH - innerPad * 2f) / 3f
        }
        val baseIconSize = min(slotW, slotH) * 0.68f

        val isTransitioning = dndCoverProgress in 0.002f..0.998f
        val useHwBlur = canvas.isHardwareAccelerated && isTransitioning && width > 0 && height > 0

        if (useHwBlur) {
            selectorContentNode.setPosition(0, 0, width, height)
            val rec = selectorContentNode.beginRecording(width, height)
            drawSelectorContent(
                canvas = rec,
                baseFg = baseFg,
                fgColor = fgColor,
                lightFg = lightFg,
                tLeft = tLeft,
                tTop = tTop,
                tW = tW,
                tH = tH,
                trackRadius = trackRadius,
                innerPad = innerPad,
                slotW = slotW,
                slotH = slotH,
                baseIconSize = baseIconSize,
            )
            selectorContentNode.endRecording()
            canvas.drawRenderNode(selectorContentNode)
        } else if (dndCoverProgress < 0.998f) {
            drawSelectorContent(
                canvas = canvas,
                baseFg = baseFg,
                fgColor = fgColor,
                lightFg = lightFg,
                tLeft = tLeft,
                tTop = tTop,
                tW = tW,
                tH = tH,
                trackRadius = trackRadius,
                innerPad = innerPad,
                slotW = slotW,
                slotH = slotH,
                baseIconSize = baseIconSize,
            )
        }

        // DND cover strictly clipped to the inner full-pill track (never outer glass frame).
        if (dndCoverProgress > 0.002f) {
            drawDndCurtain(canvas, fgColor, shortSide, baseIconSize, useHwBlur)
        }

        // Crisp inner track rim drawn on top so the pill edge stays unified over both states.
        trackRimPaint.strokeWidth = shortSide * 0.012f
        trackRimPaint.color = if (dndCoverProgress > 0.5f) {
            WhatWidgetCardView.dimColor(Color.WHITE, 0.22f)
        } else {
            WhatWidgetCardView.dimColor(fgColor, 0.14f)
        }
        canvas.drawRoundRect(trackRect, trackRadius, trackRadius, trackRimPaint)
    }

    private fun drawSelectorContent(
        canvas: Canvas,
        baseFg: Int,
        fgColor: Int,
        lightFg: Boolean,
        tLeft: Float,
        tTop: Float,
        tW: Float,
        tH: Float,
        trackRadius: Float,
        innerPad: Float,
        slotW: Float,
        slotH: Float,
        baseIconSize: Float,
    ) {
        val rawTrack = palette.trackColor ?: if (lightFg) 0x54000000 else 0x26000000
        trackPaint.color = if (isAod) WhatWidgetCardView.dimColor(rawTrack, 0.55f) else rawTrack
        canvas.drawRoundRect(trackRect, trackRadius, trackRadius, trackPaint)

        val step = if (isHorizontal) slotW else slotH

        // Sliding full-pill thumb with tactile touchLift + rubber-band squish-stretch.
        val stretchAbs = abs(pullStretch).coerceIn(0f, 1f)
        val liftScale = 1f + touchLift * 0.045f
        val primaryScale = liftScale + stretchAbs * 0.12f
        val crossScale = liftScale - stretchAbs * 0.05f

        val thumbW = slotW * if (isHorizontal) primaryScale else crossScale
        val thumbH = slotH * if (isHorizontal) crossScale else primaryScale

        val baseCenter = thumbPos * step
        val thumbCx = if (isHorizontal) {
            tLeft + innerPad + slotW * 0.5f + baseCenter
        } else {
            tLeft + tW * 0.5f
        }
        val thumbCy = if (isHorizontal) {
            tTop + tH * 0.5f
        } else {
            tTop + innerPad + slotH * 0.5f + baseCenter
        }

        val thumbHalfW = thumbW * 0.5f
        val thumbHalfH = thumbH * 0.5f
        thumbRect.set(thumbCx - thumbHalfW, thumbCy - thumbHalfH, thumbCx + thumbHalfW, thumbCy + thumbHalfH)
        val thumbRadius = min(thumbW, thumbH) * 0.5f

        val rawThumb = palette.selectorPillColor ?: baseFg
        val thumbColor = if (isAod) WhatWidgetCardView.dimColor(rawThumb, 0.78f) else rawThumb
        thumbPaint.color = thumbColor
        canvas.drawRoundRect(thumbRect, thumbRadius, thumbRadius, thumbPaint)

        // Draw all 3 icons with smooth proximity-interpolated color & subtle scale pop.
        val rawActive = palette.selectedIconColor ?: contrastingIconColor(rawThumb)
        val activeColor = if (isAod) WhatWidgetCardView.dimColor(rawActive, 0.85f) else rawActive
        val rawInactive = palette.iconsColor ?: WhatWidgetCardView.dimColor(baseFg, 0.66f)
        val inactiveColor = if (isAod) WhatWidgetCardView.dimColor(rawInactive, 0.66f) else rawInactive

        for (mode in RingerMode.entries) {
            val i = mode.index
            val slotCx = if (isHorizontal) {
                tLeft + innerPad + slotW * (i + 0.5f)
            } else {
                tLeft + tW * 0.5f
            }
            val slotCy = if (isHorizontal) {
                tTop + tH * 0.5f
            } else {
                tTop + innerPad + slotH * (i + 0.5f)
            }

            val proximity = (1f - abs(thumbPos - i)).coerceIn(0f, 1f)
            val nudge = proximity * 0.35f
            val iconCx = if (isHorizontal) (slotCx + (thumbCx - slotCx) * nudge) else slotCx
            val iconCy = if (!isHorizontal) (slotCy + (thumbCy - slotCy) * nudge) else slotCy

            val iconColor = lerpColor(inactiveColor, activeColor, proximity)
            val scaledSize = baseIconSize * (1f + 0.06f * proximity)
            val animProg = if (mode == animatedMode) iconAnimProgress else 1f
            RingerIconDrawer.draw(
                canvas = canvas,
                mode = mode,
                cx = iconCx,
                cy = iconCy,
                size = scaledSize,
                color = iconColor,
                fillPaint = iconFillPaint,
                strokePaint = iconStrokePaint,
                animProgress = animProg,
            )
        }
    }

    private fun drawDndCurtain(
        canvas: Canvas,
        fgColor: Int,
        shortSide: Float,
        baseIconSize: Float,
        useHwBlur: Boolean,
    ) {
        val p = dndCoverProgress.coerceIn(0f, 1f)
        val tLeft = trackRect.left
        val tTop = trackRect.top
        val tRight = trackRect.right
        val tBottom = trackRect.bottom
        val tW = tRight - tLeft
        val tH = tBottom - tTop

        // Smoothstep tint ramp: near see-through frosted glass -> solid purple by ~60% pull.
        val solidity = (p / 0.60f).coerceIn(0f, 1f)
        val easedSolidity = solidity * solidity * (3f - 2f * solidity)
        val coverAlpha = 0.16f + 0.84f * easedSolidity

        val cStart = if (isAod) 0xFF4A357A.toInt() else palette.dndCoverColor
        val cEnd = if (isAod) 0xFF34225E.toInt() else shadeColor(palette.dndCoverColor, 0.78f)

        val saveOuter = canvas.save()
        canvas.clipPath(trackClipPath)

        // Reuse the full two-tone cover gradient across the entire pill track.
        if (solidCurtainBounds != trackRect ||
            solidCurtainHorizontal != isHorizontal ||
            lastSolidCoverColor != cStart
        ) {
            solidCurtainBounds.set(trackRect)
            solidCurtainHorizontal = isHorizontal
            lastSolidCoverColor = cStart
            curtainPaint.shader = LinearGradient(
                tLeft,
                tTop,
                tRight,
                tBottom,
                cStart,
                cEnd,
                Shader.TileMode.CLAMP,
            )
        }

        if (p >= 0.995f) {
            curtainPaint.alpha = 255
            canvas.drawRect(trackRect, curtainPaint)
        } else {
            // Determine swipe direction along the cross axis.
            val movingPositive = if (!dndPeeling) dndSwipeDir >= 0 else dndSwipeDir < 0

            // Render uniform frosted blur + purple tint into one layer, then mask BOTH together
            // with a wide 5-stop smoothstep DST_IN gradient so the entire cover region is blurred
            // and the leading edge melts invisibly with zero harsh line.
            val layerId = canvas.saveLayer(trackRect, null)

            if (useHwBlur) {
                val blurPx = (shortSide * 0.14f).coerceAtLeast(10f)
                blurredContentNode.setPosition(0, 0, width, height)
                if (abs(blurPx - lastBlurPx) > 0.5f) {
                    lastBlurPx = blurPx
                    blurredContentNode.setRenderEffect(
                        RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP),
                    )
                }
                val blurRec = blurredContentNode.beginRecording(width, height)
                blurRec.drawRenderNode(selectorContentNode)
                blurredContentNode.endRecording()
                canvas.drawRenderNode(blurredContentNode)
            }

            curtainPaint.alpha = (coverAlpha * 255f).roundToInt().coerceIn(0, 255)
            canvas.drawRect(trackRect, curtainPaint)

            // Wide smoothstep feather window: guaranteed 0 everywhere at p=0 and 1 everywhere at p=1.
            val featherFrac = 0.55f * ((1f - p) / 0.22f).coerceIn(0f, 1f)
            val safeFeather = featherFrac.coerceAtLeast(0.01f)
            val fadePos = p * (1f + safeFeather)
            val opaquePos = fadePos - safeFeather

            val x0: Float
            val y0: Float
            val x1: Float
            val y1: Float
            if (!isHorizontal) {
                y0 = tTop
                y1 = tTop
                if (movingPositive) {
                    x0 = tLeft + tW * opaquePos
                    x1 = tLeft + tW * fadePos
                } else {
                    x0 = tRight - tW * opaquePos
                    x1 = tRight - tW * fadePos
                }
            } else {
                x0 = tLeft
                x1 = tLeft
                if (movingPositive) {
                    y0 = tTop + tH * opaquePos
                    y1 = tTop + tH * fadePos
                } else {
                    y0 = tBottom - tH * opaquePos
                    y1 = tBottom - tH * fadePos
                }
            }

            maskPaint.shader = LinearGradient(
                x0,
                y0,
                x1,
                y1,
                MASK_COLORS,
                MASK_STOPS,
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(trackRect, maskPaint)
            canvas.restoreToCount(layerId)
        }

        // Crescent moon rigidly slides 1:1 with the cover across the full-pill track.
        val moonShiftX = if (!isHorizontal) {
            (if (!dndPeeling) -dndSwipeDir else dndSwipeDir) * tW * (1f - p)
        } else {
            0f
        }
        val moonShiftY = if (isHorizontal) {
            (if (!dndPeeling) -dndSwipeDir else dndSwipeDir) * tH * (1f - p)
        } else {
            0f
        }
        val baseMoonColor = if (isAod) fgColor else palette.dndCoverIconColor
        val moonAlpha = (0.30f + 0.70f * ((p - 0.08f) / 0.44f).coerceIn(0f, 1f))
        val moonSize = baseIconSize * 1.18f
        val moonColor = WhatWidgetCardView.dimColor(baseMoonColor, moonAlpha)
        RingerIconDrawer.drawCrescentMoon(
            canvas = canvas,
            cx = trackRect.centerX() + moonShiftX,
            cy = trackRect.centerY() + moonShiftY,
            size = moonSize,
            color = moonColor,
            fillPaint = iconFillPaint,
            animProgress = moonAnimProgress,
        )

        canvas.restoreToCount(saveOuter)
    }

    /** Begins live dragging from a drag-and-hold gesture that started on the collapsed 1×1 card. */
    fun beginExternalDrag(localX: Float, localY: Float, targetW: Float, targetH: Float) {
        handleTouch(MotionEvent.ACTION_DOWN, localX, localY, targetW, targetH)
        if (!dndEnabled) {
            hasDragged = true
            dragAxis = DragAxis.PRIMARY
            handleTouch(MotionEvent.ACTION_MOVE, localX, localY, targetW, targetH)
        }
    }

    /** Begins a fluid cross-axis turn (e.g. pull down then curve sideways for DND) without altering ringer mode. */
    fun beginExternalCrossDrag(
        anchorX: Float,
        anchorY: Float,
        localX: Float,
        localY: Float,
        targetW: Float,
        targetH: Float,
    ) {
        handleTouch(MotionEvent.ACTION_DOWN, anchorX, anchorY, targetW, targetH)
        handleTouch(MotionEvent.ACTION_MOVE, localX, localY, targetW, targetH)
    }

    /** Updates live dragging from a drag-and-hold gesture using target-rect local coordinates. */
    fun updateExternalDrag(localX: Float, localY: Float, targetW: Float, targetH: Float) {
        handleTouch(MotionEvent.ACTION_MOVE, localX, localY, targetW, targetH)
    }

    /** Finishes live dragging when the drag-and-hold finger lifts or cancels. */
    fun endExternalDrag(localX: Float, localY: Float, targetW: Float, targetH: Float, cancelled: Boolean) {
        val action = if (cancelled) MotionEvent.ACTION_CANCEL else MotionEvent.ACTION_UP
        handleTouch(action, localX, localY, targetW, targetH)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val handled = handleTouch(event.actionMasked, event.x, event.y, width.toFloat(), height.toFloat())
        return if (handled) true else super.onTouchEvent(event)
    }

    private fun handleTouch(actionMasked: Int, x: Float, y: Float, w: Float, h: Float): Boolean {
        val shortSide = min(w, h)
        if (shortSide <= 0f) return false

        val inset = shortSide * 0.105f
        val tW = (w - inset * 2f).coerceAtLeast(2f)
        val tH = (h - inset * 2f).coerceAtLeast(2f)
        val innerPad = min(tW, tH) * 0.075f
        val span = ((if (isHorizontal) tW else tH) - innerPad * 2f).coerceAtLeast(3f)
        val crossSpan = (if (isHorizontal) tH else tW).coerceAtLeast(2f) * 0.90f
        val slotLen = span / 3f
        val slop = shortSide * 0.055f

        fun rawPosAt(px: Float, py: Float): Float {
            val coord = if (isHorizontal) px - (inset + innerPad) else py - (inset + innerPad)
            return ((coord / slotLen) - 0.5f)
        }

        fun applyRubberBand(raw: Float): Pair<Float, Float> {
            return when {
                raw < 0f -> {
                    val excess = -raw
                    val damped = -0.26f * (1f - exp(-excess * 2.4f))
                    damped to (damped / 0.26f).coerceIn(-1f, 0f)
                }
                raw > 2f -> {
                    val excess = raw - 2f
                    val damped = 2f + 0.26f * (1f - exp(-excess * 2.4f))
                    damped to ((damped - 2f) / 0.26f).coerceIn(0f, 1f)
                }
                else -> raw to 0f
            }
        }

        when (actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                onInteractionStart?.invoke()
                snapAnimator?.cancel()
                dndCoverAnimator?.cancel()
                isDragging = true
                hasDragged = false
                dragAxis = DragAxis.NONE
                pullDismissArmed = false
                dndThresholdCrossed = false
                downX = x
                downY = y
                lastMoveX = x
                lastMoveY = y
                crossPivot = if (isHorizontal) y else x
                primaryPivot = if (isHorizontal) x else y
                downPos = thumbPos
                lastTouchPos = rawPosAt(x, y)
                lastDetent = thumbPos.roundToInt().coerceIn(0, 2)
                if (!dndEnabled) {
                    animateLiftTo(1f)
                }
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!isDragging) return false
                parent?.requestDisallowInterceptTouchEvent(true)
                val primaryDelta = if (isHorizontal) x - downX else y - downY
                val crossDelta = if (isHorizontal) y - downY else x - downX

                if (dragAxis == DragAxis.NONE) {
                    if (abs(primaryDelta) > slop || abs(crossDelta) > slop) {
                        hasDragged = true
                        val crossRatio = if (dndEnabled) 0.85f else 1.15f
                        if (abs(crossDelta) > abs(primaryDelta) * crossRatio) {
                            dragAxis = DragAxis.CROSS
                            dndSwipeDir = if (crossDelta >= 0f) 1 else -1
                            dndPeeling = dndEnabled
                            animateLiftTo(0f)
                        } else {
                            dragAxis = DragAxis.PRIMARY
                        }
                    }
                }

                val deltaPrimary = if (isHorizontal) x - lastMoveX else y - lastMoveY
                val deltaCross = if (isHorizontal) y - lastMoveY else x - lastMoveX
                val stepPrimary = abs(deltaPrimary)
                val stepCross = abs(deltaCross)
                val curPrimary = if (isHorizontal) x else y
                val curCross = if (isHorizontal) y else x
                lastMoveX = x
                lastMoveY = y

                // Bidirectional fluid axis switching without lifting:
                // 1) PRIMARY -> CROSS: curve sideways to pull or peel the DND cover.
                if (dragAxis == DragAxis.PRIMARY) {
                    if (stepPrimary > stepCross * 1.15f) {
                        crossPivot = curCross
                    }
                    val crossShift = curCross - crossPivot
                    if (abs(crossShift) >= shortSide * 0.20f && stepCross >= stepPrimary * 0.85f) {
                        dragAxis = DragAxis.CROSS
                        dndCoverAnimator?.cancel()
                        dndSwipeDir = if (crossShift >= 0f) 1 else -1
                        dndPeeling = dndEnabled
                        dndThresholdCrossed = false
                        primaryPivot = curPrimary
                        pullDismissArmed = false
                        animateLiftTo(0f)
                        onRubberBandChange?.invoke(0f, 0f)
                        if (!dndEnabled) {
                            animateSnapTo(selectedMode.index.toFloat())
                        }
                        // Seed initial progress smoothly from the turn displacement.
                        val seedFrac = (abs(crossShift) / crossSpan).coerceIn(0f, 1f)
                        dndCoverProgress = if (dndPeeling) (1f - seedFrac).coerceIn(0f, 1f) else seedFrac
                    }
                } else if (dragAxis == DragAxis.CROSS) {
                    // 2) CROSS -> PRIMARY: once the DND cover is pulled back off (<= 15%) or an
                    //    uncommitted partial pull (< 45%) turns along the slider, seamlessly resume sliding.
                    if (stepCross > stepPrimary * 1.15f) {
                        primaryPivot = curPrimary
                    }
                    val primaryShift = curPrimary - primaryPivot
                    val canReturnToSlider = dndCoverProgress <= 0.15f || (!dndPeeling && dndCoverProgress < 0.45f)
                    if (canReturnToSlider &&
                        abs(primaryShift) >= shortSide * 0.18f &&
                        stepPrimary >= stepCross * 0.85f
                    ) {
                        if (dndEnabled) {
                            dndEnabled = false
                            onDndChanged?.invoke(false)
                        }
                        dndPeeling = false
                        animateDndCoverTo(0f)
                        dragAxis = DragAxis.PRIMARY
                        snapAnimator?.cancel()
                        crossPivot = curCross
                        lastTouchPos = rawPosAt(x, y)
                        lastDetent = selectedMode.index
                        animateLiftTo(1f)
                    }
                }

                when (dragAxis) {
                    DragAxis.NONE -> Unit

                    DragAxis.CROSS -> {
                        // Incremental cross-axis tracking: zero dead-zone when reversing after overshoot.
                        val signedStep = deltaCross * dndSwipeDir
                        if (!dndPeeling) {
                            dndCoverProgress = (dndCoverProgress + signedStep / crossSpan).coerceIn(0f, 1f)
                            val crossed = dndCoverProgress >= 0.45f
                            if (crossed != dndThresholdCrossed) {
                                dndThresholdCrossed = crossed
                                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                        } else {
                            dndCoverProgress = (dndCoverProgress - signedStep / crossSpan).coerceIn(0f, 1f)
                            val crossed = dndCoverProgress <= 0.55f
                            if (crossed != dndThresholdCrossed) {
                                dndThresholdCrossed = crossed
                                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                        }
                        invalidate()
                    }

                    DragAxis.PRIMARY -> {
                        if (dndEnabled) {
                            // While DND curtain is active, allow gentle pull-to-dismiss wiggle
                            // without changing the ringer mode hidden underneath.
                            val rawFrac = (primaryDelta / (span * 0.85f))
                            val band = (rawFrac.sign * (1f - exp(-abs(rawFrac) * 1.8f))).coerceIn(-1f, 1f)
                            val armed = abs(primaryDelta) >= span * 0.55f
                            if (armed && !pullDismissArmed && onPullDismiss != null) {
                                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                            pullDismissArmed = armed
                            onRubberBandChange?.invoke(band, abs(band))
                        } else {
                            val currentRaw = rawPosAt(x, y)
                            val velocityPull = ((currentRaw - lastTouchPos) * 2.8f).coerceIn(-0.6f, 0.6f)
                            lastTouchPos = currentRaw

                            val excess = when {
                                currentRaw < 0f -> -currentRaw
                                currentRaw > 2f -> currentRaw - 2f
                                else -> 0f
                            }
                            val armed = excess >= 0.65f
                            if (armed && !pullDismissArmed && onPullDismiss != null) {
                                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            }
                            pullDismissArmed = armed

                            val (dampedPos, overscrollStretch) = applyRubberBand(currentRaw)
                            thumbPos = dampedPos
                            pullStretch = if (overscrollStretch != 0f) overscrollStretch else velocityPull
                            onRubberBandChange?.invoke(overscrollStretch, abs(overscrollStretch))

                            val nearest = dampedPos.roundToInt().coerceIn(0, 2)
                            if (nearest != lastDetent) {
                                lastDetent = nearest
                                val nextMode = RingerMode.fromIndex(nearest)
                                if (nextMode != selectedMode) {
                                    selectedMode = nextMode
                                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                    triggerIconAnimation(nextMode)
                                    onModeChanged?.invoke(nextMode)
                                }
                            }
                            invalidate()
                        }
                    }
                }
                return true
            }

            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL,
                -> {
                if (!isDragging) return false
                isDragging = false
                val axis = dragAxis
                dragAxis = DragAxis.NONE
                val cancelled = actionMasked == MotionEvent.ACTION_CANCEL
                val shouldDismiss = !cancelled &&
                    hasDragged &&
                    pullDismissArmed &&
                    onPullDismiss != null
                pullDismissArmed = false
                parent?.requestDisallowInterceptTouchEvent(false)

                if (axis == DragAxis.CROSS) {
                    val targetDnd = when {
                        cancelled -> dndEnabled
                        !dndPeeling -> dndCoverProgress >= 0.45f
                        else -> dndCoverProgress > 0.55f
                    }
                    val changed = targetDnd != dndEnabled
                    dndEnabled = targetDnd
                    animateDndCoverTo(if (targetDnd) 1f else 0f)
                    if (changed) {
                        if (targetDnd) triggerMoonAnimation()
                        onDndChanged?.invoke(targetDnd)
                    }
                    onInteractionEnd?.invoke()
                    return true
                }

                if (dndEnabled) {
                    if (shouldDismiss) {
                        onRubberBandChange?.invoke(0f, 0f)
                        onPullDismiss?.invoke()
                    } else {
                        if (!hasDragged && !cancelled) {
                            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                            triggerMoonAnimation()
                        }
                        onRubberBandChange?.invoke(0f, 0f)
                        onInteractionEnd?.invoke()
                    }
                    return true
                }

                val targetIdx = if (!hasDragged) {
                    rawPosAt(x, y).roundToInt().coerceIn(0, 2)
                } else {
                    thumbPos.roundToInt().coerceIn(0, 2)
                }
                val nextMode = RingerMode.fromIndex(targetIdx)
                if (nextMode != selectedMode) {
                    selectedMode = nextMode
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    triggerIconAnimation(nextMode)
                    onModeChanged?.invoke(nextMode)
                } else if (!hasDragged) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    triggerIconAnimation(nextMode)
                }
                animateLiftTo(0f)
                if (shouldDismiss) {
                    onRubberBandChange?.invoke(0f, 0f)
                    onPullDismiss?.invoke()
                } else {
                    animateSnapTo(targetIdx.toFloat())
                    onInteractionEnd?.invoke()
                }
                return true
            }
        }
        return false
    }

    private fun animateDndCoverTo(target: Float) {
        dndCoverAnimator?.cancel()
        val start = dndCoverProgress
        if (abs(start - target) < 0.005f) {
            dndCoverProgress = target
            if (target == 0f || target == 1f) dndPeeling = false
            invalidate()
            return
        }
        dndCoverAnimator = ValueAnimator.ofFloat(start, target).apply {
            duration = 280L
            interpolator = PathInterpolator(0.22f, 1.0f, 0.36f, 1.0f)
            addUpdateListener { anim ->
                dndCoverProgress = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun triggerMoonAnimation() {
        moonAnimator?.cancel()
        moonAnimProgress = 0f
        moonAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 360L
            interpolator = PathInterpolator(0.2f, 1.0f, 0.3f, 1.0f)
            addUpdateListener { anim ->
                moonAnimProgress = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun animateLiftTo(target: Float) {
        liftAnimator?.cancel()
        val start = touchLift
        if (abs(start - target) < 0.01f) {
            touchLift = target
            invalidate()
            return
        }
        liftAnimator = ValueAnimator.ofFloat(start, target).apply {
            duration = if (target > start) 110L else 220L
            interpolator = OvershootInterpolator(1.3f)
            addUpdateListener { anim ->
                touchLift = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun animateSnapTo(targetPos: Float) {
        snapAnimator?.cancel()
        val startPos = thumbPos
        val startStretch = pullStretch
        val startBand = when {
            startPos < 0f -> startPos / 0.26f
            startPos > 2f -> (startPos - 2f) / 0.26f
            else -> 0f
        }
        snapAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 340L
            interpolator = OvershootInterpolator(1.6f)
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                thumbPos = startPos + (targetPos - startPos) * f
                pullStretch = startStretch * (1f - f).coerceAtLeast(0f)
                val band = startBand * (1f - f).coerceAtLeast(0f)
                onRubberBandChange?.invoke(band, abs(band))
                invalidate()
            }
            start()
        }
    }

    private fun triggerIconAnimation(mode: RingerMode) {
        iconAnimator?.cancel()
        animatedMode = mode
        iconAnimProgress = 0f
        iconAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 440L
            addUpdateListener { anim ->
                iconAnimProgress = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun lerpColor(start: Int, end: Int, fraction: Float): Int {
        val f = fraction.coerceIn(0f, 1f)
        val a = (Color.alpha(start) + (Color.alpha(end) - Color.alpha(start)) * f).roundToInt()
        val r = (Color.red(start) + (Color.red(end) - Color.red(start)) * f).roundToInt()
        val g = (Color.green(start) + (Color.green(end) - Color.green(start)) * f).roundToInt()
        val b = (Color.blue(start) + (Color.blue(end) - Color.blue(start)) * f).roundToInt()
        return Color.argb(a, r, g, b)
    }

    private val shadeHsv = FloatArray(3)

    private fun shadeColor(color: Int, valueFactor: Float): Int {
        Color.colorToHSV(color, shadeHsv)
        shadeHsv[2] = (shadeHsv[2] * valueFactor).coerceIn(0f, 1f)
        return Color.HSVToColor(Color.alpha(color), shadeHsv)
    }

    private fun luminance(color: Int): Float =
        (0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)) / 255f

    private fun contrastingIconColor(bg: Int): Int =
        if (luminance(bg) > 0.55f) 0xE614161A.toInt() else Color.WHITE

    private companion object {
        val MASK_COLORS = intArrayOf(
            0xFF000000.toInt(), // 100% opaque
            0xD7000000.toInt(), // 84.4% smoothstep(0.75)
            0x80000000.toInt(), // 50%   smoothstep(0.50)
            0x28000000,         // 15.6% smoothstep(0.25)
            0x00000000,         // 0%    transparent
        )
        val MASK_STOPS = floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f)
    }
}
