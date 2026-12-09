package com.whatdev.whatwidget.hook

import android.content.Context
import android.database.ContentObserver
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Display
import com.whatdev.whatwidget.WhatWidgetSpec.TAG
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Ref-counted screen brightness controller inside `com.android.systemui`.
 *
 * Uses Android's perceptual gamma curve (`BrightnessUtils`) so slider positions (`0f..1f`) feel
 * identical to ColorOS Control Center, syncing via `DisplayManager` + `Display.getBrightnessInfo()`
 * and writing smoothly via `setTemporaryBrightness` (drag) / `setBrightness` (commit).
 */
internal class BrightnessController(
    private val context: Context,
    private val module: XposedModule,
) {
    private val main = Handler(Looper.getMainLooper())
    private val displayManager = context.getSystemService(DisplayManager::class.java)
    private val listeners = CopyOnWriteArraySet<(Float) -> Unit>()

    @Volatile private var currentFraction: Float = 0.5f
    @Volatile private var minBrightness: Float = DEFAULT_MIN_LINEAR
    @Volatile private var maxBrightness: Float = DEFAULT_MAX_LINEAR
    @Volatile private var isDragging: Boolean = false
    private var registered = false

    private val getBrightnessInfoMethod: Method? by lazy {
        runCatching { Display::class.java.getMethod("getBrightnessInfo") }.getOrNull()
    }
    private val setTemporaryBrightnessMethod: Method? by lazy {
        runCatching {
            DisplayManager::class.java.getMethod(
                "setTemporaryBrightness",
                Int::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
            )
        }.getOrNull()
    }
    private val setBrightnessMethod: Method? by lazy {
        runCatching {
            DisplayManager::class.java.getMethod(
                "setBrightness",
                Int::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
            )
        }.getOrNull()
    }
    private val registerDisplayListenerWithFlagsMethod: Method? by lazy {
        runCatching {
            DisplayManager::class.java.getMethod(
                "registerDisplayListener",
                DisplayManager.DisplayListener::class.java,
                Handler::class.java,
                Long::class.javaPrimitiveType,
            )
        }.getOrNull()
    }

    private var infoFieldsResolved = false
    private var brightnessField: Field? = null
    private var minField: Field? = null
    private var maxField: Field? = null

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY && !isDragging) {
                refreshFromSystem()
            }
        }
    }

    private val settingsObserver = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) {
            if (!isDragging) refreshFromSystem()
        }
    }

    fun currentBrightness(): Float = currentFraction

    /** Reads the latest system brightness immediately and notifies observers if changed. */
    fun refreshNow(): Float {
        refreshFromSystem(forceNotify = true)
        return currentFraction
    }

    /** Subscribes [listener] to perceptual brightness updates (`0f..1f`) and returns unsubscribe. */
    fun observe(listener: (Float) -> Unit): () -> Unit {
        listeners += listener
        ensureRegistered()
        refreshFromSystem(forceNotify = false)
        listener(currentFraction)
        return {
            listeners -= listener
            if (listeners.isEmpty()) unregister()
        }
    }

    /** Called continuously while dragging the expanded brightness slider (`ACTION_MOVE`). */
    fun setTemporary(fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        isDragging = true
        val raw = sliderToRaw(clamped, minBrightness, maxBrightness)
        val dm = displayManager
        if (dm != null && setTemporaryBrightnessMethod != null) {
            runCatching {
                setTemporaryBrightnessMethod?.invoke(dm, Display.DEFAULT_DISPLAY, raw)
            }.onFailure {
                writeSettingsFallback(raw, clamped)
            }
        } else {
            writeSettingsFallback(raw, clamped)
        }
        updateAndNotify(clamped)
    }

    /** Called when releasing the slider (`ACTION_UP` / `ACTION_CANCEL`) to commit the level. */
    fun commit(fraction: Float) {
        val clamped = fraction.coerceIn(0f, 1f)
        isDragging = false
        val raw = sliderToRaw(clamped, minBrightness, maxBrightness)
        val dm = displayManager
        val committed = if (dm != null && setBrightnessMethod != null) {
            runCatching {
                setBrightnessMethod?.invoke(dm, Display.DEFAULT_DISPLAY, raw)
            }.onFailure {
                module.log(Log.WARN, TAG, "DisplayManager.setBrightness failed; using Settings fallback", it)
            }.isSuccess
        } else {
            false
        }
        if (!committed) {
            writeSettingsFallback(raw, clamped)
        }
        updateAndNotify(clamped)
    }

    fun close() {
        listeners.clear()
        unregister()
    }

    @Synchronized
    private fun ensureRegistered() {
        if (registered) return
        registered = true
        val dm = displayManager
        if (dm != null) {
            val registeredWithFlags = registerDisplayListenerWithFlagsMethod?.let { m ->
                runCatching { m.invoke(dm, displayListener, main, EVENT_FLAG_DISPLAY_BRIGHTNESS) }.isSuccess
            } ?: false
            if (!registeredWithFlags) {
                runCatching { dm.registerDisplayListener(displayListener, main) }
            }
        }
        runCatching {
            val cr = context.contentResolver
            cr.registerContentObserver(
                Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),
                false,
                settingsObserver,
            )
            cr.registerContentObserver(
                Settings.System.getUriFor(KEY_SCREEN_BRIGHTNESS_FLOAT),
                false,
                settingsObserver,
            )
        }
        refreshFromSystem(forceNotify = false)
    }

    @Synchronized
    private fun unregister() {
        if (!registered) return
        registered = false
        runCatching { displayManager?.unregisterDisplayListener(displayListener) }
        runCatching { context.contentResolver.unregisterContentObserver(settingsObserver) }
    }

    private fun refreshFromSystem(forceNotify: Boolean = true) {
        val read = readBrightnessFraction()
        if (forceNotify) {
            updateAndNotify(read)
        } else {
            currentFraction = read
        }
    }

    private fun readBrightnessFraction(): Float {
        // 1. Display.getBrightnessInfo() — preserves hardware scale (e.g. ColorOS 2..4095 or AOSP 0..1).
        runCatching {
            val display = displayManager?.getDisplay(Display.DEFAULT_DISPLAY) ?: return@runCatching
            val info = getBrightnessInfoMethod?.invoke(display) ?: return@runCatching
            if (!infoFieldsResolved) {
                infoFieldsResolved = true
                val cls = info.javaClass
                brightnessField = runCatching { cls.getField("brightness") }.getOrNull()
                minField = runCatching { cls.getField("brightnessMinimum") }.getOrNull()
                    ?: runCatching { cls.getField("brightnessMin") }.getOrNull()
                maxField = runCatching { cls.getField("brightnessMaximum") }.getOrNull()
                    ?: runCatching { cls.getField("brightnessMax") }.getOrNull()
            }
            val raw = (brightnessField?.get(info) as? Float) ?: Float.NaN
            val lo = (minField?.get(info) as? Float)?.takeIf { it.isFinite() && it >= 0f } ?: DEFAULT_MIN_LINEAR
            val hi = (maxField?.get(info) as? Float)?.takeIf { it.isFinite() && it > lo } ?: DEFAULT_MAX_LINEAR
            minBrightness = lo
            maxBrightness = hi
            if (raw.isFinite() && raw >= 0f) {
                return rawToSlider(raw, lo, hi)
            }
        }

        // 2. Settings.System screen_brightness_float fallback.
        val cr = context.contentResolver
        val floatVal = runCatching {
            Settings.System.getFloat(cr, KEY_SCREEN_BRIGHTNESS_FLOAT, Float.NaN)
        }.getOrDefault(Float.NaN)
        if (floatVal.isFinite() && floatVal >= 0f) {
            return rawToSlider(floatVal, minBrightness, maxBrightness)
        }

        // 3. Settings.System SCREEN_BRIGHTNESS integer fallback (supports both 0..255 and ColorOS 2..4095).
        val intVal = runCatching {
            Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, -1)
        }.getOrDefault(-1)
        if (intVal >= 0) {
            val hi = if (maxBrightness > 1.5f) maxBrightness else if (intVal > 255) 4095f else 255f
            val lo = if (maxBrightness > 1.5f) minBrightness else 0f
            return ((intVal.toFloat() - lo) / (hi - lo)).coerceIn(0f, 1f)
        }
        return currentFraction
    }

    private fun writeSettingsFallback(raw: Float, sliderFraction: Float) {
        val cr = context.contentResolver
        if (maxBrightness <= 1.5f) {
            runCatching { Settings.System.putFloat(cr, KEY_SCREEN_BRIGHTNESS_FLOAT, raw) }
            runCatching {
                Settings.System.putInt(
                    cr,
                    Settings.System.SCREEN_BRIGHTNESS,
                    (sliderFraction * 255f).roundToInt().coerceIn(1, 255),
                )
            }
        } else {
            runCatching {
                Settings.System.putInt(
                    cr,
                    Settings.System.SCREEN_BRIGHTNESS,
                    raw.roundToInt().coerceIn(minBrightness.roundToInt(), maxBrightness.roundToInt()),
                )
            }
        }
    }

    private fun updateAndNotify(next: Float) {
        if (abs(currentFraction - next) < 0.002f) return
        currentFraction = next
        if (Looper.myLooper() == Looper.getMainLooper()) {
            listeners.forEach { runCatching { it(next) } }
        } else {
            main.post { listeners.forEach { runCatching { it(next) } } }
        }
    }

    companion object {
        private const val EVENT_FLAG_DISPLAY_BRIGHTNESS = 1L shl 3
        private const val KEY_SCREEN_BRIGHTNESS_FLOAT = "screen_brightness_float"
        private const val DEFAULT_MIN_LINEAR = 0.001f
        private const val DEFAULT_MAX_LINEAR = 1f

        // AOSP BrightnessUtils perceptual HLG gamma curve constants.
        private const val R = 0.5f
        private const val A = 0.17883277f
        private const val B = 0.28466892f
        private const val C = 0.55991073f

        /**
         * Maps raw `BrightnessInfo.brightness` to slider fraction `0f..1f`.
         * ColorOS/Oplus displays report an already-perceptual multi-bit range (`2..4095` / `2..8191`),
         * while stock AOSP displays report a linear `0..1` range requiring the HLG gamma curve.
         */
        fun rawToSlider(value: Float, min: Float, max: Float): Float {
            if (max <= min) return 0.5f
            if (max > 1.5f) {
                return ((value - min) / (max - min)).coerceIn(0f, 1f)
            }
            val norm = (((value - min) / (max - min)).coerceIn(0f, 1f)) * 12f
            val gamma = if (norm <= 1f) {
                sqrt(norm) * R
            } else {
                A * ln(norm - B) + C
            }
            return gamma.coerceIn(0f, 1f)
        }

        fun sliderToRaw(slider: Float, min: Float, max: Float): Float {
            if (max <= min) return min
            val s = slider.coerceIn(0f, 1f)
            if (max > 1.5f) {
                return (min + (max - min) * s).roundToInt().toFloat().coerceIn(min, max)
            }
            val norm = if (s <= R) {
                val ratio = s / R
                ratio * ratio
            } else {
                exp((s - C) / A) + B
            }
            val fraction = (norm / 12f).coerceIn(0f, 1f)
            return (min + (max - min) * fraction).coerceIn(min, max)
        }
    }
}
