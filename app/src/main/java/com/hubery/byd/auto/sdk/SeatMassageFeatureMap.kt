package com.hubery.byd.auto.sdk

/**
 * DiLink 原厂座椅按摩功能点映射。
 * 读取与写入使用不同 feature id，部分固件只支持这一套接口。
 */
object SeatMassageFeatureMap {
    fun levelRead(seatArea: Int): String? = when (seatArea) {
        BYDAutoSettingDevice.SEAT_DRIVER -> "SET_FRONT_LEFT_SEAT_MASSAGE_LEVEL"
        BYDAutoSettingDevice.SEAT_PASSENGER -> "SET_FRONT_RIGHT_SEAT_MASSAGE_LEVEL"
        BYDAutoSettingDevice.SEAT_REAR_LEFT -> "SET_REAR_LEFT_SEAT_MASSAGE_LEVEL"
        BYDAutoSettingDevice.SEAT_REAR_RIGHT -> "SET_REAR_RIGHT_SEAT_MASSAGE_LEVEL"
        else -> null
    }

    fun levelWrite(seatArea: Int): String? = when (seatArea) {
        BYDAutoSettingDevice.SEAT_DRIVER -> "SET_MAIN_DRIVING_SEAT_MASSAGE_WORK_INTENSUTY_SET"
        BYDAutoSettingDevice.SEAT_PASSENGER -> "SET_CO_DRIVING_SEAT_MASSAGE_WORK_INTENSUTY_SET"
        BYDAutoSettingDevice.SEAT_REAR_LEFT -> "SET_WORKING_INTENSITY_OF_LEFT_REAR_SEAT_MASSAGE_SET"
        BYDAutoSettingDevice.SEAT_REAR_RIGHT -> "SET_WORKING_INTENSITY_OF_RIGHT_REAR_SEAT_MASSAGE_SET"
        else -> null
    }

    fun modeRead(seatArea: Int): String? = when (seatArea) {
        BYDAutoSettingDevice.SEAT_DRIVER -> "SET_FRONT_LEFT_SEAT_MASSAGE_MODE"
        BYDAutoSettingDevice.SEAT_PASSENGER -> "SET_FRONT_RIGHT_SEAT_MASSAGE_MODE"
        BYDAutoSettingDevice.SEAT_REAR_LEFT -> "SET_REAR_LEFT_SEAT_MASSAGE_MODE"
        BYDAutoSettingDevice.SEAT_REAR_RIGHT -> "SET_REAR_RIGHT_SEAT_MASSAGE_MODE"
        else -> null
    }

    fun modeWrite(seatArea: Int): String? = when (seatArea) {
        BYDAutoSettingDevice.SEAT_DRIVER -> "SET_MAIN_DRIVER_SEAT_MASSAGE_WORKING_MODE_SET"
        BYDAutoSettingDevice.SEAT_PASSENGER -> "SET_CO_DRIVER_SEAT_MASSAGE_WORKING_MODE_SET"
        BYDAutoSettingDevice.SEAT_REAR_LEFT -> "SET_LEFT_REAR_SEAT_MASSAGE_WORKING_MODE_SET"
        BYDAutoSettingDevice.SEAT_REAR_RIGHT -> "SET_RIGHT_REAR_SEAT_MASSAGE_WORKING_MODE_SET"
        else -> null
    }
}
