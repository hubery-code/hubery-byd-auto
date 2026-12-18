package com.hubery.byd.auto.manager

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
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
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import com.hubery.byd.auto.service.NavBarAccessibilityService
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

/**
 * 纯逻辑解析强制横屏悬浮窗类型及升级判定，便于单测验证。
 */
internal object RotationOverlayPolicy {
    const val TYPE_ACCESSIBILITY_OVERLAY = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY

    fun resolveOverlayType(
        hasAccessibilityService: Boolean,
        canDrawOverlays: Boolean,
        sdkInt: Int
    ): Int? {
        if (hasAccessibilityService) {
            return TYPE_ACCESSIBILITY_OVERLAY
        }
        if (!canDrawOverlays) {
            return null
        }
        return if (sdkInt >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_SYSTEM_ALERT
        }
    }

    fun needsOverlayRefresh(currentType: Int, targetType: Int?): Boolean {
        return targetType != null && currentType != targetType
    }
}

@SuppressLint("StaticFieldLeak")
object RotationManager {
    private const val TAG = "RotationManager"
    private const val PREFS_NAME = "app_prefs"
    private const val KEY_FORCE_LANDSCAPE_ENABLED = "force_landscape_enabled"
    private const val ADB_ROTATION_TIMEOUT_MS = 3_000
    private val mainHandler = Handler(Looper.getMainLooper())

    private var controlView: View? = null
    private var overlayWindowManager: WindowManager? = null
    private var currentOverlayType: Int = 0

    @Volatile
    private var isViewAdded = false

    @Volatile
    private var isSystemLocked = false

