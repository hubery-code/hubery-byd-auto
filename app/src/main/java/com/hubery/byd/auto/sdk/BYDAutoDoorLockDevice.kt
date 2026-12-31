package com.hubery.byd.auto.sdk

import android.content.Context
import com.hubery.byd.auto.util.FileLogger
import java.lang.reflect.Method

/**
 * BYD 车门锁控制设备封装
 * 对应 bydservice.android.hardware.bydauto.doorlock.BYDAutoDoorLockDevice
 */
class BYDAutoDoorLockDevice(context: Context) {

    private val appContext = context.applicationContext
    private val mDevice: Any? = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME)
    val isAvailable: Boolean
        get() = mDevice != null || BYDAutoManagerCompat.isAvailable(appContext)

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
        setLocked(true)
    }

    /**
     * 解锁（全车）
     * 通过反射调用 postEvent(1, 0, 0, null) 实现
     */
    fun unlockDoors() {
        setLocked(false)
    }

    fun setLocked(locked: Boolean): Int {
        val value = if (locked) 1 else 0
        mDevice?.let { device ->
            try {
                val method: Method = device.javaClass.getMethod(
                    "postEvent",
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Any::class.java
                )
                val result = method.invoke(device, 1, 0, value, null)
                if (result == true || result == null) {
                    FileLogger.d(TAG, "setLocked: postEvent(1, 0, $value, null) invoked")
                    return 0
                }
                FileLogger.w(TAG, "setLocked: postEvent returned false, falling back to BYDAutoManager")
            } catch (error: Exception) {
                FileLogger.w(TAG, "setLocked via postEvent failed: ${error.message}")
            }
        }
        val settingDoorLockResult = BYDAutoManagerCompat.setInt(
            appContext,
            BYDAutoManagerCompat.DEVICE_SETTING,
            "SET_DOOR_LOCK",
            BYDAutoManagerCompat.SET_DOOR_LOCK_SET,
            value
        )
        if (settingDoorLockResult >= 0) return settingDoorLockResult

        for (deviceType in intArrayOf(
            BYDAutoManagerCompat.DEVICE_DOORLOCK,
            BYDAutoManagerCompat.DEVICE_SETTING
        )) {
            val result = BYDAutoManagerCompat.setInt(
                appContext,
                deviceType,
                "SET_CAR_DOOR_LOCK_SET",
                BYDAutoManagerCompat.SET_CAR_DOOR_LOCK_SET,
                value
            )
            if (result >= 0) return result
        }
        return -1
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
