package com.bailan.islandright.xposed

import android.content.Context
import android.view.View
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Reflection helpers for the private Super Island API. This is a small Kotlin
 * port of the helper used by the reference module; method lookups are cached
 * because the hooks run on every island layout pass.
 */
object Reflect {
    private val methodCache = ConcurrentHashMap<String, Method>()
    private val missingMethods = ConcurrentHashMap.newKeySet<String>()
    private val fieldCache = ConcurrentHashMap<String, Field>()
    private val idCache = ConcurrentHashMap<String, Int>()
    private val zeroArgCache = ConcurrentHashMap<String, Method>()
    private val zeroArgMissing = ConcurrentHashMap.newKeySet<String>()
    private val missingCallsLogged = ConcurrentHashMap.newKeySet<String>()

    fun cls(name: String, loader: ClassLoader?): Class<*>? = try {
        Class.forName(name, false, loader)
    } catch (_: Throwable) {
        null
    }

    fun id(context: Context?, name: String): Int {
        if (context == null || name.isEmpty()) return 0
        val packageName = try {
            context.packageName
        } catch (_: Throwable) {
            null
        }
        val cacheKey = "$packageName/$name"
        idCache[cacheKey]?.let { return it }
        var identifier = try {
            context.resources.getIdentifier(name, "id", packageName)
        } catch (_: Throwable) {
            0
        }
        if (identifier == 0) {
            identifier = try {
                context.resources.getIdentifier(name, "id", "miui.systemui.plugin")
            } catch (_: Throwable) {
                0
            }
        }
        idCache[cacheKey] = identifier
        return identifier
    }

    fun method(cls: Class<*>?, name: String, parameterCount: Int): Method? {
        var type = cls
        while (type != null && type != Any::class.java) {
            for (method in type.declaredMethods) {
                if (method.name == name && method.parameterTypes.size == parameterCount) {
                    try {
                        method.isAccessible = true
                    } catch (_: Throwable) {
                    }
                    return method
                }
            }
            type = type.superclass
        }
        return null
    }

    fun methodExact(cls: Class<*>?, name: String, vararg parameterTypes: Class<*>): Method? {
        var type = cls
        while (type != null && type != Any::class.java) {
            try {
                val method = type.getDeclaredMethod(name, *parameterTypes)
                method.isAccessible = true
                return method
            } catch (_: Throwable) {
                type = type.superclass
            }
        }
        return null
    }

    fun call(target: Any?, name: String, vararg args: Any?): Any? {
        if (target == null) return null
        val method = if (args.isEmpty()) {
            findZeroArg(target.javaClass, name)
        } else {
            find(target.javaClass, name, args)
        }
        if (method == null) {
            val missingKey = "${target.javaClass.name}#$name/${args.size}"
            if (missingCallsLogged.add(missingKey)) {
                IslandLog.i("no method ${target.javaClass.name}#$name/${args.size}")
            }
            return null
        }
        return try {
            method.invoke(target, *args)
        } catch (error: Throwable) {
            val cause = error.cause ?: error
            IslandLog.w("call $name", cause)
            null
        }
    }

    /**
     * Most SystemUI property getters take no arguments. Avoid building the
     * argument-type cache key on every call for that common case.
     */
    private fun findZeroArg(cls: Class<*>, name: String): Method? {
        val key = "${cls.name}#$name"
        zeroArgCache[key]?.let { return it }
        if (key in zeroArgMissing) return null
        val method = find(cls, name, emptyArray<Any?>())
        if (method != null) {
            zeroArgCache[key] = method
        } else {
            zeroArgMissing += key
        }
        return method
    }

    fun callInt(target: Any?, name: String, vararg args: Any?): Int =
        (call(target, name, *args) as? Number)?.toInt() ?: 0

    fun callFloat(target: Any?, name: String, vararg args: Any?): Float =
        (call(target, name, *args) as? Number)?.toFloat() ?: 0f

    fun callBool(target: Any?, name: String, vararg args: Any?): Boolean =
        call(target, name, *args) as? Boolean ?: false

    private fun find(cls: Class<*>, name: String, args: Array<out Any?>): Method? {
        val cacheKey = "${cls.name}#$name/${args.size}/${args.joinToString(",") { it?.javaClass?.name ?: "null" }}"
        methodCache[cacheKey]?.let { return it }
        if (cacheKey in missingMethods) return null
        var type: Class<*>? = cls
        var fallback: Method? = null
        while (type != null && type != Any::class.java) {
            val scanned = scan(type.declaredMethods, name, args)
            if (scanned != null) {
                scanned.isAccessible = true
                if (isExact(scanned, args)) {
                    methodCache[cacheKey] = scanned
                    return scanned
                }
                if (fallback == null) fallback = scanned
            }
            for (interfaceType in type.interfaces) {
                val scannedInterface = scanInterface(interfaceType, name, args)
                if (scannedInterface != null) {
                    scannedInterface.isAccessible = true
                    if (isExact(scannedInterface, args)) {
                        methodCache[cacheKey] = scannedInterface
                        return scannedInterface
                    }
                    if (fallback == null) fallback = scannedInterface
                }
            }
            type = type.superclass
        }
        if (fallback != null) {
            fallback.isAccessible = true
            methodCache[cacheKey] = fallback
            return fallback
        }
        missingMethods += cacheKey
        return null
    }

