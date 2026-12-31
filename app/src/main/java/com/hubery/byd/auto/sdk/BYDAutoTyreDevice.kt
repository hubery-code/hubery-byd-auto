package com.hubery.byd.auto.sdk

import android.content.Context
import com.hubery.byd.auto.util.FileLogger

class BYDAutoTyreDevice(context: Context) {

    private val appContext = context.applicationContext
    private val mDevice: Any? = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME)
    val isAvailable: Boolean
        get() = mDevice != null || BYDAutoManagerCompat.isAvailable(appContext)

    init {
        FileLogger.d(TAG, "BYDAutoTyreDevice available=$isAvailable")
    }

    /**
     * 获取胎压值
     * @param index 轮胎序号
     */
    fun getTyrePressureValue(index: Int): Int {
        mDevice?.let {
            val result = BYDReflectUtil.callIntMethod(it, "getTyrePressureValue", index)
            if (result >= 0) return result
        }
        val (name, fallback) = when (index) {
            TYRE_LEFT_FRONT -> "TYRE_PRESSURE_VALUE_LEFT_FRONT" to BYDAutoManagerCompat.TYRE_PRESSURE_VALUE_LEFT_FRONT
            TYRE_RIGHT_FRONT -> "TYRE_PRESSURE_VALUE_RIGHT_FRONT" to BYDAutoManagerCompat.TYRE_PRESSURE_VALUE_RIGHT_FRONT
            TYRE_LEFT_REAR -> "TYRE_PRESSURE_VALUE_LEFT_REAR" to BYDAutoManagerCompat.TYRE_PRESSURE_VALUE_LEFT_REAR
            TYRE_RIGHT_REAR -> "TYRE_PRESSURE_VALUE_RIGHT_REAR" to BYDAutoManagerCompat.TYRE_PRESSURE_VALUE_RIGHT_REAR
            else -> return -1
        }
        return BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_TYRE, name, fallback)
    }

    companion object {
        private const val TAG = "BYDAutoTyreDevice"
        private const val CLASS_NAME = "bydservice.android.hardware.bydauto.tyre.BYDAutoTyreDevice"

        const val TYRE_LEFT_FRONT = 1
        const val TYRE_RIGHT_FRONT = 2
        const val TYRE_LEFT_REAR = 3
        const val TYRE_RIGHT_REAR = 4
    }
}
