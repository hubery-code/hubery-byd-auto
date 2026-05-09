package com.hubery.byd.auto.service;

import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothProfile;
import android.content.Intent;
import android.os.IBinder;
import android.util.Log;

public class BleDeviceService extends Service {
    private static final String TAG = "BleDeviceService";
    private BluetoothGatt mGatt;

    @Override
    public void onCreate() {
        super.onCreate();
        Log.d(TAG, "BleDeviceService created");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    public void connectDevice(String address) {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) return;
        BluetoothDevice device = adapter.getRemoteDevice(address);
        mGatt = device.connectGatt(this, false, new BluetoothGattCallback() {
            @Override
            public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    Log.d(TAG, "BLE connected");
                    g.discoverServices();
                }
            }
            @Override
            public void onServicesDiscovered(BluetoothGatt g, int status) {
                Log.d(TAG, "Services discovered: " + status);
            }
            @Override
            public void onCharacteristicChanged(BluetoothGatt g, android.bluetooth.BluetoothGattCharacteristic characteristic) {
                byte[] value = characteristic.getValue();
                Log.d(TAG, "BLE data: " + bytesToHex(value));
            }
        });
    }

    private static String bytesToHex(byte[] bytes) {
        if (bytes == null) return "null";
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) sb.append(String.format("%02X ", b));
        return sb.toString();
    }
}
