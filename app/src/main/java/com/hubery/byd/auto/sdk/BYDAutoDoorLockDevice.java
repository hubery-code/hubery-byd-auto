package com.hubery.byd.auto.sdk;

import android.content.Context;

public class BYDAutoDoorLockDevice {
    private static final String CLASS_NAME = "bydservice.android.hardware.bydauto.doorlock.BYDAutoDoorLockDevice";
    private Object mDevice;
    private boolean mAvailable = false;

    public BYDAutoDoorLockDevice(Context context) {
        mDevice = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME);
        mAvailable = (mDevice != null);
    }
    public boolean isAvailable() { return mAvailable; }
    public int getDoorLockStatus(int area) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getDoorLockStatus", area);
    }
}
