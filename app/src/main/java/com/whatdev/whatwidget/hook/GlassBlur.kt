package com.whatdev.whatwidget.hook

import android.content.Context
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.view.SurfaceControl
import android.view.View
import com.whatdev.whatwidget.ReleasableDrawable
import com.whatdev.whatwidget.WhatWidgetCardView
import java.lang.reflect.Method

/**
 * Native SurfaceFlinger window glass blur (`com.oplus.posteffect.BlurDrawable`) used for Pure Blur
 * mode and fallback in `com.android.systemui` (never on AOD).
 *
 * Also wraps stock-returned `BlurDrawable` instances so `removeBlurDrawable(false)` is always
 * invoked on detach or replacement, preventing native SurfaceFlinger blur layer leaks.
 */
internal class GlassBlur(private val context: Context) {
    private val int = Int::class.javaPrimitiveType!!
    private val float = Float::class.javaPrimitiveType!!
    private val bool = Boolean::class.javaPrimitiveType!!

    private val getViewRoot = View::class.java.getMethod("getViewRootImpl")
    private val getSurface = getViewRoot.returnType.getMethod("getSurfaceControl")

    private val drawable = type("BlurDrawable").asSubclass(Drawable::class.java)
    private val drawableConstructor = drawable.getConstructor(Context::class.java, SurfaceControl::class.java)
    private val params = type("BlurParam")
    private val wrapping = type("BlurParam\$Wrapping")
    private val mirroredRepeat = wrapping.getField("MIRRORED_REPEAT").get(null)
    private val paramsConstructor = params.getConstructor(int, int)
    private val setBlurType = params.getMethod("setBlurType", int)
    private val setBlurRadius = params.getMethod("setBlurRadius", int)
    private val setMaterialParams = params.getMethod("setMaterialParams", int, int, int, wrapping, float, int)
    private val applyParams = drawable.getMethod("setBlurParamsSync", params)
    private val remove = drawable.getMethod("removeBlurDrawable", bool)

    private val cornerParams = try {
        type("params.CornerParams")
    } catch (_: ClassNotFoundException) {
        type("CornerParams")
    }
    private val cornerType = Class.forName("${cornerParams.packageName}.CornerType", false, context.classLoader)
    private val g2 = cornerType.getField("G2").get(null)
    private val full = runCatching { cornerType.getField("FULL").get(null) }.getOrNull()
    private val cornerConstructor = cornerParams.getConstructor(cornerType, float, float)
    private val setCornerParams = drawable.getMethod("setCornerParams", cornerParams)
    private val setCornerRadius = runCatching { drawable.getMethod("setCornerRadius", float) }.getOrNull()

    /** Returns null if the view's window surface isn't ready yet (caller retries). */
    fun create(view: View, pill: Boolean = false): Drawable? {
        val viewRoot = getViewRoot.invoke(view) ?: return null
        val surface = (getSurface.invoke(viewRoot) as? SurfaceControl)?.takeIf { it.isValid } ?: return null
        val radius = WhatWidgetCardView.cornerRadius(view, if (pill) com.whatdev.whatwidget.CardShape.PILL else com.whatdev.whatwidget.CardShape.DEFAULT)

        (view.background as? Background)?.let { if (it.matches(surface, radius, pill)) return it }

        val blur = paramsConstructor.newInstance(0, 63)
        setBlurType.invoke(blur, 2)
        setBlurRadius.invoke(blur, 250)
        setMaterialParams.invoke(blur, 2, 0x337A7A7A, 0x33262626, mirroredRepeat, 1f, -1)

        val native = drawableConstructor.newInstance(context, surface)
        try {
            applyParams.invoke(native, blur)
            if (pill) {
                setCornerRadius?.let { runCatching { it.invoke(native, radius) } }
            }
            val corner = if (pill && full != null) {
                cornerConstructor.newInstance(full, radius, 0f)
            } else {
                cornerConstructor.newInstance(g2, radius, 3f)
            }
            setCornerParams.invoke(native, corner)
        } catch (failure: Throwable) {
            runCatching { remove.invoke(native, false) }
            throw failure
        }
        return Background(native, surface, radius, pill, remove)
    }

    private fun type(name: String) = Class.forName("com.oplus.posteffect.$name", false, context.classLoader)

    internal class Background(
        private val native: Drawable,
        private val surface: SurfaceControl,
        private val radius: Float,
        private val pill: Boolean,
        private val remove: Method,
    ) : DrawableWrapper(native), ReleasableDrawable {
        private var released = false

        fun matches(surface: SurfaceControl, radius: Float, pill: Boolean) =
            !released && this.surface === surface && this.radius == radius && this.pill == pill

        override fun release() {
            if (released) return
            released = true
            runCatching { remove.invoke(native, false) }
        }
    }

    /** Wraps any stock-returned `com.oplus.posteffect.BlurDrawable` so it releases cleanly. */
    internal class ManagedBlurDrawable(
        private val native: Drawable,
        private val remove: Method,
    ) : DrawableWrapper(native), ReleasableDrawable {
        private var released = false

        override fun release() {
            if (released) return
            released = true
            runCatching { remove.invoke(native, false) }
        }
    }

    companion object {
        private val removeCache = mutableMapOf<Class<*>, Method?>()

        /** If [drawable] exposes `removeBlurDrawable(boolean)`, wrap it for leak-safe teardown. */
        fun wrapIfBlurDrawable(drawable: Drawable): Drawable {
            if (drawable is ReleasableDrawable) return drawable
            val cls = drawable.javaClass
            val remove = synchronized(removeCache) {
                removeCache.getOrPut(cls) {
                    runCatching { cls.getMethod("removeBlurDrawable", Boolean::class.javaPrimitiveType) }
                        .getOrNull()
                }
            } ?: return drawable
            return ManagedBlurDrawable(drawable, remove)
        }
    }
}
