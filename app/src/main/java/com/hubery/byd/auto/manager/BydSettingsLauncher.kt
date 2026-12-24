package com.hubery.byd.auto.manager

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.hubery.byd.auto.util.FileLogger

/**
 * 车机系统设置入口。
 *
 * 优先打开 BYD 系统内置页面（ADB 开关、无障碍、自启动管理），
 * 找不到时再回退到标准 Android 设置页，避免只打开通用设置让用户迷路。
 */
object BydSettingsLauncher {
    private const val TAG = "BydSettingsLauncher"

    internal const val BYD_DEV_TOOLS_PACKAGE = "com.byd.byddevelopmenttools"
    internal const val BYD_ADB_SETTINGS_ACTIVITY =
        "com.byd.byddevelopmenttools.ADBSettingsActivity"
    internal const val BYD_SYSTEM_SETTINGS_PACKAGE = "com.byd.systemsettings"
    internal const val BYD_ACCESSIBILITY_ACTIVITY =
        "com.byd.systemsettings.accessibility.AccessibilityMainActivity"
    internal const val BYD_APP_START_PACKAGE = "com.byd.appstartmanagement"
    internal const val BYD_APP_START_ACTIVITY =
        "com.byd.appstartmanagement.frame.AppStartManagement"

    fun openAdbSettings(context: Context): Boolean = startFirstAvailable(
        context,
        "ADB 开关",
        listOf(
            componentIntent(BYD_DEV_TOOLS_PACKAGE, BYD_ADB_SETTINGS_ACTIVITY),
            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
    )

    fun openAccessibilitySettings(context: Context): Boolean = startFirstAvailable(
        context,
        "无障碍设置",
        listOf(
            componentIntent(BYD_SYSTEM_SETTINGS_PACKAGE, BYD_ACCESSIBILITY_ACTIVITY),
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
    )

    fun openAutoStartSettings(context: Context): Boolean = startFirstAvailable(
        context,
        "自启动管理",
        listOf(
            componentIntent(BYD_APP_START_PACKAGE, BYD_APP_START_ACTIVITY),
            appDetailsIntent(context),
            Intent(Settings.ACTION_SETTINGS)
        )
    )

    fun openOverlaySettings(context: Context): Boolean = startFirstAvailable(
        context,
        "悬浮窗权限",
        listOf(
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri(context)),
            appDetailsIntent(context),
            Intent(Settings.ACTION_SETTINGS)
        )
    )

    fun openUnknownInstallSettings(context: Context): Boolean {
        val intents = mutableListOf<Intent>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            intents += Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, packageUri(context))
        }
        intents += appDetailsIntent(context)
        intents += Intent(Settings.ACTION_SETTINGS)
        return startFirstAvailable(context, "未知来源安装", intents)
    }

    fun openAppDetails(context: Context): Boolean = startFirstAvailable(
        context,
        "应用详情",
        listOf(
            appDetailsIntent(context),
            Intent(Settings.ACTION_SETTINGS)
        )
    )

    private fun packageUri(context: Context): Uri =
        Uri.parse("package:${context.packageName}")

    private fun appDetailsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(context))

    private fun componentIntent(packageName: String, className: String): Intent =
        Intent().setComponent(ComponentName(packageName, className))

    private fun startFirstAvailable(
        context: Context,
        label: String,
        intents: List<Intent>
    ): Boolean {
        for (intent in intents) {
            try {
                val launchIntent = Intent(intent)
                if (context !is Activity) {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(launchIntent)
                val target = launchIntent.component?.flattenToShortString()
                    ?: launchIntent.action
                    ?: "unknown"
                FileLogger.i(TAG, "Opened $label via $target")
                return true
            } catch (e: Exception) {
                val target = intent.component?.flattenToShortString()
                    ?: intent.action
                    ?: "unknown"
                FileLogger.w(TAG, "Failed to open $label via $target: ${e.message}")
            }
        }
        FileLogger.e(TAG, "No available settings page for $label")
        return false
    }
}
