package com.bailan.islandright.xposed

import android.content.Context
import android.graphics.Rect
import android.graphics.Region
import android.os.Bundle
import android.os.Handler
import android.service.notification.StatusBarNotification
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Chain
import io.github.libxposed.api.XposedModule
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.IdentityHashMap
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Super Island hooks. This is a Kotlin/libxposed port of the hook set used by
 * the reference "left super island" module: it moves the island to the left,
 * shifts the left status-bar content out of its way, and exposes the per-state
 * custom adjustments (album art, wave, app icon, expanded card, ...).
 *
 * Every hook is installed defensively. Missing private methods only disable the
 * corresponding adjustment; the rest of the module stays active.
 */
object IslandHooks {
    private const val TAG = "IslandRight"

    private const val BASE = "miui.systemui.dynamicisland.window.content.DynamicIslandBaseContentView"
    private const val CONTENT = "miui.systemui.dynamicisland.window.content.DynamicIslandContentView"
    private const val FAKE = "miui.systemui.dynamicisland.window.content.DynamicIslandContentFakeView"
    private const val DELEGATE = "miui.systemui.dynamicisland.anim.DynamicIslandAnimationDelegate"
    private const val WINDOW = "miui.systemui.dynamicisland.window.DynamicIslandWindowView"
    private const val COORD = "miui.systemui.dynamicisland.event.DynamicIslandEventCoordinator"
    private const val UTILS = "miui.systemui.dynamicisland.DynamicIslandUtils"
    private const val PLUGIN_PACKAGE = "miui.systemui.plugin"
    private const val PLUGIN_FACTORY = "com.android.systemui.shared.plugins.PluginInstance\$PluginFactory"
    private val XIAOMI_FUNCTION_PACKAGES = setOf(
        "com.xiaomi.mirror",
        "com.xiaomi.cast",
        "com.xiaomi.milink",
        "com.milink.service",
    )
    private const val CALL_ISLAND_PACKAGE = "com.android.incallui"
    private val SMS_ISLAND_PACKAGES = setOf(
        "com.android.messaging",
        "com.android.mms",
        "com.miui.smsextra",
        "com.miui.mms",
        "com.xiaomi.messaging",
        // Self-triggered test notification from the settings app.
        "com.bailan.islandright",
    )

    private const val ANIM_WINDOW_MS = 600L
    private const val FAKE_EMPTY_WINDOW_MS = 1500L

