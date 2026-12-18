package com.whatdev.whatwidget.hook

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.whatdev.whatwidget.RingerMode
import com.whatdev.whatwidget.WhatWidgetSpec.TAG
import java.lang.reflect.Method
import java.util.concurrent.CopyOnWriteArraySet

internal data class RingerSnapshot(
    val mode: RingerMode,
    val dndEnabled: Boolean,
)

/**
 * Ref-counted live ringer mode & Do Not Disturb observer/setter inside `com.android.systemui`.
 *
 * Uses `AudioManager.getRingerModeInternal()` / `setRingerModeInternal()` (with public `ringerMode`
 * fallback) and `NotificationManager.setInterruptionFilter()` so switching between **Sound**,
 * **Vibrate**, **Silent**, and **Do Not Disturb** works directly on the lock screen without unlocking
 * and stays in sync with ColorOS Control Center & Alert Slider.
 */
internal class RingerModeController(
    private val hostContext: Context,
) {
    private val audioManager: AudioManager? = hostContext.getSystemService(AudioManager::class.java)
    private val notificationManager: NotificationManager? =
        hostContext.getSystemService(NotificationManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<(RingerSnapshot) -> Unit>()

    private val getRingerInternalMethod: Method? = runCatching {
        AudioManager::class.java.getMethod("getRingerModeInternal")
    }.getOrNull()
    private val setRingerInternalMethod: Method? = runCatching {
        AudioManager::class.java.getMethod("setRingerModeInternal", Int::class.javaPrimitiveType)
    }.getOrNull()

    @Volatile
    private var cachedSnapshot: RingerSnapshot = readSnapshot()
    private var receiverRegistered = false

    private val ringerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshNow()
        }
    }

    fun currentSnapshot(): RingerSnapshot = cachedSnapshot

    fun refreshNow(): RingerSnapshot {
        val fresh = readSnapshot()
        if (fresh != cachedSnapshot) {
            cachedSnapshot = fresh
            notifyListeners(fresh)
        }
        return fresh
    }

    fun observe(listener: (RingerSnapshot) -> Unit): () -> Unit {
        listeners.add(listener)
        if (listeners.size == 1) {
            registerReceiver()
        }
        val current = refreshNow()
        mainHandler.post { if (listener in listeners) listener(current) }
        return {
            listeners.remove(listener)
            if (listeners.isEmpty()) {
                unregisterReceiver()
            }
        }
    }

    fun setMode(mode: RingerMode) {
        val am = audioManager ?: return
        val raw = when (mode) {
            RingerMode.SOUND -> AudioManager.RINGER_MODE_NORMAL
            RingerMode.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
            RingerMode.SILENT -> AudioManager.RINGER_MODE_SILENT
        }
        runCatching {
            val setter = setRingerInternalMethod
            if (setter != null) {
                setter.invoke(am, raw)
            } else {
                am.ringerMode = raw
            }
        }.onFailure {
            runCatching { am.ringerMode = raw }.onFailure { fallbackErr ->
                Log.w(TAG, "RingerModeController: failed to set $mode", fallbackErr)
            }
        }
        val next = cachedSnapshot.copy(mode = mode)
        if (cachedSnapshot != next) {
            cachedSnapshot = next
            notifyListeners(next)
        }
    }

    fun setDndEnabled(enabled: Boolean) {
        val nm = notificationManager ?: return
        val filter = if (enabled) {
            NotificationManager.INTERRUPTION_FILTER_PRIORITY
        } else {
            NotificationManager.INTERRUPTION_FILTER_ALL
        }
        runCatching {
            nm.setInterruptionFilter(filter)
        }.onFailure {
            Log.w(TAG, "RingerModeController: failed to set DND=$enabled", it)
        }
        val next = cachedSnapshot.copy(dndEnabled = enabled)
        if (cachedSnapshot != next) {
            cachedSnapshot = next
            notifyListeners(next)
        }
    }

    fun close() {
        listeners.clear()
        unregisterReceiver()
    }

    private fun readSnapshot(): RingerSnapshot = RingerSnapshot(
        mode = readRingerMode(),
        dndEnabled = readDndEnabled(),
    )

    private fun readRingerMode(): RingerMode {
        val am = audioManager ?: return RingerMode.SOUND
        val raw = runCatching {
            (getRingerInternalMethod?.invoke(am) as? Int) ?: am.ringerMode
        }.getOrElse {
            runCatching { am.ringerMode }.getOrDefault(AudioManager.RINGER_MODE_NORMAL)
        }
        return when (raw) {
            AudioManager.RINGER_MODE_SILENT -> RingerMode.SILENT
            AudioManager.RINGER_MODE_VIBRATE -> RingerMode.VIBRATE
            else -> RingerMode.SOUND
        }
    }

    private fun readDndEnabled(): Boolean {
        val nm = notificationManager ?: return false
        val filter = runCatching { nm.currentInterruptionFilter }
            .getOrDefault(NotificationManager.INTERRUPTION_FILTER_ALL)
        return filter != NotificationManager.INTERRUPTION_FILTER_ALL &&
            filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }

    private fun registerReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            addAction(ACTION_INTERNAL_RINGER_MODE_CHANGED)
            addAction(NotificationManager.ACTION_INTERRUPTION_FILTER_CHANGED)
        }
        runCatching {
            hostContext.registerReceiver(ringerReceiver, filter, Context.RECEIVER_EXPORTED)
            receiverRegistered = true
        }.onFailure {
            Log.w(TAG, "RingerModeController: failed to register receiver", it)
        }
    }

    private fun unregisterReceiver() {
        if (!receiverRegistered) return
        runCatching { hostContext.unregisterReceiver(ringerReceiver) }
        receiverRegistered = false
    }

    private fun notifyListeners(snapshot: RingerSnapshot) {
        mainHandler.post {
            for (listener in listeners) {
                listener(snapshot)
            }
        }
    }

    private companion object {
        const val ACTION_INTERNAL_RINGER_MODE_CHANGED = "android.media.INTERNAL_RINGER_MODE_CHANGED_ACTION"
    }
}
