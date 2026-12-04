package com.whatdev.whatwidget.hook

import android.content.Context
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.ViewGroup
import com.whatdev.whatwidget.BackgroundMode
import com.whatdev.whatwidget.CardShape
import com.whatdev.whatwidget.WhatWidgetCardView
import com.whatdev.whatwidget.WhatWidgetSpec
import com.whatdev.whatwidget.WhatWidgetSpec.TAG
import com.whatdev.whatwidget.WidgetAppearance
import io.github.libxposed.api.XposedInterface.HookHandle
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.WeakHashMap

/**
 * Resolves the ColorOS 17 glass background for WhatWidget cards:
 *
 *  1. [GlassStyle.STOCK] → Resolves the native XCard material engine dynamically via the
 *     unobfuscated `com.oplus.uxicon.colormaster.core.ColorMasterImpl`, producing the exact same
 *     frosted glass, wallpaper tint, contour glow (`GradientStrokeLineParams` / `OplusMaterialUtil`),
 *     inner shadow, and AOD dimming as stock ColorOS 17 widgets across all `card.apk` versions.
 *  2. [GlassStyle.BLUR] (or fallback when XCard isn't ready on live SystemUI) → SurfaceFlinger
 *     window blur ([GlassBlur]).
 *  3. Otherwise returns null so [WhatWidgetCardView] displays a rounded translucent tint and retries.
 */
