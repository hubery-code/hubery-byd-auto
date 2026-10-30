package com.hubery.byd.auto.manager

import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.SeekBar
import android.widget.TextView
import com.hubery.byd.auto.R
import com.hubery.byd.auto.sdk.BYDAutoAcDevice
import com.hubery.byd.auto.util.FileLogger

object FloatAcWindowManager {
    // 面板统一配色：激活态用柔和的蓝，未激活用中性白
    private const val COLOR_ACCENT_ON = 0xFF3EA6FF.toInt()
    private const val COLOR_ACCENT_OFF = 0xFFE8EEF5.toInt()

    private var windowManager: WindowManager? = null
    private var floatView: View? = null
    var isShowing = false
        private set

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var acDevice: BYDAutoAcDevice? = null
    private var lastInteractionTime = 0L

    // UI Elements
    private var tvDriverTemp: TextView? = null
    private var tvPassengerTemp: TextView? = null
    private var sbWindLevel: SeekBar? = null
    private var btnAc: Button? = null
    private var btnAuto: Button? = null
    private var btnPower: ImageView? = null
    private var btnDual: Button? = null
    private var btnVentilation: Button? = null
    private var btnQuickPurify: Button? = null
    private var btnAutoPurify: Button? = null
    private var btnWindMode: ImageView? = null
    private var btnDefrostFront: ImageView? = null
    private var btnDefrostRear: ImageView? = null

    private val syncRunnable = object : Runnable {
        override fun run() {
            if (isShowing) {
                if (System.currentTimeMillis() - lastInteractionTime > 5000) {
                    hide()
                    return
                }
                updateAcUi()
                handler.postDelayed(this, 1000)
            }
        }
    }

    fun show(context: Context) {
        if (isShowing) return

        try {
            windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            
            val layoutParams = WindowManager.LayoutParams().apply {
                type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                format = PixelFormat.TRANSLUCENT
                flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                width = WindowManager.LayoutParams.MATCH_PARENT
                height = WindowManager.LayoutParams.MATCH_PARENT
                gravity = Gravity.CENTER
            }

            floatView = LayoutInflater.from(context).inflate(R.layout.layout_float_ac_window, null)
            acDevice = BYDAutoAcDevice(context)

            setupViews(context)

            windowManager?.addView(floatView, layoutParams)
            isShowing = true
            
            lastInteractionTime = System.currentTimeMillis()
            attachTouchListeners(floatView!!)
            
            updateAcUi()
            handler.postDelayed(syncRunnable, 1000)
            
            FileLogger.i("FloatAcWindowManager", "Float AC view added successfully")
        } catch (e: Exception) {
            FileLogger.e("FloatAcWindowManager", "Failed to add float AC view", e)
        }
    }

    fun hide() {
        if (!isShowing) return
        
        try {
            handler.removeCallbacks(syncRunnable)
            windowManager?.removeView(floatView)
            floatView = null
            isShowing = false
            FileLogger.i("FloatAcWindowManager", "Float AC view removed")
        } catch (e: Exception) {
            FileLogger.e("FloatAcWindowManager", "Failed to remove float AC view", e)
        }
    }

    fun toggle(context: Context) {
        if (isShowing) hide() else show(context)
    }
    
