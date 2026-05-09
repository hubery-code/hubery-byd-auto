package com.hubery.byd.auto.sdk;

import android.content.Context;
import android.util.Log;
import com.hubery.byd.auto.util.FileLogger;

/**
 * BYD 空调控制设备封装
 * 对应 bydservice.android.hardware.bydauto.ac.BYDAutoAcDevice
 */
public class BYDAutoAcDevice {
    private static final String TAG = "BYDAutoAcDevice";
    private static final String CLASS_NAME = "bydservice.android.hardware.bydauto.ac.BYDAutoAcDevice";

    // 状态常量
    public static final int AC_POWER_OFF = 0;
    public static final int AC_POWER_ON = 1;
    public static final int AC_COMPRESSOR_OFF = 0;
    public static final int AC_COMPRESSOR_ON = 1;
    public static final int AC_CYCLEMODE_OUTLOOP = 0; // 外循环
    public static final int AC_CYCLEMODE_INLOOP = 1;  // 内循环
    public static final int AC_CTRLMODE_MANUAL = 0;
    public static final int AC_CTRLMODE_AUTO = 1;

    // 出风模式（推测值，需车机验证）
    public static final int AC_WINDMODE_FACE = 0;      // 吹面
    public static final int AC_WINDMODE_FOOT = 1;      // 吹脚
    public static final int AC_WINDMODE_FACE_FOOT = 2; // 吹面吹脚
    public static final int AC_WINDMODE_DEFROST = 3;   // 除霜

    // 区域
    public static final int AREA_DRIVER = 0;     // 主驾
    public static final int AREA_PASSENGER = 1;  // 副驾
    public static final int AREA_REAR = 2;       // 后排

    // 调用来源（source）
    public static final int SOURCE_APP = 1;

    private Object mDevice;
    private boolean mAvailable = false;

    public BYDAutoAcDevice(Context context) {
        mDevice = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME);
        mAvailable = (mDevice != null);
        FileLogger.d(TAG, "BYDAutoAcDevice available=" + mAvailable);
    }

    public boolean isAvailable() {
        return mAvailable;
    }

    // ==================== 控制方法 ====================

    /** 开启空调 */
    public int start() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "start", SOURCE_APP);
    }

    /** 关闭空调 */
    public int stop() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "stop", SOURCE_APP);
    }

    /** 开启后排空调 */
    public int startRearAc() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "startRearAc", SOURCE_APP);
    }

    /** 关闭后排空调 */
    public int stopRearAc() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "stopRearAc", SOURCE_APP);
    }

    /** 设置空调控制方式（手动/自动） */
    public int setAcControlMode(int mode) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setAcControlMode", SOURCE_APP, mode);
    }

    /** 设置循环方式（内循环/外循环） */
    public int setAcCycleMode(int mode) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setAcCycleMode", SOURCE_APP, mode);
    }

    /** 设置出风模式 */
    public int setAcWindMode(int mode) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setAcWindMode", SOURCE_APP, mode);
    }

    /** 设置除霜状态 */
    public int setAcDefrostState(int state) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setAcDefrostState", SOURCE_APP, state);
    }

    /** 设置风量档位 */
    public int setAcWindLevel(int level) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setAcWindLeve", SOURCE_APP, level);
    }

    /** 设置温度
     * @param type 区域类型
     * @param value 温度值（需确认单位：摄氏度×10？）
     * @param tempSource 温度来源
     * @param unit 单位
     */
    public int setAcTemperature(int type, int value, int tempSource, int unit) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setAcTemprature", type, value, tempSource, unit);
    }

    /** 设置主副驾温度分控模式 */
    public int setAcTemperatureControlMode(int mode) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setAcTemperatureControlMode", SOURCE_APP, mode);
    }

    /** 设置通风功能 */
    public int setAcVentilationState(int state) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setAcVentilationState", SOURCE_APP, state);
    }

    // ==================== 状态获取 ====================

    public int getAcStartState() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getAcStartState");
    }

    public int getAcCompressorMode() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getAcCompressorMode");
    }

    public int getAcCycleMode() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getAcCycleMode");
    }

    public int getAcWindMode() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getAcWindMode");
    }

    public int getAcWindLevel() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getAcWindLevel");
    }

    public int getTemprature(int area) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getTemprature", area);
    }

    public int getAcDefrostState(int area) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getAcDefrostState", area);
    }

    public int getRearAcStartState() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getRearAcStartState");
    }
}
