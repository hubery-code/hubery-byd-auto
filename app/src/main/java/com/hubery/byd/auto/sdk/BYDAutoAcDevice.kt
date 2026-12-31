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

    private val appContext = context.applicationContext
    private var mDevice: Any? = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME)
    val isAvailable: Boolean
        get() = mDevice != null || BYDAutoManagerCompat.isAvailable(appContext)

    init {
        FileLogger.d(TAG, "BYDAutoAcDevice available=$isAvailable")
    }

    private fun callPrimary(method: String, vararg args: Int): Int? {
        val device = mDevice ?: return null
        return BYDReflectUtil.callIntMethodOrNull(device, method, *args)?.takeIf { it >= 0 }
    }

    private fun callPrimaryAllowNegative(method: String, vararg args: Int): Int? {
        val device = mDevice ?: return null
        return BYDReflectUtil.callIntMethodOrNull(device, method, *args)
            ?.takeUnless { BYDAutoManagerCompat.isSdkErrorCode(it) }
    }

    private fun callWithFallback(method: String, vararg args: Int, fallback: () -> Int): Int {
        callPrimary(method, *args)?.let { return it }
        return fallback()
    }

    private fun setAcWithSourceFallback(
        featureName: String,
        fallbackId: Int,
        value: Int,
        source: Int = SOURCE_APP
    ): Int {
        val arrayResult = BYDAutoManagerCompat.setIntArray(
            appContext,
            BYDAutoManagerCompat.DEVICE_AC,
            listOf(featureName, "AC_CTRL_SOURCE_SET"),
            intArrayOf(fallbackId, BYDAutoManagerCompat.AC_CTRL_SOURCE_SET),
            intArrayOf(value, source)
        )
        if (arrayResult >= 0) return arrayResult
        return BYDAutoManagerCompat.setInt(
            appContext,
            BYDAutoManagerCompat.DEVICE_AC,
            featureName,
            fallbackId,
            value
        )
    }

    /** 重新获取实例（在底层服务断开时调用） */
    fun reconnect(context: Context) {
        FileLogger.i(TAG, "Reconnecting to BYDAutoAcDevice...")
        mDevice = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME)
    }

    // ==================== 控制方法 ====================

    /** 开启空调 */
    fun start(): Int {
        return callWithFallback("start", SOURCE_APP) {
            setAcWithSourceFallback("AC_POWER_STATE_SET", BYDAutoManagerCompat.AC_POWER_STATE_SET, 1)
        }
    }

    /** 关闭空调 */
    fun stop(): Int {
        return callWithFallback("stop", SOURCE_APP) {
            setAcWithSourceFallback("AC_POWER_STATE_SET", BYDAutoManagerCompat.AC_POWER_STATE_SET, 0)
        }
    }

    /** 开启后排空调 */
    fun startRearAc(): Int {
        return callWithFallback("startRearAc", SOURCE_APP) {
            setAcWithSourceFallback("AC_REAR_POWER_STATE_SET", BYDAutoManagerCompat.AC_REAR_POWER_STATE_SET, 1)
        }
    }

    /** 关闭后排空调 */
    fun stopRearAc(): Int {
        return callWithFallback("stopRearAc", SOURCE_APP) {
            setAcWithSourceFallback("AC_REAR_POWER_STATE_SET", BYDAutoManagerCompat.AC_REAR_POWER_STATE_SET, 0)
        }
    }

    /**
     * 设置空调控制方式
     * @param mode AC_CTRLMODE_MANUAL / AC_CTRLMODE_AUTO
     */
    fun setAcControlMode(mode: Int): Int {
        return callWithFallback("setAcControlMode", SOURCE_APP, mode) {
            setAcWithSourceFallback("AC_CTRL_MODE_SET", BYDAutoManagerCompat.AC_CTRL_MODE_SET, mode)
        }
    }

    /**
     * 设置循环方式
     * @param mode AC_CYCLEMODE_OUTLOOP / AC_CYCLEMODE_INLOOP
     */
    fun setAcCycleMode(mode: Int): Int {
        return callWithFallback("setAcCycleMode", SOURCE_APP, mode) {
            setAcWithSourceFallback("AC_CYCLE_MODE_SET", BYDAutoManagerCompat.AC_CYCLE_MODE_SET, mode)
        }
    }

    /**
     * 设置出风模式
     * @param mode AC_WINDMODE_* 常量之一
     */
    fun setAcWindMode(mode: Int): Int {
        return callWithFallback("setAcWindMode", SOURCE_APP, mode) {
            setAcWithSourceFallback("AC_WIND_MODE_SET", BYDAutoManagerCompat.AC_WIND_MODE_SET, mode)
        }
    }

    /**
     * 设置风量档位
     * @param level 风量级别（1~N）
     */
    fun setAcWindLevel(level: Int): Int {
        return callWithFallback("setAcWindLevel", SOURCE_APP, level) {
            setAcWithSourceFallback("AC_WIND_LEVEL_SET", BYDAutoManagerCompat.AC_WIND_LEVEL_SET, level)
        }
    }

    /**
     * 设置温度
     * @param type       温区类型（AREA_DRIVER / AREA_PASSENGER）
     * @param value      温度值
     * @param tempSource 温度来源
     * @param unit       单位
     */
    fun setAcTemperature(type: Int, value: Int, tempSource: Int, unit: Int): Int {
        callPrimary("setAcTemperature", type, value, tempSource, unit)?.let { return it }
        val values = when (type) {
            AREA_MAIN_DEPUTY -> intArrayOf(unit, value, value, 0, tempSource)
            AREA_DRIVER -> intArrayOf(unit, value, 0, 0, tempSource)
            AREA_PASSENGER -> intArrayOf(unit, 0, value, 0, tempSource)
            AREA_REAR -> intArrayOf(unit, 0, 0, value, tempSource)
            else -> return -1
        }
        val arrayResult = BYDAutoManagerCompat.setIntArray(
            appContext,
            BYDAutoManagerCompat.DEVICE_AC,
            listOf(
                "AC_TEMPERATURE_UNIT_SET",
                "AC_TEMP_MAIN_SET",
                "AC_TEMP_DEPUTY_SET",
                "AC_TEMP_REAR_SET",
                "AC_CTRL_SOURCE_SET"
            ),
            intArrayOf(
                BYDAutoManagerCompat.AC_TEMPERATURE_UNIT_SET,
                BYDAutoManagerCompat.AC_TEMP_MAIN_SET,
                BYDAutoManagerCompat.AC_TEMP_DEPUTY_SET,
                BYDAutoManagerCompat.AC_TEMP_REAR_SET,
                BYDAutoManagerCompat.AC_CTRL_SOURCE_SET
            ),
            values
        )
        if (arrayResult >= 0) return arrayResult
        return when (type) {
            AREA_DRIVER -> BYDAutoManagerCompat.setInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_TEMP_MAIN_SET", BYDAutoManagerCompat.AC_TEMP_MAIN_SET, value)
            AREA_PASSENGER -> BYDAutoManagerCompat.setInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_TEMP_DEPUTY_SET", BYDAutoManagerCompat.AC_TEMP_DEPUTY_SET, value)
            AREA_REAR -> BYDAutoManagerCompat.setInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_TEMP_REAR_SET", BYDAutoManagerCompat.AC_TEMP_REAR_SET, value)
            AREA_MAIN_DEPUTY -> {
                val main = BYDAutoManagerCompat.setInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_TEMP_MAIN_SET", BYDAutoManagerCompat.AC_TEMP_MAIN_SET, value)
                val deputy = BYDAutoManagerCompat.setInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_TEMP_DEPUTY_SET", BYDAutoManagerCompat.AC_TEMP_DEPUTY_SET, value)
                if (main >= 0 && deputy >= 0) main else -1
            }
            else -> -1
        }
    }

    /**
     * 设置主副驾温度分控模式
     * @param mode 控制模式
     */
    fun setAcTemperatureControlMode(mode: Int): Int {
        return callWithFallback("setAcTemperatureControlMode", SOURCE_APP, mode) {
            setAcWithSourceFallback("AC_TEMPCTRL_SEPARATE_STATE_SET", BYDAutoManagerCompat.AC_TEMPCTRL_SEPARATE_STATE_SET, mode)
        }
    }

    /**
     * 设置通风功能状态
     * @param state 0=关闭, 1=开启
     */
    fun setAcVentilationState(state: Int): Int {
        return callWithFallback("setAcVentilationState", SOURCE_APP, state) {
            setAcWithSourceFallback("AC_VENTILATION_STATE_SET", BYDAutoManagerCompat.AC_VENTILATION_STATE_SET, state)
        }
    }

    /**
     * 设置除霜状态
     * @param area  AC_DEFROST_FRONT / AC_DEFROST_REAR
     * @param state 0=关闭, 1=开启
     */
    fun setAcDefrostState(area: Int, state: Int): Int {
        return callWithFallback("setAcDefrostState", SOURCE_APP, area, state) {
            when (area) {
                AC_DEFROST_FRONT -> setAcWithSourceFallback("AC_DEFROST_FRONT_STATE_SET", BYDAutoManagerCompat.AC_DEFROST_FRONT_STATE_SET, state)
                AC_DEFROST_REAR -> setAcWithSourceFallback("AC_DEFROST_REAR_STATE_SET", BYDAutoManagerCompat.AC_DEFROST_REAR_STATE_SET, state)
                else -> -1
            }
        }
    }

    /**
     * 设置压缩机模式
     * @param mode 压缩机模式
     */
    fun setAcCompressorMode(mode: Int): Int {
        return callWithFallback("setAcCompressorMode", SOURCE_APP, mode) {
            setAcWithSourceFallback("AC_COMPRESSOR_MODE_SET", BYDAutoManagerCompat.AC_COMPRESSOR_MODE_SET, mode)
        }
    }

    /**
     * 设置最大制冷状态
     * @param state 0=关闭, 1=开启
     */
    fun setAcMaxCoolingState(state: Int): Int {
        return callWithFallback("setAcMaxCoolingState", state) {
            BYDAutoManagerCompat.setInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_MAX_COOLING_STATE_SET", BYDAutoManagerCompat.AC_MAX_COOLING_STATE_SET, state)
        }
    }

    /** 设置后排空调控制模式 */
    fun setRearAcControlMode(mode: Int): Int {
        return callWithFallback("setRearAcControlMode", SOURCE_APP, mode) {
            setAcWithSourceFallback("AC_REAR_CTRL_MODE_SET", BYDAutoManagerCompat.AC_REAR_CTRL_MODE_SET, mode)
        }
    }

    /** 设置后排空调风量 */
    fun setRearAcWindLevel(level: Int): Int {
        return callWithFallback("setRearAcWindLevel", SOURCE_APP, level) {
            setAcWithSourceFallback("AC_REAR_WIND_LEVEL_SET", BYDAutoManagerCompat.AC_REAR_WIND_LEVEL_SET, level)
        }
    }

    /** 设置后排空调出风模式 */
    fun setRearAcWindMode(mode: Int): Int {
        return callWithFallback("setRearAcWindMode", SOURCE_APP, mode) {
            setAcWithSourceFallback("AC_REAR_WIND_MODE_SET", BYDAutoManagerCompat.AC_REAR_WIND_MODE_SET, mode)
        }
    }

    // ==================== 状态获取 ====================

    fun getAcStartState(): Int {
        return callWithFallback("getAcStartState") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_POWER_STATE", 0)
        }
    }

    fun getAcCompressorMode(): Int {
        return callWithFallback("getAcCompressorMode") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_COMPRESSOR_MODE", 0)
        }
    }

    fun getAcCycleMode(): Int {
        return callWithFallback("getAcCycleMode") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_CYCLE_MODE", 0)
        }
    }

    fun getAcWindMode(): Int {
        return callWithFallback("getAcWindMode") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_WIND_MODE", 0)
        }
    }

    fun getAcWindLevel(): Int {
        return callWithFallback("getAcWindLevel") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_WIND_LEVEL", 0)
        }
    }

    /** @param area AREA_DRIVER / AREA_PASSENGER / AREA_REAR / AREA_OUT */
    fun getTemprature(area: Int): Int {
        val primary = if (area == AREA_OUT) {
            callPrimaryAllowNegative("getTemprature", area)
        } else {
            callPrimary("getTemprature", area)
        }
        primary?.let { return it }
        return when (area) {
            AREA_DRIVER -> BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_TEMP_MAIN", 0)
            AREA_PASSENGER -> BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_TEMP_DEPUTY", 0)
            AREA_REAR -> BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_TEMP_REAR", BYDAutoManagerCompat.AC_TEMP_REAR)
            AREA_OUT -> BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_TEMP_OUT", 0)
            else -> -1
        }
    }

    fun getInsideTemperature(): Int {
        callPrimaryAllowNegative("getInCarTemperature")?.let { return it }
        return BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_TEMP_INSIDE", 0)
    }

    fun getOutsideTemperature(): Int {
        callPrimaryAllowNegative("getOutCarTemperature")?.let { return it }
        callPrimaryAllowNegative("getTemprature", AREA_OUT)?.let { return it }
        return BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_TEMP_OUT", 0)
    }

    /** @param area AC_DEFROST_FRONT / AC_DEFROST_REAR */
    fun getAcDefrostState(area: Int): Int {
        return callWithFallback("getAcDefrostState", area) {
            when (area) {
                AC_DEFROST_FRONT -> BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_DEFROST_FRONT_STATE", 0)
                AC_DEFROST_REAR -> BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_DEFROST_REAR_STATE", 0)
                else -> -1
            }
        }
    }

    fun getRearAcStartState(): Int {
        return callWithFallback("getRearAcStartState") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_REAR_POWER_STATE", BYDAutoManagerCompat.AC_REAR_POWER_STATE)
        }
    }

    fun getAcControlMode(): Int {
        return callWithFallback("getAcControlMode") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_CTRL_MODE", 0)
        }
    }

    fun getAcVentilationState(): Int {
        return callWithFallback("getAcVentilationState") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_VENTILATION_STATE", 0)
        }
    }

    fun getAcMaxCoolingState(): Int {
        return callWithFallback("getAcMaxCoolingState") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_MAX_COOLING_STATE", 0)
        }
    }

    fun getAcTemperatureControlMode(): Int {
        return callWithFallback("getAcTemperatureControlMode") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_TEMPCTRL_SEPARATE_STATE", 0)
        }
    }

    fun getRearAcControlMode(): Int {
        return callWithFallback("getRearAcControlMode") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_REAR_CTRL_MODE", BYDAutoManagerCompat.AC_REAR_CTRL_MODE)
        }
    }

    fun getRearAcWindLevel(): Int {
        return callWithFallback("getRearAcWindLevel") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_REAR_WIND_LEVEL", BYDAutoManagerCompat.AC_REAR_WIND_LEVEL)
        }
    }

    fun getRearAcWindMode(): Int {
        return callWithFallback("getRearAcWindMode") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_REAR_WIND_MODE", BYDAutoManagerCompat.AC_REAR_WIND_MODE)
        }
    }

    fun getRearAcMaxWindLevel(): Int {
        return callWithFallback("getRearAcMaxWindLevel") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_REAR_MAX_WIND_LEVEL", BYDAutoManagerCompat.AC_REAR_MAX_WIND_LEVEL)
        }
    }

    fun getRearAcLockState(): Int {
        return callWithFallback("getRearAcLockState") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_REAR_LOCK_STATE", 0)
        }
    }

    fun setRearAcLockState(state: Int): Int {
        return callWithFallback("setRearAcLockState", state) {
            BYDAutoManagerCompat.setInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_REAR_LOCK_STATE_SET", BYDAutoManagerCompat.AC_REAR_LOCK_STATE_SET, state)
        }
    }

    fun getAcRearPanelLockState(): Int {
        return callWithFallback("getAcRearPanelLockState") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_REAR_PANEL_LOCK", BYDAutoManagerCompat.AC_REAR_PANEL_LOCK)
        }
    }

    fun setAcRearPanelLockState(state: Int): Int {
        return callWithFallback("setAcRearPanelLockState", state) {
            BYDAutoManagerCompat.setInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_REAR_PANEL_LOCK_SET", BYDAutoManagerCompat.AC_REAR_PANEL_LOCK_SET, state)
        }
    }

    fun getQuickCleanAirState(): Int {
        return callWithFallback("getQuickCleanAirState") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_QUICK_CLEAN_AIR", BYDAutoManagerCompat.AC_QUICK_CLEAN_AIR)
        }
    }

    fun setQuickCleanAirState(state: Int): Int {
        return callWithFallback("setQuickCleanAirState", state) {
            BYDAutoManagerCompat.setInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_QUICK_CLEAN_AIR_SET", BYDAutoManagerCompat.AC_QUICK_CLEAN_AIR_SET, state)
        }
    }

    fun getAutoCleanAirState(): Int {
        return callWithFallback("getAutoCleanAirState") {
            BYDAutoManagerCompat.getInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_AUTO_CLEAN_AIR", BYDAutoManagerCompat.AC_AUTO_CLEAN_AIR)
        }
    }

    fun setAutoCleanAirState(state: Int): Int {
        return callWithFallback("setAutoCleanAirState", state) {
            BYDAutoManagerCompat.setInt(appContext, BYDAutoManagerCompat.DEVICE_AC, "AC_AUTO_CLEAN_AIR_SET", BYDAutoManagerCompat.AC_AUTO_CLEAN_AIR_SET, state)
        }
    }

    fun getHighTempAntivirusState(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getHighTempAntivirusState")
    }

    fun getHighTempAntivirusCountDown(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getHighTempAntivirusCountDown")
    }

    fun getAcRemoteCtrlTime(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getAcRemoteCtrlTime")
    }

    fun setAcRemoteCtrlTime(timeOption: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "setAcRemoteCtrlTime", timeOption)
    }

    // ==================== 监听器 & 全量刷新 ====================

    /**
     * 注册事件监听器（通过动态代理桥接真实 SDK 接口）
     *
     * @param context  Context，用于加载 bydservice.jar 中的类
     * @param callback 事件回调
     */
    fun registerListener(context: Context, callback: BYDEventListener.OnBYDEventCallback): Boolean {
        val device = mDevice ?: return false
        val listenerClassNames = if (device.javaClass.name.startsWith("android.hardware.")) {
            arrayOf(
                "android.hardware.bydauto.ac.AbsBYDAutoAcListener",
                "android.hardware.IBYDAutoListener",
                "bydservice.android.hardware.bydauto.ac.AbsBYDAutoAcListener",
                "bydservice.android.hardware.IBYDAutoListener"
            )
        } else {
            arrayOf(
                "bydservice.android.hardware.bydauto.ac.AbsBYDAutoAcListener",
                "bydservice.android.hardware.IBYDAutoListener",
                "android.hardware.bydauto.ac.AbsBYDAutoAcListener",
                "android.hardware.IBYDAutoListener"
            )
        }
        for (lcn in listenerClassNames) {
            val proxy = BYDEventListener.createProxy(context, lcn, callback) ?: continue
            if (BYDReflectUtil.registerListener(device, proxy, lcn)) {
                FileLogger.i(TAG, "registerListener OK via $lcn")
                return true
            }
        }
        FileLogger.e(TAG, "registerListener FAILED: no suitable listener class found")
        return false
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

        /** 控制模式（from bydservice.jar: AUTO=0, MANUAL=1） */
        const val AC_CTRLMODE_AUTO = 0
        const val AC_CTRLMODE_MANUAL = 1

        /** 分区温控 */
        const val AC_TEMPCTRL_SEPARATE_OFF = 0
        const val AC_TEMPCTRL_SEPARATE_ON = 1

        /** 最大制冷 */
        const val AC_MAX_COOLING_OFF = 0
        const val AC_MAX_COOLING_ON = 1

        /** 通风模式 */
        const val AC_VENTILATION_OFF = 0
        const val AC_VENTILATION_ON = 1

        /** 后排按键锁 */
        const val AC_REAR_LOCK_OFF = 0
        const val AC_REAR_LOCK_ON = 1
        const val AC_REAR_PANEL_LOCK_LOCKED = 1
        const val AC_REAR_PANEL_LOCK_UNLOCKED = 2

        /** 绿净 / 净化 */
        const val AUTO_CLEAN_AIR_ON = 1
        const val AUTO_CLEAN_AIR_OFF = 2
        const val QUICK_CLEAN_OPEN = 1
        const val QUICK_CLEAN_CLOSE = 2
        const val GET_QUICK_CLEAN_BEGIN = 1

        /** 后排最大风量 */
        const val REAR_AC_MAX_WINDLEVEL_4 = 1
        const val REAR_AC_MAX_WINDLEVEL_7 = 2

        /** 温度范围与单位 */
        const val TEMP_MIN_C = 17
        const val TEMP_MAX_C = 33
        const val TEMP_UNIT_C = 1
        const val TEMP_UNIT_F = 0

        /** 出风模式 */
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
        const val AREA_MAIN_DEPUTY = 0 // 主副驾同控
        const val AREA_DRIVER = 1 // 主驾 (原错误认为0)
        const val AREA_PASSENGER = 2 // 副驾 (原错误认为1)
        const val AREA_REAR = 3 // 后排
        const val AREA_OUT = 4 // 车外温度

        /** 除霜区域 */
        const val AC_DEFROST_FRONT = 1 // 前除霜
        const val AC_DEFROST_REAR = 2 // 后除霜

        /** 操作来源 */
        const val SOURCE_APP = 1
    }
}
