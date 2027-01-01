package com.hubery.byd.auto.manager

import com.hubery.byd.auto.sdk.BYDAutoAcDevice
import com.hubery.byd.auto.sdk.BYDAutoPM2p5Device
import com.hubery.byd.auto.sdk.BYDAutoSettingDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AcPanelLogicTest {

    @Test
    fun `decode and encode roundtrip all 7 wind modes`() {
        for (mode in 1..7) {
            val decoded = AcPanelLogic.decodeWindMode(mode)
            assertEquals("Roundtrip failed for mode=$mode", mode, AcPanelLogic.encodeWindMode(decoded))
        }
    }

    @Test
    fun `toggleFrontWindDirection toggles bits and refuses turning off last direction`() {
        assertEquals(
            BYDAutoAcDevice.AC_WINDMODE_FACEFOOT,
            AcPanelLogic.toggleFrontWindDirection(BYDAutoAcDevice.AC_WINDMODE_FACE, WindDirectionPart.FOOT)
        )
        assertEquals(
            BYDAutoAcDevice.AC_WINDMODE_FACEFOOTDEFROST,
            AcPanelLogic.toggleFrontWindDirection(BYDAutoAcDevice.AC_WINDMODE_FACEFOOT, WindDirectionPart.DEFROST)
        )
        assertEquals(
            BYDAutoAcDevice.AC_WINDMODE_FACEDEFROST,
            AcPanelLogic.toggleFrontWindDirection(BYDAutoAcDevice.AC_WINDMODE_FACEFOOTDEFROST, WindDirectionPart.FOOT)
        )
        // Refuses to turn off last active direction
        assertEquals(
            BYDAutoAcDevice.AC_WINDMODE_FACE,
            AcPanelLogic.toggleFrontWindDirection(BYDAutoAcDevice.AC_WINDMODE_FACE, WindDirectionPart.FACE)
        )
        // Invalid initial mode activates tapped direction
        assertEquals(
            BYDAutoAcDevice.AC_WINDMODE_DEFROST,
            AcPanelLogic.toggleFrontWindDirection(-1, WindDirectionPart.DEFROST)
        )
    }

    @Test
    fun `toggleRearWindDirection supports face foot combination and ignores defrost`() {
        assertEquals(
            BYDAutoAcDevice.AC_WINDMODE_FACEFOOT,
            AcPanelLogic.toggleRearWindDirection(BYDAutoAcDevice.AC_WINDMODE_FACE, WindDirectionPart.FOOT)
        )
        assertEquals(
            BYDAutoAcDevice.AC_WINDMODE_FOOT,
            AcPanelLogic.toggleRearWindDirection(BYDAutoAcDevice.AC_WINDMODE_FACEFOOT, WindDirectionPart.FACE)
        )
        // Refuses turning off last direction
        assertEquals(
            BYDAutoAcDevice.AC_WINDMODE_FOOT,
            AcPanelLogic.toggleRearWindDirection(BYDAutoAcDevice.AC_WINDMODE_FOOT, WindDirectionPart.FOOT)
        )
        // Defrost ignored on rear
        assertEquals(
            BYDAutoAcDevice.AC_WINDMODE_FACE,
            AcPanelLogic.toggleRearWindDirection(BYDAutoAcDevice.AC_WINDMODE_FACE, WindDirectionPart.DEFROST)
        )
    }

    @Test
    fun `temperature clamping stepping and formatting`() {
        assertEquals(17, AcPanelLogic.clampTemp(10))
        assertEquals(33, AcPanelLogic.clampTemp(40))
        assertEquals(25, AcPanelLogic.stepTemp(24, 1))
        assertEquals(24, AcPanelLogic.stepTemp(-1, 1, fallback = 23))
        assertEquals(17, AcPanelLogic.stepTemp(17, -1))
        assertEquals(33, AcPanelLogic.stepTemp(33, 1))

        assertEquals("--", AcPanelLogic.formatTempMain(-1))
        assertEquals("LO", AcPanelLogic.formatTempMain(17))
        assertEquals("HI", AcPanelLogic.formatTempMain(33))
        assertEquals("26", AcPanelLogic.formatTempMain(26))

        assertEquals("27", AcPanelLogic.formatTempNeighbor(26, 1))
        assertEquals("25", AcPanelLogic.formatTempNeighbor(26, -1))
        assertEquals("LO", AcPanelLogic.formatTempNeighbor(18, -1))
        assertEquals("HI", AcPanelLogic.formatTempNeighbor(32, 1))
        assertEquals("", AcPanelLogic.formatTempNeighbor(17, -1))
        assertEquals("", AcPanelLogic.formatTempNeighbor(33, 1))
        assertEquals("", AcPanelLogic.formatTempNeighbor(-1, 1))
    }

    @Test
    fun `pm25 quality text and color handle sdk level and fallback`() {
        assertEquals("优", AcPanelLogic.pm25QualityText(BYDAutoPM2p5Device.LEVEL_EXCELLENT, 120))
        assertEquals("良", AcPanelLogic.pm25QualityText(BYDAutoPM2p5Device.LEVEL_GOOD, 0))
        assertEquals("重度", AcPanelLogic.pm25QualityText(BYDAutoPM2p5Device.LEVEL_HEAVY, 0))
        assertEquals("优", AcPanelLogic.pm25QualityText(0, 21))
        assertEquals("良", AcPanelLogic.pm25QualityText(-1, 60))
        assertEquals("--", AcPanelLogic.pm25QualityText(-1, -1))
        assertEquals(0xFF34D399.toInt(), AcPanelLogic.pm25QualityColor(1, 20))
        assertEquals(0xFF90A4B8.toInt(), AcPanelLogic.pm25QualityColor(-1, -1))
    }

    @Test
    fun `resolveRearMaxWindLevel maps sdk max flag`() {
        assertEquals(4, AcPanelLogic.resolveRearMaxWindLevel(BYDAutoAcDevice.REAR_AC_MAX_WINDLEVEL_4))
        assertEquals(7, AcPanelLogic.resolveRearMaxWindLevel(BYDAutoAcDevice.REAR_AC_MAX_WINDLEVEL_7))
        assertEquals(7, AcPanelLogic.resolveRearMaxWindLevel(-1))
    }

    @Test
    fun `massage level and mode helpers coordinate transitions`() {
        assertEquals(
            BYDAutoSettingDevice.MASSAGE_MODE_CLOSE to BYDAutoSettingDevice.MASSAGE_LEVEL_OFF,
            AcPanelLogic.nextMassageOnLevelClick(BYDAutoSettingDevice.MASSAGE_MODE_PULSE, 0)
        )
        assertEquals(
            BYDAutoSettingDevice.MASSAGE_MODE_WAVE to BYDAutoSettingDevice.MASSAGE_LEVEL_2,
            AcPanelLogic.nextMassageOnLevelClick(BYDAutoSettingDevice.MASSAGE_MODE_CLOSE, 2)
        )
        assertEquals(
            BYDAutoSettingDevice.MASSAGE_MODE_SHOULDER to BYDAutoSettingDevice.MASSAGE_LEVEL_3,
            AcPanelLogic.nextMassageOnLevelClick(BYDAutoSettingDevice.MASSAGE_MODE_SHOULDER, 3)
        )
        assertEquals(
            BYDAutoSettingDevice.MASSAGE_MODE_WAIST to BYDAutoSettingDevice.MASSAGE_LEVEL_1,
            AcPanelLogic.nextMassageOnModeClick(0, BYDAutoSettingDevice.MASSAGE_MODE_WAIST)
        )
        assertEquals(
            BYDAutoSettingDevice.MASSAGE_MODE_STRETCH to BYDAutoSettingDevice.MASSAGE_LEVEL_3,
            AcPanelLogic.nextMassageOnModeClick(3, BYDAutoSettingDevice.MASSAGE_MODE_STRETCH)
        )
    }

    @Test
    fun `massage target resolver supports default on, relative levels, modes, and off`() {
        assertEquals(
            BYDAutoSettingDevice.MASSAGE_MODE_WAVE to BYDAutoSettingDevice.MASSAGE_LEVEL_1,
            AcPanelLogic.resolveMassageTarget(
                currentMode = BYDAutoSettingDevice.MASSAGE_MODE_CLOSE,
                currentLevel = BYDAutoSettingDevice.MASSAGE_LEVEL_OFF
            )
        )
        assertEquals(
            BYDAutoSettingDevice.MASSAGE_MODE_PULSE to BYDAutoSettingDevice.MASSAGE_LEVEL_3,
            AcPanelLogic.resolveMassageTarget(
                currentMode = BYDAutoSettingDevice.MASSAGE_MODE_PULSE,
                currentLevel = 2,
                levelDelta = 1
            )
        )
        assertEquals(
            BYDAutoSettingDevice.MASSAGE_MODE_CLOSE to BYDAutoSettingDevice.MASSAGE_LEVEL_OFF,
            AcPanelLogic.resolveMassageTarget(
                currentMode = BYDAutoSettingDevice.MASSAGE_MODE_WAVE,
                currentLevel = 1,
                levelDelta = -1
            )
        )
        assertEquals(
            BYDAutoSettingDevice.MASSAGE_MODE_SHOULDER to BYDAutoSettingDevice.MASSAGE_LEVEL_2,
            AcPanelLogic.resolveMassageTarget(
                currentMode = BYDAutoSettingDevice.MASSAGE_MODE_WAVE,
                currentLevel = 2,
                targetMode = BYDAutoSettingDevice.MASSAGE_MODE_SHOULDER
            )
        )
        assertEquals(
            BYDAutoSettingDevice.MASSAGE_MODE_WAIST to BYDAutoSettingDevice.MASSAGE_LEVEL_1,
            AcPanelLogic.resolveMassageTarget(
                currentMode = BYDAutoSettingDevice.MASSAGE_MODE_CLOSE,
                currentLevel = 0,
                targetMode = BYDAutoSettingDevice.MASSAGE_MODE_WAIST
            )
        )
        assertEquals(
            BYDAutoSettingDevice.MASSAGE_MODE_CLOSE to BYDAutoSettingDevice.MASSAGE_LEVEL_OFF,
            AcPanelLogic.resolveMassageTarget(
                currentMode = BYDAutoSettingDevice.MASSAGE_MODE_WAVE,
                currentLevel = 3,
                targetLevel = 0
            )
        )
    }

    @Test
    fun `shouldAcceptSeatHeatReadback guards against constant 1 readback`() {
        assertTrue(AcPanelLogic.shouldAcceptSeatHeatReadback(-1, BYDAutoSettingDevice.SEAT_STATE_OFF))
        assertFalse(AcPanelLogic.shouldAcceptSeatHeatReadback(BYDAutoSettingDevice.SEAT_STATE_HIGH, BYDAutoSettingDevice.SEAT_STATE_OFF))
        assertTrue(AcPanelLogic.shouldAcceptSeatHeatReadback(BYDAutoSettingDevice.SEAT_STATE_OFF, BYDAutoSettingDevice.SEAT_STATE_LOW))
        assertFalse(AcPanelLogic.shouldAcceptSeatHeatReadback(-1, -1))
    }

    @Test
    fun `auto hide delay is 5 seconds`() {
        assertEquals(5_000L, AcPanelLogic.AUTO_HIDE_DELAY_MS)
    }

    @Test
    fun `computeCardLayoutPx keeps compact card close above navigation`() {
        val layout = AcPanelLogic.computeCardLayoutPx(
            rootWidth = 1920,
            rootHeight = 720,
            navBarTopInRoot = 648,
            topGapPx = 14,
            bottomGapPx = 10
        )
        assertEquals(1459, layout.width)
        assertEquals(604, layout.height)
        assertEquals(34, layout.topMargin)

        val constrained = AcPanelLogic.computeCardLayoutPx(
            rootWidth = 1000,
            rootHeight = 400,
            navBarTopInRoot = 200,
            topGapPx = 14,
            bottomGapPx = 10
        )
        assertEquals(760, constrained.width)
        assertEquals(176, constrained.height)
        assertEquals(14, constrained.topMargin)
    }

    @Test
    fun `computeCardBottomMarginPx avoids double margin and handles immersive overlap`() {
        val gap = 30
        val navHeight = 180

        // Standard mode: WindowManager already excludes nav bar so overlay bottom == nav bar top
        assertEquals(
            gap,
            AcPanelLogic.computeCardBottomMarginPx(
                overlayBottomY = 1020,
                navBarTopY = 1020,
                navBarHeightPx = navHeight,
                gapPx = gap
            )
        )

        // Overlay ends above nav bar
        assertEquals(
            gap,
            AcPanelLogic.computeCardBottomMarginPx(
                overlayBottomY = 1000,
                navBarTopY = 1020,
                navBarHeightPx = navHeight,
                gapPx = gap
            )
        )

        // Immersive mode: overlay extends behind nav bar (partial overlap)
        assertEquals(
            90 + gap,
            AcPanelLogic.computeCardBottomMarginPx(
                overlayBottomY = 1110,
                navBarTopY = 1020,
                navBarHeightPx = navHeight,
                gapPx = gap
            )
        )

        // Immersive mode: overlap larger than navHeight is clamped to navHeight
        assertEquals(
            navHeight + gap,
            AcPanelLogic.computeCardBottomMarginPx(
                overlayBottomY = 1280,
                navBarTopY = 1020,
                navBarHeightPx = navHeight,
                gapPx = gap
            )
        )

        // Nav bar hidden / not attached
        assertEquals(
            gap,
            AcPanelLogic.computeCardBottomMarginPx(
                overlayBottomY = 1200,
                navBarTopY = null,
                navBarHeightPx = 0,
                gapPx = gap
            )
        )
    }
}
