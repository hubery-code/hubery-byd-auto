package com.hubery.byd.auto.manager

import android.view.KeyEvent

internal object AcPanelKeyPolicy {
    private const val KEYCODE_PAN_REAR = 295
    private const val KEYCODE_PAN_FRONT = 296
    private const val KEYCODE_PAN_LEFT = 297
    private const val KEYCODE_PAN_RIGHT = 298

    enum class Action {
        TEMP_UP,
        TEMP_DOWN,
        FAN_DOWN,
        FAN_UP
    }

    fun actionFor(keyCode: Int): Action? = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_VOLUME_UP,
        KEYCODE_PAN_FRONT -> Action.TEMP_UP

        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_VOLUME_DOWN,
        KEYCODE_PAN_REAR -> Action.TEMP_DOWN

        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        KEYCODE_PAN_LEFT -> Action.FAN_DOWN

        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_MEDIA_NEXT,
        KEYCODE_PAN_RIGHT -> Action.FAN_UP

        else -> null
    }
}
