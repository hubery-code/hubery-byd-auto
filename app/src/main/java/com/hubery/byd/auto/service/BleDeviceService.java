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
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;
import android.os.ParcelUuid;
import android.util.Log;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import com.hubery.byd.auto.sdk.BYDAutoAcDevice;

public class BleDeviceService extends Service {
    private static final String TAG = "BleDeviceService";

    // 自定义的服务 UUID 和特征值 UUID (你可以根据自己的遥控器自行修改)
    private static final UUID SERVICE_UUID = UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb");
    private static final UUID CHARACTERISTIC_UUID = UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb");

    private BluetoothManager mBluetoothManager;
    private BluetoothGattServer mGattServer;
    private BluetoothLeAdvertiser mAdvertiser;

    @Override
    public void onCreate() {
        super.onCreate();
        Log.d(TAG, "BleDeviceService created, starting GATT Server...");
        startGattServer();
    }

    @SuppressLint("MissingPermission")
    private void startGattServer() {
        mBluetoothManager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        if (mBluetoothManager == null) {
            Log.e(TAG, "BluetoothManager is null");
            return;
        }

        BluetoothAdapter adapter = mBluetoothManager.getAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            Log.e(TAG, "Bluetooth not enabled");
            return;
        }

        mGattServer = mBluetoothManager.openGattServer(this, mGattServerCallback);
        if (mGattServer == null) {
            Log.e(TAG, "Unable to create GATT server");
            return;
        }

        // 添加服务
        BluetoothGattService service = new BluetoothGattService(SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY);
        BluetoothGattCharacteristic characteristic = new BluetoothGattCharacteristic(
                CHARACTERISTIC_UUID,
                BluetoothGattCharacteristic.PROPERTY_WRITE | BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE | BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_WRITE | BluetoothGattCharacteristic.PERMISSION_READ
        );
        service.addCharacteristic(characteristic);
        mGattServer.addService(service);

        // 开始广播 (让遥控器能搜到)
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
            Log.d(TAG, "Advertising started...");
        }
    }

    private AdvertiseCallback mAdvertiseCallback = new AdvertiseCallback() {
        @Override
        public void onStartSuccess(AdvertiseSettings settingsInEffect) {
            Log.d(TAG, "Advertise success");
        }
        @Override
        public void onStartFailure(int errorCode) {
            Log.e(TAG, "Advertise failed: " + errorCode);
        }
    };

    private BluetoothGattServerCallback mGattServerCallback = new BluetoothGattServerCallback() {
        @Override
        public void onConnectionStateChange(BluetoothDevice device, int status, int newState) {
            Log.d(TAG, "Connection state changed: " + device.getAddress() + " -> " + newState);
        }

        @Override
        public void onCharacteristicWriteRequest(BluetoothDevice device, int requestId, BluetoothGattCharacteristic characteristic, boolean preparedWrite, boolean responseNeeded, int offset, byte[] value) {
            super.onCharacteristicWriteRequest(device, requestId, characteristic, preparedWrite, responseNeeded, offset, value);
            
            // 响应写入请求
            if (responseNeeded) {
                mGattServer.sendResponse(device, requestId, 0, offset, value);
            }

            if (value != null) {
                String cmdStr = new String(value, StandardCharsets.UTF_8).trim();
                Log.d(TAG, "Received BLE CMD: " + cmdStr);
                executeCommand(cmdStr);
            }
        }
    };

    private void executeCommand(String cmdStr) {
        try {
            // 解析类似 "1" 或 "1:0" 这样的指令格式
            String[] parts = cmdStr.split("[:,-]");
            int cmdId = Integer.parseInt(parts[0]);

            BYDAutoAcDevice ac = BYDCoreService.acDevice;
            if (ac == null || !ac.isAvailable()) {
                Log.e(TAG, "AC Device not ready!");
                return;
            }

            Log.d(TAG, "Executing mapped action ID: " + cmdId);
            switch (cmdId) {
                case 1: // BYDAcStartAction
                    ac.start();
                    break;
                case 2: // BYDAcStopAction
                    ac.stop();
                    break;
                case 5: // BYDAcCycleModeInloopAction (内循环)
                    ac.setAcCycleMode(BYDAutoAcDevice.AC_CYCLEMODE_INLOOP);
                    break;
                case 6: // BYDAcCycleModeOutloopAction (外循环)
                    ac.setAcCycleMode(BYDAutoAcDevice.AC_CYCLEMODE_OUTLOOP);
                    break;
                case 17: // BYDAcTemperatureUpAction (升温, 这里只是示例，具体逻辑需按需要调用)
                    ac.setAcTemperature(0, ac.getTemprature(0) + 10, 0, 0); // 假定值加 1
                    break;
                case 18: // BYDAcTemperatureDownAction (降温)
                    ac.setAcTemperature(0, ac.getTemprature(0) - 10, 0, 0); // 假定值减 1
                    break;
                default:
                    Log.w(TAG, "Unknown action ID: " + cmdId);
                    break;
            }
        } catch (Exception e) {
            Log.e(TAG, "Error executing command", e);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (mAdvertiser != null) {
            mAdvertiser.stopAdvertising(mAdvertiseCallback);
        }
        if (mGattServer != null) {
            mGattServer.close();
        }
    }
}
