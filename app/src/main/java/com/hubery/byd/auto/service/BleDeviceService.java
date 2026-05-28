package com.hubery.byd.auto.service;

import android.annotation.SuppressLint;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattServer;
import android.bluetooth.BluetoothGattServerCallback;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelUuid;
import android.util.Log;

import com.hubery.byd.auto.sdk.BYDAutoAcDevice;
import com.hubery.byd.auto.sdk.BYDAutoBodyworkDevice;
import com.hubery.byd.auto.sdk.BYDAutoDoorLockDevice;
import com.hubery.byd.auto.util.FileLogger;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * BLE GATT Server — 车机作为外设，等待蓝牙按键连接并接受指令
 *
 * 指令协议 (UTF-8 文本写入 FFE1 特征值):
 *   单条指令:  "<cmdId>"             例如 "1"  → 开空调
 *   带参数:    "<cmdId>:<param>"     例如 "17:240" → 设主驾温度 24.0℃
 *   多条指令:  "<cmd1>,<cmd2>"      例如 "5,17:250"
 *
 * 指令 ID 映射 (来自 onekeylink.apk 逆向):
 *   1  = 开空调 (BYDAcStartAction)
 *   2  = 关空调 (BYDAcStopAction)
 *   3  = 开后排空调 (BYDAcRearStartAction)
 *   4  = 关后排空调 (BYDAcRearStopAction)
 *   5  = 内循环 (BYDAcCycleModeInloopAction)
 *   6  = 外循环 (BYDAcCycleModeOutloopAction)
 *   7  = 开前除霜 (BYDAcFrontDefrostOnAction)
 *   8  = 关前除霜 (BYDAcFrontDefrostOffAction)
 *   9  = 开后除霜 (BYDAcRearDefrostOnAction)
 *   10 = 关后除霜 (BYDAcRearDefrostOffAction)
 *   11 = 风量加 (BYDAcWindLevelUpAction)
 *   12 = 风量减 (BYDAcWindLevelDownAction)
 *   13 = 出风模式: 吹面 (BYDAcWindModeFaceAction)
 *   14 = 出风模式: 吹脚 (BYDAcWindModeFootAction)
 *   15 = 出风模式: 吹面+脚 (BYDAcWindModeFaceFootAction)
 *   16 = 出风模式: 除霜 (BYDAcWindModeDefrostAction)
 *   17 = 主驾升温 (BYDAcDriverTempUpAction) — param: 目标温度×10
 *   18 = 主驾降温 (BYDAcDriverTempDownAction) — param: 目标温度×10
 *   19 = 副驾升温 (BYDAcPassengerTempUpAction) — param: 目标温度×10
 *   20 = 副驾降温 (BYDAcPassengerTempDownAction) — param: 目标温度×10
 *   21 = 自动模式 (BYDAcAutoModeAction)
 *   22 = 手动模式 (BYDAcManualModeAction)
 *   30 = 锁车 (BYDDoorLockAction)
 *   31 = 解锁 (BYDDoorUnlockAction)
 *   40 = 开天窗 (BYDSunroofOpenAction) — 通过车身事件发送
 *   41 = 关天窗 (BYDSunroofCloseAction)
 *   50 = 查询全量状态 (BYDQueryAllStatusAction)
 */
public class BleDeviceService extends Service {
    private static final String TAG = "BleDeviceService";

    // 默认 Service/Characteristic UUID (与主流蓝牙按键兼容)
    public static final UUID SERVICE_UUID       = UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb");
    public static final UUID CHARACTERISTIC_UUID = UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb");

    private BluetoothManager mBluetoothManager;
    private BluetoothGattServer mGattServer;
    private BluetoothLeAdvertiser mAdvertiser;
    private final List<BluetoothDevice> mConnectedDevices = new ArrayList<>();
    private final Handler mMainHandler = new Handler(Looper.getMainLooper());

    @Override
    public void onCreate() {
        super.onCreate();
        FileLogger.d(TAG, "BleDeviceService created, starting GATT Server...");
        startGattServer();
    }

    @SuppressLint("MissingPermission")
    private void startGattServer() {
        mBluetoothManager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        if (mBluetoothManager == null) {
            FileLogger.e(TAG, "BluetoothManager is null");
            return;
        }

        BluetoothAdapter adapter = mBluetoothManager.getAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            FileLogger.e(TAG, "Bluetooth not enabled");
            return;
        }

        mGattServer = mBluetoothManager.openGattServer(this, mGattServerCallback);
        if (mGattServer == null) {
            FileLogger.e(TAG, "Unable to create GATT server");
            return;
        }

