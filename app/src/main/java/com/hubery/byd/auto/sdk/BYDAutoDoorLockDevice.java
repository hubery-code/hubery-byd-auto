package com.hubery.byd.auto.sdk;

import android.content.Context;
import com.hubery.byd.auto.util.FileLogger;

/**
 * BYD 车门锁控制设备封装
 * 对应 bydservice.android.hardware.bydauto.doorlock.BYDAutoDoorLockDevice
 */
public class BYDAutoDoorLockDevice {
    private static final String TAG = "BYDAutoDoorLockDevice";
    private static final String CLASS_NAME =
            "bydservice.android.hardware.bydauto.doorlock.BYDAutoDoorLockDevice";

    // ==================== 车门区域常量 ====================

    /** 主驾 */
    public static final int AREA_MAIN      = 0;
    /** 副驾 */
    public static final int AREA_PASSENGER = 1;
    /** 左后 */
    public static final int AREA_REAR_LEFT = 2;
    /** 右后 */
    public static final int AREA_REAR_RIGHT = 3;

    // ==================== 内部字段 ====================

    private final Object  mDevice;
    private final boolean mAvailable;

    public BYDAutoDoorLockDevice(Context context) {
        mDevice    = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME);
        mAvailable = (mDevice != null);
        FileLogger.d(TAG, "BYDAutoDoorLockDevice available=" + mAvailable);
    }

    public boolean isAvailable() {
        return mAvailable;
    }

    // ==================== 状态查询 ====================

    /**
     * 获取指定区域车门锁状态
     *
     * @param area AREA_MAIN / AREA_PASSENGER / AREA_REAR_LEFT / AREA_REAR_RIGHT
     * @return 锁状态，-1 表示不可用
     */
    public int getDoorLockStatus(int area) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getDoorLockStatus", area);
    }

    // ==================== 控制方法 ====================

    /**
     * 锁门（全车）
     * 通过反射调用 postEvent(1, 0, 1, null) 实现
     */
    public void lockDoors() {
        if (!mAvailable) return;
        try {
            java.lang.reflect.Method method = mDevice.getClass()
                    .getMethod("postEvent", int.class, int.class, int.class, Object.class);
            method.invoke(mDevice, 1, 0, 1, null);
            FileLogger.d(TAG, "lockDoors: postEvent(1, 0, 1, null) invoked");
        } catch (Exception e) {
            FileLogger.e(TAG, "lockDoors failed: " + e.getMessage());
        }
    }

    /**
     * 解锁（全车）
     * 通过反射调用 postEvent(1, 0, 0, null) 实现
     */
    public void unlockDoors() {
        if (!mAvailable) return;
        try {
            java.lang.reflect.Method method = mDevice.getClass()
                    .getMethod("postEvent", int.class, int.class, int.class, Object.class);
            method.invoke(mDevice, 1, 0, 0, null);
            FileLogger.d(TAG, "unlockDoors: postEvent(1, 0, 0, null) invoked");
        } catch (Exception e) {
            FileLogger.e(TAG, "unlockDoors failed: " + e.getMessage());
        }
    }
}
