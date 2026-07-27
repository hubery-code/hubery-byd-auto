package com.hubery.byd.auto.sdk

import android.content.Context
import com.hubery.byd.auto.util.FileLogger

class BYDAutoLightDevice(context: Context) {

    private val mDevice: Any? = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME)
    val isAvailable: Boolean = mDevice != null

    init {
        FileLogger.d(TAG, "BYDAutoLightDevice available=$isAvailable")
    }

    /**
     * 设置日间行车灯状态
     * @param state 状态
     */
    fun setDayTimeLightState(state: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "setDayTimeLightState", state)
    }

    /**
     * 获取日间行车灯状态
     */
    fun getDayTimeLightState(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getDayTimeLightState")
    }

    companion object {
        private const val TAG = "BYDAutoLightDevice"
        private const val CLASS_NAME = "bydservice.android.hardware.bydauto.light.BYDAutoLightDevice"
    }
}
