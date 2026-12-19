package com.hubery.byd.auto.manager

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import com.hubery.byd.auto.util.FileLogger

/**
 * 360 全景影像显示期间，把方向盘方向键转发给原车全景应用。
 *
 * 原车全景应用（com.byd.avc）在 AutoVideoService 中注册了
 * android.intent.action.AUTO_VIDEO_BUTTON 广播，并读取
 * android.intent.extra.KEY_EVENT。它的内部视角键值为：
 *   3001 前视、3002 后视、3003 左视、3004 右视。
 *
 * 方向盘方向键在 simulate-keys.kl 中对应
 * AUTO_VIDEO_PAN_REAR/FRONT/LEFT/RIGHT，也就是 295/296/297/298。
 * 部分系统版本也会把方向键作为标准 DPAD 上报，这里一并兼容。
 * 外接蓝牙设备可能复用音量键/切歌键，这些事件必须交回
 * BluetoothKeyManager，不能被全景逻辑消费。
 *
 * 只有在全景窗口处于活动状态时才接管方向盘按键；退出全景后完全交回
 * BluetoothKeyManager 的原有按键映射。
 */
object PanoramaKeyManager {
    private const val TAG = "PanoramaKeyManager"
    private const val PANORAMA_PACKAGE = "com.byd.avc"
    private const val ACTION_AUTO_VIDEO_BUTTON = "android.intent.action.AUTO_VIDEO_BUTTON"
    private const val EXTRA_KEY_EVENT = "android.intent.extra.KEY_EVENT"

    // 方向盘上/下键实际走音量键，系统会在无障碍之前消费掉，
    // 只能监听音量变化后把音量恢复并转发全景视角。
    private const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
    private const val EXTRA_VOLUME_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"
    private const val EXTRA_VOLUME_STREAM_VALUE = "android.media.EXTRA_VOLUME_STREAM_VALUE"
    private const val EXTRA_PREV_VOLUME_STREAM_VALUE =
        "android.media.EXTRA_PREV_VOLUME_STREAM_VALUE"

    private const val FOREGROUND_FALLBACK_MS = 500L
    private const val VOLUME_DIALOG_DISMISS_DELAY_MS = 80L
    private const val RESTORE_ECHO_WINDOW_MS = 350L
    private const val STREAM_BLUETOOTH_SCO = 6

    private data class PendingVolumeRestore(
        val targetVolume: Int,
        val expiresAt: Long
    )

    private val volumeStreams = intArrayOf(
        AudioManager.STREAM_VOICE_CALL,
        AudioManager.STREAM_SYSTEM,
        AudioManager.STREAM_RING,
        AudioManager.STREAM_MUSIC,
        AudioManager.STREAM_ALARM,
        AudioManager.STREAM_NOTIFICATION,
        STREAM_BLUETOOTH_SCO,
        AudioManager.STREAM_DTMF,
        AudioManager.STREAM_ACCESSIBILITY
    )

    // 车辆影像的窗口标题就是应用名，作为 root 节点不可用时的兜底。
    private val panoramaWindowTitles = setOf("车辆影像", "Vehicle Image")

    // 已按下、但还没收到抬起的按键。用于全景在按键过程中退出时，
    // 继续吞掉对应的抬起事件，避免抬起事件落到别的应用上。
    private val pressedKeys = mutableSetOf<Pair<Int, Int>>()

    @Volatile
    private var lastPanoramaEventAt = 0L

    @Volatile
    private var panoramaAppLabel: String? = null

    private var volumeReceiver: BroadcastReceiver? = null
    private var volumeReceiverService: AccessibilityService? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lastKnownVolumeByStream = mutableMapOf<Int, Int>()
    private val pendingRestoreByStream = mutableMapOf<Int, PendingVolumeRestore>()
    private var pendingDismissVolumeDialogRunnable: Runnable? = null

    @Volatile
    private var lastVolumeKeyAt = 0L

    @Volatile
    private var lastExternalVolumeKeyAt = 0L

    @Volatile
    private var acPanelVolumeBaseline: Map<Int, Int> = emptyMap()

    private var acVolumeBurstState = PanoramaKeyPolicy.AcVolumeBurstState()

    fun onAcPanelShown(context: Context) {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val snapshot = volumeStreams.map { streamType ->
            runCatching { audioManager.getStreamVolume(streamType) }.getOrNull()?.let { streamType to it }
        }.filterNotNull().toMap()
        acPanelVolumeBaseline = snapshot
        lastKnownVolumeByStream.putAll(snapshot)
        acVolumeBurstState = PanoramaKeyPolicy.AcVolumeBurstState()
        pendingRestoreByStream.clear()
    }

