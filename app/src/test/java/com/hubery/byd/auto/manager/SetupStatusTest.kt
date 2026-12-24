package com.hubery.byd.auto.manager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupStatusTest {

    private fun status(
        adbConnected: Boolean = true,
        writeSecureSettings: Boolean = true,
        overlay: Boolean = true,
        accessibilityInSettings: Boolean = true,
        accessibilityRunning: Boolean = true,
        bluetoothLocation: Boolean = true,
        unknownInstall: Boolean = true
    ) = SetupStatus(
        adbConnected = adbConnected,
        adbPort = 5555,
        writeSecureSettings = writeSecureSettings,
        overlay = overlay,
        accessibilityInSettings = accessibilityInSettings,
        accessibilityRunning = accessibilityRunning,
        bluetoothLocation = bluetoothLocation,
        unknownInstall = unknownInstall
    )

    @Test
    fun `core ready only needs overlay accessibility and bluetooth`() {
        val status = status(
            adbConnected = false,
            writeSecureSettings = false,
            unknownInstall = false
        )

        assertTrue(status.coreReady)
        assertFalse(status.fullyReady)
    }

    @Test
    fun `accessibility running or in settings both count as ready`() {
        assertTrue(status(accessibilityRunning = false, accessibilityInSettings = true).accessibilityReady)
        assertTrue(status(accessibilityRunning = true, accessibilityInSettings = false).accessibilityReady)
        assertFalse(status(accessibilityRunning = false, accessibilityInSettings = false).accessibilityReady)
    }

    @Test
    fun `missing core items lists overlay accessibility and bluetooth`() {
        val status = status(
            overlay = false,
            accessibilityRunning = false,
            accessibilityInSettings = false,
            bluetoothLocation = false
        )

        assertEquals(
            listOf(SetupItem.OVERLAY, SetupItem.ACCESSIBILITY, SetupItem.BLUETOOTH),
            status.missingCoreItems
        )
        assertFalse(status.coreReady)
    }

    @Test
    fun `fully ready requires all advanced items`() {
        assertTrue(status().fullyReady)
        assertFalse(status(adbConnected = false).fullyReady)
        assertFalse(status(writeSecureSettings = false).fullyReady)
        assertFalse(status(unknownInstall = false).fullyReady)
    }

    @Test
    fun `missing items includes adb secure settings and unknown install`() {
        val status = status(
            adbConnected = false,
            writeSecureSettings = false,
            unknownInstall = false
        )

        assertEquals(
            listOf(SetupItem.ADB, SetupItem.SECURE_SETTINGS, SetupItem.UNKNOWN_INSTALL),
            status.missingItems
        )
    }
}
