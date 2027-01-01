package com.hubery.byd.auto.sdk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class BYDAutoManagerCompatTest {

    private class FakeManager {
        var lastValues: IntArray? = null
        var callCount: Int = 0

        fun setInt(deviceType: Int, featureId: Int, value: Int): Int {
            callCount++
            lastValues = intArrayOf(deviceType, featureId, value)
            return 0
        }

        fun getInt(deviceType: Int, featureId: Int): Int {
            callCount++
            return deviceType + featureId
        }

        fun setIntArray(deviceType: Int, featureIds: IntArray, values: IntArray): Int {
            callCount++
            lastValues = intArrayOf(deviceType) + featureIds + values
            return 0
        }

        fun setBooleanOk(value: Int): Boolean {
            callCount++
            return value == 1
        }

        fun setVoid(value: Int) {
            callCount++
            lastValues = intArrayOf(value)
        }

        fun setDenied(value: Int): Int {
            throw SecurityException("denied for $value")
        }
    }

    @Before
    fun setUp() {
        BYDAutoManagerCompat.resetCacheForTest()
        BYDPermissionState.clear()
    }

    @Test
    fun `invokes manager methods with boxed primitive arguments`() {
        val manager = FakeManager()
        val result = BYDAutoManagerCompat.invoke(manager, "setInt", 1000, 501219364, 1)
        assertEquals(0, result)
        assertEquals(listOf(1000, 501219364, 1), manager.lastValues?.toList())
    }

    @Test
    fun `invokes manager array methods without changing order`() {
        val manager = FakeManager()
        val result = BYDAutoManagerCompat.invoke(
            manager,
            "setIntArray",
            1001,
            intArrayOf(1, 2, 3, 4),
            intArrayOf(5, 6, 7, 8)
        )
        assertEquals(0, result)
        assertEquals(listOf(1001, 1, 2, 3, 4, 5, 6, 7, 8), manager.lastValues?.toList())
    }

    @Test
    fun `invokeSetter handles int, boolean, and void return types`() {
        val manager = FakeManager()
        assertEquals(0, BYDAutoManagerCompat.invokeSetter(manager, "setInt", 1000, 501219364, 1))
        assertEquals(0, BYDAutoManagerCompat.invokeSetter(manager, "setBooleanOk", 1))
        assertEquals(-1, BYDAutoManagerCompat.invokeSetter(manager, "setBooleanOk", 0))
        assertEquals(0, BYDAutoManagerCompat.invokeSetter(manager, "setVoid", 42))
        assertEquals(listOf(42), manager.lastValues?.toList())
    }

    @Test
    fun `isSdkErrorCode detects only BYD error sentinel range`() {
        assertTrue(BYDAutoManagerCompat.isSdkErrorCode(-2147482648))
        assertTrue(BYDAutoManagerCompat.isSdkErrorCode(-2147482645))
        assertTrue(BYDAutoManagerCompat.isSdkErrorCode(-2147482644))
        assertFalse(BYDAutoManagerCompat.isSdkErrorCode(-40))
        assertFalse(BYDAutoManagerCompat.isSdkErrorCode(-1))
        assertFalse(BYDAutoManagerCompat.isSdkErrorCode(0))
        assertFalse(BYDAutoManagerCompat.isSdkErrorCode(25))
    }

    @Test
    fun `zero feature id is rejected without calling manager`() {
        val manager = FakeManager()
        assertEquals(-1, BYDAutoManagerCompat.getIntWithId(manager, 1000, 0))
        assertEquals(-1, BYDAutoManagerCompat.setIntWithId(manager, 1000, 0, 1))
        assertEquals(0, manager.callCount)
        assertEquals(1005, BYDAutoManagerCompat.getIntWithId(manager, 1000, 5))
        assertEquals(1, manager.callCount)
    }

    @Test
    fun `feature id resolver falls back when framework field is absent`() {
        assertEquals(123, BYDAutoManagerCompat.resolveFeatureId("__MISSING_TEST_FEATURE__", 123))
    }

    @Test
    fun `security exception marks permission denied`() {
        val manager = FakeManager()
        assertFalse(BYDPermissionState.isDenied)
        assertEquals(-1, BYDAutoManagerCompat.invokeSetter(manager, "setDenied", 1))
        assertTrue(BYDPermissionState.isDenied)
        BYDPermissionState.clear()
    }
}
