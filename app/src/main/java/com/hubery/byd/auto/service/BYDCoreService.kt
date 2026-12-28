package com.hubery.byd.auto.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import com.hubery.byd.auto.sdk.BYDAutoAcDevice
import com.hubery.byd.auto.sdk.BYDAutoBodyworkDevice
import com.hubery.byd.auto.sdk.BYDAutoDoorLockDevice
import com.hubery.byd.auto.sdk.BYDAutoSettingDevice
import com.hubery.byd.auto.util.FileLogger

class BYDCoreService : Service() {
    override fun onCreate() {
        super.onCreate()
        FileLogger.i(TAG, "Core service created")
        
        startForegroundService()

        acDevice = BYDAutoAcDevice(this)
        bodyworkDevice = BYDAutoBodyworkDevice(this)
        doorLockDevice = BYDAutoDoorLockDevice(this)
        settingDevice = BYDAutoSettingDevice(this)
        FileLogger.i(
            TAG,
            "Vehicle SDK wrappers created ac=${acDevice != null}" +
                " bodywork=${bodyworkDevice != null}" +
                " door=${doorLockDevice != null} setting=${settingDevice != null}"
        )
        
        // 启动时自动强制系统横屏（遵循用户开关配置）
        com.hubery.byd.auto.manager.RotationManager.ensureApplied(this)
        
        // 初始化按键映射管理器
        com.hubery.byd.auto.manager.BluetoothKeyManager.init(this)

        // 自制 BLE 按键依赖的 GATT 服务随核心服务默认启动。
        startBleDeviceService()
        
        // 启动 Guardian 守护进程，负责持续监控和 ADB 强杀复活闭环
        try {
            val guardianIntent = android.content.Intent(this, com.hubery.byd.auto.service.BYDGuardianService::class.java)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                startForegroundService(guardianIntent)
            } else {
                startService(guardianIntent)
            }
        } catch (e: Exception) {
            FileLogger.e(TAG, "Failed to start GuardianService", e)
        }
        
        // 触发一次性的提权流程 (GuardianService 将负责兜底)
        com.hubery.byd.auto.manager.NavBarRecoveryManager.ensureAccessibilityService(this)
        com.hubery.byd.auto.voice.FloatVoiceBallManager.ensureShown(this)
    }

    private fun startBleDeviceService() {
        try {
            startService(Intent(this, BleDeviceService::class.java))
            FileLogger.i(TAG, "BLE device service start requested")
        } catch (e: Exception) {
            FileLogger.e(TAG, "Failed to start BLE device service", e)
        }
    }

    private fun startForegroundService() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                val channelId = "byd_core_channel"
                val channelName = "Hubery 核心服务"
                val channel = android.app.NotificationChannel(channelId, channelName, android.app.NotificationManager.IMPORTANCE_MIN)
                channel.description = "保持车机无障碍服务和底层通讯不被系统杀掉"
                val manager = getSystemService(android.app.NotificationManager::class.java)
                manager?.createNotificationChannel(channel)

                val notification = androidx.core.app.NotificationCompat.Builder(this, channelId)
                    .setContentTitle("Hubery 车机助手")
                    .setContentText("核心保活服务正在运行...")
                    .setSmallIcon(com.hubery.byd.auto.R.drawable.ic_launcher)
                    .setPriority(androidx.core.app.NotificationCompat.PRIORITY_MIN)
                    .build()

                if (android.os.Build.VERSION.SDK_INT >= 34) {
                    startForeground(1111, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                } else {
                    startForeground(1111, notification)
                }
                FileLogger.i(TAG, "Foreground service started successfully")
            }
        } catch (e: Exception) {
            FileLogger.e(TAG, "Failed to start foreground service", e)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    companion object {
        private const val TAG = "BYDCoreService"
        @JvmField
        var acDevice: BYDAutoAcDevice? = null
        @JvmField
        var bodyworkDevice: BYDAutoBodyworkDevice? = null
        @JvmField
        var doorLockDevice: BYDAutoDoorLockDevice? = null
        @JvmField
        var settingDevice: BYDAutoSettingDevice? = null
    }
}
