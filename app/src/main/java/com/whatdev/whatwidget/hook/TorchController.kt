package com.whatdev.whatwidget.hook

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.whatdev.whatwidget.FlashlightBrightnessMode
import com.whatdev.whatwidget.WhatWidgetSpec.TAG
import io.github.libxposed.api.XposedModule
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Manages rear LED flashlight state, brightness strength, and tapping inside `com.android.systemui`.
 *
 * Uses `CameraManager` directly (SystemUI holds `android.permission.CAMERA` by default) so tapping
 * the 1x1 widget toggles or cycles brightness immediately on the lock screen without unlocking,
 * while `TorchCallback` keeps every placed widget synchronized with Quick Settings & system toggles.
 */
internal class TorchController(
    context: Context,
    private val module: XposedModule,
) {
    data class TorchState(val on: Boolean, val level: Int, val maxLevel: Int)

    private val main = Handler(Looper.getMainLooper())
    private val manager = context.getSystemService(CameraManager::class.java)
    private val listeners = CopyOnWriteArraySet<(TorchState) -> Unit>()

    @Volatile private var isTorchOn: Boolean = false
    @Volatile private var currentStrength: Int = 1
    @Volatile private var maxStrength: Int = 1
    @Volatile private var defaultStrength: Int = 1
    @Volatile private var lastTapUptimeMs: Long = 0L
    @Volatile private var torchCameraId: String? = null
    private var registered = false

    private val callback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            val target = resolveCameraId() ?: cameraId
            if (cameraId != target) return
            val level = if (enabled) queryCurrentStrength(cameraId) else 0
            if (isTorchOn != enabled || (enabled && currentStrength != level)) {
                isTorchOn = enabled
                if (enabled) {
                    currentStrength = level
                    if (lastTapUptimeMs == 0L) lastTapUptimeMs = SystemClock.uptimeMillis()
                } else {
                    lastTapUptimeMs = 0L
                }
                notifyListeners()
            }
        }

        override fun onTorchStrengthLevelChanged(cameraId: String, newStrengthLevel: Int) {
            val target = resolveCameraId() ?: cameraId
            if (cameraId != target) return
            if (currentStrength != newStrengthLevel) {
                currentStrength = newStrengthLevel
                notifyListeners()
            }
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            val target = resolveCameraId() ?: return
            if (cameraId == target && isTorchOn) {
                isTorchOn = false
                lastTapUptimeMs = 0L
                notifyListeners()
            }
        }
    }

    /** Registers a listener and returns a teardown lambda to call on view detach. */
    fun observe(listener: (TorchState) -> Unit): () -> Unit {
        listeners += listener
        ensureRegistered()
        listener(currentState())
        return {
            listeners -= listener
            if (listeners.isEmpty()) unregister()
        }
    }

    /** Handles a lock-screen widget tap according to the user's configured brightness mode. */
    fun onWidgetTap(
        mode: FlashlightBrightnessMode,
        cycleQuickOff: Boolean,
    ) {
        val mgr = manager ?: return
        val cameraId = resolveCameraId()
        if (cameraId == null) {
            module.log(Log.WARN, TAG, "No flash-capable camera found for flashlight widget")
            return
        }
        val max = maxStrength

        when (mode) {
            FlashlightBrightnessMode.SYSTEM -> {
                setTorchModeSafe(mgr, cameraId, !isTorchOn)
            }
            FlashlightBrightnessMode.CYCLE -> {
                if (max <= 1) {
                    setTorchModeSafe(mgr, cameraId, !isTorchOn)
                    return
                }
                val steps = cycleSteps(max)
                val now = SystemClock.uptimeMillis()
                if (!isTorchOn) {
                    lastTapUptimeMs = now
                    turnOnWithStrengthSafe(mgr, cameraId, steps.first())
                } else if (cycleQuickOff && lastTapUptimeMs > 0L && (now - lastTapUptimeMs) > QUICK_OFF_MS) {
                    lastTapUptimeMs = 0L
                    setTorchModeSafe(mgr, cameraId, false)
                } else {
                    val nextStep = steps.firstOrNull { it > currentStrength }
                    if (nextStep == null) {
                        lastTapUptimeMs = 0L
                        setTorchModeSafe(mgr, cameraId, false)
                    } else {
                        lastTapUptimeMs = now
                        turnOnWithStrengthSafe(mgr, cameraId, nextStep)
                    }
                }
            }
        }
    }

    fun close() {
        listeners.clear()
        unregister()
    }

    private fun setTorchModeSafe(mgr: CameraManager, cameraId: String, enabled: Boolean) {
        runCatching {
            mgr.setTorchMode(cameraId, enabled)
            isTorchOn = enabled
            if (enabled) {
                currentStrength = queryCurrentStrength(cameraId)
                lastTapUptimeMs = SystemClock.uptimeMillis()
            } else {
                lastTapUptimeMs = 0L
            }
            notifyListeners()
        }.onFailure { failure ->
            module.log(Log.WARN, TAG, "Could not set torch mode (cameraId=$cameraId, enabled=$enabled)", failure)
        }
    }

    private fun turnOnWithStrengthSafe(mgr: CameraManager, cameraId: String, level: Int) {
        runCatching {
            mgr.turnOnTorchWithStrengthLevel(cameraId, level)
            isTorchOn = true
            currentStrength = level
            notifyListeners()
        }.onFailure { failure ->
            module.log(Log.WARN, TAG, "Could not set torch strength (cameraId=$cameraId, level=$level)", failure)
            setTorchModeSafe(mgr, cameraId, true)
        }
    }

    private fun queryCurrentStrength(cameraId: String): Int {
        val mgr = manager ?: return defaultStrength
        return runCatching { mgr.getTorchStrengthLevel(cameraId) }
            .getOrDefault(defaultStrength)
            .coerceIn(1, maxStrength)
    }

    @Synchronized
    private fun ensureRegistered() {
        if (registered) return
        val mgr = manager ?: return
        resolveCameraId()
        registered = runCatching {
            mgr.registerTorchCallback(callback, main)
        }.onFailure {
            module.log(Log.WARN, TAG, "Could not register TorchCallback", it)
        }.isSuccess
    }

    @Synchronized
    private fun unregister() {
        if (!registered) return
        registered = false
        runCatching { manager?.unregisterTorchCallback(callback) }
    }

    private fun resolveCameraId(): String? {
        torchCameraId?.let { return it }
        val mgr = manager ?: return null
        val found = runCatching {
            val ids = mgr.cameraIdList
            ids.firstOrNull { id ->
                val chars = mgr.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: ids.firstOrNull { id ->
                mgr.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.onFailure {
            module.log(Log.WARN, TAG, "Could not query camera list for flashlight", it)
        }.getOrNull()

        if (found != null) {
            runCatching {
                val chars = mgr.getCameraCharacteristics(found)
                maxStrength = (chars.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1).coerceAtLeast(1)
                defaultStrength = (chars.get(CameraCharacteristics.FLASH_INFO_STRENGTH_DEFAULT_LEVEL) ?: 1)
                    .coerceIn(1, maxStrength)
                currentStrength = defaultStrength
            }
        }
        torchCameraId = found
        return found
    }

    private fun currentState(): TorchState = TorchState(
        on = isTorchOn,
        level = currentStrength.coerceIn(1, maxStrength),
        maxLevel = maxStrength,
    )

    private fun notifyListeners() {
        val state = currentState()
        for (listener in listeners) {
            runCatching { listener(state) }
        }
    }

    companion object {
        private const val QUICK_OFF_MS = 3_000L

        /** Discrete brightness steps for Cycle mode (exact 1..max when <=5, else 4 even steps). */
        fun cycleSteps(max: Int): List<Int> = when {
            max <= 1 -> listOf(1)
            max <= 5 -> (1..max).toList()
            else -> listOf(
                1,
                (max * 0.33f).toInt().coerceIn(2, max - 2),
                (max * 0.66f).toInt().coerceIn(2, max - 1),
                max,
            ).distinct()
        }
    }
}
