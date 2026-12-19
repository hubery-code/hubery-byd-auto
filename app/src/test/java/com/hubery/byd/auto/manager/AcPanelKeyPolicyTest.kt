package com.hubery.byd.auto.manager

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AcPanelKeyPolicyTest {

    @Test
    fun `up and down keys control temperature`() {
        assertEquals(AcPanelKeyPolicy.Action.TEMP_UP, AcPanelKeyPolicy.actionFor(KeyEvent.KEYCODE_DPAD_UP))
        assertEquals(AcPanelKeyPolicy.Action.TEMP_UP, AcPanelKeyPolicy.actionFor(296))

        assertEquals(AcPanelKeyPolicy.Action.TEMP_DOWN, AcPanelKeyPolicy.actionFor(KeyEvent.KEYCODE_DPAD_DOWN))
        assertEquals(AcPanelKeyPolicy.Action.TEMP_DOWN, AcPanelKeyPolicy.actionFor(295))
    }

    @Test
    fun `left and right keys control fan speed`() {
        assertEquals(AcPanelKeyPolicy.Action.FAN_DOWN, AcPanelKeyPolicy.actionFor(KeyEvent.KEYCODE_DPAD_LEFT))
        assertEquals(AcPanelKeyPolicy.Action.FAN_DOWN, AcPanelKeyPolicy.actionFor(KeyEvent.KEYCODE_MEDIA_PREVIOUS))
        assertEquals(AcPanelKeyPolicy.Action.FAN_DOWN, AcPanelKeyPolicy.actionFor(297))

        assertEquals(AcPanelKeyPolicy.Action.FAN_UP, AcPanelKeyPolicy.actionFor(KeyEvent.KEYCODE_DPAD_RIGHT))
        assertEquals(AcPanelKeyPolicy.Action.FAN_UP, AcPanelKeyPolicy.actionFor(KeyEvent.KEYCODE_MEDIA_NEXT))
        assertEquals(AcPanelKeyPolicy.Action.FAN_UP, AcPanelKeyPolicy.actionFor(298))
    }

    @Test
    fun `volume keys are handled separately from directional key mapping`() {
        assertNull(AcPanelKeyPolicy.actionFor(KeyEvent.KEYCODE_VOLUME_UP))
        assertNull(AcPanelKeyPolicy.actionFor(KeyEvent.KEYCODE_VOLUME_DOWN))
        assertEquals(1, AcPanelKeyPolicy.volumeTemperatureDelta(KeyEvent.KEYCODE_VOLUME_UP))
        assertEquals(-1, AcPanelKeyPolicy.volumeTemperatureDelta(KeyEvent.KEYCODE_VOLUME_DOWN))
        assertNull(AcPanelKeyPolicy.volumeTemperatureDelta(KeyEvent.KEYCODE_DPAD_UP))
    }

    @Test
    fun `temperature action classifier excludes fan actions`() {
        assertTrue(AcPanelKeyPolicy.isTemperatureAction(AcPanelKeyPolicy.Action.TEMP_UP))
        assertTrue(AcPanelKeyPolicy.isTemperatureAction(AcPanelKeyPolicy.Action.TEMP_DOWN))
        assertFalse(AcPanelKeyPolicy.isTemperatureAction(AcPanelKeyPolicy.Action.FAN_UP))
        assertFalse(AcPanelKeyPolicy.isTemperatureAction(AcPanelKeyPolicy.Action.FAN_DOWN))
    }

    @Test
    fun `volume change bridge ignores duplicates from a recent directional key`() {
        assertFalse(AcPanelKeyPolicy.shouldHandleVolumeChange(now = 10_000L, lastTempKeyEventAt = 9_900L))
        assertTrue(AcPanelKeyPolicy.shouldHandleVolumeChange(now = 10_200L, lastTempKeyEventAt = 9_900L))
        assertTrue(AcPanelKeyPolicy.shouldHandleVolumeChange(now = 10_000L, lastTempKeyEventAt = 0L))
    }

    @Test
    fun `unrelated keys are not handled`() {
        assertNull(AcPanelKeyPolicy.actionFor(KeyEvent.KEYCODE_ENTER))
        assertNull(AcPanelKeyPolicy.actionFor(KeyEvent.KEYCODE_BACK))
    }
}
