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

    fun setDigitTimePosition(dx: Int, dy: Int) =
        update(settings.copy(digitTimeDx = dx, digitTimeDy = dy))

    fun setDigitCallTimePosition(dx: Int, dy: Int) =
        update(settings.copy(digitCallTimeDx = dx, digitCallTimeDy = dy))

    fun setAppContentPosition(dx: Int, dy: Int) =
        update(settings.copy(appContentDx = dx, appContentDy = dy))

    fun setSmsContentPosition(dx: Int, dy: Int) =
        update(settings.copy(smsContentDx = dx, smsContentDy = dy))

    fun setSmsTextPosition(dx: Int, dy: Int) =
        update(settings.copy(smsTextDx = dx, smsTextDy = dy))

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

    fun setStateWidth(index: Int, width: Int) {
        update(settings.withState(index, settings.state(index).copy(width = width)))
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
            .putInt(IslandRightContract.KEY_DIGIT_TIME_DX, normalized.digitTimeDx)
            .putInt(IslandRightContract.KEY_DIGIT_TIME_DY, normalized.digitTimeDy)
            .putInt(IslandRightContract.KEY_DIGIT_CALL_TIME_DX, normalized.digitCallTimeDx)
            .putInt(IslandRightContract.KEY_DIGIT_CALL_TIME_DY, normalized.digitCallTimeDy)
            .putInt(IslandRightContract.KEY_APP_CONTENT_DX, normalized.appContentDx)
            .putInt(IslandRightContract.KEY_APP_CONTENT_DY, normalized.appContentDy)
            .putInt(IslandRightContract.KEY_SMS_CONTENT_DX, normalized.smsContentDx)
            .putInt(IslandRightContract.KEY_SMS_CONTENT_DY, normalized.smsContentDy)
            .putInt(IslandRightContract.KEY_SMS_TEXT_DX, normalized.smsTextDx)
            .putInt(IslandRightContract.KEY_SMS_TEXT_DY, normalized.smsTextDy)
            .putBoolean(IslandRightContract.KEY_LOG, false)
            .apply {
                IslandRightContract.STATE_KEYS.forEachIndexed { index, key ->
                    val state = normalized.state(index)
                    putBoolean(IslandRightContract.stateEnabledKey(key), state.enabled)
                    putInt(IslandRightContract.stateDxKey(key), state.dx)
                    putInt(IslandRightContract.stateDyKey(key), state.dy)
                    putInt(IslandRightContract.stateWidthKey(key), state.width)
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
                width = (values[IslandRightContract.stateWidthKey(key)] as? Number)?.toInt()
                    ?: 0,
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
            digitTimeDx = (values[IslandRightContract.KEY_DIGIT_TIME_DX] as? Number)?.toInt() ?: 0,
            digitTimeDy = (values[IslandRightContract.KEY_DIGIT_TIME_DY] as? Number)?.toInt() ?: 0,
            digitCallTimeDx = (values[IslandRightContract.KEY_DIGIT_CALL_TIME_DX] as? Number)
                ?.toInt() ?: 0,
            digitCallTimeDy = (values[IslandRightContract.KEY_DIGIT_CALL_TIME_DY] as? Number)
                ?.toInt() ?: 0,
            appContentDx = (values[IslandRightContract.KEY_APP_CONTENT_DX] as? Number)?.toInt() ?: 0,
            appContentDy = (values[IslandRightContract.KEY_APP_CONTENT_DY] as? Number)?.toInt() ?: 0,
            smsContentDx = (values[IslandRightContract.KEY_SMS_CONTENT_DX] as? Number)?.toInt()
                ?: IslandRightContract.DEFAULT_SMS_CONTENT_DX,
            smsContentDy = (values[IslandRightContract.KEY_SMS_CONTENT_DY] as? Number)?.toInt()
                ?: IslandRightContract.DEFAULT_SMS_CONTENT_DY,
            smsTextDx = (values[IslandRightContract.KEY_SMS_TEXT_DX] as? Number)?.toInt()
                ?: (values[IslandRightContract.KEY_SMS_CONTENT_DX] as? Number)?.toInt()
                ?: IslandRightContract.DEFAULT_SMS_TEXT_DX,
            smsTextDy = (values[IslandRightContract.KEY_SMS_TEXT_DY] as? Number)?.toInt()
                ?: (values[IslandRightContract.KEY_SMS_CONTENT_DY] as? Number)?.toInt()
                ?: IslandRightContract.DEFAULT_SMS_TEXT_DY,
            states = states,
        ).normalized()
    }
}