        // 注册 BLE Service 和 Characteristic
        BluetoothGattService service = new BluetoothGattService(
                SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY);
        BluetoothGattCharacteristic characteristic = new BluetoothGattCharacteristic(
                CHARACTERISTIC_UUID,
                BluetoothGattCharacteristic.PROPERTY_WRITE
                        | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                        | BluetoothGattCharacteristic.PROPERTY_READ
                        | BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PERMISSION_WRITE
                        | BluetoothGattCharacteristic.PERMISSION_READ
        );
        service.addCharacteristic(characteristic);
        mGattServer.addService(service);

        // 开始 BLE 广播
        mAdvertiser = adapter.getBluetoothLeAdvertiser();
        if (mAdvertiser != null) {
            AdvertiseSettings settings = new AdvertiseSettings.Builder()
                    .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                    .setConnectable(true)
                    .setTimeout(0)
                    .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                    .build();

            AdvertiseData data = new AdvertiseData.Builder()
                    .setIncludeDeviceName(true)
                    .addServiceUuid(new ParcelUuid(SERVICE_UUID))
                    .build();

            mAdvertiser.startAdvertising(settings, data, mAdvertiseCallback);
            FileLogger.d(TAG, "BLE Advertising started (UUID: " + SERVICE_UUID + ")");
        } else {
            FileLogger.e(TAG, "BluetoothLeAdvertiser is null — device may not support BLE advertising");
        }
    }

    private final AdvertiseCallback mAdvertiseCallback = new AdvertiseCallback() {
        @Override public void onStartSuccess(AdvertiseSettings s) { FileLogger.d(TAG, "Advertise success"); }
        @Override public void onStartFailure(int errorCode)       { FileLogger.e(TAG, "Advertise failed: " + errorCode); }
    };

    @SuppressLint("MissingPermission")
    private final BluetoothGattServerCallback mGattServerCallback = new BluetoothGattServerCallback() {
        @Override
        public void onConnectionStateChange(BluetoothDevice device, int status, int newState) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                FileLogger.d(TAG, "Device connected: " + device.getAddress());
                mConnectedDevices.add(device);
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                FileLogger.d(TAG, "Device disconnected: " + device.getAddress());
                mConnectedDevices.remove(device);
            }
        }

        @Override
        public void onCharacteristicWriteRequest(
                BluetoothDevice device, int requestId,
                BluetoothGattCharacteristic characteristic,
                boolean preparedWrite, boolean responseNeeded,
                int offset, byte[] value) {
            super.onCharacteristicWriteRequest(device, requestId, characteristic,
                    preparedWrite, responseNeeded, offset, value);

            if (responseNeeded) {
                mGattServer.sendResponse(device, requestId, 0, offset, value);
            }

            if (value != null && value.length > 0) {
                String cmdStr = new String(value, StandardCharsets.UTF_8).trim();
                FileLogger.d(TAG, "Received BLE CMD: [" + cmdStr + "] from " + device.getAddress());
                // 在主线程执行指令
                mMainHandler.post(() -> executeCommands(cmdStr));
            }
        }
    };

    // ===================== 指令解析与执行 =====================

    /**
     * 执行指令字符串（支持多指令用逗号分隔）
     * 格式: "1" 或 "17:240" 或 "1,5,17:240"
     */
    private void executeCommands(String cmdStr) {
        String[] commands = cmdStr.split(",");
        for (String cmd : commands) {
            cmd = cmd.trim();
            if (!cmd.isEmpty()) {
                executeSingleCommand(cmd);
            }
        }
    }

    private void executeSingleCommand(String cmd) {
        try {
            String[] parts = cmd.split(":");
            int cmdId = Integer.parseInt(parts[0].trim());
            int param = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : 0;

            FileLogger.d(TAG, "Execute: cmdId=" + cmdId + " param=" + param);

            BYDAutoAcDevice ac = BYDCoreService.acDevice;
            BYDAutoBodyworkDevice body = BYDCoreService.bodyworkDevice;
            BYDAutoDoorLockDevice door = BYDCoreService.doorLockDevice;

            switch (cmdId) {
                // ——— 空调控制 ———
                case 1:  if (ac != null) ac.start();  break;
                case 2:  if (ac != null) ac.stop();   break;
                case 3:  if (ac != null) ac.startRearAc(); break;
                case 4:  if (ac != null) ac.stopRearAc();  break;

                // ——— 循环模式 ———
                case 5:  if (ac != null) ac.setAcCycleMode(BYDAutoAcDevice.AC_CYCLEMODE_INLOOP);  break;
                case 6:  if (ac != null) ac.setAcCycleMode(BYDAutoAcDevice.AC_CYCLEMODE_OUTLOOP); break;

                // ——— 除霜 ———
                case 7:  if (ac != null) ac.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_FRONT, 1); break;
                case 8:  if (ac != null) ac.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_FRONT, 0); break;
                case 9:  if (ac != null) ac.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_REAR, 1);  break;
                case 10: if (ac != null) ac.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_REAR, 0);  break;

                // ——— 风量 ———
                case 11: if (ac != null) {
                    int cur = ac.getAcWindLevel();
                    ac.setAcWindLevel(Math.min(cur + 1, 8));
                } break;
                case 12: if (ac != null) {
                    int cur = ac.getAcWindLevel();
                    ac.setAcWindLevel(Math.max(cur - 1, 1));
                } break;

                // ——— 出风模式 ———
                case 13: if (ac != null) ac.setAcWindMode(BYDAutoAcDevice.AC_WINDMODE_FACE);        break;
                case 14: if (ac != null) ac.setAcWindMode(BYDAutoAcDevice.AC_WINDMODE_FOOT);        break;
                case 15: if (ac != null) ac.setAcWindMode(BYDAutoAcDevice.AC_WINDMODE_FACEFOOT);    break;
                case 16: if (ac != null) ac.setAcWindMode(BYDAutoAcDevice.AC_WINDMODE_DEFROST);     break;

                // ——— 温度控制 ———
                // param = 目标温度×10, 例如 240 = 24.0℃
                case 17: if (ac != null) {
                    int target = (param > 0) ? param : ac.getTemprature(BYDAutoAcDevice.AREA_DRIVER) + 5;
                    ac.setAcTemperature(BYDAutoAcDevice.AREA_DRIVER, target, 0, 0);
                } break;
                case 18: if (ac != null) {
                    int target = (param > 0) ? param : ac.getTemprature(BYDAutoAcDevice.AREA_DRIVER) - 5;
                    ac.setAcTemperature(BYDAutoAcDevice.AREA_DRIVER, target, 0, 0);
                } break;
                case 19: if (ac != null) {
                    int target = (param > 0) ? param : ac.getTemprature(BYDAutoAcDevice.AREA_PASSENGER) + 5;
                    ac.setAcTemperature(BYDAutoAcDevice.AREA_PASSENGER, target, 0, 0);
                } break;
                case 20: if (ac != null) {
                    int target = (param > 0) ? param : ac.getTemprature(BYDAutoAcDevice.AREA_PASSENGER) - 5;
                    ac.setAcTemperature(BYDAutoAcDevice.AREA_PASSENGER, target, 0, 0);
                } break;

                // ——— 控制模式 ———
                case 21: if (ac != null) ac.setAcControlMode(BYDAutoAcDevice.AC_CTRLMODE_AUTO);   break;
                case 22: if (ac != null) ac.setAcControlMode(BYDAutoAcDevice.AC_CTRLMODE_MANUAL); break;

                // ——— 压缩机 / 通风 ———
                case 23: if (ac != null) ac.setAcCompressorMode(BYDAutoAcDevice.AC_COMPRESSOR_ON);  break;
                case 24: if (ac != null) ac.setAcCompressorMode(BYDAutoAcDevice.AC_COMPRESSOR_OFF); break;
                case 25: if (ac != null) ac.setAcVentilationState(1); break;
                case 26: if (ac != null) ac.setAcVentilationState(0); break;

                // ——— 门锁 ———
                case 30: if (door != null) door.lockDoors();   break;
                case 31: if (door != null) door.unlockDoors(); break;

                // ——— 查询状态 ———
                case 50: {
                    if (ac != null)   ac.getAllStatus();
                    if (body != null) body.getAllStatus();
                    break;
                }

                default:
                    FileLogger.w(TAG, "Unknown action ID: " + cmdId);
                    break;
            }
        } catch (NumberFormatException e) {
            FileLogger.e(TAG, "Invalid command format: " + cmd);
        } catch (Exception e) {
            FileLogger.e(TAG, "Error executing command: " + cmd, e);
        }
    }

    // ===================== 生命周期 =====================

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    @SuppressLint("MissingPermission")
    @Override
    public void onDestroy() {
        super.onDestroy();
        if (mAdvertiser != null) mAdvertiser.stopAdvertising(mAdvertiseCallback);
        if (mGattServer != null) mGattServer.close();
        mConnectedDevices.clear();
        FileLogger.d(TAG, "BleDeviceService destroyed");
    }
}
