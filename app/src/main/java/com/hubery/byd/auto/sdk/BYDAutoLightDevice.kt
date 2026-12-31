package com.hubery.byd.auto.sdk

import android.content.Context
import com.hubery.byd.auto.util.FileLogger

class BYDAutoLightDevice(context: Context) {

    private val appContext = context.applicationContext
    private val mDevice: Any? = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME)
    val isAvailable: Boolean
        get() = mDevice != null || BYDAutoManagerCompat.isAvailable(appContext)

    init {
        FileLogger.d(TAG, "BYDAutoLightDevice available=$isAvailable")
    }

    private fun callWithFallback(method: String, vararg args: Int, fallback: () -> Int): Int {
        mDevice?.let {
            val result = BYDReflectUtil.callIntMethod(it, method, *args)
            if (result >= 0) return result
        }
        return fallback()
    }

    /**
     * 设置日间行车灯状态
     * @param state 状态
     */
    fun setDayTimeLightState(state: Int): Int {
        return callWithFallback("setDayTimeLightState", state) {
            BYDAutoManagerCompat.setInt(appContext, BYDAutoManagerCompat.DEVICE_LIGHT, "LIGHT_DAY_RUNNING_LIGHT_AUTO_STATE_SET", BYDAutoManagerCompat.LIGHT_DAY_RUNNING_LIGHT_AUTO_STATE_SET, state)
        }
    }

    /**
     * 获取日间行车灯状态
     */
    fun getDayTimeLightState(): Int {
        return callWithFallback("getDayTimeLightState") {
            BYDAutoManagerCompat.getInt(
                appContext,
                BYDAutoManagerCompat.DEVICE_LIGHT,
                "LIGHT_DAY_RUNNING_LIGHT_AUTO_STATE",
                BYDAutoManagerCompat.LIGHT_DAY_RUNNING_LIGHT_AUTO_STATE
            )
        }
    }

    fun getLightStatus(): Int {
        mDevice?.let {
            val result = BYDReflectUtil.callIntMethod(it, "getLightStatus")
            if (result >= 0) return result
        }
        return -1
    }

    companion object {
        private const val TAG = "BYDAutoLightDevice"
        private const val CLASS_NAME = "bydservice.android.hardware.bydauto.light.BYDAutoLightDevice"
    }
}
