package com.whatdev.whatwidget

import android.annotation.SuppressLint
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHeadset
import android.bluetooth.BluetoothManager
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
import android.os.SystemClock
import java.io.Closeable
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.abs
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
    private const val CHARGING_SETTLE_POLL_MS = 15_000L
    private const val ROLLING_WINDOW_MS = 180_000L
    private const val COUNTER_SETTLE_MS = 15_000L
    private const val CURRENT_FALLBACK_DELAY_MS = 30_000L
    private const val SLOW_CHARGING_THRESHOLD_MS = 60_000L
    private const val MAX_CHARGE_ESTIMATE_MS = 12 * 3_600_000L

    private const val ACTION_BT_BATTERY_LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
    private const val EXTRA_BT_BATTERY_LEVEL = "android.bluetooth.device.extra.BATTERY_LEVEL"
    private const val ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED =
        "android.bluetooth.action.LE_AUDIO_CONNECTION_STATE_CHANGED"
    private const val METADATA_UNTETHERED_LEFT_BATTERY = 10
    private const val METADATA_UNTETHERED_RIGHT_BATTERY = 11
    private const val METADATA_DEVICE_TYPE = 17
    private const val METADATA_MAIN_BATTERY = 18

    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<(BatterySnapshot) -> Unit>()
    private val cachedBtBatteryByAddress = ConcurrentHashMap<String, Int>()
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

    // Live charging-session tracking (rolling 3-min window when OS computeChargeTimeRemaining() returns -1)
    private data class ChargeSample(
        val elapsedMs: Long,
        val counterUah: Long,
        val levelPercent: Int,
    )

    private var chargeSessionPlugged = 0
    private var chargeSessionStartMs = 0L
    private val chargeSamples = ArrayDeque<ChargeSample>()
    private var cachedChargeFullUah = 0L

    private data class EstimateQueryResult(
        val millis: Long?,
        val slowCharging: Boolean = false,
        val denied: Boolean = false,
    )

    // Cached BluetoothDevice hidden API reflection handles
    private var btReflectionChecked = false
    private var btIsConnectedMethod: Method? = null
    private var btGetBatteryLevelMethod: Method? = null
    private var btGetMetadataMethod: Method? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> lastBatteryIntent = intent
                ACTION_BT_BATTERY_LEVEL_CHANGED -> {
                    val device = runCatching {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    }.getOrNull()
                    val addr = device?.address
                    val level = intent.getIntExtra(EXTRA_BT_BATTERY_LEVEL, -1)
                    if (!addr.isNullOrEmpty()) {
                        if (level in 0..100) {
                            cachedBtBatteryByAddress[addr] = level
                        } else {
                            cachedBtBatteryByAddress.remove(addr)
                        }
                    }
                }
            }
            triggerRefresh()
        }
    }

    private val pollRunnable = object : Runnable {
        override fun run() {
            val ctx = appContext ?: return
            val snapshot = readSnapshot(ctx)
            publishSnapshot(snapshot)
            val nextDelay = if (snapshot.isCharging && snapshot.remainingMs == null && !snapshot.isSlowCharging) {
                CHARGING_SETTLE_POLL_MS
            } else {
                REFRESH_INTERVAL_MS
            }
            synchronized(lock) {
                if (polling && listeners.isNotEmpty()) {
                    workerHandler?.removeCallbacks(this)
                    workerHandler?.postDelayed(this, nextDelay)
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
                    addAction(ACTION_BT_BATTERY_LEVEL_CHANGED)
                    addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
                    addAction(BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED)
                    addAction(BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
                    addAction(BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
                    addAction(ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED)
                    addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                    addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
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
            isFull -> {
                resetChargeSession()
                EstimateQueryResult(millis = null, denied = false)
            }
            isCharging -> queryChargeRemainingMs(context, bm, levelPercent, plugged)
            else -> {
                resetChargeSession()
                queryDischargeRemainingMs(context)
            }
        }

        return BatterySnapshot(
            levelPercent = levelPercent,
            isCharging = isCharging,
            isPlugged = isPlugged,
            isFull = isFull,
            isPowerSave = isPowerSave,
            remainingMs = estimate.millis,
            isSlowCharging = estimate.slowCharging,
            permissionDenied = estimate.denied,
            audioDevice = readConnectedAudioBattery(context),
        )
    }

    @SuppressLint("MissingPermission")
    private fun readConnectedAudioBattery(context: Context): ConnectedAudioBattery? = runCatching {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?: return@runCatching null
        if (!adapter.isEnabled) return@runCatching null
        ensureBtReflection()

        val bonded = adapter.bondedDevices ?: return@runCatching null
        for (device in bonded) {
            val isConnected = (runCatching { btIsConnectedMethod?.invoke(device) as? Boolean }.getOrNull()) ?: false
            if (!isConnected) continue
            if (!isAudioOutputDevice(device)) continue

            val level = resolveBluetoothBatteryLevel(device) ?: continue
            val name = runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Headphones"
            val deviceType = resolveAudioDeviceType(device, name)
            return@runCatching ConnectedAudioBattery(
                name = name,
                levelPercent = level,
                deviceType = deviceType,
            )
        }
        null
    }.getOrNull()

    private fun ensureBtReflection() {
        if (btReflectionChecked) return
        btReflectionChecked = true
        runCatching { btIsConnectedMethod = BluetoothDevice::class.java.getMethod("isConnected") }
        runCatching { btGetBatteryLevelMethod = BluetoothDevice::class.java.getMethod("getBatteryLevel") }
        runCatching { btGetMetadataMethod = BluetoothDevice::class.java.getMethod("getMetadata", Int::class.javaPrimitiveType) }
    }

    @SuppressLint("MissingPermission")
    private fun isAudioOutputDevice(device: BluetoothDevice): Boolean {
        val btClass = runCatching { device.bluetoothClass }.getOrNull()
        if (btClass != null) {
            if (btClass.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO) return true
            when (btClass.deviceClass) {
                BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES,
                BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET,
                BluetoothClass.Device.AUDIO_VIDEO_HANDSFREE,
                BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO,
                    -> return true
            }
        }
        val typeMeta = readMetadataString(device, METADATA_DEVICE_TYPE)?.lowercase() ?: ""
        return typeMeta.contains("headset") || typeMeta.contains("speaker")
    }

    @SuppressLint("MissingPermission")
    private fun resolveBluetoothBatteryLevel(device: BluetoothDevice): Int? {
        val direct = runCatching { btGetBatteryLevelMethod?.invoke(device) as? Int }.getOrNull()
        if (direct != null && direct in 0..100) return direct

        val addr = runCatching { device.address }.getOrNull()
        if (!addr.isNullOrEmpty()) {
            cachedBtBatteryByAddress[addr]?.takeIf { it in 0..100 }?.let { return it }
        }

        readMetadataString(device, METADATA_MAIN_BATTERY)?.toIntOrNull()?.takeIf { it in 0..100 }?.let { return it }

        val left = readMetadataString(device, METADATA_UNTETHERED_LEFT_BATTERY)?.toIntOrNull()?.takeIf { it in 0..100 }
        val right = readMetadataString(device, METADATA_UNTETHERED_RIGHT_BATTERY)?.toIntOrNull()?.takeIf { it in 0..100 }
        return when {
            left != null && right != null -> minOf(left, right)
            left != null -> left
            right != null -> right
            else -> null
        }
    }

    private fun resolveAudioDeviceType(device: BluetoothDevice, name: String): AudioDeviceType {
        val typeMeta = readMetadataString(device, METADATA_DEVICE_TYPE)
        if (typeMeta != null && typeMeta.equals("Untethered Headset", ignoreCase = true)) {
            return AudioDeviceType.EARBUDS
        }
        val lower = name.lowercase()
        val earbudHints = listOf("buds", "pods", "ear", "freebuds", "enco", "tws", "dot", "bean")
        return if (earbudHints.any { it in lower }) AudioDeviceType.EARBUDS else AudioDeviceType.HEADPHONES
    }

    private fun readMetadataString(device: BluetoothDevice, key: Int): String? {
        val bytes = runCatching { btGetMetadataMethod?.invoke(device, key) as? ByteArray }.getOrNull() ?: return null
        return bytes.toString(Charsets.UTF_8).trim('\u0000', ' ').takeIf { it.isNotEmpty() }
    }

    private fun queryChargeRemainingMs(
        context: Context,
        bm: BatteryManager?,
        levelPercent: Int,
        plugged: Int,
    ): EstimateQueryResult {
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

        // 4. Rolling-window live charge-rate fallback (ColorOS / SuperVOOC often returns -1 from AOSP BatteryStats).
        return estimateLiveChargeRemainingMs(bm, levelPercent, plugged)
    }

    private fun resetChargeSession() {
        chargeSessionPlugged = 0
        chargeSessionStartMs = 0L
        chargeSamples.clear()
    }

    private fun estimateLiveChargeRemainingMs(
        bm: BatteryManager?,
        levelPercent: Int,
        plugged: Int,
    ): EstimateQueryResult {
        if (levelPercent >= 100) return EstimateQueryResult(millis = null)
        val nowMs = SystemClock.elapsedRealtime()
        val counterUah = readChargeCounterUah(bm)
        val fullUah = resolveFullCapacityUah(counterUah, levelPercent)

        // Start a fresh session when newly plugged in or when plug type switches (e.g. USB <-> AC/SuperVOOC).
        if (chargeSessionStartMs == 0L || chargeSessionPlugged != plugged) {
            chargeSessionPlugged = plugged
            chargeSessionStartMs = nowMs
            chargeSamples.clear()
        }

        // If battery counter or level actually dropped while plugged in, discard stale window samples.
        val lastSample = chargeSamples.lastOrNull()
        if (lastSample != null && (
                (counterUah > 0L && lastSample.counterUah > 0L && counterUah < lastSample.counterUah) ||
                    levelPercent < lastSample.levelPercent
                )
        ) {
            chargeSamples.clear()
        }

        // Append sample (throttle to at most once every 3s so the rolling deque stays compact).
        if (lastSample == null || nowMs - lastSample.elapsedMs >= 3_000L ||
            counterUah != lastSample.counterUah || levelPercent != lastSample.levelPercent
        ) {
            chargeSamples.addLast(ChargeSample(nowMs, counterUah, levelPercent))
        }

        // Evict samples older than the 3-minute rolling window (keep at least 1 anchor if needed).
        while (chargeSamples.size > 2 && nowMs - chargeSamples.first().elapsedMs > ROLLING_WINDOW_MS) {
            chargeSamples.removeFirst()
        }

        val sessionElapsedMs = nowMs - chargeSessionStartMs
        val oldest = chargeSamples.firstOrNull()
        val windowMs = if (oldest != null) nowMs - oldest.elapsedMs else 0L
        val remainingUah = if (fullUah > 0L && counterUah > 0L && fullUah > counterUah) {
            fullUah - counterUah
        } else {
            0L
        }

        // Tier A: Rolling 3-minute charge_counter delta (>= 15s handshake settle and >= 10 mAh gained).
        if (oldest != null && windowMs >= COUNTER_SETTLE_MS &&
            counterUah > 0L && oldest.counterUah > 0L && remainingUah > 0L
        ) {
            val gainedUah = counterUah - oldest.counterUah
            if (gainedUah >= 10_000L) {
                val estMs = ((remainingUah.toDouble() / gainedUah.toDouble()) * windowMs.toDouble()).toLong()
                return EstimateQueryResult(millis = estMs.coerceIn(60_000L, MAX_CHARGE_ESTIMATE_MS))
            }
        }

        // Tier B: Rolling percentage-level delta (>= 30s and >= 1% gained).
        if (oldest != null && windowMs >= CURRENT_FALLBACK_DELAY_MS && levelPercent > oldest.levelPercent) {
            val gainedPct = levelPercent - oldest.levelPercent
            val remainingPct = (100 - levelPercent).coerceAtLeast(1)
            val estMs = ((remainingPct.toDouble() / gainedPct.toDouble()) * windowMs.toDouble()).toLong()
            return EstimateQueryResult(millis = estMs.coerceIn(60_000L, MAX_CHARGE_ESTIMATE_MS))
        }

        // Tier C: Delayed current_avg fallback (only after >= 30s so fast-charge handshakes settle first).
        if (sessionElapsedMs >= CURRENT_FALLBACK_DELAY_MS && remainingUah > 0L) {
            val currentMa = readChargingCurrentMa(bm)
            if (currentMa != null && currentMa >= 150.0) {
                val remainingMah = remainingUah.toDouble() / 1000.0
                val estMs = ((remainingMah / currentMa) * 3_600_000.0).toLong()
                return EstimateQueryResult(millis = estMs.coerceIn(60_000L, MAX_CHARGE_ESTIMATE_MS))
            }
        }

        // After >= 60s plugged in with no measurable charge gain, report Slow charging.
        return EstimateQueryResult(
            millis = null,
            slowCharging = sessionElapsedMs >= SLOW_CHARGING_THRESHOLD_MS,
        )
    }

    private fun readChargeCounterUah(bm: BatteryManager?): Long {
        val prop = runCatching {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)?.toLong() ?: 0L
        }.getOrDefault(0L)
        if (prop > 0L) return prop
        return readSysfsLong("/sys/class/power_supply/battery/charge_counter") ?: 0L
    }

    private fun resolveFullCapacityUah(counterUah: Long, levelPercent: Int): Long {
        if (cachedChargeFullUah <= 0L) {
            cachedChargeFullUah = readSysfsLong("/sys/class/power_supply/battery/charge_full")
                ?: readSysfsLong("/sys/class/power_supply/battery/charge_full_design")
                ?: 0L
        }
        if (cachedChargeFullUah > 0L) return cachedChargeFullUah
        if (counterUah > 0L && levelPercent in 5..99) {
            return (counterUah * 100L) / levelPercent.toLong()
        }
        return 0L
    }

    private fun readChargingCurrentMa(bm: BatteryManager?): Double? {
        val raw = runCatching {
            val avg = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE) ?: 0
            if (avg != 0 && avg != Int.MIN_VALUE) {
                avg
            } else {
                val now = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
                if (now != Int.MIN_VALUE) now else 0
            }
        }.getOrDefault(0)
        val absVal = abs(raw.toLong())
        if (absVal == 0L) return null
        // Some HALs report µA (e.g. 2,500,000), while Oplus kernels often report mA directly (e.g. 2,500).
        return if (absVal > 25_000L) absVal.toDouble() / 1000.0 else absVal.toDouble()
    }

    private fun readSysfsLong(path: String): Long? = try {
        File(path).bufferedReader().use { it.readLine()?.trim()?.toLongOrNull() }?.takeIf { it > 0L }
    } catch (_: Throwable) {
        null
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
