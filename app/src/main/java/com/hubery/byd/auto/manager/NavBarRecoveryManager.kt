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
    private const val KEY_LAST_FORCE_TOGGLE_AT = "last_force_toggle_at"
    private const val FORCE_TOGGLE_COOLDOWN_MS = 60_000L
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

        // 历史版本会写入 just_force_stopped 标记后自杀重启。该路径已移除，
        // 这里只负责清理遗留标记，避免老用户升级后仍走特殊分支。
        if (prefs.getBoolean("just_force_stopped", false)) {
            prefs.edit().putBoolean("just_force_stopped", false).apply()
        }

        FileLogger.i(TAG, "Service not running, starting auto-grant then waiting for bind (up to 1.5s)...")
        startGrantAndWait(appContext, forceToggle = false)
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
            // 服务条目可能只是“幽灵残留”：设置在，但系统没有真正绑定。
            // 正确做法是 force-toggle（先移除再写回）逼系统重新绑定，
            // 而不是执行 am force-stop 自杀——那会直接杀掉本进程，
            // 后续的拉起命令根本没有机会执行，用户看到的就是“App 自动崩溃”。
            if (!wasForceToggled && !isInForceToggleCooldown(context)) {
                FileLogger.w(
                    TAG,
                    "Service not bound (stale entry in settings?), retrying with force toggle"
                )
                markForceToggleAttempt(context)
                startGrantAndWait(context, forceToggle = true)
                return
            }
            FileLogger.w(TAG, "Service still not bound, using overlay fallback")
            showNavBarFallback(context)
            isRecovering = false
            return
        }

        mainHandler.postDelayed({ waitForServiceBind(context, attempt + 1, wasForceToggled) }, 300)
    }

    /**
     * force-toggle 会重写 enabled_accessibility_services，连带触发系统重新绑定所有
     * 无障碍服务。若服务本身处于 Binding 卡死状态，反复 toggle 只会让状态更糟
     * （实测会出现每 5 秒一轮的死循环）。这里做冷却：短时间内最多尝试一次。
     */
    private fun isInForceToggleCooldown(context: Context): Boolean {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_FORCE_TOGGLE_AT, 0L)
        if (last == 0L) return false
        return System.currentTimeMillis() - last < FORCE_TOGGLE_COOLDOWN_MS
    }

    private fun markForceToggleAttempt(context: Context) {
        context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_LAST_FORCE_TOGGLE_AT, System.currentTimeMillis())
            .apply()
    }

    private fun showNavBarFallback(context: Context) {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("nav_bar_enabled", true)) return
        if (FloatNavBarManager.isShowing) return

        // 不再用普通 APPLICATION_OVERLAY 兜底。
        // 它的层级低于系统 NavigationBar0，即使加在屏幕底部也会被系统
        // 导航栏压住，用户看到的是两套导航图标叠在一起。这里宁可不显示，
        // 等无障碍服务绑定成功后由 onServiceConnected 创建
        // TYPE_ACCESSIBILITY_OVERLAY 导航栏（层级高于系统栏）。
        FileLogger.w(
            TAG,
            "Skip overlay fallback to avoid overlapping system nav bar; " +
                "waiting for accessibility service bind"
        )
    }
}
