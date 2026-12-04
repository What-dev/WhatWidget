package com.whatdev.whatwidget

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Tracks the LSPosed service binder and keeps settings synchronized between:
 *  - device-protected local storage (Direct Boot safe), and
 *  - LSPosed remote preferences read live by `com.android.systemui` and `com.oplus.wallpapers`.
 */
class WhatWidgetApp : Application(), XposedServiceHelper.OnServiceListener {
    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<(XposedService?) -> Unit>()

    @Volatile
    var service: XposedService? = null
        private set

    private val local: SharedPreferences by lazy {
        createDeviceProtectedStorageContext()
            .getSharedPreferences(WhatWidgetSettings.PREFERENCES, Context.MODE_PRIVATE)
    }

    override fun onCreate() {
        super.onCreate()
        XposedServiceHelper.registerListener(this)
    }

    fun addListener(listener: (XposedService?) -> Unit) {
        listeners += listener
        listener(service)
    }

    fun removeListener(listener: (XposedService?) -> Unit) {
        listeners -= listener
    }

    fun readState(): WhatWidgetSettings = WhatWidgetSettings.read(local)

    /** Saves locally and publishes to LSPosed. Returns false if the module isn't active yet. */
    fun saveState(state: WhatWidgetSettings): Boolean {
        state.writeTo(local.edit()).apply()
        return publish(state)
    }

    private fun publish(state: WhatWidgetSettings): Boolean {
        val connected = service ?: return false
        return runCatching {
            state.writeTo(connected.getRemotePreferences(WhatWidgetSettings.PREFERENCES).edit()).commit()
        }.onFailure { Log.w(WhatWidgetSpec.TAG, "Could not publish settings to LSPosed", it) }
            .getOrDefault(false)
    }

    override fun onServiceBind(service: XposedService) {
        main.post {
            this.service = service
            publish(readState())
            listeners.forEach { it(service) }
        }
    }

    override fun onServiceDied(service: XposedService) {
        main.post {
            if (this.service === service) {
                this.service = null
                listeners.forEach { it(null) }
            }
        }
    }
}
