package com.hubery.byd.auto.sdk

import android.content.Context
import com.hubery.byd.auto.util.FileLogger

/**
 * BYD 空调控制设备封装
 * 对应 bydservice.android.hardware.bydauto.ac.BYDAutoAcDevice
 *
 * 所有控制方法的第一个参数 source 固定传 SOURCE_APP=1，
 * 表示操作来源为车机 App。
 */
class BYDAutoAcDevice(context: Context) {

    private var mDevice: Any? = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME)
    val isAvailable: Boolean get() = mDevice != null

    init {
        FileLogger.d(TAG, "BYDAutoAcDevice available=$isAvailable")
    }

    /** 重新获取实例（在底层服务断开时调用） */
    fun reconnect(context: Context) {
        FileLogger.i(TAG, "Reconnecting to BYDAutoAcDevice...")
        mDevice = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME)
    }

    // ==================== 控制方法 ====================

    /** 开启空调 */
    fun start(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "start", SOURCE_APP)
    }

    /** 关闭空调 */
    fun stop(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "stop", SOURCE_APP)
    }

    /** 开启后排空调 */
    fun startRearAc(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "startRearAc", SOURCE_APP)
    }

    /** 关闭后排空调 */
    fun stopRearAc(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "stopRearAc", SOURCE_APP)
    }

    /**
     * 设置空调控制方式
     * @param mode AC_CTRLMODE_MANUAL / AC_CTRLMODE_AUTO
     */
    fun setAcControlMode(mode: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "setAcControlMode", SOURCE_APP, mode)
    }

    /**
     * 设置循环方式
     * @param mode AC_CYCLEMODE_OUTLOOP / AC_CYCLEMODE_INLOOP
     */
    fun setAcCycleMode(mode: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "setAcCycleMode", SOURCE_APP, mode)
    }

    /**
     * 设置出风模式
     * @param mode AC_WINDMODE_* 常量之一
     */
    fun setAcWindMode(mode: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "setAcWindMode", SOURCE_APP, mode)
    }

    /**
     * 设置风量档位
     * @param level 风量级别（1~N）
     */
    fun setAcWindLevel(level: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "setAcWindLevel", SOURCE_APP, level)
    }

    /**
     * 设置温度
     * @param type       温区类型（AREA_DRIVER / AREA_PASSENGER）
     * @param value      温度值
     * @param tempSource 温度来源
     * @param unit       单位
     */
    fun setAcTemperature(type: Int, value: Int, tempSource: Int, unit: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "setAcTemperature", type, value, tempSource, unit)
    }

    /**
     * 设置主副驾温度分控模式
     * @param mode 控制模式
     */
    fun setAcTemperatureControlMode(mode: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "setAcTemperatureControlMode", SOURCE_APP, mode)
    }

    /**
     * 设置通风功能状态
     * @param state 0=关闭, 1=开启
     */
    fun setAcVentilationState(state: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "setAcVentilationState", SOURCE_APP, state)
    }

    /**
     * 设置除霜状态
     * @param area  AC_DEFROST_FRONT / AC_DEFROST_REAR
     * @param state 0=关闭, 1=开启
     */
    fun setAcDefrostState(area: Int, state: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "setAcDefrostState", SOURCE_APP, area, state)
    }

    /**
     * 设置压缩机模式
     * @param mode 压缩机模式
     */
    fun setAcCompressorMode(mode: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "setAcCompressorMode", SOURCE_APP, mode)
    }

    /**
     * 设置最大制冷状态
     * @param state 0=关闭, 1=开启
     */
    fun setAcMaxCoolingState(state: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "setAcMaxCoolingState", state)
    }

    /** 设置后排空调控制模式 */
    fun setRearAcControlMode(mode: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "setRearAcControlMode", SOURCE_APP, mode)
    }

    /** 设置后排空调风量 */
    fun setRearAcWindLevel(level: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "setRearAcWindLevel", SOURCE_APP, level)
    }

    /** 设置后排空调出风模式 */
    fun setRearAcWindMode(mode: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "setRearAcWindMode", SOURCE_APP, mode)
    }

    // ==================== 状态获取 ====================

    fun getAcStartState(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getAcStartState")
    }

    fun getAcCompressorMode(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getAcCompressorMode")
    }

    fun getAcCycleMode(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getAcCycleMode")
    }

    fun getAcWindMode(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getAcWindMode")
    }

    fun getAcWindLevel(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getAcWindLevel")
    }

    /** @param area AREA_DRIVER / AREA_PASSENGER */
    fun getTemprature(area: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getTemprature", area)
    }

    /** @param area AC_DEFROST_FRONT / AC_DEFROST_REAR */
    fun getAcDefrostState(area: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getAcDefrostState", area)
    }

    fun getRearAcStartState(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getRearAcStartState")
    }

    fun getAcControlMode(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getAcControlMode")
    }

    fun getAcVentilationState(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getAcVentilationState")
    }

    // ==================== 监听器 & 全量刷新 ====================

    /**
     * 注册事件监听器（通过动态代理桥接真实 SDK 接口）
     *
     * @param context  Context，用于加载 bydservice.jar 中的类
     * @param callback 事件回调
     */
    fun registerListener(context: Context, callback: BYDEventListener.OnBYDEventCallback) {
        if (!isAvailable) return
        // 优先尝试 bydservice，其次尝试 framework 内置的 android.hardware
        val listenerClassNames = arrayOf(
            "bydservice.android.hardware.bydauto.ac.AbsBYDAutoAcListener",
            "bydservice.android.hardware.IBYDAutoListener",
            "android.hardware.bydauto.ac.AbsBYDAutoAcListener",
            "android.hardware.IBYDAutoListener"
        )
        for (lcn in listenerClassNames) {
            val proxy = BYDEventListener.createProxy(context, lcn, callback)
            if (proxy != null) {
                BYDReflectUtil.registerListener(mDevice, proxy)
                FileLogger.i(TAG, "registerListener OK via $lcn")
                return
            }
        }
        FileLogger.e(TAG, "registerListener FAILED: no suitable listener class found")
    }

    /**
     * 请求 SDK 主动推送所有空调状态（触发 onDataChanged 回调）
     */
    fun getAllStatus() {
        if (!isAvailable) return
        BYDReflectUtil.callVoidMethod(mDevice, "getAllStatus")
    }

    companion object {
        private const val TAG = "BYDAutoAcDevice"
        private const val CLASS_NAME = "bydservice.android.hardware.bydauto.ac.BYDAutoAcDevice"

        // ==================== 空调状态常量 ====================

        const val AC_POWER_OFF = 0
        const val AC_POWER_ON = 1

        /** 压缩机模式 */
        const val AC_COMPRESSOR_OFF = 0
        const val AC_COMPRESSOR_ON = 1

        /** 循环模式 */
        const val AC_CYCLEMODE_OUTLOOP = 0 // 外循环
        const val AC_CYCLEMODE_INLOOP = 1 // 内循环

        /** 控制模式 */
        const val AC_CTRLMODE_MANUAL = 0
        const val AC_CTRLMODE_AUTO = 1

        /** 出风模式（从逆向确认） */
        const val AC_WINDMODE_FACE = 1 // 吹面
        const val AC_WINDMODE_FACEFOOT = 2 // 吹面吹脚
        /** @deprecated Use [AC_WINDMODE_FACEFOOT] */
        @Deprecated("Use AC_WINDMODE_FACEFOOT")
        const val AC_WINDMODE_FACE_FOOT = AC_WINDMODE_FACEFOOT // 向后兼容别名
        const val AC_WINDMODE_FOOT = 3 // 吹脚
        const val AC_WINDMODE_FOOTDEFROST = 4 // 吹脚除霜
        const val AC_WINDMODE_DEFROST = 5 // 除霜
        const val AC_WINDMODE_FACEFOOTDEFROST = 6 // 全部除霜
        const val AC_WINDMODE_FACEDEFROST = 7 // 吹面除霜

        /** 温区 */
        const val AREA_DRIVER = 1 // 主驾 (原错误认为0)
        const val AREA_PASSENGER = 2 // 副驾 (原错误认为1)

        /** 除霜区域 */
        const val AC_DEFROST_FRONT = 1 // 前除霜
        const val AC_DEFROST_REAR = 2 // 后除霜

        /** 操作来源 */
        const val SOURCE_APP = 1
    }
}