    private fun attachTouchListeners(view: View) {
        view.setOnTouchListener { _, _ ->
            lastInteractionTime = System.currentTimeMillis()
            false
        }
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                attachTouchListeners(view.getChildAt(i))
            }
        }
    }

    private var lastCommandTime = 0L

    private fun setupViews(context: Context) {
        val view = floatView ?: return
        
        // Tap outside to close
        view.setOnClickListener { hide() }
        view.findViewById<View>(R.id.cl_root_layout)?.setOnClickListener { /* Consume clicks inside */ }

        tvDriverTemp = view.findViewById(R.id.binding_8)
        tvPassengerTemp = view.findViewById(R.id.binding_25)
        sbWindLevel = view.findViewById(R.id.sb_wind_level)
        btnAc = view.findViewById(R.id.binding_15)
        btnAuto = view.findViewById(R.id.binding_14)
        btnPower = view.findViewById(R.id.binding_13)
        btnDual = view.findViewById(R.id.binding_16)
        btnVentilation = view.findViewById(R.id.binding_20)
        btnQuickPurify = view.findViewById(R.id.binding_27)
        btnAutoPurify = view.findViewById(R.id.binding_28)
        btnWindMode = view.findViewById(R.id.binding_19)
        btnDefrostFront = view.findViewById(R.id.binding_17)
        btnDefrostRear = view.findViewById(R.id.binding_18)

        // Driver Temp
        view.findViewById<ImageView>(R.id.binding_9)?.setOnClickListener {
            val current = VehicleStateManager.getInstance().acDriverTemp
            if (current in 1..29) {
                val next = current + 1
                acDevice?.setAcTemperature(0, next, 1, 1)
                tvDriverTemp?.text = "${next}°"
                lastCommandTime = System.currentTimeMillis()
            }
        }
        view.findViewById<ImageView>(R.id.binding_7)?.setOnClickListener {
            val current = VehicleStateManager.getInstance().acDriverTemp
            if (current > 1) {
                val next = current - 1
                acDevice?.setAcTemperature(0, next, 1, 1)
                tvDriverTemp?.text = "${next}°"
                lastCommandTime = System.currentTimeMillis()
            }
        }

        // Passenger Temp
        view.findViewById<ImageView>(R.id.binding_26)?.setOnClickListener {
            val current = VehicleStateManager.getInstance().acPassengerTemp
            if (current in 1..29) {
                val next = current + 1
                acDevice?.setAcTemperature(1, next, 1, 1)
                tvPassengerTemp?.text = "${next}°"
                lastCommandTime = System.currentTimeMillis()
            }
        }
        view.findViewById<ImageView>(R.id.binding_24)?.setOnClickListener {
            val current = VehicleStateManager.getInstance().acPassengerTemp
            if (current > 1) {
                val next = current - 1
                acDevice?.setAcTemperature(1, next, 1, 1)
                tvPassengerTemp?.text = "${next}°"
                lastCommandTime = System.currentTimeMillis()
            }
        }

        // Fan Speed
        sbWindLevel?.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    acDevice?.setAcWindLevel(progress)
                    lastCommandTime = System.currentTimeMillis()
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        // Power
        btnPower?.setOnClickListener {
            val current = VehicleStateManager.getInstance().acStartState
            if (current == BYDAutoAcDevice.AC_POWER_ON) {
                acDevice?.stop()
                btnPower?.setImageResource(R.drawable.nav_ac_power_w_icon)
            } else {
                acDevice?.start()
                btnPower?.setImageResource(R.drawable.nav_ac_power_on_s_icon)
            }
            lastCommandTime = System.currentTimeMillis()
        }

        // A/C Compressor
        btnAc?.setOnClickListener {
            val current = acDevice?.getAcCompressorMode() ?: 0
            val next = if (current == BYDAutoAcDevice.AC_COMPRESSOR_ON) BYDAutoAcDevice.AC_COMPRESSOR_OFF else BYDAutoAcDevice.AC_COMPRESSOR_ON
            acDevice?.setAcCompressorMode(next)
            btnAc?.setTextColor(if (next == BYDAutoAcDevice.AC_COMPRESSOR_ON) COLOR_ACCENT_ON else COLOR_ACCENT_OFF)
            lastCommandTime = System.currentTimeMillis()
        }

        // Auto
        btnAuto?.setOnClickListener {
            val current = acDevice?.getAcControlMode() ?: 0
            val next = if (current == BYDAutoAcDevice.AC_CTRLMODE_AUTO) BYDAutoAcDevice.AC_CTRLMODE_MANUAL else BYDAutoAcDevice.AC_CTRLMODE_AUTO
            acDevice?.setAcControlMode(next)
            btnAuto?.setTextColor(if (next == BYDAutoAcDevice.AC_CTRLMODE_AUTO) COLOR_ACCENT_ON else COLOR_ACCENT_OFF)
            lastCommandTime = System.currentTimeMillis()
        }
        
        // Dual (分控)
        btnDual?.setOnClickListener {
            acDevice?.setAcTemperatureControlMode(1)
            btnDual?.setTextColor(COLOR_ACCENT_ON)
            lastCommandTime = System.currentTimeMillis()
        }
        
        // Ventilation / Cycle Mode (通风)
        btnVentilation?.setOnClickListener {
            val current = VehicleStateManager.getInstance().acCycleMode
            val next = if (current == BYDAutoAcDevice.AC_CYCLEMODE_OUTLOOP) BYDAutoAcDevice.AC_CYCLEMODE_INLOOP else BYDAutoAcDevice.AC_CYCLEMODE_OUTLOOP
            acDevice?.setAcCycleMode(next)
            btnVentilation?.setTextColor(if (next == BYDAutoAcDevice.AC_CYCLEMODE_OUTLOOP) COLOR_ACCENT_ON else COLOR_ACCENT_OFF)
            lastCommandTime = System.currentTimeMillis()
        }

        // Wind Mode
        btnWindMode?.setOnClickListener {
            val current = VehicleStateManager.getInstance().acWindMode
            var next = current + 1
            if (next > 7) next = 1
            acDevice?.setAcWindMode(next)
            val windRes = when (next) {
                1 -> R.drawable.nav_common_ac_wind_mode_1_w_icon
                2 -> R.drawable.nav_common_ac_wind_mode_2_w_icon
                3 -> R.drawable.nav_common_ac_wind_mode_3_w_icon
                4 -> R.drawable.nav_common_ac_wind_mode_4_w_icon
                5 -> R.drawable.nav_common_ac_wind_mode_5_w_icon
                6 -> R.drawable.nav_common_ac_wind_mode_6_w_icon
                7 -> R.drawable.nav_common_ac_wind_mode_7_w_icon
                else -> R.drawable.nav_common_ac_wind_mode_0_w_icon
            }
            btnWindMode?.setImageResource(windRes)
            lastCommandTime = System.currentTimeMillis()
        }

        // Defrost Front
        btnDefrostFront?.setOnClickListener {
            val current = VehicleStateManager.getInstance().acDefrostFront
            val next = if (current == 1) 0 else 1
            acDevice?.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_FRONT, next)
            btnDefrostFront?.setImageResource(if (next == 1) R.drawable.free_item_ac_front_defrost_s_icon else R.drawable.free_item_ac_front_defrost_w_icon)
            lastCommandTime = System.currentTimeMillis()
        }

        // Defrost Rear
        btnDefrostRear?.setOnClickListener {
            val current = VehicleStateManager.getInstance().acDefrostRear
            val next = if (current == 1) 0 else 1
            acDevice?.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_REAR, next)
            btnDefrostRear?.setImageResource(if (next == 1) R.drawable.free_item_ac_rear_defrost_s_icon else R.drawable.free_item_ac_rear_defrost_w_icon)
            lastCommandTime = System.currentTimeMillis()
        }
    }

    private fun updateAcUi() {
        if (System.currentTimeMillis() - lastCommandTime < 1500) return
        try {
            val dev = acDevice ?: return
            val state = VehicleStateManager.getInstance()
            
            val dTemp = state.acDriverTemp
            val pTemp = state.acPassengerTemp
            val fan = state.acWindLevel

            // If the underlying binder is dead (e.g. after sleep), calls return -1
            if (dTemp == -1 && fan == -1) {
                floatView?.context?.let { ctx ->
                    dev.reconnect(ctx)
                }
                return
            }

            val power = state.acStartState
            val acComp = dev.getAcCompressorMode() // Not in VehicleStateManager, leave as dev
            val autoMode = dev.getAcControlMode()  // Not in VehicleStateManager, leave as dev
            val cycleMode = state.acCycleMode
            val windMode = state.acWindMode
            val defFront = state.acDefrostFront
            val defRear = state.acDefrostRear

            tvDriverTemp?.text = if (dTemp > 0) "${dTemp}°" else "--°"
            tvPassengerTemp?.text = if (pTemp > 0) "${pTemp}°" else "--°"
            
            sbWindLevel?.progress = if (fan > 0) fan else 1

            // Color the power icon
            btnPower?.setImageResource(if (power == BYDAutoAcDevice.AC_POWER_ON) R.drawable.nav_ac_power_on_s_icon else R.drawable.nav_ac_power_w_icon)
            
            btnAc?.setTextColor(if (acComp == BYDAutoAcDevice.AC_COMPRESSOR_ON) COLOR_ACCENT_ON else COLOR_ACCENT_OFF)
            btnAuto?.setTextColor(if (autoMode == BYDAutoAcDevice.AC_CTRLMODE_AUTO) COLOR_ACCENT_ON else COLOR_ACCENT_OFF)
            
            // Cycle Mode: 0 = Outer (通风), 1 = Inner (内循环)
            btnVentilation?.setTextColor(if (cycleMode == BYDAutoAcDevice.AC_CYCLEMODE_OUTLOOP) COLOR_ACCENT_ON else COLOR_ACCENT_OFF)
            
            val windRes = when (windMode) {
                1 -> R.drawable.nav_common_ac_wind_mode_1_w_icon
                2 -> R.drawable.nav_common_ac_wind_mode_2_w_icon
                3 -> R.drawable.nav_common_ac_wind_mode_3_w_icon
                4 -> R.drawable.nav_common_ac_wind_mode_4_w_icon
                5 -> R.drawable.nav_common_ac_wind_mode_5_w_icon
                6 -> R.drawable.nav_common_ac_wind_mode_6_w_icon
                7 -> R.drawable.nav_common_ac_wind_mode_7_w_icon
                else -> R.drawable.nav_common_ac_wind_mode_0_w_icon
            }
            btnWindMode?.setImageResource(windRes)
            
            btnDefrostFront?.setImageResource(if (defFront == 1) R.drawable.free_item_ac_front_defrost_s_icon else R.drawable.free_item_ac_front_defrost_w_icon)
            btnDefrostRear?.setImageResource(if (defRear == 1) R.drawable.free_item_ac_rear_defrost_s_icon else R.drawable.free_item_ac_rear_defrost_w_icon)
            
        } catch (e: Exception) {
            FileLogger.e("FloatAcWindowManager", "Error updating AC UI", e)
        }
    }
}
