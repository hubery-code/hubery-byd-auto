package com.hubery.byd.auto.sdk

import android.content.Context
import com.hubery.byd.auto.util.FileLogger

/**
 * BYD 车身设备封装
 * 对应 bydservice.android.hardware.bydauto.bodywork.BYDAutoBodyworkDevice
 */
class BYDAutoBodyworkDevice(context: Context) {

    private var mDevice: Any? = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME)
    val isAvailable: Boolean get() = mDevice != null

    init {
        FileLogger.d(TAG, "BYDAutoBodyworkDevice available=$isAvailable")
    }

    /** 重新获取实例（在底层服务断开时调用） */
    fun reconnect(context: Context) {
        FileLogger.i(TAG, "Reconnecting to BYDAutoBodyworkDevice...")
        mDevice = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME)
    }

    /**
     * 获取车门状态
     *
     * @param area DRIVER_DOOR / PASSENGER_DOOR / REAR_LEFT / REAR_RIGHT / TRUNK / HOOD
     * @return 车门状态，-1 表示不可用
     */
    fun getDoorState(area: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getDoorState", area)
    }

    /** 获取报警状态 */
    fun getAlarmState(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getAlarmState")
    }

    /** 获取车辆类型 */
    fun getAutoType(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getAutoType")
    }

    /**
     * 获取车辆 VIN 码（返回字符串）
     *
     * @return VIN 字符串，失败时返回空字符串
     */
    fun getAutoVIN(): String {
        if (!isAvailable) return ""
        val result = BYDReflectUtil.callObjectMethod(mDevice, "getAutoVIN")
        return result?.toString() ?: ""
    }

    /** 获取电池电量百分比 */
    fun getBatteryCapacity(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getBatteryCapacity")
    }

    /** 获取电池电量值 */
    fun getBatteryPowerValue(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getBatteryPowerValue")
    }

    /** 获取电池电压等级 */
    fun getBatteryVoltageLevel(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getBatteryVoltageLevel")
    }

    /** 获取动力等级 */
    fun getPowerLevel(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getPowerLevel")
    }

    /** 获取能源类型（纯电/混动/燃油等） */
    fun getEnergyType(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getEnergyType")
    }

    /** 获取天窗配置 */
    fun getMoonRoofConfig(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getMoonRoofConfig")
    }

    /** 获取天窗初始状态 */
    fun getSunroofInitState(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getSunroofInitState")
    }

    /** 获取雨感关窗状态 */
    fun getRainCloseWindow(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getRainCloseWindow")
    }

    /**
     * 同时控制四门车窗。
     *
     * 参数顺序与 BYD SDK 保持一致：主驾、副驾、左后、右后。
     */
    fun setAllWindowState(
        driverState: Int,
        passengerState: Int,
        rearLeftState: Int,
        rearRightState: Int
    ): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(
            mDevice,
            "setAllWindowState",
            driverState,
            passengerState,
            rearLeftState,
            rearRightState
        )
    }

    /** 控制单个车窗 */
    fun setWindowState(area: Int, state: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "setBodyWindowCtrlState", area, state)
    }

    /**
     * 控制天窗。
     *
     * 使用 SDK 的语音控制命令入口；它直接下发车控指令，不会唤起语音界面。
     */
    fun controlMoonRoof(command: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "voiceCtlMoonRoof", command)
    }

    /** 按开合百分比控制天窗遮阳帘，254 表示停止 */
    fun setSunshadeState(state: Int): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "setSunshadeState", state)
    }

    /** 获取车型名称编码 */
    fun getAutoModelName(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getAutoModelName")
    }

    /** 获取整车系统状态 */
    fun getAutoSystemState(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getAutoSystemState")
    }

    /** 获取燃油/电量低电警告状态 */
    fun getFuelElecLowPower(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getFuelElecLowPower")
    }

    /** 获取动力日间模式 */
    fun getPowerDayMode(): Int {
        if (!isAvailable) return -1
        return BYDReflectUtil.callIntMethod(mDevice, "getPowerDayMode")
    }

    /**
     * 请求 SDK 主动推送所有车身状态（触发 onDataChanged 回调）
     */
    fun getAllStatus() {
        if (!isAvailable) return
        BYDReflectUtil.callVoidMethod(mDevice, "getAllStatus")
    }

    /**
     * 注册事件监听器（通过动态代理桥接真实 SDK 接口）
     *
     * @param callback 事件回调
     * @param context  Context，用于加载 bydservice.jar 中的类
     */
    fun registerListener(callback: BYDEventListener.OnBYDEventCallback, context: Context): Boolean {
        if (!isAvailable) return false
        val listenerClassNames = arrayOf(
            "bydservice.android.hardware.bydauto.bodywork.AbsBYDAutoBodyworkListener",
            "bydservice.android.hardware.IBYDAutoListener",
            "android.hardware.bydauto.bodywork.AbsBYDAutoBodyworkListener",
            "android.hardware.IBYDAutoListener"
        )
        for (lcn in listenerClassNames) {
            val proxy = BYDEventListener.createProxy(context, lcn, callback) ?: continue
            if (BYDReflectUtil.registerListener(mDevice, proxy, lcn)) {
                FileLogger.i(TAG, "registerListener OK via $lcn")
                return true
            }
        }
        FileLogger.e(TAG, "registerListener FAILED: no suitable listener class found")
        return false
    }

    companion object {
        private const val TAG = "BYDAutoBodyworkDevice"
        private const val CLASS_NAME = "bydservice.android.hardware.bydauto.bodywork.BYDAutoBodyworkDevice"

        // ==================== 车门区域常量 ====================

        /** 主驾车门 */
        const val DRIVER_DOOR = 1
        /** 副驾车门 */
        const val PASSENGER_DOOR = 2
        /** 左后车门 */
        const val REAR_LEFT = 3
        /** 右后车门 */
        const val REAR_RIGHT = 4
        /** 后备箱 */
        const val TRUNK = 5
        /** 发动机盖 */
        const val HOOD = 6

        // ==================== 车窗区域与动作 ====================

        const val WINDOW_DRIVER = 1
        const val WINDOW_PASSENGER = 2
        const val WINDOW_REAR_LEFT = 3
        const val WINDOW_REAR_RIGHT = 4

        /** 0 代表该车窗不参与本次批量控制 */
        const val WINDOW_UNCHANGED = 0
        const val WINDOW_OPEN_FULL = 1
        const val WINDOW_CLOSE = 2
        const val WINDOW_STOP = 3
        const val WINDOW_OPEN_HALF = 4
        const val WINDOW_VENTILATE = 5

        // ==================== 天窗与遮阳帘动作 ====================

        const val MOON_ROOF_OPEN = 1
        const val MOON_ROOF_CLOSE = 2
        const val MOON_ROOF_OPEN_HALF = 3
        const val MOON_ROOF_STOP = 4
        const val MOON_ROOF_VENTILATE = 5

        const val SUNSHADE_CLOSE = 0
        const val SUNSHADE_OPEN_HALF = 50
        const val SUNSHADE_OPEN = 100
        const val SUNSHADE_STOP = 254
    }
}
