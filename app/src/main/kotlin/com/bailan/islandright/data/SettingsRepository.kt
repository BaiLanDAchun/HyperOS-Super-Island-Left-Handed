package com.bailan.islandright.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.bailan.islandright.util.LauncherIcon

/** App-side settings state. Writes are also mirrored to LSPosed by IslandRightApp. */
class SettingsRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext
        .getSharedPreferences(IslandRightContract.LOCAL_PREFS, Context.MODE_PRIVATE)

    var settings: IslandRightSettings by mutableStateOf(read())
        private set

    /** Local-only preference; not part of the LSPosed config or JSON export. */
    var hideLauncher: Boolean by mutableStateOf(
        prefs.getBoolean(IslandRightContract.KEY_HIDE_LAUNCHER, false),
    )
        private set

    /** Bumped by reset/import so sliders can discard their local drafts. */
    var revision by mutableIntStateOf(0)
        private set

    fun setEnabled(enabled: Boolean) = update(settings.copy(enabled = enabled))

    fun setAnchorX(value: Int) = update(settings.copy(anchorX = value))

    fun setAnchorY(value: Int) = update(settings.copy(anchorY = value))

    fun setBigWidth(value: Int) = update(settings.copy(bigWidth = value))

    fun setCustomRetractCenter(enabled: Boolean) {
        val current = settings
        if (!enabled) {
            update(current.copy(customRetractCenter = false))
            return
        }
        // Seed from the current anchor the first time so enabling the switch
        // does not make the island jump to an unrelated point.
        update(
            current.copy(
                customRetractCenter = true,
                retractCenterX = current.retractCenterX.takeIf { it >= 0 } ?: current.anchorX,
                retractCenterY = current.retractCenterY.takeIf { it >= 0 } ?: current.anchorY,
            ),
        )
    }

    fun setRetractCenterX(value: Int) = update(settings.copy(retractCenterX = value))

    fun setRetractCenterY(value: Int) = update(settings.copy(retractCenterY = value))

    fun setHideLauncher(hidden: Boolean): Boolean {
        if (!LauncherIcon.setHidden(appContext, hidden)) return false
        prefs.edit()
            .putBoolean(IslandRightContract.KEY_HIDE_LAUNCHER, hidden)
            .apply()
        hideLauncher = hidden
        return true
    }

    fun setStateEnabled(index: Int, enabled: Boolean) {
        val current = settings.state(index)
        update(settings.withState(index, current.copy(enabled = enabled)))
    }

    fun setStateDx(index: Int, dx: Int) {
        val current = settings.state(index)
        update(settings.withState(index, current.copy(dx = dx)))
    }

    fun setStateDy(index: Int, dy: Int) {
        val current = settings.state(index)
        update(settings.withState(index, current.copy(dy = dy)))
    }

    fun reset() {
        update(IslandRightSettings())
        revision++
    }

    fun importJson(text: String): Boolean {
        val parsed = IslandParamsJson.decode(text) ?: return false
        update(parsed)
        revision++
        return true
    }

    fun exportJson(): String = IslandParamsJson.encode(settings)

    private fun update(newValue: IslandRightSettings) {
        val normalized = newValue.normalized()
        prefs.edit()
            .putBoolean(IslandRightContract.KEY_ENABLED, normalized.enabled)
            .putInt(IslandRightContract.KEY_ANCHOR_X, normalized.anchorX)
            .putInt(IslandRightContract.KEY_ANCHOR_Y, normalized.anchorY)
            .putInt(IslandRightContract.KEY_BIG_WIDTH, normalized.bigWidth)
            .putBoolean(IslandRightContract.KEY_CUSTOM_RETRACT_CENTER, normalized.customRetractCenter)
            .putInt(IslandRightContract.KEY_RETRACT_CENTER_X, normalized.retractCenterX)
            .putInt(IslandRightContract.KEY_RETRACT_CENTER_Y, normalized.retractCenterY)
            .putBoolean(IslandRightContract.KEY_LOG, false)
            .apply {
                IslandRightContract.STATE_KEYS.forEachIndexed { index, key ->
                    val state = normalized.state(index)
                    putBoolean(IslandRightContract.stateEnabledKey(key), state.enabled)
                    putInt(IslandRightContract.stateDxKey(key), state.dx)
                    putInt(IslandRightContract.stateDyKey(key), state.dy)
                }
            }
            .apply()
        settings = normalized
    }

    private fun read(): IslandRightSettings {
        val values = prefs.all
        val states = IslandRightContract.STATE_KEYS.mapIndexed { index, key ->
            val default = IslandRightSettings.defaultState(index)
            key to IslandStateSettings(
                key = key,
                enabled = values[IslandRightContract.stateEnabledKey(key)] as? Boolean
                    ?: default.enabled,
                dx = (values[IslandRightContract.stateDxKey(key)] as? Number)?.toInt()
                    ?: default.dx,
                dy = (values[IslandRightContract.stateDyKey(key)] as? Number)?.toInt()
                    ?: default.dy,
            )
        }.toMap()
        return IslandRightSettings(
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
    }
}
