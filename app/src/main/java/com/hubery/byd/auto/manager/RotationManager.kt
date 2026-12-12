package com.hubery.byd.auto.manager

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import com.hubery.byd.auto.util.FileLogger
import com.hubery.byd.auto.adb.LocalAdbClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch

/**
 * 纯逻辑构造系统级横屏锁定/恢复 ADB 命令并校验结果标记。
 */
internal object RotationShell {
    const val ROTATION_OK_MARKER = "__HUBERY_ROTATION_OK__"

    fun buildLockLandscapeCommand(): String =
        "settings put system accelerometer_rotation 0 && settings put system user_rotation 0 && echo $ROTATION_OK_MARKER"

    fun buildRestoreRotationCommand(): String =
        "settings put system accelerometer_rotation 1 && echo $ROTATION_OK_MARKER"

    fun isCommandConfirmed(output: String?): Boolean {
        return output.orEmpty().lineSequence().any { it.trim() == ROTATION_OK_MARKER }
    }
}

object RotationManager {
    private const val TAG = "RotationManager"
    private const val ADB_ROTATION_TIMEOUT_MS = 3_000
    private val mainHandler = Handler(Looper.getMainLooper())

    private var controlView: View? = null

    @Volatile
    private var isViewAdded = false

    @Volatile
    private var isSystemLocked = false

    fun isLandscapeForced(): Boolean {
        return isSystemLocked || isViewAdded
    }

    fun forceLandscape(context: Context) {
        val appContext = context.applicationContext
        GlobalScope.launch(Dispatchers.IO) {
            val systemLocked = try {
                val adbCmd = LocalAdbClient.getInstance(appContext)
                if (adbCmd.generateConnection()) {
                    val output = adbCmd._execAdbCmd(
                        RotationShell.buildLockLandscapeCommand(),
                        ADB_ROTATION_TIMEOUT_MS
                    )
                    RotationShell.isCommandConfirmed(output)
                } else {
                    false
                }
            } catch (e: Exception) {
                FileLogger.e(TAG, "系统级横屏锁定 ADB 执行异常", e)
                false
            }

            if (systemLocked) {
                isSystemLocked = true
                FileLogger.i(TAG, "已通过本地 ADB 完成系统级横屏锁定")
                if (isViewAdded) {
                    mainHandler.post { removeOverlayViewOnly(appContext) }
                }
            } else {
                mainHandler.post { addOverlayFallback(appContext) }
            }
        }
    }

    private fun addOverlayFallback(context: Context) {
        if (!Settings.canDrawOverlays(context)) {
            FileLogger.w(TAG, "本地 ADB 不可用且无悬浮窗权限，跳过透明悬浮窗横屏兜底")
            return
        }

        if (isViewAdded) return

        try {
            val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_SYSTEM_ALERT
                },
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                screenOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }

            if (controlView == null) {
                controlView = View(context).apply {
                    setBackgroundColor(Color.TRANSPARENT)
                }
            }

            windowManager.addView(controlView, params)
            isViewAdded = true
            FileLogger.d(TAG, "强制横屏悬浮窗兜底已添加")
        } catch (e: Exception) {
            FileLogger.e(TAG, "添加强制横屏悬浮窗失败", e)
        }
    }

    private fun removeOverlayViewOnly(context: Context) {
        if (!isViewAdded || controlView == null) return
        try {
            val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            windowManager.removeView(controlView)
            isViewAdded = false
            FileLogger.d(TAG, "强制横屏悬浮窗已移除")
        } catch (e: Exception) {
            FileLogger.e(TAG, "移除强制横屏悬浮窗失败", e)
        }
    }

    fun removeForceLandscape(context: Context) {
        val appContext = context.applicationContext
        val wasSystemLocked = isSystemLocked
        val wasViewAdded = isViewAdded

        if (wasSystemLocked) {
            GlobalScope.launch(Dispatchers.IO) {
                try {
                    val adbCmd = LocalAdbClient.getInstance(appContext)
                    if (adbCmd.generateConnection()) {
                        val output = adbCmd._execAdbCmd(
                            RotationShell.buildRestoreRotationCommand(),
                            ADB_ROTATION_TIMEOUT_MS
                        )
                        if (RotationShell.isCommandConfirmed(output)) {
                            FileLogger.i(TAG, "已通过本地 ADB 恢复自动旋转")
                        }
                    }
                } catch (e: Exception) {
                    FileLogger.e(TAG, "恢复系统旋转失败", e)
                } finally {
                    isSystemLocked = false
                }
            }
        }

        if (wasViewAdded) {
            mainHandler.post { removeOverlayViewOnly(appContext) }
        }

        if (wasSystemLocked || wasViewAdded) {
            mainHandler.post {
                Toast.makeText(appContext, "已取消强制横屏", Toast.LENGTH_SHORT).show()
            }
        }
    }

    @Suppress("unused")
    private fun requestOverlayPermission(context: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
        intent.data = Uri.parse("package:${context.packageName}")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
