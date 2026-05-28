package com.hubery.byd.auto.sdk;

import android.content.Context;
import com.hubery.byd.auto.util.FileLogger;

/**
 * BYD 车辆设置设备封装
 * 对应 bydservice.android.hardware.bydauto.setting.BYDAutoSettingDevice
 */
public class BYDAutoSettingDevice {
    private static final String TAG = "BYDAutoSettingDevice";
    private static final String CLASS_NAME =
            "bydservice.android.hardware.bydauto.setting.BYDAutoSettingDevice";

    // ==================== 内部字段 ====================

    private final Object  mDevice;
    private final boolean mAvailable;

    public BYDAutoSettingDevice(Context context) {
        mDevice    = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME);
        mAvailable = (mDevice != null);
        FileLogger.d(TAG, "BYDAutoSettingDevice available=" + mAvailable);
    }

    public boolean isAvailable() {
        return mAvailable;
    }

    // ==================== 已知设置项 ====================

    public int getACBTWind() {
        return mAvailable ? BYDReflectUtil.callIntMethod(mDevice, "getACBTWind") : -1;
    }

    public int setACBTWind(int v) {
        return mAvailable ? BYDReflectUtil.callIntMethod(mDevice, "setACBTWind", v) : -1;
    }

    public int getEnergyFeedback() {
        return mAvailable ? BYDReflectUtil.callIntMethod(mDevice, "getEnergyFeedback") : -1;
    }

    public int setEnergyFeedback(int v) {
        return mAvailable ? BYDReflectUtil.callIntMethod(mDevice, "setEnergyFeedback", v) : -1;
    }

    public int getSOCTarget() {
        return mAvailable ? BYDReflectUtil.callIntMethod(mDevice, "getSOCTarget") : -1;
    }

    public int getChargingPort() {
        return mAvailable ? BYDReflectUtil.callIntMethod(mDevice, "getChargingPort") : -1;
    }

    public int setChargingPort(int v) {
        return mAvailable ? BYDReflectUtil.callIntMethod(mDevice, "setChargingPort", v) : -1;
    }

    // ==================== 座椅通风/加热 ====================
    public static final int SEAT_DRIVER = 0;
    public static final int SEAT_PASSENGER = 1;

    public int getSeatHeatingState(int area) {
        return mAvailable ? BYDReflectUtil.callIntMethod(mDevice, "getSeatHeatingState", area) : -1;
    }

    public int setSeatHeatingState(int area, int state) {
        return mAvailable ? BYDReflectUtil.callIntMethod(mDevice, "setSeatHeatingState", area, state) : -1;
    }

    public int getSeatVentilatingState(int area) {
        return mAvailable ? BYDReflectUtil.callIntMethod(mDevice, "getSeatVentilatingState", area) : -1;
    }

    public int setSeatVentilatingState(int area, int state) {
        return mAvailable ? BYDReflectUtil.callIntMethod(mDevice, "setSeatVentilatingState", area, state) : -1;
    }

    // ==================== 全量刷新 ====================

    /**
     * 请求 SDK 主动推送所有设置状态（触发 onDataChanged 回调）
     */
    public void getAllStatus() {
        if (!mAvailable) return;
        BYDReflectUtil.callVoidMethod(mDevice, "getAllStatus");
    }
}
