package com.hubery.byd.auto.sdk;

import android.content.Context;
import com.hubery.byd.auto.util.FileLogger;

public class BYDAutoTyreDevice {
    private static final String TAG = "BYDAutoTyreDevice";
    private static final String CLASS_NAME =
            "bydservice.android.hardware.bydauto.tyre.BYDAutoTyreDevice";

    private final Object mDevice;
    private final boolean mAvailable;

    public BYDAutoTyreDevice(Context context) {
        mDevice = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME);
        mAvailable = (mDevice != null);
        FileLogger.d(TAG, "BYDAutoTyreDevice available=" + mAvailable);
    }

    public boolean isAvailable() {
        return mAvailable;
    }

    /**
     * 获取胎压值
     * @param index 轮胎序号
     */
    public int getTyrePressureValue(int index) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getTyrePressureValue", index);
    }
}
