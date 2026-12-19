package com.hubery.byd.auto.manager

import org.junit.Assert.assertEquals
import org.junit.Test

class CarMediaControllerTest {

    @Test
    fun `computes default 10 percent volume step`() {
        assertEquals(13, CarMediaController.computeTargetVolume(current = 10, min = 0, max = 30, isIncrease = true, step = null))
        assertEquals(7, CarMediaController.computeTargetVolume(current = 10, min = 0, max = 30, isIncrease = false, step = null))
        assertEquals(1, CarMediaController.computeTargetVolume(current = 0, min = 0, max = 5, isIncrease = true, step = null))
    }

    @Test
    fun `computes explicit clamped step and respects min max bounds`() {
        assertEquals(12, CarMediaController.computeTargetVolume(current = 10, min = 0, max = 30, isIncrease = true, step = 2))
        assertEquals(20, CarMediaController.computeTargetVolume(current = 10, min = 0, max = 30, isIncrease = true, step = 99))
        assertEquals(30, CarMediaController.computeTargetVolume(current = 29, min = 0, max = 30, isIncrease = true, step = 5))
        assertEquals(2, CarMediaController.computeTargetVolume(current = 3, min = 2, max = 30, isIncrease = false, step = 5))
    }

    @Test
    fun `computes volume from clamped percentage`() {
        assertEquals(0, CarMediaController.computePercentVolume(min = 0, max = 30, percent = -10))
        assertEquals(15, CarMediaController.computePercentVolume(min = 0, max = 30, percent = 50))
        assertEquals(30, CarMediaController.computePercentVolume(min = 0, max = 30, percent = 120))
        assertEquals(20, CarMediaController.computePercentVolume(min = 10, max = 30, percent = 50))
    }
}
