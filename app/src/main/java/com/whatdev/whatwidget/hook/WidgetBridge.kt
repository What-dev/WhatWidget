package com.whatdev.whatwidget.hook

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.whatdev.whatwidget.BrightnessExpandDirection
import com.whatdev.whatwidget.CardShape
import com.whatdev.whatwidget.R
import com.whatdev.whatwidget.WhatWidgetCardView
import com.whatdev.whatwidget.WhatWidgetSettings
import com.whatdev.whatwidget.WhatWidgetSpec
import com.whatdev.whatwidget.WhatWidgetSpec.TAG
import com.whatdev.whatwidget.WidgetAppearance
import com.whatdev.whatwidget.WidgetKind
import io.github.libxposed.api.XposedInterface.HookHandle
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import kotlin.math.min

/**
 * Hooks installed once per `com.oplus.keyguard.style.widgets` plugin `ClassLoader`:
 *  - Pantanal catalog loader → injects [WidgetKind] `CardConfigInfo` entries under "WhatWidget",
 *  - `InstantCardController.loadSingleView` → renders [WhatWidgetCardView] for our widget types,
 *  - `UxColorMasterController.updateUxColorMasterMode` → refreshes glass on wallpaper changes,
 *  - `CardCenterViewModel` / `CardEditPanelDialog` (Wallpapers) & `InstantCardViewModel` →
 *    live widget enable/disable filtering in the ColorOS lock screen editor.
 */
