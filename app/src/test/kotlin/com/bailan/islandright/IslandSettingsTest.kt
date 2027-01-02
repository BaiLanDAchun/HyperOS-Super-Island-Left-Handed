package com.bailan.islandright

import com.bailan.islandright.data.IslandRightContract
import com.bailan.islandright.data.IslandRightSettings
import com.bailan.islandright.data.IslandStateSettings
import com.bailan.islandright.xposed.Cfg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IslandSettingsTest {

    @Test
    fun defaultsMirrorReferenceModule() {
        val settings = IslandRightSettings()
        assertEquals(102, settings.anchorX)
        assertEquals(60, settings.anchorY)
        assertEquals(0, settings.state(0).dx)
        assertEquals(54, settings.state(4).dx)
        assertEquals(-204, settings.state(5).dx)
        assertEquals(4, settings.state(8).dx)
        assertEquals(-85, settings.smsContentDx)
        assertEquals(-100, settings.smsTextDx)
        assertEquals(0, settings.state(8).dy)
        assertFalse(settings.state(2).enabled)
        assertTrue(settings.state(0).enabled)
    }

    @Test
    fun normalizedClampsBaseAndOffsets() {
        val settings = IslandRightSettings(
            anchorX = 9999,
            anchorY = -20,
            states = mapOf(
                IslandRightContract.STATE_BIG to IslandStateSettings("big", true, 999, -999),
            ),
        ).normalized()

        assertEquals(IslandRightContract.MAX_ANCHOR_X, settings.anchorX)
        assertEquals(IslandRightContract.MIN_ANCHOR_Y, settings.anchorY)
        assertEquals(IslandRightContract.STATE_OFFSET_MAX, settings.state(0).dx)
        assertEquals(IslandRightContract.STATE_OFFSET_MIN, settings.state(0).dy)
        // Missing states are filled with the built-in defaults.
        assertEquals(54, settings.state(4).dx)
    }

    @Test
    fun subIslandNeverGetsItsOwnOffsets() {
        val settings = IslandRightSettings().withState(
            IslandRightContract.STATE_KEYS.indexOf(IslandRightContract.STATE_SUB),
            IslandStateSettings("sub", true, 120, 80),
        )
        Cfg.apply(settings)

        assertFalse(Cfg.stateOn(2))
        assertEquals(120, Cfg.subDx())
        assertEquals(80, Cfg.subDy())
    }

    @Test
    fun cfgIgnoresLegacyBigOffsetsAndUsesAbsoluteStateOffsets() {
        val settings = IslandRightSettings().withState(
            IslandRightContract.STATE_KEYS.indexOf(IslandRightContract.STATE_ART),
            IslandStateSettings("art", true, 10, -5),
        ).withState(
            IslandRightContract.STATE_KEYS.indexOf(IslandRightContract.STATE_BIG),
            IslandStateSettings("big", false, 7, 9),
        )
        Cfg.apply(settings)

        assertEquals(102, Cfg.bigX())
        assertEquals(60, Cfg.bigY())
        assertTrue(Cfg.stateOn(0))
        assertEquals(10, Cfg.artDx())
        assertEquals(-5, Cfg.artDy())
    }

    @Test
    fun normalizedClampsBigWidth() {
        assertEquals(
            IslandRightContract.DEFAULT_BIG_WIDTH,
            IslandRightSettings(bigWidth = -5).normalized().bigWidth,
        )
        assertEquals(
            IslandRightContract.MIN_BIG_WIDTH,
            IslandRightSettings(bigWidth = 10).normalized().bigWidth,
        )
        assertEquals(
            IslandRightContract.MAX_BIG_WIDTH,
            IslandRightSettings(bigWidth = 9999).normalized().bigWidth,
        )
        assertEquals(200, IslandRightSettings(bigWidth = 200).normalized().bigWidth)
    }

    @Test
    fun cfgExposesBigWidth() {
        Cfg.apply(IslandRightSettings(bigWidth = 200))
        assertEquals(200, Cfg.bigWidth())
    }

    @Test
    fun normalizedClampsPerStyleWidths() {
        val normalized = IslandRightSettings(
            states = mapOf(
                IslandRightContract.STATE_SMALL to IslandStateSettings("small", true, 0, 0, width = 999),
                IslandRightContract.STATE_ART to IslandStateSettings("art", true, 0, 0, width = 10),
                IslandRightContract.STATE_CHARGE to IslandStateSettings("charge", true, 0, 0, width = 500),
            ),
        ).normalized()
        assertEquals(IslandRightContract.widthMax(1), normalized.state(1).width)
        assertEquals(IslandRightContract.widthMin(4), normalized.state(4).width)
        assertEquals(IslandRightContract.widthMax(9), normalized.state(9).width)
    }

    @Test
    fun cfgExposesPerStyleWidths() {
        Cfg.apply(
            IslandRightSettings(
                states = mapOf(
                    IslandRightContract.STATE_SMALL to IslandStateSettings("small", true, 0, 0, width = 120),
                    IslandRightContract.STATE_CHARGE to IslandStateSettings("charge", true, 0, 0, width = 180),
                ),
            ),
        )
        assertEquals(120, Cfg.stateWidth(1))
        assertEquals(180, Cfg.stateWidth(Cfg.S_CHARGE))
        assertEquals(0, Cfg.stateWidth(Cfg.S_SUB))
    }

    @Test
    fun digitTimePositionIsExposedAndClamped() {
        val normalized = IslandRightSettings(digitTimeDx = 9999, digitTimeDy = -9999).normalized()
        assertEquals(IslandRightContract.STATE_OFFSET_MAX, normalized.digitTimeDx)
        assertEquals(IslandRightContract.STATE_OFFSET_MIN, normalized.digitTimeDy)
        Cfg.apply(IslandRightSettings(digitTimeDx = -12, digitTimeDy = 8))
        assertEquals(-12, Cfg.digitTimeDx())
        assertEquals(8, Cfg.digitTimeDy())
    }

    @Test
    fun chargeStyleIsPartOfStateList() {
        assertEquals(
            IslandRightContract.STATE_KEYS.indexOf(IslandRightContract.STATE_CHARGE),
            Cfg.S_CHARGE,
        )
        assertTrue(IslandRightSettings().state(Cfg.S_CHARGE).enabled)
    }

    @Test
    fun effectiveEnabledRespectsGlobalAndPerStateSwitches() {
        val off = IslandRightSettings(enabled = false)
        assertFalse(off.effectiveEnabled(0))

        val on = IslandRightSettings()
        assertTrue(on.effectiveEnabled(0))
        assertFalse(on.effectiveEnabled(2))
        val withArtOff = on.withState(
            IslandRightContract.STATE_KEYS.indexOf(IslandRightContract.STATE_ART),
            on.state(4).copy(enabled = false),
        )
        assertFalse(withArtOff.effectiveEnabled(4))
    }
}
