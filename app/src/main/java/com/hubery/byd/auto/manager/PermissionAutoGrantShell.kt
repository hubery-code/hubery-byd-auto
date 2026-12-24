package com.hubery.byd.auto.manager

/**
 * 纯逻辑构造免 Root 本地 ADB 静默授权与后台保活白名单命令，便于单测验证。
 */
internal object PermissionAutoGrantShell {
    private val PACKAGE_NAME_REGEX = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")

    private const val PERM_WRITE_SECURE_SETTINGS = "android.permission.WRITE_SECURE_SETTINGS"
    private const val PERM_ACCESS_FINE_LOCATION = "android.permission.ACCESS_FINE_LOCATION"
    private const val PERM_READ_LOGS = "android.permission.READ_LOGS"
    private const val PERM_RECORD_AUDIO = "android.permission.RECORD_AUDIO"
    private const val PERM_READ_EXTERNAL_STORAGE = "android.permission.READ_EXTERNAL_STORAGE"
    private const val PERM_WRITE_EXTERNAL_STORAGE = "android.permission.WRITE_EXTERNAL_STORAGE"
    private const val PERM_BLUETOOTH_SCAN = "android.permission.BLUETOOTH_SCAN"
    private const val PERM_BLUETOOTH_CONNECT = "android.permission.BLUETOOTH_CONNECT"
    private const val PERM_BLUETOOTH_ADVERTISE = "android.permission.BLUETOOTH_ADVERTISE"

    private val ERROR_MARKERS = listOf(
        "error:",
        "exception",
        "not a changeable permission type",
        "failure [",
        "permission denial",
        "unknown operation",
        "operation not allowed"
    )

    fun requireValidPackageName(packageName: String): String {
        require(PACKAGE_NAME_REGEX.matches(packageName)) {
            "Invalid package name: $packageName"
        }
        return packageName
    }

    fun getRuntimePermissions(sdkInt: Int): List<String> {
        val permissions = mutableListOf(
            PERM_WRITE_SECURE_SETTINGS,
            PERM_ACCESS_FINE_LOCATION,
            PERM_READ_LOGS,
            PERM_RECORD_AUDIO
        )
        if (sdkInt < 30) {
            permissions += PERM_READ_EXTERNAL_STORAGE
            permissions += PERM_WRITE_EXTERNAL_STORAGE
        }
        if (sdkInt >= 31) {
            permissions += PERM_BLUETOOTH_SCAN
            permissions += PERM_BLUETOOTH_CONNECT
            permissions += PERM_BLUETOOTH_ADVERTISE
        }
        return permissions
    }

    fun buildRuntimePermissionGrantEntries(
        packageName: String,
        sdkInt: Int
    ): List<Pair<String, String>> {
        val validPkg = requireValidPackageName(packageName)
        return getRuntimePermissions(sdkInt).map { permission ->
            permission to "pm grant $validPkg $permission"
        }
    }

    fun buildRuntimePermissionGrants(packageName: String, sdkInt: Int): List<String> {
        return buildRuntimePermissionGrantEntries(packageName, sdkInt).map { it.second }
    }

    fun buildAppOpsAndWhitelistCommands(packageName: String, sdkInt: Int): List<String> {
        val validPkg = requireValidPackageName(packageName)
        val commands = mutableListOf(
            "appops set $validPkg SYSTEM_ALERT_WINDOW allow",
            "appops set $validPkg REQUEST_INSTALL_PACKAGES allow",
            "appops set $validPkg RUN_IN_BACKGROUND allow",
            "appops set $validPkg RUN_ANY_IN_BACKGROUND allow"
        )
        if (sdkInt >= 30) {
            commands += "appops set $validPkg MANAGE_EXTERNAL_STORAGE allow"
        }
        commands += "dumpsys deviceidle whitelist +$validPkg"
        return commands
    }

    /**
     * ADB shell 命令成功时通常返回空串；只有明确的错误文本才算失败。
     * 注意不能把空输出当失败，否则 settings put / appops set 会被误判。
     */
    fun isCommandOutputFailure(output: String?): Boolean {
        if (output.isNullOrBlank()) return false
        return output.lineSequence().any { line ->
            ERROR_MARKERS.any { marker -> line.contains(marker, ignoreCase = true) }
        }
    }

}
