package com.hubery.byd.auto.manager

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import com.hubery.byd.auto.util.FileLogger

object RotationManager {
    private const val TAG = "RotationManager"
    private var controlView: View? = null
    private var isViewAdded = false

    fun isLandscapeForced(): Boolean {
        return isViewAdded
    }

    fun forceLandscape(context: Context) {
        if (!Settings.canDrawOverlays(context)) {
            Toast.makeText(context, "需要悬浮窗权限才能强制横屏！", Toast.LENGTH_SHORT).show()
            requestOverlayPermission(context)
            return
        }

        if (isViewAdded) return

        try {
            val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) 
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY 
                else 
                    WindowManager.LayoutParams.TYPE_SYSTEM_ALERT,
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
            FileLogger.d(TAG, "强制横屏悬浮窗已添加")
        } catch (e: Exception) {
            FileLogger.e(TAG, "添加强制横屏悬浮窗失败", e)
        }
    }

    fun removeForceLandscape(context: Context) {
        if (!isViewAdded || controlView == null) return

        try {
            val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            windowManager.removeView(controlView)
            isViewAdded = false
            FileLogger.d(TAG, "强制横屏悬浮窗已移除")
            Toast.makeText(context, "已取消强制横屏", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            FileLogger.e(TAG, "移除强制横屏悬浮窗失败", e)
        }
    }

    private fun requestOverlayPermission(context: Context) {
        val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
        intent.data = Uri.parse("package:\${context.packageName}")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
