package com.hubery.byd.auto.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleSystemInfoTest {

    @Test
    fun `maps bootloader lock and slot labels accurately`() {
        val unlocked = VehicleSystemSnapshot(
            dilinkVersion = "21.1.4.2406130.1",
            mcuVersion = "21.2.2.2405310.2",
            hardwareInfo = "V31.E34.00.32",
            socBoard = "SM6350",
            boardPlatform = "lito",
            bootloaderLocked = "0",
            vbmetaDeviceState = "unlocked",
            verifiedBootState = "orange",
            activeSlot = "_b",
            adbTcpPort = "5555",
            cryptoState = "unencrypted"
        )
        assertEquals("已解锁", unlocked.bootloaderStatusLabel())
        assertEquals("_b", unlocked.activeSlotLabel())

        val locked = unlocked.copy(bootloaderLocked = "1", activeSlot = "")
        assertEquals("已锁定", locked.bootloaderStatusLabel())
        assertEquals("单分区/未知", locked.activeSlotLabel())

        val unknown = unlocked.copy(bootloaderLocked = "")
        assertEquals("未知", unknown.bootloaderStatusLabel())
    }

    @Test
    fun `diagnostic lines include firmware and lock info without sensitive identifiers`() {
        val snapshot = VehicleSystemSnapshot(
            dilinkVersion = "21.1.4.2406130.1",
            mcuVersion = "21.2.2.2405310.2",
            hardwareInfo = "V31.E34.00.32",
            socBoard = "SM6350",
            boardPlatform = "lito",
            bootloaderLocked = "0",
            vbmetaDeviceState = "unlocked",
            verifiedBootState = "orange",
            activeSlot = "_b",
            adbTcpPort = "5555",
            cryptoState = "unencrypted"
        )
        val lines = snapshot.toDiagnosticLines()
        assertTrue(lines.contains("vehicle.dilinkVersion=21.1.4.2406130.1"))
        assertTrue(lines.contains("vehicle.bootloaderLocked=0"))
        assertTrue(lines.contains("vehicle.activeSlot=_b"))
        assertFalse(lines.any { it.contains("vin", ignoreCase = true) })
        assertFalse(lines.any { it.contains("imei", ignoreCase = true) })
        assertFalse(lines.any { it.contains("serial", ignoreCase = true) })
    }
}
