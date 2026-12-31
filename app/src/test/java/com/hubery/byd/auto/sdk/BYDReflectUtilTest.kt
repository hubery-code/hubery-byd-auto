package com.hubery.byd.auto.sdk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BYDReflectUtilTest {

    private class FakeDevice {
        fun value(): Int = 7
        fun add(a: Int, b: Int): Int = a + b
        fun sum(a: Int, b: Int, c: Int): Int = a + b + c
        fun sum4(a: Int, b: Int, c: Int, d: Int): Int = a + b + c + d
        fun sum5(a: Int, b: Int, c: Int, d: Int, e: Int): Int = a + b + c + d + e
        fun negativeValue(): Int = -10
        fun minusOne(): Int = -1
        fun label(): String = "byd"
        fun writeWithoutArgs() {
            written = 9
        }

        companion object {
            var written = -1
        }
    }

    private interface FakeListener

    private class FakeTarget {
        var registered: FakeListener? = null
        fun registerListener(listener: FakeListener) {
            registered = listener
        }
    }

    @Test
    fun `invokes all supported int overloads without changing arguments`() {
        val device = FakeDevice()
        assertEquals(7, BYDReflectUtil.callIntMethod(device, "value"))
        assertEquals(5, BYDReflectUtil.callIntMethod(device, "add", 2, 3))
        assertEquals(6, BYDReflectUtil.callIntMethod(device, "sum", 1, 2, 3))
        assertEquals(10, BYDReflectUtil.callIntMethod(device, "sum4", 1, 2, 3, 4))
    }

    @Test
    fun `invokes object and void methods`() {
        val device = FakeDevice()
        assertEquals("byd", BYDReflectUtil.callObjectMethod(device, "label"))
        BYDReflectUtil.callVoidMethod(device, "writeWithoutArgs")
        assertEquals(9, FakeDevice.written)
    }

    @Test
    fun `registers listener with exact proxy type`() {
        val target = FakeTarget()
        val listener = object : FakeListener {}
        assertTrue(BYDReflectUtil.registerListener(target, listener, FakeListener::class.java.name))
        assertEquals(listener, target.registered)
    }

    @Test
    fun `prefers framework BYD namespace for legacy wrapper class names`() {
        assertEquals(
            listOf(
                "android.hardware.bydauto.ac.BYDAutoAcDevice",
                "bydservice.android.hardware.bydauto.ac.BYDAutoAcDevice"
            ),
            BYDReflectUtil.deviceClassCandidates(
                "bydservice.android.hardware.bydauto.ac.BYDAutoAcDevice"
            )
        )
    }

    @Test
    fun `keeps framework BYD namespace first when it is already requested`() {
        assertEquals(
            listOf(
                "android.hardware.bydauto.bodywork.BYDAutoBodyworkDevice",
                "bydservice.android.hardware.bydauto.bodywork.BYDAutoBodyworkDevice"
            ),
            BYDReflectUtil.deviceClassCandidates(
                "android.hardware.bydauto.bodywork.BYDAutoBodyworkDevice"
            )
        )
    }

    @Test
    fun `does not add a fallback for unrelated class names`() {
        assertEquals(
            listOf("example.Device"),
            BYDReflectUtil.deviceClassCandidates("example.Device")
        )
    }

    @Test
    fun `finds primitive overload for boxed arguments`() {
        val method = BYDReflectUtil.findMethod(
            FakeDevice::class.java,
            "add",
            arrayOf<Any?>(2, 3)
        )
        assertEquals("add", method?.name)
        assertEquals(5, method?.invoke(FakeDevice(), 2, 3))
    }

    @Test
    fun `vararg int call supports more than four arguments`() {
        assertEquals(
            15,
            BYDReflectUtil.callIntMethod(FakeDevice(), "sum5", 1, 2, 3, 4, 5)
        )
    }

    @Test
    fun `callIntMethodOrNull preserves negative values and returns null for missing method`() {
        val device = FakeDevice()
        assertEquals(-10, BYDReflectUtil.callIntMethodOrNull(device, "negativeValue"))
        assertEquals(-1, BYDReflectUtil.callIntMethodOrNull(device, "minusOne"))
        assertNull(BYDReflectUtil.callIntMethodOrNull(device, "doesNotExist"))
        assertNull(BYDReflectUtil.callIntMethodOrNull(null, "value"))
    }

    @Test
    fun `vararg spread works across zero to five arguments`() {
        val device = FakeDevice()
        assertEquals(7, BYDReflectUtil.callIntMethod(device, "value", *intArrayOf()))
        assertEquals(5, BYDReflectUtil.callIntMethod(device, "add", *intArrayOf(2, 3)))
        assertEquals(6, BYDReflectUtil.callIntMethod(device, "sum", *intArrayOf(1, 2, 3)))
        assertEquals(10, BYDReflectUtil.callIntMethod(device, "sum4", *intArrayOf(1, 2, 3, 4)))
        assertEquals(15, BYDReflectUtil.callIntMethod(device, "sum5", *intArrayOf(1, 2, 3, 4, 5)))
    }
}
