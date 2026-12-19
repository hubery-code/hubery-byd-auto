package com.hubery.byd.auto.manager

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.hubery.byd.auto.util.FileLogger
import org.json.JSONObject

/**
 * Route A controller for 汽水音乐车机版 (com.luna.music.car) using its exported
 * BYD AutoVoice broadcast receiver (same protocol used by XiaoDi).
 */
object SodaMusicVoiceController {
    private const val TAG = "SodaMusicVoice"

    const val PACKAGE_SODA_MUSIC_CAR = "com.luna.music.car"
    const val RECEIVER_CLASS = "com.luna.music.car.adaption.platform.BYDMediaReceiverImpl"

    const val ACTION_COMMON_OPERATION = "com.byd.action.AUTOVOICE_COMMON_OPERATION"
    const val EXTRA_OPERATION_METHOD = "EXTRA_COMMON_OPERATION_METHOD"
    const val EXTRA_OPERATION_PARAM = "EXTRA_COMMON_OPERATION_PARAM"

    const val ACTION_COMMON_CONTROL = "com.byd.action.AUTOVOICE_COMMON_CONTROL"
    const val EXTRA_CONTROL_METHOD = "EXTRA_COMMON_CONTROL_METHOD"
    const val EXTRA_CONTROL_PARAM = "EXTRA_COMMON_CONTROL_PARAM"

    const val METHOD_SEARCH_MUSIC = "searchMusic"
    const val METHOD_PLAY_RECOMMEND = "playRecommend"
    const val METHOD_PLAY_FAVORITE = "playFavorite"
    const val METHOD_PLAY_LATELY = "playLately"
    const val METHOD_PLAY_MY_SONG_LIST = "playMySongList"

    const val METHOD_COLLECT = "collect"
    const val METHOD_UNCOLLECT = "unCollect"
    const val METHOD_SET_PLAY_PATTERN = "setPlayPattern"

    const val PATTERN_SINGLE = "CYCLE"
    const val PATTERN_RANDOM = "RANDOM"
    const val PATTERN_LOOP = "LOOP"

    const val MIN_LAUNCH_WARMUP_MS = 1800L

    private val SUPPORTED_APP_NAMES = setOf(
        "汽水音乐",
        "汽水",
        "汽水音乐车机版",
        "汽水音乐app",
        "sodamusic",
        "com.luna.music.car",
        "com.luna.music"
    )

    internal fun isSupportedMusicAppQuery(rawApp: String?): Boolean {
        val normalized = rawApp?.trim()?.lowercase()?.replace(Regex("\\s+"), "").orEmpty()
        return normalized.isEmpty() || normalized in SUPPORTED_APP_NAMES
    }

    internal fun buildSearchMusicParamJson(
        song: String?,
        artist: String?,
        keyword: String?
    ): String? {
        val cleanSong = song?.trim()?.takeIf { it.isNotEmpty() }
        val cleanArtist = artist?.trim()?.takeIf { it.isNotEmpty() }
        val cleanKeyword = keyword?.trim()?.takeIf { it.isNotEmpty() }

        val json = JSONObject()
        if (cleanSong != null || cleanArtist != null) {
            if (cleanSong != null) json.put("song", cleanSong)
            if (cleanArtist != null) json.put("artist", cleanArtist)
            return json.toString()
        }
        if (cleanKeyword != null) {
            return json.put("keyword", cleanKeyword).toString()
        }
        return null
    }

    internal fun buildPlaylistParamJson(playlistName: String?): String? {
        val clean = playlistName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return JSONObject().put("playList", clean).toString()
    }

    internal fun buildPlayPatternParamJson(pattern: String): String {
        return JSONObject().put("pattern", pattern).toString()
    }