internal class CardMaterial(
    private val pluginLoader: ClassLoader,
    private val module: XposedModule,
    private val hostContext: Context,
) {
    private val main = Handler(Looper.getMainLooper())
    private val views = WeakHashMap<WhatWidgetCardView, Int>()
    private val engines = mutableMapOf<ClassLoader, ColorMasterEngine?>()
    private val hookedOtherLoaders = mutableSetOf<ClassLoader>()
    private val extraHooks = mutableListOf<HookHandle>()

    private val cardClient by lazy {
        runCatching { XCard(pluginLoader) }
            .onFailure { log("XCard CardClient unavailable", it) }
            .getOrNull()
    }
    private val windowBlur by lazy {
        if (hostContext.packageName == WhatWidgetSpec.SYSTEM_UI) {
            runCatching { GlassBlur(hostContext) }
                .onFailure { log("SystemUI window blur unavailable", it) }
                .getOrNull()
        } else null
    }

    @Volatile private var blurBroken = false
    private var observingStroke = false
    private val strokeObserver = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean) {
            // ColorOS updates its own material cache shortly after the system setting changes.
            if (observingStroke) main.postDelayed({ refresh() }, 850)
        }
    }
    private val loggedOnce = mutableSetOf<String>()

    fun track(view: WhatWidgetCardView, colorId: Int) {
        views[view] = colorId
        if (observingStroke) return
        observingStroke = runCatching {
            hostContext.contentResolver.registerContentObserver(
                Settings.System.getUriFor("system_material_stroke_enable"), false, strokeObserver,
            )
        }.isSuccess
    }

    fun refresh(colorId: Int? = null) {
        for ((view, id) in views.entries.map { it.key to it.value }) {
            if ((colorId == null || id == colorId) && view.isAttachedToWindow) view.invalidateBackground()
        }
    }

    /** `UxColorMasterController.updateUxColorMasterMode(...)`; arg 6 is the new colorId. */
    fun colorModeMethod(): Method {
        val int = Int::class.javaPrimitiveType!!
        val bool = Boolean::class.javaPrimitiveType!!
        return Class.forName(
            "${WhatWidgetSpec.WIDGET_PLUGIN}.container.controller.UxColorMasterController", false, pluginLoader,
        ).getDeclaredMethod("updateUxColorMasterMode", int, int, bool, int, Bitmap::class.java, bool, int)
    }

    /** Returns null when nothing is ready yet; [WhatWidgetCardView] displays a tint and retries. */
    fun create(view: View, appearance: WidgetAppearance, colorId: Int, isAod: Boolean): Drawable? {
        val pill = appearance.shape == CardShape.PILL
        if (appearance.backgroundMode == BackgroundMode.SOLID) {
            val base = appearance.solidBackgroundColor
            val color = if (isAod) {
                val dimmedAlpha = (Color.alpha(base) * 0.45f).toInt().coerceIn(0, 255)
                Color.argb(dimmedAlpha, Color.red(base), Color.green(base), Color.blue(base))
            } else {
                base
            }
            return GradientDrawable().apply {
                setColor(color)
                cornerRadius = WhatWidgetCardView.cornerRadius(view, appearance.shape)
            }
        }

        val pureBlur = appearance.backgroundMode == BackgroundMode.BLUR
        val blurAvailable = !isAod && !blurBroken && windowBlur != null
        if (pureBlur && blurAvailable) return nativeBlur(view, pill)

        val result = stockMaterial(
            view = view,
            colorId = colorId,
            isAod = isAod,
            withStroke = appearance.contourGlow && !pureBlur,
            pill = pill,
        )
        if (result != null) {
            // View-blur mode (crossBlur == false) applies OplusViewBackgroundRenderEffect +
            // OplusMaterialUtil.setEdgeParams directly onto `view` and returns ColorDrawable(0)
            // by design — preserve it!
            if (result.usesViewRenderEffect) return result.drawable

            // Window-blur mode returns ColorDrawable(0) when SurfaceControl wasn't ready yet.
            val emptyWindowBlur = result.drawable is ColorDrawable && Color.alpha(result.drawable.color) == 0
            if (!emptyWindowBlur) return GlassBlur.wrapIfBlurDrawable(result.drawable)
        }

        // Fallback to direct SurfaceFlinger blur on live lock screen when stock engine wasn't ready.
        if (blurAvailable) nativeBlur(view, pill)?.let { return it }
        return null
    }

    fun close() {
        if (observingStroke) {
            observingStroke = false
            runCatching { hostContext.contentResolver.unregisterContentObserver(strokeObserver) }
        }
        synchronized(extraHooks) {
            extraHooks.forEach { runCatching { it.unhook() } }
            extraHooks.clear()
        }
        main.removeCallbacksAndMessages(null)
        views.clear()
    }

    internal data class OtherWidgetStyle(
        val appearance: WidgetAppearance,
        val radius: Float,
    )

    /**
     * Hooks ColorOS's stock XCard effect helpers so other lock screen widgets (1×1 & 2×1) can
     * receive independent Card Shape, Stock Glass + Contour Glow, Pure Blur, or Solid Color styling.
     */
    fun hookOtherWidgetGlass(styleForView: (View) -> OtherWidgetStyle?) {
        val loader = runCatching { cardClient?.workerClassLoader() }.getOrNull() ?: return
        synchronized(hookedOtherLoaders) {
            if (!hookedOtherLoaders.add(loader)) return
        }
        val engine = getOrCreateEngine(loader) ?: return
        val applier = engine.pillApplier
        val clearer = engine.strokeClearer
        for (helperClass in engine.helperClasses()) {
            runCatching {
                val method = engine.backgroundMethod(helperClass)
                val handle = module.hook(method).intercept { chain ->
                    val targetView = chain.getArg(0) as? View
                    val isAod = (chain.getArg(2) as? Boolean) == true
                    val style = targetView?.let { styleForView(it) } ?: return@intercept chain.proceed()
                    val pill = style.appearance.shape == CardShape.PILL

                    when (style.appearance.backgroundMode) {
                        BackgroundMode.SOLID -> {
                            val base = style.appearance.solidBackgroundColor
                            val color = if (isAod) {
                                val dimmedAlpha = (Color.alpha(base) * 0.45f).toInt().coerceIn(0, 255)
                                Color.argb(dimmedAlpha, Color.red(base), Color.green(base), Color.blue(base))
                            } else {
                                base
                            }
                            return@intercept GradientDrawable().apply {
                                setColor(color)
                                cornerRadius = if (pill && style.radius > 0f) {
                                    style.radius
                                } else {
                                    WhatWidgetCardView.cornerRadius(targetView, CardShape.DEFAULT)
                                }
                            }
                        }
                        BackgroundMode.BLUR -> {
                            if (!isAod && !blurBroken && windowBlur != null) {
                                nativeBlur(targetView, pill)?.let { return@intercept it }
                            }
                            val drawable = chain.proceed() as? Drawable ?: return@intercept null
                            val helper = chain.thisObject
                            val usesViewEffect = helper != null && engine.usesViewRenderEffect(helper)
                            clearer?.clear(targetView, drawable, usesViewEffect)
                            if (pill && style.radius > 0f) {
                                applier?.apply(targetView, drawable, usesViewEffect, style.radius)
                            }
                            return@intercept drawable
                        }
                        BackgroundMode.STOCK -> {
                            val drawable = chain.proceed() as? Drawable ?: return@intercept null
                            val helper = chain.thisObject
                            val usesViewEffect = helper != null && engine.usesViewRenderEffect(helper)
                            if (!style.appearance.contourGlow) {
                                clearer?.clear(targetView, drawable, usesViewEffect)
                            }
                            if (pill && style.radius > 0f) {
                                applier?.apply(targetView, drawable, usesViewEffect, style.radius)
                            }
                            return@intercept drawable
                        }
                    }
                }
                synchronized(extraHooks) { extraHooks += handle }
            }
        }
    }

    /** Applies Circle / Pill corners to any already-attached stock `BaseDrawable` inside [container]. */
    fun applyPillToDescendants(container: View, radius: Float) {
        if (radius <= 0f) return
        val loader = runCatching { cardClient?.workerClassLoader() }.getOrNull() ?: return
        val applier = getOrCreateEngine(loader)?.pillApplier ?: return
        applyPillRecursive(container, applier, radius, depth = 0)
    }

    private fun applyPillRecursive(view: View, applier: PillShapeApplier, radius: Float, depth: Int) {
        val bg = unwrapDrawable(view.background)
        if (bg != null && applier.isBaseDrawable(bg)) {
            applier.apply(view, bg, usesViewRenderEffect = false, explicitRadius = radius)
        }
        if (depth >= 10 || view !is ViewGroup) return
        for (i in 0 until view.childCount) {
            applyPillRecursive(view.getChildAt(i), applier, radius, depth + 1)
        }
    }

    private fun unwrapDrawable(drawable: Drawable?): Drawable? {
        var current = drawable
        var guard = 0
        while (current is DrawableWrapper && guard < 4) {
            current = current.drawable
            guard++
        }
        return current
    }

    private fun getOrCreateEngine(loader: ClassLoader): ColorMasterEngine? = synchronized(engines) {
        if (!engines.containsKey(loader)) {
            engines[loader] = null // don't retry a broken loader on every pass
            engines[loader] = runCatching { ColorMasterEngine(loader, module) }
                .onFailure { once("material-error") { log("Could not resolve stock card material engine", it) } }
                .getOrNull()
        }
        engines[loader]
    }

    private fun nativeBlur(view: View, pill: Boolean): Drawable? = runCatching { windowBlur?.create(view, pill) }
        .onSuccess { if (it != null) once("blur-ok") { module.log(Log.INFO, TAG, "Card background: SystemUI window blur") } }
        .onFailure {
            blurBroken = true
            log("Could not attach SystemUI window blur", it)
        }
        .getOrNull()

    private fun stockMaterial(
        view: View,
        colorId: Int,
        isAod: Boolean,
        withStroke: Boolean,
        pill: Boolean,
    ): StockResult? = runCatching {
        val loader = cardClient?.workerClassLoader() ?: return null
        getOrCreateEngine(loader)?.background(view, colorId, isAod, withStroke, pill)
    }.onFailure {
        once("material-error") { log("Could not create stock card material", it) }
    }.getOrNull()

    private fun once(key: String, block: () -> Unit) {
        if (loggedOnce.add(key)) block()
    }

    private fun log(message: String, failure: Throwable) {
        module.log(Log.WARN, TAG, "$message: $failure")
        Log.w(TAG, message, failure)
    }

    private data class StockResult(val drawable: Drawable, val usesViewRenderEffect: Boolean)

    /** `com.nearme.instant.xcard.CardClient` → `mService` → `service` → worker `ClassLoader`. */
    private class XCard(loader: ClassLoader) {
        private val client = Class.forName("com.nearme.instant.xcard.CardClient", false, loader)
        private val getInstance = client.getMethod("getInstance")
        private val delegator = client.getDeclaredField("mService").apply { isAccessible = true }
        private val service = delegator.type.getDeclaredField("service").apply { isAccessible = true }

        fun workerClassLoader(): ClassLoader? {
            val instance = getInstance.invoke(null) ?: return null
            val worker = delegator.get(instance)?.let { service.get(it) } ?: return null
            return worker.javaClass.classLoader
        }
    }

    /**
     * Version-independent stock material engine anchored on the unobfuscated
     * `com.oplus.uxicon.colormaster.core.ColorMasterImpl`. Works across `card.apk` versions
     * (`v110017`, `v110102`, `v110201`, and future updates) without hardcoding obfuscated names.
     */
    private class ColorMasterEngine(private val loader: ClassLoader, module: XposedModule) {
        private val int = Int::class.javaPrimitiveType!!
        private val float = Float::class.javaPrimitiveType!!
        private val bool = Boolean::class.javaPrimitiveType!!

        private val colorMaster = Class.forName("com.oplus.uxicon.colormaster.core.ColorMasterImpl", false, loader)
        private val getConfigData = colorMaster.getMethod("b", int)
        private val configClass = getConfigData.returnType
        private val isInitialized = configClass.getMethod("e")
        private val getMode = configClass.getMethod("b")

        // Effect helper fields on ColorConfigData (xh):
        //   mode 1 -> o (MaterialEffectHelper — glass + contour glow)
        //   mode 2 -> n (SingleClockEffectHelper)
        //   mode 3 -> m (SingleWallpaperEffectHelper)
        //   mode 4 -> l (InverseColorEffectHelper — inverse glass + contour glow)
        //   other  -> p (NoneEffectHelper)
        private val helperInverse = configClass.getDeclaredField("l").apply { isAccessible = true }
        private val helperSingleWall = configClass.getDeclaredField("m").apply { isAccessible = true }
        private val helperSingleClock = configClass.getDeclaredField("n").apply { isAccessible = true }
        private val helperMaterial = configClass.getDeclaredField("o").apply { isAccessible = true }
        private val helperNone = configClass.getDeclaredField("p").apply { isAccessible = true }

        private val helperBgMethods = mutableMapOf<Class<*>, Method>()
        private val helperCrossBlurFields = mutableMapOf<Class<*>, Field?>()

        // Optional unobfuscated stroke-clearing & pill-corner helpers.
        val strokeClearer by lazy { runCatching { StrokeClearer(loader) }.getOrNull() }
        val pillApplier by lazy { runCatching { PillShapeApplier(loader) }.getOrNull() }

        init {
            module.log(
                Log.INFO,
                TAG,
                "Resolved stock XCard material engine via ColorMasterImpl (${configClass.name})",
            )
        }

        fun helperClasses(): Set<Class<*>> = linkedSetOf(
            helperMaterial.type,
            helperInverse.type,
            helperSingleClock.type,
            helperSingleWall.type,
            helperNone.type,
        )

        fun backgroundMethod(helperClass: Class<*>): Method = synchronized(helperBgMethods) {
            helperBgMethods.getOrPut(helperClass) {
                helperClass.getMethod("b", View::class.java, float, bool)
            }
        }

        fun usesViewRenderEffect(helper: Any): Boolean {
            val helperClass = helper.javaClass
            val crossBlurField = synchronized(helperCrossBlurFields) {
                helperCrossBlurFields.getOrPut(helperClass) {
                    runCatching {
                        helperClass.getDeclaredField("c").takeIf { it.type == bool }?.apply { isAccessible = true }
                    }.getOrNull()
                }
            }
            return crossBlurField != null && (crossBlurField.get(helper) as? Boolean) == false
        }

        fun background(
            view: View,
            colorId: Int,
            isAod: Boolean,
            withStroke: Boolean,
            pill: Boolean,
        ): StockResult? {
            val data = getConfigData.invoke(null, colorId) ?: return null
            if (isInitialized.invoke(data) != true) return null

            val mode = getMode.invoke(data) as Int
            val helper = when (mode) {
                1 -> helperMaterial.get(data)
                2 -> helperSingleClock.get(data)
                3 -> helperSingleWall.get(data)
                4 -> helperInverse.get(data)
                else -> helperNone.get(data)
            } ?: return null

            val getBackground = backgroundMethod(helper.javaClass)
            val usesViewRenderEffect = usesViewRenderEffect(helper)

            val drawable = getBackground.invoke(helper, view, 1f, isAod) as? Drawable ?: return null
            if (!withStroke) {
                strokeClearer?.clear(view, drawable, usesViewRenderEffect)
            }
            // Only mutate corners when Circle / Pill is requested; leave Default completely untouched.
            if (pill) {
                pillApplier?.apply(view, drawable, usesViewRenderEffect)
            }
            return StockResult(drawable, usesViewRenderEffect)
        }
    }

    /** Mutates stock ColorOS glass drawables & view-blur corners in place for Circle / Pill shape. */
    private class PillShapeApplier(loader: ClassLoader) {
        private val float = Float::class.javaPrimitiveType!!

        private val baseDrawable = runCatching {
            Class.forName("com.oplus.posteffect.drawable.BaseDrawable", false, loader)
        }.getOrNull()
        private val cornerParamsClass = runCatching {
            Class.forName("com.oplus.posteffect.params.CornerParams", false, loader)
        }.getOrElse {
            runCatching { Class.forName("com.oplus.posteffect.CornerParams", false, loader) }.getOrNull()
        }
        private val cornerTypeClass = cornerParamsClass?.let {
            runCatching { Class.forName("${it.packageName}.CornerType", false, loader) }.getOrNull()
        }
        private val cornerTypeFull = cornerTypeClass?.let {
            runCatching { it.getField("FULL").get(null) }.getOrNull()
        }
        private val cornerTypeG2 = cornerTypeClass?.let {
            runCatching { it.getField("G2").get(null) }.getOrNull()
        }
        private val cornerCtor = cornerParamsClass?.let { cp ->
            cornerTypeClass?.let { ct ->
                runCatching { cp.getConstructor(ct, float, float) }.getOrNull()
            }
        }
        private val setDrawableCornerRadius = baseDrawable?.let { bd ->
            runCatching { bd.getMethod("setCornerRadius", float) }.getOrNull()
        }
        private val setDrawableCorners = baseDrawable?.let { bd ->
            cornerParamsClass?.let { cp ->
                runCatching { bd.getMethod("setCornerParams", cp) }.getOrNull()
            }
        }

        private val materialUtil = runCatching {
            Class.forName("com.oplus.view.material.OplusMaterialUtil", false, loader)
        }.getOrNull()
        private val viewCornerClass = runCatching {
            Class.forName("com.oplus.view.material.OplusMaterialCornerParams", false, loader)
        }.getOrNull()
        private val viewCornerCtor = viewCornerClass?.let {
            runCatching { it.getConstructor(float, float) }.getOrNull()
        }
        private val setViewCorners = materialUtil?.let { mu ->
            viewCornerClass?.let { vc ->
                runCatching { mu.getMethod("setCornerParams", View::class.java, vc) }.getOrNull()
            }
        }

        fun isBaseDrawable(drawable: Drawable): Boolean = baseDrawable?.isInstance(drawable) == true

        fun apply(
            view: View,
            drawable: Drawable,
            usesViewRenderEffect: Boolean,
            explicitRadius: Float = -1f,
        ) {
            val radius = if (explicitRadius > 0f) {
                explicitRadius
            } else {
                WhatWidgetCardView.cornerRadius(view, CardShape.PILL)
            }
            if (radius <= 0f) return
            val baseCls = baseDrawable
            if (baseCls != null && baseCls.isInstance(drawable)) {
                setDrawableCornerRadius?.let { setRadius ->
                    runCatching { setRadius.invoke(drawable, radius) }
                }
                val setCorners = setDrawableCorners
                val ctor = cornerCtor
                if (setCorners != null && ctor != null) {
                    val params = cornerTypeFull?.let { full ->
                        runCatching { ctor.newInstance(full, radius, 0f) }.getOrNull()
                    } ?: cornerTypeG2?.let { g2 ->
                        runCatching { ctor.newInstance(g2, radius, 0f) }.getOrNull()
                    }
                    if (params != null) {
                        runCatching { setCorners.invoke(drawable, params) }
                    }
                }
            }
            if (usesViewRenderEffect) {
                val setView = setViewCorners
                val ctor = viewCornerCtor
                if (setView != null && ctor != null) {
                    runCatching { setView.invoke(null, view, ctor.newInstance(radius, 0f)) }
                }
            }
        }
    }

    /** Clears gradient contour glow / edge params when the user opts out of contour glow. */
    private class StrokeClearer(loader: ClassLoader) {
        private val float = Float::class.javaPrimitiveType!!
        private val int = Int::class.javaPrimitiveType!!

        private val baseDrawable = Class.forName("com.oplus.posteffect.drawable.BaseDrawable", false, loader)
        private val strokeParamsClass = Class.forName("com.oplus.posteffect.params.GradientStrokeLineParams", false, loader)
        private val shadowParamsClass = Class.forName("com.oplus.posteffect.params.InnerShadowParams", false, loader)
        private val setStroke = baseDrawable.getMethod("setGradientStrokeLineParams", strokeParamsClass)
        private val setShadow = baseDrawable.getMethod("setInnerShadowParams", shadowParamsClass)
        private val zeroStroke = strokeParamsClass.getConstructor(
            Color::class.java,
            float, float, float, float, float, float, float, float, float, float, float, float, float,
        ).newInstance(Color.valueOf(0), 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
        private val zeroShadow = shadowParamsClass.getConstructor(
            Color::class.java,
            float, float, float, float, float, float, float, float, float, float, float, float, float,
        ).newInstance(Color.valueOf(0), 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)

        private val materialUtil = runCatching {
            Class.forName("com.oplus.view.material.OplusMaterialUtil", false, loader)
        }.getOrNull()
        private val edgeParamsClass = runCatching {
            Class.forName("com.oplus.view.material.OplusMaterialEdgeParams", false, loader)
        }.getOrNull()
        private val viewShadowClass = runCatching {
            Class.forName("com.oplus.view.material.OplusMaterialShadowParams", false, loader)
        }.getOrNull()
        private val setEdge = materialUtil?.let { util ->
            edgeParamsClass?.let { cls ->
                runCatching { util.getMethod("setEdgeParams", View::class.java, cls) }.getOrNull()
            }
        }
        private val setViewShadow = materialUtil?.let { util ->
            viewShadowClass?.let { cls ->
                runCatching { util.getMethod("setShadowParams", View::class.java, cls) }.getOrNull()
            }
        }
        private val zeroEdge = edgeParamsClass?.let {
            runCatching { it.getConstructor(int, float, float, float).newInstance(0, 0f, 0f, 0f) }.getOrNull()
        }
        private val zeroViewShadow = viewShadowClass?.let {
            runCatching { it.getConstructor(int, float, float, float).newInstance(0, 0f, 0f, 0f) }.getOrNull()
        }

        fun clear(view: View, drawable: Drawable, usesViewRenderEffect: Boolean) {
            if (baseDrawable.isInstance(drawable)) {
                runCatching { setStroke.invoke(drawable, zeroStroke) }
                runCatching { setShadow.invoke(drawable, zeroShadow) }
            }
            if (usesViewRenderEffect) {
                val edgeMethod = setEdge
                val edgeValue = zeroEdge
                if (edgeMethod != null && edgeValue != null) {
                    runCatching { edgeMethod.invoke(null, view, edgeValue) }
                }
                val shadowMethod = setViewShadow
                val shadowValue = zeroViewShadow
                if (shadowMethod != null && shadowValue != null) {
                    runCatching { shadowMethod.invoke(null, view, shadowValue) }
                }
            }
        }
    }
}
