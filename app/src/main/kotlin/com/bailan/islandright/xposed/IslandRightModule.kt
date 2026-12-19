package com.bailan.islandright.xposed

import android.util.Log
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface

/**
 * LSPosed entry point. Its scope is declared statically in
 * META-INF/xposed/scope.list as com.android.systemui and
 * com.android.settings.
 */
class IslandRightModule : XposedModule() {

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        log(
            Log.INFO,
            TAG,
            "module loaded: framework=${frameworkName} ${frameworkVersion} process=${param.processName}",
        )
    }

    override fun onPackageLoaded(param: XposedModuleInterface.PackageLoadedParam) {
        when (param.packageName) {
            "com.android.systemui" -> {
                log(Log.INFO, TAG, "SystemUI loaded, searching for the HyperOS Super Island plugin")
                try {
                    IslandHooks.start(this, param.defaultClassLoader)
                } catch (error: Throwable) {
                    log(
                        Log.ERROR,
                        TAG,
                        "unable to start hooks: ${error.javaClass.simpleName}: ${error.message}",
                        error,
                    )
                }
            }
            "com.android.settings" -> {
                log(Log.INFO, TAG, "Settings loaded, adding the island settings entry")
                try {
                    SettingsHooks.start(this, param.defaultClassLoader)
                } catch (error: Throwable) {
                    log(
                        Log.ERROR,
                        TAG,
                        "unable to start Settings hooks: ${error.javaClass.simpleName}: ${error.message}",
                        error,
                    )
                }
            }
        }
    }

    private companion object {
        const val TAG = "IslandRight"
    }
}
