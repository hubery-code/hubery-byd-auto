package com.hubery.byd.auto.sdk

import android.content.Context
import com.hubery.byd.auto.util.FileLogger

/** BYD 充电与保电设备封装。 */
class BYDAutoChargingDevice(context: Context) {

    private val appContext = context.applicationContext
    private val mDevice: Any? = BYDReflectUtil.getDeviceInstance(
        context,
        "bydservice.android.hardware.bydauto.charging.BYDAutoChargingDevice"
    )
    val isAvailable: Boolean
        get() = mDevice != null || BYDAutoManagerCompat.isAvailable(appContext)

    init {
        FileLogger.d(TAG, "BYDAutoChargingDevice available=$isAvailable")
    }

    private fun callWithFallback(method: String, vararg args: Int, fallback: () -> Int): Int {
        mDevice?.let {
            val result = BYDReflectUtil.callIntMethod(it, method, *args)
            if (result >= 0) return result
        }
        return fallback()
    }

    fun getSocSaveSwitch(): Int = callWithFallback("getSocSaveSwitch") {
        BYDAutoManagerCompat.getInt(
            appContext,
            BYDAutoManagerCompat.DEVICE_CHARGING,
            "CHARGING_SOC_SAVE_SWITCH",
            BYDAutoManagerCompat.CHARGING_SOC_SAVE_SWITCH
        )
    }

    fun setSocSaveSwitch(value: Int): Int = callWithFallback("setSocSaveSwitch", value) {
        BYDAutoManagerCompat.setInt(
            appContext,
            BYDAutoManagerCompat.DEVICE_CHARGING,
            "CHARGING_SOC_SAVE_SWITCH_SET",
            BYDAutoManagerCompat.CHARGING_SOC_SAVE_SWITCH_SET,
            value
        )
    }

    fun getWirelessChargingSwitchState(): Int = callWithFallback("getWirelessChargingSwitchState") {
        BYDAutoManagerCompat.getInt(
            appContext,
            BYDAutoManagerCompat.DEVICE_CHARGING,
            "CHARGING_CHARGE_WIRELESS_CHARGING_SWITCH",
            BYDAutoManagerCompat.CHARGING_WIRELESS_CHARGING_SWITCH
        )
    }

    fun setWirelessChargingSwitchState(value: Int): Int =
        callWithFallback("setWirelessChargingSwitchState", value) {
            BYDAutoManagerCompat.setInt(
                appContext,
                BYDAutoManagerCompat.DEVICE_CHARGING,
                "CHARGING_CHARGE_WIRELESS_CHARGING_SWITCH_SET",
                BYDAutoManagerCompat.CHARGING_WIRELESS_CHARGING_SWITCH_SET,
                value
            )
        }

    companion object {
        private const val TAG = "BYDAutoChargingDevice"
    }
}
