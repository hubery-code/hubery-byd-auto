package com.hubery.byd.auto.manager

import android.content.Context
import com.hubery.byd.auto.util.FileLogger
import com.hubery.byd.auto.adb.LocalAdbClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 纯逻辑构造应用冻结/恢复与车机维护命令，并内置核心系统包保护白名单。
 */
internal object AppFreezeShell {
    private val PACKAGE_NAME_REGEX = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")

    const val FREEZE_OK_MARKER = "__HUBERY_FREEZE_OK__"
    const val ENABLE_OK_MARKER = "__HUBERY_ENABLE_OK__"

    private val PROTECTED_EXACT_PACKAGES = setOf(
        "android",
        "com.hubery.byd.auto",
        "com.android.systemui",
        "com.android.settings",
        "com.android.launcher3",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.shell",
        "com.android.phone",
        "com.android.bluetooth",
        "com.android.webview",
        "com.byd.avc",
        "com.byd.launcher",
        "com.byd.systemui",
        "com.byd.carsetting",
        "com.byd.autoservice",
        "com.byd.accountservice",
        "com.byd.byddevelopmenttools",
        "com.byd.appstartmanagement"
    )

    private val PROTECTED_PACKAGE_PREFIXES = listOf(
        "com.android.providers.",
        "com.byd.bydauto",
        "com.qualcomm.qti.telephony"
    )

    fun isValidPackageName(packageName: String): Boolean {
        return PACKAGE_NAME_REGEX.matches(packageName)
    }

    fun isProtectedPackage(packageName: String): Boolean {
        if (packageName in PROTECTED_EXACT_PACKAGES) return true
        return PROTECTED_PACKAGE_PREFIXES.any { packageName.startsWith(it) }
    }

    fun buildListDisabledCommand(): String = "pm list packages -d"

    fun parseDisabledPackages(output: String?): Set<String> {
        if (output.isNullOrBlank()) return emptySet()
        return output.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("package:") }
            .map { it.removePrefix("package:").trim() }
            .filter { isValidPackageName(it) }
            .toSet()
    }

    fun buildFreezeCommand(packageName: String): String {
        require(isValidPackageName(packageName)) { "非法包名: $packageName" }
        require(!isProtectedPackage(packageName)) { "受保护的核心系统组件禁止冻结: $packageName" }
        return "pm disable-user --user 0 $packageName && echo $FREEZE_OK_MARKER"
    }

    fun buildRestoreCommand(packageName: String): String {
        require(isValidPackageName(packageName)) { "非法包名: $packageName" }
        return "pm enable $packageName && echo $ENABLE_OK_MARKER"
    }

    fun buildInstallExistingAndEnableCommand(packageName: String): String {
        require(isValidPackageName(packageName)) { "非法包名: $packageName" }
        return "pm install-existing $packageName; pm enable $packageName && echo $ENABLE_OK_MARKER"
    }

    fun isFreezeConfirmed(output: String?): Boolean {
        return output.orEmpty().lineSequence().any { it.trim() == FREEZE_OK_MARKER }
    }

    fun isEnableConfirmed(output: String?): Boolean {
        return output.orEmpty().lineSequence().any { it.trim() == ENABLE_OK_MARKER }
    }

    fun buildRebootCommand(): String = "reboot"

    fun buildRebootBootloaderCommand(): String = "reboot bootloader"
}

sealed interface AppFreezeActionResult {
    data class Success(val message: String) : AppFreezeActionResult
    data class Failed(val message: String) : AppFreezeActionResult
}

object AppFreezeManager {
    private const val TAG = "AppFreezeManager"
    private const val ADB_CMD_TIMEOUT_MS = 8_000

    suspend fun listDisabledPackages(context: Context): Result<Set<String>> =
        withContext(Dispatchers.IO) {
            try {
                val adbCmd = LocalAdbClient.getInstance(context.applicationContext)
                if (!adbCmd.generateConnection()) {
                    return@withContext Result.failure(IllegalStateException("本地 ADB 未连接"))
                }
                val output = adbCmd._execAdbCmd(
                    AppFreezeShell.buildListDisabledCommand(),
                    ADB_CMD_TIMEOUT_MS
                )
                Result.success(AppFreezeShell.parseDisabledPackages(output))
            } catch (e: Exception) {
                FileLogger.e(TAG, "Failed to list disabled packages", e)
                Result.failure(e)
            }
        }