    private fun scanInterface(cls: Class<*>, name: String, args: Array<out Any?>): Method? {
        scan(cls.declaredMethods, name, args)?.let { return it }
        for (interfaceType in cls.interfaces) {
            scanInterface(interfaceType, name, args)?.let { return it }
        }
        return null
    }

    private fun scan(methods: Array<Method>, name: String, args: Array<out Any?>): Method? {
        for (method in methods) {
            if (method.name != name || method.parameterTypes.size != args.size) continue
            var matched = true
            for (index in method.parameterTypes.indices) {
                if (!match(method.parameterTypes[index], args[index])) {
                    matched = false
                    break
                }
            }
            if (matched) return method
        }
        return null
    }

    private fun match(type: Class<*>, value: Any?): Boolean {
        if (value == null) return !type.isPrimitive
        if (type.isPrimitive) {
            return when (type) {
                Boolean::class.javaPrimitiveType -> value is Boolean
                Int::class.javaPrimitiveType -> value is Int || value is Short || value is Byte
                Long::class.javaPrimitiveType -> value is Long || value is Int
                Float::class.javaPrimitiveType -> value is Float || value is Int
                Double::class.javaPrimitiveType -> value is Double || value is Float || value is Int
                else -> false
            }
        }
        return type.isInstance(value)
    }

    private fun isExact(method: Method, args: Array<out Any?>): Boolean {
        val parameterTypes = method.parameterTypes
        if (parameterTypes.size != args.size) return false
        for (index in parameterTypes.indices) {
            if (!exactType(parameterTypes[index], args[index])) return false
        }
        return true
    }

    private fun exactType(type: Class<*>, value: Any?): Boolean {
        if (value == null) return !type.isPrimitive
        if (!type.isPrimitive) return type == value.javaClass
        return when (type) {
            Boolean::class.javaPrimitiveType -> value is Boolean
            Int::class.javaPrimitiveType -> value is Int
            Long::class.javaPrimitiveType -> value is Long
            Float::class.javaPrimitiveType -> value is Float
            Double::class.javaPrimitiveType -> value is Double
            else -> false
        }
    }

    fun field(cls: Class<*>?, name: String): Field? {
        if (cls == null) return null
        val key = "${cls.name}#$name"
        fieldCache[key]?.let { return it }
        var type: Class<*>? = cls
        while (type != null && type != Any::class.java) {
            try {
                val field = type.getDeclaredField(name)
                field.isAccessible = true
                fieldCache[key] = field
                return field
            } catch (_: Throwable) {
                type = type.superclass
            }
        }
        return null
    }

    fun get(target: Any?, name: String): Any? {
        if (target == null) return null
        val field = field(target.javaClass, name) ?: return null
        return try {
            field.get(target)
        } catch (_: Throwable) {
            null
        }
    }

    fun getInt(target: Any?, name: String, default: Int): Int =
        (get(target, name) as? Number)?.toInt() ?: default

    fun getFloat(target: Any?, name: String, default: Float): Float =
        (get(target, name) as? Number)?.toFloat() ?: default

    fun setInt(target: Any?, name: String, value: Int) {
        if (target == null) return
        val field = field(target.javaClass, name) ?: return
        try {
            field.setInt(target, value)
        } catch (_: Throwable) {
        }
    }

    fun setFloat(target: Any?, name: String, value: Float) {
        if (target == null) return
        val field = field(target.javaClass, name) ?: return
        try {
            field.setFloat(target, value)
        } catch (_: Throwable) {
        }
    }

    fun contextOf(target: Any?): Context? {
        if (target is View) return target.context
        val value = call(target, "getContext")
        return value as? Context
    }

    fun screenWidth(context: Context?): Int {
        if (context == null) return 1080
        try {
            val cls = cls("miui.systemui.dynamicisland.DynamicIslandUtils", context.classLoader)
            if (cls != null) {
                val instance = cls.getField("INSTANCE").get(null)
                val value = call(instance, "getScreenWidthOld", context)
                if (value is Number) return value.toInt()
            }
        } catch (_: Throwable) {
        }
        return context.resources.displayMetrics.widthPixels
    }

    fun dp(context: Context?, value: Int): Int =
        if (context == null) value else (value * context.resources.displayMetrics.density).roundToInt()

    fun methodNames(cls: Class<*>?, filter: (Method) -> Boolean = { true }): String {
        if (cls == null) return "null"
        return cls.declaredMethods
            .filter { !Modifier.isAbstract(it.modifiers) && filter(it) }
            .joinToString(" ") { "${it.name}/${it.parameterTypes.size}" }
    }

    fun fieldNames(cls: Class<*>?): String {
        if (cls == null) return "null"
        return cls.declaredFields.joinToString(" ") { it.name }
    }
}
