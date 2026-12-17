package com.hubery.byd.auto.manager

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PanoramaKeyPolicyTest {
    @Test
    fun steeringWheelKeysKeepControllingPanorama() {
        assertEquals(3001, PanoramaKeyPolicy.uiKeyFor("simulate-keys", KeyEvent.KEYCODE_VOLUME_UP))
        assertEquals(3002, PanoramaKeyPolicy.uiKeyFor("simulate-keys", KeyEvent.KEYCODE_VOLUME_DOWN))
        assertEquals(3003, PanoramaKeyPolicy.uiKeyFor("simulate-keys", KeyEvent.KEYCODE_MEDIA_PREVIOUS))
        assertEquals(3004, PanoramaKeyPolicy.uiKeyFor("simulate-keys", KeyEvent.KEYCODE_MEDIA_NEXT))
        assertEquals(3001, PanoramaKeyPolicy.uiKeyFor("simulate-keys", KeyEvent.KEYCODE_DPAD_UP))
    }

    @Test
    fun externalBluetoothKeysBypassPanorama() {
        val externalNames = listOf(
            "Consumer Control",
            "Bluetooth Remote",
            "yupeng_android",
            "Wireless Controller"
        )
        val overlappingKeys = listOf(
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT
        )

        externalNames.forEach { deviceName ->
            overlappingKeys.forEach { keyCode ->
                assertNull(
                    "$deviceName key $keyCode must reach BluetoothKeyManager",
                    PanoramaKeyPolicy.uiKeyFor(deviceName, keyCode)
                )
            }
        }
    }

    @Test
    fun mappedUnknownDeviceAlsoBypassesPanorama() {
        assertNull(
            PanoramaKeyPolicy.uiKeyFor(
                deviceName = "My Remote",
                keyCode = KeyEvent.KEYCODE_MEDIA_NEXT,
                hasMapping = true
            )
        )
        assertEquals(
            3004,
            PanoramaKeyPolicy.uiKeyFor(
                deviceName = "My Remote",
                keyCode = KeyEvent.KEYCODE_MEDIA_NEXT,
                hasMapping = false
            )
        )
    }

    @Test
    fun steeringWheelMappingDoesNotDisablePanoramaControl() {
        assertEquals(
            3001,
            PanoramaKeyPolicy.uiKeyFor(
                deviceName = "simulate-keys",
                keyCode = KeyEvent.KEYCODE_VOLUME_UP,
                hasMapping = true
            )
        )
    }

    @Test
    fun externalVolumeKeySuppressesVolumeBridgeTemporarily() {
        assertTrue(PanoramaKeyPolicy.shouldIgnoreVolumeBridge(now = 10_000L, lastExternalVolumeKeyAt = 9_800L))
        assertFalse(PanoramaKeyPolicy.shouldIgnoreVolumeBridge(now = 10_000L, lastExternalVolumeKeyAt = 9_499L))
        assertFalse(PanoramaKeyPolicy.shouldIgnoreVolumeBridge(now = 10_000L, lastExternalVolumeKeyAt = 0L))
    }

    @Test
    fun previousVolumeFallsBackToCachedAndPanelBaseline() {
        assertEquals(7, PanoramaKeyPolicy.resolvePreviousVolume(previousExtra = 7, lastKnown = 6, baseline = 5))
        assertEquals(6, PanoramaKeyPolicy.resolvePreviousVolume(previousExtra = -1, lastKnown = 6, baseline = 5))
        assertEquals(5, PanoramaKeyPolicy.resolvePreviousVolume(previousExtra = -1, lastKnown = null, baseline = 5))
        assertNull(PanoramaKeyPolicy.resolvePreviousVolume(previousExtra = -1, lastKnown = null, baseline = null))
    }

    @Test
    fun deviceClassificationMatchesBindingUi() {
        assertFalse(KeyDeviceClassifier.isExternalDevice("simulate-keys"))
        assertFalse(KeyDeviceClassifier.isExternalDevice(null))
        assertTrue(KeyDeviceClassifier.isExternalDevice("Bluetooth Consumer Control"))
        assertTrue(KeyDeviceClassifier.shouldBypassPanorama("My Remote", hasMapping = true))
        assertFalse(KeyDeviceClassifier.shouldBypassPanorama("simulate-keys", hasMapping = true))
    }
}
