package com.hubery.byd.auto.sdk

import android.content.Context
import com.hubery.byd.auto.util.FileLogger
import java.lang.reflect.Method

/**
 * BYD 车门锁控制设备封装
 * 对应 bydservice.android.hardware.bydauto.doorlock.BYDAutoDoorLockDevice
 */
class BYDAutoDoorLockDevice(context: Context) {

    private val mDevice: Any? = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME)
    val isAvailable: Boolean = mDevice != null

    init {
        FileLogger.d(TAG, "BYDAutoDoorLockDevice available=$isAvailable")
    }

    /**
     * 获取指定区域车门锁状态
     *
     * @param area AREA_MAIN / AREA_PASSENGER / AREA_REAR_LEFT / AREA_REAR_RIGHT
     * @return 锁状态，-1 表示不可用
     */
    fun getDoorLockStatus(area: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getDoorLockStatus", area)
    }

    /**
     * 锁门（全车）
     * 通过反射调用 postEvent(1, 0, 1, null) 实现
     */
    fun lockDoors() {
        if (!isAvailable) return
        try {
            val method: Method = mDevice!!.javaClass
                .getMethod(
                    "postEvent",
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Any::class.java
                )
            method.invoke(mDevice, 1, 0, 1, null)
            FileLogger.d(TAG, "lockDoors: postEvent(1, 0, 1, null) invoked")
        } catch (e: Exception) {
            FileLogger.e(TAG, "lockDoors failed: ${e.message}")
        }
    }

    /**
     * 解锁（全车）
     * 通过反射调用 postEvent(1, 0, 0, null) 实现
     */
    fun unlockDoors() {
        if (!isAvailable) return
        try {
            val method: Method = mDevice!!.javaClass
                .getMethod(
                    "postEvent",
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Any::class.java
                )
            method.invoke(mDevice, 1, 0, 0, null)
            FileLogger.d(TAG, "unlockDoors: postEvent(1, 0, 0, null) invoked")
        } catch (e: Exception) {
            FileLogger.e(TAG, "unlockDoors failed: ${e.message}")
        }
    }

    companion object {
        private const val TAG = "BYDAutoDoorLockDevice"
        private const val CLASS_NAME = "bydservice.android.hardware.bydauto.doorlock.BYDAutoDoorLockDevice"

        // ==================== 车门区域常量 ====================

        /** 主驾 */
        const val AREA_MAIN = 0
        /** 副驾 */
        const val AREA_PASSENGER = 1
        /** 左后 */
        const val AREA_REAR_LEFT = 2
        /** 右后 */
        const val AREA_REAR_RIGHT = 3
    }
}
