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
    private const val STAGE_TIMEOUT_MS = 30_000
    private const val INSTALL_TIMEOUT_MS = 120_000
    private const val CLEANUP_TIMEOUT_MS = 5_000
    private val SAFE_SHELL_PATH = Regex("^[A-Za-z0-9_./-]+$")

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
                if (
                    !apkFile.isFile ||
                    !apkFile.canRead() ||
                    apkFile.length() <= 0L ||
                    !apkPath.matches(SAFE_SHELL_PATH)
                ) {
                    return@withContext SilentInstallResult.Failed("升级文件路径无效")
                }

                FileLogger.i(
                    TAG,
                    "Preparing silent package install: source=$apkPath, size=${apkFile.length()}"
                )
                try {
                    val stageResult = adb._execAdbCmd(
                        UpdateInstallShell.buildStageCommand(apkPath),
                        STAGE_TIMEOUT_MS
                    )
                    FileLogger.i(
                        TAG,
                        "APK stage result: ${UpdateInstallShell.forLog(stageResult)}"
                    )
                    if (!UpdateInstallShell.isStageSuccessful(stageResult)) {
                        return@withContext SilentInstallResult.Failed(
                            "无法准备升级安装包：${UpdateInstallShell.summarize(stageResult)}"
                        )
                    }

                    val installResult = adb._execAdbCmd(
                        UpdateInstallShell.buildInstallCommand(),
                        INSTALL_TIMEOUT_MS
                    )
                    FileLogger.i(
                        TAG,
                        "Package install result: ${UpdateInstallShell.forLog(installResult)}"
                    )
                    if (UpdateInstallShell.isInstallSuccessful(installResult)) {
                        SilentInstallResult.Started
                    } else {
                        SilentInstallResult.Failed(
                            "静默安装未成功：${UpdateInstallShell.summarize(installResult)}"
                        )
                    }
                } finally {
                    val cleanupResult = adb._execAdbCmd(
                        UpdateInstallShell.buildCleanupCommand(),
                        CLEANUP_TIMEOUT_MS
                    )
                    if (!cleanupResult.isNullOrBlank()) {
                        FileLogger.i(
                            TAG,
                            "Staged APK cleanup result: ${UpdateInstallShell.forLog(cleanupResult)}"
                        )
                    }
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

    fun unknownSourcesSettingsIntent(context: Context): Intent? {
        val candidates = mutableListOf<Intent>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            candidates += Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            )
        }
        candidates += Intent(Settings.ACTION_SECURITY_SETTINGS)
        candidates += Intent(Settings.ACTION_SETTINGS)

        val resolved = candidates.firstOrNull { intent ->
            try {
                intent.resolveActivity(context.packageManager) != null
            } catch (e: Exception) {
                FileLogger.w(TAG, "Failed to resolve settings action ${intent.action}: ${e.message}")
                false
            }
        }
        if (resolved == null) {
            FileLogger.w(TAG, "No activity can handle install permission settings")
        } else {
            FileLogger.i(TAG, "Using install permission settings action: ${resolved.action}")
        }
        return resolved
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

internal object UpdateInstallShell {
    const val STAGED_APK_PATH = "/data/local/tmp/hubery-update.apk"
    private const val STAGE_SUCCESS_MARKER = "__HUBERY_APK_STAGED__"

    fun buildStageCommand(sourcePath: String): String {
        return "cp \"$sourcePath\" \"$STAGED_APK_PATH\"" +
            " && chmod 0644 \"$STAGED_APK_PATH\"" +
            " && echo $STAGE_SUCCESS_MARKER"
    }

    fun buildInstallCommand(): String {
        return "pm install -r \"$STAGED_APK_PATH\"; " +
            "hubery_install_exit=\$?; " +
            "rm -f \"$STAGED_APK_PATH\"; " +
            "echo __HUBERY_INSTALL_EXIT__=\$hubery_install_exit"
    }

    fun buildCleanupCommand(): String = "rm -f \"$STAGED_APK_PATH\""

    fun isStageSuccessful(output: String?): Boolean {
        return output.orEmpty().lineSequence().any { it.trim() == STAGE_SUCCESS_MARKER }
    }

    fun isInstallSuccessful(output: String?): Boolean {
        return output.orEmpty().lineSequence().any {
            it.trim().equals("Success", ignoreCase = true)
        }
    }

    fun summarize(output: String?): String {
        val normalized = output.orEmpty()
            .replace(Regex("\\s+"), " ")
            .trim()
        return when {
            normalized.isEmpty() -> "无返回结果"
            normalized.length <= 500 -> normalized
            else -> normalized.take(500) + "…"
        }
    }

    fun forLog(output: String?): String = output?.takeIf { it.isNotBlank() } ?: "<empty>"
}
