package com.hubery.byd.auto.service

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import com.hubery.byd.auto.manager.NavBarRecoveryManager
import com.hubery.byd.auto.adb.LocalAdbClient

class BYDGuardianService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var currentRetryCount = 0
    private var guardianRunnable: java.lang.Runnable? = null

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "BYDGuardianService created")
        
        startForegroundService()

        guardianRunnable = object : java.lang.Runnable {
            override fun run() {
                performPeriodicTask()
                mainHandler.postDelayed(this, 3000L)
            }
        }
        
        // 延迟一段时间后开始周期性检查（避免开机刚开始阶段与常规的 recovery 冲突）
        mainHandler.postDelayed(guardianRunnable!!, 10000L)
    }

    private fun startForegroundService() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                val channelId = "byd_core_channel"
                val channelName = "Hubery 核心服务"
                val channel = android.app.NotificationChannel(channelId, channelName, android.app.NotificationManager.IMPORTANCE_MIN)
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
                Log.i(TAG, "Guardian Foreground service started successfully")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start guardian foreground service", e)
        }
    }

    private fun performPeriodicTask() {
        val adbCmd = LocalAdbClient.getInstance(this.applicationContext)
        val isAdbReady = try {
            adbCmd.generateConnection()
        } catch (e: Exception) {
            false
        }

        if (!NavBarAccessibilityService.isRunning && isAdbReady) {
            currentRetryCount++
            Log.w(TAG, "Accessibility not running! Retry count: $currentRetryCount")
            
            if (currentRetryCount >= 3) {
                Log.e(TAG, "Accessibility failed 3 times. Initiating ULTIMATE WEAPON: am force-stop revival!")
                try {
                    adbCmd.exec("settings put secure accessibility_enabled 0")
                    Thread.sleep(200)
                    adbCmd.exec("settings put secure accessibility_enabled 1")
                    // 彻底杀掉当前进程，并由 ADB 立即拉起前台核心服务
                    adbCmd.exec("am force-stop com.hubery.byd.auto; am start-foreground-service -n com.hubery.byd.auto/.service.BYDCoreService")
                } catch (e: Exception) {
                    Log.e(TAG, "Ultimate weapon failed", e)
                }
            } else {
                Log.d(TAG, "Attempting normal accessibility toggle via ADB...")
                try {
                    adbCmd.exec("settings put secure accessibility_enabled 0")
                    Thread.sleep(200)
                    adbCmd.exec("settings put secure accessibility_enabled 1")
                } catch (e: Exception) {
                    Log.e(TAG, "Accessibility toggle failed", e)
                }
            }
        } else if (NavBarAccessibilityService.isRunning) {
            if (currentRetryCount > 0) {
                Log.i(TAG, "Accessibility is running normally. Resetting retry count.")
                currentRetryCount = 0
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        guardianRunnable?.let { mainHandler.removeCallbacks(it) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    companion object {
        private const val TAG = "BYDGuardianService"
    }
}
