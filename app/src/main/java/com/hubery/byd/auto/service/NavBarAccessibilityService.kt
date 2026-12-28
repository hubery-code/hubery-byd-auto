package com.hubery.byd.auto.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.hubery.byd.auto.manager.FloatAcWindowManager
import com.hubery.byd.auto.manager.FloatMinimalAcWindowManager
import com.hubery.byd.auto.manager.FloatNavBarManager
import com.hubery.byd.auto.manager.PanoramaKeyManager
import com.hubery.byd.auto.util.FileLogger

class NavBarAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var receiverRegistered = false

    private val actionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_PERFORM_BACK -> {
                    FileLogger.i(TAG, "Executing GLOBAL_ACTION_BACK")
                    performGlobalAction(GLOBAL_ACTION_BACK)
                }
                ACTION_PERFORM_HOME -> {
                    FileLogger.i(TAG, "Executing GLOBAL_ACTION_HOME")
                    performGlobalAction(GLOBAL_ACTION_HOME)
                }
                ACTION_PERFORM_RECENTS -> {
                    FileLogger.i(TAG, "Executing GLOBAL_ACTION_RECENTS")
                    performGlobalAction(GLOBAL_ACTION_RECENTS)
                }
                ACTION_PERFORM_SPLIT_SCREEN -> {
                    FileLogger.i(TAG, "Executing GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN")
                    performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
                }
                ACTION_PERFORM_LOCK_SCREEN -> {
                    FileLogger.i(TAG, "Executing ACTION_PERFORM_LOCK_SCREEN")
                    com.hubery.byd.auto.manager.LockScreenManager.performLockScreen(context)
                }
                ACTION_SHOW_NAV_BAR -> {
                    FileLogger.i(TAG, "Executing ACTION_SHOW_NAV_BAR")
                    getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                        .edit().putBoolean("nav_bar_enabled", true).apply()
                    FloatNavBarManager.show(this@NavBarAccessibilityService)
                }
                ACTION_HIDE_NAV_BAR -> {
                    FileLogger.i(TAG, "Executing ACTION_HIDE_NAV_BAR")
                    getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                        .edit().putBoolean("nav_bar_enabled", false).apply()
                    FloatNavBarManager.hide()
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        FileLogger.i(TAG, ">>> onServiceConnected <<<")

        serviceInfo?.let { info ->
            if ((info.flags and AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS) == 0) {
                info.flags = info.flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
                serviceInfo = info
            }
            FileLogger.i(TAG, "Accessibility key filter flags=${info.flags}")
        }

        restoreConnectedState()
    }

    private fun restoreConnectedState() {
        if (!receiverRegistered) {
            val filter = IntentFilter().apply {
                addAction(ACTION_PERFORM_BACK)
                addAction(ACTION_PERFORM_HOME)
                addAction(ACTION_PERFORM_RECENTS)
                addAction(ACTION_PERFORM_SPLIT_SCREEN)
                addAction(ACTION_PERFORM_LOCK_SCREEN)
                addAction(ACTION_SHOW_NAV_BAR)
                addAction(ACTION_HIDE_NAV_BAR)
            }
            androidx.core.content.ContextCompat.registerReceiver(
                this,
                actionReceiver,
                filter,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
            )
            receiverRegistered = true
        }

        isRunning = true
        com.hubery.byd.auto.manager.NavBarRecoveryManager.onAccessibilityServiceConnected(this)
        com.hubery.byd.auto.manager.RotationManager.onAccessibilityServiceConnected(this)
        PanoramaKeyManager.onServiceConnected(this)
        showNavBarIfEnabled()
    }

    private fun showNavBarIfEnabled() {
        val prefs = getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean("nav_bar_enabled", true)
        FileLogger.i(TAG, "nav_bar_enabled=$enabled, isRunning=$isRunning")
        if (enabled) {
            FileLogger.i(TAG, "Showing nav bar from onServiceConnected")
            FloatNavBarManager.show(this)
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (FloatMinimalAcWindowManager.isShowing || FloatAcWindowManager.isShowing) {
            FileLogger.d(
                TAG,
                "AC panel key event device=${event.device?.name} keyCode=${event.keyCode}" +
                    " action=${event.action} repeat=${event.repeatCount}"
            )
        }
        // 空调浮窗显示期间优先响应温度/风量按键；关闭后回到 360 全景与自定义按键映射。
        if (FloatMinimalAcWindowManager.handleDirectionalKeyEvent(event)) {
            return true
        }
        if (FloatAcWindowManager.handleDirectionalKeyEvent(event)) {
            return true
        }
        // 360 全景显示时，方向盘方向键优先交给全景应用控制视角；
        // 外接蓝牙按键和全景退出后的按键继续走下面的原有映射。
        if (PanoramaKeyManager.handleKeyEvent(this, event)) {
            return true
        }
        if (com.hubery.byd.auto.manager.BluetoothKeyManager.onKeyEvent(event)) {
            return true
        }
        return super.onKeyEvent(event)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        PanoramaKeyManager.onAccessibilityEvent(event)
    }

    override fun onInterrupt() {
        FileLogger.i(TAG, "onInterrupt called")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        FileLogger.i(TAG, "onUnbind called")
        releaseConnectedState()
        return true
    }

    override fun onRebind(intent: Intent?) {
        FileLogger.i(TAG, "onRebind called")
        super.onRebind(intent)
        instance = this
        restoreConnectedState()
    }

    override fun onDestroy() {
        super.onDestroy()
        FileLogger.i(TAG, "onDestroy called")
        releaseConnectedState()
    }

    private fun releaseConnectedState() {
        isRunning = false
        if (instance === this) {
            instance = null
        }
        if (receiverRegistered) {
            try {
                unregisterReceiver(actionReceiver)
            } catch (_: Exception) {}
            receiverRegistered = false
        }
        FloatNavBarManager.hide()
        PanoramaKeyManager.onServiceDestroyed()
        com.hubery.byd.auto.manager.RotationManager.onAccessibilityServiceDestroyed(this)
    }

    companion object {
        private const val TAG = "NavBarService"
        const val ACTION_PERFORM_BACK = "com.hubery.byd.auto.ACTION_PERFORM_BACK"
        const val ACTION_PERFORM_HOME = "com.hubery.byd.auto.ACTION_PERFORM_HOME"
        const val ACTION_PERFORM_RECENTS = "com.hubery.byd.auto.ACTION_PERFORM_RECENTS"
        const val ACTION_PERFORM_SPLIT_SCREEN = "com.hubery.byd.auto.ACTION_PERFORM_SPLIT_SCREEN"
        const val ACTION_PERFORM_LOCK_SCREEN = "com.hubery.byd.auto.ACTION_PERFORM_LOCK_SCREEN"
        const val ACTION_SHOW_NAV_BAR = "com.hubery.byd.auto.ACTION_SHOW_NAV_BAR"
        const val ACTION_HIDE_NAV_BAR = "com.hubery.byd.auto.ACTION_HIDE_NAV_BAR"

        @Volatile
        var isRunning = false

        @android.annotation.SuppressLint("StaticFieldLeak")
        @Volatile
        var instance: NavBarAccessibilityService? = null
    }
}
