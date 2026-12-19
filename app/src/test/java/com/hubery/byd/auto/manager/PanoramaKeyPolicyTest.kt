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

    @Test
    fun acVolumeBridgeDeduplicatesAliasedStreamBurstWhenSystemArrivesBeforeMusic() {
        val initial = PanoramaKeyPolicy.AcVolumeBurstState()

        val stream1Decision = PanoramaKeyPolicy.evaluateAcVolumeChange(
            streamType = 1,
            newVolume = 6,
            previousVolume = 5,
            baselineVolume = 5,
            now = 1_000L,
            burstState = initial
        )
        assertTrue(stream1Decision.shouldTriggerAc)
        assertTrue(stream1Decision.volumeIncreased)
        assertEquals(5, stream1Decision.restoreTargetVolume)

        val stream3Decision = PanoramaKeyPolicy.evaluateAcVolumeChange(
            streamType = 3,
            newVolume = 11,
            previousVolume = 10,
            baselineVolume = 10,
            now = 1_004L,
            burstState = stream1Decision.nextBurstState
        )
        assertFalse(stream3Decision.shouldTriggerAc)
        assertEquals(10, stream3Decision.restoreTargetVolume)

        val echo1 = PanoramaKeyPolicy.evaluateAcVolumeChange(
            streamType = 1,
            newVolume = 5,
            previousVolume = 6,
            baselineVolume = 5,
            now = 1_015L,
            burstState = stream3Decision.nextBurstState
        )
        assertFalse(echo1.shouldTriggerAc)
        assertNull(echo1.restoreTargetVolume)

        val echo3 = PanoramaKeyPolicy.evaluateAcVolumeChange(
            streamType = 3,
            newVolume = 10,
            previousVolume = 11,
            baselineVolume = 10,
            now = 1_020L,
            burstState = echo1.nextBurstState
        )
        assertFalse(echo3.shouldTriggerAc)
        assertNull(echo3.restoreTargetVolume)
    }

    @Test
    fun acVolumeBridgeHandlesNonMusicStreamAlone() {
        val decision = PanoramaKeyPolicy.evaluateAcVolumeChange(
            streamType = 11,
            newVolume = 4,
            previousVolume = 5,
            baselineVolume = 5,
            now = 2_000L,
            burstState = PanoramaKeyPolicy.AcVolumeBurstState()
        )
        assertTrue(decision.shouldTriggerAc)
        assertFalse(decision.volumeIncreased)
        assertEquals(5, decision.restoreTargetVolume)
    }

    @Test
    fun acVolumeBridgeSupportsRapidConsecutivePressesWithoutVolumeDrift() {
        val first = PanoramaKeyPolicy.evaluateAcVolumeChange(
            streamType = 3,
            newVolume = 11,
            previousVolume = 10,
            baselineVolume = 10,
            now = 3_000L,
            burstState = PanoramaKeyPolicy.AcVolumeBurstState()
        )
        assertTrue(first.shouldTriggerAc)
        assertTrue(first.volumeIncreased)
        assertEquals(10, first.restoreTargetVolume)

        val second = PanoramaKeyPolicy.evaluateAcVolumeChange(
            streamType = 3,
            newVolume = 12,
            previousVolume = 11,
            baselineVolume = 10,
            now = 3_100L,
            burstState = first.nextBurstState
        )
        assertTrue(second.shouldTriggerAc)
        assertTrue(second.volumeIncreased)
        assertEquals(10, second.restoreTargetVolume)
    }

    @Test
    fun acVolumeBridgeSupportsOppositeDirectionImmediately() {
        val up = PanoramaKeyPolicy.evaluateAcVolumeChange(
            streamType = 3,
            newVolume = 11,
            previousVolume = 10,
            baselineVolume = 10,
            now = 4_000L,
            burstState = PanoramaKeyPolicy.AcVolumeBurstState()
        )
        assertTrue(up.shouldTriggerAc)
        assertTrue(up.volumeIncreased)

        val down = PanoramaKeyPolicy.evaluateAcVolumeChange(
            streamType = 3,
            newVolume = 9,
            previousVolume = 10,
            baselineVolume = 10,
            now = 4_040L,
            burstState = up.nextBurstState
        )
        assertTrue(down.shouldTriggerAc)
        assertFalse(down.volumeIncreased)
        assertEquals(10, down.restoreTargetVolume)
    }

    @Test
    fun acVolumeBridgeFallsBackToPreviousAndRejectsMissingVolumes() {
        val fallbackDecision = PanoramaKeyPolicy.evaluateAcVolumeChange(
            streamType = 2,
            newVolume = 7,
            previousVolume = 6,
            baselineVolume = null,
            now = 5_000L,
            burstState = PanoramaKeyPolicy.AcVolumeBurstState()
        )
        assertTrue(fallbackDecision.shouldTriggerAc)
        assertTrue(fallbackDecision.volumeIncreased)
        assertEquals(6, fallbackDecision.restoreTargetVolume)

        val missingDecision = PanoramaKeyPolicy.evaluateAcVolumeChange(
            streamType = 2,
            newVolume = 7,
            previousVolume = null,
            baselineVolume = null,
            now = 5_010L,
            burstState = fallbackDecision.nextBurstState
        )
        assertFalse(missingDecision.shouldTriggerAc)
        assertNull(missingDecision.restoreTargetVolume)
    }
}
