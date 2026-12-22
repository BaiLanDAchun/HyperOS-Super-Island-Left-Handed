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
        if (normalized.customRetractCenter ||
            normalized.retractCenterX >= 0 ||
            normalized.retractCenterY >= 0
        ) {
            root.put(IslandRightContract.KEY_CUSTOM_RETRACT_CENTER, normalized.customRetractCenter)
            root.put(IslandRightContract.KEY_RETRACT_CENTER_X, normalized.retractCenterX)
            root.put(IslandRightContract.KEY_RETRACT_CENTER_Y, normalized.retractCenterY)
        }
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
                customRetractCenter = root.optBoolean(
                    IslandRightContract.KEY_CUSTOM_RETRACT_CENTER,
                    IslandRightContract.DEFAULT_CUSTOM_RETRACT_CENTER,
                ),
                retractCenterX = root.optInt(
                    IslandRightContract.KEY_RETRACT_CENTER_X,
                    IslandRightContract.DEFAULT_RETRACT_CENTER_X,
                ),
                retractCenterY = root.optInt(
                    IslandRightContract.KEY_RETRACT_CENTER_Y,
                    IslandRightContract.DEFAULT_RETRACT_CENTER_Y,
                ),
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
