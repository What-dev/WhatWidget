package com.whatdev.whatwidget.hook

import android.content.Context
import android.content.Intent
import android.util.Log
import com.whatdev.whatwidget.WhatWidgetSpec.TAG
import io.github.libxposed.api.XposedModule

/**
 * Shared launcher for lock screen widgets that open an app on tap.
 *
 * Routes launches through SystemUI's `ActivityStarter.postStartActivityDismissingKeyguard(intent, 0)`
 * (the same path notifications use), so tapping a widget on the lock screen brings up the
 * fingerprint/PIN unlock prompt and opens the target app immediately upon unlock.
 */
internal class KeyguardActivityLauncher(
    private val hostContext: Context,
    private val module: XposedModule,
) {
    private val loader: ClassLoader = hostContext.classLoader
    private val intType = Int::class.javaPrimitiveType!!
    private val boolType = Boolean::class.javaPrimitiveType!!

    private val starterClass by lazy {
        runCatching { Class.forName("com.android.systemui.plugins.ActivityStarter", false, loader) }
            .onFailure { module.log(Log.WARN, TAG, "ActivityStarter class unavailable", it) }
            .getOrNull()
    }
    private val dependencyClass by lazy {
        runCatching { Class.forName("com.android.systemui.Dependency", false, loader) }
            .onFailure { module.log(Log.WARN, TAG, "SystemUI Dependency class unavailable", it) }
            .getOrNull()
    }
    private val sDependencyField by lazy {
        dependencyClass?.let { dep ->
            runCatching { dep.getDeclaredField("sDependency").apply { isAccessible = true } }.getOrNull()
        }
    }
    private val getDependencyInner by lazy {
        dependencyClass?.let { dep ->
            runCatching { dep.getMethod("getDependencyInner", Any::class.java) }.getOrNull()
        }
    }
    private val activityStarterField by lazy {
        dependencyClass?.let { dep ->
            runCatching { dep.getDeclaredField("mActivityStarter").apply { isAccessible = true } }.getOrNull()
        }
    }
    private val dependencyStaticGet by lazy {
        dependencyClass?.let { dep ->
            runCatching { dep.getMethod("get", Class::class.java) }.getOrNull()
        }
    }
    private val postStartDismissing by lazy {
        starterClass?.let { cls ->
            runCatching { cls.getMethod("postStartActivityDismissingKeyguard", Intent::class.java, intType) }
                .getOrNull()
        }
    }
    private val startActivityDismissShade by lazy {
        starterClass?.let { cls ->
            runCatching { cls.getMethod("startActivity", Intent::class.java, boolType) }
                .getOrNull()
        }
    }

    /** Launches the first installed package in [packages], dismissing keyguard first. */
    fun launchPackage(vararg packages: String): Boolean {
        val pm = hostContext.packageManager
        for (pkg in packages) {
            val intent = pm.getLaunchIntentForPackage(pkg) ?: continue
            if (launch(intent)) return true
        }
        return false
    }

    /** Launches [intent] via SystemUI's `ActivityStarter`, falling back to `startActivity`. */
    fun launch(intent: Intent): Boolean {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val starter = resolveActivityStarter()
        if (starter != null) {
            postStartDismissing?.let { method ->
                val ok = runCatching { method.invoke(starter, intent, 0) }
                    .onFailure { module.log(Log.WARN, TAG, "postStartActivityDismissingKeyguard failed", it) }
                    .isSuccess
                if (ok) return true
            }
            startActivityDismissShade?.let { method ->
                val ok = runCatching { method.invoke(starter, intent, true) }
                    .onFailure { module.log(Log.WARN, TAG, "ActivityStarter.startActivity failed", it) }
                    .isSuccess
                if (ok) return true
            }
        } else {
            module.log(Log.WARN, TAG, "ActivityStarter unavailable; falling back to startActivity")
        }
        return runCatching { hostContext.startActivity(intent) }
            .onFailure { module.log(Log.WARN, TAG, "Fallback startActivity failed for ${intent.component}", it) }
            .isSuccess
    }

    private fun resolveActivityStarter(): Any? {
        val cls = starterClass ?: return null

        // 1. ColorOS / R8-inlined Dependency: sDependency.getDependencyInner(ActivityStarter.class)
        val depInstance = runCatching { sDependencyField?.get(null) }.getOrNull()
        if (depInstance != null) {
            getDependencyInner?.let { method ->
                runCatching { method.invoke(depInstance, cls) }.getOrNull()?.let { return it }
            }
            // 2. Direct dagger.Lazy field: sDependency.mActivityStarter.get()
            activityStarterField?.let { field ->
                runCatching {
                    val lazy = field.get(depInstance) ?: return@runCatching null
                    lazy.javaClass.getMethod("get").invoke(lazy)
                }.getOrNull()?.let { return it }
            }
        }

        // 3. Uninlined AOSP fallback: Dependency.get(ActivityStarter.class)
        dependencyStaticGet?.let { method ->
            runCatching { method.invoke(null, cls) }.getOrNull()?.let { return it }
        }

        return null
    }
}
