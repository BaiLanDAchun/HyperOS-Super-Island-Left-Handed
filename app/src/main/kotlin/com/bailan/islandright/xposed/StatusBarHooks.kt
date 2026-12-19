package com.bailan.islandright.xposed

import android.content.Context
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.View
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Keeps the status-bar clock / notification area to the right of the left
 * island. Ported from the reference module.
 */
object StatusBarHooks {
    private const val ANIM = "com.android.systemui.statusbar.phone.IslandStretchAnimation"
    private const val ICON = "com.android.systemui.statusbar.views.MiuiStatusIconContainer"
    private const val LISTENER = "com.android.systemui.statusbar.OnIslandStatusChangedListener"

    @Volatile
    private var bigShowing = false

    @Volatile
    private var installed = false

    private val initObjects: MutableSet<Any> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

    private val main = Handler(Looper.getMainLooper())
    private val configListenerRegistered = AtomicBoolean(false)
    private var lastAnim = WeakReference<Any>(null)

    @Volatile
    private var lastShift = -1f

    fun hook(module: XposedModule, loader: ClassLoader) {
        synchronized(this) {
            if (installed) return
            installed = true
        }
        try {
            hookClass(module, loader)
        } catch (error: Throwable) {
            IslandLog.e("statusbar hook", error)
        }
    }

    fun onConfigChanged() {
        val anim = lastAnim.get() ?: return
        main.post { applyShift(anim, false) }
    }

    private fun hookClass(module: XposedModule, loader: ClassLoader) {
        val animClass = Reflect.cls(ANIM, loader)
        if (animClass == null) {
            IslandLog.i("IslandStretchAnimation not found")
        } else {
            IslandLog.i("ANIM fields: ${Reflect.fieldNames(animClass)}")
            hookAfter(module, animClass, "initMiuiViewsOnViewCreated", 6) { chain, result ->
                val self = chain.thisObject
                if (self != null) install(self)
                result
            }
            hookAfter(module, animClass, "setTranslationX", 1) { chain, result ->
                val self = chain.thisObject
                if (self != null) {
                    runMain { applyShift(self, false) }
                }
                result
            }
            hookAfter(module, animClass, "onIslandStatusChanged", 3) { chain, result ->
                val args = chain.args
                runMain {
                    val self = chain.thisObject ?: return@runMain
                    val first = args.getOrNull(0) as? Boolean ?: false
                    if (!first) {
                        setBig(false, self)
                        animateContainers(self, 0f, 260L)
                        return@runMain
                    }
                    val second = args.getOrNull(1) as? Boolean ?: false
                    val third = args.getOrNull(2) as? Boolean ?: false
                    animateContainers(self, shift(self), if (second && third) 260L else 0L)
                }
                result
            }
        }

        val iconClass = Reflect.cls(ICON, loader)
        if (iconClass != null) {
            hookAfter(module, iconClass, "getIslandTranslationX", 0) { chain, result ->
                if (bigShowing) {
                    var width = 0
                    try {
                        val monitor = Reflect.get(chain.thisObject, "_islandMonitor")
                        if (monitor != null) width = Reflect.callInt(monitor, "getIslandWidth")
                    } catch (_: Throwable) {
                    }
                    if (width <= 0) width = 100
                    width
                } else {
                    result
                }
            }
        }
    }

    private fun install(obj: Any) {
        if (!initObjects.add(obj)) return
        try {
            val controller = Reflect.get(obj, "islandControllerImp")
            val listenerClass = Reflect.cls(LISTENER, obj.javaClass.classLoader)
            if (controller != null && listenerClass != null) {
                val proxy = Proxy.newProxyInstance(
                    listenerClass.classLoader,
                    arrayOf(listenerClass),
                ) { proxyInstance, method, args ->
                    handleListenerCall(proxyInstance, method, args, obj)
                }
                Reflect.call(controller, "addOnIslandStatusChangedListener", proxy)
                IslandLog.i("size listener registered")
            }
            lastAnim = WeakReference(obj)
            val leftContainer = Reflect.get(obj, "leftContainer") as? View
            if (leftContainer != null) {
                // Live config updates are pushed by IslandRightConfigStore.
                configListenerRegistered.set(true)
            }
        } catch (error: Throwable) {
            initObjects.remove(obj)
            IslandLog.e("install statusbar listener", error)
            main.post { applyShift(obj, false) }
        }
    }

    private fun handleListenerCall(
        proxyInstance: Any,
        method: Method,
        args: Array<Any?>?,
        obj: Any,
    ): Any? {
        return when (method.name) {
            "hashCode" -> System.identityHashCode(proxyInstance)
            "equals" -> proxyInstance === args?.getOrNull(0)
            "toString" -> "LeftIslandStatusListener"
            "onIslandSizeChanged" -> {
                val rect = (args?.getOrNull(0) as? Rect)?.let { Rect(it) }
                main.post { animateContainers(obj, shift(obj, rect), 220L) }
                defaultValue(method.returnType)
            }
            else -> defaultValue(method.returnType)
        }
    }

