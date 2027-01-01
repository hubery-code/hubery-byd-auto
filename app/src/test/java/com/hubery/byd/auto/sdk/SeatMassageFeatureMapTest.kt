package com.hubery.byd.auto.sdk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeatMassageFeatureMapTest {

    @Test
    fun `maps all four seats to factory feature ids`() {
        val seats = listOf(
            BYDAutoSettingDevice.SEAT_DRIVER,
            BYDAutoSettingDevice.SEAT_PASSENGER,
            BYDAutoSettingDevice.SEAT_REAR_LEFT,
            BYDAutoSettingDevice.SEAT_REAR_RIGHT
        )

        seats.forEach { seat ->
            assertEquals(true, SeatMassageFeatureMap.levelRead(seat)?.startsWith("SET_") == true)
            assertEquals(true, SeatMassageFeatureMap.levelWrite(seat)?.startsWith("SET_") == true)
            assertEquals(true, SeatMassageFeatureMap.modeRead(seat)?.startsWith("SET_") == true)
            assertEquals(true, SeatMassageFeatureMap.modeWrite(seat)?.startsWith("SET_") == true)
        }

        assertEquals(
            "SET_FRONT_LEFT_SEAT_MASSAGE_LEVEL",
            SeatMassageFeatureMap.levelRead(BYDAutoSettingDevice.SEAT_DRIVER)
        )
        assertEquals(
            "SET_MAIN_DRIVING_SEAT_MASSAGE_WORK_INTENSUTY_SET",
            SeatMassageFeatureMap.levelWrite(BYDAutoSettingDevice.SEAT_DRIVER)
        )
        assertEquals(
            "SET_FRONT_LEFT_SEAT_MASSAGE_MODE",
            SeatMassageFeatureMap.modeRead(BYDAutoSettingDevice.SEAT_DRIVER)
        )
        assertEquals(
            "SET_MAIN_DRIVER_SEAT_MASSAGE_WORKING_MODE_SET",
            SeatMassageFeatureMap.modeWrite(BYDAutoSettingDevice.SEAT_DRIVER)
        )
    }

    @Test
    fun `rejects unknown seat areas`() {
        assertNull(SeatMassageFeatureMap.levelRead(99))
        assertNull(SeatMassageFeatureMap.levelWrite(99))
        assertNull(SeatMassageFeatureMap.modeRead(99))
        assertNull(SeatMassageFeatureMap.modeWrite(99))
    }
}
