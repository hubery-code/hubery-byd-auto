package com.hubery.byd.auto.sdk

import android.content.Context
import com.hubery.byd.auto.util.FileLogger

/** BYD 仪表设备封装，用于背光、里程和方向盘温度等扩展能力。 */
class BYDAutoInstrumentDevice(context: Context) {

    private val appContext = context.applicationContext
    private val mDevice: Any? = BYDReflectUtil.getDeviceInstance(
        context,
        "bydservice.android.hardware.bydauto.instrument.BYDAutoInstrumentDevice"
    )
    val isAvailable: Boolean
        get() = mDevice != null || BYDAutoManagerCompat.isAvailable(appContext)

    init {
        FileLogger.d(TAG, "BYDAutoInstrumentDevice available=$isAvailable")
    }

    private fun callWithFallback(method: String, vararg args: Int, fallback: () -> Int): Int {
        mDevice?.let {
            val result = BYDReflectUtil.callIntMethod(it, method, *args)
            if (result >= 0) return result
        }
        return fallback()
    }

    fun getBacklightBrightness(): Int = callWithFallback("getBacklightBrightness") {
        BYDAutoManagerCompat.getInt(
            appContext,
            BYDAutoManagerCompat.DEVICE_INSTRUMENT,
            "INSTRUMENT_BACKLIGHT_BRIGHTNESS",
            0
        )
    }

    fun setBacklightBrightness(value: Int): Int = callWithFallback("setBacklightBrightness", value) {
        BYDAutoManagerCompat.setInt(
            appContext,
            BYDAutoManagerCompat.DEVICE_INSTRUMENT,
            "INSTRUMENT_BACKLIGHT_BRIGHTNESS_SET",
            BYDAutoManagerCompat.INSTRUMENT_BACKLIGHT_BRIGHTNESS_SET,
            value
        )
    }

    fun getCurrentJourneyDriveMileage(): Int = callWithFallback("getCurrentJourneyDriveMileage") { -1 }

    fun getDirectionInfo(): Int = callWithFallback("getDirectionInfo") { -1 }

    fun getWheelTemperature(index: Int): Int = callWithFallback("getWheelTemperature", index) { -1 }

    companion object {
        private const val TAG = "BYDAutoInstrumentDevice"
    }
}
