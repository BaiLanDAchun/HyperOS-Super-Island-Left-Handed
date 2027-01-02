package com.bailan.islandright.xposed

import android.content.Context
import android.content.res.Configuration
import com.bailan.islandright.data.IslandRightContract
import com.bailan.islandright.data.IslandRightSettings

/**
 * Immutable snapshot of the whole parameter set. The app updates it through
 * [IslandRightConfigStore]; the hooks only ever read it.
 */
private class LeftIslandSnapshot(
    val on: Boolean,
    val x: Int,
    val y: Int,
    val bigWidth: Int,
    val digitTimeDx: Int,
    val digitTimeDy: Int,
    val digitCallTimeDx: Int,
    val digitCallTimeDy: Int,
    val appContentDx: Int,
    val appContentDy: Int,
    val smsContentDx: Int,
    val smsContentDy: Int,
    val smsTextDx: Int,
    val smsTextDy: Int,
    val stateOn: BooleanArray,
    val dx: IntArray,
    val dy: IntArray,
    val width: IntArray,
)

/**
 * Runtime parameter state used by the Super Island hooks. Defaults mirror the
 * reference "left super island" module so the module is left-aligned before the
 * settings app has ever been opened.
 */
object Cfg {
    const val OFFSET_MIN = IslandRightContract.STATE_OFFSET_MIN
    const val OFFSET_MAX = IslandRightContract.STATE_OFFSET_MAX

    const val S_BIG = 0
    const val S_SMALL = 1
    const val S_SUB = 2
    const val S_EXP = 3
    const val S_ART = 4
    const val S_WAVE = 5
    const val S_SUB_ICON = 6
    const val S_DIGIT_ICON = 7
    const val S_APP_ICON = 8
    const val S_CHARGE = 9
    const val S_SMS = 10

    val STATE_KEYS = IslandRightContract.STATE_KEYS
    val STATE_NAMES = IslandRightContract.STATE_NAMES

    @Volatile
    private var snapshot: LeftIslandSnapshot = fromSettings(IslandRightSettings())

    fun apply(settings: IslandRightSettings) {
        snapshot = fromSettings(settings)
    }

    private fun fromSettings(settings: IslandRightSettings): LeftIslandSnapshot {
        val normalized = settings.normalized()
        val enabled = BooleanArray(IslandRightContract.STATE_KEYS.size)
        val dx = IntArray(IslandRightContract.STATE_KEYS.size)
        val dy = IntArray(IslandRightContract.STATE_KEYS.size)
        val width = IntArray(IslandRightContract.STATE_KEYS.size)
        IslandRightContract.STATE_KEYS.forEachIndexed { index, _ ->
            val state = normalized.state(index)
            if (index == S_BIG) {
                // The big-island position is controlled by the main page's
                // anchor X/Y. Older builds exposed a second big-island offset
                // that conflicted with it, so ignore that legacy adjustment.
                enabled[index] = true
                dx[index] = 0
                dy[index] = 0
                width[index] = normalized.bigWidth
                return@forEachIndexed
            }
            // The sub island follows the big island; the reference module never
            // applies its own offsets either.
            enabled[index] = index != S_SUB && state.enabled
            dx[index] = state.dx.coerceIn(OFFSET_MIN, OFFSET_MAX)
            dy[index] = state.dy.coerceIn(OFFSET_MIN, OFFSET_MAX)
            width[index] = state.width
        }
        return LeftIslandSnapshot(
            on = normalized.enabled,
            x = normalized.anchorX,
            y = normalized.anchorY,
            bigWidth = normalized.bigWidth,
            digitTimeDx = normalized.digitTimeDx,
            digitTimeDy = normalized.digitTimeDy,
            digitCallTimeDx = normalized.digitCallTimeDx,
            digitCallTimeDy = normalized.digitCallTimeDy,
            appContentDx = normalized.appContentDx,
            appContentDy = normalized.appContentDy,
            smsContentDx = normalized.smsContentDx,
            smsContentDy = normalized.smsContentDy,
            smsTextDx = normalized.smsTextDx,
            smsTextDy = normalized.smsTextDy,
            stateOn = enabled,
            dx = dx,
            dy = dy,
            width = width,
        )
    }

    fun on(): Boolean = snapshot.on

    fun logEnabled(): Boolean = false

    fun centerX(): Int = snapshot.x

    fun centerY(): Int = snapshot.y

    fun retractCenterX(): Int = snapshot.x

    fun retractCenterY(): Int = snapshot.y

    /** Big-island width in dp; 0 means the system default. */
    fun bigWidth(): Int = snapshot.bigWidth

    /** Per-style length in dp; 0 keeps the system / global default. */
    fun stateWidth(i: Int): Int = snapshot.width.getOrElse(i) { 0 }

    fun stateWidth(i: Int, fallback: Int): Int = stateWidth(i).let { if (it > 0) it else fallback }

    fun stateOn(i: Int): Boolean {
        val current = snapshot
        return i >= 0 && i < current.stateOn.size && current.stateOn[i]
    }

    fun defaultDx(i: Int): Int = IslandRightContract.defaultDx(i)

    fun defaultDy(i: Int): Int = IslandRightContract.defaultDy(i)

    fun offsetX(i: Int): Int = snapshot.dx.getOrElse(i) { 0 }

    fun offsetY(i: Int): Int = snapshot.dy.getOrElse(i) { 0 }

    fun bigX(): Int = snapshot.x

    fun bigY(): Int = snapshot.y

    fun smallX(): Int = snapshot.x + offsetX(S_SMALL)

    fun smallY(): Int = snapshot.y + offsetY(S_SMALL)

    fun subDx(): Int = offsetX(S_SUB)

    fun subDy(): Int = offsetY(S_SUB)

    fun appIconDx(): Int = offsetX(S_APP_ICON)

    fun appIconDy(): Int = offsetY(S_APP_ICON)

    /** Position offsets for functional-island time/number text. */
    fun digitTimeDx(): Int = snapshot.digitTimeDx

    fun digitTimeDy(): Int = snapshot.digitTimeDy

    /** Separate position offsets for the incoming/active call timer island. */
    fun digitCallTimeDx(): Int = snapshot.digitCallTimeDx

    fun digitCallTimeDy(): Int = snapshot.digitCallTimeDy

    /** Position offsets for third-party app-island notification content. */
    fun appContentDx(): Int = snapshot.appContentDx

    fun appContentDy(): Int = snapshot.appContentDy

    /** Separate content offsets for SMS digits and verification prompts. */
    fun smsContentDx(): Int = snapshot.smsContentDx

    fun smsContentDy(): Int = snapshot.smsContentDy

    fun smsTextDx(): Int = snapshot.smsTextDx

    fun smsTextDy(): Int = snapshot.smsTextDy

    fun expDx(): Int = offsetX(S_EXP)

    fun expDy(): Int = offsetY(S_EXP)

    fun subIconDx(): Int = offsetX(S_SUB_ICON)

    fun subIconDy(): Int = offsetY(S_SUB_ICON)

    fun digitIconDx(): Int = offsetX(S_DIGIT_ICON)

    fun digitIconDy(): Int = offsetY(S_DIGIT_ICON)

    fun artDx(): Int = offsetX(S_ART)

    fun artDy(): Int = offsetY(S_ART)

    fun waveDx(): Int = offsetX(S_WAVE)

    fun waveDy(): Int = offsetY(S_WAVE)

    fun portrait(context: Context?): Boolean =
        context == null ||
            context.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE

    fun active(context: Context?): Boolean = snapshot.on && portrait(context)

    fun stateActive(i: Int, context: Context?): Boolean = active(context) && stateOn(i)
}
