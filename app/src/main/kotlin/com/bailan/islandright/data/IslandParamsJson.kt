package com.bailan.islandright.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Reads and writes the parameter JSON used by the reference "left super island"
 * module. The base form (`on` / `x` / `y` / `states[].dx,dy`) is identical, so
 * files can be imported by either module.
 */
object IslandParamsJson {

    fun encode(settings: IslandRightSettings): String {
        val normalized = settings.normalized()
        val root = JSONObject()
        root.put("format", IslandRightContract.PARAMS_FORMAT)
        root.put("version", IslandRightContract.PARAMS_VERSION)
        root.put("on", normalized.enabled)
        root.put("x", normalized.anchorX)
        root.put("y", normalized.anchorY)
        root.put(IslandRightContract.KEY_BIG_WIDTH, normalized.bigWidth)
        root.put(IslandRightContract.KEY_DIGIT_TIME_DX, normalized.digitTimeDx)
        root.put(IslandRightContract.KEY_DIGIT_TIME_DY, normalized.digitTimeDy)
        root.put(IslandRightContract.KEY_DIGIT_CALL_TIME_DX, normalized.digitCallTimeDx)
        root.put(IslandRightContract.KEY_DIGIT_CALL_TIME_DY, normalized.digitCallTimeDy)
        root.put(IslandRightContract.KEY_APP_CONTENT_DX, normalized.appContentDx)
        root.put(IslandRightContract.KEY_APP_CONTENT_DY, normalized.appContentDy)
        root.put(IslandRightContract.KEY_SMS_CONTENT_DX, normalized.smsContentDx)
        root.put(IslandRightContract.KEY_SMS_CONTENT_DY, normalized.smsContentDy)
        root.put(IslandRightContract.KEY_SMS_TEXT_DX, normalized.smsTextDx)
        root.put(IslandRightContract.KEY_SMS_TEXT_DY, normalized.smsTextDy)
        root.put("log", false)

        val states = JSONArray()
        IslandRightContract.STATE_KEYS.forEachIndexed { index, key ->
            val state = normalized.state(index)
            val item = JSONObject()
            item.put("key", key)
            item.put("name", IslandRightContract.STATE_NAMES[index])
            item.put("on", state.enabled)
            item.put("dx", state.dx)
            item.put("dy", state.dy)
            item.put("width", state.width)
            states.put(item)
        }
        root.put("states", states)
        return root.toString(2)
    }

    fun decode(text: String): IslandRightSettings? {
        if (text.isBlank()) return null
        return try {
            val root = JSONObject(text)
            var settings = IslandRightSettings(
                enabled = root.optBoolean("on", IslandRightContract.DEFAULT_ENABLED),
                anchorX = root.optInt("x", IslandRightContract.DEFAULT_ANCHOR_X),
                anchorY = root.optInt("y", IslandRightContract.DEFAULT_ANCHOR_Y),
                bigWidth = root.optInt(
                    IslandRightContract.KEY_BIG_WIDTH,
                    IslandRightContract.DEFAULT_BIG_WIDTH,
                ),
                digitTimeDx = root.optInt(IslandRightContract.KEY_DIGIT_TIME_DX, 0),
                digitTimeDy = root.optInt(IslandRightContract.KEY_DIGIT_TIME_DY, 0),
                digitCallTimeDx = root.optInt(IslandRightContract.KEY_DIGIT_CALL_TIME_DX, 0),
                digitCallTimeDy = root.optInt(IslandRightContract.KEY_DIGIT_CALL_TIME_DY, 0),
                appContentDx = root.optInt(IslandRightContract.KEY_APP_CONTENT_DX, 0),
                appContentDy = root.optInt(IslandRightContract.KEY_APP_CONTENT_DY, 0),
                smsContentDx = root.optInt(
                    IslandRightContract.KEY_SMS_CONTENT_DX,
                    IslandRightContract.DEFAULT_SMS_CONTENT_DX,
                ),
                smsContentDy = root.optInt(
                    IslandRightContract.KEY_SMS_CONTENT_DY,
                    IslandRightContract.DEFAULT_SMS_CONTENT_DY,
                ),
                smsTextDx = if (root.has(IslandRightContract.KEY_SMS_TEXT_DX)) {
                    root.optInt(
                        IslandRightContract.KEY_SMS_TEXT_DX,
                        IslandRightContract.DEFAULT_SMS_TEXT_DX,
                    )
                } else if (root.has(IslandRightContract.KEY_SMS_CONTENT_DX)) {
                    root.optInt(
                        IslandRightContract.KEY_SMS_CONTENT_DX,
                        IslandRightContract.DEFAULT_SMS_TEXT_DX,
                    )
                } else {
                    IslandRightContract.DEFAULT_SMS_TEXT_DX
                },
                smsTextDy = if (root.has(IslandRightContract.KEY_SMS_TEXT_DY)) {
                    root.optInt(
                        IslandRightContract.KEY_SMS_TEXT_DY,
                        IslandRightContract.DEFAULT_SMS_TEXT_DY,
                    )
                } else if (root.has(IslandRightContract.KEY_SMS_CONTENT_DY)) {
                    root.optInt(
                        IslandRightContract.KEY_SMS_CONTENT_DY,
                        IslandRightContract.DEFAULT_SMS_TEXT_DY,
                    )
                } else {
                    IslandRightContract.DEFAULT_SMS_TEXT_DY
                },
            )
            val states = root.optJSONArray("states")
            if (states != null) {
                for (i in 0 until states.length()) {
                    val item = states.optJSONObject(i) ?: continue
                    val key = item.optString("key", "")
                    var index = IslandRightContract.STATE_KEYS.indexOf(key)
                    if (index < 0 && i < IslandRightContract.STATE_KEYS.size) index = i
                    if (index < 0) continue
                    val current = settings.state(index)
                    settings = settings.withState(
                        index,
                        current.copy(
                            enabled = item.optBoolean("on", current.enabled),
                            dx = item.optInt("dx", 0),
                            dy = item.optInt("dy", 0),
                            width = item.optInt("width", 0),
                        ),
                    )
                }
            }
            settings.normalized()
        } catch (_: Throwable) {
            null
        }
    }
}
