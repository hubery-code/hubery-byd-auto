package com.hubery.byd.auto.sdk;

import android.content.Context;
import com.hubery.byd.auto.util.FileLogger;

/**
 * BYD 车身设备封装
 * 对应 bydservice.android.hardware.bydauto.bodywork.BYDAutoBodyworkDevice
 */
public class BYDAutoBodyworkDevice {
    private static final String TAG = "BYDAutoBodyworkDevice";
    private static final String CLASS_NAME =
            "bydservice.android.hardware.bydauto.bodywork.BYDAutoBodyworkDevice";

    // ==================== 车门区域常量 ====================

    /** 主驾车门 */
    public static final int DRIVER_DOOR    = 1;
    /** 副驾车门 */
    public static final int PASSENGER_DOOR = 2;
    /** 左后车门 */
    public static final int REAR_LEFT      = 3;
    /** 右后车门 */
    public static final int REAR_RIGHT     = 4;
    /** 后备箱 */
    public static final int TRUNK          = 5;
    /** 发动机盖 */
    public static final int HOOD           = 6;

    // ==================== 内部字段 ====================

    private final Object  mDevice;
    private final boolean mAvailable;

    public BYDAutoBodyworkDevice(Context context) {
        mDevice    = BYDReflectUtil.getDeviceInstance(context, CLASS_NAME);
        mAvailable = (mDevice != null);
        FileLogger.d(TAG, "BYDAutoBodyworkDevice available=" + mAvailable);
    }

    public boolean isAvailable() {
        return mAvailable;
    }

    // ==================== 状态查询 ====================

    /**
     * 获取车门状态
     *
     * @param area DRIVER_DOOR / PASSENGER_DOOR / REAR_LEFT / REAR_RIGHT / TRUNK / HOOD
     * @return 车门状态，-1 表示不可用
     */
    public int getDoorState(int area) {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getDoorState", area);
    }

    /** 获取报警状态 */
    public int getAlarmState() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getAlarmState");
    }

    /** 获取车辆类型 */
    public int getAutoType() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getAutoType");
    }

    /**
     * 获取车辆 VIN 码（返回字符串）
     *
     * @return VIN 字符串，失败时返回空字符串
     */
    public String getAutoVIN() {
        if (!mAvailable) return "";
        Object result = BYDReflectUtil.callObjectMethod(mDevice, "getAutoVIN");
        return result != null ? result.toString() : "";
    }

    /** 获取电池电量百分比 */
    public int getBatteryCapacity() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getBatteryCapacity");
    }

    /** 获取电池电量值 */
    public int getBatteryPowerValue() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getBatteryPowerValue");
    }

    /** 获取电池电压等级 */
    public int getBatteryVoltageLevel() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getBatteryVoltageLevel");
    }

    /** 获取动力等级 */
    public int getPowerLevel() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getPowerLevel");
    }

    /** 获取能源类型（纯电/混动/燃油等） */
    public int getEnergyType() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getEnergyType");
    }

    /** 获取天窗配置 */
    public int getMoonRoofConfig() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getMoonRoofConfig");
    }

    /** 获取天窗初始状态 */
    public int getSunroofInitState() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getSunroofInitState");
    }

    /** 获取雨感关窗状态 */
    public int getRainCloseWindow() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getRainCloseWindow");
    }

    /** 获取车型名称编码 */
    public int getAutoModelName() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getAutoModelName");
    }

    /** 获取整车系统状态 */
    public int getAutoSystemState() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getAutoSystemState");
    }

    /** 获取燃油/电量低电警告状态 */
    public int getFuelElecLowPower() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getFuelElecLowPower");
    }

    /** 获取动力日间模式 */
    public int getPowerDayMode() {
        if (!mAvailable) return -1;
        return BYDReflectUtil.callIntMethod(mDevice, "getPowerDayMode");
    }

    // ==================== 监听器 & 全量刷新 ====================

    /**
     * 请求 SDK 主动推送所有车身状态（触发 onDataChanged 回调）
     */
    public void getAllStatus() {
        if (!mAvailable) return;
        BYDReflectUtil.callVoidMethod(mDevice, "getAllStatus");
    }

    /**
     * 注册事件监听器（通过动态代理桥接真实 SDK 接口）
     *
     * @param callback 事件回调
     * @param context  Context，用于加载 bydservice.jar 中的类
     */
    public void registerListener(BYDEventListener.OnBYDEventCallback callback, Context context) {
        if (!mAvailable) return;
        String listenerClass =
                "bydservice.android.hardware.bydauto.bodywork.AbsBYDAutoBodyworkListener";
        Object proxy = BYDEventListener.createProxy(context, listenerClass, callback);
        if (proxy != null) {
            BYDReflectUtil.registerListener(mDevice, proxy);
            FileLogger.i(TAG, "registerListener OK via " + listenerClass);
        } else {
            FileLogger.e(TAG, "registerListener FAILED: proxy creation returned null");
        }
    }
}