    fun isForceLandscapeEnabled(context: Context): Boolean {
        return context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_FORCE_LANDSCAPE_ENABLED, true)
    }

    fun setForceLandscapeEnabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_FORCE_LANDSCAPE_ENABLED, enabled)
            .apply()
        if (enabled) {
            forceLandscape(appContext)
        } else {
            removeForceLandscape(appContext)
        }
    }

    fun isLandscapeForced(): Boolean {
        return isViewAdded || isSystemLocked
    }

    fun ensureApplied(context: Context) {
        val appContext = context.applicationContext
        if (isForceLandscapeEnabled(appContext)) {
            applyForceLandscape(appContext)
        }
    }

    fun forceLandscape(context: Context) {
        val appContext = context.applicationContext
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_FORCE_LANDSCAPE_ENABLED, true)
            .apply()
        applyForceLandscape(appContext)
    }

    private fun applyForceLandscape(appContext: Context) {
        // 无论本地 ADB 是否成功，都必须在主线程挂载透明强制横屏悬浮窗。
        // accelerometer_rotation=0 仅关闭自动旋转，优先级低于第三方 App 声明的 portrait；
        // 只有带 SCREEN_ORIENTATION_LANDSCAPE 的全局系统悬浮窗才能持续压制竖屏切换。
        mainHandler.post {
            if (isForceLandscapeEnabled(appContext)) {
                ensureLandscapeOverlay(appContext, NavBarAccessibilityService.instance)
            }
        }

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
                FileLogger.i(TAG, "已通过本地 ADB 辅助锁定系统自动旋转（保留强制横屏悬浮窗压制）")
            }
        }
    }

    fun onAccessibilityServiceConnected(service: AccessibilityService) {
        val appContext = service.applicationContext
        if (!isForceLandscapeEnabled(appContext)) return
        mainHandler.post {
            if (isForceLandscapeEnabled(appContext)) {
                ensureLandscapeOverlay(appContext, service)
            }
        }
    }

    fun onAccessibilityServiceDestroyed(service: AccessibilityService) {
        val appContext = service.applicationContext
        mainHandler.post {
            if (isViewAdded && currentOverlayType == RotationOverlayPolicy.TYPE_ACCESSIBILITY_OVERLAY) {
                removeOverlayViewOnly()
            }
            if (isForceLandscapeEnabled(appContext)) {
                val fallbackService = NavBarAccessibilityService.instance?.takeIf { it !== service }
                ensureLandscapeOverlay(appContext, fallbackService)
            }
        }
    }

    private fun ensureLandscapeOverlay(
        appContext: Context,
        accessibilityService: AccessibilityService?
    ) {
        val activeService = accessibilityService?.takeIf {
            NavBarAccessibilityService.isRunning || NavBarAccessibilityService.instance === it
        }
        val canDrawOverlays = Settings.canDrawOverlays(appContext)
        val targetType = RotationOverlayPolicy.resolveOverlayType(
            hasAccessibilityService = activeService != null,
            canDrawOverlays = canDrawOverlays,
            sdkInt = Build.VERSION.SDK_INT
        )

        if (targetType == null) {
            FileLogger.w(TAG, "无障碍未就绪且无悬浮窗权限，暂无法添加强制横屏透明层")
            return
        }

        if (isViewAdded) {
            if (!RotationOverlayPolicy.needsOverlayRefresh(currentOverlayType, targetType)) {
                return
            }
            FileLogger.i(
                TAG,
                "升级强制横屏透明层窗口类型: $currentOverlayType -> $targetType"
            )
            removeOverlayViewOnly()
        }

        val hostContext: Context = if (targetType == RotationOverlayPolicy.TYPE_ACCESSIBILITY_OVERLAY) {
            activeService ?: return
        } else {
            appContext
        }

        try {
            val windowManager = hostContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            @Suppress("DEPRECATION")
            val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

            val params = WindowManager.LayoutParams(
                1,
                1,
                targetType,
                flags,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 0
                y = 0
                screenOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }

            val view = controlView ?: View(appContext).apply {
                setBackgroundColor(Color.TRANSPARENT)
            }.also { controlView = it }

            windowManager.addView(view, params)
            overlayWindowManager = windowManager
            currentOverlayType = targetType
            isViewAdded = true
            FileLogger.i(TAG, "强制横屏透明层已挂载 (type=$targetType)")
        } catch (e: Exception) {
            FileLogger.e(TAG, "挂载强制横屏透明层失败 (type=$targetType)", e)
            // 若无障碍窗口添加失败且具备悬浮窗权限，尝试降级一次
            if (targetType == RotationOverlayPolicy.TYPE_ACCESSIBILITY_OVERLAY && canDrawOverlays) {
                val fallbackType = RotationOverlayPolicy.resolveOverlayType(
                    hasAccessibilityService = false,
                    canDrawOverlays = true,
                    sdkInt = Build.VERSION.SDK_INT
                )
                if (fallbackType != null) {
                    addFallbackOverlay(appContext, fallbackType)
                }
            }
        }
    }

    private fun addFallbackOverlay(appContext: Context, fallbackType: Int) {
        try {
            val windowManager = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            @Suppress("DEPRECATION")
            val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN

            val params = WindowManager.LayoutParams(
                1,
                1,
                fallbackType,
                flags,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 0
                y = 0
                screenOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }

            val view = controlView ?: View(appContext).apply {
                setBackgroundColor(Color.TRANSPARENT)
            }.also { controlView = it }

            windowManager.addView(view, params)
            overlayWindowManager = windowManager
            currentOverlayType = fallbackType
            isViewAdded = true
            FileLogger.i(TAG, "强制横屏透明层已降级挂载 (type=$fallbackType)")
        } catch (e: Exception) {
            FileLogger.e(TAG, "降级挂载强制横屏透明层失败 (type=$fallbackType)", e)
        }
    }

    private fun removeOverlayViewOnly() {
        val view = controlView
        val wm = overlayWindowManager
        if (!isViewAdded || view == null || wm == null) {
            isViewAdded = false
            overlayWindowManager = null
            currentOverlayType = 0
            return
        }
        try {
            wm.removeView(view)
            FileLogger.d(TAG, "强制横屏透明层已移除 (type=$currentOverlayType)")
        } catch (e: Exception) {
            FileLogger.e(TAG, "移除强制横屏透明层失败 (type=$currentOverlayType)", e)
        } finally {
            isViewAdded = false
            overlayWindowManager = null
            currentOverlayType = 0
        }
    }

    fun removeForceLandscape(context: Context) {
        val appContext = context.applicationContext
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_FORCE_LANDSCAPE_ENABLED, false)
            .apply()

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

        mainHandler.post {
            if (isViewAdded) {
                removeOverlayViewOnly()
            }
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
