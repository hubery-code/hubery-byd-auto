package com.hubery.byd.auto.manager

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.hubery.byd.auto.ui.LockScreenActivity
import com.hubery.byd.auto.util.FileLogger
import com.hubery.byd.auto.adb.LocalAdbClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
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
 * 锁屏/息屏管理器。
 * 开启“优先真息屏”时先通过本地 ADB 发送 KEYCODE_SLEEP (223)；
 * 若本地 ADB 不可用或执行未确认，则自动回退到纯黑防误触 LockScreenActivity。
 */
object LockScreenManager {
    private const val TAG = "LockScreenManager"
    private const val PREFS_NAME = "app_prefs"
    private const val KEY_REAL_SLEEP_LOCK_ENABLED = "real_sleep_lock_enabled"
    private const val ADB_SLEEP_TIMEOUT_MS = 3_000
    private val mainHandler = Handler(Looper.getMainLooper())

    fun isRealSleepEnabled(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_REAL_SLEEP_LOCK_ENABLED, true)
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
            val confirmed = try {
                val adbCmd = LocalAdbClient.getInstance(appContext)
                if (adbCmd.generateConnection()) {
                    val output = adbCmd._execAdbCmd(
                        LockScreenShell.buildSleepCommand(),
                        ADB_SLEEP_TIMEOUT_MS
                    )
                    val ok = LockScreenShell.isSleepConfirmed(output)
                    FileLogger.i(TAG, "Real sleep via ADB confirmed=$ok")
                    ok
                } else {
                    FileLogger.w(TAG, "Local ADB unavailable for real sleep, falling back to black screen")
                    false
                }
            } catch (e: Exception) {
                FileLogger.e(TAG, "Real sleep via ADB failed, falling back to black screen", e)
                false
            }

            if (!confirmed) {
                mainHandler.post {
                    launchBlackScreenFallback(appContext)
                }
            }
        }
    }

    private fun launchBlackScreenFallback(context: Context) {
        val lockIntent = Intent(context, LockScreenActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        context.startActivity(lockIntent)
    }
}
