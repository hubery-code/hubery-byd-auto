package com.hubery.byd.auto.sdk;

import android.content.Context;

public class BYDAutoSettingDevice {
    private static final String CLASS_NAME = "bydservice.android.hardware.bydauto.setting.BYDAutoSettingDevice";
    private Object mDevice;
    private boolean mAvailable = false;

    public BYDAutoSettingDevice(Context context) {
        mDevice = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME);
        mAvailable = (mDevice != null);
    }
    public boolean isAvailable() { return mAvailable; }

    public int getACBTWind() { return mAvailable ? BYDReflectUtil.callIntMethod(mDevice, "getACBTWind") : -1; }
    public int setACBTWind(int v) { return mAvailable ? BYDReflectUtil.callIntMethod(mDevice, "setACBTWind", v) : -1; }
    public int getEnergyFeedback() { return mAvailable ? BYDReflectUtil.callIntMethod(mDevice, "getEnergyFeedback") : -1; }
    public int setEnergyFeedback(int v) { return mAvailable ? BYDReflectUtil.callIntMethod(mDevice, "setEnergyFeedback", v) : -1; }
    public int getSOCTarget() { return mAvailable ? BYDReflectUtil.callIntMethod(mDevice, "getSOCTarget") : -1; }
    public int getChargingPort() { return mAvailable ? BYDReflectUtil.callIntMethod(mDevice, "getChargingPort") : -1; }
    public int setChargingPort(int v) { return mAvailable ? BYDReflectUtil.callIntMethod(mDevice, "setChargingPort", v) : -1; }
}
