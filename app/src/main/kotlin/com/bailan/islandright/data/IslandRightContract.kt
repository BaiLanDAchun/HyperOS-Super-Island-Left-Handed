package com.bailan.islandright.data

/**
 * Shared contract between the settings app and the SystemUI hook.
 *
 * The keys intentionally match the parameter format used by the community
 * "left super island" parameters (on/x/y + <state>_on/_dx/_dy) so that JSON
 * files exported by either app can be exchanged.
 */
object IslandRightContract {
    const val REMOTE_GROUP = "island_right"
    const val LOCAL_PREFS = "island_right_config"

    const val KEY_ENABLED = "on"
    const val KEY_ANCHOR_X = "x"
    const val KEY_ANCHOR_Y = "y"
    const val KEY_LOG = "log"
    const val KEY_BIG_WIDTH = "big_width"
    const val KEY_DIGIT_TIME_DX = "digit_time_dx"
    const val KEY_DIGIT_TIME_DY = "digit_time_dy"
    const val KEY_DIGIT_CALL_TIME_DX = "digit_call_time_dx"
    const val KEY_DIGIT_CALL_TIME_DY = "digit_call_time_dy"
    const val KEY_APP_CONTENT_DX = "app_content_dx"
    const val KEY_APP_CONTENT_DY = "app_content_dy"
    const val KEY_SMS_CONTENT_DX = "sms_content_dx"
    const val KEY_SMS_CONTENT_DY = "sms_content_dy"
    const val KEY_SMS_TEXT_DX = "sms_text_dx"
    const val KEY_SMS_TEXT_DY = "sms_text_dy"

    /** Local-only: the cutout-derived left anchor is initialized only on the first app launch. */
    const val KEY_CUTOUT_INITIALIZED = "cutout_initialized"

    /** Local-only: 2 means anchor X is the island's left edge (not cutout center). */
    const val KEY_ANCHOR_LEFT_VERSION = "anchor_left_version"

    /** Local-only preference; not part of the exported island parameter JSON. */
    const val KEY_HIDE_LAUNCHER = "hide_launcher"

    const val DEFAULT_ENABLED = true
    const val DEFAULT_ANCHOR_X = 102
    const val DEFAULT_ANCHOR_Y = 60
    const val DEFAULT_SMS_CONTENT_DX = -85
    const val DEFAULT_SMS_CONTENT_DY = 0
    const val DEFAULT_SMS_TEXT_DX = -100
    const val DEFAULT_SMS_TEXT_DY = 0

    /** Big-island width in dp; 0 keeps the system default length. */
    const val DEFAULT_BIG_WIDTH = 0
    const val DEFAULT_CUSTOM_BIG_WIDTH = 150
    const val MIN_BIG_WIDTH = 120
    const val MAX_BIG_WIDTH = 300
    const val MIN_ANCHOR_X = 0
    const val MAX_ANCHOR_X = 500
    const val MIN_ANCHOR_Y = 0
    const val MAX_ANCHOR_Y = 300

    /** Sliders are relative to the built-in default and use the same limits. */
    const val STATE_OFFSET_MIN = -300
    const val STATE_OFFSET_MAX = 300

    const val STATE_BIG = "big"
    const val STATE_SMALL = "small"
    const val STATE_SUB = "sub"
    const val STATE_EXPANDED = "exp"
    const val STATE_ART = "art"
    const val STATE_WAVE = "wave"
    const val STATE_SUB_ICON = "subicon"
    const val STATE_DIGIT_ICON = "digiticon"
    const val STATE_APP_ICON = "appicon"
    const val STATE_CHARGE = "charge"
    const val STATE_SMS = "sms"

    val STATE_KEYS = listOf(
        STATE_BIG,
        STATE_SMALL,
        STATE_SUB,
        STATE_EXPANDED,
        STATE_ART,
        STATE_WAVE,
        STATE_SUB_ICON,
        STATE_DIGIT_ICON,
        STATE_APP_ICON,
        STATE_CHARGE,
        STATE_SMS,
    )

    val STATE_NAMES = listOf(
        "大岛",
        "小岛",
        "副岛",
        "展开卡",
        "岛内媒体封面",
        "岛内律动图案",
        "副岛图标",
        "功能性软件岛内图标",
        "第三方软件岛内图标",
        "充电岛",
        "短信岛",
    )

