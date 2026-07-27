package com.hubery.byd.auto.sdk

import android.content.Context
import com.hubery.byd.auto.util.FileLogger

/**
 * BYD 车辆设置设备封装
 * 对应 bydservice.android.hardware.bydauto.setting.BYDAutoSettingDevice
 */
class BYDAutoSettingDevice(context: Context) {

    private val mDevice: Any? = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME)
    val isAvailable: Boolean = mDevice != null

    init {
        FileLogger.d(TAG, "BYDAutoSettingDevice available=$isAvailable")
    }

    // ==================== 已知设置项 ====================

    fun getACBTWind(): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "getACBTWind") else -1
    }

    fun setACBTWind(v: Int): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "setACBTWind", v) else -1
    }

    fun getEnergyFeedback(): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "getEnergyFeedback") else -1
    }

    fun setEnergyFeedback(v: Int): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "setEnergyFeedback", v) else -1
    }

    fun getSOCTarget(): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "getSOCTarget") else -1
    }

    fun getChargingPort(): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "getChargingPort") else -1
    }

    fun setChargingPort(v: Int): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "setChargingPort", v) else -1
    }

    fun getSeatHeatingState(area: Int): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "getSeatHeatingState", area) else -1
    }

    fun setSeatHeatingState(area: Int, state: Int): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "setSeatHeatingState", area, state) else -1
    }

    fun getSeatVentilatingState(area: Int): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "getSeatVentilatingState", area) else -1
    }

    fun setSeatVentilatingState(area: Int, state: Int): Int {
        return if (isAvailable) BYDReflectUtil.callIntMethod(mDevice, "setSeatVentilatingState", area, state) else -1
    }

    // ==================== 全量刷新 ====================

    /**
     * 请求 SDK 主动推送所有设置状态（触发 onDataChanged 回调）
     */
    fun getAllStatus() {
        if (!isAvailable) return
        BYDReflectUtil.callVoidMethod(mDevice, "getAllStatus")
    }

    companion object {
        private const val TAG = "BYDAutoSettingDevice"
        private const val CLASS_NAME = "bydservice.android.hardware.bydauto.setting.BYDAutoSettingDevice"

        // ==================== 座椅通风/加热 ====================
        const val SEAT_DRIVER = 1
        const val SEAT_PASSENGER = 2
    }
}
