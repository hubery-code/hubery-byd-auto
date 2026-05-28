package com.hubery.byd.auto.sdk;

import android.content.Context;
import com.hubery.byd.auto.util.FileLogger;

public class BYDAutoLightDevice {
    private static final String TAG = "BYDAutoLightDevice";
    private static final String CLASS_NAME =
            "bydservice.android.hardware.bydauto.light.BYDAutoLightDevice";

    private final Object mDevice;
    private final boolean mAvailable;

    public BYDAutoLightDevice(Context context) {
        mDevice = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME);
        mAvailable = (mDevice != null);
        FileLogger.d(TAG, "BYDAutoLightDevice available=" + mAvailable);
    }

    public boolean isAvailable() {
        return mAvailable;
    }

    /**
     * 设置日间行车灯状态
     * @param state 状态
     */
    public int setDayTimeLightState(int state) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setDayTimeLightState", state);
    }

    /**
     * 获取日间行车灯状态
     */
    public int getDayTimeLightState() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getDayTimeLightState");
    }
}