    val STATE_HINTS = listOf(
        "大岛 / 通知大卡：主胶囊的左锚点",
        "小岛：收起后的单个小胶囊",
        "副岛：主岛右侧的第二个胶囊（固定跟随大岛）",
        "展开卡：点开后的完整媒体卡片",
        "大岛内的媒体封面位置",
        "大岛内的律动图案位置",
        "副岛胶囊里的图标位置（相对副岛）",
        "包含录音、倒计时、秒表等系统功能的图标位置",
        "功能性软件岛里的 App 图标位置",
        "充电 / 快充状态下的岛屿长度",
        "验证码短信岛：独立长度与短信数字/提示文字",
    )

    /** Built-in defaults mirrored from the reference module. */
    val DEFAULT_STATE_ENABLED = listOf(true, true, false, true, true, true, true, true, true, true, true)
    val DEFAULT_STATE_DX = listOf(0, 0, 0, 0, 54, -204, 0, 0, 4, 0, 0)
    val DEFAULT_STATE_DY = listOf(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0)

    /**
     * Per-style island length limits in dp. 0 in [IslandStateSettings.width]
     * means "leave the system width alone". Styles never borrow each other's
     * width, and a style width never borrows the global big-island width.
     */
    val STATE_WIDTH_MIN = listOf(120, 60, 60, 200, 120, 120, 60, 120, 120, 120, 80)
    val STATE_WIDTH_MAX = listOf(300, 200, 200, 500, 300, 300, 200, 300, 300, 300, 300)

    /** Sub and charging length rows are length-only. Big length lives on the main page. */
    val LENGTH_ONLY_STATE_INDICES = setOf(2, 9)

    /** Styles editable in the custom page; big length is controlled on the main page. */
    val EDITABLE_STATE_INDICES = listOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10)

    const val PARAMS_FORMAT = "left-island-params"
    const val PARAMS_VERSION = 1

    fun stateEnabledKey(index: Int): String = "${STATE_KEYS[index]}_on"
    fun stateDxKey(index: Int): String = "${STATE_KEYS[index]}_dx"
    fun stateDyKey(index: Int): String = "${STATE_KEYS[index]}_dy"
    fun stateWidthKey(index: Int): String = "${STATE_KEYS[index]}_width"
    fun stateEnabledKey(key: String): String = "${key}_on"
    fun stateDxKey(key: String): String = "${key}_dx"
    fun stateDyKey(key: String): String = "${key}_dy"
    fun stateWidthKey(key: String): String = "${key}_width"

    fun defaultDx(index: Int): Int = DEFAULT_STATE_DX[index]
    fun defaultDy(index: Int): Int = DEFAULT_STATE_DY[index]
    fun defaultEnabled(index: Int): Boolean = DEFAULT_STATE_ENABLED[index]
    fun widthMin(index: Int): Int = STATE_WIDTH_MIN[index]
    fun widthMax(index: Int): Int = STATE_WIDTH_MAX[index]
}

/** Absolute per-state offsets, matching the reference JSON. */
data class IslandStateSettings(
    val key: String,
    val enabled: Boolean,
    val dx: Int,
    val dy: Int,
    val width: Int = 0,
)

