package com.hubery.byd.auto.service

import android.annotation.SuppressLint
import android.app.Service
import android.bluetooth.*
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import com.hubery.byd.auto.manager.BodyworkActionManager
import com.hubery.byd.auto.sdk.BYDAutoAcDevice
import com.hubery.byd.auto.manager.BluetoothKeyManager
import com.hubery.byd.auto.manager.FloatMinimalAcWindowManager
import com.hubery.byd.auto.manager.MapNavigationManager
import com.hubery.byd.auto.util.FileLogger
import java.nio.charset.StandardCharsets
import java.util.ArrayList
import java.util.UUID

class BleDeviceService : Service() {

    private var mBluetoothManager: BluetoothManager? = null
    private var mGattServer: BluetoothGattServer? = null
    private var mAdvertiser: BluetoothLeAdvertiser? = null
    private val mConnectedDevices = ArrayList<BluetoothDevice>()
    private val mMainHandler = Handler(Looper.getMainLooper())

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        FileLogger.d(TAG, "BleDeviceService created, starting GATT Server...")
        startGattServer()
    }

    @SuppressLint("MissingPermission")
    private fun startGattServer() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val connectGranted = ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.BLUETOOTH_CONNECT
            ) == PackageManager.PERMISSION_GRANTED
            val advertiseGranted = ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.BLUETOOTH_ADVERTISE
            ) == PackageManager.PERMISSION_GRANTED
            if (!connectGranted || !advertiseGranted) {
                FileLogger.w(TAG, "BLE permissions not ready; waiting for permission grant")
                return
            }
        }

        mBluetoothManager = getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager?
        if (mBluetoothManager == null) {
            FileLogger.e(TAG, "BluetoothManager is null")
            return
        }

        val adapter = mBluetoothManager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            FileLogger.e(TAG, "Bluetooth not enabled")
            return
        }

        mGattServer = mBluetoothManager?.openGattServer(this, mGattServerCallback)
        if (mGattServer == null) {
            FileLogger.e(TAG, "Unable to create GATT server")
            return
        }

        val service = BluetoothGattService(SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        val characteristic = BluetoothGattCharacteristic(
            CHARACTERISTIC_UUID,
            BluetoothGattCharacteristic.PROPERTY_WRITE
                    or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE
                    or BluetoothGattCharacteristic.PROPERTY_READ
                    or BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_WRITE
                    or BluetoothGattCharacteristic.PERMISSION_READ
        )
        service.addCharacteristic(characteristic)
        mGattServer?.addService(service)

        mAdvertiser = adapter.bluetoothLeAdvertiser
        if (mAdvertiser != null) {
            val settings = AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setConnectable(true)
                .setTimeout(0)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                .build()

            val data = AdvertiseData.Builder()
                .addServiceUuid(ParcelUuid(SERVICE_UUID))
                .build()

            // 128 位 UUID 与设备名放在同一个传统广播包中可能超过 31 字节。
            // UUID 留在主广播包供 BLE 按键发现服务，设备名放入扫描响应。
            val scanResponse = AdvertiseData.Builder()
                .setIncludeDeviceName(true)
                .build()

            mAdvertiser?.startAdvertising(settings, data, scanResponse, mAdvertiseCallback)
            FileLogger.d(TAG, "BLE Advertising requested (UUID: $SERVICE_UUID)")
        } else {
            FileLogger.e(TAG, "BluetoothLeAdvertiser is null — device may not support BLE advertising")
        }
    }

    private val mAdvertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
            FileLogger.d(TAG, "Advertise success")
        }
        override fun onStartFailure(errorCode: Int) {
            FileLogger.e(TAG, "Advertise failed: $errorCode")
        }
    }

    private val mGattServerCallback = object : BluetoothGattServerCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                FileLogger.d(
                    TAG,
                    "Device connected address=${device.address} status=$status" +
                        " connectedCount=${mConnectedDevices.size + 1}"
                )
                mConnectedDevices.add(device)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                FileLogger.d(
                    TAG,
                    "Device disconnected address=${device.address} status=$status" +
                        " connectedCount=${maxOf(0, mConnectedDevices.size - 1)}"
                )
                mConnectedDevices.remove(device)
            }
        }

        @SuppressLint("MissingPermission")
        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice, requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean, responseNeeded: Boolean,
            offset: Int, value: ByteArray?
        ) {
            super.onCharacteristicWriteRequest(device, requestId, characteristic, preparedWrite, responseNeeded, offset, value)

            if (responseNeeded) {
                mGattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value)
            }

            if (value != null && value.isNotEmpty()) {
                val cmdStr = String(value, StandardCharsets.UTF_8).trim()
                FileLogger.d(
                    TAG,
                    "Received BLE command=[$cmdStr] address=${device.address}" +
                        " requestId=$requestId responseNeeded=$responseNeeded"
                )
                mMainHandler.post { executeCommands(cmdStr) }
            }
        }
    }

    private fun executeCommands(cmdStr: String) {
        val commands = cmdStr.split(",")
        for (cmd in commands) {
            val trimmedCmd = cmd.trim()
            if (trimmedCmd.isNotEmpty()) {
                executeSingleCommand(trimmedCmd)
            }
        }
    }

    private fun executeSingleCommand(cmd: String) {
        try {
            val parts = cmd.split(":")
            val cmdId = parts[0].trim().toInt()
            val param = if (parts.size > 1) parts[1].trim().toInt() else 0

            FileLogger.d(TAG, "Execute BLE command cmdId=$cmdId param=$param")

            val ac = BYDCoreService.acDevice
            val body = BYDCoreService.bodyworkDevice
            val door = BYDCoreService.doorLockDevice

            if (BodyworkActionManager.execute(cmdId, body)) {
                return
            }

            when (cmdId) {
                1 -> ac?.start()
                2 -> ac?.stop()
                3 -> ac?.startRearAc()
                4 -> ac?.stopRearAc()
                5 -> ac?.setAcCycleMode(BYDAutoAcDevice.AC_CYCLEMODE_INLOOP)
                6 -> ac?.setAcCycleMode(BYDAutoAcDevice.AC_CYCLEMODE_OUTLOOP)
                7 -> ac?.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_FRONT, 1)
                8 -> ac?.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_FRONT, 0)
                9 -> ac?.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_REAR, 1)
                10 -> ac?.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_REAR, 0)
                11 -> ac?.let { it.setAcWindLevel(minOf(it.getAcWindLevel() + 1, 8)) }
                12 -> ac?.let { it.setAcWindLevel(maxOf(it.getAcWindLevel() - 1, 1)) }
                13 -> ac?.setAcWindMode(BYDAutoAcDevice.AC_WINDMODE_FACE)
                14 -> ac?.setAcWindMode(BYDAutoAcDevice.AC_WINDMODE_FOOT)
                15 -> ac?.setAcWindMode(BYDAutoAcDevice.AC_WINDMODE_FACEFOOT)
                16 -> ac?.setAcWindMode(BYDAutoAcDevice.AC_WINDMODE_DEFROST)
                17 -> ac?.let {
                    val target = if (param > 0) param else it.getTemprature(BYDAutoAcDevice.AREA_DRIVER) + 5
                    it.setAcTemperature(BYDAutoAcDevice.AREA_DRIVER, target, 0, 0)
                }
                18 -> ac?.let {
                    val target = if (param > 0) param else it.getTemprature(BYDAutoAcDevice.AREA_DRIVER) - 5
                    it.setAcTemperature(BYDAutoAcDevice.AREA_DRIVER, target, 0, 0)
                }
                19 -> ac?.let {
                    val target = if (param > 0) param else it.getTemprature(BYDAutoAcDevice.AREA_PASSENGER) + 5
                    it.setAcTemperature(BYDAutoAcDevice.AREA_PASSENGER, target, 0, 0)
                }
                20 -> ac?.let {
                    val target = if (param > 0) param else it.getTemprature(BYDAutoAcDevice.AREA_PASSENGER) - 5
                    it.setAcTemperature(BYDAutoAcDevice.AREA_PASSENGER, target, 0, 0)
                }
                21 -> ac?.setAcControlMode(BYDAutoAcDevice.AC_CTRLMODE_AUTO)
                22 -> ac?.setAcControlMode(BYDAutoAcDevice.AC_CTRLMODE_MANUAL)
                23 -> ac?.setAcCompressorMode(BYDAutoAcDevice.AC_COMPRESSOR_ON)
                24 -> ac?.setAcCompressorMode(BYDAutoAcDevice.AC_COMPRESSOR_OFF)
                25 -> ac?.setAcVentilationState(1)
                26 -> ac?.setAcVentilationState(0)
                30 -> door?.lockDoors()
                31 -> door?.unlockDoors()
                50 -> {
                    ac?.getAllStatus()
                    body?.getAllStatus()
                }
                BluetoothKeyManager.CMD_NAVIGATE_HOME -> {
                    MapNavigationManager.navigateHome(applicationContext)
                }
                BluetoothKeyManager.CMD_NAVIGATE_COMPANY -> {
                    MapNavigationManager.navigateToCompany(applicationContext)
                }
                BluetoothKeyManager.CMD_MINIMAL_AC_PANEL -> {
                    FloatMinimalAcWindowManager.toggle(applicationContext)
                }
                BluetoothKeyManager.CMD_VOICE_ASSISTANT -> {
                    com.hubery.byd.auto.voice.FloatVoiceAssistantManager.toggle(applicationContext)
                }
                else -> FileLogger.w(TAG, "Unknown BLE action ID: $cmdId")
            }
        } catch (e: NumberFormatException) {
            FileLogger.e(TAG, "Invalid BLE command format: $cmd", e)
        } catch (e: Exception) {
            FileLogger.e(TAG, "Error executing BLE command: $cmd", e)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (mGattServer == null) {
            startGattServer()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    @SuppressLint("MissingPermission")
    override fun onDestroy() {
        isRunning = false
        super.onDestroy()
        mAdvertiser?.stopAdvertising(mAdvertiseCallback)
        mGattServer?.close()
        mConnectedDevices.clear()
        FileLogger.d(TAG, "BleDeviceService destroyed")
    }

    companion object {
        private const val TAG = "BleDeviceService"

        @Volatile
        var isRunning = false
            internal set

        val SERVICE_UUID: UUID = UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb")
        val CHARACTERISTIC_UUID: UUID = UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb")
    }
}
