package com.whatdev.whatwidget.hook

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.database.ContentObserver
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import com.whatdev.whatwidget.GridSize
import com.whatdev.whatwidget.LockScreenClockStyle
import com.whatdev.whatwidget.WhatWidgetSettings
import com.whatdev.whatwidget.WhatWidgetSpec
import com.whatdev.whatwidget.WhatWidgetSpec.TAG
import io.github.libxposed.api.XposedInterface.HookHandle
import io.github.libxposed.api.XposedModule
import java.lang.ref.WeakReference
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Enables resizing the ColorOS 17 lock screen widget container across all clock styles via:
 *  1. A bottom-left corner pull handle in the lock screen editor (`com.oplus.wallpapers`), anchored
 *     to the right edge of the widget panel. Touch interception runs at `Activity.dispatchTouchEvent`
 *     (for `ThemeEditActivity`, above `CustomViewPager` / `LockscreenFunctionView` / sibling clock
 *     plugins) and at `OutSideTouchHandler.dispatchToRecyclerViewChild` (when `CardEditPanelDialog`
 *     is open).
 *  2. Manual per-clock-style (and global "All Clocks") grid size overrides in WhatWidget's General
 *     tab, synced live via LSPosed remote `SharedPreferences`.
 */
internal class ContainerResizeHook(
    private val module: XposedModule,
    private val loader: ClassLoader,
    private val host: String,
    private val hostContext: Context,
    private val preferences: SharedPreferences?,
) {
    private val main = Handler(Looper.getMainLooper())
    private val hooks = mutableListOf<HookHandle>()

    // Resolved plugin types & members (no hardcoded obfuscated class/field names).
    private val implClass = type("${WhatWidgetSpec.WIDGET_PLUGIN}.container.KeyguardStyleWidgetsImpl")
    private val controllerClass = type("${WhatWidgetSpec.WIDGET_PLUGIN}.container.controller.WidgetsContainerController")
    private val viewModelClass = type("${WhatWidgetSpec.WIDGET_PLUGIN}.container.viewmodel.WidgetsContainerViewModel")
    private val morphologyClass = type("${WhatWidgetSpec.WIDGET_PLUGIN}.container.data.WidgetsMorphology")
    private val intentClass = type("${WhatWidgetSpec.WIDGET_PLUGIN}.container.viewmodel.IUiIntent")
    private val morphologyIntentClass =
        type($$"$${WhatWidgetSpec.WIDGET_PLUGIN}.container.viewmodel.IUiIntent$WidgetsMorphologyChangeIntent")
    private val editBoxClass = type("${WhatWidgetSpec.WIDGET_PLUGIN}.cardcenter.view.EditBoxView")
    private val outsideTouchClass = type("${WhatWidgetSpec.WIDGET_PLUGIN}.cardcenter.touch.OutSideTouchHandler")
    private val cellCalcClass = type("${WhatWidgetSpec.WIDGET_PLUGIN}.container.WidgetCellSizeCalculator")
    private val cellSizeClass = type("${WhatWidgetSpec.WIDGET_PLUGIN}.container.data.CellSize")

    // Pair (obfuscated Kotlin Pair, e.g. kswc.SF / B3.i) resolved dynamically from WidgetsMorphology.getContainerSize().
    private val getContainerSizeMethod: Method = morphologyClass.getMethod("getContainerSize")
    private val pairClass: Class<*> = getContainerSizeMethod.returnType
    private val pairCtor: Constructor<*> = pairClass.getConstructor(Any::class.java, Any::class.java)
    private val pairFields: List<Field> = pairClass.declaredFields
        .filter { !Modifier.isStatic(it.modifiers) && it.type == Any::class.java }
        .onEach { it.isAccessible = true }
    private val pairFirstField: Field = pairFields[0]
    private val pairSecondField: Field = pairFields[1]

    // StateFlow.getValue() resolved dynamically from WidgetsContainerViewModel.getWidgetsMorphology().
    private val getWidgetsMorphologyMethod: Method = viewModelClass.getMethod("getWidgetsMorphology")
    private val getScaleFactorMethod: Method = viewModelClass.getMethod("getScaleFactor")
    private val sendIntentMethod: Method = viewModelClass.getMethod("sendIntent", intentClass)
    private val stateFlowGetValueMethod: Method = getWidgetsMorphologyMethod.returnType.getMethod("getValue")

    // Dynamic ClockStyle adapter:
    //  - ColorOS 17: ViewModel.getClockWidgetConfig() -> StateFlow<ClockWidgetConfigState> -> getClockStyle()
    //  - OxygenOS 16: ViewModel.getClockStyle() -> StateFlow<ClockStyle> directly
    private val getClockWidgetConfigMethod: Method? = runCatching {
        viewModelClass.getMethod("getClockWidgetConfig")
    }.getOrNull()
    private val getDirectClockStyleFlowMethod: Method? = if (getClockWidgetConfigMethod == null) {
        runCatching { viewModelClass.getMethod("getClockStyle") }.getOrNull()
    } else {
        null
    }
    private val clockConfigGetStyleMethod: Method? = if (getClockWidgetConfigMethod != null) {
        runCatching {
            type("${WhatWidgetSpec.WIDGET_PLUGIN}.container.viewmodel.ClockWidgetConfigState")
                .getMethod("getClockStyle")
        }.getOrNull()
    } else {
        null
    }
    private val clockStyleMode: String = when {
        getClockWidgetConfigMethod != null -> "configState"
        getDirectClockStyleFlowMethod != null -> "direct"
        else -> "fallback"
    }

    private val morphologyIntentCtor: Constructor<*> = morphologyIntentClass.getConstructor(morphologyClass)

    // WidgetsMorphology accessors + version-agnostic Kotlin data-class copy$default(...)
    private val getPositionLeft: Method = morphologyClass.getMethod("getPositionLeft")
    private val getPositionRight: Method = morphologyClass.getMethod("getPositionRight")
    private val getAutoCenter: Method = morphologyClass.getMethod("getWidgetsContainerAutoCenter")
    private val getCounter: Method = morphologyClass.getMethod("getCounter")
    private val copyMorphologyDefaultMethod: Method = morphologyClass.declaredMethods.firstOrNull { method ->
        method.name == "copy\$default" &&
            Modifier.isStatic(method.modifiers) &&
            method.parameterCount >= 11
    }?.apply { isAccessible = true }
        ?: throw NoSuchMethodException("WidgetsMorphology.copy\$default not found")
    private val morphologyFieldCount: Int = copyMorphologyDefaultMethod.parameterCount - 3

    // KeyguardStyleWidgetsImpl, WidgetsContainerController & OutSideTouchHandler fields
    private val implControllerField: Field = implClass.getDeclaredField("widgetsContainerController")
        .apply { isAccessible = true }
    private val implGetViewModelMethod: Method = implClass.getDeclaredMethod("getWidgetsContainerViewModel")
        .apply { isAccessible = true }
    private val ctrlViewModelField: Field = controllerClass.getDeclaredField("widgetsContainerViewModel")
        .apply { isAccessible = true }
    private val ctrlCellCalcField: Field = controllerClass.getDeclaredField("cellSizeCalculator")
        .apply { isAccessible = true }
    private val ctrlEditBoxField: Field = controllerClass.getDeclaredField("editBoxView")
        .apply { isAccessible = true }
    private val ctrlButtonControllerField: Field? = runCatching {
        controllerClass.getDeclaredField("buttonController").apply { isAccessible = true }
    }.getOrNull()
    private val buttonVisibleMethod: Method? = runCatching {
        type("${WhatWidgetSpec.WIDGET_PLUGIN}.container.controller.WidgetsButtonController")
            .getDeclaredMethod("buttonVisible")
            .apply { isAccessible = true }
    }.getOrNull()
    private val editBoxIsExpandField: Field? = runCatching {
        editBoxClass.getDeclaredField("isExpand").apply { isAccessible = true }
    }.getOrNull()
    private val outsideScaleField: Field = outsideTouchClass.getDeclaredField("scaleFactor")
        .apply { isAccessible = true }

    // WidgetCellSizeCalculator & CellSize accessors
    private val getCellSizeMethod: Method = cellCalcClass.getMethod("getCellSize")
    private val getCellHSpaceMethod: Method = cellCalcClass.getMethod("getCellHorizontalSpace")
    private val getCellVSpaceMethod: Method = cellCalcClass.getMethod("getCellVerticalSpace")
    private val getCellWidthMethod: Method = cellSizeClass.getMethod("getCellWidth")
    private val getCellHeightMethod: Method = cellSizeClass.getMethod("getCellHeight")

    // Track ALL active plugin instances (ThemeEditActivity creates multiple OplusKeyguardStyleClock
    // instances across ViewPagerAdapter / SmartLayoutPreviewAdapter, so a single ref gets hijacked
    // by offscreen preview cards).
    private val controllersByViewModel = WeakHashMap<Any, WeakReference<Any>>()
    private val handlesByEditBox = WeakHashMap<View, ResizeHandleView>()
    private val controllerByEditBox = WeakHashMap<View, WeakReference<Any>>()
    private val preDrawRegistered = WeakHashMap<View, Boolean>()

    // Clock-plugin baseline morphology per ClockStyle so repeated drags never accumulate drift
    // and resetting to Default restores exact original geometry.
    private data class Baseline(
        val rows: Int,
        val cols: Int,
        val posLeft: Int,
        val posRight: Int,
        val posTop: Int,
        val autoCenter: Boolean,
    )

    private val baselines = mutableMapOf<String, Baseline>()
    private var settingsObserver: ContentObserver? = null
    private var prefsListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    fun install() {
        hookMorphologyChanged()
        hookClockStyleChanged()
        hookMaxWidgetsRow()
        hookOnSizeChangedImmediate()
        observeRemotePreferencesLive()
        if (host == WhatWidgetSpec.EDITOR) {
            hookEditBoxHandle()
            hookThemeEditActivityTouch()
            hookOutsideTouchForDialog()
        } else if (host == WhatWidgetSpec.SYSTEM_UI) {
            observeSystemSettingsLive()
        }
        Log.i(
            TAG,
            "ContainerResizeHook installed in $host " +
                "(clockStyle=$clockStyleMode, morphologyFields=$morphologyFieldCount)",
        )
    }

    fun close() {
        hooks.forEach { it.unhook() }
        hooks.clear()
        settingsObserver?.let { obs ->
            runCatching { hostContext.contentResolver.unregisterContentObserver(obs) }
        }
        settingsObserver = null
        prefsListener?.let { l ->
            runCatching { preferences?.unregisterOnSharedPreferenceChangeListener(l) }
        }
        prefsListener = null
    }

    private fun trackInstance(vm: Any?, controller: Any?) {
        if (vm == null) return
        synchronized(controllersByViewModel) {
            val existing = controllersByViewModel[vm]?.get()
            if (controller != null || existing == null) {
                controllersByViewModel[vm] = WeakReference(controller)
            }
        }
    }

    // ---- 1. Morphology & ClockStyle hooks (both SYSTEM_UI and EDITOR) ----------------------

    private fun hookMorphologyChanged() {
        val method = implClass.getDeclaredMethod("onStyleWidgetsMorphologyChanged", Bundle::class.java)
        hooks += module.hook(method).intercept { chain ->
            val impl = chain.thisObject ?: return@intercept chain.proceed()
            val bundle = chain.getArg(0) as? Bundle ?: return@intercept chain.proceed()

            runCatching {
                val controller = implControllerField.get(impl)
                val vm = implGetViewModelMethod.invoke(impl)
                trackInstance(vm, controller)

                val clockStyle = currentClockStyleName(vm)
                val reason = bundle.getString(KEY_REASON) ?: ""
                val origRows = bundle.getInt(KEY_ROWS, 0)
                val origCols = bundle.getInt(KEY_COLS, 0)
                val origPosLeft = bundle.getInt(KEY_POS_LEFT, Int.MIN_VALUE)
                val origPosRight = bundle.getInt(KEY_POS_RIGHT, Int.MIN_VALUE)
                val origPosTop = bundle.getInt(KEY_POS_TOP, Int.MIN_VALUE)
                val origAutoCenter = bundle.getBoolean(KEY_AUTO_CENTER, false)

                if (origRows > 0 && origCols > 0 && reason !in TEMPORARY_SHRINK_REASONS) {
                    baselines[clockStyle] = Baseline(
                        rows = origRows,
                        cols = origCols,
                        posLeft = origPosLeft,
                        posRight = origPosRight,
                        posTop = origPosTop,
                        autoCenter = origAutoCenter,
                    )
                }

                // Never override temporary notification-shrink / small-clock transitions on live lock screen.
                if (reason in TEMPORARY_SHRINK_REASONS) return@runCatching

                val saved = readEffectiveSavedSize(clockStyle) ?: return@runCatching
                val targetRows = saved.rows
                val targetCols = saved.cols
                if (targetRows <= 0 || targetCols <= 0) return@runCatching

                val pitchX = resolveCellPitch(controller).first
                val newPosLeft = computeRightAnchoredLeft(
                    baselinePosLeft = origPosLeft,
                    baselinePosRight = origPosRight,
                    baselineCols = origCols.takeIf { it > 0 } ?: targetCols,
                    targetCols = targetCols,
                    cellPitchX = pitchX,
                )

                val patched = Bundle(bundle).apply {
                    putInt(KEY_ROWS, targetRows)
                    putInt(KEY_COLS, targetCols)
                    putInt(KEY_ORIGIN_ROWS, targetRows)
                    putInt(KEY_ORIGIN_COLS, targetCols)
                    if (newPosLeft != Int.MIN_VALUE) {
                        putInt(KEY_POS_LEFT, newPosLeft)
                        if (targetCols != origCols) {
                            putBoolean(KEY_AUTO_CENTER, false)
                        }
                    }
                }
                Log.i(
                    TAG,
                    "ContainerResize[$host]: $clockStyle ${origRows}x$origCols -> ${targetRows}x$targetCols " +
                        "(posLeft $origPosLeft -> $newPosLeft, reason=$reason)",
                )
                return@intercept chain.proceed(arrayOf(patched))
            }.onFailure {
                module.log(Log.WARN, TAG, "ContainerResizeHook: morphology override failed", it)
            }

            chain.proceed()
        }
    }

    /**
     * Clock-style change callbacks (`updateWidgetClockStyleAndPhaseState` on ColorOS 17,
     * `clockPositionStyleChanged` on OxygenOS 16) can arrive AFTER the initial
     * `onStyleWidgetsMorphologyChanged` (while `clockStyle` was still `UNDEFINE`). Re-apply the
     * saved size for this instance as soon as the real `ClockStyle` becomes known.
     */
    private fun hookClockStyleChanged() {
        var hookedAny = false
        for (methodName in CLOCK_STYLE_CALLBACK_METHODS) {
            val method = runCatching {
                implClass.getDeclaredMethod(methodName, Bundle::class.java)
            }.getOrNull() ?: continue
            hooks += module.hook(method).intercept { chain ->
                val result = chain.proceed()
                val impl = chain.thisObject
                if (impl != null) {
                    runCatching {
                        val controller = implControllerField.get(impl)
                        val vm = implGetViewModelMethod.invoke(impl)
                        trackInstance(vm, controller)
                        if (vm != null) {
                            main.post { reapplyForInstance(vm, controller) }
                        }
                    }
                }
                result
            }
            hookedAny = true
        }
        if (!hookedAny) {
            module.log(Log.WARN, TAG, "ContainerResizeHook: no clock-style callback found on KeyguardStyleWidgetsImpl")
        }
    }

    // ---- 2. Max row cap & immediate layout application -------------------------------------

    private fun hookMaxWidgetsRow() {
        val method = runCatching {
            controllerClass.getDeclaredMethod("getMaxWidgetsRowByClockStyle")
        }.getOrNull() ?: return
        hooks += module.hook(method).intercept { chain ->
            val controller = chain.thisObject
            val vm = runCatching { controller?.let { ctrlViewModelField.get(it) } }.getOrNull()
            trackInstance(vm, controller)

            val originalMax = (chain.proceed() as? Int) ?: 2
            if (host == WhatWidgetSpec.EDITOR) {
                return@intercept max(originalMax, WhatWidgetSettings.MAX_GRID_ROWS)
            }
            val savedRows = readEffectiveSavedSize(currentClockStyleName(vm))?.rows ?: originalMax
            max(originalMax, savedRows)
        }
    }

    /**
     * Ensures ColorOS 17's `WidgetsContainerController.onSizeChanged(rows, cols, applyImmediately)`
     * applies directly to `CustomLayoutManager` whenever our custom size override is active
     * (instead of parking it indefinitely in `pendingLayoutContainerSize`). Absent on OOS 16, where
     * 2-arg `onSizeChanged(rows, cols)` already applies immediately.
     */
    private fun hookOnSizeChangedImmediate() {
        val method = runCatching {
            controllerClass.getDeclaredMethod(
                "onSizeChanged",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
            )
        }.getOrNull() ?: return
        hooks += module.hook(method).intercept { chain ->
            val controller = chain.thisObject
            val rows = chain.getArg(0) as Int
            val cols = chain.getArg(1) as Int
            val applyNow = chain.getArg(2) as Boolean
            if (!applyNow && controller != null) {
                val vm = runCatching { ctrlViewModelField.get(controller) }.getOrNull()
                val saved = readEffectiveSavedSize(currentClockStyleName(vm))
                if (saved != null && saved.rows == rows && saved.cols == cols) {
                    return@intercept chain.proceed(arrayOf<Any?>(rows, cols, true))
                }
            }
            chain.proceed()
        }
    }

    // ---- 3. Bottom-left pull handle in the Lock Screen Editor (com.oplus.wallpapers) -------

    private fun hookEditBoxHandle() {
        // Capture controller <-> editBoxView binding as soon as the edit box is created.
        runCatching {
            val createDecorator = controllerClass.getDeclaredMethod(
                "createEditBoxDecorator",
                Int::class.javaPrimitiveType,
            )
            hooks += module.hook(createDecorator).intercept { chain ->
                val result = chain.proceed()
                val controller = chain.thisObject
                if (controller != null) {
                    runCatching {
                        val vm = ctrlViewModelField.get(controller)
                        trackInstance(vm, controller)
                        (ctrlEditBoxField.get(controller) as? View)?.let { editBox ->
                            controllerByEditBox[editBox] = WeakReference(controller)
                            main.post { ensureHandleAttached(editBox) }
                        }
                    }
                }
                result
            }
        }

        runCatching {
            val setUpMethod = editBoxClass.getDeclaredMethod("setUp", Array<View>::class.java)
            hooks += module.hook(setUpMethod).intercept { chain ->
                val result = chain.proceed()
                (chain.thisObject as? View)?.let { editBox ->
                    main.post { ensureHandleAttached(editBox) }
                }
                result
            }
        }

        val renderMethod = editBoxClass.getDeclaredMethod(
            "renderEditState",
            Int::class.javaObjectType,
            Boolean::class.javaPrimitiveType,
        )
        hooks += module.hook(renderMethod).intercept { chain ->
            val result = chain.proceed()
            (chain.thisObject as? View)?.let { editBox ->
                main.post { ensureHandleAttached(editBox) }
            }
            result
        }

        val alignMethod = editBoxClass.getDeclaredMethod("alignWithTargetViews")
        hooks += module.hook(alignMethod).intercept { chain ->
            val result = chain.proceed()
            (chain.thisObject as? View)?.let { editBox ->
                syncHandleGeometry(editBox)
            }
            result
        }

        // Flux themes (e.g. Live Clock / Make Your Moment) collapse the empty widget slot into a
        // "+ Widget" pill via EditBoxView.setIsExpand(false) until the user taps it.
        runCatching {
            val setIsExpandMethod = editBoxClass.getDeclaredMethod("setIsExpand", Boolean::class.javaPrimitiveType)
            hooks += module.hook(setIsExpandMethod).intercept { chain ->
                val result = chain.proceed()
                (chain.thisObject as? View)?.let { editBox ->
                    main.post { syncHandleGeometry(editBox) }
                }
                result
            }
        }
    }

    /**
     * Hooks `Activity.dispatchTouchEvent` in `com.oplus.wallpapers` for `ThemeEditActivity` (and
     * `ThemeEditForPadActivity`). Because `ThemeEditActivity` sits ABOVE `CustomViewPager`,
     * `LockscreenFunctionView`, and the sibling `personality.clocks` / `KeyguardBaseUIPlugin`
     * views inside `OplusKeyguardStyleClock`, intercepting here guarantees drags on the bottom-left
     * handle are never stolen or blocked by any parent or sibling layer.
     */
    private fun hookThemeEditActivityTouch() {
        runCatching {
            val dispatchMethod = Activity::class.java.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java)
            hooks += module.hook(dispatchMethod).intercept { chain ->
                val activity = chain.thisObject as? Activity
                val ev = chain.getArg(0) as? MotionEvent
                if (activity != null && ev != null && activity.javaClass.name.contains("ThemeEdit")) {
                    val target = findHandleForScreenTouch(ev, explicitScale = null)
                    if (target != null && target.handleTouchEvent(ev)) {
                        return@intercept true
                    }
                }
                chain.proceed()
            }
        }.onFailure {
            module.log(Log.WARN, TAG, "ContainerResizeHook: could not hook Activity.dispatchTouchEvent", it)
        }
    }

    /**
     * When the Add Widgets bottom sheet (`CardEditPanelDialog`) is open, it sits in a separate
     * full-screen `Dialog` window above `ThemeEditActivity` and forwards touches above the sheet
     * through `OutSideTouchHandler.dispatchToRecyclerViewChild(RecyclerView, MotionEvent)`.
     */
    private fun hookOutsideTouchForDialog() {
        runCatching {
            val rvClass = Class.forName("androidx.recyclerview.widget.RecyclerView", false, loader)
            val dispatchOutside = outsideTouchClass.getDeclaredMethod(
                "dispatchToRecyclerViewChild",
                rvClass,
                MotionEvent::class.java,
            )
            hooks += module.hook(dispatchOutside).intercept { chain ->
                val ev = chain.getArg(1) as? MotionEvent
                val handlerObj = chain.thisObject
                if (ev != null) {
                    val scale = runCatching { (outsideScaleField.get(handlerObj) as? Float) ?: 1f }
                        .getOrDefault(1f)
                        .coerceAtLeast(0.25f)
                    val target = findHandleForScreenTouch(ev, explicitScale = scale)
                    if (target != null && target.handleTouchEvent(ev)) {
                        return@intercept true
                    }
                }
                chain.proceed()
            }
        }.onFailure {
            module.log(Log.WARN, TAG, "ContainerResizeHook: could not hook OutSideTouchHandler", it)
        }
    }

    private fun findHandleForScreenTouch(ev: MotionEvent, explicitScale: Float?): ResizeHandleView? {
        val visibleHandles = handlesByEditBox.values.filter {
            it.isAttachedToWindow && it.isShown && it.visibility == View.VISIBLE && it.alpha > 0.05f
        }
        visibleHandles.firstOrNull { it.isDragging }?.let { return it }
        if (ev.actionMasked != MotionEvent.ACTION_DOWN) return null
        return visibleHandles.firstOrNull { it.hitsScreenPoint(ev.rawX, ev.rawY, explicitScale) }
    }

    private fun ensureHandleAttached(editBox: View) {
        val parent = editBox.parent as? ViewGroup ?: return
        var handle = handlesByEditBox[editBox]
        if (handle == null || handle.parent !== parent) {
            (handle?.parent as? ViewGroup)?.removeView(handle)
            handle = ResizeHandleView(editBox.context, WeakReference(editBox)).also { hv ->
                parent.clipChildren = false
                parent.clipToPadding = false
                val sizePx = dp(editBox.context, HANDLE_VIEW_DP)
                parent.addView(hv, ViewGroup.LayoutParams(sizePx, sizePx))
                hv.elevation = editBox.elevation + dp(editBox.context, 6f)
                hv.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    syncHandleGeometry(editBox)
                }
            }
            handlesByEditBox[editBox] = handle
            editBox.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                syncHandleGeometry(v)
            }
        }
        if (preDrawRegistered[editBox] != true) {
            preDrawRegistered[editBox] = true
            val ref = WeakReference(editBox)
            editBox.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    val v = ref.get() ?: return true
                    syncHandleGeometry(v)
                    return true
                }
            })
        }
        syncHandleGeometry(editBox)
    }

    private fun isEditBoxExpanded(editBox: View): Boolean {
        val isExpand = editBoxIsExpandField?.let { f ->
            runCatching { f.getBoolean(editBox) }.getOrNull()
        }
        if (isExpand == false) return false
        val controller = controllerByEditBox[editBox]?.get()
        val buttonCtrl = controller?.let { ctrl ->
            ctrlButtonControllerField?.let { f -> runCatching { f.get(ctrl) }.getOrNull() }
        }
        val btnVisible = buttonVisibleMethod
        if (buttonCtrl != null && btnVisible != null) {
            val showingButton = runCatching { btnVisible.invoke(buttonCtrl) as? Boolean }.getOrNull()
            if (showingButton == true) return false
        }
        return true
    }

    private fun syncHandleGeometry(editBox: View) {
        val handle = handlesByEditBox[editBox] ?: return
        val visible = editBox.isAttachedToWindow &&
            editBox.isShown &&
            editBox.width > 0 &&
            editBox.height > 0 &&
            editBox.alpha > 0.05f &&
            isEditBoxExpanded(editBox)
        val targetVis = if (visible) View.VISIBLE else View.GONE
        if (handle.visibility != targetVis) {
            handle.visibility = targetVis
        }
        if (!visible) return

        val sizePx = dp(editBox.context, HANDLE_VIEW_DP)
        if (handle.width != sizePx || handle.height != sizePx) {
            handle.measure(
                View.MeasureSpec.makeMeasureSpec(sizePx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(sizePx, View.MeasureSpec.EXACTLY),
            )
            handle.layout(handle.left, handle.top, handle.left + sizePx, handle.top + sizePx)
        }

        // Subtract handle.left / handle.top so ConstraintLayout padding never double-offsets the handle.
        val half = sizePx * 0.5f
        val targetTx = (editBox.left - handle.left) - half + editBox.translationX
        val targetTy = (editBox.bottom - handle.top) - half + editBox.translationY
        if (handle.translationX != targetTx) handle.translationX = targetTx
        if (handle.translationY != targetTy) handle.translationY = targetTy
        if (handle.alpha != editBox.alpha) handle.alpha = editBox.alpha
    }

    // ---- 4. Live settings sync (remote prefs from General tab + Settings.System from drag) -

    private fun observeRemotePreferencesLive() {
        val prefs = preferences ?: return
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null ||
                key == WhatWidgetSettings.KEY_CONTAINER_SIZES ||
                key == WhatWidgetSettings.KEY_CONTAINER_SIZES_TS
            ) {
                main.post { reapplySavedSizeToAllInstances() }
            }
        }
        runCatching {
            prefs.registerOnSharedPreferenceChangeListener(listener)
            prefsListener = listener
        }
    }

    private fun observeSystemSettingsLive() {
        val uri = Settings.System.getUriFor(SETTINGS_KEY) ?: return
        val observer = object : ContentObserver(main) {
            override fun onChange(selfChange: Boolean) {
                reapplySavedSizeToAllInstances()
            }
        }
        runCatching {
            hostContext.contentResolver.registerContentObserver(uri, false, observer)
            settingsObserver = observer
        }.onFailure {
            module.log(Log.WARN, TAG, "ContainerResizeHook: could not observe $SETTINGS_KEY", it)
        }
    }

    private fun reapplySavedSizeToAllInstances() {
        val snapshot: List<Pair<Any, Any?>> = synchronized(controllersByViewModel) {
            controllersByViewModel.entries.map { (vm, ctrlRef) -> vm to ctrlRef.get() }
        }
        for ((vm, controller) in snapshot) {
            reapplyForInstance(vm, controller)
        }
    }

    private fun reapplyForInstance(vm: Any, controller: Any?) {
        val clockStyle = currentClockStyleName(vm)
        val saved = readEffectiveSavedSize(clockStyle)
        if (saved != null) {
            Log.i(TAG, "ContainerResize[$host]: live reapply $clockStyle -> ${saved.label()}")
            dispatchResize(vm, controller, clockStyle, saved.rows, saved.cols)
        } else {
            val base = baselines[clockStyle] ?: return
            Log.i(TAG, "ContainerResize[$host]: live reset $clockStyle -> ${base.rows}x${base.cols}")
            dispatchResize(vm, controller, clockStyle, base.rows, base.cols)
        }
    }

    // ---- Resize dispatch & geometry helpers ------------------------------------------------

    private fun resolveControllerAndViewModel(editBox: View?): Pair<Any?, Any?> {
        val boundCtrl = editBox?.let { controllerByEditBox[it]?.get() }
        if (boundCtrl != null) {
            val boundVm = runCatching { ctrlViewModelField.get(boundCtrl) }.getOrNull()
            if (boundVm != null) return boundCtrl to boundVm
        }
        synchronized(controllersByViewModel) {
            val entry = controllersByViewModel.entries.lastOrNull()
            if (entry != null) return entry.value.get() to entry.key
        }
        return null to null
    }

    private fun dispatchResize(
        vm: Any,
        controller: Any?,
        clockStyle: String,
        targetRows: Int,
        targetCols: Int,
    ) {
        runCatching {
            val morphologyFlow = getWidgetsMorphologyMethod.invoke(vm) ?: return
            val currentMorphology = stateFlowGetValueMethod.invoke(morphologyFlow) ?: return

            val curLeft = getPositionLeft.invoke(currentMorphology) as Int
            val curRight = getPositionRight.invoke(currentMorphology) as Int
            val curAutoCenter = getAutoCenter.invoke(currentMorphology) as Boolean
            val curCounter = getCounter.invoke(currentMorphology) as Int
            val curPair = getContainerSizeMethod.invoke(currentMorphology)
            val curCols = if (curPair != null) (pairSecondField.get(curPair) as? Number)?.toInt() ?: 2 else 2

            val baseline = baselines[clockStyle]
            val basePosLeft = baseline?.posLeft ?: curLeft
            val basePosRight = baseline?.posRight ?: curRight
            val baseCols = baseline?.cols ?: curCols
            val baseAutoCenter = baseline?.autoCenter ?: curAutoCenter

            val pitchX = resolveCellPitch(controller).first
            val newPosLeft = computeRightAnchoredLeft(
                baselinePosLeft = basePosLeft,
                baselinePosRight = basePosRight,
                baselineCols = baseCols,
                targetCols = targetCols,
                cellPitchX = pitchX,
            )
            val newAutoCenter = if (newPosLeft != Int.MIN_VALUE && targetCols != baseCols) false else baseAutoCenter
            val nextCounter = if (curCounter >= Int.MAX_VALUE - 1) Int.MIN_VALUE else curCounter + 1
            val newSizePair = pairCtor.newInstance(targetRows, targetCols)

            val updatedMorphology = invokeCopyMorphology(
                currentMorphology = currentMorphology,
                newSizePair = newSizePair,
                newPosLeft = newPosLeft,
                reason = REASON_CONTAINER_SIZE_CHANGED,
                newAutoCenter = newAutoCenter,
                nextCounter = nextCounter,
            ) ?: return
            val intent = morphologyIntentCtor.newInstance(updatedMorphology)
            sendIntentMethod.invoke(vm, intent)
        }.onFailure {
            module.log(Log.WARN, TAG, "ContainerResizeHook: dispatchResize(${targetRows}x$targetCols) failed", it)
        }
    }

    /**
     * Copies `WidgetsMorphology` via Kotlin's generated `copy$default(...)` using a bitmask so all
     * version-specific fields (8 fields on OOS 16, 11 fields on ColorOS 17, or future additions)
     * are preserved untouched while overriding only the fields needed for resize.
     */
    private fun invokeCopyMorphology(
        currentMorphology: Any,
        newSizePair: Any,
        newPosLeft: Int,
        reason: String,
        newAutoCenter: Boolean,
        nextCounter: Int,
    ): Any? {
        val paramTypes = copyMorphologyDefaultMethod.parameterTypes
        val args = arrayOfNulls<Any?>(paramTypes.size)
        args[0] = currentMorphology

        for (i in 0 until morphologyFieldCount) {
            args[i + 1] = defaultValueFor(paramTypes[i + 1])
        }

        // Start with all bits set (1 = keep existing field on `currentMorphology`).
        var mask = if (morphologyFieldCount >= 31) -1 else (1 shl morphologyFieldCount) - 1

        // Field 0: containerSize (Pair<Int, Int>)
        args[1] = newSizePair
        mask = mask and (1 shl 0).inv()

        // Field 1: positionLeft (Int)
        if (newPosLeft != Int.MIN_VALUE) {
            args[2] = newPosLeft
            mask = mask and (1 shl 1).inv()
        }

        // Field 4: morphologyChangeReason (String)
        args[5] = reason
        mask = mask and (1 shl 4).inv()

        // Field 5: widgetsContainerAutoCenter (Boolean)
        args[6] = newAutoCenter
        mask = mask and (1 shl 5).inv()

        // Field 6: counter (Int)
        args[7] = nextCounter
        mask = mask and (1 shl 6).inv()

        // Field 10 (ColorOS 17+): originalContainerSize (Pair<Int, Int>)
        if (morphologyFieldCount > 10 && paramTypes[11] == pairClass) {
            args[11] = newSizePair
            mask = mask and (1 shl 10).inv()
        }

        args[morphologyFieldCount + 1] = mask
        args[morphologyFieldCount + 2] = null
        return copyMorphologyDefaultMethod.invoke(null, *args)
    }

    private fun defaultValueFor(type: Class<*>): Any? = when (type) {
        Int::class.javaPrimitiveType -> 0
        Boolean::class.javaPrimitiveType -> false
        Long::class.javaPrimitiveType -> 0L
        Float::class.javaPrimitiveType -> 0f
        Double::class.javaPrimitiveType -> 0.0
        Short::class.javaPrimitiveType -> 0.toShort()
        Byte::class.javaPrimitiveType -> 0.toByte()
        Char::class.javaPrimitiveType -> '\u0000'
        else -> null
    }

    private fun computeRightAnchoredLeft(
        baselinePosLeft: Int,
        baselinePosRight: Int,
        baselineCols: Int,
        targetCols: Int,
        cellPitchX: Int,
    ): Int {
        if (baselinePosLeft == Int.MIN_VALUE || cellPitchX <= 0) return baselinePosLeft
        val deltaCols = targetCols - baselineCols
        val minLeft = if (baselinePosRight != Int.MIN_VALUE) baselinePosRight.coerceAtLeast(0) else 0
        return (baselinePosLeft - deltaCols * cellPitchX).coerceAtLeast(minLeft)
    }

    private fun resolveCellPitch(controller: Any?): Pair<Int, Int> {
        if (controller != null) {
            runCatching {
                val calc = ctrlCellCalcField.get(controller) ?: return@runCatching
                val cellSize = getCellSizeMethod.invoke(calc) ?: return@runCatching
                val w = getCellWidthMethod.invoke(cellSize) as Int
                val h = getCellHeightMethod.invoke(cellSize) as Int
                val hSpace = getCellHSpaceMethod.invoke(calc) as Int
                val vSpace = getCellVSpaceMethod.invoke(calc) as Int
                if (w > 0 && h > 0) return (w + hSpace) to (h + vSpace)
            }
        }
        val fallback = dp(hostContext, 80f)
        return fallback to fallback
    }

    private fun currentClockStyleName(vm: Any?): String {
        if (vm != null) {
            runCatching {
                // Path A (ColorOS 17): ViewModel.getClockWidgetConfig() -> StateFlow<ClockWidgetConfigState> -> getClockStyle()
                getClockWidgetConfigMethod?.let { cfgMethod ->
                    val flow = cfgMethod.invoke(vm) ?: return@runCatching
                    val state = stateFlowGetValueMethod.invoke(flow) ?: return@runCatching
                    val styleGetter = clockConfigGetStyleMethod ?: state.javaClass.getMethod("getClockStyle")
                    val style = styleGetter.invoke(state) ?: return@runCatching
                    return style.toString()
                }
                // Path B (OxygenOS 16): ViewModel.getClockStyle() -> StateFlow<ClockStyle> directly
                getDirectClockStyleFlowMethod?.let { styleFlowMethod ->
                    val flow = styleFlowMethod.invoke(vm) ?: return@runCatching
                    val style = stateFlowGetValueMethod.invoke(flow) ?: return@runCatching
                    return style.toString()
                }
            }
        }
        return DEFAULT_CLOCK_STYLE
    }

    // ---- Persistence (Remote Prefs from General tab + Settings.System from drag handle) ----

    private fun readSystemSavedSizes(): MutableMap<String, GridSize> {
        val raw = runCatching {
            Settings.System.getString(hostContext.contentResolver, SETTINGS_KEY)
        }.getOrNull()
        return LinkedHashMap(WhatWidgetSettings.decodeContainerSizes(raw))
    }

    private fun readRemoteSavedSizes(): Map<String, GridSize> {
        val prefs = preferences ?: return emptyMap()
        val raw = runCatching { prefs.getString(WhatWidgetSettings.KEY_CONTAINER_SIZES, null) }.getOrNull()
        return WhatWidgetSettings.decodeContainerSizes(raw)
    }

    private fun lookupWithAllClocksFallback(map: Map<String, GridSize>, clockStyle: String): GridSize? =
        map[clockStyle] ?: map[LockScreenClockStyle.ALL_CLOCKS.colorOsName]

    private fun readEffectiveSavedSize(clockStyle: String): GridSize? {
        val remoteTs = runCatching {
            preferences?.getLong(WhatWidgetSettings.KEY_CONTAINER_SIZES_TS, 0L) ?: 0L
        }.getOrDefault(0L)
        val sysTs = runCatching {
            Settings.System.getLong(hostContext.contentResolver, SETTINGS_TS_KEY, 0L)
        }.getOrDefault(0L)

        val remoteMap = readRemoteSavedSizes()
        val sysMap = readSystemSavedSizes()

        return when {
            remoteTs >= sysTs && remoteTs > 0L -> lookupWithAllClocksFallback(remoteMap, clockStyle)
            sysTs > remoteTs -> lookupWithAllClocksFallback(sysMap, clockStyle)
                ?: lookupWithAllClocksFallback(remoteMap, clockStyle)
            else -> lookupWithAllClocksFallback(remoteMap, clockStyle)
                ?: lookupWithAllClocksFallback(sysMap, clockStyle)
        }
    }

    private fun persistDraggedSize(clockStyle: String, rows: Int, cols: Int) {
        runCatching {
            val remoteTs = runCatching {
                preferences?.getLong(WhatWidgetSettings.KEY_CONTAINER_SIZES_TS, 0L) ?: 0L
            }.getOrDefault(0L)
            val sysTs = runCatching {
                Settings.System.getLong(hostContext.contentResolver, SETTINGS_TS_KEY, 0L)
            }.getOrDefault(0L)
            val map = LinkedHashMap(if (remoteTs >= sysTs && remoteTs > 0L) readRemoteSavedSizes() else readSystemSavedSizes())
            map[clockStyle] = GridSize(rows, cols)
            val encoded = WhatWidgetSettings.encodeContainerSizes(map)
            Settings.System.putLong(hostContext.contentResolver, SETTINGS_TS_KEY, System.currentTimeMillis())
            Settings.System.putString(hostContext.contentResolver, SETTINGS_KEY, encoded)
            Log.i(TAG, "ContainerResize[$host]: saved dragged size $clockStyle=${rows}x$cols")
        }.onFailure {
            module.log(Log.WARN, TAG, "ContainerResizeHook: failed to save ${rows}x$cols for $clockStyle", it)
        }
    }

    // ---- Minimal bottom-left corner pull handle with oversized touch box -------------------

    private inner class ResizeHandleView(
        context: Context,
        private val editBoxRef: WeakReference<View>,
    ) : View(context) {
        private val density = context.resources.displayMetrics.density
        var isDragging = false
            private set

        private var startRawX = 0f
        private var startRawY = 0f
        private var startRows = 2
        private var startCols = 2
        private var lastRows = 2
        private var lastCols = 2
        private var maxColsForDrag = 4
        private var maxRowsForDrag = WhatWidgetSettings.MAX_GRID_ROWS
        private var effectivePitchX = 1f
        private var effectivePitchY = 1f
        private var activeClockStyle = DEFAULT_CLOCK_STYLE
        private val screenLoc = IntArray(2)

        private val arcPath = Path()
        private val arcRect = RectF()
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            color = Color.argb(235, 255, 255, 255)
            strokeWidth = 4.5f * density
            setShadowLayer(3.5f * density, 0f, 1.5f * density, Color.argb(130, 0, 0, 0))
        }

        init {
            isClickable = true
            isFocusable = false
            setLayerType(LAYER_TYPE_SOFTWARE, null)
            contentDescription = "Resize widget box"
        }

        private fun resolveCornerRadiusPx(): Float {
            val defaultR = HANDLE_CORNER_RADIUS_DP * density
            val editBox = editBoxRef.get() ?: return defaultR
            val minSide = minOf(editBox.width, editBox.height).toFloat()
            if (minSide <= 0f) return defaultR
            val maxFromBox = minSide * 0.35f
            val maxFromView = if (width > 0) width * 0.5f - 4f * density else defaultR
            val maxR = minOf(maxFromBox, maxFromView).coerceAtLeast(1f)
            return defaultR.coerceAtMost(maxR)
        }

        /**
         * Oversized on-screen hit test centered along the curved bottom-left corner arc
         * (ignoring offscreen ViewPager preview cards whose corner lies outside display bounds).
         */
        fun hitsScreenPoint(rawX: Float, rawY: Float, explicitScale: Float? = null): Boolean {
            if (visibility != VISIBLE || !isShown || width <= 0 || height <= 0) return false
            val scale = explicitScale ?: run {
                val (_, vm) = resolveControllerAndViewModel(editBoxRef.get())
                runCatching { vm?.let { getScaleFactorMethod.invoke(it) as? Float } ?: 1f }
                    .getOrDefault(1f)
                    .coerceAtLeast(0.25f)
            }
            getLocationOnScreen(screenLoc)
            val curveInset = resolveCornerRadiusPx() * 0.293f * scale
            val cornerX = screenLoc[0] + width * scale * 0.5f + curveInset - HANDLE_HIT_OUTWARD_BIAS_DP * density
            val cornerY = screenLoc[1] + height * scale * 0.5f - curveInset + HANDLE_HIT_OUTWARD_BIAS_DP * density
            val dm = context.resources.displayMetrics
            if (cornerX < -HANDLE_SCREEN_HIT_RADIUS_DP * density ||
                cornerX > dm.widthPixels + HANDLE_SCREEN_HIT_RADIUS_DP * density ||
                cornerY < -HANDLE_SCREEN_HIT_RADIUS_DP * density ||
                cornerY > dm.heightPixels + HANDLE_SCREEN_HIT_RADIUS_DP * density
            ) {
                return false
            }
            val hitRadius = HANDLE_SCREEN_HIT_RADIUS_DP * density
            return abs(rawX - cornerX) <= hitRadius && abs(rawY - cornerY) <= hitRadius
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val cx = width * 0.5f
            val cy = height * 0.5f
            val r = resolveCornerRadiusPx()
            val lead = 2.5f * density

            strokePaint.strokeWidth = (if (isDragging) 5.5f else 4.5f) * density
            strokePaint.color = if (isDragging) Color.WHITE else Color.argb(235, 255, 255, 255)

            // Smooth circular quarter-arc wrapping the rounded bottom-left corner of EditBoxView,
            // matching ColorOS's native clock resize corner handle.
            arcRect.set(cx, cy - 2f * r, cx + 2f * r, cy)
            arcPath.reset()
            arcPath.moveTo(cx, cy - r - lead)
            arcPath.lineTo(cx, cy - r)
            arcPath.arcTo(arcRect, 180f, -90f, false)
            arcPath.lineTo(cx + r + lead, cy)
            canvas.drawPath(arcPath, strokePaint)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            return handleTouchEvent(event) || super.onTouchEvent(event)
        }

        fun handleTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val (controller, vm) = resolveControllerAndViewModel(editBoxRef.get())
                    if (vm == null) {
                        Log.w(TAG, "ResizeHandle: ACTION_DOWN ignored (ViewModel not yet bound)")
                        return false
                    }
                    val (curRows, curCols) = readCurrentGridSize(vm) ?: return false

                    isDragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                    startRawX = event.rawX
                    startRawY = event.rawY
                    startRows = curRows
                    startCols = curCols
                    lastRows = curRows
                    lastCols = curCols
                    activeClockStyle = currentClockStyleName(vm)

                    val scale = runCatching { (getScaleFactorMethod.invoke(vm) as? Float) ?: 1f }
                        .getOrDefault(1f)
                        .coerceAtLeast(0.25f)
                    val (pitchX, pitchY) = resolveCellPitch(controller)
                    effectivePitchX = (pitchX * scale).coerceAtLeast(24f * density)
                    effectivePitchY = (pitchY * scale).coerceAtLeast(24f * density)

                    val baseline = baselines[activeClockStyle]
                    maxColsForDrag = computeMaxCols(baseline, pitchX, curCols)
                    maxRowsForDrag = computeMaxRows(baseline, pitchY)

                    Log.i(
                        TAG,
                        "ResizeHandle: drag start $activeClockStyle=${curRows}x$curCols " +
                            "(max=${maxRowsForDrag}x$maxColsForDrag, scale=$scale)",
                    )
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    invalidate()
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    if (!isDragging) return false
                    val (controller, vm) = resolveControllerAndViewModel(editBoxRef.get())
                    if (vm == null) return false

                    // Anchored to right & top: dragging LEFT increases cols, dragging DOWN increases rows.
                    val dxLeft = startRawX - event.rawX
                    val dyDown = event.rawY - startRawY

                    val deltaCols = (dxLeft / effectivePitchX).roundToInt()
                    val deltaRows = (dyDown / effectivePitchY).roundToInt()

                    val targetCols = (startCols + deltaCols).coerceIn(
                        WhatWidgetSettings.MIN_GRID_COLS,
                        maxColsForDrag.coerceAtLeast(WhatWidgetSettings.MIN_GRID_COLS),
                    )
                    val targetRows = (startRows + deltaRows).coerceIn(
                        WhatWidgetSettings.MIN_GRID_ROWS,
                        maxRowsForDrag.coerceAtLeast(WhatWidgetSettings.MIN_GRID_ROWS),
                    )

                    if (targetRows != lastRows || targetCols != lastCols) {
                        lastRows = targetRows
                        lastCols = targetCols
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        dispatchResize(vm, controller, activeClockStyle, targetRows, targetCols)
                    }
                    return true
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!isDragging) return false
                    isDragging = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    persistDraggedSize(activeClockStyle, lastRows, lastCols)
                    invalidate()
                    return true
                }
            }
            return false
        }

        private fun readCurrentGridSize(vm: Any): Pair<Int, Int>? = runCatching {
            val flow = getWidgetsMorphologyMethod.invoke(vm) ?: return null
            val morph = stateFlowGetValueMethod.invoke(flow) ?: return null
            val pair = getContainerSizeMethod.invoke(morph) ?: return null
            val rows = (pairFirstField.get(pair) as? Number)?.toInt() ?: return null
            val cols = (pairSecondField.get(pair) as? Number)?.toInt() ?: return null
            rows to cols
        }.getOrNull()

        private fun computeMaxCols(baseline: Baseline?, pitchX: Int, currentCols: Int): Int {
            if (baseline != null &&
                baseline.posLeft != Int.MIN_VALUE &&
                baseline.posRight != Int.MIN_VALUE &&
                pitchX > 0
            ) {
                val minLeft = baseline.posRight.coerceAtLeast(0)
                val extraLeft = ((baseline.posLeft - minLeft) + pitchX / 3).coerceAtLeast(0) / pitchX
                val lowerBound = max(baseline.cols, currentCols).coerceAtMost(WhatWidgetSettings.MAX_GRID_COLS)
                return (baseline.cols + extraLeft).coerceIn(
                    lowerBound,
                    WhatWidgetSettings.MAX_GRID_COLS,
                )
            }
            val screenWidth = context.resources.displayMetrics.widthPixels
            if (pitchX > 0 && screenWidth > 0) {
                return (screenWidth / pitchX).coerceIn(2, WhatWidgetSettings.MAX_GRID_COLS)
            }
            return 4
        }

        private fun computeMaxRows(baseline: Baseline?, pitchY: Int): Int {
            val screenHeight = context.resources.displayMetrics.heightPixels
            if (baseline != null && baseline.posTop != Int.MIN_VALUE && pitchY > 0 && screenHeight > 0) {
                val usableBottom = (screenHeight * 0.84f).toInt()
                val available = (usableBottom - baseline.posTop).coerceAtLeast(pitchY)
                return (available / pitchY).coerceIn(2, WhatWidgetSettings.MAX_GRID_ROWS)
            }
            return WhatWidgetSettings.MAX_GRID_ROWS
        }
    }

    private fun dp(context: Context, value: Float): Int =
        (value * context.resources.displayMetrics.density).roundToInt()

    private fun type(name: String): Class<*> = Class.forName(name, false, loader)

    private companion object {
        const val SETTINGS_KEY = "whatwidget_container_sizes"
        const val SETTINGS_TS_KEY = "whatwidget_container_sizes_ts"
        const val DEFAULT_CLOCK_STYLE = "DEFAULT"

        const val KEY_ROWS = "widgetsContainerRows"
        const val KEY_COLS = "widgetsContainerColumns"
        const val KEY_ORIGIN_ROWS = "originWidgetsContainerRows"
        const val KEY_ORIGIN_COLS = "originWidgetsContainerColumns"
        const val KEY_POS_LEFT = "widgetsContainerPositionLeft"
        const val KEY_POS_RIGHT = "widgetsContainerPositionRight"
        const val KEY_POS_TOP = "widgetsContainerPositionTop"
        const val KEY_AUTO_CENTER = "widgetsContainerAutoCenter"
        const val KEY_REASON = "morphologyChangeReason"

        const val REASON_CONTAINER_SIZE_CHANGED = "changeForWidgetsContainerSizeChanged"
        val TEMPORARY_SHRINK_REASONS = setOf(
            "changeForNotificationShrink",
            "changeForClockSizeSwitch",
            "changeForInitializeWithSmallClock",
        )

        val CLOCK_STYLE_CALLBACK_METHODS = listOf(
            "updateWidgetClockStyleAndPhaseState", // ColorOS 17
            "clockPositionStyleChanged",           // OxygenOS 16
        )

        const val HANDLE_VIEW_DP = 96f
        const val HANDLE_CORNER_RADIUS_DP = 24f
        const val HANDLE_SCREEN_HIT_RADIUS_DP = 52f
        const val HANDLE_HIT_OUTWARD_BIAS_DP = 8f
    }
}
