package com.bailan.islandright.xposed

import android.os.SystemClock
import android.util.Log
import io.github.libxposed.api.XposedModule

/** Logger shared by the reflection helpers and the hooks. */
object IslandLog {
    private const val TAG = "IslandRight"

    @Volatile
    var module: XposedModule? = null

    @Volatile
    private var lastInfoMessage: String? = null

    @Volatile
    private var lastInfoAt: Long = 0L

    fun i(message: String) {
        val target = module ?: return
        val now = SystemClock.uptimeMillis()
        if (message == lastInfoMessage && now - lastInfoAt < 200L) return
        lastInfoMessage = message
        lastInfoAt = now
        target.log(Log.INFO, TAG, message)
    }

    fun w(message: String, error: Throwable? = null) {
        module?.log(
            Log.WARN,
            TAG,
            if (error == null) message else "$message: ${error.javaClass.simpleName}: ${error.message}",
        )
    }

    fun e(message: String, error: Throwable? = null) {
        module?.log(
            Log.ERROR,
            TAG,
            if (error == null) message else "$message: ${error.javaClass.simpleName}: ${error.message}",
            error,
        )
    }
}
