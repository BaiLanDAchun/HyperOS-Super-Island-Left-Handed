package com.bailan.islandright.xposed

import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.bailan.islandright.data.IslandRightContract
import com.bailan.islandright.data.IslandRightSettings
import com.bailan.islandright.data.IslandStateSettings
import io.github.libxposed.api.XposedModule

/**
 * Reads the settings mirrored by the app into LSPosed RemotePreferences.
 *
 * RemotePreferences is read-only inside the hooked process. The listener keeps
 * the cached snapshot fresh and asks the hooks to re-apply it to the window
 * that is already on screen.
 */
object IslandRightConfigStore {
    @Volatile
    var settings: IslandRightSettings = IslandRightSettings()
        private set

    private var module: XposedModule? = null
    private var prefs: SharedPreferences? = null
    private var initialized = false

    private val mainHandler = Handler(Looper.getMainLooper())

    /**
     * The settings app writes the whole parameter group at once, so the
     * framework reports one callback per key. Coalesce the burst into a single
     * snapshot update and a single window refresh.
     */
    private val applyRunnable = Runnable {
        val updated = read(prefs)
        settings = updated
        Cfg.apply(updated)
        IslandLog.i(
            "config applied: on=${updated.enabled} " +
                "x=${updated.anchorX} y=${updated.anchorY}",
        )
        try {
            IslandHooks.onConfigChanged()
            StatusBarHooks.onConfigChanged()
        } catch (error: Throwable) {
            IslandLog.w("apply config to window", error)
        }
    }

    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        mainHandler.removeCallbacks(applyRunnable)
        mainHandler.postDelayed(applyRunnable, 80L)
    }

    @Synchronized
    fun init(module: XposedModule) {
        if (initialized) return
        initialized = true
        this.module = module
        IslandLog.module = module
        try {
            val remote = module.getRemotePreferences(IslandRightContract.REMOTE_GROUP)
            prefs = remote
            settings = read(remote)
            Cfg.apply(settings)
            remote.registerOnSharedPreferenceChangeListener(listener)
            IslandLog.i(
                "remote config loaded: on=${settings.enabled} " +
                    "x=${settings.anchorX} y=${settings.anchorY}",
            )
        } catch (error: Throwable) {
            // Embedded frameworks and a not-yet-created RemotePreferences store cannot
            // provide settings. Keep the built-in defaults so the module still works.
            IslandLog.w(
                "remote config unavailable, using defaults",
                error,
            )
        }
    }

    private fun read(prefs: SharedPreferences?): IslandRightSettings {
        val values = try {
            prefs?.all.orEmpty()
        } catch (_: Throwable) {
            emptyMap()
        }
        val states = IslandRightContract.STATE_KEYS.mapIndexed { index, key ->
            val default = IslandRightSettings.defaultState(index)
            key to IslandStateSettings(
                key = key,
                enabled = values[IslandRightContract.stateEnabledKey(key)].asBoolean(default.enabled),
                dx = values[IslandRightContract.stateDxKey(key)].asInt(default.dx),
                dy = values[IslandRightContract.stateDyKey(key)].asInt(default.dy),
                width = values[IslandRightContract.stateWidthKey(key)].asInt(0),
            )
        }.toMap()
        return IslandRightSettings(
            enabled = values[IslandRightContract.KEY_ENABLED].asBoolean(
                IslandRightContract.DEFAULT_ENABLED,
            ),
            anchorX = values[IslandRightContract.KEY_ANCHOR_X].asInt(
                IslandRightContract.DEFAULT_ANCHOR_X,
            ),
            anchorY = values[IslandRightContract.KEY_ANCHOR_Y].asInt(
                IslandRightContract.DEFAULT_ANCHOR_Y,
            ),
            bigWidth = values[IslandRightContract.KEY_BIG_WIDTH].asInt(
                IslandRightContract.DEFAULT_BIG_WIDTH,
            ),
            digitTimeDx = values[IslandRightContract.KEY_DIGIT_TIME_DX].asInt(0),
            digitTimeDy = values[IslandRightContract.KEY_DIGIT_TIME_DY].asInt(0),
            digitCallTimeDx = values[IslandRightContract.KEY_DIGIT_CALL_TIME_DX].asInt(0),
            digitCallTimeDy = values[IslandRightContract.KEY_DIGIT_CALL_TIME_DY].asInt(0),
            appContentDx = values[IslandRightContract.KEY_APP_CONTENT_DX].asInt(0),
            appContentDy = values[IslandRightContract.KEY_APP_CONTENT_DY].asInt(0),
            smsContentDx = values[IslandRightContract.KEY_SMS_CONTENT_DX].asInt(
                IslandRightContract.DEFAULT_SMS_CONTENT_DX,
            ),
            smsContentDy = values[IslandRightContract.KEY_SMS_CONTENT_DY].asInt(
                IslandRightContract.DEFAULT_SMS_CONTENT_DY,
            ),
            smsTextDx = if (values.containsKey(IslandRightContract.KEY_SMS_TEXT_DX)) {
                values[IslandRightContract.KEY_SMS_TEXT_DX].asInt(
                    IslandRightContract.DEFAULT_SMS_TEXT_DX,
                )
            } else if (values.containsKey(IslandRightContract.KEY_SMS_CONTENT_DX)) {
                values[IslandRightContract.KEY_SMS_CONTENT_DX].asInt(
                    IslandRightContract.DEFAULT_SMS_TEXT_DX,
                )
            } else {
                IslandRightContract.DEFAULT_SMS_TEXT_DX
            },
            smsTextDy = if (values.containsKey(IslandRightContract.KEY_SMS_TEXT_DY)) {
                values[IslandRightContract.KEY_SMS_TEXT_DY].asInt(
                    IslandRightContract.DEFAULT_SMS_TEXT_DY,
                )
            } else if (values.containsKey(IslandRightContract.KEY_SMS_CONTENT_DY)) {
                values[IslandRightContract.KEY_SMS_CONTENT_DY].asInt(
                    IslandRightContract.DEFAULT_SMS_TEXT_DY,
                )
            } else {
                IslandRightContract.DEFAULT_SMS_TEXT_DY
            },
            states = states,
        ).normalized()
    }

    private fun Any?.asBoolean(default: Boolean): Boolean = when (this) {
        is Boolean -> this
        is String -> when (trim().lowercase()) {
            "true", "1" -> true
            "false", "0" -> false
            else -> default
        }
        is Number -> toInt() != 0
        else -> default
    }

    private fun Any?.asInt(default: Int): Int = when (this) {
        is Number -> toInt()
        is String -> toIntOrNull() ?: default
        else -> default
    }
}
