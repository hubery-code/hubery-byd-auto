package com.hubery.byd.auto.manager

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import com.hubery.byd.auto.util.FileLogger
import com.hubery.byd.auto.adb.LocalAdbClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 自动提权管理器。
 *
 * 核心原则：
 * 1. 绝不清除/toggle已有的 enabled_accessibility_services，只做"补充"
 * 2. 防止并发
 * 3. 提权完成后通过回调通知调用方
 */
object PermissionAutoGrantManager {
    private const val TAG = "PermissionAutoGrantManager"
    private val ACCESSIBILITY_SERVICE_LONG = "com.hubery.byd.auto/com.hubery.byd.auto.service.NavBarAccessibilityService"
    private val ACCESSIBILITY_SERVICE_SHORT = "com.hubery.byd.auto/.service.NavBarAccessibilityService"
    private const val PACKAGE_NAME = "com.hubery.byd.auto"

    private val running = AtomicBoolean(false)
    private val backgroundHardened = AtomicBoolean(false)

    interface Callback {
        fun onGrantFinished(accessibilityServiceInSettings: Boolean)
    }

    /**
     * 启动自动提权流程。
     * @param context Context
     * @param forceToggle 如果服务已经在设置里但无法绑定，设为 true 会强制"清除再写入"来重启服务
     * @param callback 可选回调，在提权完成后主线程通知
     * @param forceReapplyAll 为 true 时强制重新执行全部 AppOps 与 Doze 白名单命令
     */
    @JvmStatic
    @JvmOverloads
    fun startAutoGrantProcess(
        context: Context,
        forceToggle: Boolean = false,
        callback: Callback? = null,
        forceReapplyAll: Boolean = false
    ) {
        if (!running.compareAndSet(false, true)) {
            FileLogger.i(TAG, "Auto-grant already in progress, skipping.")
            return
        }

        val appContext = context.applicationContext

        GlobalScope.launch(Dispatchers.IO) {
            var serviceInSettings = false
            try {
                FileLogger.i(TAG, "Starting ADB auto-grant process...")
                val adbCmd = LocalAdbClient.getInstance(appContext)

                var connected = false
                for (i in 0 until 30) {
                    if (adbCmd.generateConnection()) {
                        connected = true
                        break
                    }
                    FileLogger.d(TAG, "ADB not ready, waiting... ($i/30)")
                    Thread.sleep(1000)
                }

                if (!connected) {
                    FileLogger.e(TAG, "Failed to connect to local ADB server after 30s.")
                    // 即使 ADB 连不上，如果设置里已经有我们的服务，也返回 true
                    serviceInSettings = isAccessibilityServiceInSettings(appContext)
                    return@launch
                }

                // 1. 静默授予运行时与安全设置权限
                val runtimeGrants = PermissionAutoGrantShell.buildRuntimePermissionGrantEntries(
                    PACKAGE_NAME,
                    Build.VERSION.SDK_INT
                )
                for ((permission, command) in runtimeGrants) {
                    if (forceReapplyAll ||
                        appContext.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED
                    ) {
                        val output = adbCmd.exec(command)
                        FileLogger.i(
                            TAG,
                            "Executed grant [$permission] via ADB -> ${output?.trim().orEmpty()}"
                        )
                    }
                }

                // 2. 授予悬浮窗、未知来源安装、后台保活 AppOps 与 Doze 白名单
                val shouldApplyHardening = forceReapplyAll ||
                    !Settings.canDrawOverlays(appContext) ||
                    backgroundHardened.compareAndSet(false, true)
                if (shouldApplyHardening) {
                    val opsCommands = PermissionAutoGrantShell.buildAppOpsAndWhitelistCommands(
                        PACKAGE_NAME,
                        Build.VERSION.SDK_INT
                    )
                    for (command in opsCommands) {
                        val output = adbCmd.exec(command)
                        FileLogger.i(
                            TAG,
                            "Executed hardening [$command] -> ${output?.trim().orEmpty()}"
                        )
                    }
                    backgroundHardened.set(true)
                    RotationManager.ensureApplied(appContext)
                    com.hubery.byd.auto.voice.FloatVoiceBallManager.ensureShown(appContext)
                } else {
                    FileLogger.d(TAG, "AppOps and background whitelist already applied")
                }

                // 3. 确保无障碍服务在设置里
                var currentServices = Settings.Secure.getString(appContext.contentResolver, "enabled_accessibility_services") ?: ""
                var serviceInSettingsStatus = currentServices.contains(ACCESSIBILITY_SERVICE_LONG) || currentServices.contains(ACCESSIBILITY_SERVICE_SHORT)

                if (forceToggle) {
                    FileLogger.i(TAG, "Force toggle requested, cleaning our service from settings first")
                    val cleanServices = currentServices
                        .replace(ACCESSIBILITY_SERVICE_LONG, "")
                        .replace(ACCESSIBILITY_SERVICE_SHORT, "")
                        .replace("::", ":").trim(':')
                    if (cleanServices.isEmpty()) {
                        adbCmd.exec("settings delete secure enabled_accessibility_services")
                    } else {
                        adbCmd.exec("settings put secure enabled_accessibility_services $cleanServices")
                    }
                    Thread.sleep(500)
                    currentServices = Settings.Secure.getString(appContext.contentResolver, "enabled_accessibility_services") ?: ""
                    serviceInSettingsStatus = currentServices.contains(ACCESSIBILITY_SERVICE_LONG) || currentServices.contains(ACCESSIBILITY_SERVICE_SHORT)
                }

                if (!serviceInSettingsStatus) {
                    val servicesToSet = if (currentServices.isBlank()) {
                        ACCESSIBILITY_SERVICE_LONG
                    } else {
                        "$currentServices:$ACCESSIBILITY_SERVICE_LONG"
                    }

                    adbCmd.exec("settings put secure enabled_accessibility_services $servicesToSet")
                    adbCmd.exec("settings put secure accessibility_enabled 0")
                    Thread.sleep(200)
                    adbCmd.exec("settings put secure accessibility_enabled 1")
                    FileLogger.i(TAG, "Service added/re-added to settings")
                } else {
                    // 已在设置里且不需要 forceToggle，确保 accessibility_enabled=1 即可
                    adbCmd.exec("settings put secure accessibility_enabled 0")
                    Thread.sleep(200)
                    adbCmd.exec("settings put secure accessibility_enabled 1")
                    FileLogger.i(TAG, "Service already in settings, ensured accessibility_enabled=1")
                }

                // 关键：以回读到的真实结果为准，而不是假设命令成功。
                // adbCmd.exec 失败时返回空串/null 且不抛异常，之前无条件置 true
                // 会让调用方误判为已生效，进而走进 force-stop 自杀分支。
                val verifiedServices = Settings.Secure.getString(
                    appContext.contentResolver,
                    "enabled_accessibility_services"
                ) ?: ""
                serviceInSettings = verifiedServices.contains(ACCESSIBILITY_SERVICE_LONG) ||
                    verifiedServices.contains(ACCESSIBILITY_SERVICE_SHORT)
                if (!serviceInSettings) {
                    FileLogger.e(
                        TAG,
                        "Accessibility service NOT present after grant, actual=$verifiedServices"
                    )
                } else {
                    FileLogger.i(TAG, "Accessibility service verified in settings")
                }

                FileLogger.i(TAG, "Auto-grant completed.")
            } catch (e: Exception) {
                FileLogger.e(TAG, "Error in auto-grant", e)
            } finally {
                running.set(false)
                val finalResult = serviceInSettings
                if (callback != null) {
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        callback.onGrantFinished(finalResult)
                    }
                }
            }
        }
    }

    fun isAccessibilityServiceInSettings(context: Context): Boolean {
        return try {
            val services = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            services.contains(ACCESSIBILITY_SERVICE_LONG) || services.contains(ACCESSIBILITY_SERVICE_SHORT)
        } catch (e: Exception) {
            false
        }
    }
}
