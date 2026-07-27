package com.hubery.byd.auto.manager

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.hubery.byd.auto.service.NavBarAccessibilityService
import com.hubery.byd.auto.util.FileLogger

/**
 * 负责在开机或进入 App 时，确保导航栏一定能被显示出来。
 * 封装了提权、等待系统绑定、重试以及回退(Fallback)逻辑。
 */
object NavBarRecoveryManager {
    private const val TAG = "NavBarRecoveryManager"
    private val mainHandler = Handler(Looper.getMainLooper())
    private var isRecovering = false

    fun ensureNavBarShown(context: Context) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("nav_bar_enabled", true)) {
            FileLogger.i(TAG, "nav_bar_enabled=false, not showing nav bar")
            return
        }

        if (NavBarAccessibilityService.isRunning && FloatNavBarManager.isShowing) {
            FileLogger.i(TAG, "Service running + nav bar showing, nothing to do")
            return
        }

        if (NavBarAccessibilityService.isRunning) {
            FileLogger.i(TAG, "Service running but nav bar not showing, broadcasting show intent")
            val intent = android.content.Intent(NavBarAccessibilityService.ACTION_SHOW_NAV_BAR)
            appContext.sendBroadcast(intent)
            return
        }

        if (isRecovering) {
            FileLogger.i(TAG, "Recovery already in progress")
            return
        }

        isRecovering = true

        val justForceStopped = prefs.getBoolean("just_force_stopped", false)
        if (justForceStopped) {
            prefs.edit().putBoolean("just_force_stopped", false).apply()
            FileLogger.i(TAG, "App was just force-stopped, system should naturally bind soon. Waiting up to 2.0s gracefully...")
            waitForNaturalBind(appContext, 0)
            return
        }

        FileLogger.i(TAG, "Service not running, starting auto-grant then waiting for bind (up to 1.5s)...")
        startGrantAndWait(appContext, forceToggle = false)
    }

    private fun waitForNaturalBind(context: Context, attempt: Int) {
        if (NavBarAccessibilityService.isRunning) {
            FileLogger.i(TAG, "Service naturally bound after force-stop!")
            isRecovering = false
            return
        }
        if (attempt >= 6) { // ~1.8s
            FileLogger.w(TAG, "Natural bind failed after force-stop, falling back to full grant process")
            startGrantAndWait(context, forceToggle = false)
            return
        }
        mainHandler.postDelayed({ waitForNaturalBind(context, attempt + 1) }, 300)
    }

    private fun startGrantAndWait(context: Context, forceToggle: Boolean) {
        PermissionAutoGrantManager.startAutoGrantProcess(context, forceToggle, object : PermissionAutoGrantManager.Callback {
            override fun onGrantFinished(accessibilityServiceInSettings: Boolean) {
                FileLogger.i(TAG, "Auto-grant finished, forceToggle=$forceToggle, serviceInSettings=$accessibilityServiceInSettings")
                if (!accessibilityServiceInSettings) {
                    FileLogger.e(TAG, "Failed to add service to settings, trying overlay fallback")
                    showNavBarFallback(context)
                    isRecovering = false
                    return
                }

                waitForServiceBind(context, 0, forceToggle)
            }
        })
    }

    private fun waitForServiceBind(context: Context, attempt: Int, wasForceToggled: Boolean) {
        if (NavBarAccessibilityService.isRunning) {
            FileLogger.i(TAG, "Service bound after ${attempt * 300}ms, nav bar should auto-show from onServiceConnected")
            mainHandler.postDelayed({
                if (!FloatNavBarManager.isShowing) {
                    val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
                    if (prefs.getBoolean("nav_bar_enabled", true)) {
                        FileLogger.i(TAG, "Nav bar still not showing after service bound, broadcasting show intent")
                        val intent = android.content.Intent(NavBarAccessibilityService.ACTION_SHOW_NAV_BAR)
                        context.sendBroadcast(intent)
                    }
                }
                isRecovering = false
            }, 500)
            return
        }

        if (attempt >= 5) { // 1.5秒超时
            FileLogger.w(TAG, "Service failed to bind after 1.5s, skipping redundant retries. Initiating ULTIMATE WEAPON: am force-stop revival!")
            try {
                val adbCmd = com.hubery.byd.auto.adb.LocalAdbClient.getInstance(context.applicationContext)
                adbCmd.exec("settings put secure accessibility_enabled 1")
                // 写入刚执行 force_stop 的标记，重启后不再做冗余提权
                context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).edit().putBoolean("just_force_stopped", true).commit()
                // 彻底杀掉当前进程，并由 ADB 立即拉起前台服务，迫使系统重新分配无障碍句柄！
                adbCmd.exec("am force-stop com.hubery.byd.auto; am start-foreground-service -n com.hubery.byd.auto/.service.BYDCoreService")
            } catch (e: Exception) {
                FileLogger.e(TAG, "Ultimate weapon failed", e)
                showNavBarFallback(context)
            }
            isRecovering = false
            return
        }

        mainHandler.postDelayed({ waitForServiceBind(context, attempt + 1, wasForceToggled) }, 300)
    }

    private fun showNavBarFallback(context: Context) {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("nav_bar_enabled", true)) return
        if (FloatNavBarManager.isShowing) return

        if (android.provider.Settings.canDrawOverlays(context)) {
            FileLogger.i(TAG, "Showing nav bar via overlay fallback (no accessibility service)")
            FloatNavBarManager.show(context)
        } else {
            FileLogger.e(TAG, "Cannot show nav bar: no overlay permission and no accessibility service")
        }
    }
}
