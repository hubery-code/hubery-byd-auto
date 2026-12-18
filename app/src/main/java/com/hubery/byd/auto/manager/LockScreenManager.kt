package com.hubery.byd.auto.manager

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import com.hubery.byd.auto.ui.LockScreenActivity
import com.hubery.byd.auto.util.FileLogger
import com.hubery.byd.auto.adb.LocalAdbClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 纯逻辑构造真息屏 ADB 命令并校验确认标记。
 */
internal object LockScreenShell {
    const val SLEEP_KEYCODE = 223
    const val SLEEP_CONFIRM_MARKER = "__HUBERY_SLEEP_OK__"

    fun buildSleepCommand(): String =
        "input keyevent $SLEEP_KEYCODE && echo $SLEEP_CONFIRM_MARKER"

    fun isSleepConfirmed(output: String?): Boolean {
        return output.orEmpty().lineSequence().any { it.trim() == SLEEP_CONFIRM_MARKER }
    }
}

/**
 * 纯逻辑判定是否需要回退到纯黑防误触息屏页面。
 */
internal object LockScreenPolicy {
    fun shouldFallbackToBlackScreen(
        commandConfirmed: Boolean,
        isScreenStillInteractive: Boolean
    ): Boolean {
        return !commandConfirmed || isScreenStillInteractive
    }
}

/**
 * 锁屏/息屏管理器。
 * 默认直接打开纯黑防误触 LockScreenActivity（车机上稳定可用）。
 * 若用户手动开启“优先尝试系统休眠息屏（实验）”，会先通过本地 ADB 发送 KEYCODE_SLEEP (223)，
 * 并在短延迟后通过 PowerManager.isInteractive 校验屏幕是否真正熄灭；
 * 若 ADB 不可用、命令未确认或屏幕仍点亮（DiLink 拦截了休眠键），自动回退到纯黑息屏页面。
 */
object LockScreenManager {
    private const val TAG = "LockScreenManager"
    private const val PREFS_NAME = "app_prefs"
    private const val KEY_REAL_SLEEP_LOCK_ENABLED = "experimental_real_sleep_lock_enabled"
    private const val ADB_SLEEP_TIMEOUT_MS = 3_000
    private const val SLEEP_VERIFY_DELAY_MS = 350L
    private val mainHandler = Handler(Looper.getMainLooper())

    fun isRealSleepEnabled(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_REAL_SLEEP_LOCK_ENABLED, false)
    }

    fun setRealSleepEnabled(context: Context, enabled: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_REAL_SLEEP_LOCK_ENABLED, enabled)
            .apply()
    }

    fun performLockScreen(context: Context) {
        val appContext = context.applicationContext
        if (!isRealSleepEnabled(appContext)) {
            launchBlackScreenFallback(appContext)
            return
        }

        GlobalScope.launch(Dispatchers.IO) {
            val commandConfirmed = try {
                val adbCmd = LocalAdbClient.getInstance(appContext)
                if (adbCmd.generateConnection()) {
                    val output = adbCmd._execAdbCmd(
                        LockScreenShell.buildSleepCommand(),
                        ADB_SLEEP_TIMEOUT_MS
                    )
                    val ok = LockScreenShell.isSleepConfirmed(output)
                    FileLogger.i(TAG, "Experimental sleep keyevent via ADB confirmed=$ok")
                    ok
                } else {
                    FileLogger.w(TAG, "Local ADB unavailable for sleep keyevent, falling back to black screen")
                    false
                }
            } catch (e: Exception) {
                FileLogger.e(TAG, "Sleep keyevent via ADB failed, falling back to black screen", e)
                false
            }

            var isStillInteractive = true
            if (commandConfirmed) {
                delay(SLEEP_VERIFY_DELAY_MS)
                isStillInteractive = isScreenInteractive(appContext)
                FileLogger.i(
                    TAG,
                    "Post-sleep screen interactive check: isInteractive=$isStillInteractive"
                )
            }

            if (LockScreenPolicy.shouldFallbackToBlackScreen(commandConfirmed, isStillInteractive)) {
                FileLogger.i(TAG, "Falling back to black screen LockScreenActivity")
                mainHandler.post {
                    launchBlackScreenFallback(appContext)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun isScreenInteractive(context: Context): Boolean {
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.isInteractive ?: true
        } catch (e: Exception) {
            FileLogger.w(TAG, "Failed to query PowerManager.isInteractive: ${e.message}")
            true
        }
    }

    private fun launchBlackScreenFallback(context: Context) {
        val lockIntent = Intent(context, LockScreenActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        context.startActivity(lockIntent)
    }
}
