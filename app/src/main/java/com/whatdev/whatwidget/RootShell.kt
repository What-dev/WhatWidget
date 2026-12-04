package com.whatdev.whatwidget

import android.os.Handler
import android.os.Looper
import java.util.concurrent.TimeUnit

/** Runs privileged maintenance actions via `su` (prompts KernelSU/Magisk if root isn't granted yet). */
internal object RootShell {
    private val main = Handler(Looper.getMainLooper())

    enum class Result {
        SUCCESS,
        ROOT_DENIED,
        FAILED,
    }

    /** Restarts `com.android.systemui` on a background thread and reports the result on main. */
    fun restartSystemUi(onResult: (Result) -> Unit) {
        Thread {
            val outcome = runCatching {
                val process = ProcessBuilder(
                    "su", "-c", "killall ${WhatWidgetSpec.SYSTEM_UI} || pkill -f ${WhatWidgetSpec.SYSTEM_UI}",
                ).redirectErrorStream(true).start()
                val finished = process.waitFor(8, TimeUnit.SECONDS)
                if (!finished) {
                    process.destroyForcibly()
                    Result.FAILED
                } else {
                    val code = process.exitValue()
                    when (code) {
                        0 -> Result.SUCCESS
                        13, 126, 127, 255 -> Result.ROOT_DENIED
                        else -> Result.ROOT_DENIED
                    }
                }
            }.getOrElse { Result.ROOT_DENIED }
            main.post { onResult(outcome) }
        }.start()
    }
}
