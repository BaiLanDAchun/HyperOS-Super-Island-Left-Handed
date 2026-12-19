package com.bailan.islandright.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.bailan.islandright.data.IslandRightContract

/** Controls the launcher alias without disabling MainActivity, so the
 *  Settings entry and LSPosed's module-settings shortcut keep working. */
object LauncherIcon {
    private const val TAG = "IslandRightLauncher"
    private const val ALIAS = "com.bailan.islandright.LauncherAlias"

    fun applySaved(context: Context, hidden: Boolean) {
        val app = context.applicationContext
        val component = ComponentName(app.packageName, ALIAS)
        val pm = app.packageManager
        try {
            val current = pm.getComponentEnabledSetting(component)
            when {
                hidden && current != PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> {
                    pm.setComponentEnabledSetting(
                        component,
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP,
                    )
                }
                !hidden && current == PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> {
                    pm.setComponentEnabledSetting(
                        component,
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                        PackageManager.DONT_KILL_APP,
                    )
                }
            }
        } catch (error: Throwable) {
            Log.w(TAG, "Unable to change launcher icon state: ${error.message}")
        }
    }

    fun applyFromPreferences(context: Context) {
        val pref = context.applicationContext
            .getSharedPreferences(IslandRightContract.LOCAL_PREFS, Context.MODE_PRIVATE)
        applySaved(
            context,
            pref.getBoolean(IslandRightContract.KEY_HIDE_LAUNCHER, false),
        )
    }

    fun setHidden(context: Context, hidden: Boolean): Boolean {
        val app = context.applicationContext
        val component = ComponentName(app.packageName, ALIAS)
        val pm = app.packageManager
        return try {
            val current = pm.getComponentEnabledSetting(component)
            if (hidden && current != PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                pm.setComponentEnabledSetting(
                    component,
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            } else if (!hidden && current == PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                pm.setComponentEnabledSetting(
                    component,
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
            true
        } catch (error: Throwable) {
            Log.w(TAG, "Unable to change launcher icon state: ${error.message}")
            false
        }
    }
}
