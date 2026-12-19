package com.bailan.islandright.xposed

import android.content.Context
import android.content.Intent
import android.os.Bundle
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Method
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Adds an entry to Settings -> Notifications & status bar that opens this
 * module's settings screen. The page is MIUI's
 * com.android.settings.NotificationStatusBarSettings fragment.
 */
object SettingsHooks {
    private const val TARGET = "com.android.settings.NotificationStatusBarSettings"
    private const val ENTRY_KEY = "island_right_entry"
    private const val ENTRY_TITLE = "灵动岛左置"
    private const val HOST_PACKAGE = "com.bailan.islandright"
    private const val HOST_ACTIVITY = "com.bailan.islandright.MainActivity"
    private val started = AtomicBoolean(false)

    fun start(module: XposedModule, loader: ClassLoader) {
        if (!started.compareAndSet(false, true)) return
        IslandLog.module = module
        try {
            val cls = Reflect.cls(TARGET, loader)
            if (cls == null) {
                IslandLog.w("Settings target $TARGET not found")
                return
            }
            val onCreate = findOnCreate(cls)
            if (onCreate == null) {
                IslandLog.w("Settings target onCreate(Bundle) not found")
                return
            }
            module.hook(onCreate)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val result = chain.proceed()
                    try {
                        addEntry(chain.thisObject, loader)
                    } catch (error: Throwable) {
                        IslandLog.e("adding Settings entry failed", error)
                    }
                    result
                }
            IslandLog.i("Settings entry hook installed")
        } catch (error: Throwable) {
            IslandLog.e("Settings hook setup failed", error)
        }
    }

    private fun findOnCreate(cls: Class<*>): Method? {
        var type: Class<*>? = cls
        while (type != null && type != Any::class.java) {
            try {
                return type.getDeclaredMethod("onCreate", Bundle::class.java).also {
                    it.isAccessible = true
                }
            } catch (_: NoSuchMethodException) {
                type = type.superclass
            }
        }
        return null
    }

    private fun addEntry(fragment: Any, loader: ClassLoader) {
        val context = Reflect.call(fragment, "getContext") as? Context ?: return
        val screen = Reflect.call(fragment, "getPreferenceScreen") ?: return
        if (Reflect.call(screen, "findPreference", ENTRY_KEY) != null) return

        val preference = createPreference(context, loader) ?: return
        Reflect.call(preference, "setTitle", ENTRY_TITLE)
        Reflect.call(preference, "setKey", ENTRY_KEY)
        configureClick(preference, context, loader)

        // The page has a "状态栏" category; use it so the entry lives with the
        // other status-bar options. Fall back to the root screen if a ROM's
        // page layout differs.
        val category = Reflect.call(screen, "findPreference", "settings_status_bar") ?: screen
        Reflect.call(category, "addPreference", preference)
        IslandLog.i("Settings notification/status-bar entry added")
    }

    private fun createPreference(context: Context, loader: ClassLoader): Any? {
        val type = Reflect.cls(
            "com.android.settingslib.miuisettings.preference.ValuePreference",
            loader,
        ) ?: Reflect.cls("androidx.preference.Preference", loader) ?: return null
        return try {
            type.getDeclaredConstructor(Context::class.java)
                .also { it.isAccessible = true }
                .newInstance(context)
        } catch (error: Throwable) {
            IslandLog.e("creating Settings preference failed", error)
            null
        }
    }

    private fun configureClick(preference: Any, context: Context, loader: ClassLoader) {
        val listenerType = Reflect.cls(
            "androidx.preference.Preference\$OnPreferenceClickListener",
            loader,
        ) ?: return
        val handler = object : InvocationHandler {
            override fun invoke(proxy: Any?, method: Method, args: Array<out Any?>?): Any? {
                if (method.name == "onPreferenceClick") {
                    try {
                        val intent = Intent()
                            .setClassName(HOST_PACKAGE, HOST_ACTIVITY)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        context.startActivity(intent)
                    } catch (error: Throwable) {
                        IslandLog.e("opening island settings failed", error)
                    }
                    return true
                }
                return when (method.name) {
                    "toString" -> "IslandRightSettingsEntry"
                    "hashCode" -> System.identityHashCode(proxy)
                    "equals" -> proxy === args?.getOrNull(0)
                    else -> defaultValue(method.returnType)
                }
            }
        }
        val listener = Proxy.newProxyInstance(loader, arrayOf(listenerType), handler)
        Reflect.call(preference, "setOnPreferenceClickListener", listener)
        // MIUI's ValuePreference draws the usual right arrow when this flag is
        // set. Plain AndroidX Preference has no such method, hence the guard.
        try {
            Reflect.call(preference, "setShowRightArrow", true)
        } catch (_: Throwable) {
        }
    }

    private fun defaultValue(type: Class<*>): Any? = when (type) {
        Boolean::class.javaPrimitiveType -> false
        Int::class.javaPrimitiveType -> 0
        Long::class.javaPrimitiveType -> 0L
        Float::class.javaPrimitiveType -> 0f
        Double::class.javaPrimitiveType -> 0.0
        Short::class.javaPrimitiveType -> 0.toShort()
        Byte::class.javaPrimitiveType -> 0.toByte()
        Char::class.javaPrimitiveType -> '\u0000'
        else -> null
    }
}