data class IslandRightSettings(
    val enabled: Boolean = IslandRightContract.DEFAULT_ENABLED,
    val anchorX: Int = IslandRightContract.DEFAULT_ANCHOR_X,
    val anchorY: Int = IslandRightContract.DEFAULT_ANCHOR_Y,
    val bigWidth: Int = IslandRightContract.DEFAULT_BIG_WIDTH,
    val digitTimeDx: Int = 0,
    val digitTimeDy: Int = 0,
    val digitCallTimeDx: Int = 0,
    val digitCallTimeDy: Int = 0,
    val appContentDx: Int = 0,
    val appContentDy: Int = 0,
    val smsContentDx: Int = IslandRightContract.DEFAULT_SMS_CONTENT_DX,
    val smsContentDy: Int = IslandRightContract.DEFAULT_SMS_CONTENT_DY,
    val smsTextDx: Int = IslandRightContract.DEFAULT_SMS_TEXT_DX,
    val smsTextDy: Int = IslandRightContract.DEFAULT_SMS_TEXT_DY,
    val states: Map<String, IslandStateSettings> = defaultStates(),
) {
    fun state(index: Int): IslandStateSettings =
        states[IslandRightContract.STATE_KEYS[index]] ?: defaultState(index)

    fun state(key: String): IslandStateSettings {
        val index = IslandRightContract.STATE_KEYS.indexOf(key)
        return if (index >= 0) state(index) else IslandStateSettings(key, true, 0, 0)
    }

    fun withState(index: Int, value: IslandStateSettings): IslandRightSettings =
        copy(states = states + (IslandRightContract.STATE_KEYS[index] to value))

    fun effectiveEnabled(index: Int): Boolean =
        enabled && state(index).enabled && index != 2

    fun normalized(): IslandRightSettings {
        val normalizedStates = IslandRightContract.STATE_KEYS.mapIndexed { index, key ->
            val current = states[key] ?: defaultState(index)
            key to current.copy(
                dx = current.dx.coerceIn(
                    IslandRightContract.STATE_OFFSET_MIN,
                    IslandRightContract.STATE_OFFSET_MAX,
                ),
                dy = current.dy.coerceIn(
                    IslandRightContract.STATE_OFFSET_MIN,
                    IslandRightContract.STATE_OFFSET_MAX,
                ),
                width = if (current.width <= 0) {
                    0
                } else {
                    current.width.coerceIn(
                        IslandRightContract.widthMin(index),
                        IslandRightContract.widthMax(index),
                    )
                },
            )
        }.toMap()
        return copy(
            anchorX = anchorX.coerceIn(
                IslandRightContract.MIN_ANCHOR_X,
                IslandRightContract.MAX_ANCHOR_X,
            ),
            anchorY = anchorY.coerceIn(
                IslandRightContract.MIN_ANCHOR_Y,
                IslandRightContract.MAX_ANCHOR_Y,
            ),
            bigWidth = if (bigWidth <= 0) {
                IslandRightContract.DEFAULT_BIG_WIDTH
            } else {
                bigWidth.coerceIn(
                    IslandRightContract.MIN_BIG_WIDTH,
                    IslandRightContract.MAX_BIG_WIDTH,
                )
            },
            digitTimeDx = digitTimeDx.coerceIn(
                IslandRightContract.STATE_OFFSET_MIN,
                IslandRightContract.STATE_OFFSET_MAX,
            ),
            digitTimeDy = digitTimeDy.coerceIn(
                IslandRightContract.STATE_OFFSET_MIN,
                IslandRightContract.STATE_OFFSET_MAX,
            ),
            digitCallTimeDx = digitCallTimeDx.coerceIn(
                IslandRightContract.STATE_OFFSET_MIN,
                IslandRightContract.STATE_OFFSET_MAX,
            ),
            digitCallTimeDy = digitCallTimeDy.coerceIn(
                IslandRightContract.STATE_OFFSET_MIN,
                IslandRightContract.STATE_OFFSET_MAX,
            ),
            appContentDx = appContentDx.coerceIn(
                IslandRightContract.STATE_OFFSET_MIN,
                IslandRightContract.STATE_OFFSET_MAX,
            ),
            appContentDy = appContentDy.coerceIn(
                IslandRightContract.STATE_OFFSET_MIN,
                IslandRightContract.STATE_OFFSET_MAX,
            ),
            smsContentDx = smsContentDx.coerceIn(
                IslandRightContract.STATE_OFFSET_MIN,
                IslandRightContract.STATE_OFFSET_MAX,
            ),
            smsContentDy = smsContentDy.coerceIn(
                IslandRightContract.STATE_OFFSET_MIN,
                IslandRightContract.STATE_OFFSET_MAX,
            ),
            smsTextDx = smsTextDx.coerceIn(
                IslandRightContract.STATE_OFFSET_MIN,
                IslandRightContract.STATE_OFFSET_MAX,
            ),
            smsTextDy = smsTextDy.coerceIn(
                IslandRightContract.STATE_OFFSET_MIN,
                IslandRightContract.STATE_OFFSET_MAX,
            ),
            states = normalizedStates,
        )
    }

    companion object {
        fun defaultState(index: Int): IslandStateSettings =
            IslandStateSettings(
                key = IslandRightContract.STATE_KEYS[index],
                enabled = IslandRightContract.DEFAULT_STATE_ENABLED[index],
                dx = IslandRightContract.DEFAULT_STATE_DX[index],
                dy = IslandRightContract.DEFAULT_STATE_DY[index],
            )

        fun defaultStates(): Map<String, IslandStateSettings> =
            IslandRightContract.STATE_KEYS.mapIndexed { index, key ->
                key to defaultState(index)
            }.toMap()
    }
}