    private val installedClasses: MutableSet<Class<*>> =
        java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(WeakHashMap()))
    private val attemptedClasses: MutableSet<Class<*>> =
        java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(WeakHashMap()))
    private val probedLoaders: MutableSet<ClassLoader> =
        java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(WeakHashMap()))
    private val constructorDepth = ThreadLocal<IdentityHashMap<ClassLoader, Int>>()

    @Volatile
    private var constructorHooksInstalled = false

    @Volatile
    private var pluginFactoryHooked = false

    @Volatile
    private var animatingUntil = 0L

    @Volatile
    private var appLandingUntil = 0L

    @Volatile
    private var fakeEmptyUntil = 0L

    @Volatile
    private var forceAreaUntil = 0L

    @Volatile
    private var loggedSlide = false

    private val main = Handler(Looper.getMainLooper())
    private val digitIsland = WeakHashMap<View, Boolean>()
    private val digitTimeApplied = WeakHashMap<View, Boolean>()
    private val subIconApplied = WeakHashMap<View, Boolean>()
    private var lastCastPackage = ""
    private var lastCallPackage = ""
    private var lastSmsPackage = ""
    private val softenedHideAlphaDelegates: MutableSet<Any> =
        java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(WeakHashMap()))
    private val islandHideDepth = ThreadLocal<Int>()

    @Volatile
    private var containerAlphaProperty: Any? = null

    @Volatile
    private var bigIslandAlphaProperty: Any? = null

    @Volatile
    private var bigIslandScaleProperty: Any? = null

    @Volatile
    private var bigIslandBlurProperty: Any? = null

    private var gatherPivotView = WeakReference<View>(null)
    private var gatherPivotX = 0f
    private var gatherPivotY = 0f

    @Volatile
    private var gatherScaleTargetApplied = false
    private var lastWindow = WeakReference<View>(null)
    private var lastFakeDelegate = WeakReference<Any?>(null)
    private var reapplyView = WeakReference<Any?>(null)

    @Volatile
    private var lastExpandedY = Int.MIN_VALUE

    @Volatile
    private var lastBigWidthPx = 0

    private var lastArtOffX = Float.NaN
    private var lastArtOffY = Float.NaN
    private var lastWaveOffX = Float.NaN
    private var lastWaveOffY = Float.NaN

    private val reapplyRunnable = Runnable {
        val view = reapplyView.get() ?: return@Runnable
        try {
            reapplyArrangement(view)
        } catch (error: Throwable) {
            IslandLog.e("reapplyArrangement", error)
        }
    }

    fun start(module: XposedModule, defaultClassLoader: ClassLoader) {
        IslandLog.module = module
        IslandRightConfigStore.init(module)

        // The plugin may already be attached by the time the module starts.
        installIfReady(module, defaultClassLoader)
        probeLoader(module, ClassLoader.getSystemClassLoader(), force = true)

        hookPluginFactory(module, defaultClassLoader)
        hookClassLoaderConstructors(module, defaultClassLoader)
        StatusBarHooks.hook(module, defaultClassLoader)
    }

    fun onConfigChanged() {
        val view = lastWindow.get() ?: return
        main.post { refresh(view) }
    }

    private fun installIfReady(module: XposedModule, loader: ClassLoader): Boolean {
        val baseClass = try {
            Class.forName(BASE, false, loader)
        } catch (_: Throwable) {
            return false
        }
        if (baseClass in installedClasses || baseClass in attemptedClasses) {
            return baseClass in installedClasses
        }
        synchronized(attemptedClasses) {
            if (baseClass in installedClasses || baseClass in attemptedClasses) {
                return baseClass in installedClasses
            }
            attemptedClasses += baseClass
        }
        return try {
            IslandLog.i("island loader found $loader")
            installHooks(module, loader)
            installedClasses += baseClass
            true
        } catch (error: Throwable) {
            IslandLog.e("hook installation failed for ${baseClass.name}", error)
            false
        }
    }

    private fun installHooks(module: XposedModule, loader: ClassLoader) {
        val base = Reflect.cls(BASE, loader) ?: return
        val content = Reflect.cls(CONTENT, loader)
        val delegate = Reflect.cls(DELEGATE, loader)
        val window = Reflect.cls(WINDOW, loader)
        val coord = Reflect.cls(COORD, loader)

        // Verification-code focus notifications normally open an extra
        // floating window above the status bar. The same focus content can be
        // rendered by the dynamic island without that floating window, so
        // disable only the focus float and keep the island.
        val focusPreHandler = Reflect.cls(
            "miui.systemui.notification.focus.FocusNotifPreHandler",
            loader,
        )
        if (focusPreHandler != null) {
            hookAfter(
                module,
                focusPreHandler,
                "fillCustomViewNotifiParams",
                5,
                "disableFocusFloat",
            ) { chain, result ->
                val context = Reflect.get(chain.thisObject, "pluginContext") as? Context
                if (Cfg.active(context)) {
                    (chain.args.getOrNull(4) as? Bundle)?.putBoolean("miui.enableFloat", false)
                }
                result
            }
        }
        val focusModelTemplate = Reflect.cls(
            "miui.systemui.notification.focus.model.Template",
            loader,
        )
        if (focusModelTemplate != null) {
            hookAfter(module, focusModelTemplate, "getEnableFloat", 0, "disableFocusFloatModel") { _, result ->
                if (result is Boolean) false else result
            }
        }
        val focusTemplateV3 = Reflect.cls(
            "miui.systemui.notification.focus.templateV3.TemplateFactoryV3",
            loader,
        )
        if (focusTemplateV3 != null) {
            hookAfter(module, focusTemplateV3, "createTemplate", 7, "disableFocusFloatV3") { chain, result ->
                val context = chain.args.getOrNull(0) as? Context
                if (Cfg.active(context)) {
                    val sbn = chain.args.getOrNull(3) as? StatusBarNotification
                    sbn?.notification?.extras?.putBoolean("miui.enableFloat", false)
                }
                result
            }
        }
        val focusTemplate = Reflect.cls(
            "miui.systemui.notification.focus.template.FocusTemplate",
            loader,
        )
        if (focusTemplate != null) {
            hookAfter(module, focusTemplate, "getEnableFloat", 0, "disableFocusFloatV1Flag") { _, result ->
                if (result is Boolean) false else result
            }
            hookAfter(module, focusTemplate, "wrapNotification", 3, "disableFocusFloatV1") { chain, result ->
                val context = chain.args.getOrNull(0) as? Context
                if (Cfg.active(context)) {
                    val sbn = chain.args.getOrNull(1) as? StatusBarNotification
                    sbn?.notification?.extras?.putBoolean("miui.enableFloat", false)
                }
                result
            }
        }



        hookAfter(module, base, "setBigIslandX", 1, "setBigIslandX") { chain, result ->
            applyX(chain.thisObject, "setBigIslandX")
            result
        }
        hookAfter(module, base, "setBigIslandXHasSmallIsland", 1, "setBigIslandXHasSmallIsland") { chain, result ->
            applyX(chain.thisObject, "setBigIslandXHasSmallIsland")
            result
        }
        hookAfter(module, base, "calculateBigIslandWidth", 2, "calculateBigIslandWidth") { chain, result ->
            applyBigWidth(chain.thisObject)
            applyX(chain.thisObject, "calculateBigIslandWidth")
            result
        }
        hookAfter(module, base, "setCutoutY", 1, "setCutoutY") { chain, result ->
            applyY(chain.thisObject, chain.args.getOrNull(0))
            result
        }
        hookAfter(module, base, "getExpandedViewY", 0, "getExpandedViewY") { chain, result ->
            val context = Reflect.contextOf(chain.thisObject)
            if (result is Number && Cfg.stateActive(Cfg.S_EXP, context)) {
                val value = result.toInt() + Cfg.expDy()
                if (value != lastExpandedY) {
                    lastExpandedY = value
                    IslandLog.i(
                        "expandedY base=${result.toInt()} out=$value dy=${Cfg.expDy()}",
                    )
                }
                numberResult(result, value)
            } else {
                result
            }
        }
        hookAfter(module, base, "getExpandedViewMarginHorizontal", 0, "getExpandedViewMarginHorizontal") { chain, result ->
            val context = Reflect.contextOf(chain.thisObject)
            if (result is Number && Cfg.stateActive(Cfg.S_EXP, context)) {
                numberResult(result, result.toInt() + Cfg.expDx())
            } else {
                result
            }
        }

        hookBigIslandAnim(module, base, 10)
        hookBigIslandAnim(module, base, 11)

        hookBefore(module, base, "updateBigIslandLayout", 0, "updateBigIslandLayoutBefore") { chain ->
            applyBigWidth(chain.thisObject)
            applySmallWidth(chain.thisObject)
            chain.proceed()
        }
        hookAfter(module, base, "updateBigIslandLayout", 0, "updateBigIslandLayout") { chain, result ->
            applyArtWave(chain.thisObject)
            result
        }
        hookBefore(module, base, "updateExpandedSize", 3, "applyExpandedWidth") { chain ->
            val args = chain.args.toTypedArray()
            applyExpandedWidthBefore(chain.thisObject, args)
            chain.proceed(args)
        }
        hookAfter(module, base, "updateExpandedSize", 3, "updateExpandedSize") { chain, result ->
            reapplyDelayed(chain.thisObject)
            result
        }

        if (delegate != null) {

            captureContainerAlphaProperty(delegate)
            hookBefore(module, delegate, "bigIslandToHiddenAnimation", 2, "keepPillUntilCutout") { chain ->
                beginIslandHide()
                hideAuxiliaryIslands(chain.thisObject)
                chain.proceed()
            }
            hookAfter(module, delegate, "bigIslandToHiddenAnimation", 2, "keepPillUntilCutout") { chain, result ->
                hideAuxiliaryIslands(chain.thisObject)
                endIslandHide()
                result
            }
            hookBefore(module, delegate, "bigIslandToDeletedAnimation", 1, "keepPillUntilCutout") { chain ->
                beginIslandHide()
                hideAuxiliaryIslands(chain.thisObject)
                chain.proceed()
            }
            hookAfter(module, delegate, "bigIslandToDeletedAnimation", 1, "keepPillUntilCutout") { chain, result ->
                hideAuxiliaryIslands(chain.thisObject)
                endIslandHide()
                result
            }
            hookBefore(module, delegate, "bigIslandToTempHiddenAnimation", 1, "keepPillUntilCutout") { chain ->
                beginIslandHide()
                hideAuxiliaryIslands(chain.thisObject)
                chain.proceed()
            }
            hookAfter(module, delegate, "bigIslandToTempHiddenAnimation", 1, "keepPillUntilCutout") { chain, result ->
                hideAuxiliaryIslands(chain.thisObject)
                endIslandHide()
                result
            }
            hookAfter(module, delegate, "getCutoutAnimState", 0, "getCutoutAnimState") { chain, result ->
                softenHideAlphaEase(chain.thisObject)
                keepPillOpaqueForHide(chain.thisObject, result)
                result
            }
            hookAfter(module, delegate, "getBigIslandLeft", 0, "getBigIslandLeft") { chain, result ->
                val view = Reflect.get(chain.thisObject, "view")
                if (view != null && Cfg.stateActive(Cfg.S_BIG, Reflect.contextOf(view))) {
                    numberResult(result, targetLeft(Reflect.contextOf(view), view).toFloat())
                } else {
                    result
                }
            }
            hookAfter(module, delegate, "getCutoutLeft", 0, "getCutoutLeft") { chain, result ->
                val view = Reflect.get(chain.thisObject, "view")
                if (view != null && Cfg.stateActive(Cfg.S_BIG, Reflect.contextOf(view)) &&
                    (gatherScaleTargetApplied || isAppLanding())
                ) {
                    // Collapse/expand to a single pixel at the configured
                    // retract center, which is the island's left edge for the
                    // left-aligned layout.
                    numberResult(result, Cfg.retractCenterX() - 0.5f)
                } else {
                    result
                }
            }
            hookAfter(module, delegate, "getSmallIslandLeft", 0, "getSmallIslandLeft") { chain, result ->
                smallIslandLeft(chain.thisObject, result)
            }
            hookAfter(module, delegate, "getSmallIslandX", 0, "getSmallIslandX") { chain, result ->
                smallIslandX(chain.thisObject, result)
            }
            hookAfter(module, delegate, "containerScheduleUpdate", 0, "containerScheduleUpdate") { chain, result ->
                containerScheduleUpdate(chain.thisObject)
                result
            }
            hookAfter(module, delegate, "bigIslandScheduleUpdate", 0, "bigIslandScheduleUpdate") { chain, result ->
                bigIslandScheduleUpdate(chain.thisObject)
                result
            }
            hookAfter(module, delegate, "setAnimating", 1, "setAnimating") { chain, result ->
                setAnimating(chain.thisObject, chain.args.getOrNull(0))
                result
            }
            hookAfter(module, delegate, "bigIslandToExpandedAnimation", 1, "bigIslandToExpandedAnimation") { chain, result ->
                val view = Reflect.get(chain.thisObject, "view")
                if (view != null) {
                    IslandLog.i("bigIslandToExpanded reapply")
                    reapplyDelayed(view)
                }
                result
            }
            hookAfter(module, delegate, "expandedToBigIslandAnimation", 1, "expandedToBigIslandAnimation") { chain, result ->
                val view = Reflect.get(chain.thisObject, "view")
                if (view != null) {
                    IslandLog.i("expandedToBigIsland reapply")
                    reapplyDelayed(view)
                }
                result
            }
            hookBefore(module, delegate, "appExpandedToBigIslandAnimation", 1, "appLandingBefore") { chain ->
                markAppLanding()
                chain.proceed()
            }
            hookBefore(module, delegate, "appExpandedToBigIslandAnimation", 2, "appLandingBefore") { chain ->
                markAppLanding()
                chain.proceed()
            }
            hookBefore(module, delegate, "appExpandedToSmallIslandAnimation", 1, "appLandingBefore") { chain ->
                markAppLanding()
                chain.proceed()
            }
            hookBefore(module, delegate, "appExpandedToSmallIslandAnimation", 2, "appLandingBefore") { chain ->
                markAppLanding()
                chain.proceed()
            }
            hookBefore(module, delegate, "appExpandedToHiddenAnimation", 1, "appLandingBefore") { chain ->
                markAppLanding()
                chain.proceed()
            }
            hookBefore(module, delegate, "appExpandedToTempHiddenAnimation", 1, "appLandingBefore") { chain ->
                markAppLanding()
                chain.proceed()
            }
            hookAfter(module, delegate, "appExpandedToBigIslandAnimation", 2, "appExpandedToBigIslandAnimation") { chain, result ->
                onIslandExitTransition(chain.thisObject, "appExpanded->big")
                result
            }
            hookBefore(module, delegate, "appExpandedToBigIslandOnComplete", 3, "appExpandedToBigIslandOnComplete") { chain ->
                // The transition may restore the fake preview before this
                // callback. Clear its content and re-apply the real content
                // alignment right before the system shows the real island.
                val view = chain.args.getOrNull(0)
                if (view != null) {
                    resetBigIslandContentTransform(chain.thisObject)
                    applyRealMediaOffsets(view)
                    setFakeContentVisible(chain.thisObject, false)
                }
                chain.proceed()
            }
            hookBefore(module, delegate, "fakeViewToBigIsland", 2, "resetFakeViewToBigIsland") { chain ->
                resetBigIslandContentTransform(chain.thisObject)
                chain.proceed()
            }
            hookAfter(module, delegate, "fakeViewToBigIsland", 2, "fakeViewToBigIsland") { chain, result ->
                onIslandExitTransition(chain.thisObject, "fake->big")
                result
            }
            hookBefore(module, delegate, "hiddenToBigIslandAnimation", 1, "hiddenToBigIslandAnimation") { chain ->
                resetBigIslandContentTransform(chain.thisObject)
                markForceArea()
                chain.proceed()
            }
            hookBefore(module, delegate, "initToBigIslandAnimation", 1, "initToBigIslandAnimation") { chain ->
                resetBigIslandContentTransform(chain.thisObject)
                markForceArea()
                chain.proceed()
            }
            hookAfter(module, delegate, "fakeViewToExpanded", 2, "fakeViewToExpanded") { chain, result ->
                logFakeTransition(chain.thisObject, "fake->expanded")
                result
            }
            hookAfter(module, delegate, "getCutoutTop", 0, "getCutoutTop") { chain, result ->
                val view = Reflect.get(chain.thisObject, "view")
                if (view != null && Cfg.stateActive(Cfg.S_BIG, Reflect.contextOf(view)) &&
                    (gatherScaleTargetApplied || isAppLanding())
                ) {
                    // Keep the final point at the configured retract center
                    // rather than following the big-island Y offset.
                    numberResult(result, Cfg.retractCenterY() - 0.5f)
                } else {
                    result
                }
            }
            hookAfter(module, delegate, "getCutoutWidth", 0, "getCutoutWidth") { chain, result ->
                val view = Reflect.get(chain.thisObject, "view")
                if (view != null && Cfg.stateActive(Cfg.S_BIG, Reflect.contextOf(view)) &&
                    (gatherScaleTargetApplied || isAppLanding())
                ) {
                    // Right edge of a 1 px dot centred on the retract point.
                    numberResult(result, Cfg.retractCenterX() + 0.5f)
                } else {
                    result
                }
            }
            hookAfter(module, delegate, "getCutoutHeight", 0, "getCutoutHeight") { chain, result ->
                val view = Reflect.get(chain.thisObject, "view")
                if (view != null && Cfg.stateActive(Cfg.S_BIG, Reflect.contextOf(view)) &&
                    (gatherScaleTargetApplied || isAppLanding())
                ) {
                    // Bottom edge of a 1 px dot centred on the retract point.
                    numberResult(result, Cfg.retractCenterY() + 0.5f)
                } else {
                    result
                }
            }
        }

        hookAfter(module, base, "onIslandClick", 0, "onIslandClick") { chain, result ->
            applyArtWave(chain.thisObject)
            reapplyDelayed(chain.thisObject)
            result
        }

        if (content != null) {
            hookAfter(module, content, "onIslandClick", 0, "onIslandClick") { chain, result ->
                applyArtWave(chain.thisObject)
                reapplyDelayed(chain.thisObject)
                result
            }
            hookBefore(module, content, "updateBigIslandLayout", 0, "updateBigIslandLayoutBefore") { chain ->
                applyBigWidth(chain.thisObject)
                applySmallWidth(chain.thisObject)
                chain.proceed()
            }
            hookAfter(module, content, "updateBigIslandLayout", 0, "updateBigIslandLayout") { chain, result ->
                applyArtWave(chain.thisObject)
                reapplyDelayed(chain.thisObject)
                result
            }
            hookAfter(module, content, "updateExpandedView", 2, "updateExpandedView") { chain, result ->
                reapplyDelayed(chain.thisObject)
                result
            }
        }

        if (window != null) {

            hookAfter(module, window, "addDynamicIslandData", 5, "addDynamicIslandData") { chain, result ->
                val self = chain.thisObject
                if (self is View) {
                    lastWindow = WeakReference(self)
                    scheduleWindowRefresh(self)
                }
                result
            }
            hookAfter(module, window, "getCutoutRect", 0, "getCutoutRect") { chain, result ->
                if (result is Rect && Cfg.stateActive(Cfg.S_BIG, Reflect.contextOf(chain.thisObject))) {
                    val width = result.width()
                    val height = result.height()
                    if (width > 0 && height > 0) {
                        val bigX = Cfg.bigX()
                        val bigY = Cfg.bigY()
                        val halfW = width / 2
                        val halfH = height / 2
                        result.set(bigX - halfW, bigY - halfH, bigX + halfW, bigY + halfH)
                    }
                }
                result
            }
            hookAfter(module, window, "getCutoutRect", 0, "getCutoutRect install") { chain, result ->
                val self = chain.thisObject
                if (self is View) installConfigListener(self)
                result
            }
        }

        if (coord != null) {
            // On the 17.x plugin updateTouchRegion lives on the event coordinator,
            // not on DynamicIslandWindowView.
            hookAfter(module, coord, "updateTouchRegion", 0, "updateTouchRegion") { chain, result ->
                val windowView = Reflect.get(chain.thisObject, "windowView")
                if (windowView is View) installConfigListener(windowView)
                result
            }
            hookAfter(module, coord, "getDefaultIslandTouchRegion", 0, "getDefaultIslandTouchRegion") { chain, result ->
                val self = chain.thisObject
                val windowView = Reflect.get(self, "windowView")
                if (windowView is View) installConfigListener(windowView)
                var context = if (windowView is View) windowView.context else null
                if (context == null) context = Reflect.get(self, "ctx") as? Context
                if (Cfg.active(context) && context != null) {
                    Region(0, 0, Reflect.screenWidth(context) / 2, Reflect.dp(context, 60))
                } else {
                    result
                }
            }
        }

        try {
            hookOs4(module, loader)
        } catch (error: Throwable) {
            IslandLog.e("hookOs4", error)
        }

        // Keep the fake-view class referenced so the import is not unused on builds
        // where the OS4 hooks are unavailable.
        if (FAKE.isNotEmpty() && UTILS.isNotEmpty()) {
            // no-op
        }
    }

    private fun hookOs4(module: XposedModule, loader: ClassLoader) {
        val content = Reflect.cls(CONTENT, loader)
        if (content != null) {
            hookAfter(module, content, "calculateBigIslandWidth", 0, "os4 calculateBigIslandWidth") { chain, result ->
                applyBigWidth(chain.thisObject)
                applyX(chain.thisObject, "os4 calculateBigIslandWidth")
                Reflect.call(chain.thisObject, "updateBigIslandLayout")
                result
            }
            hookAfter(module, content, "updateExpandedView", 3, "os4 updateExpandedView") { chain, result ->
                reapplyDelayed(chain.thisObject)
                result
            }
            hookAfter(module, content, "updateBigIslandView", 3, "os4 content updateBigIslandView") { chain, result ->
                applyArtWave(chain.thisObject)
                reapplyDelayed(chain.thisObject)
                result
            }
        }
        val base = Reflect.cls(BASE, loader)
        if (base != null) {
            hookAfter(module, base, "updateBigIslandView", 3, "os4 base updateBigIslandView") { chain, result ->
                applyArtWave(chain.thisObject)
                reapplyDelayed(chain.thisObject)
                result
            }
        }
        val fakeAnimator = Reflect.cls("miui.systemui.dynamicisland.anim.ui.animator.FakeViewAnimator", loader)
        if (fakeAnimator != null) {
            hookBefore(module, fakeAnimator, "fakeViewToBigIsland", 2, "os4 reset fakeViewToBigIsland") { chain ->
                val delegate = Reflect.get(chain.thisObject, "delegate")
                if (delegate != null) {
                    resetBigIslandContentTransform(delegate)
                }
                chain.proceed()
            }
            hookAfter(module, fakeAnimator, "fakeViewToBigIsland", 2, "os4 fakeViewToBigIsland") { chain, result ->
                val delegate = Reflect.get(chain.thisObject, "delegate")
                if (delegate != null) {
                    onIslandExitTransition(delegate, "os4 fake->big")
                }
                result
            }
            hookAfter(module, fakeAnimator, "fakeViewToExpanded", 2, "os4 fakeViewToExpanded") { chain, result ->
                val delegate = Reflect.get(chain.thisObject, "delegate")
                if (delegate != null) {
                    logFakeTransition(delegate, "os4 fake->expanded")
                }
                result
            }
        }
        val propertyUpdater = Reflect.cls(
            "miui.systemui.dynamicisland.anim.ui.animator.IslandPropertyUpdater",
            loader,
        )
        if (propertyUpdater != null) {
            hookAfter(module, propertyUpdater, "updateBigIsland", 1, "os4 updateBigIsland") { chain, result ->
                val fakeDelegate = lastFakeDelegate.get()
                if (fakeDelegate != null) {
                    if (isIslandAnimating()) followFakeSlide(fakeDelegate)
                    if (isFakeEmptyCapsule()) setFakeContentVisible(fakeDelegate, false)
                }
                val view = Reflect.get(chain.thisObject, "view")
                if (view != null) {
                    applyArtWaveOnTop(view)
                }
                result
            }
        }
        val calculator = Reflect.cls(
            "miui.systemui.dynamicisland.anim.ui.animator.IslandCoordinateCalculator",
            loader,
        )
        if (calculator != null) {
            IslandLog.i("OS4 IslandCoordinateCalculator found")
            hookAfter(module, calculator, "getSmallIslandStart", 0, "os4 getSmallIslandStart") { chain, result ->
                os4SmallStart(chain.thisObject, result)
            }
            hookAfter(module, calculator, "getSmallIslandX", 0, "os4 getSmallIslandX") { chain, result ->
                os4SmallX(chain.thisObject, result)
            }
            hookAfter(module, calculator, "getCutoutStart", 0, "os4 getCutoutStart") { chain, result ->
                os4CutoutStart(chain.thisObject, result)
            }
            hookAfter(module, calculator, "getCutoutEnd", 0, "os4 getCutoutEnd") { chain, result ->
                os4CutoutEnd(chain.thisObject, result)
            }
            hookAfter(module, calculator, "getCutoutTop", 0, "os4 getCutoutTop") { chain, result ->
                os4CutoutTop(chain.thisObject, result)
            }
            hookAfter(module, calculator, "getCutoutBottom", 0, "os4 getCutoutBottom") { chain, result ->
                os4CutoutBottom(chain.thisObject, result)
            }
        } else {
            IslandLog.i("OS4 IslandCoordinateCalculator not found (OS3)")
        }
    }

    private fun hookBigIslandAnim(module: XposedModule, base: Class<*>, argc: Int) {
        hookBefore(module, base, "doBigIslandAnim", argc, "doBigIslandAnim/$argc") { chain ->
            val self = chain.thisObject
            val context = Reflect.contextOf(self)
            if (context == null || !Cfg.stateActive(Cfg.S_BIG, context)) {
                return@hookBefore chain.proceed()
            }
            val args = chain.args.toTypedArray()
            val screenWidth = Reflect.screenWidth(context)
            val width = (args.getOrNull(2) as? Number)?.toInt() ?: 0
            val contentView = args.getOrNull(8)
            val contentIsNotView = contentView !is View
            if (args.size < 9 || width <= 0) return@hookBefore chain.proceed()
            val customWidth = customBigWidthPx(context, contentView)
            if (!isMediaIsland(contentView)) {
                val target = targetLeft(context, contentView)
                // Let the system animate the width; keep the left edge at the
                // configured island-left anchor.
                val translation = target - (screenWidth - width) / 2.0f
                args[3] = translation
                IslandLog.i(
                    "non-media island -> W=$width p4=$translation left=$target custom=$customWidth",
                )
                return@hookBefore chain.proceed(args)
            }
            if (customWidth > 0) {
                val translation = ((Cfg.bigX() - 82) + 120f) - (screenWidth - width) / 2.0f
                args[3] = translation
                IslandLog.i(
                    "media island(custom) -> single=${!contentIsNotView} W=$width p4=$translation screen=$screenWidth custom=$customWidth",
                )
                return@hookBefore chain.proceed(args)
            }
            val newWidth = maxOf(120, width - 40)
            val translation = ((Cfg.bigX() - 82) + 120f) - (screenWidth - newWidth) / 2.0f
            args[2] = newWidth
            args[3] = translation
            IslandLog.i(
                "media island -> single=${!contentIsNotView} W=$newWidth p4=$translation screen=$screenWidth custom=$customWidth",
            )
            chain.proceed(args)
        }
        hookAfter(module, base, "doBigIslandAnim", argc, "doBigIslandAnim/$argc") { chain, result ->
            try {
                applyArtWave(chain.args.getOrNull(8))
            } catch (error: Throwable) {
                IslandLog.e("artWaveOffset", error)
            }
            result
        }
    }

    // ---------------------------------------------------------------------
    // Small-island positioning (delegate)
    // ---------------------------------------------------------------------

    private fun smallIslandLeft(delegate: Any?, result: Any?): Any? {
        val view = Reflect.get(delegate, "view") ?: return result
        val context = Reflect.contextOf(view)
        if (!Cfg.active(context)) return result
        val smallWidth = Reflect.callInt(view, "getSmallIslandViewWidth")
        val smallView = Reflect.call(view, "getSmallIslandView")
        val hasSmall = Reflect.call(view, "hasSmallIsland") as? Boolean ?: false
        if (hasSmall) {
            if (Cfg.stateActive(Cfg.S_SUB, context)) {
                val bigWidth = Reflect.callInt(view, "getBigIslandViewWidthHasSmallIsland")
                val target = targetLeft(context, view) + bigWidth + Reflect.dp(context, 8) + Cfg.subDx()
                if (smallView is View) smallView.translationY = Cfg.offsetY(Cfg.S_SUB).toFloat()
                applySubIcon(smallView, context, true)
                return numberResult(result, target.toFloat())
            }
            return result
        }
        if (Cfg.stateActive(Cfg.S_SMALL, context)) {
            if (smallView is View) smallView.translationY = Cfg.offsetY(Cfg.S_SMALL).toFloat()
            applySubIcon(smallView, context, false)
            return numberResult(result, Cfg.smallX())
        }
        return result
    }

    private fun smallIslandX(delegate: Any?, result: Any?): Any? {
        val view = Reflect.get(delegate, "view") ?: return result
        val context = Reflect.contextOf(view)
        if (!Cfg.active(context)) return result
        val smallWidth = Reflect.callInt(view, "getSmallIslandViewWidth")
        val hasSmall = Reflect.call(view, "hasSmallIsland") as? Boolean ?: false
        if (hasSmall) {
            if (Cfg.stateActive(Cfg.S_SUB, context)) {
                val bigWidth = Reflect.callInt(view, "getBigIslandViewWidthHasSmallIsland")
                val target = targetLeft(context, view) + bigWidth + Reflect.dp(context, 8) + Cfg.subDx()
                applySubIcon(Reflect.call(view, "getSmallIslandView"), context, true)
                val screenWidth = Reflect.screenWidth(context)
                return numberResult(result, smallWidth / 2 + target - screenWidth / 2)
            }
            return result
        }
        if (Cfg.stateActive(Cfg.S_SMALL, context)) {
            val screenWidth = Reflect.screenWidth(context)
            return numberResult(result, Cfg.smallX() + smallWidth / 2f - screenWidth / 2f)
        }
        return result
    }

    private fun os4SmallStart(calculator: Any?, result: Any?): Any? {
        try {
            val view = Reflect.get(calculator, "view")
            val context = Reflect.contextOf(view)
            if (context == null || !Cfg.active(context) ||
                Reflect.callBool(view, "hasSmallIsland") ||
                !Cfg.stateActive(Cfg.S_SMALL, context)
            ) {
                return result
            }
            return numberResult(result, Cfg.smallX())
        } catch (error: Throwable) {
            IslandLog.e("os4SmallStart", error)
            return result
        }
    }

    private fun os4SmallX(calculator: Any?, result: Any?): Any? {
        try {
            val view = Reflect.get(calculator, "view")
            val context = Reflect.contextOf(view) ?: return result
            if (!Cfg.active(context)) return result
            val screenWidth = Reflect.screenWidth(context)
            val smallWidth = Reflect.callInt(view, "getSmallIslandViewWidth")
            if (Reflect.callBool(view, "hasSmallIsland")) {
                if (!Cfg.stateActive(Cfg.S_SUB, context)) return result
                var bigWidth = Reflect.callInt(view, "getBigIslandViewWidthHasSmallIsland")
                if (bigWidth <= 0) bigWidth = Reflect.callInt(view, "getBigIslandViewWidth")
                applySubIcon(Reflect.call(view, "getSmallIslandView"), context, true)
                val target = targetLeft(context, view) + bigWidth +
                    Reflect.dp(context, 8) + Cfg.subDx() + smallWidth / 2f -
                    screenWidth / 2f
                return numberResult(result, target)
            }
            if (Cfg.stateActive(Cfg.S_SMALL, context)) {
                applySubIcon(Reflect.call(view, "getSmallIslandView"), context, false)
                return numberResult(result, Cfg.smallX() + smallWidth / 2f - screenWidth / 2f)
            }
            return result
        } catch (error: Throwable) {
            IslandLog.e("os4SmallX", error)
            return result
        }
    }

    private fun os4CutoutStart(calculator: Any?, result: Any?): Any? {
        try {
            val view = Reflect.get(calculator, "view")
            val context = Reflect.contextOf(view)
            if (context != null && Cfg.stateActive(Cfg.S_BIG, context)) {
                val point = Cfg.retractCenterX() - 0.5f
                return numberResult(
                    result,
                    if (isAppLanding() || gatherScaleTargetApplied) point else targetLeft(context, view).toFloat(),
                )
            }
        } catch (error: Throwable) {
            IslandLog.e("os4CutoutStart", error)
        }
        return result
    }

    private fun os4CutoutEnd(calculator: Any?, result: Any?): Any? {
        try {
            val view = Reflect.get(calculator, "view")
            val context = Reflect.contextOf(view)
            if (context != null && Cfg.stateActive(Cfg.S_BIG, context) &&
                (isAppLanding() || gatherScaleTargetApplied)
            ) {
                return numberResult(result, Cfg.retractCenterX() + 0.5f)
            }
        } catch (error: Throwable) {
            IslandLog.e("os4CutoutEnd", error)
        }
        return result
    }

    private fun os4CutoutTop(calculator: Any?, result: Any?): Any? {
        try {
            val view = Reflect.get(calculator, "view")
            val context = Reflect.contextOf(view)
            if (context != null && Cfg.stateActive(Cfg.S_BIG, context) &&
                (isAppLanding() || gatherScaleTargetApplied)
            ) {
                return numberResult(result, Cfg.retractCenterY() - 0.5f)
            }
        } catch (error: Throwable) {
            IslandLog.e("os4CutoutTop", error)
        }
        return result
    }

    private fun os4CutoutBottom(calculator: Any?, result: Any?): Any? {
        try {
            val view = Reflect.get(calculator, "view")
            val context = Reflect.contextOf(view)
            if (context != null && Cfg.stateActive(Cfg.S_BIG, context) &&
                (isAppLanding() || gatherScaleTargetApplied)
            ) {
                return numberResult(result, Cfg.retractCenterY() + 0.5f)
            }
        } catch (error: Throwable) {
            IslandLog.e("os4CutoutBottom", error)
        }
        return result
    }

    // ---------------------------------------------------------------------
    // Geometry helpers
    // ---------------------------------------------------------------------

    /**
     * The stock hide animation fades the big-island content out almost
     * instantly while the pill takes ~0.5s to collapse. That leaves a blank
     * black pill before it vanishes. Use the same spring as the pill
     * collapse for the content fade so both finish together.
     *
     * ALPHA_EASE is only read by the three big-island hide animations, so
     * replacing it does not affect the reverse appearance animation.
     */
    private fun softenHideAlphaEase(delegate: Any?) {
        if (delegate == null || delegate in softenedHideAlphaDelegates) return
        try {
            val showEase = Reflect.get(delegate, "SHOW_EASE") ?: return
            val field = delegate.javaClass.getDeclaredField("ALPHA_EASE")
            field.isAccessible = true
            field.set(delegate, showEase)
            softenedHideAlphaDelegates.add(delegate)
            IslandLog.i("island hide alpha ease softened")
        } catch (error: Throwable) {
            softenedHideAlphaDelegates.add(delegate)
            IslandLog.e("island hide alpha ease softening failed", error)
        }
    }

    private fun beginIslandHide() {
        islandHideDepth.set((islandHideDepth.get() ?: 0) + 1)
        gatherScaleTargetApplied = true
    }

    private fun endIslandHide() {
        val depth = (islandHideDepth.get() ?: 0) - 1
        if (depth <= 0) {
            islandHideDepth.remove()
        } else {
            islandHideDepth.set(depth)
        }
    }

    private fun captureContainerAlphaProperty(delegate: Class<*>) {
        if (containerAlphaProperty == null) {
            containerAlphaProperty = staticField(delegate, "CONTAINER_ALPHA")
        }
        if (bigIslandAlphaProperty == null) {
            bigIslandAlphaProperty = staticField(delegate, "BIG_ISLAND_ALPHA")
        }
        if (bigIslandScaleProperty == null) {
            bigIslandScaleProperty = staticField(delegate, "BIG_ISLAND_SCALE")
        }
        if (bigIslandBlurProperty == null) {
            bigIslandBlurProperty = staticField(delegate, "BIG_ISLAND_BLUR")
        }
        if (containerAlphaProperty == null || bigIslandScaleProperty == null) {
            IslandLog.w("island retract properties not fully available")
        }
    }

    /**
     * During a hide animation the stock animation fades the container out at
     * the same time as it clips. With the clip target set to a 1 px point at
     * the camera cutout, keeping the container opaque makes the pill visibly
     * shrink into that hidden point; the window/state hide then removes it.
     */
    /**
     * The stock hide transition briefly leaves the app-icon small island and
     * the fake transition view at the native centre of the status bar. They
     * are what stayed visible after the big island had already shrunk toward
     * the camera. Hide them for the hide-to-empty paths so only the big pill
     * remains and retracts into the camera cutout.
     */
    private fun hideAuxiliaryIslands(delegate: Any?) {
        val view = Reflect.get(delegate, "view") ?: return
        val smallIsland = Reflect.call(view, "getSmallIslandView") as? View
        if (smallIsland != null) {
            smallIsland.visibility = View.INVISIBLE
        }
        val fakeView = Reflect.call(view, "getFakeView") as? View
        if (fakeView != null) {
            fakeView.visibility = View.INVISIBLE
        }
    }

    private fun keepPillOpaqueForHide(delegate: Any?, state: Any?) {
        if (state == null || (islandHideDepth.get() ?: 0) <= 0) return
        val containerAlpha = containerAlphaProperty ?: return
        val view = Reflect.get(delegate, "view")
        val width = if (view != null) Reflect.callInt(view, "getBigIslandViewWidth") else 0
        val targetScale = if (width > 0) 1f / width else 0.003f
        try {
            Reflect.call(state, "add", containerAlpha, 1.0f, longArrayOf())
            bigIslandAlphaProperty?.let {
                Reflect.call(state, "add", it, 1.0f, longArrayOf())
            }
            bigIslandBlurProperty?.let {
                Reflect.call(state, "add", it, 0.0f, longArrayOf())
            }
            bigIslandScaleProperty?.let {
                Reflect.call(state, "add", it, targetScale, longArrayOf())
                gatherScaleTargetApplied = true
            }
            prepareGatherPivot(view)
            IslandLog.i("island retract gathers content to hole scale=$targetScale")
        } catch (error: Throwable) {
            IslandLog.e("island retract gather setup failed", error)
        }
    }

    /** Reset the content transform left behind by a gather retract. */
    private fun resetBigIslandContentTransform(delegate: Any?) {
        try {
            val view = Reflect.get(delegate, "view") ?: return
            val bigView = Reflect.call(view, "getBigIslandView") as? View ?: return
            if (bigView.scaleX != 1f) bigView.scaleX = 1f
            if (bigView.scaleY != 1f) bigView.scaleY = 1f
            if (bigView.alpha != 1f) bigView.alpha = 1f
            if (bigView.translationY != 0f) bigView.translationY = 0f
            Reflect.setFloat(delegate, "bigIslandScale", 1f)
            Reflect.setFloat(delegate, "bigIslandAlpha", 1f)
            Reflect.setFloat(delegate, "bigIslandBlur", 0f)
            gatherScaleTargetApplied = false
            IslandLog.i("reset big content transform")
        } catch (error: Throwable) {
            IslandLog.e("reset big content transform failed", error)
        }
    }

    /**
     * Scale the big-island content around the configured retract center
     * instead of only clipping the background from one side. With the
     * background clip and this scale on the same spring, the pill and its
     * content converge radially onto the 1 px dot.
     */
    private fun prepareGatherPivot(view: Any?) {
        val bigView = Reflect.call(view, "getBigIslandView") as? View ?: return
        if (gatherPivotView.get() !== bigView) {
            gatherPivotX = bigView.pivotX
            gatherPivotY = bigView.pivotY
            gatherPivotView = WeakReference(bigView)
        }
        bigView.pivotX = (Cfg.retractCenterX() - bigView.left).toFloat()
        bigView.pivotY = (Cfg.retractCenterY() - bigView.top).toFloat()
    }

    private fun restoreGatherPivot() {
        val view = gatherPivotView.get() ?: return
        view.pivotX = gatherPivotX
        view.pivotY = gatherPivotY
        gatherPivotView = WeakReference(null)
    }

    private fun staticField(cls: Class<*>, name: String): Any? {
        var type: Class<*>? = cls
        while (type != null) {
            try {
                val field = type.getDeclaredField(name)
                field.isAccessible = true
                return field.get(null)
            } catch (_: NoSuchFieldException) {
                type = type.superclass
            } catch (_: Throwable) {
                return null
            }
        }
        return null
    }

    private fun targetLeft(context: Context?, view: Any?): Int {
        return Cfg.bigX()
    }

    private fun applyX(view: Any?, source: String) {
        val context = Reflect.contextOf(view)
        if (!Cfg.stateActive(Cfg.S_BIG, context)) return
        val bigX = Cfg.bigX()
        Reflect.setInt(view, "bigIslandX", bigX)
        Reflect.setInt(view, "bigIslandXHasSmallIsland", bigX)
        applyArtWave(view)
    }

    private fun applyY(view: Any?, raw: Any?) {
        if (!Cfg.stateActive(Cfg.S_BIG, Reflect.contextOf(view))) return
        val bigY = Cfg.bigY().toFloat()
        Reflect.setFloat(view, "cutoutY", bigY)
        if (Reflect.get(view, "pendingCutoutY") != null) {
            Reflect.setFloat(view, "pendingCutoutY", bigY)
        }
        Reflect.call(view, "calculateBigIslandY")
    }

    private fun customBigWidthPx(context: Context?, view: Any? = null): Int {
        if (context == null || !Cfg.active(context)) return 0
        val widthDp = bigWidthForStyle(view, context)
        if (widthDp <= 0) return 0
        val screenWidth = Reflect.screenWidth(context)
        if (screenWidth <= 0) return 0
        return Reflect.dp(context, widthDp).coerceIn(1, screenWidth)
    }

    private fun hasAlbumArt(obj: Any?): Boolean {
        val name = leftPicName(obj)?.lowercase() ?: return false
        return name.contains("album") || name.contains("media") ||
            name.contains("cover") || name.contains("music")
    }

    /**
     * Resolve the width for the currently displayed style. A configured style
     * width of 0 deliberately returns 0 (leave the system width alone) rather
     * than borrowing another style's width or the global big-island width.
     */
    private fun bigWidthForStyle(view: Any?, context: Context): Int {
        if (view == null) return Cfg.bigWidth()
        if (isChargingIsland(view, context)) {
            val chargeWidth = Cfg.stateWidth(Cfg.S_CHARGE)
            if (chargeWidth > 0) IslandLog.i("charge style width=$chargeWidth dp")
            return chargeWidth
        }
        if (isSmsIsland(view)) return Cfg.stateWidth(Cfg.S_SMS)
        if (isDigitTextIsland(view) || isFunctionalIsland(view)) {
            return Cfg.stateWidth(Cfg.S_DIGIT_ICON)
        }
        if (hasAlbumArt(view)) return Cfg.stateWidth(Cfg.S_ART)
        if (hasAppIcon(view, context)) return Cfg.stateWidth(Cfg.S_APP_ICON)
        if (isMediaIsland(view)) return Cfg.stateWidth(Cfg.S_WAVE)
        return Cfg.bigWidth()
    }

    private fun isChargingIsland(obj: Any?, context: Context?): Boolean {
        if (obj !is View || context == null) return false
        val id = Reflect.id(context, "charge_view")
        if (id == 0) return false
        val view = obj.findViewById<View>(id)
        if (view != null && view.visibility == View.VISIBLE) return true
        return leftPicName(obj)?.contains("charger") == true
    }

    private fun islandPackage(obj: Any?): String? {
        var current = obj
        var depth = 0
        while (current != null && depth < 6) {
            try {
                val data = Reflect.call(current, "getCurrentIslandData")
                if (data != null) {
                    val extras = Reflect.call(data, "getExtras") as? Bundle
                    val pkg = extras?.getString("miui.pkg.name")
                        ?: (extras?.getParcelable("miui.sbn") as? StatusBarNotification)?.packageName
                    if (!pkg.isNullOrEmpty()) return pkg
                }
            } catch (_: Throwable) {
            }
            current = (current as? View)?.parent
            depth++
        }
        return null
    }

    private fun isXiaomiFunctionIsland(obj: Any?): Boolean {
        val pkg = islandPackage(obj) ?: return false
        val matched = pkg in XIAOMI_FUNCTION_PACKAGES ||
            pkg.startsWith("com.xiaomi.mirror.") ||
            pkg.startsWith("com.xiaomi.cast.") ||
            pkg.startsWith("com.milink.")
        if (matched && pkg != lastCastPackage) {
            lastCastPackage = pkg
            IslandLog.i("functional cast island pkg=$pkg")
        }
        return matched
    }

    private fun isSmsIsland(obj: Any?): Boolean {
        val pkg = islandPackage(obj)
        val packageMatched = pkg in SMS_ISLAND_PACKAGES ||
            pkg?.startsWith("com.android.messaging.") == true ||
            pkg?.startsWith("com.android.mms.") == true ||
            pkg?.startsWith("com.miui.smsextra.") == true
        val iconName = leftPicName(obj)?.lowercase()
        val iconMatched = iconName == "sms" || iconName == "mms"
        val matched = packageMatched || iconMatched
        val marker = pkg ?: iconName ?: "unknown"
        if (matched && marker != lastSmsPackage) {
            lastSmsPackage = marker
            IslandLog.i("functional sms island pkg=$marker")
        }
        return matched
    }

    private fun isFunctionalIsland(obj: Any?): Boolean =
        isXiaomiFunctionIsland(obj) || isSmsIsland(obj)

    private fun isCallIsland(obj: Any?): Boolean {
        val pkg = islandPackage(obj)
        val packageMatched = pkg == CALL_ISLAND_PACKAGE || pkg?.startsWith("$CALL_ISLAND_PACKAGE.") == true
        val iconMatched = leftPicName(obj)?.contains("call", ignoreCase = true) == true
        val matched = packageMatched || iconMatched
        val marker = pkg ?: leftPicName(obj) ?: "unknown"
        if (matched && marker != lastCallPackage) {
            lastCallPackage = marker
            IslandLog.i("call island pkg=$marker")
        }
        return matched
    }

    private fun hasAppIcon(obj: Any?, context: Context?): Boolean {
        if (obj !is View || context == null) return false
        for (name in arrayOf("island_app_icon", "island_icon", "island_fix_icon")) {
            val id = Reflect.id(context, name)
            if (id == 0) continue
            val candidate = obj.findViewById<View>(id)
            if (candidate != null && candidate.visibility == View.VISIBLE && candidate.width > 0) {
                return true
            }
        }
        return false
    }

    private fun applyBigWidth(self: Any?) {
        val context = Reflect.contextOf(self) ?: return
        val widthPx = customBigWidthPx(context, self)
        if (widthPx <= 0) return

        Reflect.setInt(self, "bigIslandViewWidth", widthPx)
        Reflect.setInt(self, "bigIslandViewWidthHasSmallIsland", widthPx)
        if (widthPx != lastBigWidthPx) {
            lastBigWidthPx = widthPx
            IslandLog.i("big width=$widthPx")
        }
    }

    private fun applySmallWidth(self: Any?) {
        if (self !is View) return
        val context = self.context ?: return
        if (!Cfg.stateActive(Cfg.S_BIG, context)) return
        val hasSmall = Reflect.call(self, "hasSmallIsland") as? Boolean ?: false
        val desiredDp = if (hasSmall) {
            if (Cfg.stateActive(Cfg.S_SUB_ICON, context)) {
                Cfg.stateWidth(Cfg.S_SUB_ICON)
            } else {
                Cfg.stateWidth(Cfg.S_SUB)
            }
        } else {
            Cfg.stateWidth(Cfg.S_SMALL)
        }
        if (desiredDp <= 0) return
        val widthPx = Reflect.dp(context, desiredDp).coerceAtLeast(1)
        if (widthPx <= 0) return
        if (Reflect.getInt(self, "smallIslandViewWidth", -1) != widthPx) {
            Reflect.setInt(self, "smallIslandViewWidth", widthPx)
        }
        val smallView = Reflect.call(self, "getSmallIslandView") as? View
        val params = smallView?.layoutParams
        if (params != null && params.width != widthPx) {
            // Do not requestLayout from inside the layout-update hook: the
            // surrounding SystemUI pass is already laying out and an extra
            // request can spin the charging animation.
            params.width = widthPx
        }
    }

    private fun applyExpandedWidthBefore(self: Any?, args: Array<Any?>) {
        val context = Reflect.contextOf(self) ?: return
        if (!Cfg.stateActive(Cfg.S_BIG, context)) return
        val widthDp = Cfg.stateWidth(Cfg.S_EXP)
        if (widthDp <= 0) return
        val widthPx = Reflect.dp(context, widthDp)
        args[0] = widthPx
    }

    // ---------------------------------------------------------------------
    // In-island custom adjustments
    // ---------------------------------------------------------------------

    private fun applyArtWave(view: Any?) {
        applyArtWave(view, isIslandAnimating())
    }

    /** Lightweight final alignment used on the transition completion path. */
    private fun applyRealMediaOffsets(obj: Any?) {
        if (obj !is View) return
        val context = obj.context ?: return
        if (!Cfg.stateActive(Cfg.S_BIG, context)) return
        val artActive = Cfg.stateActive(Cfg.S_ART, context)
        val artDx = if (artActive) Cfg.artDx().toFloat() else 0f
        val artDy = if (artActive) Cfg.artDy().toFloat() else 0f
        val waveActive = Cfg.stateActive(Cfg.S_WAVE, context)
        val waveDx = if (waveActive) Cfg.waveDx() + 150f else 0f
        val waveDy = if (waveActive) Cfg.waveDy().toFloat() else 0f
        val left = Reflect.call(obj, "getBigIslandAreaLeft") as? View
        if (left != null) {
            if (left.translationX != artDx) left.translationX = artDx
            if (left.translationY != artDy) left.translationY = artDy
        }
        val right = Reflect.call(obj, "getBigIslandAreaRight") as? View
        if (right != null) {
            if (right.translationX != waveDx) right.translationX = waveDx
            if (right.translationY != waveDy) right.translationY = waveDy
        }
    }

    private fun applyArtWaveOnTop(view: Any?) {
        applyArtWave(view, !(!isIslandAnimating() && System.currentTimeMillis() < forceAreaUntil))
    }

    private fun applyArtWave(obj: Any?, animating: Boolean) {
        if (obj !is View) return
        val context = obj.context ?: return
        if (!Cfg.stateActive(Cfg.S_BIG, context)) return
        if (!isMediaIsland(obj)) {
            resetArtWave(obj)
            val areaLeft = Reflect.call(obj, "getBigIslandAreaLeft")
            if (areaLeft is View) {
                val dx: Float
                val dy: Float
                if (isDigitTextIsland(obj)) {
                    val active = Cfg.stateActive(Cfg.S_DIGIT_ICON, context)
                    dx = (Reflect.dp(context, 33) + if (active) Cfg.digitIconDx() else 0).toFloat()
                    dy = if (active) Cfg.digitIconDy().toFloat() else 0f
                } else {
                    dx = (if (!bigIslandLeftHasText(obj)) Reflect.dp(context, 43) else Reflect.dp(context, 29)).toFloat()
                    dy = 0f
                }
                if (areaLeft.translationX != dx) areaLeft.translationX = dx
                if (areaLeft.translationY != dy) areaLeft.translationY = dy
            }
            if (isDigitTextIsland(obj)) applyDigitTimeOffset(obj, context)
            shiftAppIcon(obj, context)
            applyAppContentOffset(obj, context)
            applyFakeArtWave(obj, context, 0f, 0f, 0f, 0f)
            return
        }
        val artActive = Cfg.stateActive(Cfg.S_ART, context)
        val artDy = if (artActive) Cfg.artDy().toFloat() else 0f
        val waveActive = Cfg.stateActive(Cfg.S_WAVE, context)
        val waveDy = if (waveActive) Cfg.waveDy().toFloat() else 0f
        val areaLeft = Reflect.call(obj, "getBigIslandAreaLeft") as? View
        val areaRight = Reflect.call(obj, "getBigIslandAreaRight") as? View
        val capsule = Reflect.call(obj, "getBigIslandView") as? View ?: obj
        val artRel = if (artActive) {
            (Cfg.artDx() - Cfg.defaultDx(Cfg.S_ART)).toFloat()
        } else {
            0f
        }
        val waveRel = if (waveActive) {
            (Cfg.waveDx() - Cfg.defaultDx(Cfg.S_WAVE)).toFloat()
        } else {
            0f
        }
        val marginPx = Reflect.dp(context, 8).toFloat() - 1f
        var artDx = 0f
        var waveDx = 0f
        if (areaLeft != null) {
            // Media cover is an icon: keep it in the right-side 8dp lane,
            // with equal top/bottom margins through vertical centering.
            alignViewRight(areaLeft, capsule, marginPx, artRel.coerceAtMost(0f))
            centerViewVertically(areaLeft, capsule, artDy)
            artDx = areaLeft.translationX
            if (artDx != lastArtOffX || artDy != lastArtOffY) {
                IslandLog.i("art offset X=$artDx Y=$artDy")
                lastArtOffX = artDx
                lastArtOffY = artDy
            }
        }
        shiftAppIcon(obj, context)
        applyAppContentOffset(obj, context)
        if (areaRight != null) {
            // Equalizer / media info stays in the middle.
            centerViewHorizontally(areaRight, capsule, waveRel)
            waveDx = areaRight.translationX
            if (areaRight.translationY != waveDy) areaRight.translationY = waveDy
            if (waveDx != lastWaveOffX || waveDy != lastWaveOffY) {
                IslandLog.i("wave offset X=$waveDx Y=$waveDy")
                lastWaveOffX = waveDx
                lastWaveOffY = waveDy
            }
        }
        for (name in arrayOf("island_container_module_text", "island_container_module_right_text")) {
            val id = Reflect.id(context, name)
            if (id == 0) continue
            val content = obj.findViewById<View>(id) ?: continue
            centerViewHorizontally(content, capsule)
        }
        applyFakeArtWave(obj, context, artDx, artDy, waveDx, waveDy)
    }

    /**
     * The transition view shows a fake copy of the big island before the real
     * one takes over. Keep its media items on the same custom offsets as the
     * real big island, otherwise they visibly shift when the views swap.
     */
    /**
     * Move only the functional-island time/countdown text, keeping the
     * functional icon at its own separate offset.
     */
    private fun applyDigitTimeOffset(obj: Any?, context: Context) {
        if (obj !is View) return
        val fixedDigitId = Reflect.id(context, "island_digit")
        if (fixedDigitId != 0) {
            val fixedDigit = obj.findViewById<View>(fixedDigitId)
            if (fixedDigit is TextView) {
                val currentSp = fixedDigit.textSize / fixedDigit.resources.displayMetrics.scaledDensity
                if (fixedDigit.autoSizeTextType == TextView.AUTO_SIZE_TEXT_TYPE_NONE) {
                    fixedDigit.setAutoSizeTextTypeUniformWithConfiguration(
                        maxOf(6f, currentSp * 0.65f).toInt(),
                        currentSp.toInt(),
                        1,
                        TypedValue.COMPLEX_UNIT_SP,
                    )
                }
            }
        }
        val active = Cfg.stateActive(Cfg.S_DIGIT_ICON, context) &&
            !isChargingIsland(obj, context)
        if (isSmsIsland(obj)) {
            applySmsContent(obj, context, Cfg.stateActive(Cfg.S_SMS, context))
            return
        }
        val callIsland = isCallIsland(obj)
        val dx = if (active) {
            (if (callIsland) Cfg.digitCallTimeDx() else Cfg.digitTimeDx()).toFloat()
        } else {
            0f
        }
        val dy = if (active) {
            (if (callIsland) Cfg.digitCallTimeDy() else Cfg.digitTimeDy()).toFloat()
        } else {
            0f
        }
        // Move the faded text layout rather than the TextViews themselves.
        // The layout carries the edge fade; translating only its child can
        // leave the fade/shade behind and produce a black patch.
        var movedTimeLayout = false
        for (name in arrayOf("fixed_width_fade_layout", "island_container_module_same_width_digit")) {
            val id = Reflect.id(context, name)
            if (id == 0) continue
            val textLayout = obj.findViewById<View>(id) ?: continue
            movedTimeLayout = true
            if (textLayout is ViewGroup) {
                if (textLayout.clipChildren) textLayout.clipChildren = false
                if (textLayout.clipToPadding) textLayout.clipToPadding = false
            }
            // FadeLinearLayout's saveLayer is bounded by its current width and
            // masks the child. When the sub island narrows this layout, the
            // layer clips the leading digit even if clipChildren is false.
            Reflect.call(textLayout, "setShowEdgeFade", false)
            val capsule = Reflect.call(obj, "getBigIslandView") as? View ?: obj
            var parent = textLayout.parent
            var depth = 0
            while (parent is ViewGroup && depth < 8 &&
                parent !== capsule
            ) {
                if (parent.clipChildren) parent.clipChildren = false
                if (parent.clipToPadding) parent.clipToPadding = false
                parent = parent.parent
                depth++
            }
            centerViewHorizontally(textLayout, capsule, dx)
            if (textLayout.translationY != dy) textLayout.translationY = dy
            digitTimeApplied[textLayout] = true
        }
    }

    /**
     * Verification-code SMS islands render the prompt (image + "验证码") in a
     * fixed-width text module and the numeric code in the right text module.
     * Keep that native layout; offer independent offsets for the two parts.
     */
    private fun applySmsContent(obj: View, context: Context, active: Boolean) {
        val capsule = Reflect.call(obj, "getBigIslandView") as? View ?: obj
        // Verification-code focus templates use two independent modules with
        // duplicated ids: image+prompt lives in areaLeft, the numeric code in
        // areaRight. A global findViewById() would always hit the left prompt.
        val areaLeft = Reflect.call(obj, "getBigIslandAreaLeft") as? View
        val areaRight = Reflect.call(obj, "getBigIslandAreaRight") as? View
        fun findIn(root: View?, name: String): View? {
            val id = Reflect.id(context, name)
            return if (id == 0 || root == null) null else root.findViewById(id)
        }
        fun find(name: String): View? = findIn(obj, name)
        val numberViews = listOfNotNull(
            findIn(areaRight, "island_title") ?: find("island_title"),
            findIn(areaRight, "island_container_module_same_width_digit"),
        ).distinct()
        val promptViews = listOfNotNull(
            findIn(areaLeft, "island_title"),
            findIn(areaLeft, "island_content"),
            findIn(areaLeft, "island_front_title"),
            findIn(areaLeft, "fixed_width_text"),
            findIn(areaLeft, "unit_text"),
        ).distinct().toMutableList()
        if (promptViews.isEmpty()) {
            findIn(areaLeft, "fixed_width_fade_layout")?.let { promptViews += it }
        }
        val textViews = promptViews.toMutableList()
        val fadeLayout = findIn(areaLeft, "fixed_width_fade_layout")
            ?: find("fixed_width_fade_layout")
        val numberFade = findIn(areaRight, "island_text_fade_Layout")
            ?: find("island_text_fade_Layout")
        // The prompt text sits in a fade layout whose layer is sized to the
        // original text. The number sits in its own fade layout. Make both
        // layers large enough so offsets do not clip the first digits/glyphs;
        // moving the child (not the parent) also keeps the island width/anchor
        // untouched.
        for (layout in listOfNotNull(fadeLayout, numberFade)) {
            if (layout is ViewGroup) {
                if (layout.clipChildren) layout.clipChildren = false
                if (layout.clipToPadding) layout.clipToPadding = false
            }
            try {
                Reflect.call(layout, "setShowEdgeFade", false)
            } catch (_: Throwable) {
                // Not every text holder uses FadeLinearLayout.
            }
        }
        val numberDx = if (active) Cfg.smsContentDx().toFloat() else 0f
        val numberDy = if (active) Cfg.smsContentDy().toFloat() else 0f
        val textDx = if (active) Cfg.smsTextDx().toFloat() else 0f
        val textDy = if (active) Cfg.smsTextDy().toFloat() else 0f
        for (view in numberViews) {
            var parent = view.parent
            var depth = 0
            while (parent is ViewGroup && depth < 8 && parent !== capsule) {
                if (parent.clipChildren) parent.clipChildren = false
                if (parent.clipToPadding) parent.clipToPadding = false
                parent = parent.parent
                depth++
            }
            if (view.translationX != numberDx) view.translationX = numberDx
            if (view.translationY != numberDy) view.translationY = numberDy
            digitTimeApplied[view] = true
        }
        for (view in textViews) {
            var parent = view.parent
            var depth = 0
            while (parent is ViewGroup && depth < 8 && parent !== capsule) {
                if (parent.clipChildren) parent.clipChildren = false
                if (parent.clipToPadding) parent.clipToPadding = false
                parent = parent.parent
                depth++
            }
            if (view.translationX != textDx) view.translationX = textDx
            if (view.translationY != textDy) view.translationY = textDy
            digitTimeApplied[view] = true
        }
    }

    private fun applyFakeArtWave(
        obj: Any?,
        context: Context,
        artDx: Float,
        artDy: Float,
        waveDx: Float,
        waveDy: Float,
    ) {
        try {
            if (obj !is View) return
            val fakeView = Reflect.call(obj, "getFakeView") as? ViewGroup ?: return
            val left = fakeView.findViewById<View>(Reflect.id(context, "fake_area_left"))
            val right = fakeView.findViewById<View>(Reflect.id(context, "fake_area_right"))
            if (left != null) {
                if (left.translationX != artDx) left.translationX = artDx
                if (left.translationY != artDy) left.translationY = artDy
            }
            if (right != null) {
                if (right.translationX != waveDx) right.translationX = waveDx
                if (right.translationY != waveDy) right.translationY = waveDy
            }
        } catch (_: Throwable) {
        }
    }

    private fun resetArtWave(obj: Any?) {
        val areaLeft = Reflect.call(obj, "getBigIslandAreaLeft")
        if (areaLeft is View) {
            if (areaLeft.translationX != 0f) areaLeft.translationX = 0f
            if (areaLeft.translationY != 0f) areaLeft.translationY = 0f
        }
        val areaRight = Reflect.call(obj, "getBigIslandAreaRight")
        if (areaRight is View) {
            if (areaRight.translationX != 0f) areaRight.translationX = 0f
            if (areaRight.translationY != 0f) areaRight.translationY = 0f
        }
    }

    private fun isDigitTextIsland(obj: Any?): Boolean {
        if (obj !is View) return false
        if (digitIsland[obj] != null) return true
        if (isSmsIsland(obj)) {
            digitIsland[obj] = true
            return true
        }
        return try {
            val context = obj.context
            // Look the IDs up by name: their numeric values differ between the
            // 17.x (HyperOS 3) and 18.x (HyperOS 4) plugins. Hardcoded IDs from
            // one plugin version can match an unrelated view on another.
            val found = findById(obj, context, "island_chronometer") ||
                findById(obj, context, "island_container_module_same_width_digit") ||
                findById(obj, context, "island_container_module_fix_width_digit") ||
                findById(obj, context, "island_container_module_fixed_width_digit")
            if (found) digitIsland[obj] = true
            found
        } catch (_: Throwable) {
            false
        }
    }

    private fun findById(view: View, context: Context?, name: String): Boolean {
        val id = Reflect.id(context, name)
        return id != 0 && view.findViewById<View>(id) != null
    }

    private fun isMediaIsland(obj: Any?): Boolean {
        if (obj !is View) return true
        if (isDigitTextIsland(obj)) return false
        return try {
            val template = Reflect.call(obj, "getTemplate")
            val area = if (template != null) Reflect.call(template, "getBigIslandArea") else null
            if (area == null) {
                true
            } else {
                val hasText = Reflect.call(area, "getTextInfo") != null ||
                    Reflect.call(area, "getFixedWidthDigitInfo") != null ||
                    Reflect.call(area, "getSameWidthDigitInfo") != null ||
                    Reflect.call(area, "getProgressTextInfo") != null
                if (hasText) {
                    false
                } else {
                    val left = Reflect.call(area, "getImageTextInfoLeft")
                    val right = Reflect.call(area, "getImageTextInfoRight")
                    if (left == null && right == null) {
                        true
                    } else {
                        val leftHasText = left != null && Reflect.call(left, "getTextInfo") != null
                        val rightHasText = right != null && Reflect.call(right, "getTextInfo") != null
                        !(leftHasText || rightHasText)
                    }
                }
            }
        } catch (_: Throwable) {
            true
        }
    }

    private fun bigIslandLeftHasText(obj: Any?): Boolean {
        return try {
            val template = Reflect.call(obj, "getTemplate")
            val area = if (template != null) Reflect.call(template, "getBigIslandArea") else null
            if (area == null) {
                true
            } else {
                val left = Reflect.call(area, "getImageTextInfoLeft")
                left != null && Reflect.call(left, "getTextInfo") != null
            }
        } catch (_: Throwable) {
            true
        }
    }

    private fun layoutLeftRelativeTo(view: View, ancestor: View): Float? {
        var total = 0f
        var current: View? = view
        var depth = 0
        while (current != null && current !== ancestor && depth < 32) {
            total += current.left
            current = current.parent as? View
            depth++
        }
        return if (current === ancestor) total else null
    }

    private fun parentTranslationX(view: View, ancestor: View): Float {
        var total = 0f
        var current = view.parent as? View
        var depth = 0
        while (current != null && current !== ancestor && depth < 32) {
            total += current.translationX
            current = current.parent as? View
            depth++
        }
        return total
    }

    private fun layoutTopRelativeTo(view: View, ancestor: View): Float? {
        var total = 0f
        var current: View? = view
        var depth = 0
        while (current != null && current !== ancestor && depth < 32) {
            total += current.top
            current = current.parent as? View
            depth++
        }
        return if (current === ancestor) total else null
    }

    private fun parentTranslationY(view: View, ancestor: View): Float {
        var total = 0f
        var current = view.parent as? View
        var depth = 0
        while (current != null && current !== ancestor && depth < 32) {
            total += current.translationY
            current = current.parent as? View
            depth++
        }
        return total
    }

    private fun alignViewRight(view: View, capsule: View, marginPx: Float, extraX: Float = 0f) {
        if (capsule.width <= 0 || view.width <= 0) return
        val layoutLeft = layoutLeftRelativeTo(view, capsule) ?: return
        val parentTx = parentTranslationX(view, capsule)
        val targetLeft = capsule.width - marginPx - view.width
        val translation = targetLeft - layoutLeft - parentTx + extraX
        if (view.translationX != translation) view.translationX = translation
    }

    private fun centerViewHorizontally(view: View, capsule: View, extraX: Float = 0f) {
        if (capsule.width <= 0 || view.width <= 0) return
        val layoutLeft = layoutLeftRelativeTo(view, capsule) ?: return
        val parentTx = parentTranslationX(view, capsule)
        val targetLeft = (capsule.width - view.width) / 2f
        val translation = targetLeft - layoutLeft - parentTx + extraX
        if (view.translationX != translation) view.translationX = translation
    }

    private fun centerViewVertically(view: View, capsule: View, extraY: Float = 0f) {
        if (capsule.height <= 0 || view.height <= 0) return
        val layoutTop = layoutTopRelativeTo(view, capsule) ?: return
        val parentTy = parentTranslationY(view, capsule)
        val targetTop = (capsule.height - view.height) / 2f
        val translation = targetTop - layoutTop - parentTy + extraY
        if (view.translationY != translation) view.translationY = translation
    }

    private fun shiftAppIcon(obj: Any?, context: Context) {
        if (obj !is View) return
        try {
            if (isMediaIsland(obj) || isChargingIsland(obj, context)) return
            var icon: View? = null
            val names = arrayOf(
                "island_app_icon",
                "island_icon",
                "island_fix_icon",
                "island_container_module_icon",
            )
            for (name in names) {
                val id = Reflect.id(context, name)
                if (id != 0) {
                    val candidate = obj.findViewById<View>(id)
                    if (candidate != null && candidate.visibility == View.VISIBLE && candidate.width > 0) {
                        icon = candidate
                        break
                    }
                }
            }
            if (icon == null) return
            val capsule = Reflect.call(obj, "getBigIslandView") as? View ?: obj
            val marginPx = Reflect.dp(context, 8).toFloat() - 1f
            alignViewRight(icon, capsule, marginPx)
            IslandLog.i("icon fixed right=8dp-1px id=${icon.id} pic=${leftPicName(obj)}")
        } catch (error: Throwable) {
            IslandLog.e("shiftAppIcon", error)
        }
    }

    private fun applyAppContentOffset(obj: Any?, context: Context) {
        if (obj !is View) return
        try {
            val castIsland = isFunctionalIsland(obj)
            val picName = leftPicName(obj)
            val appIsland = !castIsland &&
                !isDigitTextIsland(obj) &&
                (picName == null ||
                    (!picName.contains("album") &&
                        !picName.contains("media") &&
                        !picName.contains("cover"))) &&
                hasAppIcon(obj, context)
            if (!appIsland) return
            val active = Cfg.stateActive(Cfg.S_APP_ICON, context)
            val extraX = if (active) Cfg.appContentDx().toFloat() else 0f
            val extraY = if (active) Cfg.appContentDy().toFloat() else 0f
            val capsule = Reflect.call(obj, "getBigIslandView") as? View ?: obj
            for (name in arrayOf("island_container_module_text", "island_container_module_right_text")) {
                val id = Reflect.id(context, name)
                if (id == 0) continue
                val content = obj.findViewById<View>(id) ?: continue
                var parent = content.parent
                var depth = 0
                while (parent is ViewGroup && depth < 8 &&
                    (capsule === obj || parent !== capsule)
                ) {
                    if (parent.clipChildren) parent.clipChildren = false
                    if (parent.clipToPadding) parent.clipToPadding = false
                    parent = parent.parent
                    depth++
                }
                centerViewHorizontally(content, capsule, extraX)
                if (content.translationY != extraY) content.translationY = extraY
            }
        } catch (error: Throwable) {
            IslandLog.e("applyAppContentOffset", error)
        }
    }

    private fun leftPicName(obj: Any?): String? {
        return try {
            val template = Reflect.call(obj, "getTemplate") ?: return null
            val area = Reflect.call(template, "getBigIslandArea") ?: return null
            val left = Reflect.call(area, "getImageTextInfoLeft") ?: return null
            val picInfo = Reflect.call(left, "getPicInfo") ?: return null
            val pic = Reflect.call(picInfo, "getPic")
            pic as? String
        } catch (_: Throwable) {
            null
        }
    }

    private fun applySubIcon(obj: Any?, context: Context?, hasSmallIsland: Boolean) {
        if (obj !is ViewGroup) return
        val active = hasSmallIsland && Cfg.stateActive(Cfg.S_SUB_ICON, context)
        val previous = subIconApplied[obj]
        if (active || previous == true) {
            val dx = if (active) Cfg.subIconDx().toFloat() else 0f
            val dy = if (active) Cfg.subIconDy().toFloat() else 0f
            for (index in 0 until obj.childCount) {
                val child = obj.getChildAt(index) ?: continue
                if (child.translationX != dx) child.translationX = dx
                if (child.translationY != dy) child.translationY = dy
            }
            subIconApplied[obj] = active
        }
    }

    // ---------------------------------------------------------------------
    // Animation / fake-view handling
    // ---------------------------------------------------------------------

    private fun markAnimating() {
        animatingUntil = System.currentTimeMillis() + ANIM_WINDOW_MS
    }

    private fun clearAnimating() {
        animatingUntil = 0L
    }

    private fun isIslandAnimating(): Boolean = System.currentTimeMillis() < animatingUntil

    private fun markAppLanding() {
        appLandingUntil = System.currentTimeMillis() + 900L
    }

    private fun isAppLanding(): Boolean = System.currentTimeMillis() < appLandingUntil

    private fun beginFakeEmptyCapsule() {
        fakeEmptyUntil = System.currentTimeMillis() + FAKE_EMPTY_WINDOW_MS
    }

    private fun isFakeEmptyCapsule(): Boolean = System.currentTimeMillis() < fakeEmptyUntil

    private fun forceRealIslandLater(obj: Any, attempt: Int = 0) {
        main.postDelayed({
            if (isIslandAnimating() && attempt < 8) {
                // onIslandExitTransition marks a 600 ms animation window, so a
                // single 520 ms callback would always be skipped and could
                // leave the fake capsule on screen with its content hidden.
                forceRealIslandLater(obj, attempt + 1)
            } else {
                forceRealIsland(obj)
            }
        }, if (attempt == 0) 650L else 150L)
    }

    private fun fakeFromDelegate(delegate: Any?): Any? {
        val view = Reflect.get(delegate, "view") ?: return null
        return Reflect.call(view, "getFakeView")
    }

    private fun setFakeContentVisible(delegate: Any?, visible: Boolean) {
        try {
            val fakeView = fakeFromDelegate(delegate)
            if (fakeView is ViewGroup) {
                val context = fakeView.context
                val ids = intArrayOf(
                    Reflect.id(context, "fake_big_container"),
                    Reflect.id(context, "fake_area_left"),
                    Reflect.id(context, "fake_area_right"),
                )
                var handled = false
                for (id in ids) {
                    if (id == 0) continue
                    val child = fakeView.findViewById<View>(id) ?: continue
                    val target = if (visible) View.VISIBLE else View.INVISIBLE
                    if (child.visibility != target) child.visibility = target
                    handled = true
                }
                if (!handled) {
                    for (index in 0 until fakeView.childCount) {
                        val child = fakeView.getChildAt(index) ?: continue
                        val simpleName = child.javaClass.simpleName
                        if (simpleName.contains("Background") ||
                            simpleName.contains("Mask") ||
                            simpleName.contains("Outline")
                        ) {
                            continue
                        }
                        val target = if (visible) View.VISIBLE else View.INVISIBLE
                        if (child.visibility != target) child.visibility = target
                    }
                }
                if (visible) fakeEmptyUntil = 0L
            }
        } catch (error: Throwable) {
            IslandLog.e("setFakeContentVisible", error)
        }
    }

    private fun setFakeAreasVisible(delegate: Any?, visible: Boolean) {
        try {
            val fakeView = fakeFromDelegate(delegate) as? ViewGroup ?: return
            val context = fakeView.context ?: return
            val target = if (visible) View.VISIBLE else View.INVISIBLE
            for (name in arrayOf("fake_area_left", "fake_area_right")) {
                val id = Reflect.id(context, name)
                if (id == 0) continue
                val child = fakeView.findViewById<View>(id) ?: continue
                if (child.visibility != target) child.visibility = target
            }
        } catch (_: Throwable) {
        }
    }

    private fun followFakeSlide(delegate: Any?) {
        if (!isIslandAnimating() || delegate == null) return
        try {
            val fakeView = fakeFromDelegate(delegate)
            val view = Reflect.get(delegate, "view")
            if (fakeView is View && view != null) {
                val fakeBig = Reflect.call(fakeView, "getFakeBigIsland")
                val big = Reflect.call(view, "getBigIslandView")
                if (fakeBig is View && big is View) {
                    val translationY = fakeBig.translationY
                    if (big.translationY != translationY) big.translationY = translationY
                    if (!loggedSlide) {
                        loggedSlide = true
                        IslandLog.i("follow fake slide y=$translationY")
                    }
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun onIslandExitTransition(delegate: Any?, source: String) {
        // Let the system's own fake -> big transition finish. Hiding the fake
        // content and forcing the real big view here made streaming apps
        // appear as an empty black capsule until the user tapped it.
        markAnimating()
        lastFakeDelegate = WeakReference<Any?>(delegate)
        logFakeTransition(delegate, source)
        scheduleBigTranslationReset(delegate)
        val view = Reflect.get(delegate, "view")
        if (view != null && isMediaIsland(view) && bigIslandContentReady(view)) {
            // Keep the app-close animation visible, but hide the fake island
            // preview. Prepare the real content now so it appears with the
            // capsule at the system completion point.
            resetBigIslandContentTransform(delegate)
            applyRealMediaOffsets(view)
            setFakeContentVisible(delegate, false)
            IslandLog.i("hide fake island preview during exit animation")
        }
    }

    private fun bigIslandContentReady(view: Any?): Boolean {
        return try {
            val left = Reflect.call(view, "getBigIslandAreaLeft") as? ViewGroup
            val right = Reflect.call(view, "getBigIslandAreaRight") as? ViewGroup
            left != null && right != null && left.childCount > 0 && right.childCount > 0
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * The real big island follows the fake app surface during a transition.
     * Its translation must be cleared afterwards, otherwise the content can
     * sit below the black capsule and only a sliver remains visible.
     */
    private fun scheduleBigTranslationReset(delegate: Any?) {
        main.postDelayed({
            if (isIslandAnimating()) return@postDelayed
            try {
                val view = Reflect.get(delegate, "view") ?: return@postDelayed
                val big = Reflect.call(view, "getBigIslandView") as? View ?: return@postDelayed
                if (big.translationY != 0f) {
                    big.translationY = 0f
                    IslandLog.i("reset big slide translation")
                }
            } catch (_: Throwable) {
            }
        }, 650L)
    }

    private fun markForceArea() {
        forceAreaUntil = System.currentTimeMillis() + 800
        IslandLog.i("force island area absolute 800ms")
    }

    private fun forceRealIsland(delegate: Any?) {
        try {
            val view = Reflect.get(delegate, "view")
            val context = Reflect.contextOf(view)
            if (view is View && context != null && Cfg.stateActive(Cfg.S_BIG, context)) {
                var changed = false
                if (view.visibility != View.VISIBLE) {
                    Reflect.call(delegate, "setViewVisible", view, View.VISIBLE)
                    changed = true
                }
                val big = Reflect.call(view, "getBigIslandView")
                if (big is View && big.visibility != View.VISIBLE) {
                    big.visibility = View.VISIBLE
                    changed = true
                }
                val fake = Reflect.call(view, "getFakeView")
                if (fake is View && fake.visibility != View.INVISIBLE) {
                    fake.visibility = View.INVISIBLE
                }
                if (changed) IslandLog.i("force real island")
            }
        } catch (error: Throwable) {
            IslandLog.e("forceRealIsland", error)
        }
    }

    private fun logFakeTransition(delegate: Any?, source: String) {
        try {
            val view = Reflect.get(delegate, "view") ?: return
            val fakeView = Reflect.call(view, "getFakeView")
            val fakeBig = if (fakeView is View) Reflect.call(fakeView, "getFakeBigIsland") else null
            val fakeTx = (fakeView as? View)?.translationX
            val fakeTy = (fakeView as? View)?.translationY
            val fakeBigTx = (fakeBig as? View)?.translationX
            val fakeBigTy = (fakeBig as? View)?.translationY
            IslandLog.i(
                "transition $source bigX=${Reflect.getInt(view, "bigIslandX", -1)} " +
                    "bigW=${Reflect.getInt(view, "bigIslandViewWidth", -1)} " +
                    "fakeTx=$fakeTx fakeTy=$fakeTy fakeBigTx=$fakeBigTx fakeBigTy=$fakeBigTy",
            )
        } catch (error: Throwable) {
            IslandLog.e("logFakeTransition", error)
        }
    }

    private fun containerScheduleUpdate(delegate: Any?) {
        if (isIslandAnimating()) followFakeSlide(delegate)
        if (isFakeEmptyCapsule()) setFakeContentVisible(delegate, false)
        val view = Reflect.get(delegate, "view")
        if (view != null) applyArtWave(view)
    }

    private fun bigIslandScheduleUpdate(delegate: Any?) {
        if (!gatherScaleTargetApplied) {
            val scheduledView = Reflect.get(delegate, "view")
            val scheduledBig = if (scheduledView != null) {
                Reflect.call(scheduledView, "getBigIslandView") as? View
            } else {
                null
            }
            if (scheduledBig != null &&
                (scheduledBig.scaleX < 0.999f ||
                    scheduledBig.scaleY < 0.999f ||
                    scheduledBig.alpha < 0.999f)
            ) {
                resetBigIslandContentTransform(delegate)
            }
        }
        if (!isIslandAnimating()) {
            val settledView = Reflect.get(delegate, "view")
            val settledBig = if (settledView != null) {
                Reflect.call(settledView, "getBigIslandView") as? View
            } else {
                null
            }
            if (settledBig != null && settledBig.translationY != 0f) {
                settledBig.translationY = 0f
                IslandLog.i("clear stale big slide translation")
            }
        }
        if (isIslandAnimating()) followFakeSlide(delegate)
        if (isFakeEmptyCapsule()) setFakeContentVisible(delegate, false)
        val view = Reflect.get(delegate, "view")
        if (view != null) applyArtWaveOnTop(view)
    }

    private fun setAnimating(delegate: Any?, arg: Any?) {
        val animating = arg is Boolean && arg
        if (animating) {
            markAnimating()
            scheduleBigTranslationReset(delegate)
            return
        }
        clearAnimating()
        restoreGatherPivot()
        val finishedView = Reflect.get(delegate, "view")
        val finishedBig = if (finishedView != null) {
            Reflect.call(finishedView, "getBigIslandView") as? View
        } else {
            null
        }
        if (finishedBig != null && finishedBig.translationY != 0f) {
            finishedBig.translationY = 0f
        }
        if (gatherScaleTargetApplied) {
            gatherScaleTargetApplied = false
            main.postDelayed({
                if (!isIslandAnimating()) resetBigIslandContentTransform(delegate)
            }, 100L)
        }
        setFakeContentVisible(delegate, true)
        setFakeAreasVisible(delegate, true)
        val view = Reflect.get(delegate, "view")
        if (view != null) reapplyDelayed(view)
    }

    private fun reapplyDelayed(obj: Any?) {
        if (obj == null) return
        reapplyView = WeakReference<Any?>(obj)
        main.removeCallbacks(reapplyRunnable)
        main.post(reapplyRunnable)
        main.postDelayed(reapplyRunnable, 80L)
        main.postDelayed(reapplyRunnable, 200L)
        main.postDelayed(reapplyRunnable, 500L)
    }

    private fun reapplyArrangement(obj: Any?) {
        if (isIslandAnimating()) {
            main.postDelayed(reapplyRunnable, 680L)
            return
        }
        val context = Reflect.contextOf(obj) ?: return
        if (!Cfg.stateActive(Cfg.S_BIG, context)) return
        val reappliedBig = Reflect.call(obj, "getBigIslandView") as? View
        if (reappliedBig != null && reappliedBig.translationY != 0f) {
            reappliedBig.translationY = 0f
        }
        val bigX = Cfg.bigX()
        Reflect.setInt(obj, "bigIslandX", bigX)
        Reflect.setInt(obj, "bigIslandXHasSmallIsland", bigX)
        val bigY = Cfg.bigY().toFloat()
        Reflect.setFloat(obj, "cutoutY", bigY)
        if (Reflect.get(obj, "pendingCutoutY") != null) {
            Reflect.setFloat(obj, "pendingCutoutY", bigY)
        }
        applyArtWave(obj)
        applySmallWidth(obj)
        val expandedView = Reflect.call(obj, "getExpandedView")
        if (expandedView is View) {
            val dx = if (Cfg.stateActive(Cfg.S_EXP, context)) Cfg.expDx().toFloat() else 0f
            if (expandedView.translationX != dx) expandedView.translationX = dx
        }
        val smallView = Reflect.call(obj, "getSmallIslandView")
        if (smallView != null) {
            applySubIcon(
                smallView,
                context,
                Reflect.call(obj, "hasSmallIsland") as? Boolean ?: false,
            )
        }
    }

    private fun scheduleWindowRefresh(view: View) {
        main.post { refresh(view) }
        main.postDelayed({ refresh(view) }, 120L)
        main.postDelayed({ refresh(view) }, 350L)
    }

    private fun installConfigListener(view: View) {
        val previous = lastWindow.get()
        lastWindow = WeakReference(view)
        if (previous !== view) {
            IslandLog.i("config window captured")
            scheduleWindowRefresh(view)
        }
    }

    private fun refresh(view: View) {
        try {
            val contentViews = Reflect.get(view, "contentViewList")
            if (contentViews is List<*>) {
                for (item in contentViews) {
                    if (item == null) continue
                    val context = Reflect.contextOf(item) ?: continue
                    if (Cfg.stateActive(Cfg.S_BIG, context)) {
                        val target = targetLeft(context, item)
                        Reflect.call(item, "setBigIslandX", target)
                        Reflect.call(item, "setBigIslandXHasSmallIsland", target)
                        Reflect.call(item, "setCutoutY", Cfg.bigY().toFloat())
                    } else {
                        val screenWidth = Reflect.screenWidth(context)
                        var width = Reflect.callInt(item, "getCurrentBigIslandWidth", false)
                        if (width <= 0) width = Reflect.callInt(item, "getBigIslandViewWidth")
                        val x = (screenWidth - width) / 2
                        Reflect.call(item, "setBigIslandX", x)
                        Reflect.call(item, "setBigIslandXHasSmallIsland", x)
                    }
                    val expandedView = Reflect.call(item, "getExpandedView")
                    if (expandedView is View) {
                        val dx = if (Cfg.stateActive(Cfg.S_EXP, context)) Cfg.expDx().toFloat() else 0f
                        if (expandedView.translationX != dx) expandedView.translationX = dx
                    }
                    val smallView = Reflect.call(item, "getSmallIslandView")
                    if (smallView != null) {
                        applySubIcon(
                            smallView,
                            context,
                            Reflect.call(item, "hasSmallIsland") as? Boolean ?: false,
                        )
                    }
                    Reflect.call(item, "calculateBigIslandY")
                    Reflect.call(item, "updateBigIslandLayout")
                    if (item is View) {
                        item.requestLayout()
                        item.invalidate()
                    }
                }
                view.requestLayout()
                view.invalidate()
            }
        } catch (error: Throwable) {
            IslandLog.e("refresh", error)
        }
    }

    // ---------------------------------------------------------------------
    // Hook plumbing
    // ---------------------------------------------------------------------

    private fun numberResult(original: Any?, value: Any): Any {
        return when (original) {
            is Float -> (value as Number).toFloat()
            is Double -> (value as Number).toDouble()
            is Long -> (value as Number).toLong()
            is Short -> (value as Number).toShort()
            is Byte -> (value as Number).toByte()
            is Int -> (value as Number).toInt()
            else -> value
        }
    }

    private fun targets(cls: Class<*>, name: String, argc: Int): List<Method> =
        cls.declaredMethods.filter {
            it.name == name && it.parameterTypes.size == argc && !Modifier.isAbstract(it.modifiers)
        }

    private fun hookAfter(
        module: XposedModule,
        cls: Class<*>,
        name: String,
        argc: Int,
        tag: String,
        handler: (Chain, Any?) -> Any?,
    ): Int {
        var count = 0
        for (method in targets(cls, name, argc)) {
            try {
                method.isAccessible = true
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val result = chain.proceed()
                        handler(chain, result)
                    }
                count++
            } catch (error: Throwable) {
                IslandLog.e("hook $tag failed", error)
            }
        }
        logHook(cls, tag, count)
        return count
    }

    private fun hookBefore(
        module: XposedModule,
        cls: Class<*>,
        name: String,
        argc: Int,
        tag: String,
        handler: (Chain) -> Any?,
    ): Int {
        var count = 0
        for (method in targets(cls, name, argc)) {
            try {
                method.isAccessible = true
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain -> handler(chain) }
                count++
            } catch (error: Throwable) {
                IslandLog.e("hook $tag failed", error)
            }
        }
        logHook(cls, tag, count)
        return count
    }

    private fun logHook(cls: Class<*>, tag: String, count: Int) {
        if (count == 0) {
            IslandLog.i("hook ${cls.simpleName}#$tag -> 0 (method not found)")
        } else {
            IslandLog.i("hook ${cls.simpleName}#$tag -> $count")
        }
    }

    // ---------------------------------------------------------------------
    // Plugin class loader discovery
    // ---------------------------------------------------------------------

    private fun probeLoader(module: XposedModule, loader: ClassLoader, force: Boolean = false) {
        if (!force) {
            synchronized(probedLoaders) {
                if (loader in probedLoaders) return
                if (probedLoaders.size >= 256) return
                probedLoaders += loader
            }
        }
        installIfReady(module, loader)
    }

    private fun hookPluginFactory(module: XposedModule, loader: ClassLoader) {
        if (pluginFactoryHooked) return
        synchronized(this) {
            if (pluginFactoryHooked) return
            val factory = try {
                Class.forName(PLUGIN_FACTORY, false, loader)
            } catch (_: Throwable) {
                return
            }
            val methods = factory.declaredMethods.filter { it.name == "createPluginContext" }
            if (methods.isEmpty()) return
            var hooked = 0
            for (method in methods) {
                try {
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val result = chain.proceed()
                            try {
                                if (result is Context) {
                                    val contextLoader = result.classLoader
                                    if (result.packageName == PLUGIN_PACKAGE ||
                                        contextLoader != null && canLoadIsland(contextLoader)
                                    ) {
                                        installIfReady(module, contextLoader ?: loader)
                                    }
                                }
                            } catch (_: Throwable) {
                            }
                            result
                        }
                    hooked++
                } catch (error: Throwable) {
                    IslandLog.w("plugin factory hook failed", error)
                }
            }
            if (hooked > 0) {
                pluginFactoryHooked = true
                IslandLog.i("watching $PLUGIN_FACTORY.createPluginContext ($hooked)")
            }
        }
    }

    private fun canLoadIsland(loader: ClassLoader): Boolean = try {
        Class.forName(BASE, false, loader)
        true
    } catch (_: Throwable) {
        false
    }

    private fun hookClassLoaderConstructors(module: XposedModule, loader: ClassLoader) {
        if (constructorHooksInstalled) return
        synchronized(this) {
            if (constructorHooksInstalled) return
            constructorHooksInstalled = true
        }
        val classLoaderNames = arrayOf(
            "dalvik.system.BaseDexClassLoader",
            "dalvik.system.PathClassLoader",
            "dalvik.system.DexClassLoader",
            "dalvik.system.DelegateLastClassLoader",
        )
        for (name in classLoaderNames) {
            val clazz = try {
                Class.forName(name, false, loader)
            } catch (_: Throwable) {
                continue
            }
            for (constructor in clazz.declaredConstructors) {
                try {
                    module.hook(constructor)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val created = chain.thisObject as? ClassLoader
                                ?: return@intercept chain.proceed()
                            val depths = constructorDepth.get()
                                ?: IdentityHashMap<ClassLoader, Int>().also { constructorDepth.set(it) }
                            val depth = depths[created] ?: 0
                            depths[created] = depth + 1
                            var completed = false
                            try {
                                val result = chain.proceed()
                                completed = true
                                result
                            } finally {
                                if (depth == 0) depths.remove(created) else depths[created] = depth
                                if (depths.isEmpty()) constructorDepth.remove()
                                if (completed && depth == 0) {
                                    probeLoader(module, created)
                                }
                            }
                        }
                } catch (_: Throwable) {
                    // Some constructors are not hookable on every ART build.
                }
            }
        }
    }
}