    fun onAcPanelHidden() {
        acPanelVolumeBaseline = emptyMap()
        acVolumeBurstState = PanoramaKeyPolicy.AcVolumeBurstState()
        cancelPendingDismissVolumeDialog()
    }

    /**
     * 由 AccessibilityService 在系统窗口变化时调用。
     */
    fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            return
        }
        if (event.packageName?.toString() == PANORAMA_PACKAGE) {
            lastPanoramaEventAt = SystemClock.elapsedRealtime()
            FileLogger.d(TAG, "360 panorama window is in foreground")
        }
    }

    /**
     * AccessibilityService 重新连接时调用，避免服务重启后错过窗口事件。
     */
    fun onServiceConnected(service: AccessibilityService) {
        pressedKeys.clear()
        registerVolumeReceiver(service)
        if (hasPanoramaWindow(service)) {
            lastPanoramaEventAt = SystemClock.elapsedRealtime()
            FileLogger.d(TAG, "360 panorama window detected on service connect")
        }
    }

    fun onServiceDestroyed() {
        cancelPendingDismissVolumeDialog()
        pendingRestoreByStream.clear()
        unregisterVolumeReceiver()
    }

    private fun registerVolumeReceiver(service: AccessibilityService) {
        if (volumeReceiver != null) {
            return
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (intent.action != ACTION_VOLUME_CHANGED) {
                    return
                }
                val streamType = intent.getIntExtra(EXTRA_VOLUME_STREAM_TYPE, -1)
                val newVolume = intent.getIntExtra(EXTRA_VOLUME_STREAM_VALUE, -1)
                val previousVolumeExtra = intent.getIntExtra(EXTRA_PREV_VOLUME_STREAM_VALUE, -1)
                if (streamType < 0 || newVolume < 0) {
                    return
                }
                val previousVolume = PanoramaKeyPolicy.resolvePreviousVolume(
                    previousExtra = previousVolumeExtra,
                    lastKnown = lastKnownVolumeByStream[streamType],
                    baseline = acPanelVolumeBaseline[streamType]
                )
                FileLogger.d(
                    TAG,
                    "Volume changed stream=$streamType previousExtra=$previousVolumeExtra" +
                        " effectivePrevious=$previousVolume new=$newVolume"
                )
                lastKnownVolumeByStream[streamType] = newVolume
                if (BluetoothKeyManager.isListeningMode) {
                    return
                }
                val now = SystemClock.elapsedRealtime()
                val pendingRestore = pendingRestoreByStream[streamType]
                if (pendingRestore != null) {
                    if (now < pendingRestore.expiresAt && newVolume == pendingRestore.targetVolume) {
                        pendingRestoreByStream.remove(streamType)
                        FileLogger.d(TAG, "Ignored restore echo stream=$streamType volume=$newVolume")
                        return
                    }
                    if (now >= pendingRestore.expiresAt) {
                        pendingRestoreByStream.remove(streamType)
                    }
                }
                if (FloatMinimalAcWindowManager.isShowing || FloatAcWindowManager.isShowing) {
                    val baseline = acPanelVolumeBaseline[streamType]
                        ?: previousVolume?.also {
                            acPanelVolumeBaseline = acPanelVolumeBaseline + (streamType to it)
                        }
                    val decision = PanoramaKeyPolicy.evaluateAcVolumeChange(
                        streamType = streamType,
                        newVolume = newVolume,
                        previousVolume = previousVolume,
                        baselineVolume = baseline,
                        now = now,
                        burstState = acVolumeBurstState
                    )
                    acVolumeBurstState = decision.nextBurstState
                    FileLogger.d(
                        TAG,
                        "AC volume bridge stream=$streamType prev=$previousVolume baseline=$baseline" +
                            " new=$newVolume trigger=${decision.shouldTriggerAc}" +
                            " inc=${decision.volumeIncreased} restore=${decision.restoreTargetVolume}"
                    )
                    if (decision.shouldTriggerAc) {
                        FloatMinimalAcWindowManager.handleVolumeKeyChange(decision.volumeIncreased) ||
                            FloatAcWindowManager.handleVolumeKeyChange(decision.volumeIncreased)
                    }
                    val restoreTarget = decision.restoreTargetVolume
                    if (restoreTarget != null) {
                        val audioManager = service.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                        val currentVolume = audioManager?.let {
                            runCatching { it.getStreamVolume(streamType) }.getOrNull()
                        }
                        if (currentVolume != restoreTarget) {
                            restoreVolume(service, streamType, restoreTarget)
                        } else {
                            lastKnownVolumeByStream[streamType] = restoreTarget
                            dismissVolumeDialog(service)
                        }
                    }
                    return
                }
                if (previousVolume == null || newVolume == previousVolume) {
                    return
                }
                if (streamType == AudioManager.STREAM_MUSIC && isPanoramaVisible(service)) {
                    if (PanoramaKeyPolicy.shouldIgnoreVolumeBridge(now, lastExternalVolumeKeyAt) ||
                        now - lastVolumeKeyAt < 120L
                    ) {
                        return
                    }
                    lastVolumeKeyAt = now
                    val uiKey = PanoramaKeyPolicy.uiKeyForVolumeChange(newVolume > previousVolume)
                    sendPanoramaKey(service, streamType, uiKey)
                    restoreVolume(service, streamType, previousVolume)
                    return
                }
            }
        }
        try {
            androidx.core.content.ContextCompat.registerReceiver(
                service,
                receiver,
                IntentFilter(ACTION_VOLUME_CHANGED),
                androidx.core.content.ContextCompat.RECEIVER_EXPORTED
            )
            volumeReceiver = receiver
            volumeReceiverService = service
            FileLogger.i(TAG, "Volume key bridge registered")
        } catch (error: Exception) {
            FileLogger.e(TAG, "Failed to register volume key bridge", error)
        }
    }

    private fun unregisterVolumeReceiver() {
        val receiver = volumeReceiver ?: return
        try {
            volumeReceiverService?.unregisterReceiver(receiver)
        } catch (error: Exception) {
            FileLogger.w(TAG, "Failed to unregister volume key bridge: ${error.message}")
        }
        volumeReceiver = null
        volumeReceiverService = null
    }

    private fun restoreVolume(
        service: AccessibilityService,
        streamType: Int,
        targetVolume: Int
    ) {
        try {
            val audioManager = service.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            pendingRestoreByStream[streamType] = PendingVolumeRestore(
                targetVolume = targetVolume,
                expiresAt = SystemClock.elapsedRealtime() + RESTORE_ECHO_WINDOW_MS
            )
            lastKnownVolumeByStream[streamType] = targetVolume
            if (acPanelVolumeBaseline.isNotEmpty()) {
                acPanelVolumeBaseline = acPanelVolumeBaseline + (streamType to targetVolume)
            }
            audioManager.setStreamVolume(streamType, targetVolume, 0)
            dismissVolumeDialog(service)
            FileLogger.d(TAG, "Restored stream=$streamType volume=$targetVolume")
        } catch (error: Exception) {
            FileLogger.e(TAG, "Failed to restore volume stream=$streamType", error)
        }
    }

    private fun cancelPendingDismissVolumeDialog() {
        pendingDismissVolumeDialogRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingDismissVolumeDialogRunnable = null
    }

    private fun dismissVolumeDialog(service: AccessibilityService) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return
        }
        cancelPendingDismissVolumeDialog()
        val intent = Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)
        runCatching { service.sendBroadcast(intent) }
        val runnable = Runnable {
            pendingDismissVolumeDialogRunnable = null
            try {
                service.sendBroadcast(intent)
                FileLogger.d(TAG, "Dismissed system volume dialog")
            } catch (error: Exception) {
                FileLogger.d(TAG, "Failed to dismiss system volume dialog: ${error.message}")
            }
        }
        pendingDismissVolumeDialogRunnable = runnable
        mainHandler.postDelayed(runnable, VOLUME_DIALOG_DISMISS_DELAY_MS)
    }

    /**
     * @return true 表示该按键已被本管理器消费，不应再交给
     * BluetoothKeyManager 或系统处理。
     */
    fun handleKeyEvent(service: AccessibilityService, event: KeyEvent): Boolean {
        // 正在配置按键映射时不要抢键，否则用户无法录制方向键。
        if (BluetoothKeyManager.isListeningMode) {
            return false
        }

        val deviceName = event.device?.name
        val hasMapping = BluetoothKeyManager.hasMapping(deviceName ?: "Unknown", event.keyCode)
        if (KeyDeviceClassifier.shouldBypassPanorama(deviceName, hasMapping)) {
            if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP ||
                event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN
            ) {
                lastExternalVolumeKeyAt = SystemClock.elapsedRealtime()
            }
            if (PanoramaKeyPolicy.isPanoramaKey(event.keyCode)) {
                FileLogger.d(
                    TAG,
                    "Panorama key bypassed for non-direction device: device=$deviceName" +
                        " key=${event.keyCode} mapped=$hasMapping"
                )
            }
            return false
        }

        val uiKey = PanoramaKeyPolicy.uiKeyFor(deviceName, event.keyCode, hasMapping) ?: return false
        val pressKey = (event.device?.id ?: -1) to event.keyCode
        val panoramaVisible = isPanoramaVisible(service)
        if (!panoramaVisible && pressKey !in pressedKeys) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                FileLogger.d(
                    TAG,
                    "Panorama key ignored because 360 is not visible: key=${event.keyCode}"
                )
            }
            return false
        }

        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                pressedKeys.add(pressKey)
                if (event.repeatCount == 0 && panoramaVisible) {
                    sendPanoramaKey(service, event.keyCode, uiKey)
                }
                return true
            }

            KeyEvent.ACTION_UP -> {
                pressedKeys.remove(pressKey)
                return true
            }
        }
        return true
    }

    private fun isPanoramaVisible(service: AccessibilityService): Boolean {
        val windows = try {
            service.windows
        } catch (error: Exception) {
            FileLogger.w(TAG, "Cannot inspect accessibility windows: ${error.message}")
            null
        }
        if (!windows.isNullOrEmpty()) {
            val label = getPanoramaAppLabel(service)
            val visible = windows.any { it.isPanoramaWindow(label) }
            if (visible) {
                lastPanoramaEventAt = SystemClock.elapsedRealtime()
            }
            // 窗口列表可用时，以列表为准。这样全景退出后立刻恢复原有按键，
            // 不会被最近一次窗口事件误判成仍在全景里。
            return visible
        }
        // 刚连接/极少数窗口列表暂时为空时，用活动窗口和最近一次
        // 窗口事件兜底。
        val activePackage = try {
            service.rootInActiveWindow?.packageName?.toString()
        } catch (error: Exception) {
            null
        }
        if (activePackage == PANORAMA_PACKAGE) {
            lastPanoramaEventAt = SystemClock.elapsedRealtime()
            return true
        }
        return SystemClock.elapsedRealtime() - lastPanoramaEventAt < FOREGROUND_FALLBACK_MS
    }

    private fun hasPanoramaWindow(service: AccessibilityService): Boolean {
        return try {
            val label = getPanoramaAppLabel(service)
            service.windows.any { it.isPanoramaWindow(label) }
        } catch (error: Exception) {
            FileLogger.w(TAG, "Cannot inspect accessibility windows: ${error.message}")
            false
        }
    }

    private fun AccessibilityWindowInfo.isPanoramaWindow(label: String?): Boolean {
        return try {
            if (type != AccessibilityWindowInfo.TYPE_APPLICATION) {
                // 只认 Activity 窗口，避免全景应用常驻的雷达/APA 悬浮窗
                // 在未打开全景时也把方向键吃掉。
                return false
            }
            if (root?.packageName?.toString() == PANORAMA_PACKAGE) {
                return true
            }
            // 车辆影像的 SurfaceView 窗口可能没有可访问的 root 节点，
            // 此时用窗口标题（应用名）识别。
            val windowTitle = title?.toString() ?: return false
            windowTitle == label || windowTitle in panoramaWindowTitles
        } catch (error: Exception) {
            false
        }
    }

    private fun getPanoramaAppLabel(service: AccessibilityService): String? {
        panoramaAppLabel?.let { return it }
        return try {
            val packageManager = service.packageManager
            val label = packageManager.getApplicationLabel(
                packageManager.getApplicationInfo(PANORAMA_PACKAGE, 0)
            ).toString()
            panoramaAppLabel = label
            label
        } catch (error: Exception) {
            FileLogger.w(TAG, "Cannot resolve panorama app label: ${error.message}")
            null
        }
    }

    private fun sendPanoramaKey(
        service: AccessibilityService,
        sourceKeyCode: Int,
        panoramaUiKeyCode: Int
    ) {
        try {
            val intent = Intent(ACTION_AUTO_VIDEO_BUTTON).apply {
                setPackage(PANORAMA_PACKAGE)
                putExtra(EXTRA_KEY_EVENT, panoramaUiKeyCode)
                addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            }
            service.sendBroadcast(intent)
            FileLogger.d(
                TAG,
                "Forwarded panorama key source=$sourceKeyCode target=$panoramaUiKeyCode"
            )
        } catch (error: Exception) {
            FileLogger.e(
                TAG,
                "Failed to forward panorama key source=$sourceKeyCode target=$panoramaUiKeyCode",
                error
            )
        }
    }
}