internal class WidgetBridge(
    private val module: XposedModule,
    private val pluginContext: Context,
    private val host: String,
    private val hostContext: Context,
) {
    private val int = Int::class.javaPrimitiveType!!
    private val bool = Boolean::class.javaPrimitiveType!!
    private val main = Handler(Looper.getMainLooper())

    private val controller = type("${WhatWidgetSpec.WIDGET_PLUGIN}.container.controller.InstantCardController")
    private val config = type("pantanal.app.bean.CardConfigInfo")
    private val card = type("pantanal.app.Card")
    private val getType = config.getMethod("getType")
    private val getUrl = config.getMethod("getInstantCardUrl")
    private val setUrl = config.getMethod("setInstantCardUrl", String::class.java)
    private val function2 = type("kotlin.jvm.functions.Function2")
    private val invoke2 = function2.getMethod("invoke", Any::class.java, Any::class.java)
    private val widgetConstructor = type("${WhatWidgetSpec.WIDGET_PLUGIN}.container.data.InstantCardWidget")
        .getConstructor(View::class.java, card, String::class.java, int, int, int)

    private val definitionDefaults = arrayOf<Any>(
        0, 0, WhatWidgetSpec.GROUP_LABEL, "@${R.drawable.ic_whatwidget}", "", "", "",           // identity, labels
        WhatWidgetSpec.SIZE_1X1, 0, WhatWidgetSpec.PACKAGE, "", 1, false, -1, "",               // size, category
        WhatWidgetSpec.DISPLAY_AREA_LOCK_SCREEN, 0, 0, "", "", 0, 0, -1, "", "",                // placement
        0, 0L, "", 0, false, "",                                                                // service, intent
        "", "", "", "", 0, "", false, true,                                                     // renderer metadata
    )

    // Matches primitive vs boxed parameter types dynamically (e.g. Kotlin Long? compiles to java.lang.Long).
    private val definitionConstructor = config.declaredConstructors.firstOrNull { ctor ->
        ctor.parameterCount == definitionDefaults.size &&
            ctor.parameterTypes.zip(definitionDefaults).all { (param, value) ->
                when (value) {
                    is Int -> param == int || param == Int::class.javaObjectType
                    is Long -> param == Long::class.javaPrimitiveType || param == Long::class.javaObjectType
                    is Boolean -> param == bool || param == Boolean::class.javaObjectType
                    else -> param.isAssignableFrom(value.javaClass)
                }
            }
    }?.apply { isAccessible = true }
        ?: throw NoSuchMethodException("CardConfigInfo(${definitionDefaults.size} args) constructor not found")

    private val preferences: SharedPreferences? by lazy {
        runCatching { module.getRemotePreferences(WhatWidgetSettings.PREFERENCES) }
            .onFailure { module.log(Log.WARN, TAG, "Remote preferences unavailable; using defaults", it) }
            .getOrNull()
    }
    private val torchController: TorchController? by lazy {
        if (host == WhatWidgetSpec.SYSTEM_UI) TorchController(hostContext, module) else null
    }
    private val brightnessController: BrightnessController? by lazy {
        if (host == WhatWidgetSpec.SYSTEM_UI) BrightnessController(hostContext, module) else null
    }
    private val brightnessOverlay: BrightnessOverlayController? by lazy {
        brightnessController?.let { controller ->
            BrightnessOverlayController(
                hostContext = hostContext,
                brightnessController = controller,
                materialProvider = { material },
                preferences = preferences,
            )
        }
    }
    private val ringerModeController: RingerModeController? by lazy {
        if (host == WhatWidgetSpec.SYSTEM_UI) RingerModeController(hostContext) else null
    }
    private val ringerOverlay: RingerOverlayController? by lazy {
        ringerModeController?.let { controller ->
            RingerOverlayController(
                hostContext = hostContext,
                ringerController = controller,
                materialProvider = { material },
                preferences = preferences,
            )
        }
    }
    private val activityLauncher: KeyguardActivityLauncher? by lazy {
        if (host == WhatWidgetSpec.SYSTEM_UI) KeyguardActivityLauncher(hostContext, module) else null
    }
    private val weatherObserver: WeatherObserver by lazy { WeatherObserver(hostContext, module) }

    private var material: CardMaterial? = null
    private var containerResizeHook: ContainerResizeHook? = null
    private val hooks = mutableListOf<HookHandle>()
    private val shapeHosts = WeakHashMap<View, Unit>()
    private var instantCardClass: Class<*>? = null
    private var shapeListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    fun install() {
        try {
            material = runCatching { CardMaterial(pluginContext.classLoader, module, hostContext) }
                .onFailure { module.log(Log.WARN, TAG, "Card material unavailable", it) }
                .getOrNull()
            hookCatalog()
            hookRenderer()
            hookColorChanges()
            hookShapeOutlinesOptional()
            containerResizeHook = runCatching {
                ContainerResizeHook(module, pluginContext.classLoader, host, hostContext, preferences)
                    .also { it.install() }
            }.onFailure {
                module.log(Log.WARN, TAG, "Container resize hook unavailable in $host", it)
            }.getOrNull()
        } catch (failure: Throwable) {
            hooks.forEach { it.unhook() }
            hooks.clear()
            containerResizeHook?.close()
            containerResizeHook = null
            material?.close()
            torchController?.close()
            brightnessOverlay?.close()
            brightnessController?.close()
            ringerOverlay?.close()
            ringerModeController?.close()
            weatherObserver.close()
            throw failure
        }
    }

    // ---- Catalog registration ---------------------------------------------------------------

    private fun hookCatalog() {
        val catalogData = type("pantanal.app.bean.CardConfigsData")
        val loadCatalog = KNOWN_CATALOG_LOADERS.firstNotNullOfOrNull { name ->
            runCatching {
                val source = type(name)
                source.getDeclaredMethod("a", source, String::class.java, Map::class.java).takeIf {
                    Modifier.isStatic(it.modifiers) && it.returnType == catalogData
                }
            }.getOrNull()
        } ?: throw NoSuchMethodException("ColorOS card catalog loader (tried $KNOWN_CATALOG_LOADERS)")

        val source = loadCatalog.declaringClass
        val entrance = type("pantanal.app.bean.Entrance")
        val entranceField = source.declaredFields
            .singleOrNull { it.type == entrance && !Modifier.isStatic(it.modifiers) }
            ?.apply { isAccessible = true }
        val lockScreen = entranceField?.let { entrance.getField("LOCK_SCREEN").get(null) }
        val getList = catalogData.getMethod("getCardConfigList")
        val setList = catalogData.getMethod("setCardConfigList", List::class.java)

        hooks += module.hook(loadCatalog).intercept { chain ->
            val data = chain.proceed()
            if (data != null) runCatching {
                val isLockScreen = (entranceField != null && entranceField.get(chain.getArg(0)) === lockScreen) ||
                    (chain.getArg(2) as? Map<*, *>)?.get("displayArea") ==
                    WhatWidgetSpec.DISPLAY_AREA_LOCK_SCREEN.toString()
                if (!isLockScreen) return@runCatching
                val entries = getList.invoke(data) as? List<*> ?: emptyList<Any>()
                val updated = addMissingDefinitions(entries)
                if (updated !== entries) setList.invoke(data, updated)
            }.onFailure { module.log(Log.WARN, TAG, "Could not register WhatWidget entries in $host", it) }
            data
        }
    }

    // Register all WidgetKinds in the backing catalog so already-placed cards always resolve;
    // visibility in the Add Widget picker is filtered live by CardCenterViewModel.
    private fun addMissingDefinitions(entries: List<*>): List<*> {
        val existing = entries.filter { config.isInstance(it) }.map { getType.invoke(it) }.toSet()
        val missing = WidgetKind.entries.filter { it.type !in existing }
        if (missing.isEmpty()) return entries
        val definitions = missing.map { kind ->
            val values = definitionDefaults.copyOf()
            values[0] = kind.type
            values[4] = kind.label
            values[7] = kind.colorOsSize
            definitionConstructor.newInstance(*values).also { setUrl.invoke(it, kind.url) }
        }
        Log.i(TAG, "Registered ${missing.size} WhatWidget card(s) in $host")
        return entries + definitions
    }

    // ---- Card rendering & lock screen tap behavior ------------------------------------------

    private fun hookRenderer() {
        val load = controller.getDeclaredMethod(
            "loadSingleView", Context::class.java, int, config, int, int, bool, bool, int, function2,
        )
        hooks += module.hook(load).intercept { chain ->
            val info = chain.getArg(2) ?: return@intercept chain.proceed()
            val kind = WidgetKind.fromType(getType.invoke(info) as Int) ?: return@intercept chain.proceed()
            val url = getUrl.invoke(info) as? String
            if (url?.substringBefore('?') != kind.url) return@intercept chain.proceed()

            val context = chain.getArg(0) as Context
            val cardId = chain.getArg(1) as Int
            val width = chain.getArg(3) as Int
            val height = chain.getArg(4) as Int
            val isAod = chain.getArg(5) as Boolean
            val colorId = chain.getArg(7) as Int
            val callback = chain.getArg(8) ?: return@intercept chain.proceed()

            // Never invoke the original Pantanal card loader for our custom cards.
            main.post {
                runCatching {
                    val slot = FrameLayout(context).apply {
                        clipChildren = false
                        clipToPadding = false
                        layoutParams = ViewGroup.LayoutParams(
                            width.takeIf { it > 0 } ?: ViewGroup.LayoutParams.MATCH_PARENT,
                            height.takeIf { it > 0 } ?: ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                    }
                    val view = createCard(context, kind, cardId, colorId, isAod, url)
                    slot.addView(view, FrameLayout.LayoutParams(-1, -1))
                    val widget = widgetConstructor.newInstance(slot, null, url, kind.type, cardId, 1)
                    invoke2.invoke(callback, STATUS_OK, widget)
                    if (url != kind.url) invoke2.invoke(callback, STATUS_URL_MISMATCH, widget)
                }.onFailure {
                    module.log(Log.WARN, TAG, "Could not render ${kind.key} widget in $host", it)
                    runCatching { invoke2.invoke(callback, STATUS_FAILED, null) }
                }
            }
            null
        }
    }

    private fun createCard(
        context: Context,
        kind: WidgetKind,
        cardId: Int,
        colorId: Int,
        isAod: Boolean,
        url: String,
    ): WhatWidgetCardView {
        val material = material
        val view = WhatWidgetCardView(
            context = context,
            kind = kind,
            preferences = preferences,
            isAod = isAod,
            systemBackground = material?.let { m ->
                { target, appearance -> m.create(target, appearance, colorId, isAod) }
            },
        )
        material?.track(view, colorId)

        // Wire live flashlight observation & instant lock-screen toggle / brightness cycling.
        if (kind == WidgetKind.FLASHLIGHT && host == WhatWidgetSpec.SYSTEM_UI) {
            val torch = torchController
            if (torch != null) {
                view.bindAttachLifecycle {
                    torch.observe { ts -> view.setTorchState(ts.on, ts.level, ts.maxLevel) }
                }
                if (!isAod && cardId > WhatWidgetSpec.BASE_CARD_ID && url == kind.url) {
                    view.isClickable = true
                    view.setOnClickListener {
                        val settings = WhatWidgetSettings.read(preferences)
                        torch.onWidgetTap(
                            mode = settings.flashlightMode,
                            cycleQuickOff = settings.flashlightCycleQuickOff,
                        )
                    }
                }
            }
        }

        // Wire live ColorOS weather observation & tap-to-open Weather app (dismissing keyguard).
        if (kind.isWeather) {
            view.bindAttachLifecycle {
                weatherObserver.observe { snapshot -> view.setWeather(snapshot) }
            }
            if (host == WhatWidgetSpec.SYSTEM_UI && !isAod && cardId > WhatWidgetSpec.BASE_CARD_ID && url == kind.url) {
                view.isClickable = true
                view.setOnClickListener {
                    activityLauncher?.launchPackage(*WeatherObserver.WEATHER_PACKAGES)
                }
            }
        }

        // Wire Google Wallet shortcut via KeyguardActivityLauncher (prompts unlock on keyguard).
        if (kind == WidgetKind.WALLET && host == WhatWidgetSpec.SYSTEM_UI &&
            !isAod && cardId > WhatWidgetSpec.BASE_CARD_ID && url == kind.url
        ) {
            view.isClickable = true
            view.setOnClickListener {
                openGoogleWallet()
            }
        }

        // Wire Year Progress tap to open Calendar via KeyguardActivityLauncher.
        if (kind == WidgetKind.YEAR_PROGRESS && host == WhatWidgetSpec.SYSTEM_UI &&
            !isAod && cardId > WhatWidgetSpec.BASE_CARD_ID && url == kind.url
        ) {
            view.isClickable = true
            view.setOnClickListener {
                openCalendar()
            }
        }

        // Wire System Info gauges (CPU / RAM -> Phone Manager or About Device; Storage -> Storage Settings)
        // via KeyguardActivityLauncher so tapping on keyguard prompts unlock first.
        if (kind.isSystemInfo && host == WhatWidgetSpec.SYSTEM_UI &&
            !isAod && cardId > WhatWidgetSpec.BASE_CARD_ID && url == kind.url
        ) {
            view.isClickable = true
            view.setOnClickListener {
                when (kind) {
                    WidgetKind.STORAGE -> openStorageSettings()
                    WidgetKind.CPU,
                    WidgetKind.RAM,
                        -> openSystemPerformance()
                    else -> Unit
                }
            }
        }

        // Wire Battery Time tap to open Battery settings via KeyguardActivityLauncher.
        if (kind == WidgetKind.BATTERY_TIME && host == WhatWidgetSpec.SYSTEM_UI &&
            !isAod && cardId > WhatWidgetSpec.BASE_CARD_ID && url == kind.url
        ) {
            view.isClickable = true
            view.setOnClickListener {
                openBatterySettings()
            }
        }

        // Wire Brightness observation & instant lock-screen tap-to-expand slider (no unlock needed).
        if (kind == WidgetKind.BRIGHTNESS && host == WhatWidgetSpec.SYSTEM_UI) {
            val brightness = brightnessController
            if (brightness != null) {
                view.bindAttachLifecycle {
                    brightness.observe { fraction -> view.setBrightness(fraction) }
                }
                view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    if (view.isAttachedToWindow && view.isShown) {
                        view.setBrightness(brightness.refreshNow())
                    }
                }
                if (!isAod && cardId > WhatWidgetSpec.BASE_CARD_ID && url == kind.url) {
                    ExpandableCardSwipeHelper.attach(
                        card = view,
                        callbacks = object : ExpandableCardSwipeHelper.Callbacks {
                            override fun onTap() {
                                brightnessOverlay?.toggle(view, colorId)
                            }

                            override fun onSwipeExpand(direction: BrightnessExpandDirection) {
                                brightnessOverlay?.expandInDirection(view, colorId, direction)
                            }

                            override fun onScrubStart(rawX: Float, rawY: Float) {
                                brightnessOverlay?.scrubStart(rawX, rawY)
                            }

                            override fun onScrubMove(rawX: Float, rawY: Float) {
                                brightnessOverlay?.scrubMove(rawX, rawY)
                            }

                            override fun onScrubEnd(rawX: Float, rawY: Float, cancelled: Boolean) {
                                brightnessOverlay?.scrubEnd(rawX, rawY)
                            }

                            override fun onFlickRelease() {
                                brightnessOverlay?.onFlickRelease()
                            }
                        },
                    )
                }
            }
        }

        // Wire Sound Mode observation & instant lock-screen tap-to-expand selector (no unlock needed).
        if (kind == WidgetKind.SOUND_MODE && host == WhatWidgetSpec.SYSTEM_UI) {
            val ringer = ringerModeController
            if (ringer != null) {
                view.bindAttachLifecycle {
                    ringer.observe { snap ->
                        view.setRingerMode(snap.mode)
                        view.setDndEnabled(snap.dndEnabled)
                    }
                }
                view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    if (view.isAttachedToWindow && view.isShown) {
                        val snap = ringer.refreshNow()
                        view.setRingerMode(snap.mode)
                        view.setDndEnabled(snap.dndEnabled)
                    }
                }
                if (!isAod && cardId > WhatWidgetSpec.BASE_CARD_ID && url == kind.url) {
                    ExpandableCardSwipeHelper.attach(
                        card = view,
                        enableCrossAxisTurn = true,
                        callbacks = object : ExpandableCardSwipeHelper.Callbacks {
                            override fun onTap() {
                                ringerOverlay?.toggle(view, colorId)
                            }

                            override fun onSwipeExpand(direction: BrightnessExpandDirection) {
                                ringerOverlay?.expandInDirection(view, colorId, direction)
                            }

                            override fun onScrubStart(rawX: Float, rawY: Float) {
                                ringerOverlay?.scrubStart(rawX, rawY)
                            }

                            override fun onCrossTurnStart(
                                anchorRawX: Float,
                                anchorRawY: Float,
                                curRawX: Float,
                                curRawY: Float,
                            ) {
                                ringerOverlay?.scrubCrossStart(anchorRawX, anchorRawY, curRawX, curRawY)
                            }

                            override fun onScrubMove(rawX: Float, rawY: Float) {
                                ringerOverlay?.scrubMove(rawX, rawY)
                            }

                            override fun onScrubEnd(rawX: Float, rawY: Float, cancelled: Boolean) {
                                ringerOverlay?.scrubEnd(rawX, rawY, cancelled)
                            }

                            override fun onFlickRelease() {
                                ringerOverlay?.onFlickRelease()
                            }
                        },
                    )
                }
            }
        }
        return view
    }

    private fun openBatterySettings() {
        val launcher = activityLauncher ?: return
        val colorOsBatteryIntent = Intent("com.oplus.action.powermanager").setPackage("com.oplus.battery")
        if (hostContext.packageManager.resolveActivity(colorOsBatteryIntent, 0) != null) {
            launcher.launch(colorOsBatteryIntent)
            return
        }
        if (launcher.launchPackage(
                "com.oplus.battery",
                "com.coloros.oppoguardelf",
            )
        ) {
            return
        }
        val powerIntent = Intent(Intent.ACTION_POWER_USAGE_SUMMARY)
        if (hostContext.packageManager.resolveActivity(powerIntent, 0) != null) {
            launcher.launch(powerIntent)
            return
        }
        launcher.launch(Intent(Settings.ACTION_SETTINGS))
    }

    private fun openStorageSettings() {
        val launcher = activityLauncher ?: return
        val storageIntent = Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
        if (hostContext.packageManager.resolveActivity(storageIntent, 0) != null) {
            launcher.launch(storageIntent)
        } else {
            launcher.launch(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun openSystemPerformance() {
        val launcher = activityLauncher ?: return
        if (launcher.launchPackage(
                "com.coloros.phonemanager",
                "com.oplus.phonemanager",
            )
        ) {
            return
        }
        val deviceInfoIntent = Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)
        if (hostContext.packageManager.resolveActivity(deviceInfoIntent, 0) != null) {
            launcher.launch(deviceInfoIntent)
        } else {
            launcher.launch(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun openCalendar() {
        val launcher = activityLauncher ?: return
        if (launcher.launchPackage(
                "com.coloros.calendar",
                "com.oplus.calendar",
                "com.google.android.calendar",
                "com.oneplus.calendar",
            )
        ) {
            return
        }
        val calIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR)
        launcher.launch(calIntent)
    }

    private fun openGoogleWallet() {
        val launcher = activityLauncher ?: return
        if (launcher.launchPackage(
                "com.google.android.apps.walletnfcrel",
                "com.google.android.apps.nbu.paisa.user",
            )
        ) {
            return
        }
        val gmsPayIntent = Intent("com.google.android.gms.pay.VIEW_HOME")
            .setPackage("com.google.android.gms")
        if (hostContext.packageManager.resolveActivity(gmsPayIntent, 0) != null) {
            launcher.launch(gmsPayIntent)
        }
    }

    // ---- Wallpaper / theme colour updates ---------------------------------------------------

    private fun hookColorChanges() {
        val material = material ?: return
        runCatching {
            hooks += module.hook(material.colorModeMethod()).intercept { chain ->
                val result = chain.proceed()
                val colorId = chain.getArg(6) as Int
                main.post { material.refresh(colorId) }
                result
            }
        }.onFailure { module.log(Log.WARN, TAG, "Could not observe ColorOS card colour changes", it) }
    }

    // ---- Circle / Pill container clip path override (non-fatal if OEM shifts signatures) ----

    private fun hookShapeOutlinesOptional() {
        val floatType = Float::class.javaPrimitiveType!!
        instantCardClass = runCatching {
            type("${WhatWidgetSpec.WIDGET_PLUGIN}.container.view.InstantCardView")
        }.getOrNull()

        for ((className, searchParent) in listOf(
            "${WhatWidgetSpec.WIDGET_PLUGIN}.container.view.InstantCardView" to false,
            "${WhatWidgetSpec.WIDGET_PLUGIN}.container.view.WidgetShadowView" to true,
        )) {
            runCatching {
                val viewClass = type(className)
                val getClipPath = viewClass.getDeclaredMethod("getRoundClipPath", floatType, floatType)
                hooks += module.hook(getClipPath).intercept { chain ->
                    val hostView = chain.thisObject as? View
                    if (hostView != null) {
                        synchronized(shapeHosts) { shapeHosts[hostView] = Unit }
                        val width = chain.getArg(0) as Float
                        val height = chain.getArg(1) as Float
                        if (width > 0f && height > 0f) {
                            val cardView = findWhatWidgetCard(hostView, searchParent)
                            if (cardView != null) {
                                if (cardView.currentShape() == CardShape.PILL) {
                                    val radius = min(width, height) * 0.5f
                                    return@intercept Path().apply {
                                        addRoundRect(0f, 0f, width, height, radius, radius, Path.Direction.CW)
                                    }
                                }
                            } else {
                                val other = otherWidgetsAppearance()
                                if (other != null && isOneRowCard(hostView, height)) {
                                    material?.hookOtherWidgetGlass(::resolveOtherWidgetStyle)
                                    if (other.shape == CardShape.PILL) {
                                        val radius = min(width, height) * 0.5f
                                        if (instantCardClass?.isInstance(hostView) == true) {
                                            material?.applyPillToDescendants(hostView, radius)
                                        }
                                        return@intercept Path().apply {
                                            addRoundRect(0f, 0f, width, height, radius, radius, Path.Direction.CW)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    chain.proceed()
                }
            }.onFailure {
                module.log(Log.WARN, TAG, "Could not hook $className.getRoundClipPath", it)
            }
        }

        preferences?.let { prefs ->
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                if (key == null ||
                    key == "shape" ||
                    key == "style" ||
                    key == "contour_glow" ||
                    key == "solid_bg" ||
                    key.startsWith(WhatWidgetSettings.OTHER_WIDGETS_PREFIX)
                ) {
                    main.post { refreshOtherWidgetShapes() }
                }
            }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            shapeListener = listener
        }
    }

    private fun refreshOtherWidgetShapes() {
        val hosts = synchronized(shapeHosts) { shapeHosts.keys.toList() }
        val other = otherWidgetsAppearance()
        if (other != null) material?.hookOtherWidgetGlass(::resolveOtherWidgetStyle)
        for (hostView in hosts) {
            if (!hostView.isAttachedToWindow) continue
            hostView.invalidateOutline()
            if (other?.shape == CardShape.PILL &&
                instantCardClass?.isInstance(hostView) == true &&
                findCardDescendant(hostView, depth = 0) == null &&
                isOneRowCard(hostView, hostView.height.toFloat())
            ) {
                val radius = min(hostView.width, hostView.height) * 0.5f
                if (radius > 0f) material?.applyPillToDescendants(hostView, radius)
            }
        }
    }

    private fun otherWidgetsAppearance(): WidgetAppearance? =
        WhatWidgetSettings.read(preferences).effectiveOtherWidgetsAppearance()

    /** 1×1 and 2×1 lock screen cards are ~70-85dp tall; 2×2 cards are ~160dp+. */
    private fun isOneRowCard(view: View, height: Float): Boolean =
        height > 0f && height <= 115f * view.resources.displayMetrics.density

    /**
     * Resolves the independent appearance and pill radius for a stock or third-party lock screen
     * widget view inside an `InstantCardView` (returns null for WhatWidget cards or 2×2 cards).
     */
    private fun resolveOtherWidgetStyle(view: View): CardMaterial.OtherWidgetStyle? {
        val appearance = otherWidgetsAppearance() ?: return null
        val cardCls = instantCardClass ?: return null
        var current: Any? = view
        var depth = 0
        while (current is View && depth < 12) {
            if (current is WhatWidgetCardView) return null
            if (cardCls.isInstance(current)) {
                val w = current.width.takeIf { it > 0 } ?: view.width
                val h = current.height.takeIf { it > 0 } ?: view.height
                if (w > 0 && isOneRowCard(current, h.toFloat())) {
                    return CardMaterial.OtherWidgetStyle(appearance, min(w, h) * 0.5f)
                }
                return null
            }
            current = current.parent
            depth++
        }
        return null
    }

    private fun findWhatWidgetCard(view: View, searchParent: Boolean): WhatWidgetCardView? {
        findCardDescendant(view, depth = 0)?.let { return it }
        if (searchParent) {
            val parent = view.parent as? ViewGroup ?: return null
            return findCardDescendant(parent, depth = 0)
        }
        return null
    }

    private fun findCardDescendant(view: View, depth: Int): WhatWidgetCardView? {
        if (view is WhatWidgetCardView) return view
        if (depth >= 4 || view !is ViewGroup) return null
        for (i in 0 until view.childCount) {
            findCardDescendant(view.getChildAt(i), depth + 1)?.let { return it }
        }
        return null
    }

    private fun type(name: String): Class<*> = Class.forName(name, false, pluginContext.classLoader)

    private companion object {
        val KNOWN_CATALOG_LOADERS = listOf("kswc.Ab", "t5.j")
        const val STATUS_OK = 200
        const val STATUS_URL_MISMATCH = 201
        const val STATUS_FAILED = 202
    }
}