    private fun defaultValue(cls: Class<*>): Any? = when (cls) {
        Boolean::class.javaPrimitiveType -> false
        Int::class.javaPrimitiveType -> 0
        Long::class.javaPrimitiveType -> 0L
        Short::class.javaPrimitiveType -> 0.toShort()
        Byte::class.javaPrimitiveType -> 0.toByte()
        Char::class.javaPrimitiveType -> '\u0000'
        Float::class.javaPrimitiveType -> 0f
        Double::class.javaPrimitiveType -> 0.0
        else -> null
    }

    private fun applyShift(obj: Any, animate: Boolean) {
        val target = shift(obj, null)
        if (animate) animateContainers(obj, target, 220L) else setContainers(obj, target)
    }

    private fun setContainers(obj: Any, shift: Float) {
        val left = Reflect.get(obj, "leftContainer") as? View
        val notification = Reflect.get(obj, "notificationView") as? View
        if (left != null) left.translationX = shift
        if (notification != null) notification.translationX = shift
    }

    private fun animateContainers(obj: Any, shift: Float, duration: Long) {
        val left = Reflect.get(obj, "leftContainer") as? View
        val notification = Reflect.get(obj, "notificationView") as? View
        cancel(Reflect.get(obj, "leftFolme"))
        cancel(Reflect.get(obj, "notificationFolme"))
        if (duration <= 0) {
            left?.translationX = shift
            notification?.translationX = shift
            return
        }
        left?.animate()?.translationX(shift)?.setDuration(duration)?.start()
        notification?.animate()?.translationX(shift)?.setDuration(duration)?.start()
    }

    private fun cancel(state: Any?) {
        if (state != null) {
            val cancelled = Reflect.call(state, "state")
            if (cancelled != null) Reflect.call(cancelled, "cancel")
        }
    }

    private fun shift(obj: Any, rectIn: Rect? = null): Float {
        var rect = rectIn
        return try {
            val left = Reflect.get(obj, "leftContainer") as? View
            if (left == null || !left.isAttachedToWindow) {
                setBig(false, obj)
                return 0f
            }
            val context = left.context
            if (!Cfg.active(context)) {
                setBig(false, obj)
                return 0f
            }
            val controller = Reflect.get(obj, "islandControllerImp")
            val handler = Reflect.get(controller, "islandStateHandler")
            val showing = handler != null && Reflect.get(handler, "islandShowing") == true
            if (rect == null && handler != null) {
                val value = Reflect.get(handler, "islandRect")
                if (value is Rect) rect = Rect(value)
            }
            val screenWidth = Reflect.screenWidth(context)
            if (showing && rect != null && !rect.isEmpty && rect.right > 0) {
                if (rect.width() >= (screenWidth * 0.85f).toInt()) {
                    setBig(false, obj)
                    return 0f
                }
                val width = if (rect.left < 150) rect.right else rect.width() + 20
                val location = IntArray(2)
                left.getLocationOnScreen(location)
                var shift = (Reflect.dp(context, 4) + width) - (location[0] - left.translationX)
                if (shift < 0f) shift = 0f
                val big = width >= 470
                setBig(big, obj)
                if (kotlin.math.abs(shift - lastShift) > 0.5f) {
                    lastShift = shift
                    IslandLog.i(
                        "clock shift=$shift islandL=${rect.left} islandR=${rect.right}",
                    )
                }
                return shift
            }
            setBig(false, obj)
            0f
        } catch (error: Throwable) {
            IslandLog.e("shift", error)
            0f
        }
    }

    private fun setBig(show: Boolean, obj: Any) {
        if (bigShowing == show) return
        bigShowing = show
        IslandLog.i("bigShowing=$show")
        val left = Reflect.get(obj, "leftContainer") as? View ?: return
        left.rootView?.requestLayout()
    }

    private fun runMain(block: () -> Unit) {
        if (Looper.myLooper() != Looper.getMainLooper()) main.post(block) else block()
    }

    private fun hookAfter(
        module: XposedModule,
        cls: Class<*>,
        name: String,
        argc: Int,
        handler: (io.github.libxposed.api.XposedInterface.Chain, Any?) -> Any?,
    ) {
        var count = 0
        for (method in cls.declaredMethods) {
            if (method.name != name || method.parameterTypes.size != argc ||
                Modifier.isAbstract(method.modifiers)
            ) {
                continue
            }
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
                IslandLog.e("hook ${cls.simpleName}#$name failed", error)
            }
        }
        IslandLog.i("hook ${cls.simpleName}#$name/$argc -> $count")
    }
}
