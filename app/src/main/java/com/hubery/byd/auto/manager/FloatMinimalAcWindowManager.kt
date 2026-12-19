package com.hubery.byd.auto.manager

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import com.hubery.byd.auto.R
import com.hubery.byd.auto.sdk.BYDAutoAcDevice
import com.hubery.byd.auto.service.BYDCoreService
import com.hubery.byd.auto.util.FileLogger
import java.util.concurrent.Executors

@SuppressLint("StaticFieldLeak")
object FloatMinimalAcWindowManager {
    private const val TAG = "FloatMinimalAcWindowManager"
    private const val AUTO_HIDE_MS = 3_000L

    private val handler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "FloatMinimalAcIo").apply { isDaemon = true }
    }

    private var appContext: Context? = null
    private var windowManager: WindowManager? = null
    private var floatView: FrameLayout? = null
    private var tvTemp: TextView? = null
    private var tvFan: TextView? = null
    private var lastTempKeyEventAt = 0L

    @Volatile
    var isShowing = false
        private set

    private val autoHideRunnable = Runnable {
        if (isShowing) {
            FileLogger.i(TAG, "Auto-hiding minimal AC panel after ${AUTO_HIDE_MS}ms inactivity")
            hide()
        }
    }

    fun prewarm(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runCatching { ensureViewInitialized(appCtx) }
                .onFailure { FileLogger.w(TAG, "Prewarm view init failed: ${it.message}") }
        } else {
            handler.post {
                runCatching { ensureViewInitialized(appCtx) }
                    .onFailure { FileLogger.w(TAG, "Prewarm view init failed: ${it.message}") }
            }
        }
    }

    fun show(context: Context) {
        val appCtx = context.applicationContext
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { show(appCtx) }
            return
        }
        FloatAcWindowManager.hide()
        appContext = appCtx
        if (isShowing) {
            updateUi()
            resetAutoHideTimer()
            return
        }

        try {
            val root = ensureViewInitialized(appCtx)
            val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            windowManager = wm
            if (root.parent != null) {
                runCatching { wm.removeViewImmediate(root) }
                    .onFailure { runCatching { wm.removeView(root) } }
            }
            updateUi()
            wm.addView(root, createLayoutParams())
            isShowing = true
            PanoramaKeyManager.onAcPanelShown(appCtx)
            lastTempKeyEventAt = 0L
            resetAutoHideTimer()
            FileLogger.i(TAG, "Minimal AC panel added successfully")
        } catch (error: Exception) {
            FileLogger.e(TAG, "Failed to add minimal AC panel", error)
            isShowing = false
        }
    }

    fun hide() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { hide() }
            return
        }
        handler.removeCallbacks(autoHideRunnable)
        if (!isShowing) return
        isShowing = false
        lastTempKeyEventAt = 0L
        PanoramaKeyManager.onAcPanelHidden()
        try {
            floatView?.let { view ->
                if (view.parent != null) {
                    try {
                        windowManager?.removeViewImmediate(view)
                    } catch (_: Exception) {
                        windowManager?.removeView(view)
                    }
                }
            }
            FileLogger.i(TAG, "Minimal AC panel removed")
        } catch (error: Exception) {
            FileLogger.e(TAG, "Failed to remove minimal AC panel", error)
        }
    }

    fun toggle(context: Context) {
        if (isShowing) hide() else show(context)
    }

    fun handleDirectionalKeyEvent(event: KeyEvent): Boolean {
        if (!canHandleKeys()) return false
        val volumeDelta = AcPanelKeyPolicy.volumeTemperatureDelta(event.keyCode)
        if (volumeDelta != null) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                lastTempKeyEventAt = SystemClock.elapsedRealtime()
                FileLogger.d(
                    TAG,
                    "Directional volume key event keyCode=${event.keyCode} delta=$volumeDelta"
                )
                stepTemperature(delta = volumeDelta)
            }
            resetAutoHideTimer()
            return true
        }

        val action = AcPanelKeyPolicy.actionFor(event.keyCode) ?: return false
        if (event.action == KeyEvent.ACTION_DOWN) {
            if (event.repeatCount == 0) {
                if (AcPanelKeyPolicy.isTemperatureAction(action)) {
                    lastTempKeyEventAt = SystemClock.elapsedRealtime()
                }
                FileLogger.d(
                    TAG,
                    "Directional key event keyCode=${event.keyCode} action=$action"
                )
                when (action) {
                    AcPanelKeyPolicy.Action.TEMP_UP -> stepTemperature(delta = +1)
                    AcPanelKeyPolicy.Action.TEMP_DOWN -> stepTemperature(delta = -1)
                    AcPanelKeyPolicy.Action.FAN_DOWN -> stepFan(delta = -1)
                    AcPanelKeyPolicy.Action.FAN_UP -> stepFan(delta = +1)
                }
            }
            resetAutoHideTimer()
        }
        return true
    }

    fun handleVolumeKeyChange(volumeIncreased: Boolean): Boolean {
        if (!canHandleKeys()) return false
        val now = SystemClock.elapsedRealtime()
        val shouldStepTemperature = AcPanelKeyPolicy.shouldHandleVolumeChange(
            now = now,
            lastTempKeyEventAt = lastTempKeyEventAt
        )
        FileLogger.d(
            TAG,
            "Volume key change volumeIncreased=$volumeIncreased shouldStep=$shouldStepTemperature"
        )
        if (shouldStepTemperature) {
            stepTemperature(delta = if (volumeIncreased) +1 else -1)
        }
        resetAutoHideTimer()
        return true
    }

    private fun canHandleKeys(): Boolean {
        return isShowing && !BluetoothKeyManager.isListeningMode
    }

    private fun stepTemperature(delta: Int) {
        val state = VehicleStateManager.getInstance()
        val nextTemp = AcPanelLogic.stepTemp(state.acDriverTemp, delta, fallback = 24)
        val separate = state.acTempControlMode == BYDAutoAcDevice.AC_TEMPCTRL_SEPARATE_ON
        val targetArea = if (separate) {
            BYDAutoAcDevice.AREA_DRIVER
        } else {
            BYDAutoAcDevice.AREA_MAIN_DEPUTY
        }
        state.acDriverTemp = nextTemp
        if (!separate) {
            state.acPassengerTemp = nextTemp
        }
        updateUi()
        dispatch { ac ->
            ac.setAcTemperature(
                targetArea,
                nextTemp,
                BYDAutoAcDevice.SOURCE_APP,
                BYDAutoAcDevice.TEMP_UNIT_C
            )
        }
    }

    private fun stepFan(delta: Int) {
        val state = VehicleStateManager.getInstance()
        val current = state.acWindLevel.coerceAtLeast(0)
        val next = (current + delta).coerceIn(1, 7)
        state.acWindLevel = next
        updateUi()
        dispatch { ac -> ac.setAcWindLevel(next) }
    }

    private fun dispatch(action: (BYDAutoAcDevice) -> Unit) {
        val ctx = appContext ?: return
        ioExecutor.execute {
            try {
                val ac = BYDCoreService.acDevice ?: BYDAutoAcDevice(ctx)
                action(ac)
            } catch (error: Exception) {
                FileLogger.e(TAG, "Failed to execute minimal AC command", error)
            }
        }
    }

    private fun updateUi() {
        val state = VehicleStateManager.getInstance()
        tvTemp?.text = AcPanelLogic.formatTempMain(state.acDriverTemp)
        tvFan?.text = if (state.acWindLevel > 0) state.acWindLevel.toString() else "--"
    }

    private fun resetAutoHideTimer() {
        handler.removeCallbacks(autoHideRunnable)
        if (isShowing) {
            handler.postDelayed(autoHideRunnable, AUTO_HIDE_MS)
        }
    }

    @SuppressLint("InflateParams")
    private fun ensureViewInitialized(appCtx: Context): FrameLayout {
        floatView?.let { return it }
        val themedContext = ContextThemeWrapper(appCtx, R.style.Theme_Hubery_Car)
        val inflated = LayoutInflater.from(themedContext)
            .inflate(R.layout.layout_float_minimal_ac_window, null) as FrameLayout
        floatView = inflated
        tvTemp = inflated.findViewById(R.id.tv_minimal_ac_temp)
        tvFan = inflated.findViewById(R.id.tv_minimal_ac_fan)
        return inflated
    }

    private fun createLayoutParams(): WindowManager.LayoutParams {
        return WindowManager.LayoutParams().apply {
            type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            format = PixelFormat.TRANSLUCENT
            flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            width = WindowManager.LayoutParams.MATCH_PARENT
            height = WindowManager.LayoutParams.MATCH_PARENT
            gravity = Gravity.CENTER
            windowAnimations = 0
        }
    }
}
