package com.hubery.byd.auto.sdk

import android.content.Context
import com.hubery.byd.auto.util.FileLogger

class BYDAutoTyreDevice(context: Context) {

    private val mDevice: Any? = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME)
    val isAvailable: Boolean = mDevice != null

    init {
        FileLogger.d(TAG, "BYDAutoTyreDevice available=$isAvailable")
    }

    /**
     * 获取胎压值
     * @param index 轮胎序号
     */
    fun getTyrePressureValue(index: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getTyrePressureValue", index)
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
