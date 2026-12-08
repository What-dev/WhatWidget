package com.whatdev.whatwidget

import android.app.ActivityManager
import android.content.Context
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.StatFs
import android.os.SystemClock
import java.io.File
import java.util.concurrent.CopyOnWriteArraySet
import kotlin.math.roundToInt

internal data class SystemInfoSnapshot(
    val cpuPercent: Int,
    val ramPercent: Int,
    val storagePercent: Int,
) {
    fun percentFor(kind: WidgetKind): Int = when (kind) {
        WidgetKind.CPU -> cpuPercent
        WidgetKind.RAM -> ramPercent
        WidgetKind.STORAGE -> storagePercent
        else -> 0
    }
}

/**
 * Ref-counted background sampler for CPU, RAM, and internal storage percentages.
 *
 * Designed to work across `com.android.systemui`, `com.oplus.wallpapers`, and WhatWidget itself
 * (including Direct Boot before unlock and SELinux domains where `/proc/stat` is restricted).
 * Polls only while at least one visible widget is observing; zero background wakeups otherwise.
 */
internal object SystemInfoMonitor {
    private const val POLL_INTERVAL_MS = 2_000L
    private const val STORAGE_CACHE_MS = 30_000L
    private const val MAX_CPU_CORES = 16

    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<(SystemInfoSnapshot) -> Unit>()
    private val lock = Any()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var lastSnapshot: SystemInfoSnapshot? = null

    private var workerHandler: Handler? = null
    private var polling = false

    // CPU sampling state (accessed only on workerHandler)
    private var procStatBlocked = false
    private var prevProcTotal = 0L
    private var prevProcIdle = 0L
    private var coreSpecs: List<CoreSpec>? = null

    // Storage cache (accessed only on workerHandler)
    private var cachedStoragePercent = -1
    private var lastStorageReadMs = 0L

    private data class CoreSpec(
        val curFreqFile: File,
        val minKHz: Long,
        val maxKHz: Long,
    )

    private val pollRunnable = object : Runnable {
        override fun run() {
            val ctx = appContext ?: return
            val snapshot = readSnapshot(ctx)
            lastSnapshot = snapshot
            mainHandler.post {
                for (listener in listeners) {
                    listener(snapshot)
                }
            }
            synchronized(lock) {
                if (polling && listeners.isNotEmpty()) {
                    workerHandler?.postDelayed(this, POLL_INTERVAL_MS)
                } else {
                    polling = false
                }
            }
        }
    }

