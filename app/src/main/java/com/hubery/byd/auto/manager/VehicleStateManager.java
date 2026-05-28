package com.hubery.byd.auto.manager;

import android.content.Context;
import com.hubery.byd.auto.sdk.BYDAutoAcDevice;
import com.hubery.byd.auto.sdk.BYDAutoBodyworkDevice;
import com.hubery.byd.auto.sdk.BYDEventListener;
import com.hubery.byd.auto.util.FileLogger;

/**
 * 车辆状态管理器（单例）
 *
 * 统一持有所有车辆设备状态，对外暴露状态快照和监听接口。
 * 通过调用 {@link #init(Context, OnStateUpdateListener)} 启动监听。
 */
public class VehicleStateManager {
    private static final String TAG = "VehicleStateManager";
    private static volatile VehicleStateManager sInstance;

    private Context mContext;

    // ==================== 状态字段（volatile 保证多线程可见） ====================

    public volatile int    acStartState       = -1;
    public volatile int    acCycleMode        = -1;
    public volatile int    acWindMode         = -1;
    public volatile int    acWindLevel        = -1;
    public volatile int    acDriverTemp       = -1;
    public volatile int    acPassengerTemp    = -1;
    public volatile int    acDefrostFront     = -1;
    public volatile int    acDefrostRear      = -1;
    public volatile int    doorLockMain       = -1;
    public volatile int    doorLockPassenger  = -1;
    public volatile String vin                = "";
    public volatile int    batteryLevel       = -1;
    public volatile int    energyType         = -1;

    // ==================== 监听器接口 ====================

    public interface OnStateUpdateListener {
        void onAcStateUpdated(VehicleStateManager state);
        void onBodyworkUpdated(VehicleStateManager state);
    }

    private OnStateUpdateListener mListener;

    // ==================== 单例 ====================

    private VehicleStateManager() {}

    public static VehicleStateManager getInstance() {
        if (sInstance == null) {
            synchronized (VehicleStateManager.class) {
                if (sInstance == null) sInstance = new VehicleStateManager();
            }
        }
        return sInstance;
    }

    // ==================== 初始化 ====================

    /**
     * 初始化并启动各设备监听。
     *
     * @param context  Application Context
     * @param listener 状态更新回调，可传 null
     */
    public void init(Context context, OnStateUpdateListener listener) {
        mContext  = context.getApplicationContext();
        mListener = listener;
        setupAcListener();
        setupBodyworkListener();
    }

    // ==================== 空调监听 ====================

    private void setupAcListener() {
        BYDAutoAcDevice ac = new BYDAutoAcDevice(mContext);
        if (!ac.isAvailable()) {
            FileLogger.e(TAG, "AC device not available");
            return;
        }

        BYDEventListener.OnBYDEventCallback callback = new BYDEventListener.OnBYDEventCallback() {
            @Override
            public void onDataChanged(int deviceType, int eventType, int value,
                                      double doubleValue, byte[] bufData, Object data) {
                FileLogger.d(TAG, "AC event: deviceType=" + deviceType
                        + " eventType=" + eventType + " value=" + value);
                refreshAcState(ac);
                if (mListener != null) mListener.onAcStateUpdated(VehicleStateManager.this);
            }

            @Override
            public void onError(int code, String msg) {
                FileLogger.e(TAG, "AC error: " + code + " " + msg);
            }
        };

        ac.registerListener(mContext, callback);
        ac.getAllStatus();
    }

    private void refreshAcState(BYDAutoAcDevice ac) {
        acStartState    = ac.getAcStartState();
        acCycleMode     = ac.getAcCycleMode();
        acWindMode      = ac.getAcWindMode();
        acWindLevel     = ac.getAcWindLevel();
        acDriverTemp    = ac.getTemprature(BYDAutoAcDevice.AREA_DRIVER);
        acPassengerTemp = ac.getTemprature(BYDAutoAcDevice.AREA_PASSENGER);
        acDefrostFront  = ac.getAcDefrostState(BYDAutoAcDevice.AC_DEFROST_FRONT);
        acDefrostRear   = ac.getAcDefrostState(BYDAutoAcDevice.AC_DEFROST_REAR);
    }

    // ==================== 车身监听 ====================

    private void setupBodyworkListener() {
        BYDAutoBodyworkDevice body = new BYDAutoBodyworkDevice(mContext);
        if (!body.isAvailable()) {
            FileLogger.e(TAG, "Bodywork device not available");
            return;
        }

        BYDEventListener.OnBYDEventCallback callback = new BYDEventListener.OnBYDEventCallback() {
            @Override
            public void onDataChanged(int deviceType, int eventType, int value,
                                      double doubleValue, byte[] bufData, Object data) {
                refreshBodyworkState(body);
                if (mListener != null) mListener.onBodyworkUpdated(VehicleStateManager.this);
            }

            @Override
            public void onError(int code, String msg) {
                FileLogger.e(TAG, "Bodywork error: " + code + " " + msg);
            }
        };

        body.registerListener(callback, mContext);
        body.getAllStatus();
    }

    private void refreshBodyworkState(BYDAutoBodyworkDevice body) {
        vin               = body.getAutoVIN();
        batteryLevel      = body.getBatteryCapacity();
        energyType        = body.getEnergyType();
        doorLockMain      = body.getDoorState(BYDAutoBodyworkDevice.DRIVER_DOOR);
        doorLockPassenger = body.getDoorState(BYDAutoBodyworkDevice.PASSENGER_DOOR);
    }

    // ==================== 销毁 ====================

    public void destroy() {
        sInstance = null;
    }
}
