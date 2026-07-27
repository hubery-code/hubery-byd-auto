package com.hubery.byd.auto.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.hubery.byd.auto.service.BYDCoreService
import com.hubery.byd.auto.service.BleDeviceService

class CoreBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != null) {
            Log.d(TAG, "Received intent: ${intent.action}")
            try {
                // 1. 初始化日志
                com.hubery.byd.auto.util.FileLogger.init(context)
                
                // 3. 在 Android 8.0+ 的限制下，广播接收器必须在收到开机广播后立刻拉起前台服务，
                // 否则系统会迅速判定为闲置进程并进行查杀。
                // 所有的 ADB 等待逻辑和重启逻辑，都将由稳固的前台服务接管！
                com.hubery.byd.auto.util.FileLogger.i(TAG, "Boot received. Launching BYDCoreService as Foreground Service immediately!")
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    context.startForegroundService(Intent(context, BYDCoreService::class.java))
                } else {
                    context.startService(Intent(context, BYDCoreService::class.java))
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error during boot initialization", e)
            }
        }
    }

    companion object {
        private const val TAG = "CoreBootReceiver"
    }
}
