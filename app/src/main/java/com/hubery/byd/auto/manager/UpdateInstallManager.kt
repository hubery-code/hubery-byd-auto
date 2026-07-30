package com.hubery.byd.auto.manager

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.hubery.byd.auto.BuildConfig
import com.hubery.byd.auto.util.FileLogger
import com.hubery.byd.auto.adb.LocalAdbClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

sealed interface SilentInstallResult {
    data object NotCar : SilentInstallResult
    data object Started : SilentInstallResult
    data class Failed(val message: String) : SilentInstallResult
}

sealed interface SystemInstallResult {
    data object InstallerOpened : SystemInstallResult
    data object PermissionRequired : SystemInstallResult
    data class Failed(val message: String) : SystemInstallResult
}

object UpdateInstallManager {
    private const val TAG = "UpdateInstallManager"

    suspend fun trySilentInstall(context: Context, apkFile: File): SilentInstallResult {
        if (!isCarEnvironment(context)) {
            return SilentInstallResult.NotCar
        }
        return withContext(Dispatchers.IO) {
            try {
                val adb = LocalAdbClient.getInstance(context.applicationContext)
                if (!adb.generateConnection()) {
                    return@withContext SilentInstallResult.Failed("车机安装服务未连接")
                }

                val apkPath = apkFile.absolutePath
                if (!apkFile.exists() || !apkPath.matches(Regex("^[A-Za-z0-9_./-]+$"))) {
                    return@withContext SilentInstallResult.Failed("升级文件路径无效")
                }
                FileLogger.i(TAG, "Starting silent package install: $apkPath")
                val result = adb.exec("pm install -r \"$apkPath\"")
                if (result?.contains("Success", ignoreCase = true) == true) {
                    SilentInstallResult.Started
                } else {
                    FileLogger.w(TAG, "Silent install result: ${result.orEmpty()}")
                    SilentInstallResult.Failed("静默安装未成功")
                }
            } catch (e: Exception) {
                FileLogger.e(TAG, "Silent install failed", e)
                SilentInstallResult.Failed(e.message ?: "静默安装失败")
            }
        }
    }

    fun openSystemInstaller(context: Context, apkFile: File): SystemInstallResult {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            return SystemInstallResult.PermissionRequired
        }

        return try {
            val apkUri = FileProvider.getUriForFile(
                context,
                "${BuildConfig.APPLICATION_ID}.update.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            SystemInstallResult.InstallerOpened
        } catch (e: Exception) {
            FileLogger.e(TAG, "Failed to open system package installer", e)
            SystemInstallResult.Failed(e.message ?: "无法打开系统安装界面")
        }
    }

    fun unknownSourcesSettingsIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        )
    }

    private fun isCarEnvironment(context: Context): Boolean {
        if (
            context.packageManager.hasSystemFeature(
                PackageManager.FEATURE_AUTOMOTIVE
            )
        ) {
            return true
        }
        val deviceIdentity = listOf(
            Build.MANUFACTURER,
            Build.BRAND,
            Build.MODEL,
            Build.DEVICE,
            Build.PRODUCT
        ).joinToString(" ").lowercase()
        return "byd" in deviceIdentity
    }
}
