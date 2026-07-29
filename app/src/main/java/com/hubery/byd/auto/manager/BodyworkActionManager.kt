package com.hubery.byd.auto.manager

import com.hubery.byd.auto.sdk.BYDAutoBodyworkDevice
import com.hubery.byd.auto.util.FileLogger

/**
 * Shared dispatcher for bodywork actions triggered by steering-wheel mappings
 * or by direct commands from an external Bluetooth device.
 */
object BodyworkActionManager {
    private const val TAG = "BodyworkActionManager"

    const val CMD_ALL_WINDOWS_OPEN = 70
    const val CMD_ALL_WINDOWS_CLOSE = 71
    const val CMD_ALL_WINDOWS_VENTILATE = 72
    const val CMD_ALL_WINDOWS_HALF_OPEN = 73
    const val CMD_ALL_WINDOWS_STOP = 74

    const val CMD_DRIVER_WINDOW_OPEN = 75
    const val CMD_DRIVER_WINDOW_CLOSE = 76
    const val CMD_PASSENGER_WINDOW_OPEN = 77
    const val CMD_PASSENGER_WINDOW_CLOSE = 78
    const val CMD_REAR_LEFT_WINDOW_OPEN = 79
    const val CMD_REAR_LEFT_WINDOW_CLOSE = 80
    const val CMD_REAR_RIGHT_WINDOW_OPEN = 81
    const val CMD_REAR_RIGHT_WINDOW_CLOSE = 82

    const val CMD_MOON_ROOF_OPEN = 83
    const val CMD_MOON_ROOF_CLOSE = 84
    const val CMD_MOON_ROOF_HALF_OPEN = 85
    const val CMD_MOON_ROOF_VENTILATE = 86
    const val CMD_MOON_ROOF_STOP = 87

    const val CMD_SUNSHADE_OPEN = 88
    const val CMD_SUNSHADE_CLOSE = 89
    const val CMD_SUNSHADE_HALF_OPEN = 90
    const val CMD_SUNSHADE_STOP = 91

    /**
     * @return true when [commandId] belongs to this dispatcher, even if the
     * vehicle does not support the requested hardware.
     */
    fun execute(commandId: Int, device: BYDAutoBodyworkDevice?): Boolean {
        if (commandId !in CMD_ALL_WINDOWS_OPEN..CMD_SUNSHADE_STOP) {
            return false
        }

        if (device == null || !device.isAvailable) {
            FileLogger.w(TAG, "Bodywork device unavailable for command $commandId")
            return true
        }

        val result = when (commandId) {
            CMD_ALL_WINDOWS_OPEN -> device.setAllWindows(BYDAutoBodyworkDevice.WINDOW_OPEN_FULL)
            CMD_ALL_WINDOWS_CLOSE -> device.setAllWindows(BYDAutoBodyworkDevice.WINDOW_CLOSE)
            CMD_ALL_WINDOWS_VENTILATE -> device.setAllWindows(
                BYDAutoBodyworkDevice.WINDOW_VENTILATE
            )
            CMD_ALL_WINDOWS_HALF_OPEN -> device.setAllWindows(
                BYDAutoBodyworkDevice.WINDOW_OPEN_HALF
            )
            CMD_ALL_WINDOWS_STOP -> device.setAllWindows(BYDAutoBodyworkDevice.WINDOW_STOP)

            CMD_DRIVER_WINDOW_OPEN -> device.setWindowState(
                BYDAutoBodyworkDevice.WINDOW_DRIVER,
                BYDAutoBodyworkDevice.WINDOW_OPEN_FULL
            )
            CMD_DRIVER_WINDOW_CLOSE -> device.setWindowState(
                BYDAutoBodyworkDevice.WINDOW_DRIVER,
                BYDAutoBodyworkDevice.WINDOW_CLOSE
            )
            CMD_PASSENGER_WINDOW_OPEN -> device.setWindowState(
                BYDAutoBodyworkDevice.WINDOW_PASSENGER,
                BYDAutoBodyworkDevice.WINDOW_OPEN_FULL
            )
            CMD_PASSENGER_WINDOW_CLOSE -> device.setWindowState(
                BYDAutoBodyworkDevice.WINDOW_PASSENGER,
                BYDAutoBodyworkDevice.WINDOW_CLOSE
            )
            CMD_REAR_LEFT_WINDOW_OPEN -> device.setWindowState(
                BYDAutoBodyworkDevice.WINDOW_REAR_LEFT,
                BYDAutoBodyworkDevice.WINDOW_OPEN_FULL
            )
            CMD_REAR_LEFT_WINDOW_CLOSE -> device.setWindowState(
                BYDAutoBodyworkDevice.WINDOW_REAR_LEFT,
                BYDAutoBodyworkDevice.WINDOW_CLOSE
            )
            CMD_REAR_RIGHT_WINDOW_OPEN -> device.setWindowState(
                BYDAutoBodyworkDevice.WINDOW_REAR_RIGHT,
                BYDAutoBodyworkDevice.WINDOW_OPEN_FULL
            )
            CMD_REAR_RIGHT_WINDOW_CLOSE -> device.setWindowState(
                BYDAutoBodyworkDevice.WINDOW_REAR_RIGHT,
                BYDAutoBodyworkDevice.WINDOW_CLOSE
            )

            CMD_MOON_ROOF_OPEN -> device.controlMoonRoof(BYDAutoBodyworkDevice.MOON_ROOF_OPEN)
            CMD_MOON_ROOF_CLOSE -> device.controlMoonRoof(BYDAutoBodyworkDevice.MOON_ROOF_CLOSE)
            CMD_MOON_ROOF_HALF_OPEN -> device.controlMoonRoof(
                BYDAutoBodyworkDevice.MOON_ROOF_OPEN_HALF
            )
            CMD_MOON_ROOF_VENTILATE -> device.controlMoonRoof(
                BYDAutoBodyworkDevice.MOON_ROOF_VENTILATE
            )
            CMD_MOON_ROOF_STOP -> device.controlMoonRoof(BYDAutoBodyworkDevice.MOON_ROOF_STOP)

            CMD_SUNSHADE_OPEN -> device.setSunshadeState(BYDAutoBodyworkDevice.SUNSHADE_OPEN)
            CMD_SUNSHADE_CLOSE -> device.setSunshadeState(BYDAutoBodyworkDevice.SUNSHADE_CLOSE)
            CMD_SUNSHADE_HALF_OPEN -> device.setSunshadeState(
                BYDAutoBodyworkDevice.SUNSHADE_OPEN_HALF
            )
            CMD_SUNSHADE_STOP -> device.setSunshadeState(BYDAutoBodyworkDevice.SUNSHADE_STOP)
            else -> return false
        }

        if (result >= 0) {
            FileLogger.i(TAG, "Bodywork command $commandId completed: result=$result")
        } else {
            FileLogger.w(TAG, "Bodywork command $commandId failed: result=$result")
        }
        return true
    }

    private fun BYDAutoBodyworkDevice.setAllWindows(state: Int): Int {
        return setAllWindowState(state, state, state, state)
    }
}
