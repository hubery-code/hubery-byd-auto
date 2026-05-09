package com.hubery.byd.auto.sdk;

import android.content.Context;
import android.util.Log;
import com.hubery.byd.auto.util.FileLogger;

public class BYDAutoBodyworkDevice {
    private static final String TAG = "BYDAutoBodyworkDevice";
    private static final String CLASS_NAME = "bydservice.android.hardware.bydauto.bodywork.BYDAutoBodyworkDevice";

    public static final int AREA_DRIVER_DOOR = 0;
    public static final int AREA_PASSENGER_DOOR = 1;
    public static final int AREA_REAR_LEFT_DOOR = 2;
    public static final int AREA_REAR_RIGHT_DOOR = 3;
    public static final int AREA_TRUNK = 4;
    public static final int AREA_ENGINE_HOOD = 5;

    public static final int DOOR_CLOSED = 0;
    public static final int DOOR_OPEN = 1;

    private Object mDevice;
    private boolean mAvailable = false;

    public BYDAutoBodyworkDevice(Context context) {
        mDevice = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME);
        mAvailable = (mDevice != null);
        FileLogger.d(TAG, "available=" + mAvailable);
    }

    public boolean isAvailable() { return mAvailable; }

    public String getAutoVIN() {
        if (!mAvailable) return null;
        try {
            return (String) mDevice.getClass().getMethod("getAutoVIN").invoke(mDevice);
        } catch (Exception e) {
            FileLogger.e(TAG, "getAutoVIN error: " + e.getMessage());
            return null;
        }
    }

    public int getAutoModelName() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getAutoModelName");
    }

    public int getAutoSystemState() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getAutoSystemState");
    }

    public int getDoorState(int area) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getDoorState", area);
    }

    public int getWindowState(int area) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getWindowState", area);
    }

    public int getWindowOpenPercent() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getWindowOpenPercent");
    }

    public int getBatteryVoltageLevel() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getBatteryVoltageLevel");
    }

    public int getPowerLevel() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getPowerLevel");
    }

    public double getSteeringWheelValue(int type) {
        if (!mAvailable) return -1;
        try {
            return (double) mDevice.getClass().getMethod("getSteeringWheelValue", int.class).invoke(mDevice, type);
        } catch (Exception e) {
            FileLogger.e(TAG, "getSteeringWheelValue error: " + e.getMessage());
            return -1;
        }
    }

    public int getFuelElecLowPower() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getFuelElecLowPower");
    }

    public int getAlarmState() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getAlarmState");
    }

    public int getMoonRoofConfig() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getMoonRoofConfig");
    }
}
