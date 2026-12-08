package com.whatdev.whatwidget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import java.io.Closeable
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.roundToInt

/**
 * Ref-counted observer for live battery level, charging state, and the phone's own OS-calculated
 * discharge time remaining / charge time until full.
 *
 * Uses zero DIY drain estimation — reads directly from Android's `EnhancedEstimates` (in SystemUI),
 * `IBatteryStats` (`BatteryStatsService`), `BatteryStatsManager` (`BatteryUsageStats`), and
 * `BatteryManager.computeChargeTimeRemaining()`.
 */
internal object BatteryTimeMonitor {
    private const val REFRESH_INTERVAL_MS = 60_000L

    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<(BatterySnapshot) -> Unit>()
    private val lock = Any()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var lastBatteryIntent: Intent? = null

    @Volatile
    private var lastSnapshot: BatterySnapshot? = null

    private var workerHandler: Handler? = null
    private var receiverRegistered = false
    private var polling = false

    // Cached reflection handles & process permission flags (accessed on workerHandler)
    private var iBatteryStatsChecked = false
    private var iBatteryStatsInstance: Any? = null
    private var computeDischargeMethod: Method? = null
    private var computeChargeMethod: Method? = null
    private var dischargePermissionDenied = false
    private var enhancedEstimatesChecked = false
    private var enhancedEstimatesInstance: Any? = null
    private var isEnhancedEnabledMethod: Method? = null
    private var getEstimateMethod: Method? = null

