package com.hubery.byd.auto.manager

import android.view.KeyEvent

internal object PanoramaKeyPolicy {
    private const val KEYCODE_PAN_REAR = 295
    private const val KEYCODE_PAN_FRONT = 296
    private const val KEYCODE_PAN_LEFT = 297
    private const val KEYCODE_PAN_RIGHT = 298

    private const val UI_KEY_FRONT = 3001
    private const val UI_KEY_REAR = 3002
    private const val UI_KEY_LEFT = 3003
    private const val UI_KEY_RIGHT = 3004

    private const val EXTERNAL_VOLUME_KEY_GUARD_MS = 500L

    private val keyToUiKey = mapOf(
        KEYCODE_PAN_FRONT to UI_KEY_FRONT,
        KEYCODE_PAN_REAR to UI_KEY_REAR,
        KEYCODE_PAN_LEFT to UI_KEY_LEFT,
        KEYCODE_PAN_RIGHT to UI_KEY_RIGHT,
        KeyEvent.KEYCODE_DPAD_UP to UI_KEY_FRONT,
        KeyEvent.KEYCODE_DPAD_DOWN to UI_KEY_REAR,
        KeyEvent.KEYCODE_DPAD_LEFT to UI_KEY_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT to UI_KEY_RIGHT,
        KeyEvent.KEYCODE_VOLUME_UP to UI_KEY_FRONT,
        KeyEvent.KEYCODE_VOLUME_DOWN to UI_KEY_REAR,
        KeyEvent.KEYCODE_MEDIA_PREVIOUS to UI_KEY_LEFT,
        KeyEvent.KEYCODE_MEDIA_NEXT to UI_KEY_RIGHT
    )

    fun uiKeyFor(deviceName: String?, keyCode: Int, hasMapping: Boolean = false): Int? {
        if (KeyDeviceClassifier.shouldBypassPanorama(deviceName, hasMapping)) {
            return null
        }
        return keyToUiKey[keyCode]
    }

    fun isPanoramaKey(keyCode: Int): Boolean = keyCode in keyToUiKey

    fun uiKeyForVolumeChange(volumeIncreased: Boolean): Int {
        return if (volumeIncreased) UI_KEY_FRONT else UI_KEY_REAR
    }

    fun shouldIgnoreVolumeBridge(now: Long, lastExternalVolumeKeyAt: Long): Boolean {
        return lastExternalVolumeKeyAt > 0L &&
            now - lastExternalVolumeKeyAt < EXTERNAL_VOLUME_KEY_GUARD_MS
    }

    fun resolvePreviousVolume(previousExtra: Int, lastKnown: Int?, baseline: Int?): Int? {
        return previousExtra.takeIf { it >= 0 }
            ?: lastKnown?.takeIf { it >= 0 }
            ?: baseline?.takeIf { it >= 0 }
    }
}
