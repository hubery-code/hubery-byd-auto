package com.hubery.byd.auto.util

/**
 * 车机底层只读系统属性快照（仅采集非敏感固件/分区/解锁状态，绝不采集 VIN/序列号/IMEI/MAC）。
 */
data class VehicleSystemSnapshot(
    val dilinkVersion: String,
    val mcuVersion: String,
    val hardwareInfo: String,
    val socBoard: String,
    val boardPlatform: String,
    val bootloaderLocked: String,
    val vbmetaDeviceState: String,
    val verifiedBootState: String,
    val activeSlot: String,
    val adbTcpPort: String,
    val cryptoState: String
) {
    fun bootloaderStatusLabel(): String = when (bootloaderLocked.trim()) {
        "0" -> "已解锁"
        "1" -> "已锁定"
        else -> "未知"
    }

    fun activeSlotLabel(): String {
        val trimmed = activeSlot.trim()
        return trimmed.ifEmpty { "单分区/未知" }
    }

    fun displayOrFallback(value: String, fallback: String = "未知"): String {
        val trimmed = value.trim()
        return trimmed.ifEmpty { fallback }
    }

    fun toDiagnosticLines(): List<String> = listOf(
        "vehicle.dilinkVersion=${dilinkVersion.trim()}",
        "vehicle.mcuVersion=${mcuVersion.trim()}",
        "vehicle.hardwareInfo=${hardwareInfo.trim()}",
        "vehicle.socBoard=${socBoard.trim()}",
        "vehicle.boardPlatform=${boardPlatform.trim()}",
        "vehicle.bootloaderLocked=${bootloaderLocked.trim()}",
        "vehicle.vbmetaDeviceState=${vbmetaDeviceState.trim()}",
        "vehicle.verifiedBootState=${verifiedBootState.trim()}",
        "vehicle.activeSlot=${activeSlot.trim()}",
        "vehicle.adbTcpPort=${adbTcpPort.trim()}",
        "vehicle.cryptoState=${cryptoState.trim()}"
    )
}

object VehicleSystemInfo {
    fun capture(): VehicleSystemSnapshot {
        val dilinkVersion = firstNonEmpty(
            getProperty("persist.sys.version"),
            getProperty("persist.sys.gbClientVersion")
        )
        val mcuVersion = firstNonEmpty(
            getProperty("mcu_version"),
            getProperty("persist.sys.mcu_version")
        )
        val adbPort = firstNonEmpty(
            getProperty("service.adb.tcp.port"),
            getProperty("persist.adb.tcp.port")
        )
        return VehicleSystemSnapshot(
            dilinkVersion = dilinkVersion,
            mcuVersion = mcuVersion,
            hardwareInfo = getProperty("ro.hardware.info"),
            socBoard = getProperty("ro.product.board"),
            boardPlatform = getProperty("ro.board.platform"),
            bootloaderLocked = getProperty("ro.boot.flash.locked"),
            vbmetaDeviceState = getProperty("ro.boot.vbmeta.device_state"),
            verifiedBootState = getProperty("ro.boot.verifiedbootstate"),
            activeSlot = getProperty("ro.boot.slot_suffix"),
            adbTcpPort = adbPort,
            cryptoState = getProperty("ro.crypto.state")
        )
    }

    private fun firstNonEmpty(vararg values: String): String {
        return values.firstOrNull { it.isNotBlank() } ?: ""
    }

    private fun getProperty(key: String): String {
        return try {
            val clazz = Class.forName("android.os.SystemProperties")
            val method = clazz.getMethod("get", String::class.java, String::class.java)
            (method.invoke(null, key, "") as? String)?.trim().orEmpty()
        } catch (_: Throwable) {
            ""
        }
    }
}
