package com.hubery.byd.auto.sdk

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BYDEventListenerTest {

    private data class Captured(
        val deviceType: Int,
        val eventType: Int,
        val value: Int,
        val doubleValue: Double,
        val bufferData: ByteArray?,
        val data: Any?
    )

    private class FakeEvent(
        private val deviceType: Int,
        private val eventType: Int,
        private val value: Int,
        private val doubleValue: Double,
        private val bufferData: ByteArray?,
        private val data: Any?
    ) {
        fun getDeviceType(): Int = deviceType
        fun getEventType(): Int = eventType
        fun getValue(): Int = value
        fun getDoubleValue(): Double = doubleValue
        fun getBufferData(): ByteArray? = bufferData
        fun getData(): Any? = data
    }

    @Test
    fun `parses event through cached accessors`() {
        var captured: Captured? = null
        val callback = object : BYDEventListener.OnBYDEventCallback {
            override fun onDataChanged(
                deviceType: Int,
                eventType: Int,
                value: Int,
                doubleValue: Double,
                bufData: ByteArray?,
                data: Any?
            ) {
                captured = Captured(deviceType, eventType, value, doubleValue, bufData, data)
            }

            override fun onError(code: Int, msg: String) = Unit
        }
        val event = FakeEvent(1, 42, 9, 1.5, byteArrayOf(1, 2), "payload")
        val method = BYDEventListener.OnBYDEventCallback::class.java.getMethod(
            "onDataChanged",
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            Double::class.javaPrimitiveType,
            ByteArray::class.java,
            Any::class.java
        )

        BYDEventListener(callback).invoke(Any(), method, arrayOf(event))

        val actual = checkNotNull(captured)
        assertEquals(1, actual.deviceType)
        assertEquals(42, actual.eventType)
        assertEquals(9, actual.value)
        assertEquals(1.5, actual.doubleValue, 0.0)
        assertTrue(actual.bufferData.contentEquals(byteArrayOf(1, 2)))
        assertEquals("payload", actual.data)
    }
}
