package com.hubery.byd.auto.sdk

import android.content.Context
import com.hubery.byd.auto.util.FileLogger

/**
 * BYD 绿净 / PM2.5 与负离子设备封装
 * 对应 bydservice.android.hardware.bydauto.pm2p5.BYDAutoPM2p5Device
 */
class BYDAutoPM2p5Device(context: Context) {

    private val appContext = context.applicationContext
    private var mDevice: Any? = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME)
    val isAvailable: Boolean
        get() = mDevice != null || BYDAutoManagerCompat.isAvailable(appContext)

    init {
        FileLogger.d(TAG, "BYDAutoPM2p5Device available=$isAvailable")
    }

    /** 重新获取实例（在底层服务断开时调用） */
    fun reconnect(context: Context) {
        FileLogger.i(TAG, "Reconnecting to BYDAutoPM2p5Device...")
        mDevice = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME)
    }

    /** 读取车内外 PM2.5 数值：[0]=车内, [1]=车外 */
    fun getPM2p5Value(): IntArray? {
        mDevice?.let {
            (BYDReflectUtil.callObjectMethod(it, "getPM2p5Value") as? IntArray)?.let { value -> return value }
        }
        val values = BYDAutoManagerCompat.getIntArray(
            appContext,
            BYDAutoManagerCompat.DEVICE_PM2P5,
            listOf("PM2P5_VALUE_IN", "PM2P5_VALUE_OUT"),
            intArrayOf(BYDAutoManagerCompat.PM2P5_VALUE_IN, BYDAutoManagerCompat.PM2P5_VALUE_OUT)
        ) ?: return null
        if (values.size < 2 ||
            BYDAutoManagerCompat.isSdkErrorCode(values[0]) ||
            BYDAutoManagerCompat.isSdkErrorCode(values[1])
        ) {
            return null
        }
        return values
    }

    /** 读取车内外 PM2.5 等级：[0]=车内, [1]=车外 */
    fun getPM2p5Level(): IntArray? {
        if (!isAvailable) return null
        return BYDReflectUtil.callObjectMethod(mDevice, "getPM2p5Level") as? IntArray
    }

    /** 读取负离子发生器状态（STATE_OPEN=1 / STATE_CLOSE=2） */
    fun getPM2p5AnionState(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getPM2p5AnionState")
    }

    /** 设置负离子发生器状态（STATE_OPEN=1 / STATE_CLOSE=2） */
    fun setPM2p5AnionDetectState(state: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "setPM2p5AnionDetectState", state)
    }

    /** 读取 PM2.5 在线状态 */
    fun getPM2p5OnlineState(): Int {
        mDevice?.let {
            val result = BYDReflectUtil.callIntMethod(it, "getPM2p5OnlineState")
            if (result >= 0) return result
        }
        return BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_PM2P5, "PM2P5_ONLINE_STATE", BYDAutoManagerCompat.PM2P5_ONLINE_STATE)
    }

    /** 主动触发一次 PM2.5 状态同步 */
    fun syncPM2p5AllStatus(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "syncPM2p5AllStatus")
    }

    companion object {
        private const val TAG = "BYDAutoPM2p5Device"
        private const val CLASS_NAME = "bydservice.android.hardware.bydauto.pm2p5.BYDAutoPM2p5Device"

        const val STATE_OPEN = 1
        const val STATE_CLOSE = 2

        const val LEVEL_INVALID = 0
        const val LEVEL_EXCELLENT = 1
        const val LEVEL_GOOD = 2
        const val LEVEL_LOW_GRADE = 3
        const val LEVEL_MIDDLE = 4
        const val LEVEL_HEAVY = 5
        const val LEVEL_SERIOUS = 6
    }
}
