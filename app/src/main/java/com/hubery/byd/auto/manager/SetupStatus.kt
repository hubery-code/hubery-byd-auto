package com.hubery.byd.auto.manager

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.hubery.byd.auto.service.NavBarAccessibilityService
import com.hubery.byd.auto.adb.LocalAdbClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 首次安装/日常自检共用的初始化状态模型。
 *
 * 核心功能（车控、导航栏、实体按键、BLE）只依赖：
 * 悬浮窗 + 无障碍 + 定位与蓝牙权限。
 * 本地 ADB、系统设置权限、未知来源安装属于高级能力，缺失时只影响
 * 自动授权、沉浸式策略、静默安装/应用冻结等功能。
 */
enum class SetupItem(val label: String) {
    ADB("本地 ADB"),
    SECURE_SETTINGS("系统设置权限"),
    OVERLAY("悬浮窗"),
    ACCESSIBILITY("无障碍服务"),
    BLUETOOTH("定位与蓝牙"),
    UNKNOWN_INSTALL("未知来源安装")
}

data class SetupStatus(
    val adbConnected: Boolean,
    val adbPort: Int,
    val writeSecureSettings: Boolean,
    val overlay: Boolean,
    val accessibilityInSettings: Boolean,
    val accessibilityRunning: Boolean,
    val bluetoothLocation: Boolean,
    val unknownInstall: Boolean
) {
    val accessibilityReady: Boolean
        get() = accessibilityRunning || accessibilityInSettings

    val coreReady: Boolean
        get() = overlay && accessibilityReady && bluetoothLocation

    val fullyReady: Boolean
        get() = coreReady && adbConnected && writeSecureSettings && unknownInstall

    fun isReady(item: SetupItem): Boolean = when (item) {
        SetupItem.ADB -> adbConnected
        SetupItem.SECURE_SETTINGS -> writeSecureSettings
        SetupItem.OVERLAY -> overlay
        SetupItem.ACCESSIBILITY -> accessibilityReady
        SetupItem.BLUETOOTH -> bluetoothLocation
        SetupItem.UNKNOWN_INSTALL -> unknownInstall
    }

    val missingItems: List<SetupItem>
        get() = SetupItem.values().filter { !isReady(it) }

    val missingCoreItems: List<SetupItem>
        get() = listOf(
            SetupItem.OVERLAY,
            SetupItem.ACCESSIBILITY,
            SetupItem.BLUETOOTH
        ).filter { !isReady(it) }
}

object SetupStatusChecker {
    private val REQUIRED_BLUETOOTH_PERMISSIONS = arrayOf(
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.BLUETOOTH_ADVERTISE
    )

    fun captureLocal(
        context: Context,
        adbConnected: Boolean = false,
        adbPort: Int = 0
    ): SetupStatus {
        val appContext = context.applicationContext
        return SetupStatus(
            adbConnected = adbConnected,
            adbPort = adbPort,
            writeSecureSettings = ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.WRITE_SECURE_SETTINGS
            ) == PackageManager.PERMISSION_GRANTED,
            overlay = Settings.canDrawOverlays(appContext),
            accessibilityInSettings = PermissionAutoGrantManager.isAccessibilityServiceInSettings(appContext),
            accessibilityRunning = NavBarAccessibilityService.isRunning,
            bluetoothLocation = isBluetoothReady(appContext),
            unknownInstall = isUnknownInstallReady(appContext)
        )
    }

    /**
     * 在 IO 线程检测本地 ADB，再把完整状态返回给 UI。
     */
    suspend fun capture(context: Context): SetupStatus = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val adb = LocalAdbClient.getInstance(appContext)
        val connected = try {
            adb.generateConnection()
        } catch (_: Exception) {
            false
        }
        captureLocal(appContext, connected, adb.resolvedPort)
    }

    fun isBluetoothReady(context: Context): Boolean {
        val appContext = context.applicationContext
        if (ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            return true
        }
        return REQUIRED_BLUETOOTH_PERMISSIONS.all { permission ->
            ContextCompat.checkSelfPermission(appContext, permission) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun isUnknownInstallReady(context: Context): Boolean {
        val appContext = context.applicationContext
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            appContext.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }
}

/**
 * 统一运行时权限缺失列表，避免 MainActivity / SetupGuideActivity 各维护一份。
 */
object RuntimePermissionRequests {
    fun missing(context: Context): List<String> {
        val appContext = context.applicationContext
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.ACCESS_FINE_LOCATION
        }
        if (ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.RECORD_AUDIO
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.RECORD_AUDIO
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (ContextCompat.checkSelfPermission(
                    appContext,
                    Manifest.permission.BLUETOOTH_SCAN
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                needed += Manifest.permission.BLUETOOTH_SCAN
            }
            if (ContextCompat.checkSelfPermission(
                    appContext,
                    Manifest.permission.BLUETOOTH_CONNECT
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                needed += Manifest.permission.BLUETOOTH_CONNECT
            }
            if (ContextCompat.checkSelfPermission(
                    appContext,
                    Manifest.permission.BLUETOOTH_ADVERTISE
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                needed += Manifest.permission.BLUETOOTH_ADVERTISE
            }
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R &&
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            needed += Manifest.permission.WRITE_EXTERNAL_STORAGE
        }
        return needed
    }
}

object SetupGuidePrefs {
    const val PREFS_NAME = "app_prefs"
    const val KEY_AUTO_SHOWN = "setup_guide_auto_shown"
    const val KEY_COMPLETED = "setup_guide_completed"

    fun isAutoShown(context: Context): Boolean =
        prefs(context).getBoolean(KEY_AUTO_SHOWN, false)

    fun markAutoShown(context: Context) {
        prefs(context).edit().putBoolean(KEY_AUTO_SHOWN, true).apply()
    }

    fun isCompleted(context: Context): Boolean =
        prefs(context).getBoolean(KEY_COMPLETED, false)

    fun markCompleted(context: Context) {
        prefs(context).edit().putBoolean(KEY_COMPLETED, true).apply()
    }

    private fun prefs(context: Context) = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
