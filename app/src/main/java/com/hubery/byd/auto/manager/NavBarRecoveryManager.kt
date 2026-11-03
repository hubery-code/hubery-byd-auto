package com.hubery.byd.auto.manager

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.Process
import com.hubery.byd.auto.service.NavBarAccessibilityService
import com.hubery.byd.auto.util.FileLogger

/**
 * 负责在开机或进入 App 时，确保导航栏一定能被显示出来。
 * 封装了提权、等待系统绑定、重试以及回退(Fallback)逻辑。
 */
object NavBarRecoveryManager {
    private const val TAG = "NavBarRecoveryManager"
    private const val KEY_LAST_FORCE_TOGGLE_AT = "last_force_toggle_at"
    private const val KEY_RESTART_BUDGET_KEY = "bind_restart_key"
    private const val KEY_RESTART_BUDGET_USED = "bind_restart_used"
    private const val FORCE_TOGGLE_COOLDOWN_MS = 60_000L

    /** 自愈重启的预算窗口：同一时间片内最多重启次数。 */
    private const val RESTART_BUDGET_WINDOW_MS = 12 * 60 * 60 * 1000L
    private const val RESTART_BUDGET_MAX = 2

    /** force-toggle 之后等待系统完成绑定的时间。 */
    private const val BIND_STUCK_WAIT_MS = 10_000L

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
            if (!wasForceToggled && !isInForceToggleCooldown(context)) {
                FileLogger.w(
                    TAG,
                    "Service not bound (stale entry in settings?), retrying with force toggle"
                )
                markForceToggleAttempt(context)
                startGrantAndWait(context, forceToggle = true)
                return
            }

            // 走到这说明 force-toggle 也救不回来：系统侧
            // AccessibilityManagerService 卡在 "Binding services"，
            // 复用的还是带着僵尸 ServiceConnection 的旧进程，永远等不到
            // onServiceConnected。唯一的出路是让系统重新拉起一个干净进程
            // （前台服务 START_STICKY + 无障碍开关会让 AMS 自动重新 bind），
            // 这与用户手动"杀掉 App 再打开"等价。带预算防循环。
            if (hasRestartBudget(context)) {
                FileLogger.e(
                    TAG,
                    "Accessibility bind stuck after force-toggle; restarting process to force a clean rebind"
                )
                consumeRestartBudget(context)
                isRecovering = false
                scheduleProcessRestart()
                return
            }

            FileLogger.e(TAG, "Restart budget exhausted; giving up bind recovery for now")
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

    private fun hasRestartBudget(context: Context): Boolean {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val key = prefs.getLong(KEY_RESTART_BUDGET_KEY, 0L)
        val now = System.currentTimeMillis()
        // 换了时间片就重置预算
        if (now - key > RESTART_BUDGET_WINDOW_MS) {
            prefs.edit()
                .putLong(KEY_RESTART_BUDGET_KEY, now)
                .putInt(KEY_RESTART_BUDGET_USED, 0)
                .apply()
            return true
        }
        return prefs.getInt(KEY_RESTART_BUDGET_USED, 0) < RESTART_BUDGET_MAX
    }

    private fun consumeRestartBudget(context: Context) {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val used = prefs.getInt(KEY_RESTART_BUDGET_USED, 0)
        prefs.edit().putInt(KEY_RESTART_BUDGET_USED, used + 1).apply()
    }

    /**
     * 直接杀掉当前进程。前台服务是 START_STICKY + specialUse，
     * 系统会自动重启进程并重新拉起服务；无障碍开关仍然是开的，
     * AccessibilityManagerService 会随之重新 bind 我们的 accessibility service，
     * 等价于用户手动"杀掉 App 再打开"。
     */
    private fun scheduleProcessRestart() {
        mainHandler.postDelayed({
            FileLogger.i(TAG, "Killing current process now; system should relaunch and rebind accessibility")
            Process.killProcess(Process.myPid())
            System.exit(0)
        }, 500L)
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
