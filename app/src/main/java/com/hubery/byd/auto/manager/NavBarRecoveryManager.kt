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
    private const val KEY_BIND_GIVE_UP_UNTIL = "bind_give_up_until"
    private const val FORCE_TOGGLE_COOLDOWN_MS = 60_000L

    /** 自愈重启的预算窗口：同一时间片内最多重启次数。 */
    private const val RESTART_BUDGET_WINDOW_MS = 12 * 60 * 60 * 1000L
    private const val RESTART_BUDGET_MAX = 2

    /** 预算耗尽后的静默期，期间不再 force-toggle 空转。 */
    private const val BIND_GIVE_UP_MS = 10 * 60 * 1000L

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
            // onServiceConnected。实测（2026-11-03 车机日志）进程内自杀
            // 重启两次也绑不上；唯一有效的是用户手动"停止 App 再打开"，
            // 即 am force-stop（彻底解绑+置 stopped 态）后再启动。
            // 本地 ADB 的 shell 会话独立于我们进程，force-stop 不会
            // 中断它，两条命令顺序执行即可完整复刻手动操作。带预算防循环。
            if (hasRestartBudget(context)) {
                FileLogger.e(
                    TAG,
                    "Accessibility bind stuck after force-toggle; force-stop + relaunch via local ADB"
                )
                consumeRestartBudget(context)
                isRecovering = false
                scheduleForceStopRelaunch(context)
                return
            }

            FileLogger.e(TAG, "Restart budget exhausted; giving up bind recovery for now")
            markBindGiveUp(context)
            showNavBarFallback(context)
            isRecovering = false
            return
        }

        mainHandler.postDelayed({ waitForServiceBind(context, attempt + 1, wasForceToggled) }, 300)
    }

    /**
     * 通过本地 ADB 执行 "am force-stop" + "am start"。
     * shell 会话由 adbd 托管，不随我们进程死亡而中断，因此 force-stop
     * 之后仍能执行拉起命令——这正是当年"自杀式 force-stop"失败、
     * 而用户手动操作能成功的关键差别。
     */
    private fun scheduleForceStopRelaunch(context: Context) {
        mainHandler.postDelayed({
            FileLogger.i(TAG, "Issuing force-stop + relaunch via local ADB")
            try {
                val adbCmd = com.hubery.byd.auto.adb.LocalAdbClient.getInstance(context.applicationContext)
                val connected = adbCmd.generateConnection()
                FileLogger.i(TAG, "Local ADB connection for relaunch: $connected")
                if (connected) {
                    adbCmd.exec(
                        "am force-stop com.hubery.byd.auto; " +
                            "sleep 1; " +
                            "am start-foreground-service -n com.hubery.byd.auto/.service.BYDCoreService; " +
                            "am start -n com.hubery.byd.auto/.ui.MainActivity"
                    )
                } else {
                    // 本地 ADB 连不上就退回进程内自杀，聊胜于无
                    FileLogger.w(TAG, "Local ADB unavailable, falling back to in-process restart")
                    Process.killProcess(Process.myPid())
                    System.exit(0)
                }
            } catch (e: Exception) {
                FileLogger.e(TAG, "Force-stop relaunch failed; falling back to in-process restart", e)
                Process.killProcess(Process.myPid())
                System.exit(0)
            }
        }, 500L)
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
        // 静默期内不烧预算也不 force-toggle，避免 Guardian 空转
        val giveUpUntil = prefs.getLong(KEY_BIND_GIVE_UP_UNTIL, 0L)
        if (System.currentTimeMillis() < giveUpUntil) {
            return false
        }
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

    private fun markBindGiveUp(context: Context) {
        context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .edit()
            .putLong(KEY_BIND_GIVE_UP_UNTIL, System.currentTimeMillis() + BIND_GIVE_UP_MS)
            .apply()
    }

    private fun consumeRestartBudget(context: Context) {
        val prefs = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val used = prefs.getInt(KEY_RESTART_BUDGET_USED, 0)
        prefs.edit().putInt(KEY_RESTART_BUDGET_USED, used + 1).apply()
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
