package com.bailan.islandright.xposed

import android.util.Log
import io.github.libxposed.api.XposedModule

/** Logger shared by the reflection helpers and the hooks. */
object IslandLog {
    private const val TAG = "IslandRight"

    @Volatile
    var module: XposedModule? = null

    fun i(message: String) {
        module?.log(Log.INFO, TAG, message)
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
