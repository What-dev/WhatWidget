package com.whatdev.whatwidget.hook

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import com.whatdev.whatwidget.WhatWidgetSettings
import com.whatdev.whatwidget.WhatWidgetSpec.TAG
import io.github.libxposed.api.XposedModule
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Detects a press-and-hold gesture on empty areas of the ColorOS 17 lock screen and shows a
 * floating glass pill popup ("Home screen & Style"). Tapping the popup button dismisses it and
 * routes through [KeyguardActivityLauncher] (`ActivityStarter.postStartActivityDismissingKeyguard`),
 * prompting fingerprint/PIN unlock and opening `com.oplus.wallpapers/.personal.PersonalActivity`.
 */
internal class LockScreenLongPressHook(
    private val module: XposedModule,
    private val systemUiLoader: ClassLoader,
) {
    private val main = Handler(Looper.getMainLooper())
    private val preferences: SharedPreferences? by lazy {
        runCatching { module.getRemotePreferences(WhatWidgetSettings.PREFERENCES) }.getOrNull()
    }

    private var launcher: KeyguardActivityLauncher? = null
    private var activePopup: PopupWindow? = null
    private var activeAnchor: View? = null
    private var activeHost: View? = null

    private var tracking = false
    private var downX = 0f
    private var downY = 0f
    private var touchSlop = 24f

    private val couiPopupListWindowClass by lazy {
        runCatching {
            Class.forName("com.coui.appcompat.poplist.COUIPopupListWindow", false, systemUiLoader)
        }.getOrNull()
    }
    private val couiPopupListItemClass by lazy {
        runCatching {
            Class.forName("com.coui.appcompat.poplist.PopupListItem", false, systemUiLoader)
        }.getOrNull()
    }

    private val statusBarStateControllerClass by lazy {
        runCatching {
            Class.forName("com.android.systemui.plugins.statusbar.StatusBarStateController", false, systemUiLoader)
        }.getOrNull()
    }
    private val dependencyClass by lazy {
        runCatching { Class.forName("com.android.systemui.Dependency", false, systemUiLoader) }.getOrNull()
    }
    private val sDependencyField by lazy {
        dependencyClass?.let {
            runCatching {
                it.getDeclaredField("sDependency").apply { isAccessible = true }
            }.getOrNull()
        }
    }
    private val getDependencyInner by lazy {
        dependencyClass?.let { runCatching { it.getMethod("getDependencyInner", Any::class.java) }.getOrNull() }
    }
    private val getStateMethod by lazy {
        statusBarStateControllerClass?.let { runCatching { it.getMethod("getState") }.getOrNull() }
    }
    private val isDozingMethod by lazy {
        statusBarStateControllerClass?.let { runCatching { it.getMethod("isDozing") }.getOrNull() }
    }

    private val autoDismiss = Runnable { dismissPopup() }
    private val triggerLongPress = Runnable {
        if (!tracking) return@Runnable
        tracking = false
        val host = activeHost ?: return@Runnable
        if (!host.isAttachedToWindow || !isOnAwakeKeyguard(host.context)) return@Runnable
        if (!WhatWidgetSettings.read(preferences).lockScreenLongPressMenu) return@Runnable
        host.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        showPopup(host, downX, downY)
    }

    fun install() {
        val windowViewClass = Class.forName(
            "com.android.systemui.shade.NotificationShadeWindowView",
            false,
            systemUiLoader,
        )
        val dispatchTouch = windowViewClass.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java)
        module.hook(dispatchTouch).intercept { chain ->
            val host = chain.thisObject as? View
            val event = chain.getArg(0) as? MotionEvent
            if (host != null && event != null) {
                handleTouch(host, event)
            }
            chain.proceed()
        }
    }

    private fun handleTouch(host: View, event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancelPending()
                val popup = activePopup
                if (popup != null && popup.isShowing) {
                    if (!isTouchInsidePopup(popup, event.rawX, event.rawY)) {
                        dismissPopup()
                    }
                    return
                }
                if (!WhatWidgetSettings.read(preferences).lockScreenLongPressMenu) return
                if (!isOnAwakeKeyguard(host.context)) return
                if (isOverInteractiveChild(host, event.rawX, event.rawY)) return

                activeHost = host
                touchSlop = ViewConfiguration.get(host.context).scaledTouchSlop.toFloat().coerceAtLeast(16f)
                downX = event.rawX
                downY = event.rawY
                tracking = true
                main.postDelayed(triggerLongPress, LONG_PRESS_TIMEOUT_MS)
            }

            MotionEvent.ACTION_MOVE -> {
                if (tracking && hypot(event.rawX - downX, event.rawY - downY) > touchSlop) {
                    cancelPending()
                }
            }

            MotionEvent.ACTION_POINTER_DOWN,
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL,
                -> cancelPending()
        }
    }

    private fun cancelPending() {
        tracking = false
        main.removeCallbacks(triggerLongPress)
    }

    private fun showPopup(host: View, pressRawX: Float, pressRawY: Float) {
        dismissPopup()
        val ctx = host.context
        val appCtx = ctx.applicationContext ?: ctx
        val activityLauncher = launcher ?: KeyguardActivityLauncher(appCtx, module).also { launcher = it }

        if (showCouiPopup(host, pressRawX, pressRawY, activityLauncher)) {
            return
        }
        showFallbackPopup(host, pressRawX, pressRawY, activityLauncher)
    }

    private fun showCouiPopup(
        host: View,
        pressRawX: Float,
        pressRawY: Float,
        activityLauncher: KeyguardActivityLauncher,
    ): Boolean {
        val popupClass = couiPopupListWindowClass ?: return false
        val itemClass = couiPopupListItemClass ?: return false
        val hostGroup = host as? ViewGroup ?: return false

        return runCatching {
            val ctx = host.context
            val themeId = ctx.resources.getIdentifier("Theme.COUI", "style", ctx.packageName)
            val themedCtx = if (themeId != 0) ContextThemeWrapper(ctx, themeId) else ctx

            val popup = popupClass.getConstructor(Context::class.java).newInstance(themedCtx) as PopupWindow
            popup.inputMethodMode = PopupWindow.INPUT_METHOD_NOT_NEEDED

            runCatching {
                popupClass.getMethod("setUseBackgroundBlur", Boolean::class.javaPrimitiveType)
                    .invoke(popup, true)
            }
            runCatching {
                popupClass.getMethod("setDismissWhenLayoutChange", Boolean::class.javaPrimitiveType)
                    .invoke(popup, false)
            }

            val isNight = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                    Configuration.UI_MODE_NIGHT_YES
            val iconColor = if (isNight) 0xE6FFFFFF.toInt() else 0xD9000000.toInt()
            val iconDrawable = StyleMenuIconDrawable(ctx.resources.displayMetrics.density, iconColor)

            val item = itemClass.getConstructor(
                Int::class.javaPrimitiveType,
                String::class.java,
                Boolean::class.javaPrimitiveType,
            ).newInstance(0, "Home screen & Style", true)
            runCatching {
                itemClass.getMethod("setIcon", Drawable::class.java).invoke(item, iconDrawable)
            }

            popupClass.getMethod("setItemList", List::class.java).invoke(popup, listOf(item))

            val clickListener = AdapterView.OnItemClickListener { _, _, _, _ ->
                dismissPopup()
                openStyleSettingsHub(activityLauncher)
            }
            popupClass.getMethod("setOnItemClickListener", AdapterView.OnItemClickListener::class.java)
                .invoke(popup, clickListener)

            val density = ctx.resources.displayMetrics.density
            val marginPx = (16 * density).roundToInt()
            val hostLoc = IntArray(2)
            hostGroup.getLocationOnScreen(hostLoc)
            val localX = (pressRawX - hostLoc[0]).roundToInt()
                .coerceIn(marginPx, (hostGroup.width - marginPx).coerceAtLeast(marginPx))
            val localY = (pressRawY - hostLoc[1]).roundToInt()
                .coerceIn(marginPx, (hostGroup.height - marginPx).coerceAtLeast(marginPx))

            val anchor = View(ctx).apply {
                isClickable = false
                isFocusable = false
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val lp = FrameLayout.LayoutParams(1, 1).apply {
                gravity = Gravity.TOP or Gravity.START
                leftMargin = localX
                topMargin = localY
            }
            hostGroup.addView(anchor, lp)
            activeAnchor = anchor
            activePopup = popup

            val dismissListener = PopupWindow.OnDismissListener {
                main.removeCallbacks(autoDismiss)
                if (activePopup === popup) activePopup = null
                removeAnchor(anchor)
            }
            popupClass.getMethod("setOnDismissListener", PopupWindow.OnDismissListener::class.java)
                .invoke(popup, dismissListener)

            val showMethod = popupClass.getMethod("show", View::class.java, Boolean::class.javaPrimitiveType)
            anchor.post {
                if (activePopup !== popup || !anchor.isAttachedToWindow || anchor.windowToken == null) {
                    removeAnchor(anchor)
                    return@post
                }
                runCatching {
                    showMethod.invoke(popup, anchor, false)
                    main.postDelayed(autoDismiss, AUTO_DISMISS_MS)
                }.onFailure { err ->
                    module.log(Log.WARN, TAG, "COUIPopupListWindow.show failed; falling back", err)
                    dismissPopup()
                    showFallbackPopup(host, pressRawX, pressRawY, activityLauncher)
                }
            }
            true
        }.getOrElse { err ->
            module.log(Log.WARN, TAG, "Could not build COUIPopupListWindow; falling back", err)
            dismissPopup()
            false
        }
    }

    private fun showFallbackPopup(
        host: View,
        pressRawX: Float,
        pressRawY: Float,
        activityLauncher: KeyguardActivityLauncher,
    ) {
        val ctx = host.context
        val density = ctx.resources.displayMetrics.density

        val pill = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val hPad = (20 * density).roundToInt()
            val vPad = (13 * density).roundToInt()
            setPadding(hPad, vPad, hPad, vPad)
            elevation = 12 * density
            background = GradientDrawable().apply {
                setColor(0xE61C2029.toInt())
                cornerRadius = 18f * density
                setStroke((1f * density).roundToInt().coerceAtLeast(1), 0x33FFFFFF)
            }
            isClickable = true
            isFocusable = false
        }

        val label = TextView(ctx).apply {
            text = "Home screen & Style"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            includeFontPadding = false
        }
        pill.addView(label)

        pill.measure(
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        val menuW = pill.measuredWidth
        val menuH = pill.measuredHeight

        val popup = PopupWindow(
            pill,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            false,
        ).apply {
            isOutsideTouchable = true
            elevation = 12 * density
            setOnDismissListener {
                main.removeCallbacks(autoDismiss)
                if (activePopup === this) activePopup = null
            }
        }

        pill.setOnClickListener {
            dismissPopup()
            openStyleSettingsHub(activityLauncher)
        }

        val screenW = ctx.resources.displayMetrics.widthPixels
        val screenH = ctx.resources.displayMetrics.heightPixels
        val marginPx = (16 * density).roundToInt()
        val gapPx = (18 * density).roundToInt()
        val x = (pressRawX - menuW / 2f).roundToInt()
            .coerceIn(marginPx, (screenW - menuW - marginPx).coerceAtLeast(marginPx))
        val preferredAboveY = (pressRawY - menuH - gapPx).roundToInt()
        val y = if (preferredAboveY >= marginPx * 2) {
            preferredAboveY
        } else {
            (pressRawY + gapPx).roundToInt()
                .coerceIn(marginPx, (screenH - menuH - marginPx).coerceAtLeast(marginPx))
        }

        runCatching {
            popup.showAtLocation(host, Gravity.TOP or Gravity.START, x, y)
            activePopup = popup
            main.postDelayed(autoDismiss, AUTO_DISMISS_MS)
        }.onFailure {
            module.log(Log.WARN, TAG, "Could not show lock screen long-press popup", it)
        }
    }

    private fun dismissPopup() {
        main.removeCallbacks(autoDismiss)
        val popup = activePopup
        activePopup = null
        val anchor = activeAnchor
        activeAnchor = null
        if (popup != null) {
            runCatching { if (popup.isShowing) popup.dismiss() }
        }
        if (anchor != null) {
            removeAnchor(anchor)
        }
    }

    private fun removeAnchor(anchor: View) {
        if (activeAnchor === anchor) activeAnchor = null
        val parent = anchor.parent as? ViewGroup ?: return
        runCatching { parent.removeView(anchor) }
    }

    private fun openStyleSettingsHub(activityLauncher: KeyguardActivityLauncher) {
        val actionIntent = Intent("com.oplus.wallpapers.personal.ACTION_LAUNCH_PERSONAL_WALLPAPER")
            .setPackage("com.oplus.wallpapers")
        if (activityLauncher.launch(actionIntent)) return

        val explicitIntent = Intent().setClassName(
            "com.oplus.wallpapers",
            "com.oplus.wallpapers.personal.PersonalActivity",
        )
        if (activityLauncher.launch(explicitIntent)) return

        activityLauncher.launchPackage("com.oplus.wallpapers")
    }

    private fun isOnAwakeKeyguard(context: Context): Boolean {
        val km = context.getSystemService(KeyguardManager::class.java)
        if (km == null || !km.isKeyguardLocked) return false
        val controller = resolveStatusBarStateController() ?: return true
        val state = runCatching { getStateMethod?.invoke(controller) as? Int }.getOrNull() ?: return true
        val dozing = runCatching { isDozingMethod?.invoke(controller) as? Boolean }.getOrNull() ?: false
        // StatusBarState.KEYGUARD == 1
        return state == 1 && !dozing
    }

    private fun resolveStatusBarStateController(): Any? {
        val cls = statusBarStateControllerClass ?: return null
        val dep = runCatching { sDependencyField?.get(null) }.getOrNull() ?: return null
        return runCatching { getDependencyInner?.invoke(dep, cls) }.getOrNull()
    }

    private fun isTouchInsidePopup(popup: PopupWindow, rawX: Float, rawY: Float): Boolean {
        val content = popup.contentView ?: return false
        val loc = IntArray(2)
        content.getLocationOnScreen(loc)
        return rawX >= loc[0] && rawX <= loc[0] + content.width &&
                rawY >= loc[1] && rawY <= loc[1] + content.height
    }

    private fun isOverInteractiveChild(root: View, rawX: Float, rawY: Float): Boolean {
        val hit = findDeepestVisibleView(root, rawX, rawY) ?: return false
        var current: Any? = hit
        while (current is View && current !== root) {
            val name = current.javaClass.name
            if ("InstantCardView" in name ||
                "WhatWidgetCardView" in name ||
                "ExpandableNotificationRow" in name ||
                "OnScreenFingerprint" in name ||
                "QuickAffordance" in name ||
                "KeyguardBottomArea" in name
            ) {
                return true
            }
            if ((current.isClickable || current.isLongClickable) && current.width < root.width * 0.75f) {
                return true
            }
            current = current.parent
        }
        return false
    }

    private fun findDeepestVisibleView(view: View, rawX: Float, rawY: Float): View? {
        if (view.visibility != View.VISIBLE || view.alpha <= 0.01f) return null
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        if (rawX < loc[0] || rawX > loc[0] + view.width || rawY < loc[1] || rawY > loc[1] + view.height) {
            return null
        }
        if (view is ViewGroup) {
            for (i in view.childCount - 1 downTo 0) {
                findDeepestVisibleView(view.getChildAt(i), rawX, rawY)?.let { return it }
            }
        }
        return view
    }

    private class StyleMenuIconDrawable(
        private val density: Float,
        tintColor: Int,
    ) : Drawable() {
        private val sizePx = (20 * density).roundToInt()
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f * density
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = tintColor
        }
        private val rect = RectF()

        override fun getIntrinsicWidth(): Int = sizePx
        override fun getIntrinsicHeight(): Int = sizePx

        override fun draw(canvas: Canvas) {
            val b = bounds
            val w = b.width().toFloat()
            val h = b.height().toFloat()
            val pad = 2.2f * density
            val gap = 2.2f * density
            val cellW = (w - pad * 2f - gap) / 2f
            val cellH = (h - pad * 2f - gap) / 2f
            val r = 2.2f * density

            // Top-left rounded square
            rect.set(b.left + pad, b.top + pad, b.left + pad + cellW, b.top + pad + cellH)
            canvas.drawRoundRect(rect, r, r, strokePaint)

            // Top-right circle (style/accent dot)
            val cx = b.left + pad + cellW + gap + cellW / 2f
            val cy = b.top + pad + cellH / 2f
            canvas.drawCircle(cx, cy, minOf(cellW, cellH) / 2f, strokePaint)

            // Bottom-left rounded square
            rect.set(b.left + pad, b.top + pad + cellH + gap, b.left + pad + cellW, b.bottom - pad)
            canvas.drawRoundRect(rect, r, r, strokePaint)

            // Bottom-right rounded square
            rect.set(b.left + pad + cellW + gap, b.top + pad + cellH + gap, b.right - pad, b.bottom - pad)
            canvas.drawRoundRect(rect, r, r, strokePaint)
        }

        override fun setAlpha(alpha: Int) {
            strokePaint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            strokePaint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java", ReplaceWith("PixelFormat.TRANSLUCENT", "android.graphics.PixelFormat"))
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private companion object {
        const val LONG_PRESS_TIMEOUT_MS = 550L
        const val AUTO_DISMISS_MS = 6000L
    }
}