    /**
     * Subscribes [listener] on the main thread while a widget is attached & visible.
     * Returns an unsubscribe callback that stops background polling when the last observer leaves.
     */
    fun observe(context: Context, listener: (SystemInfoSnapshot) -> Unit): () -> Unit {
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
                }
            }
        }
    }

    /** Performs a single non-blocking snapshot read (used for static Always-On Display cards). */
    fun sampleOnce(context: Context, callback: (SystemInfoSnapshot) -> Unit) {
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

    private fun ensureWorkerLocked(): Handler {
        workerHandler?.let { return it }
        val thread = HandlerThread("WhatWidget-SysInfo", Thread.MIN_PRIORITY).apply {
            isDaemon = true
            start()
        }
        val handler = Handler(thread.looper)
        workerHandler = handler
        return handler
    }

    private fun readSnapshot(context: Context): SystemInfoSnapshot = SystemInfoSnapshot(
        cpuPercent = readCpuPercent(),
        ramPercent = readRamPercent(context),
        storagePercent = readStoragePercent(),
    )

    private fun readCpuPercent(): Int {
        if (!procStatBlocked) {
            val procSample = tryReadProcStat()
            if (procSample != null) return procSample
        }
        return readCpuFreqPercent()
    }

    private fun tryReadProcStat(): Int? {
        val line = try {
            File("/proc/stat").bufferedReader().use { it.readLine() }
        } catch (_: Throwable) {
            procStatBlocked = true
            return null
        } ?: return null

        if (!line.startsWith("cpu ")) return null
        val parts = line.trim().split(WHITESPACE_REGEX)
        if (parts.size < 5) return null

        var total = 0L
        for (i in 1 until parts.size) {
            total += parts[i].toLongOrNull() ?: 0L
        }
        val idle = (parts.getOrNull(4)?.toLongOrNull() ?: 0L) +
            (parts.getOrNull(5)?.toLongOrNull() ?: 0L)

        val prevTotal = prevProcTotal
        val prevIdle = prevProcIdle
        prevProcTotal = total
        prevProcIdle = idle

        if (prevTotal <= 0L || total <= prevTotal) {
            // First sample before a delta window exists: fall back to instant cpufreq scaling.
            return null
        }
        val deltaTotal = total - prevTotal
        val deltaIdle = (idle - prevIdle).coerceAtLeast(0L)
        val busy = (deltaTotal - deltaIdle).coerceAtLeast(0L)
        return ((busy * 100.0) / deltaTotal.toDouble()).roundToInt().coerceIn(0, 100)
    }

    private fun readCpuFreqPercent(): Int {
        val specs = coreSpecs ?: discoverCoreSpecs().also { coreSpecs = it }
        if (specs.isEmpty()) return 0

        var weightedLoad = 0.0
        var totalWeight = 0.0
        for (spec in specs) {
            val weight = spec.maxKHz.toDouble()
            totalWeight += weight
            val cur = readLongFile(spec.curFreqFile) ?: continue
            val load = if (spec.maxKHz > spec.minKHz) {
                ((cur - spec.minKHz).coerceAtLeast(0L).toDouble() / (spec.maxKHz - spec.minKHz).toDouble())
                    .coerceIn(0.0, 1.0)
            } else {
                (cur.toDouble() / weight).coerceIn(0.0, 1.0)
            }
            weightedLoad += load * weight
        }
        if (totalWeight <= 0.0) return 0
        return ((weightedLoad / totalWeight) * 100.0).roundToInt().coerceIn(0, 100)
    }

    private fun discoverCoreSpecs(): List<CoreSpec> {
        val result = ArrayList<CoreSpec>(8)
        for (idx in 0 until MAX_CPU_CORES) {
            val dir = File("/sys/devices/system/cpu/cpu$idx/cpufreq")
            if (!dir.isDirectory) {
                if (idx >= Runtime.getRuntime().availableProcessors()) break
                continue
            }
            val curFile = File(dir, "scaling_cur_freq").takeIf { it.canRead() }
                ?: File(dir, "cpuinfo_cur_freq").takeIf { it.canRead() }
                ?: continue
            val maxKHz = readLongFile(File(dir, "cpuinfo_max_freq"))
                ?: readLongFile(File(dir, "scaling_max_freq"))
                ?: continue
            if (maxKHz <= 0L) continue
            val minKHz = (readLongFile(File(dir, "cpuinfo_min_freq"))
                ?: readLongFile(File(dir, "scaling_min_freq"))
                ?: 0L).coerceIn(0L, maxKHz)
            result += CoreSpec(curFreqFile = curFile, minKHz = minKHz, maxKHz = maxKHz)
        }
        return result
    }

    private fun readLongFile(file: File): Long? = try {
        file.bufferedReader().use { it.readLine()?.trim()?.toLongOrNull() }
    } catch (_: Throwable) {
        null
    }

    private fun readRamPercent(context: Context): Int {
        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am != null) {
                val info = ActivityManager.MemoryInfo()
                am.getMemoryInfo(info)
                if (info.totalMem > 0L) {
                    val used = (info.totalMem - info.availMem).coerceAtLeast(0L)
                    return ((used * 100.0) / info.totalMem.toDouble()).roundToInt().coerceIn(0, 100)
                }
            }
        }
        return runCatching {
            var totalKb = 0L
            var availKb = 0L
            File("/proc/meminfo").bufferedReader().useLines { lines ->
                for (line in lines) {
                    when {
                        line.startsWith("MemTotal:") -> totalKb = parseMeminfoKb(line)
                        line.startsWith("MemAvailable:") -> availKb = parseMeminfoKb(line)
                    }
                    if (totalKb > 0L && availKb > 0L) break
                }
            }
            if (totalKb > 0L) {
                val used = (totalKb - availKb).coerceAtLeast(0L)
                ((used * 100.0) / totalKb.toDouble()).roundToInt().coerceIn(0, 100)
            } else {
                0
            }
        }.getOrDefault(0)
    }

    private fun parseMeminfoKb(line: String): Long =
        line.split(WHITESPACE_REGEX).getOrNull(1)?.toLongOrNull() ?: 0L

    private fun readStoragePercent(): Int {
        val now = SystemClock.elapsedRealtime()
        if (cachedStoragePercent >= 0 && now - lastStorageReadMs < STORAGE_CACHE_MS) {
            return cachedStoragePercent
        }
        val pct = runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            val total = stat.totalBytes
            val avail = stat.availableBytes
            if (total > 0L) {
                val used = (total - avail).coerceAtLeast(0L)
                ((used * 100.0) / total.toDouble()).roundToInt().coerceIn(0, 100)
            } else {
                0
            }
        }.getOrDefault(0)
        cachedStoragePercent = pct
        lastStorageReadMs = now
        return pct
    }

    private val WHITESPACE_REGEX = Regex("\\s+")
}
