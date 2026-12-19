package com.hubery.byd.auto.sdk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BYDReflectUtilTest {

    private class FakeDevice {
        fun value(): Int = 7
        fun add(a: Int, b: Int): Int = a + b
        fun sum(a: Int, b: Int, c: Int): Int = a + b + c
        fun sum4(a: Int, b: Int, c: Int, d: Int): Int = a + b + c + d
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
}
