package com.hubery.byd.auto.manager

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import com.hubery.byd.auto.util.FileLogger
import kotlin.math.roundToInt

/**
 * Dispatches system media key events and adjusts STREAM_MUSIC volume safely.
 */
object CarMediaController {
    private const val TAG = "CarMediaController"

    internal fun computeTargetVolume(
        current: Int,
        min: Int,
        max: Int,
        isIncrease: Boolean,
        step: Int?
    ): Int {
        if (max <= min) return min
        val delta = if (step != null) {
            step.coerceIn(1, 10)
        } else {
            maxOf(1, ((max - min) * 0.10f).roundToInt())
        }
        val target = if (isIncrease) current + delta else current - delta
        return target.coerceIn(min, max)
    }

    internal fun computePercentVolume(
        min: Int,
        max: Int,
        percent: Int
    ): Int {
        if (max <= min) return min
        val clamped = percent.coerceIn(0, 100)
        val raw = min + ((max - min) * (clamped / 100f)).roundToInt()
        return raw.coerceIn(min, max)
    }

    fun dispatchMediaKey(context: Context, keyCode: Int): Boolean {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: run {
            FileLogger.w(TAG, "AudioManager unavailable for keyCode=$keyCode")
            return false
        }
        return try {
            val now = SystemClock.uptimeMillis()
            val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0)
            val up = KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0)
            audioManager.dispatchMediaKeyEvent(down)
            audioManager.dispatchMediaKeyEvent(up)
            FileLogger.i(TAG, "Dispatched media key keyCode=$keyCode")
            true
        } catch (error: Exception) {
            FileLogger.e(TAG, "Failed to dispatch media key keyCode=$keyCode", error)
            false
        }
    }

    fun adjustMediaVolume(
        context: Context,
        isIncrease: Boolean,
        step: Int? = null
    ): Pair<Boolean, String> {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return false to "未获取到系统音频服务"
        return try {
            val stream = AudioManager.STREAM_MUSIC
            val min = getStreamMinVolumeCompat(audioManager, stream)
            val max = audioManager.getStreamMaxVolume(stream)
            val current = audioManager.getStreamVolume(stream)
            val target = computeTargetVolume(current, min, max, isIncrease, step)
            audioManager.setStreamVolume(stream, target, 0)
            val pct = if (max > min) (((target - min) * 100f) / (max - min)).roundToInt() else 0
            val verb = if (isIncrease) "调大" else "调小"
            FileLogger.i(TAG, "adjustMediaVolume $verb from=$current to=$target (min=$min max=$max)")
            true to "已${verb}媒体音量至${pct}%"
        } catch (error: Exception) {
            FileLogger.e(TAG, "adjustMediaVolume failed", error)
            false to "调整媒体音量失败"
        }
    }

    fun setMediaVolumePercent(context: Context, percent: Int): Pair<Boolean, String> {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return false to "未获取到系统音频服务"
        return try {
            val stream = AudioManager.STREAM_MUSIC
            val min = getStreamMinVolumeCompat(audioManager, stream)
            val max = audioManager.getStreamMaxVolume(stream)
            val clamped = percent.coerceIn(0, 100)
            val target = computePercentVolume(min, max, clamped)
            audioManager.setStreamVolume(stream, target, 0)
            FileLogger.i(TAG, "setMediaVolumePercent pct=$clamped target=$target (min=$min max=$max)")
            true to "已将媒体音量设为${clamped}%"
        } catch (error: Exception) {
            FileLogger.e(TAG, "setMediaVolumePercent failed", error)
            false to "设置媒体音量失败"
        }
    }

    fun setMediaMute(context: Context, mute: Boolean): Pair<Boolean, String> {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return false to "未获取到系统音频服务"
        return try {
            val direction = if (mute) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
            audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
            val msg = if (mute) "已将媒体静音" else "已取消媒体静音"
            FileLogger.i(TAG, "setMediaMute mute=$mute")
            true to msg
        } catch (error: Exception) {
            FileLogger.e(TAG, "setMediaMute failed mute=$mute", error)
            false to if (mute) "媒体静音失败" else "取消媒体静音失败"
        }
    }

    private fun getStreamMinVolumeCompat(audioManager: AudioManager, stream: Int): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            audioManager.getStreamMinVolume(stream)
        } else {
            0
        }
    }
}
