package com.hubery.byd.auto.sdk;

import android.content.Context;
import com.hubery.byd.auto.util.FileLogger;

/**
 * BYD 空调控制设备封装
 * 对应 bydservice.android.hardware.bydauto.ac.BYDAutoAcDevice
 *
 * 所有控制方法的第一个参数 source 固定传 SOURCE_APP=1，
 * 表示操作来源为车机 App。
 */
public class BYDAutoAcDevice {
    private static final String TAG = "BYDAutoAcDevice";
    private static final String CLASS_NAME =
            "bydservice.android.hardware.bydauto.ac.BYDAutoAcDevice";

    // ==================== 空调状态常量 ====================

    public static final int AC_POWER_OFF = 0;
    public static final int AC_POWER_ON  = 1;

    /** 压缩机模式 */
    public static final int AC_COMPRESSOR_OFF = 0;
    public static final int AC_COMPRESSOR_ON  = 1;

    /** 循环模式 */
    public static final int AC_CYCLEMODE_OUTLOOP = 0; // 外循环
    public static final int AC_CYCLEMODE_INLOOP  = 1; // 内循环

    /** 控制模式 */
    public static final int AC_CTRLMODE_MANUAL = 0;
    public static final int AC_CTRLMODE_AUTO   = 1;

    /** 出风模式（从逆向确认） */
    public static final int AC_WINDMODE_FACE           = 1; // 吹面
    public static final int AC_WINDMODE_FACEFOOT       = 2; // 吹面吹脚
    /** @deprecated Use {@link #AC_WINDMODE_FACEFOOT} */
    public static final int AC_WINDMODE_FACE_FOOT      = AC_WINDMODE_FACEFOOT; // 向后兼容别名
    public static final int AC_WINDMODE_FOOT           = 3; // 吹脚
    public static final int AC_WINDMODE_FOOTDEFROST    = 4; // 吹脚除霜
    public static final int AC_WINDMODE_DEFROST        = 5; // 除霜
    public static final int AC_WINDMODE_FACEFOOTDEFROST = 6; // 全部除霜
    public static final int AC_WINDMODE_FACEDEFROST    = 7; // 吹面除霜

    /** 温区 */
    public static final int AREA_DRIVER    = 0; // 主驾
    public static final int AREA_PASSENGER = 1; // 副驾

    /** 除霜区域 */
    public static final int AC_DEFROST_FRONT = 1; // 前除霜
    public static final int AC_DEFROST_REAR  = 2; // 后除霜

    /** 操作来源 */
    public static final int SOURCE_APP = 1;

    // ==================== 内部字段 ====================

    private final Object  mDevice;
    private final boolean mAvailable;

    public BYDAutoAcDevice(Context context) {
        mDevice    = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME);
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

    /**
     * 设置空调控制方式
     * @param mode AC_CTRLMODE_MANUAL / AC_CTRLMODE_AUTO
     */
    public int setAcControlMode(int mode) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setAcControlMode", SOURCE_APP, mode);
    }

    /**
     * 设置循环方式
     * @param mode AC_CYCLEMODE_OUTLOOP / AC_CYCLEMODE_INLOOP
     */
    public int setAcCycleMode(int mode) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setAcCycleMode", SOURCE_APP, mode);
    }

    /**
     * 设置出风模式
     * @param mode AC_WINDMODE_* 常量之一
     */
    public int setAcWindMode(int mode) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setAcWindMode", SOURCE_APP, mode);
    }

    /**
     * 设置风量档位
     * @param level 风量级别（1~N）
     */
    public int setAcWindLevel(int level) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setAcWindLevel", SOURCE_APP, level);
    }

    /**
     * 设置温度
     * @param type       温区类型（AREA_DRIVER / AREA_PASSENGER）
     * @param value      温度值
     * @param tempSource 温度来源
     * @param unit       单位
     */
    public int setAcTemperature(int type, int value, int tempSource, int unit) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setAcTemperature", type, value, tempSource, unit);
    }

    /**
     * 设置主副驾温度分控模式
     * @param mode 控制模式
     */
    public int setAcTemperatureControlMode(int mode) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setAcTemperatureControlMode", SOURCE_APP, mode);
    }

    /**
     * 设置通风功能状态
     * @param state 0=关闭, 1=开启
     */
    public int setAcVentilationState(int state) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setAcVentilationState", SOURCE_APP, state);
    }

    /**
     * 设置除霜状态
     * @param area  AC_DEFROST_FRONT / AC_DEFROST_REAR
     * @param state 0=关闭, 1=开启
     */
    public int setAcDefrostState(int area, int state) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setAcDefrostState", SOURCE_APP, area, state);
    }

    /**
     * 设置压缩机模式
     * @param mode 压缩机模式
     */
    public int setAcCompressorMode(int mode) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setAcCompressorMode", SOURCE_APP, mode);
    }

    /**
     * 设置最大制冷状态
     * @param state 0=关闭, 1=开启
     */
    public int setAcMaxCoolingState(int state) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setAcMaxCoolingState", state);
    }

    /** 设置后排空调控制模式 */
    public int setRearAcControlMode(int mode) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setRearAcControlMode", SOURCE_APP, mode);
    }

    /** 设置后排空调风量 */
    public int setRearAcWindLevel(int level) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setRearAcWindLevel", SOURCE_APP, level);
    }

    /** 设置后排空调出风模式 */
    public int setRearAcWindMode(int mode) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "setRearAcWindMode", SOURCE_APP, mode);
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

    /** @param area AREA_DRIVER / AREA_PASSENGER */
    public int getTemprature(int area) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getTemprature", area);
    }

    /** @param area AC_DEFROST_FRONT / AC_DEFROST_REAR */
    public int getAcDefrostState(int area) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getAcDefrostState", area);
    }

    public int getRearAcStartState() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getRearAcStartState");
    }

    public int getAcControlMode() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getAcControlMode");
    }

    public int getAcVentilationState() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getAcVentilationState");
    }

    // ==================== 监听器 & 全量刷新 ====================

    /**
     * 注册事件监听器（通过动态代理桥接真实 SDK 接口）
     *
     * @param context  Context，用于加载 bydservice.jar 中的类
     * @param callback 事件回调
     */
    public void registerListener(Context context, BYDEventListener.OnBYDEventCallback callback) {
        if (!mAvailable) return;
        // 优先尝试 AbsBYDAutoAcListener，其次通用接口
        String[] listenerClassNames = {
                "bydservice.android.hardware.bydauto.ac.AbsBYDAutoAcListener",
                "bydservice.android.hardware.IBYDAutoListener"
        };
        for (String lcn : listenerClassNames) {
            Object proxy = BYDEventListener.createProxy(context, lcn, callback);
            if (proxy != null) {
                BYDReflectUtil.registerListener(mDevice, proxy);
                FileLogger.i(TAG, "registerListener OK via " + lcn);
                return;
            }
        }
        FileLogger.e(TAG, "registerListener FAILED: no suitable listener class found");
    }

    /**
     * 请求 SDK 主动推送所有空调状态（触发 onDataChanged 回调）
     */
    public void getAllStatus() {
        if (!mAvailable) return;
        BYDReflectUtil.callVoidMethod(mDevice, "getAllStatus");
    }
}
