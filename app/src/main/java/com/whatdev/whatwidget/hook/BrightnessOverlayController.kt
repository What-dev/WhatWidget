package com.whatdev.whatwidget.hook

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import com.whatdev.whatwidget.BackgroundMode
import com.whatdev.whatwidget.BrightnessExpandDirection
import com.whatdev.whatwidget.BrightnessSliderView
import com.whatdev.whatwidget.ReleasableDrawable
import com.whatdev.whatwidget.WhatWidgetCardView
import com.whatdev.whatwidget.WhatWidgetSettings
import com.whatdev.whatwidget.WidgetAppearance
import com.whatdev.whatwidget.WidgetKind
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Manages the expanding `1×1` → `1×2` (vertical) or `2×1` (horizontal) lock screen brightness
 * slider overlay inside `com.android.systemui`.
 *
 * Attaches directly to the lock screen root `ViewGroup` (`NotificationShadeWindowView`) so the
 * expanded container shares the same `Window` / `SurfaceControl` and renders with the exact same
 * native ColorOS Stock Glass (`CardMaterial.create`) as regular widgets.
 */
internal class BrightnessOverlayController(
    private val hostContext: Context,
    private val brightnessController: BrightnessController,
    private val materialProvider: () -> CardMaterial?,
    private val preferences: SharedPreferences?,
) {
    private val main = Handler(Looper.getMainLooper())

    private var activeScrim: FrameLayout? = null
    private var activeRoot: ViewGroup? = null
    private var activeAnchor: WhatWidgetCardView? = null
    private var activeCard: FrameLayout? = null
    private var activeBgLayer: View? = null
    private var activeSlider: BrightnessSliderView? = null
    private var activeAnimator: ValueAnimator? = null
    private var brightnessUnsubscribe: (() -> Unit)? = null
    private var anchorDetachListener: View.OnAttachStateChangeListener? = null
    private var screenOffRegistered = false
    private var isCollapsing = false

    private var startRect = Rect()
    private var targetRect = Rect()
    private val rootScreenLoc = IntArray(2)
    private var externalGestureActive = false

    private val autoCollapseRunnable = Runnable { dismiss(animated = true) }

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            dismiss(animated = false)
        }
    }

    /** Toggles the expanded slider for [anchorCard]. */
    fun toggle(anchorCard: WhatWidgetCardView, colorId: Int) {
        if (activeScrim != null) {
            val sameAnchor = activeAnchor === anchorCard
            dismiss(animated = true)
            if (sameAnchor) return
        }
        expand(anchorCard, colorId)
    }

    /** Expands the slider in [direction] from a swipe gesture started on [anchorCard]. */
    fun expandInDirection(
        anchorCard: WhatWidgetCardView,
        colorId: Int,
        direction: BrightnessExpandDirection,
    ) {
        if (activeScrim != null) {
            dismiss(animated = false)
        }
        expand(anchorCard, colorId, forcedDirection = direction, autoCollapseOnOpen = false)
    }

    fun scrubStart(rawX: Float, rawY: Float) {
        val slider = activeSlider ?: return
        if (isCollapsing) return
        main.removeCallbacks(autoCollapseRunnable)
        val localX = rawX - rootScreenLoc[0] - targetRect.left
        val localY = rawY - rootScreenLoc[1] - targetRect.top
        slider.beginExternalScrub(localX, localY, targetRect.width().toFloat(), targetRect.height().toFloat())
    }

    fun scrubMove(rawX: Float, rawY: Float) {
        val slider = activeSlider ?: return
        if (isCollapsing) return
        val localX = rawX - rootScreenLoc[0] - targetRect.left
        val localY = rawY - rootScreenLoc[1] - targetRect.top
        slider.updateExternalScrub(localX, localY, targetRect.width().toFloat(), targetRect.height().toFloat())
    }

    fun scrubEnd(rawX: Float, rawY: Float) {
        externalGestureActive = false
        val slider = activeSlider ?: return
        if (isCollapsing) return
        val localX = rawX - rootScreenLoc[0] - targetRect.left
        val localY = rawY - rootScreenLoc[1] - targetRect.top
        slider.endExternalScrub(localX, localY, targetRect.width().toFloat(), targetRect.height().toFloat())
    }

    fun onFlickRelease() {
        externalGestureActive = false
        if (activeScrim != null && !isCollapsing && WhatWidgetSettings.read(preferences).brightnessAutoCollapse) {
            scheduleAutoCollapse()
        }
    }

    fun close() {
        dismiss(animated = false)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun expand(
        anchorCard: WhatWidgetCardView,
        colorId: Int,
        forcedDirection: BrightnessExpandDirection? = null,
        autoCollapseOnOpen: Boolean = true,
    ) {
        if (!anchorCard.isAttachedToWindow || anchorCard.width <= 0 || anchorCard.height <= 0) return
        val rootView = anchorCard.rootView as? ViewGroup ?: return
        val ctx = anchorCard.context
        val density = ctx.resources.displayMetrics.density
        val settings = WhatWidgetSettings.read(preferences)
        val appearance = settings.effectiveAppearance(WidgetKind.BRIGHTNESS)

        // Cancel any active press scale animation on anchorCard and compute its exact resting
        // layout coordinates inside rootView (ignoring any transient scaleX/scaleY press animation
        // on ColorOS's InstantCardView / WidgetShadowView ancestors that would shift top-left down-right).
        anchorCard.animate().cancel()
        anchorCard.scaleX = 1f
        anchorCard.scaleY = 1f

        rootView.getLocationOnScreen(rootScreenLoc)
        val (localLeft, localTop) = computeRestingOffsetInRoot(anchorCard, rootView)
        val cardW = anchorCard.width
        val cardH = anchorCard.height
        val gapPx = (10f * density).roundToInt()

        val resolvedDir = if (forcedDirection != null && forcedDirection != BrightnessExpandDirection.AUTO) {
            resolveForcedDirection(forcedDirection, rootView, localLeft, localTop, cardW, cardH)
        } else {
            resolveDirection(
                anchorCard = anchorCard,
                rootView = rootView,
                localLeft = localLeft,
                localTop = localTop,
                cardW = cardW,
                cardH = cardH,
                gapPx = gapPx,
                density = density,
                preference = settings.brightnessExpandDirection,
            )
        }
        val isHorizontal = resolvedDir == BrightnessExpandDirection.LEFT ||
            resolvedDir == BrightnessExpandDirection.RIGHT

        // Expand slightly beyond a regular 2×1 / 1×2 tile (2.28×) so it clearly floats above
        // neighboring widgets while keeping all 3 non-expanding edges locked pixel-exact to startRect.
        val targetW = if (isHorizontal) (cardW * EXPAND_SCALE_FACTOR).roundToInt() else cardW
        val targetH = if (isHorizontal) cardH else (cardH * EXPAND_SCALE_FACTOR).roundToInt()

        startRect = Rect(localLeft, localTop, localLeft + cardW, localTop + cardH)
        // Pin all 3 non-expanding edges strictly to startRect so the card never shifts when opening.
        targetRect = when (resolvedDir) {
            BrightnessExpandDirection.DOWN -> Rect(
                startRect.left,
                startRect.top,
                startRect.right,
                (startRect.top + targetH).coerceAtMost(rootView.height),
            )
            BrightnessExpandDirection.UP -> Rect(
                startRect.left,
                (startRect.bottom - targetH).coerceAtLeast(0),
                startRect.right,
                startRect.bottom,
            )
            BrightnessExpandDirection.RIGHT -> Rect(
                startRect.left,
                startRect.top,
                (startRect.left + targetW).coerceAtMost(rootView.width),
                startRect.bottom,
            )
            BrightnessExpandDirection.LEFT -> Rect(
                (startRect.right - targetW).coerceAtLeast(0),
                startRect.top,
                startRect.right,
                startRect.bottom,
            )
            BrightnessExpandDirection.AUTO -> Rect(
                startRect.left,
                startRect.top,
                startRect.right,
                (startRect.top + targetH).coerceAtMost(rootView.height),
            )
        }

        // Full-screen transparent scrim catches outside taps to collapse the slider.
        val scrim = FrameLayout(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            clipChildren = false
            clipToPadding = false
            setOnTouchListener { _, ev ->
                if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                    val card = activeCard
                    if (card != null && !isInsideView(card, ev.x, ev.y)) {
                        dismiss(animated = true)
                    }
                    true
                } else {
                    false
                }
            }
        }

        val expandedCard = FrameLayout(ctx).apply {
            clipChildren = false
            clipToPadding = false
            elevation = 20f * density
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(
                        0,
                        0,
                        view.width,
                        view.height,
                        WhatWidgetCardView.cornerRadius(view, appearance.shape),
                    )
                }
            }
            clipToOutline = true
        }

        val bgLayer = View(ctx).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            background = fallbackBackground(appearance, cardW, cardH)
        }
        expandedCard.addView(
            bgLayer,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )

        val customFg = if (appearance.useCustomForegroundColor) appearance.foregroundColor else null
        val liveBrightness = brightnessController.refreshNow()
        anchorCard.setBrightness(liveBrightness)
        val slider = BrightnessSliderView(ctx, isHorizontal = isHorizontal).apply {
            setCustomForeground(customFg)
            setBrightness(liveBrightness)
            onDragStart = {
                main.removeCallbacks(autoCollapseRunnable)
            }
            onBrightnessDrag = { value ->
                brightnessController.setTemporary(value)
                anchorCard.setBrightness(value)
            }
            onBrightnessCommit = { value ->
                brightnessController.commit(value)
                anchorCard.setBrightness(value)
                if (WhatWidgetSettings.read(preferences).brightnessAutoCollapse) {
                    scheduleAutoCollapse()
                }
            }
        }
        expandedCard.addView(
            slider,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )

        val initialLp = FrameLayout.LayoutParams(startRect.width(), startRect.height()).apply {
            gravity = Gravity.TOP or Gravity.START
            leftMargin = startRect.left
            topMargin = startRect.top
        }
        scrim.addView(expandedCard, initialLp)
        rootView.addView(scrim)

        activeScrim = scrim
        activeRoot = rootView
        activeAnchor = anchorCard
        activeCard = expandedCard
        activeBgLayer = bgLayer
        activeSlider = slider
        isCollapsing = false
        externalGestureActive = !autoCollapseOnOpen

        // Hide the underlying 1×1 card while expanded so glass layers never double-stack.
        anchorCard.alpha = 0f
        anchorCard.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)

        // Observe external brightness updates while the overlay is open.
        brightnessUnsubscribe = brightnessController.observe { value ->
            slider.setBrightness(value)
        }

        // Auto-clean if the underlying widget detaches or the screen turns off.
        val detachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                dismiss(animated = false)
            }
        }
        anchorCard.addOnAttachStateChangeListener(detachListener)
        anchorDetachListener = detachListener

        if (!screenOffRegistered) {
            screenOffRegistered = runCatching {
                hostContext.registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
            }.isSuccess
        }

        // Animate smoothly from 1×1 -> 1×2 (or 2×1) and apply native Stock Glass at target size.
        val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = EXPAND_DURATION_MS
            interpolator = DecelerateInterpolator(2f)
            addUpdateListener { va ->
                val t = va.animatedFraction
                applyInterpolatedRect(expandedCard, startRect, targetRect, t)
                slider.alpha = (0.35f + 0.65f * t).coerceIn(0f, 1f)
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (activeCard !== expandedCard || isCollapsing) return
                    applyNativeMaterial(bgLayer, appearance, colorId)
                    if (settings.brightnessAutoCollapse && !externalGestureActive) {
                        scheduleAutoCollapse()
                    }
                }
            })
        }
        activeAnimator = anim
        anim.start()
        // Apply native material once attached so glass appears immediately during expansion too.
        bgLayer.post {
            if (activeBgLayer === bgLayer && !isCollapsing) {
                applyNativeMaterial(bgLayer, appearance, colorId)
            }
        }
    }

    private fun applyNativeMaterial(bgLayer: View, appearance: WidgetAppearance, colorId: Int) {
        if (!bgLayer.isAttachedToWindow) return
        val material = materialProvider() ?: return
        val drawable = runCatching {
            material.create(bgLayer, appearance, colorId, isAod = false)
        }.getOrNull() ?: return
        replaceBackgroundReleasingOld(bgLayer, drawable)
    }

    private fun scheduleAutoCollapse() {
        main.removeCallbacks(autoCollapseRunnable)
        main.postDelayed(autoCollapseRunnable, AUTO_COLLAPSE_DELAY_MS)
    }

    private fun dismiss(animated: Boolean) {
        main.removeCallbacks(autoCollapseRunnable)
        val scrim = activeScrim ?: return
        val card = activeCard
        if (animated && card != null && !isCollapsing && card.isAttachedToWindow) {
            isCollapsing = true
            activeAnimator?.cancel()
            val curLp = card.layoutParams as? FrameLayout.LayoutParams
            val fromRect = if (curLp != null) {
                Rect(curLp.leftMargin, curLp.topMargin, curLp.leftMargin + curLp.width, curLp.topMargin + curLp.height)
            } else {
                targetRect
            }
            val anim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = COLLAPSE_DURATION_MS
                interpolator = DecelerateInterpolator(1.8f)
                addUpdateListener { va ->
                    val t = va.animatedFraction
                    applyInterpolatedRect(card, fromRect, startRect, t)
                    activeSlider?.alpha = (1f - t * 0.85f).coerceIn(0f, 1f)
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        teardownOverlay(scrim)
                    }
                })
            }
            activeAnimator = anim
            anim.start()
        } else {
            teardownOverlay(scrim)
        }
    }

    private fun teardownOverlay(scrim: FrameLayout) {
        if (activeScrim !== scrim) return
        activeAnimator?.cancel()
        activeAnimator = null
        main.removeCallbacks(autoCollapseRunnable)

        brightnessUnsubscribe?.invoke()
        brightnessUnsubscribe = null

        activeBgLayer?.let { replaceBackgroundReleasingOld(it, null) }
        activeBgLayer = null
        activeSlider = null
        activeCard = null

        activeAnchor?.let { anchor ->
            anchor.alpha = 1f
            anchorDetachListener?.let { anchor.removeOnAttachStateChangeListener(it) }
        }
        activeAnchor = null
        anchorDetachListener = null

        activeRoot?.removeView(scrim)
        activeRoot = null
        activeScrim = null
        isCollapsing = false
        externalGestureActive = false

        if (screenOffRegistered) {
            screenOffRegistered = false
            runCatching { hostContext.unregisterReceiver(screenOffReceiver) }
        }
    }

    /**
     * Resolves expand direction automatically from the widget's position in the lock screen widget
     * container:
     *  - Top edge of a multi-row grid -> UP (1×2)
     *  - Bottom edge of a multi-row grid -> DOWN (1×2)
     *  - Middle row -> LEFT or RIGHT (2×1) into open space without overlapping siblings
     *  - Single-row widget bar -> DOWN (into open space below, avoiding the clock) or UP if low
     */
    private fun resolveForcedDirection(
        direction: BrightnessExpandDirection,
        rootView: ViewGroup,
        localLeft: Int,
        localTop: Int,
        cardW: Int,
        cardH: Int,
    ): BrightnessExpandDirection {
        val minRoomY = (cardH * 0.45f).roundToInt()
        val minRoomX = (cardW * 0.45f).roundToInt()
        return when (direction) {
            BrightnessExpandDirection.DOWN ->
                if (rootView.height - (localTop + cardH) < minRoomY && localTop >= minRoomY) {
                    BrightnessExpandDirection.UP
                } else {
                    direction
                }
            BrightnessExpandDirection.UP ->
                if (localTop < minRoomY && rootView.height - (localTop + cardH) >= minRoomY) {
                    BrightnessExpandDirection.DOWN
                } else {
                    direction
                }
            BrightnessExpandDirection.RIGHT ->
                if (rootView.width - (localLeft + cardW) < minRoomX && localLeft >= minRoomX) {
                    BrightnessExpandDirection.LEFT
                } else {
                    direction
                }
            BrightnessExpandDirection.LEFT ->
                if (localLeft < minRoomX && rootView.width - (localLeft + cardW) >= minRoomX) {
                    BrightnessExpandDirection.RIGHT
                } else {
                    direction
                }
            BrightnessExpandDirection.AUTO -> direction
        }
    }

    private fun resolveDirection(
        anchorCard: View,
        rootView: ViewGroup,
        localLeft: Int,
        localTop: Int,
        cardW: Int,
        cardH: Int,
        gapPx: Int,
        density: Float,
        preference: BrightnessExpandDirection,
    ): BrightnessExpandDirection {
        if (preference != BrightnessExpandDirection.AUTO) return preference

        val safeEdge = (20f * density).roundToInt()
        val safeBottom = (110f * density).roundToInt()
        val expandY = cardH + gapPx
        val expandX = cardW + gapPx

        val canUp = localTop - expandY >= safeEdge
        val canDown = localTop + cardH + expandY <= rootView.height - safeBottom
        val canLeft = localLeft - expandX >= safeEdge
        val canRight = localLeft + cardW + expandX <= rootView.width - safeEdge

        // Locate the widget container grid (nearest ancestor with multiple card children) and
        // collect sibling slot rects in rootView coordinates.
        val rootLoc = IntArray(2)
        rootView.getLocationOnScreen(rootLoc)
        val anchorRect = Rect(localLeft, localTop, localLeft + cardW, localTop + cardH)

        val siblingRects = ArrayList<Rect>()
        val container = findWidgetGridContainer(anchorCard)
        if (container != null) {
            val childLoc = IntArray(2)
            for (i in 0 until container.childCount) {
                val child = container.getChildAt(i)
                if (child.visibility != View.VISIBLE || child.width <= 0 || child.height <= 0) continue
                if (isAncestorOrSelf(child, anchorCard)) continue
                child.getLocationOnScreen(childLoc)
                val r = Rect(
                    childLoc[0] - rootLoc[0],
                    childLoc[1] - rootLoc[1],
                    childLoc[0] - rootLoc[0] + child.width,
                    childLoc[1] - rootLoc[1] + child.height,
                )
                siblingRects += r
            }
        }

        val upRect = Rect(anchorRect.left, anchorRect.top - expandY, anchorRect.right, anchorRect.top)
        val downRect = Rect(anchorRect.left, anchorRect.bottom, anchorRect.right, anchorRect.bottom + expandY)
        val leftRect = Rect(anchorRect.left - expandX, anchorRect.top, anchorRect.left, anchorRect.bottom)
        val rightRect = Rect(anchorRect.right, anchorRect.top, anchorRect.right + expandX, anchorRect.bottom)

        val hasAbove = siblingRects.any { overlaps(it, upRect) }
        val hasBelow = siblingRects.any { overlaps(it, downRect) }
        val hasLeft = siblingRects.any { overlaps(it, leftRect) }
        val hasRight = siblingRects.any { overlaps(it, rightRect) }

        return when {
            // Middle row (widgets both above and below): prefer horizontal open space (left/right).
            hasAbove && hasBelow -> when {
                canRight && !hasRight -> BrightnessExpandDirection.RIGHT
                canLeft && !hasLeft -> BrightnessExpandDirection.LEFT
                canDown -> BrightnessExpandDirection.DOWN
                canUp -> BrightnessExpandDirection.UP
                else -> BrightnessExpandDirection.DOWN
            }

            // Top row of a multi-row container (widget below, nothing above): expand UP.
            !hasAbove && hasBelow -> when {
                canUp -> BrightnessExpandDirection.UP
                canRight && !hasRight -> BrightnessExpandDirection.RIGHT
                canLeft && !hasLeft -> BrightnessExpandDirection.LEFT
                else -> BrightnessExpandDirection.DOWN
            }

            // Bottom row of a multi-row container (widget above, nothing below): expand DOWN.
            hasAbove && !hasBelow -> when {
                canDown -> BrightnessExpandDirection.DOWN
                canRight && !hasRight -> BrightnessExpandDirection.RIGHT
                canLeft && !hasLeft -> BrightnessExpandDirection.LEFT
                else -> BrightnessExpandDirection.UP
            }

            // Single-row widget container (nothing above or below): expand DOWN into open space.
            else -> when {
                canDown -> BrightnessExpandDirection.DOWN
                canUp -> BrightnessExpandDirection.UP
                canRight && !hasRight -> BrightnessExpandDirection.RIGHT
                canLeft && !hasLeft -> BrightnessExpandDirection.LEFT
                else -> BrightnessExpandDirection.DOWN
            }
        }
    }

    private fun findWidgetGridContainer(view: View): ViewGroup? {
        var cur = view.parent
        var depth = 0
        while (cur is ViewGroup && depth < 6) {
            if (cur.javaClass.name.contains("RecyclerView") || cur.childCount > 1) {
                return cur
            }
            cur = cur.parent
            depth++
        }
        return null
    }

    private fun isAncestorOrSelf(candidate: View, target: View): Boolean {
        var cur: Any? = target
        while (cur is View) {
            if (cur === candidate) return true
            cur = cur.parent
        }
        return false
    }

    private fun overlaps(a: Rect, b: Rect): Boolean {
        val inset = min(a.width(), a.height()) / 6
        return a.left + inset < b.right &&
            a.right - inset > b.left &&
            a.top + inset < b.bottom &&
            a.bottom - inset > b.top
    }

    private fun computeRestingOffsetInRoot(view: View, rootView: ViewGroup): Pair<Int, Int> {
        var x = 0f
        var y = 0f
        var cur: View? = view
        while (cur != null && cur !== rootView) {
            x += cur.left - cur.scrollX + cur.translationX
            y += cur.top - cur.scrollY + cur.translationY
            cur = cur.parent as? View
        }
        // Account for rootView padding because scrim is laid out inside rootView's padded content area.
        x -= rootView.paddingLeft
        y -= rootView.paddingTop
        return x.roundToInt() to y.roundToInt()
    }

    private fun applyInterpolatedRect(view: View, from: Rect, to: Rect, t: Float) {
        val lp = view.layoutParams as? FrameLayout.LayoutParams ?: return
        lp.leftMargin = lerp(from.left, to.left, t)
        lp.topMargin = lerp(from.top, to.top, t)
        lp.width = lerp(from.width(), to.width(), t)
        lp.height = lerp(from.height(), to.height(), t)
        view.layoutParams = lp
        view.invalidateOutline()
    }

    private fun lerp(a: Int, b: Int, t: Float): Int = (a + (b - a) * t).roundToInt()

    private fun isInsideView(view: View, x: Float, y: Float): Boolean =
        x >= view.left && x <= view.right && y >= view.top && y <= view.bottom

    private fun fallbackBackground(appearance: WidgetAppearance, w: Int, h: Int): GradientDrawable {
        val color = if (appearance.backgroundMode == BackgroundMode.SOLID) {
            appearance.solidBackgroundColor
        } else {
            0x7828303E
        }
        val shortEdge = min(w, h).toFloat()
        val radius = if (appearance.shape == com.whatdev.whatwidget.CardShape.PILL) {
            shortEdge * 0.5f
        } else {
            shortEdge * 0.27f
        }
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
        }
    }

    private fun replaceBackgroundReleasingOld(view: View, next: android.graphics.drawable.Drawable?) {
        val old = view.background
        if (old === next) return
        if (old is ReleasableDrawable) old.release()
        view.background = next
    }

    private companion object {
        const val EXPAND_SCALE_FACTOR = 2.28f
        const val EXPAND_DURATION_MS = 220L
        const val COLLAPSE_DURATION_MS = 180L
        const val AUTO_COLLAPSE_DELAY_MS = 3_000L
    }
}
