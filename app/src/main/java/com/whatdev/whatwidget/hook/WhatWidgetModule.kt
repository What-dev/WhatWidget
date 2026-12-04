package com.whatdev.whatwidget.hook

import android.content.Context
import android.os.UserHandle
import android.util.Log
import com.whatdev.whatwidget.WhatWidgetSpec
import com.whatdev.whatwidget.WhatWidgetSpec.TAG
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import java.util.WeakHashMap

/**
 * LSPosed (`libxposed` API 102) entry point for WhatWidget.
 *
 * Runs inside `com.android.systemui` (live lock screen + AOD) and `com.oplus.wallpapers` (lock
 * screen editor / widget picker). Both host processes load `com.oplus.keyguard.style.widgets`
 * dynamically via `createPackageContextAsUser(..., CONTEXT_INCLUDE_CODE)`, so we intercept that
 * call and attach a [WidgetBridge] once per plugin `ClassLoader`.
 */
class WhatWidgetModule : XposedModule() {
    private var process: String? = null
    private val bridges = WeakHashMap<ClassLoader, WidgetBridge?>()

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        process = param.processName
    }

    override fun onPackageReady(param: PackageReadyParam) {
        val host = process ?: return
        if (param.packageName != host || host !in HOSTS) return
        runCatching {
            val createPackageContext = Class.forName("android.app.ContextImpl").getDeclaredMethod(
                "createPackageContextAsUser",
                String::class.java, Int::class.javaPrimitiveType, UserHandle::class.java,
            )
            hook(createPackageContext).intercept { chain ->
                val result = chain.proceed()
                val flags = chain.getArg(1) as Int
                if (chain.getArg(0) == WhatWidgetSpec.WIDGET_PLUGIN && flags and Context.CONTEXT_INCLUDE_CODE != 0) {
                    (result as? Context)?.let { plugin -> attach(plugin, host, chain.thisObject as Context) }
                }
                result
            }
            log(Log.INFO, TAG, "Waiting for ${WhatWidgetSpec.WIDGET_PLUGIN} in $host")
        }.onFailure { log(Log.ERROR, TAG, "Could not hook plugin loading in $host", it) }

        if (host == WhatWidgetSpec.SYSTEM_UI) {
            runCatching { LockScreenLongPressHook(this, param.classLoader).install() }
                .onFailure { log(Log.WARN, TAG, "Could not install lock screen long-press hook", it) }
        }
    }

    @Synchronized
    private fun attach(pluginContext: Context, host: String, hostContext: Context) {
        val loader = pluginContext.classLoader ?: return
        if (bridges.containsKey(loader)) return
        runCatching {
            WidgetBridge(this, pluginContext, host, hostContext.applicationContext ?: hostContext)
                .also { it.install() }
        }.onSuccess {
            bridges[loader] = it
            log(Log.INFO, TAG, "WhatWidget installed in $host")
        }.onFailure {
            bridges[loader] = null
            log(Log.ERROR, TAG, "Unsupported widget plugin in $host", it)
        }
    }

    private companion object {
        val HOSTS = setOf(WhatWidgetSpec.SYSTEM_UI, WhatWidgetSpec.EDITOR)
    }
}