    suspend fun freezePackage(context: Context, packageName: String): AppFreezeActionResult =
        withContext(Dispatchers.IO) {
            try {
                val cmd = AppFreezeShell.buildFreezeCommand(packageName)
                val adbCmd = LocalAdbClient.getInstance(context.applicationContext)
                if (!adbCmd.generateConnection()) {
                    return@withContext AppFreezeActionResult.Failed("本地 ADB 未连接，无法冻结应用")
                }
                val output = adbCmd._execAdbCmd(cmd, ADB_CMD_TIMEOUT_MS)
                FileLogger.i(TAG, "Freeze $packageName -> ${output?.trim().orEmpty()}")
                if (AppFreezeShell.isFreezeConfirmed(output)) {
                    AppFreezeActionResult.Success("已冻结 $packageName")
                } else {
                    val detail = output?.trim().orEmpty().ifEmpty { "无返回结果" }
                    AppFreezeActionResult.Failed("冻结失败：$detail")
                }
            } catch (e: Exception) {
                FileLogger.e(TAG, "Freeze failed for $packageName", e)
                AppFreezeActionResult.Failed(e.message ?: "冻结失败")
            }
        }

    suspend fun restorePackage(context: Context, packageName: String): AppFreezeActionResult =
        withContext(Dispatchers.IO) {
            try {
                val restoreCmd = AppFreezeShell.buildRestoreCommand(packageName)
                val adbCmd = LocalAdbClient.getInstance(context.applicationContext)
                if (!adbCmd.generateConnection()) {
                    return@withContext AppFreezeActionResult.Failed("本地 ADB 未连接，无法恢复应用")
                }
                var output = adbCmd._execAdbCmd(restoreCmd, ADB_CMD_TIMEOUT_MS)
                if (!AppFreezeShell.isEnableConfirmed(output)) {
                    output = adbCmd._execAdbCmd(
                        AppFreezeShell.buildInstallExistingAndEnableCommand(packageName),
                        ADB_CMD_TIMEOUT_MS
                    )
                }
                FileLogger.i(TAG, "Restore $packageName -> ${output?.trim().orEmpty()}")
                if (AppFreezeShell.isEnableConfirmed(output)) {
                    AppFreezeActionResult.Success("已恢复 $packageName")
                } else {
                    val detail = output?.trim().orEmpty().ifEmpty { "无返回结果" }
                    AppFreezeActionResult.Failed("恢复失败：$detail")
                }
            } catch (e: Exception) {
                FileLogger.e(TAG, "Restore failed for $packageName", e)
                AppFreezeActionResult.Failed(e.message ?: "恢复失败")
            }
        }

    suspend fun rebootDevice(
        context: Context,
        toBootloader: Boolean
    ): AppFreezeActionResult = withContext(Dispatchers.IO) {
        try {
            val adbCmd = LocalAdbClient.getInstance(context.applicationContext)
            if (!adbCmd.generateConnection()) {
                return@withContext AppFreezeActionResult.Failed("本地 ADB 未连接，无法执行重启")
            }
            val cmd = if (toBootloader) {
                AppFreezeShell.buildRebootBootloaderCommand()
            } else {
                AppFreezeShell.buildRebootCommand()
            }
            FileLogger.i(TAG, "Executing power command via local ADB: $cmd")
            adbCmd._execAdbCmd(cmd, 3_000)
            AppFreezeActionResult.Success(
                if (toBootloader) "正在重启进入 Bootloader..." else "正在重启车机..."
            )
        } catch (e: Exception) {
            FileLogger.e(TAG, "Reboot command failed", e)
            AppFreezeActionResult.Failed(e.message ?: "重启指令发送失败")
        }
    }
}