    internal fun formatSearchLabel(
        song: String?,
        artist: String?,
        keyword: String?
    ): String {
        val cleanSong = song?.trim()?.takeIf { it.isNotEmpty() }
        val cleanArtist = artist?.trim()?.takeIf { it.isNotEmpty() }
        val cleanKeyword = keyword?.trim()?.takeIf { it.isNotEmpty() }
        return when {
            cleanArtist != null && cleanSong != null -> "${cleanArtist}的《$cleanSong》"
            cleanSong != null -> "《$cleanSong》"
            cleanArtist != null -> "${cleanArtist}的歌"
            cleanKeyword != null -> cleanKeyword
            else -> "音乐"
        }
    }

    internal fun computeRemainingWarmupMs(
        launchedAtMs: Long,
        nowMs: Long,
        minWarmupMs: Long = MIN_LAUNCH_WARMUP_MS
    ): Long {
        if (launchedAtMs <= 0L) return 0L
        return (minWarmupMs - (nowMs - launchedAtMs)).coerceAtLeast(0L)
    }

    fun isInstalled(context: Context): Boolean {
        return runCatching {
            context.packageManager.getLaunchIntentForPackage(PACKAGE_SODA_MUSIC_CAR) != null
        }.getOrDefault(false)
    }

    fun launchToForeground(context: Context): Boolean {
        val intent = runCatching {
            context.packageManager.getLaunchIntentForPackage(PACKAGE_SODA_MUSIC_CAR)
                ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }.getOrNull() ?: run {
            FileLogger.w(TAG, "Soda music launch intent unavailable")
            return false
        }
        return try {
            context.startActivity(intent)
            FileLogger.i(TAG, "Launched $PACKAGE_SODA_MUSIC_CAR to foreground for warmup")
            true
        } catch (error: Exception) {
            FileLogger.e(TAG, "Failed to launch $PACKAGE_SODA_MUSIC_CAR", error)
            false
        }
    }

    fun sendOperationBroadcast(
        context: Context,
        method: String,
        paramJson: String = "{}"
    ): Boolean {
        return try {
            val intent = Intent(ACTION_COMMON_OPERATION).apply {
                setPackage(PACKAGE_SODA_MUSIC_CAR)
                component = ComponentName(PACKAGE_SODA_MUSIC_CAR, RECEIVER_CLASS)
                addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
                putExtra(EXTRA_OPERATION_METHOD, method)
                putExtra(EXTRA_OPERATION_PARAM, paramJson)
            }
            context.sendBroadcast(intent)
            FileLogger.i(TAG, "Sent operation broadcast method=$method param=$paramJson")
            true
        } catch (error: Exception) {
            FileLogger.e(TAG, "Failed to send operation broadcast method=$method", error)
            false
        }
    }

    fun sendControlBroadcast(
        context: Context,
        method: String,
        paramJson: String = "{}"
    ): Boolean {
        return try {
            val intent = Intent(ACTION_COMMON_CONTROL).apply {
                setPackage(PACKAGE_SODA_MUSIC_CAR)
                component = ComponentName(PACKAGE_SODA_MUSIC_CAR, RECEIVER_CLASS)
                addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
                putExtra(EXTRA_CONTROL_METHOD, method)
                putExtra(EXTRA_CONTROL_PARAM, paramJson)
            }
            context.sendBroadcast(intent)
            FileLogger.i(TAG, "Sent control broadcast method=$method param=$paramJson")
            true
        } catch (error: Exception) {
            FileLogger.e(TAG, "Failed to send control broadcast method=$method", error)
            false
        }
    }

    fun scheduleOperationAfterWarmup(
        context: Context,
        launchedAtMs: Long,
        method: String,
        paramJson: String
    ) {
        val appCtx = context.applicationContext
        val remaining = computeRemainingWarmupMs(launchedAtMs, SystemClock.elapsedRealtime())
        if (remaining <= 0L) {
            sendOperationBroadcast(appCtx, method, paramJson)
        } else {
            FileLogger.i(TAG, "Delaying operation broadcast method=$method by ${remaining}ms for warmup")
            Handler(Looper.getMainLooper()).postDelayed({
                sendOperationBroadcast(appCtx, method, paramJson)
            }, remaining)
        }
    }
}
