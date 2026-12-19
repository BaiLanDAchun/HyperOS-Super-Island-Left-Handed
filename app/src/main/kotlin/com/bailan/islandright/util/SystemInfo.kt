package com.bailan.islandright.util

import android.os.Build

object SystemInfo {
    val deviceName: String
        get() = listOf(Build.MANUFACTURER, Build.MODEL)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

    val hyperOsVersion: String
        get() = listOf(
            "ro.mi.os.version.name",
            "ro.mi.os.version.incremental",
            "ro.miui.ui.version.name",
        ).firstNotNullOfOrNull { key -> readProperty(key).takeIf { it.isNotBlank() } }.orEmpty()

    val systemSummary: String
        get() {
            val android = "Android ${Build.VERSION.RELEASE}"
            if (hyperOsVersion.isBlank()) return android
            return "HyperOS $hyperOsVersion · $android"
        }

    private fun readProperty(key: String): String = try {
        val clazz = Class.forName("android.os.SystemProperties")
        val method = clazz.getMethod("get", String::class.java)
        method.invoke(null, key) as? String ?: ""
    } catch (_: Throwable) {
        ""
    }
}
