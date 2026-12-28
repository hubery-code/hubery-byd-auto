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

    // 与私有 bydservice SDK 源码中的权限常量保持一致，避免臆造系统不认识的权限。
    private val BYD_PERMISSIONS = listOf(
        "android.permission.BYDAUTO_AC_COMMON",
        "android.permission.BYDAUTO_AC_GET",
        "android.permission.BYDAUTO_AC_SET",
        "android.permission.BYDAUTO_ADAS_GET",
        "android.permission.BYDAUTO_ADAS_SET",
        "android.permission.BYDAUTO_AUDIO_GET",
        "android.permission.BYDAUTO_AUDIO_SET",
        "android.permission.BYDAUTO_AUX_GET",
        "android.permission.BYDAUTO_AUX_SET",
        "android.permission.BYDAUTO_BIGDATA_GET",
        "android.permission.BYDAUTO_BODYWORK_COMMON",
        "android.permission.BYDAUTO_BODYWORK_GET",
        "android.permission.BYDAUTO_BODYWORK_SET",
        "android.permission.BYDAUTO_CHARGING_GET",
        "android.permission.BYDAUTO_CHARGING_SET",
        "android.permission.BYDAUTO_COLLISION_GET",
        "android.permission.BYDAUTO_COLLISION_SET",
        "android.permission.BYDAUTO_CPUTEMPRATURE_SET",
        "android.permission.BYDAUTO_DOOR_LOCK_COMMON",
        "android.permission.BYDAUTO_DOOR_LOCK_GET",
        "android.permission.BYDAUTO_DOOR_LOCK_SET",
        "android.permission.BYDAUTO_DTC_GET",
        "android.permission.BYDAUTO_DTC_SET",
        "android.permission.BYDAUTO_ENERGY_GET",
        "android.permission.BYDAUTO_ENERGY_SET",
        "android.permission.BYDAUTO_ENGINE_GET",
        "android.permission.BYDAUTO_ENGINE_SET",
        "android.permission.BYDAUTO_FUNCNOTICE_GET",
        "android.permission.BYDAUTO_FUNCNOTICE_SET",
        "android.permission.BYDAUTO_GB_GET",
        "android.permission.BYDAUTO_GEARBOX_GET",
        "android.permission.BYDAUTO_INSTRUMENT_COMMON",
        "android.permission.BYDAUTO_INSTRUMENT_GET",
        "android.permission.BYDAUTO_INSTRUMENT_SET",
        "android.permission.BYDAUTO_LOCATION_GET",
        "android.permission.BYDAUTO_LOCATION_SET",
        "android.permission.BYDAUTO_MOTOR_GET",
        "android.permission.BYDAUTO_MOTOR_SET",
        "android.permission.BYDAUTO_MQTT_GET",
        "android.permission.BYDAUTO_MQTT_SET",
        "android.permission.BYDAUTO_OTA_GET",
        "android.permission.BYDAUTO_OTA_SET",
        "android.permission.BYDAUTO_PM2P5_GET",
        "android.permission.BYDAUTO_PM2P5_SET",
        "android.permission.BYDAUTO_POWER_GET",
        "android.permission.BYDAUTO_POWER_SET",
        "android.permission.BYDAUTO_QCFS_GET",
        "android.permission.BYDAUTO_QCFS_SET",
        "android.permission.BYDAUTO_RADAR_GET",
        "android.permission.BYDAUTO_RADAR_SET",
        "android.permission.BYDAUTO_RADIO_GET",
        "android.permission.BYDAUTO_RADIO_SET",
        "android.permission.BYDAUTO_REAR_VIEW_MIRROR_GET",
        "android.permission.BYDAUTO_REAR_VIEW_MIRROR_SET",
        "android.permission.BYDAUTO_RESCUE_GET",
        "android.permission.BYDAUTO_RESCUE_SET",
        "android.permission.BYDAUTO_RSE_GET",
        "android.permission.BYDAUTO_RSE_SET",
        "android.permission.BYDAUTO_SAFETY_BELT_GET",
        "android.permission.BYDAUTO_SAFETY_BELT_SET",
        "android.permission.BYDAUTO_SECURITY_GET",
        "android.permission.BYDAUTO_SENSOR_GET",
        "android.permission.BYDAUTO_SENSOR_SET",
        "android.permission.BYDAUTO_SETTING_COMMON",
        "android.permission.BYDAUTO_SETTING_GET",
        "android.permission.BYDAUTO_SETTING_SET",
        "android.permission.BYDAUTO_SIGNAL_SET",
        "android.permission.BYDAUTO_SPECIAL_GET",
        "android.permission.BYDAUTO_SPEED_GET",
        "android.permission.BYDAUTO_SPEED_SET",
        "android.permission.BYDAUTO_STATISTIC_GET",
        "android.permission.BYDAUTO_STATISTIC_SET",
        "android.permission.BYDAUTO_TEST_GET",
        "android.permission.BYDAUTO_TEST_SET",
        "android.permission.BYDAUTO_TIME_GET",
        "android.permission.BYDAUTO_TIME_SET",
        "android.permission.BYDAUTO_TYRE_GET",
        "android.permission.BYDAUTO_TYRE_SET",
        "android.permission.BYDAUTO_VEHICLE_DATA_GET",
        "android.permission.BYDAUTO_VEHICLE_DATA_SET",
        "android.permission.BYDAUTO_VERSION_GET",
        "android.permission.BYDAUTO_VERSION_SET",
        "android.permission.BYDAUTO_WIPER_GET",
        "android.permission.BYDAUTO_WIPER_SET",
        "android.permission.BYDAUTO_YUN_GET"
    )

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

    fun buildBydPermissionGrantEntries(packageName: String): List<Pair<String, String>> {
        val validPkg = requireValidPackageName(packageName)
        return BYD_PERMISSIONS.map { permission ->
            permission to "pm grant $validPkg $permission"
        }
    }

    fun buildBydPermissionGrants(packageName: String): List<String> {
        return buildBydPermissionGrantEntries(packageName).map { it.second }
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
