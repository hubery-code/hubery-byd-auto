package com.hubery.byd.auto.manager

internal object KeyDeviceClassifier {
    const val DIRECTION_DEVICE_NAME = "simulate-keys"

    private val externalDeviceNameMarkers = listOf(
        "consumer control",
        "bluetooth",
        "yupeng_android",
        "wireless"
    )

    fun isDirectionDevice(deviceName: String?): Boolean {
        return deviceName?.trim()?.equals(DIRECTION_DEVICE_NAME, ignoreCase = true) == true
    }

    fun isExternalDevice(deviceName: String?): Boolean {
        val normalizedName = deviceName?.trim()?.lowercase() ?: return false
        if (normalizedName == DIRECTION_DEVICE_NAME) {
            return false
        }
        return externalDeviceNameMarkers.any { normalizedName.contains(it) }
    }

    fun shouldBypassPanorama(deviceName: String?, hasMapping: Boolean): Boolean {
        if (isDirectionDevice(deviceName)) {
            return false
        }
        return isExternalDevice(deviceName) || hasMapping
    }
}
