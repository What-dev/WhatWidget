package com.whatdev.whatwidget.hook

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import com.whatdev.whatwidget.BrightnessExpandDirection
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * Shared touch handler for collapsed `1×1` expandable lock screen widgets (`Brightness`, `Sound Mode`).
 *
 * Supports three distinct interactions from the same `1×1` card:
 *  1. **Tap** (`dist < 14dp`): expands in the user's configured direction (`AUTO` / `UP` / `DOWN` / `LEFT` / `RIGHT`).
 *  2. **Quick flick open** (swipe `>= 14dp` and lift before hold engages): expands immediately in the
 *     swiped direction **without** modifying the setting inside.
 *  3. **Drag & hold** (swipe `>= 14dp` and keep holding `>= 160ms` or drag smoothly past the `1×1`
 *     boundary): expands in the swiped direction and continuously forwards live raw screen coordinates
 *     to the expanded slider / selector until finger release.
 */
internal object ExpandableCardSwipeHelper {
    interface Callbacks {
        fun onTap()
        fun onSwipeExpand(direction: BrightnessExpandDirection)
        fun onScrubStart(rawX: Float, rawY: Float)
        fun onCrossTurnStart(anchorRawX: Float, anchorRawY: Float, curRawX: Float, curRawY: Float) {
            onScrubStart(curRawX, curRawY)
        }
        fun onScrubMove(rawX: Float, rawY: Float)
        fun onScrubEnd(rawX: Float, rawY: Float, cancelled: Boolean)
        fun onFlickRelease()
    }

    private enum class State { IDLE, PRESSED, EXPANDED_PENDING, SCRUBBING }

    private const val SWIPE_SLOP_DP = 14f
    private const val CROSS_TURN_SLOP_DP = 16f
    private const val PAST_TILE_EXTRA_DP = 24f
    private const val MAX_SCRUB_ENGAGE_SPEED_DP_PER_SEC = 1200f
    private const val HOLD_TO_SCRUB_DELAY_MS = 160L

    @SuppressLint("ClickableViewAccessibility")
    fun attach(
        card: View,
        enableCrossAxisTurn: Boolean = false,
        callbacks: Callbacks,
    ) {
        val main = Handler(Looper.getMainLooper())
        val density = card.resources.displayMetrics.density
        val swipeSlopPx = SWIPE_SLOP_DP * density
        val crossTurnSlopPx = CROSS_TURN_SLOP_DP * density
        val pastTileExtraPx = PAST_TILE_EXTRA_DP * density
        val maxScrubSpeedPx = MAX_SCRUB_ENGAGE_SPEED_DP_PER_SEC * density

        var state = State.IDLE
        var downRawX = 0f
        var downRawY = 0f
        var expandAnchorRawX = 0f
        var expandAnchorRawY = 0f
        var expandedDir = BrightnessExpandDirection.DOWN
        var lastRawX = 0f
        var lastRawY = 0f
        var velocityTracker: VelocityTracker? = null

        val holdRunnable = Runnable {
            if (state == State.EXPANDED_PENDING && card.isAttachedToWindow) {
                state = State.SCRUBBING
                callbacks.onScrubStart(lastRawX, lastRawY)
            }
        }

        card.setOnClickListener(null)
        card.isClickable = true
        card.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    v.animate().scaleX(0.93f).scaleY(0.93f).setDuration(90L).start()
                    main.removeCallbacks(holdRunnable)
                    velocityTracker?.recycle()
                    velocityTracker = VelocityTracker.obtain().apply { addMovement(event) }
                    downRawX = event.rawX
                    downRawY = event.rawY
                    lastRawX = downRawX
                    lastRawY = downRawY
                    state = State.PRESSED
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (state == State.IDLE) return@setOnTouchListener false
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    velocityTracker?.addMovement(event)
                    lastRawX = event.rawX
                    lastRawY = event.rawY
                    val dx = lastRawX - downRawX
                    val dy = lastRawY - downRawY
                    val dist = hypot(dx, dy)

                    when (state) {
                        State.PRESSED -> {
                            if (dist >= swipeSlopPx) {
                                val dir = if (abs(dx) >= abs(dy)) {
                                    if (dx > 0f) BrightnessExpandDirection.RIGHT else BrightnessExpandDirection.LEFT
                                } else {
                                    if (dy > 0f) BrightnessExpandDirection.DOWN else BrightnessExpandDirection.UP
                                }
                                v.animate().cancel()
                                v.scaleX = 1f
                                v.scaleY = 1f
                                expandAnchorRawX = lastRawX
                                expandAnchorRawY = lastRawY
                                expandedDir = dir
                                state = State.EXPANDED_PENDING
                                callbacks.onSwipeExpand(dir)
                                main.postDelayed(holdRunnable, HOLD_TO_SCRUB_DELAY_MS)
                            }
                        }

                        State.EXPANDED_PENDING -> {
                            val crossFromAnchor = if (
                                expandedDir == BrightnessExpandDirection.UP ||
                                expandedDir == BrightnessExpandDirection.DOWN
                            ) {
                                abs(lastRawX - expandAnchorRawX)
                            } else {
                                abs(lastRawY - expandAnchorRawY)
                            }
                            if (enableCrossAxisTurn && crossFromAnchor >= crossTurnSlopPx) {
                                main.removeCallbacks(holdRunnable)
                                state = State.SCRUBBING
                                callbacks.onCrossTurnStart(expandAnchorRawX, expandAnchorRawY, lastRawX, lastRawY)
                            } else {
                                val cardSpan = min(v.width, v.height).toFloat().coerceAtLeast(48f * density)
                                if (dist >= cardSpan * 0.85f + pastTileExtraPx) {
                                    val tracker = velocityTracker
                                    tracker?.computeCurrentVelocity(1000)
                                    val speed = if (tracker != null) {
                                        hypot(tracker.xVelocity, tracker.yVelocity)
                                    } else {
                                        0f
                                    }
                                    if (speed < maxScrubSpeedPx) {
                                        main.removeCallbacks(holdRunnable)
                                        state = State.SCRUBBING
                                        callbacks.onScrubStart(lastRawX, lastRawY)
                                    }
                                }
                            }
                        }

                        State.SCRUBBING -> {
                            callbacks.onScrubMove(lastRawX, lastRawY)
                        }

                        State.IDLE -> Unit
                    }
                    true
                }

                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL,
                    -> {
                    val cancelled = event.actionMasked == MotionEvent.ACTION_CANCEL
                    main.removeCallbacks(holdRunnable)
                    velocityTracker?.recycle()
                    velocityTracker = null
                    v.parent?.requestDisallowInterceptTouchEvent(false)

                    when (state) {
                        State.PRESSED -> {
                            v.animate().scaleX(1f).scaleY(1f).setDuration(140L).start()
                            if (!cancelled) {
                                callbacks.onTap()
                            }
                        }

                        State.EXPANDED_PENDING -> {
                            callbacks.onFlickRelease()
                        }

                        State.SCRUBBING -> {
                            callbacks.onScrubEnd(event.rawX, event.rawY, cancelled)
                        }

                        State.IDLE -> Unit
                    }
                    state = State.IDLE
                    true
                }

                else -> false
            }
        }
    }
}
