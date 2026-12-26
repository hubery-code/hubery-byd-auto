package com.hubery.byd.auto.manager

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.hubery.byd.auto.service.NavBarAccessibilityService
import com.hubery.byd.auto.util.FileLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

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
    private const val RESTART_BUDGET_WINDOW_MS = 30 * 60 * 1000L
    private const val RESTART_BUDGET_MAX = 2

    /** 预算耗尽后的静默期，期间不再 force-toggle 空转。 */
    private const val BIND_GIVE_UP_MS = 10 * 60 * 1000L

    private const val BIND_POLL_INTERVAL_MS = 300L
    private const val INITIAL_BIND_WAIT_ATTEMPTS = 10
    private const val POST_TOGGLE_BIND_WAIT_ATTEMPTS = 15

    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile
    private var isRecovering = false

    fun isRecoveryActive(): Boolean = isRecovering

    fun isInGiveUpWindow(context: Context): Boolean {
        val prefs = context.applicationContext.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
        val giveUpUntil = prefs.getLong(KEY_BIND_GIVE_UP_UNTIL, 0L)
        return System.currentTimeMillis() < giveUpUntil
    }

    fun onAccessibilityServiceConnected(context: Context) {
        isRecovering = false
        context.applicationContext.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_RESTART_BUDGET_USED, 0)
            .putLong(KEY_BIND_GIVE_UP_UNTIL, 0L)
            .putLong(KEY_LAST_FORCE_TOGGLE_AT, 0L)
            .apply()
        FileLogger.i(TAG, "Accessibility service connected; cleared recovery budget and cooldown")
    }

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

        FileLogger.i(TAG, "Service not running, starting auto-grant then waiting for bind (up to 3.0s)...")
        startGrantAndWait(appContext, forceToggle = false)
    }

    private fun startGrantAndWait(context: Context, forceToggle: Boolean) {
        PermissionAutoGrantManager.startAutoGrantProcess(context, forceToggle, object : PermissionAutoGrantManager.Callback {
            override fun onGrantFinished(result: PermissionAutoGrantManager.GrantResult) {
                FileLogger.i(
                    TAG,
                    "Auto-grant finished, forceToggle=$forceToggle, adb=${result.adbConnected}, " +
                        "serviceInSettings=${result.accessibilityInSettings}"
                )
                if (!result.accessibilityInSettings) {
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
            FileLogger.i(TAG, "Service bound after ${attempt * BIND_POLL_INTERVAL_MS}ms, nav bar should auto-show from onServiceConnected")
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

        val maxAttempts = if (wasForceToggled) {
            POST_TOGGLE_BIND_WAIT_ATTEMPTS
        } else {
            INITIAL_BIND_WAIT_ATTEMPTS
        }
        if (attempt >= maxAttempts) {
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
            // onServiceConnected。唯一有效的是用户手动"停止 App 再打开"，
            // 即 am force-stop（彻底解绑+置 stopped 态）后再启动。
            // 注意：不能把 force-stop 和重启命令交给 App 内的 ADB 客户端
            // 顺序执行，因为 force-stop 会连同客户端进程一起杀掉。必须用
            // nohup + setsid 启动独立 shell，让脚本自己完成停止和重启。
            if (hasRestartBudget(context)) {
                FileLogger.e(
                    TAG,
                    "Accessibility bind stuck after force-toggle; scheduling detached relaunch"
                )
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

        mainHandler.postDelayed({ waitForServiceBind(context, attempt + 1, wasForceToggled) }, BIND_POLL_INTERVAL_MS)
    }

    /**
     * 通过本地 ADB 启动一个独立 shell，由脚本完成 force-stop 和重启。
     * 不能直接在 App 进程内执行整条命令，否则 force-stop 会杀掉 ADB
     * 客户端进程，后面的 am start 没有机会执行。
     */
    private fun scheduleForceStopRelaunch(context: Context) {
        mainHandler.postDelayed({
            FileLogger.i(TAG, "Scheduling detached force-stop + relaunch via local ADB")
            ioScope.launch {
                val scheduled = try {
                    val adbCmd = com.hubery.byd.auto.adb.LocalAdbClient.getInstance(context.applicationContext)
                    val connected = adbCmd.generateConnection()
                    FileLogger.i(TAG, "Local ADB connection for relaunch: $connected")
                    if (connected) {
                        val output = adbCmd.exec(
                            NavBarRecoveryShell.buildDetachedRelaunchCommand(),
                            5_000
                        )
                        if (NavBarRecoveryShell.isScheduleConfirmed(output)) {
                            consumeRestartBudget(context)
                            FileLogger.i(
                                TAG,
                                "Detached relaunch scheduled; system shell will stop and restart the app"
                            )
                            true
                        } else {
                            FileLogger.e(
                                TAG,
                                "Detached relaunch was not confirmed; keeping app process alive"
                            )
                            false
                        }
                    } else {
                        // 本地 ADB 不可用时不能自杀，否则会留下 stopped 状态，
                        // 只能等用户手动点图标。保留进程，交给 Guardian 后续重试。
                        FileLogger.w(
                            TAG,
                            "Local ADB unavailable; keeping app process alive for later retry"
                        )
                        false
                    }
                } catch (e: Exception) {
                    FileLogger.e(
                        TAG,
                        "Failed to schedule detached relaunch; keeping app process alive",
                        e
                    )
                    false
                }
                if (!scheduled) {
                    mainHandler.post { scheduleRelaunchRetry(context) }
                }
            }
        }, 500L)
    }

    private fun scheduleRelaunchRetry(context: Context) {
        mainHandler.postDelayed({
            if (!NavBarAccessibilityService.isRunning) {
                ensureNavBarShown(context)
            }
        }, 30_000L)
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
