package com.bailan.islandright

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.mutableStateOf
import com.bailan.islandright.data.IslandRightContract
import com.bailan.islandright.data.IslandRightSettings
import com.bailan.islandright.util.LauncherIcon
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Mirrors the settings app's SharedPreferences into LSPosed RemotePreferences.
 * The hook process reads the same remote group and never touches app-private
 * storage directly.
 */
class IslandRightApp : Application(), XposedServiceHelper.OnServiceListener {
    private val prefs: SharedPreferences by lazy {
        getSharedPreferences(IslandRightContract.LOCAL_PREFS, Context.MODE_PRIVATE)
    }
    private val syncExecutor = Executors.newSingleThreadExecutor()
    private val syncScheduled = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var service: XposedService? = null

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key in SYNC_KEYS) scheduleSync()
    }

    override fun onCreate() {
        super.onCreate()
        LauncherIcon.applyFromPreferences(this)
        XposedServiceHelper.registerListener(this)
        prefs.registerOnSharedPreferenceChangeListener(prefListener)
    }

    override fun onServiceBind(service: XposedService) {
        this.service = service
        mainHandler.post { xposedConnected.value = true }
        scheduleSync()
    }

    override fun onServiceDied(service: XposedService) {
        if (this.service !== service) return
        this.service = null
        mainHandler.post { xposedConnected.value = false }
    }

    private fun scheduleSync() {
        if (service == null) return
        if (!syncScheduled.compareAndSet(false, true)) return
        syncExecutor.execute {
            syncScheduled.set(false)
            syncToRemote()
        }
    }

    private fun syncToRemote() {
        val currentService = service ?: return
        try {
            val values = prefs.all
            val states = IslandRightContract.STATE_KEYS.mapIndexed { index, key ->
                val default = IslandRightSettings.defaultState(index)
                key to com.bailan.islandright.data.IslandStateSettings(
                    key = key,
                    enabled = values[IslandRightContract.stateEnabledKey(key)] as? Boolean
                        ?: default.enabled,
                    dx = (values[IslandRightContract.stateDxKey(key)] as? Number)?.toInt()
                        ?: default.dx,
                    dy = (values[IslandRightContract.stateDyKey(key)] as? Number)?.toInt()
                        ?: default.dy,
                )
            }.toMap()
            val settings = IslandRightSettings(
                enabled = values[IslandRightContract.KEY_ENABLED] as? Boolean
                    ?: IslandRightContract.DEFAULT_ENABLED,
                anchorX = (values[IslandRightContract.KEY_ANCHOR_X] as? Number)?.toInt()
                    ?: IslandRightContract.DEFAULT_ANCHOR_X,
                anchorY = (values[IslandRightContract.KEY_ANCHOR_Y] as? Number)?.toInt()
                    ?: IslandRightContract.DEFAULT_ANCHOR_Y,
                bigWidth = (values[IslandRightContract.KEY_BIG_WIDTH] as? Number)?.toInt()
                    ?: IslandRightContract.DEFAULT_BIG_WIDTH,
                customRetractCenter = values[IslandRightContract.KEY_CUSTOM_RETRACT_CENTER] as? Boolean
                    ?: IslandRightContract.DEFAULT_CUSTOM_RETRACT_CENTER,
                retractCenterX = (values[IslandRightContract.KEY_RETRACT_CENTER_X] as? Number)?.toInt()
                    ?: IslandRightContract.DEFAULT_RETRACT_CENTER_X,
                retractCenterY = (values[IslandRightContract.KEY_RETRACT_CENTER_Y] as? Number)?.toInt()
                    ?: IslandRightContract.DEFAULT_RETRACT_CENTER_Y,
                states = states,
            ).normalized()

            val remote = currentService.getRemotePreferences(IslandRightContract.REMOTE_GROUP)
            val editor = remote.edit()
                ?: return
            editor.putBoolean(IslandRightContract.KEY_ENABLED, settings.enabled)
            editor.putInt(IslandRightContract.KEY_ANCHOR_X, settings.anchorX)
            editor.putInt(IslandRightContract.KEY_ANCHOR_Y, settings.anchorY)
            editor.putInt(IslandRightContract.KEY_BIG_WIDTH, settings.bigWidth)
            editor.putBoolean(IslandRightContract.KEY_CUSTOM_RETRACT_CENTER, settings.customRetractCenter)
            editor.putInt(IslandRightContract.KEY_RETRACT_CENTER_X, settings.retractCenterX)
            editor.putInt(IslandRightContract.KEY_RETRACT_CENTER_Y, settings.retractCenterY)
            editor.putBoolean(IslandRightContract.KEY_LOG, false)
            IslandRightContract.STATE_KEYS.forEachIndexed { index, key ->
                val state = settings.state(index)
                editor.putBoolean(IslandRightContract.stateEnabledKey(key), state.enabled)
                editor.putInt(IslandRightContract.stateDxKey(key), state.dx)
                editor.putInt(IslandRightContract.stateDyKey(key), state.dy)
            }
            if (!editor.commit()) {
                Log.w(TAG, "RemotePreferences commit returned false")
            }
        } catch (error: Throwable) {
            Log.w(TAG, "Unable to sync settings to LSPosed: ${error.message}")
        }
    }

    companion object {
        private const val TAG = "IslandRightApp"

        private val SYNC_KEYS: Set<String> = buildSet {
            add(IslandRightContract.KEY_ENABLED)
            add(IslandRightContract.KEY_ANCHOR_X)
            add(IslandRightContract.KEY_ANCHOR_Y)
            add(IslandRightContract.KEY_BIG_WIDTH)
            add(IslandRightContract.KEY_CUSTOM_RETRACT_CENTER)
            add(IslandRightContract.KEY_RETRACT_CENTER_X)
            add(IslandRightContract.KEY_RETRACT_CENTER_Y)
            add(IslandRightContract.KEY_LOG)
            addAll(IslandRightContract.STATE_KEYS.flatMap { key ->
                listOf(
                    IslandRightContract.stateEnabledKey(key),
                    IslandRightContract.stateDxKey(key),
                    IslandRightContract.stateDyKey(key),
                )
            })
        }

        /** Compose observes this to show whether the LSPosed service is reachable. */
        val xposedConnected = mutableStateOf(false)
    }
}
