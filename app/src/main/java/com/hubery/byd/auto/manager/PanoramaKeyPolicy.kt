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
    private const val AC_ALIAS_BURST_DEDUP_MS = 60L

    data class AcVolumeBurstState(
        val lastTriggerAt: Long = 0L,
        val lastTriggerStream: Int = -1,
        val lastTriggerIncreased: Boolean = false
    )

    data class AcVolumeDecision(
        val shouldTriggerAc: Boolean,
        val volumeIncreased: Boolean,
        val restoreTargetVolume: Int?,
        val nextBurstState: AcVolumeBurstState
    )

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

    fun evaluateAcVolumeChange(
        streamType: Int,
        newVolume: Int,
        previousVolume: Int?,
        baselineVolume: Int?,
        now: Long,
        burstState: AcVolumeBurstState
    ): AcVolumeDecision {
        val lockedBaseline = baselineVolume ?: previousVolume ?: return AcVolumeDecision(
            shouldTriggerAc = false,
            volumeIncreased = false,
            restoreTargetVolume = null,
            nextBurstState = burstState
        )
        if (newVolume == lockedBaseline) {
            return AcVolumeDecision(
                shouldTriggerAc = false,
                volumeIncreased = false,
                restoreTargetVolume = null,
                nextBurstState = burstState
            )
        }
        val volumeIncreased = if (previousVolume != null && newVolume != previousVolume) {
            newVolume > previousVolume
        } else {
            newVolume > lockedBaseline
        }
        val isAliasedSiblingEcho = burstState.lastTriggerAt > 0L &&
            streamType != burstState.lastTriggerStream &&
            volumeIncreased == burstState.lastTriggerIncreased &&
            now >= burstState.lastTriggerAt &&
            now - burstState.lastTriggerAt < AC_ALIAS_BURST_DEDUP_MS
        if (isAliasedSiblingEcho) {
            return AcVolumeDecision(
                shouldTriggerAc = false,
                volumeIncreased = volumeIncreased,
                restoreTargetVolume = lockedBaseline,
                nextBurstState = burstState
            )
        }
        return AcVolumeDecision(
            shouldTriggerAc = true,
            volumeIncreased = volumeIncreased,
            restoreTargetVolume = lockedBaseline,
            nextBurstState = AcVolumeBurstState(
                lastTriggerAt = now,
                lastTriggerStream = streamType,
                lastTriggerIncreased = volumeIncreased
            )
        )
    }
}