    private data class EstimateQueryResult(
        val millis: Long?,
        val denied: Boolean = false,
    )

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BATTERY_CHANGED) {
                lastBatteryIntent = intent
            }
            triggerRefresh()
        }
    }

    private val pollRunnable = object : Runnable {
        override fun run() {
            val ctx = appContext ?: return
            val snapshot = readSnapshot(ctx)
            publishSnapshot(snapshot)
            synchronized(lock) {
                if (polling && listeners.isNotEmpty()) {
                    workerHandler?.removeCallbacks(this)
                    workerHandler?.postDelayed(this, REFRESH_INTERVAL_MS)
                } else {
                    polling = false
                }
            }
        }
    }

    /**
     * Subscribes [listener] on the main thread while a Battery Time card is attached & visible.
     * Unregisters receivers and stops periodic refreshes as soon as the last observer detaches.
     */
    fun observe(context: Context, listener: (BatterySnapshot) -> Unit): () -> Unit {
        val ctx = context.applicationContext ?: context
        appContext = ctx
        listeners.add(listener)
        lastSnapshot?.let { cached ->
            if (Looper.myLooper() == Looper.getMainLooper()) {
                listener(cached)
            } else {
                mainHandler.post { if (listener in listeners) listener(cached) }
            }
        }
        synchronized(lock) {
            val handler = ensureWorkerLocked()
            if (!receiverRegistered) {
                val filter = IntentFilter().apply {
                    addAction(Intent.ACTION_BATTERY_CHANGED)
                    addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                }
                val sticky = runCatching { ctx.registerReceiver(batteryReceiver, filter) }.getOrNull()
                if (sticky != null) lastBatteryIntent = sticky
                receiverRegistered = true
            }
            if (!polling) {
                polling = true
                handler.removeCallbacks(pollRunnable)
                handler.post(pollRunnable)
            }
        }
        return {
            listeners.remove(listener)
            synchronized(lock) {
                if (listeners.isEmpty()) {
                    polling = false
                    workerHandler?.removeCallbacks(pollRunnable)
                    if (receiverRegistered) {
                        runCatching { appContext?.unregisterReceiver(batteryReceiver) }
                        receiverRegistered = false
                    }
                }
            }
        }
    }

    /** Performs a single non-blocking snapshot read (used for static Always-On Display cards). */
    fun sampleOnce(context: Context, callback: (BatterySnapshot) -> Unit) {
        val ctx = context.applicationContext ?: context
        appContext = ctx
        lastSnapshot?.let { cached ->
            if (Looper.myLooper() == Looper.getMainLooper()) {
                callback(cached)
            } else {
                mainHandler.post { callback(cached) }
            }
        }
        val handler = synchronized(lock) { ensureWorkerLocked() }
        handler.post {
            val snapshot = readSnapshot(ctx)
            lastSnapshot = snapshot
            mainHandler.post { callback(snapshot) }
        }
    }

    private fun triggerRefresh() {
        synchronized(lock) {
            if (!polling || listeners.isEmpty()) return
            val handler = ensureWorkerLocked()
            handler.removeCallbacks(pollRunnable)
            handler.post(pollRunnable)
        }
    }

    private fun publishSnapshot(snapshot: BatterySnapshot) {
        val changed = snapshot != lastSnapshot
        lastSnapshot = snapshot
        if (changed) {
            mainHandler.post {
                for (listener in listeners) {
                    listener(snapshot)
                }
            }
        }
    }

    private fun ensureWorkerLocked(): Handler {
        workerHandler?.let { return it }
        val thread = HandlerThread("WhatWidget-Battery", Thread.MIN_PRIORITY).apply {
            isDaemon = true
            start()
        }
        return Handler(thread.looper).also { workerHandler = it }
    }

    private fun readSnapshot(context: Context): BatterySnapshot {
        val bm = context.getSystemService(BatteryManager::class.java)
        val pm = context.getSystemService(PowerManager::class.java)

        val intent = lastBatteryIntent
            ?: runCatching { context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }.getOrNull()
                ?.also { lastBatteryIntent = it }

        val rawLevel = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val rawScale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val levelPercent = if (rawLevel >= 0 && rawScale > 0) {
            ((rawLevel * 100f) / rawScale.toFloat()).roundToInt().coerceIn(0, 100)
        } else {
            (bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 0).coerceIn(0, 100)
        }

        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            ?: BatteryManager.BATTERY_STATUS_UNKNOWN
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val isPlugged = plugged != 0
        val isFull = status == BatteryManager.BATTERY_STATUS_FULL || (isPlugged && levelPercent >= 100)
        val isCharging = !isFull && (status == BatteryManager.BATTERY_STATUS_CHARGING || isPlugged)
        val isPowerSave = runCatching { pm?.isPowerSaveMode == true }.getOrDefault(false)

        val estimate = when {
            isFull -> EstimateQueryResult(millis = null, denied = false)
            isCharging -> queryChargeRemainingMs(context, bm)
            else -> queryDischargeRemainingMs(context)
        }

        return BatterySnapshot(
            levelPercent = levelPercent,
            isCharging = isCharging,
            isPlugged = isPlugged,
            isFull = isFull,
            isPowerSave = isPowerSave,
            remainingMs = estimate.millis,
            permissionDenied = estimate.denied,
        )
    }

    private fun queryChargeRemainingMs(context: Context, bm: BatteryManager?): EstimateQueryResult {
        // 1. Public BatteryManager API (works across all apps & system processes).
        val publicChargeMs = runCatching { bm?.computeChargeTimeRemaining() }.getOrNull()
        if (publicChargeMs != null && publicChargeMs > 0L) {
            return EstimateQueryResult(millis = publicChargeMs)
        }

        // 2. Direct IBatteryStats binder fallback.
        val binderRes = queryIBatteryStats(charging = true)
        if (binderRes.millis != null && binderRes.millis > 0L) {
            return binderRes
        }

        // 3. BatteryStatsManager / BatteryUsageStats fallback.
        val usageRes = queryBatteryUsageStats(context, charging = true)
        if (usageRes.millis != null && usageRes.millis > 0L) {
            return usageRes
        }

        return EstimateQueryResult(millis = null, denied = false)
    }

    private fun queryDischargeRemainingMs(context: Context): EstimateQueryResult {
        if (dischargePermissionDenied) {
            return EstimateQueryResult(millis = null, denied = true)
        }

        // 1. SystemUI EnhancedEstimates (ML/OEM estimate used by SystemUI when enabled).
        val enhancedMs = querySystemUiEnhancedEstimate(context)
        if (enhancedMs != null && enhancedMs > 0L) {
            return EstimateQueryResult(millis = enhancedMs)
        }

        // 2. Direct IBatteryStats.computeBatteryTimeRemaining() (fast Binder read in ms).
        val binderRes = queryIBatteryStats(charging = false)
        if (binderRes.millis != null && binderRes.millis > 0L) {
            return binderRes
        }

        // 3. BatteryStatsManager.getBatteryUsageStats().getBatteryTimeRemainingMs().
        val usageRes = queryBatteryUsageStats(context, charging = false)
        if (usageRes.millis != null && usageRes.millis > 0L) {
            return usageRes
        }

        val denied = binderRes.denied || usageRes.denied
        if (denied) {
            dischargePermissionDenied = true
        }
        return EstimateQueryResult(millis = null, denied = denied)
    }

    private fun querySystemUiEnhancedEstimate(context: Context): Long? {
        if (!enhancedEstimatesChecked) {
            enhancedEstimatesChecked = true
            runCatching {
                val loader = context.classLoader ?: return@runCatching
                val eeClass = Class.forName("com.android.systemui.power.EnhancedEstimates", false, loader)
                val depClass = Class.forName("com.android.systemui.Dependency", false, loader)
                val instance = runCatching {
                    val sDep = depClass.getDeclaredField("sDependency").apply { isAccessible = true }.get(null)
                    if (sDep != null) {
                        depClass.getMethod("getDependencyInner", Any::class.java).invoke(sDep, eeClass)
                    } else {
                        null
                    }
                }.getOrNull() ?: runCatching {
                    depClass.getMethod("get", Class::class.java).invoke(null, eeClass)
                }.getOrNull()

                if (instance != null) {
                    enhancedEstimatesInstance = instance
                    isEnhancedEnabledMethod = eeClass.getMethod("isEnhancedNotificationEnabled")
                    getEstimateMethod = eeClass.getMethod("getEstimate")
                }
            }
        }
        val instance = enhancedEstimatesInstance ?: return null
        val enabledMethod = isEnhancedEnabledMethod ?: return null
        val estimateMethod = getEstimateMethod ?: return null
        return runCatching {
            val enabled = enabledMethod.invoke(instance) as? Boolean ?: false
            if (!enabled) return@runCatching null
            val estimate = estimateMethod.invoke(instance) ?: return@runCatching null
            val millis = estimate.javaClass.getMethod("getEstimateMillis").invoke(estimate) as? Long
            millis?.takeIf { it > 0L }
        }.getOrNull()
    }

    private fun queryIBatteryStats(charging: Boolean): EstimateQueryResult {
        if (!iBatteryStatsChecked) {
            iBatteryStatsChecked = true
            runCatching {
                val smClass = Class.forName("android.os.ServiceManager")
                val binder = smClass.getMethod("getService", String::class.java)
                    .invoke(null, "batterystats") as? IBinder ?: return@runCatching
                val stubClass = Class.forName("com.android.internal.app.IBatteryStats\$Stub")
                val service = stubClass.getMethod("asInterface", IBinder::class.java)
                    .invoke(null, binder) ?: return@runCatching
                iBatteryStatsInstance = service
                computeDischargeMethod = service.javaClass.getMethod("computeBatteryTimeRemaining")
                computeChargeMethod = service.javaClass.getMethod("computeChargeTimeRemaining")
            }
        }
        val service = iBatteryStatsInstance ?: return EstimateQueryResult(millis = null)
        val method = (if (charging) computeChargeMethod else computeDischargeMethod)
            ?: return EstimateQueryResult(millis = null)
        return try {
            val raw = method.invoke(service) as? Long
            EstimateQueryResult(millis = raw?.takeIf { it > 0L })
        } catch (t: Throwable) {
            EstimateQueryResult(millis = null, denied = isSecurityException(t))
        }
    }

    private fun queryBatteryUsageStats(context: Context, charging: Boolean): EstimateQueryResult {
        val bsm = runCatching { context.getSystemService("batterystats") }.getOrNull()
            ?: return EstimateQueryResult(millis = null)
        var statsObj: Any? = null
        return try {
            statsObj = bsm.javaClass.getMethod("getBatteryUsageStats").invoke(bsm)
            if (statsObj == null) {
                EstimateQueryResult(millis = null)
            } else {
                val getterName = if (charging) "getChargeTimeRemainingMs" else "getBatteryTimeRemainingMs"
                val raw = statsObj.javaClass.getMethod(getterName).invoke(statsObj) as? Long
                EstimateQueryResult(millis = raw?.takeIf { it > 0L })
            }
        } catch (t: Throwable) {
            EstimateQueryResult(millis = null, denied = isSecurityException(t))
        } finally {
            runCatching { (statsObj as? Closeable)?.close() }
        }
    }

    private fun isSecurityException(t: Throwable): Boolean {
        var cur: Throwable? = if (t is InvocationTargetException) t.targetException else t
        var depth = 0
        while (cur != null && depth < 6) {
            if (cur is SecurityException) return true
            cur = cur.cause
            depth++
        }
        return false
    }
}
