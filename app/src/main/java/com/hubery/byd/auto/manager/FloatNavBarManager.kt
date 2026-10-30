package com.hubery.byd.auto.manager

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import com.hubery.byd.auto.R
import com.hubery.byd.auto.sdk.BYDAutoAcDevice
import com.hubery.byd.auto.util.FileLogger

@SuppressLint("StaticFieldLeak")
object FloatNavBarManager : VehicleStateManager.OnStateUpdateListener {

    private var windowManager: WindowManager? = null
    private var floatView: View? = null
    private var hasRefreshedForAccService = false

    private var btnAcToggle: ImageView? = null
    private var btnVentilationToggle: ImageView? = null
    private var btnHeatingToggle: ImageView? = null
    private var btnEngineSound: ImageView? = null
    private var btnTempDown: ImageView? = null
    private var btnTempUp: ImageView? = null
    private var tvTemp: TextView? = null
    private var btnFanDown: ImageView? = null
    private var btnFanUp: ImageView? = null
    private var tvFanLevel: TextView? = null

    private var acDevice: BYDAutoAcDevice? = null
    private var settingDevice: com.hubery.byd.auto.sdk.BYDAutoSettingDevice? = null
    private var engineDevice: com.hubery.byd.auto.sdk.BYDAutoEngineDevice? = null

    private val handler = Handler(Looper.getMainLooper())
    var isShowing = false
    
    private val syncRunnable = object : Runnable {
        override fun run() {
            if (isShowing) {
                updateAcUi(VehicleStateManager.getInstance())
                handler.postDelayed(this, 1000)
            }
        }
    }

    @SuppressLint("InflateParams")
    fun show(context: Context) {
        val accService = com.hubery.byd.auto.service.NavBarAccessibilityService.instance
        val actualContext = accService ?: context
        val isAccService = accService != null || actualContext is android.accessibilityservice.AccessibilityService
        
        if (isShowing) {
            if (isAccService && !hasRefreshedForAccService) {
                FileLogger.i("FloatNavBarManager", "Accessibility Service connected, refreshing overlay to bring to front")
                hide()
            } else {
                return
            }
        }
        
        hasRefreshedForAccService = isAccService
        
        val appContext = actualContext.applicationContext

        acDevice = BYDAutoAcDevice(appContext)
        settingDevice = com.hubery.byd.auto.sdk.BYDAutoSettingDevice(appContext)
        engineDevice = com.hubery.byd.auto.sdk.BYDAutoEngineDevice(appContext)
        
        VehicleStateManager.getInstance().init(appContext, this)

        try {
            windowManager = actualContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            floatView = LayoutInflater.from(actualContext).inflate(R.layout.layout_custom_nav_bar, null)
            floatView?.let { navigationBar ->
                val configuration = NavBarConfigurationStore.load(appContext)
                NavBarViewRenderer.render(
                    navigationBar,
                    configuration
                )
                setupAppButtons(navigationBar, configuration, appContext)
            }

            val heightPx = (60 * appContext.resources.displayMetrics.density).toInt()

            var type = if (isAccService) {
                2032 // WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY (能压住大部分系统栏)
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    2002
                }
            }

            val layoutParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                heightPx,
                type,
                214763433, // FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCH_MODAL | FLAG_LAYOUT_NO_LIMITS | FLAG_LAYOUT_IN_SCREEN | FLAG_FULLSCREEN | FLAG_TRANSLUCENT_NAVIGATION | FLAG_TRANSLUCENT_STATUS etc.
                PixelFormat.OPAQUE
            )
            
            // 使用绝对坐标，无视系统任何边距挤压，确保能盖住系统的底层导航栏
            val realMetrics = android.util.DisplayMetrics()
            val realHeightPx = heightPx
            
            
            layoutParams.height = heightPx
            layoutParams.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            layoutParams.y = -heightPx
            layoutParams.x = 0

            val btnBack = floatView?.findViewById<View>(R.id.nav_back)
            val btnAcPanel = floatView?.findViewById<ImageView>(R.id.nav_ac_panel)
            btnAcPanel?.setOnClickListener {
                floatView?.context?.let { ctx ->
                    com.hubery.byd.auto.manager.FloatAcWindowManager.toggle(ctx)
                }
            }

            val btnHome = floatView?.findViewById<View>(R.id.nav_home)
            val btnRecents = floatView?.findViewById<View>(R.id.nav_recents)
            val btnSplit = floatView?.findViewById<View>(R.id.nav_split)
            val btnLock = floatView?.findViewById<View>(R.id.nav_lock_screen)

            btnBack?.setOnClickListener {
                FileLogger.i("FloatNavBarManager", "Back clicked, sending broadcast")
                if (com.hubery.byd.auto.service.NavBarAccessibilityService.isRunning) {
                    context.sendBroadcast(android.content.Intent("com.hubery.byd.auto.ACTION_PERFORM_BACK"))
                } else {
                    GlobalScope.launch(Dispatchers.IO) {
                        val adb = com.hubery.byd.auto.adb.LocalAdbClient.getInstance(appContext)
                        if (adb.generateConnection()) adb.exec("input keyevent 4")
                    }
                }
            }
            btnHome?.setOnClickListener {
                FileLogger.i("FloatNavBarManager", "Home clicked, sending broadcast")
                if (com.hubery.byd.auto.service.NavBarAccessibilityService.isRunning) {
                    context.sendBroadcast(android.content.Intent("com.hubery.byd.auto.ACTION_PERFORM_HOME"))
                } else {
                    GlobalScope.launch(Dispatchers.IO) {
                        val adb = com.hubery.byd.auto.adb.LocalAdbClient.getInstance(appContext)
                        if (adb.generateConnection()) adb.exec("input keyevent 3")
                    }
                }
            }
            btnRecents?.setOnClickListener {
                FileLogger.i("FloatNavBarManager", "Recents clicked, sending broadcast")
                if (com.hubery.byd.auto.service.NavBarAccessibilityService.isRunning) {
                    context.sendBroadcast(android.content.Intent("com.hubery.byd.auto.ACTION_PERFORM_RECENTS"))
                } else {
                    GlobalScope.launch(Dispatchers.IO) {
                        val adb = com.hubery.byd.auto.adb.LocalAdbClient.getInstance(appContext)
                        if (adb.generateConnection()) adb.exec("input keyevent 187")
                    }
                }
            }
            btnSplit?.setOnClickListener {
                FileLogger.i("FloatNavBarManager", "Split Screen clicked, sending broadcast")
                context.sendBroadcast(android.content.Intent("com.hubery.byd.auto.ACTION_PERFORM_SPLIT_SCREEN"))
            }
            btnLock?.setOnClickListener {
                FileLogger.i("FloatNavBarManager", "Lock Screen clicked, sending broadcast")
                context.sendBroadcast(android.content.Intent("com.hubery.byd.auto.ACTION_PERFORM_LOCK_SCREEN"))
            }

            // AC Controls
            btnVentilationToggle = floatView?.findViewById(R.id.nav_ac_vent)
            btnHeatingToggle = floatView?.findViewById(R.id.nav_ac_heat)
            btnEngineSound = floatView?.findViewById(R.id.nav_engine_sound)
            btnTempDown = floatView?.findViewById(R.id.nav_ac_temp_down)
            btnTempUp = floatView?.findViewById(R.id.nav_ac_temp_up)
            tvTemp = floatView?.findViewById(R.id.nav_ac_temp)
            btnFanDown = floatView?.findViewById(R.id.nav_ac_fan_down)
            btnFanUp = floatView?.findViewById(R.id.nav_ac_fan_up)
            tvFanLevel = floatView?.findViewById(R.id.nav_ac_fan)
            
            
            setupAcButtons()

            try {
                windowManager?.addView(floatView, layoutParams)
            } catch (e: Exception) {
                if (type == 2032 || type == 2010) {
                    FileLogger.w("FloatNavBarManager", "Type $type rejected, falling back to TYPE_APPLICATION_OVERLAY")
                    layoutParams.type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    } else {
                        2002
                    }
                    windowManager?.addView(floatView, layoutParams)
                } else {
                    throw e
                }
            }

            isShowing = true
            
            updateAcUi(VehicleStateManager.getInstance())
            handler.postDelayed(syncRunnable, 1000)
            
            FileLogger.i("FloatNavBarManager", "Float view added successfully")
        } catch (e: Exception) {
            FileLogger.e("FloatNavBarManager", "Failed to add floating view", e)
        }
    }
    
    fun hide() {
        if (!isShowing) return
        try {
            windowManager?.removeView(floatView)
            isShowing = false
            hasRefreshedForAccService = false
            handler.removeCallbacks(syncRunnable)
            floatView = null
        } catch (e: Exception) {
            FileLogger.e("FloatNavBarManager", "Failed to remove float view", e)
        }
    }

    fun reload(context: Context) {
        val shouldShow = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE)
            .getBoolean("nav_bar_enabled", true)
        hide()
        if (shouldShow) {
            show(context)
        }
    }

    private fun setupAppButtons(
        navigationBar: View,
        configuration: NavBarConfiguration,
        context: Context
    ) {
        configuration.allItems().forEach { itemId ->
            val packageName = NavBarCatalog.appPackageName(itemId) ?: return@forEach
            navigationBar.findViewWithTag<View>(itemId)?.setOnClickListener {
                launchApp(context, packageName)
            }
        }
    }

    private fun launchApp(context: Context, packageName: String) {
        try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
            if (launchIntent == null) {
                FileLogger.w(
                    "FloatNavBarManager",
                    "No launch intent for navigation app shortcut package=$packageName"
                )
                android.widget.Toast.makeText(
                    context,
                    R.string.nav_editor_app_unavailable,
                    android.widget.Toast.LENGTH_SHORT
                ).show()
                return
            }
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            FileLogger.i(
                "FloatNavBarManager",
                "Navigation app shortcut launched package=$packageName"
            )
        } catch (error: Exception) {
            FileLogger.e(
                "FloatNavBarManager",
                "Failed to launch navigation app shortcut package=$packageName",
                error
            )
            android.widget.Toast.makeText(
                context,
                R.string.nav_editor_app_unavailable,
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }
    
    private fun setupAcButtons() {
        
        btnVentilationToggle?.setOnClickListener {
            FileLogger.i("FloatNavBarManager", "Seat Ventilation Toggle clicked")
            val context = floatView?.context ?: return@setOnClickListener
            val setting = com.hubery.byd.auto.sdk.BYDAutoSettingDevice(context)
            
            // 读取乐观状态，防止硬件回调延迟导致连续点击状态错乱
            val stateManager = VehicleStateManager.getInstance()
            var currentState = stateManager.seatVentDriver
            if (currentState == -1) {
                // 如果是首次，从硬件读取
                currentState = setting.getSeatVentilatingState(com.hubery.byd.auto.sdk.BYDAutoSettingDevice.SEAT_DRIVER)
            }
            
            FileLogger.i("FloatNavBarManager", "Current Seat Vent State: $currentState")
            
            // Hardware states: 1 = OFF, 2 = Level 1, 3 = Level 2
            val targetState = when (currentState) {
                1 -> 2
                2 -> 3
                3 -> 1
                else -> 1
            }
            
            setting.setSeatVentilatingState(com.hubery.byd.auto.sdk.BYDAutoSettingDevice.SEAT_DRIVER, targetState)
            
            VehicleStateManager.getInstance().seatVentDriver = targetState
            updateVentilationIcon(targetState)
        }

        btnHeatingToggle?.setOnClickListener {
            FileLogger.i("FloatNavBarManager", "Seat Heating Toggle clicked")
            val context = floatView?.context ?: return@setOnClickListener
            val setting = com.hubery.byd.auto.sdk.BYDAutoSettingDevice(context)

            // 读取乐观状态，防止硬件回调延迟导致连续点击状态错乱
            val stateManager = VehicleStateManager.getInstance()
            var currentState = stateManager.seatHeatDriver
            if (currentState == -1) {
                // 如果是首次，从硬件读取
                currentState = setting.getSeatHeatingState(com.hubery.byd.auto.sdk.BYDAutoSettingDevice.SEAT_DRIVER)
            }

            FileLogger.i("FloatNavBarManager", "Current Seat Heat State: $currentState")

            // Hardware states: 1 = OFF, 2 = Level 1, 3 = Level 2
            val targetState = when (currentState) {
                1 -> 2
                2 -> 3
                3 -> 1
                else -> 1
            }

            val ret = setting.setSeatHeatingState(com.hubery.byd.auto.sdk.BYDAutoSettingDevice.SEAT_DRIVER, targetState)
            FileLogger.i("FloatNavBarManager", "Set Seat Heat State: target=$targetState ret=$ret")

            VehicleStateManager.getInstance().seatHeatDriver = targetState
            updateHeatingIcon(targetState)
        }
        
        btnEngineSound?.setOnClickListener {
            FileLogger.i("FloatNavBarManager", "Engine Sound Toggle clicked")
            val context = floatView?.context ?: return@setOnClickListener
            val engineDevice = com.hubery.byd.auto.sdk.BYDAutoEngineDevice(context)
            
            val currentState = engineDevice.getEngineVoiceSimulatorState()
            FileLogger.i("FloatNavBarManager", "Current Engine Sound State: $currentState")
            
            val targetState = if (currentState == com.hubery.byd.auto.sdk.BYDAutoEngineDevice.ENGINE_VOICE_SIMULATOR_ON) {
                com.hubery.byd.auto.sdk.BYDAutoEngineDevice.ENGINE_VOICE_SIMULATOR_OFF
            } else {
                com.hubery.byd.auto.sdk.BYDAutoEngineDevice.ENGINE_VOICE_SIMULATOR_ON
            }
            
            engineDevice.setEngineVoiceSimulatorState(targetState)
            
            // 乐观更新：根据用户反馈，这里的图标需要取反
            btnEngineSound?.setImageResource(if (targetState == com.hubery.byd.auto.sdk.BYDAutoEngineDevice.ENGINE_VOICE_SIMULATOR_ON) R.drawable.default_quick_panels_engine_voice_w_icon else R.drawable.nav_engine_sound_off)
        }
        
        val btnAcCycleMode = floatView?.findViewById<android.widget.ImageView>(R.id.nav_ac_cycle_mode)
        
        btnAcCycleMode?.setOnClickListener {
            FileLogger.i("FloatNavBarManager", "AC Cycle Mode Toggle clicked")
            val state = VehicleStateManager.getInstance()
            val targetState = if (state.acCycleMode == com.hubery.byd.auto.sdk.BYDAutoAcDevice.AC_CYCLEMODE_INLOOP) {
                com.hubery.byd.auto.sdk.BYDAutoAcDevice.AC_CYCLEMODE_OUTLOOP
            } else {
                com.hubery.byd.auto.sdk.BYDAutoAcDevice.AC_CYCLEMODE_INLOOP
            }
            
            // 乐观更新 UI
            state.acCycleMode = targetState
            btnAcCycleMode?.setImageResource(if (targetState == com.hubery.byd.auto.sdk.BYDAutoAcDevice.AC_CYCLEMODE_INLOOP) R.drawable.nav_common_cycle_mode_inner_w_icon else R.drawable.nav_common_cycle_mode_out_w_icon)
            
            // 发送指令
            acDevice?.setAcCycleMode(targetState)
        }
        
        val btnAcVentilation = floatView?.findViewById<android.widget.ImageView>(R.id.nav_ac_ventilation)
        
        btnAcVentilation?.setOnClickListener {
            FileLogger.i("FloatNavBarManager", "AC Ventilation Toggle clicked")
            val state = VehicleStateManager.getInstance()
            val targetState = if (state.acVentilationState == 1) 0 else 1
            
            // 乐观更新
            state.acVentilationState = targetState
            btnAcVentilation?.setImageResource(if (targetState == 1) R.drawable.free_item_ac_ventilate_s_icon else R.drawable.free_item_ac_ventilate_w_icon)
            
            // 发送指令
            acDevice?.setAcVentilationState(targetState)
        }
        
        btnTempUp?.setOnClickListener {
            FileLogger.i("FloatNavBarManager", "Temp Up clicked")
            val state = VehicleStateManager.getInstance()
            val currentTemp = if (state.acDriverTemp <= 0) 22 else state.acDriverTemp
            if (currentTemp < 32) {
                val newTemp = currentTemp + 1
                state.acDriverTemp = newTemp
                tvTemp?.text = "${newTemp}°"
                
                acDevice?.setAcTemperature(BYDAutoAcDevice.AREA_DRIVER, newTemp, 1, 1)
            }
        }
        
        btnTempDown?.setOnClickListener {
            FileLogger.i("FloatNavBarManager", "Temp Down clicked")
            val state = VehicleStateManager.getInstance()
            val currentTemp = if (state.acDriverTemp <= 0) 22 else state.acDriverTemp
            if (currentTemp > 18) {
                val newTemp = currentTemp - 1
                state.acDriverTemp = newTemp
                tvTemp?.text = "${newTemp}°"
                
                acDevice?.setAcTemperature(BYDAutoAcDevice.AREA_DRIVER, newTemp, 1, 1)
            }
        }
        
        btnFanUp?.setOnClickListener {
            FileLogger.i("FloatNavBarManager", "Fan Up clicked")
            val state = VehicleStateManager.getInstance()
            val currentWind = if (state.acWindLevel <= 0) 1 else state.acWindLevel
            if (currentWind < 7) {
                val newWind = currentWind + 1
                state.acWindLevel = newWind
                tvFanLevel?.text = "${newWind}档"
                
                acDevice?.setAcWindLevel(newWind)
            }
        }
        
        btnFanDown?.setOnClickListener {
            FileLogger.i("FloatNavBarManager", "Fan Down clicked")
            val state = VehicleStateManager.getInstance()
            val currentWind = if (state.acWindLevel <= 0) 2 else state.acWindLevel
            if (currentWind > 1) {
                val newWind = currentWind - 1
                state.acWindLevel = newWind
                tvFanLevel?.text = "${newWind}档"
                
                acDevice?.setAcWindLevel(newWind)
            }
        }
    }
    
    override fun onAcStateUpdated(state: VehicleStateManager) {
        handler.post { updateAcUi(state) }
    }
    
    override fun onBodyworkUpdated(state: VehicleStateManager) {
    }
    
    private fun updateVentilationIcon(state: Int) {
        val resId = when (state) {
            2 -> R.drawable.nav_seat_vent_1
            3 -> R.drawable.nav_common_left_seat_vent_w_icon
            else -> R.drawable.nav_seat_vent_0
        }
        (btnVentilationToggle as? android.widget.ImageView)?.setImageResource(resId)
    }

    private fun updateHeatingIcon(state: Int) {
        val resId = when (state) {
            2 -> R.drawable.nav_seat_heat_1
            3 -> R.drawable.nav_seat_heat_2
            else -> R.drawable.nav_seat_heat_0
        }
        btnHeatingToggle?.setImageResource(resId)
    }
    
    private fun updateAcUi(state: VehicleStateManager) {
        val context = floatView?.context
        if (context != null) {
            try {
                val ac = acDevice ?: return
                val setting = settingDevice ?: return
                val engine = engineDevice ?: return
                
                state.acDriverTemp = ac.getTemprature(com.hubery.byd.auto.sdk.BYDAutoAcDevice.AREA_DRIVER)
                state.acWindLevel = ac.getAcWindLevel()

                if (state.acDriverTemp > 0) {
                    tvTemp?.text = "${state.acDriverTemp}°"
                } else {
                    tvTemp?.text = "--°"
                }
                
                if (state.acWindLevel > 0) {
                    tvFanLevel?.text = "${state.acWindLevel}档"
                } else {
                    tvFanLevel?.text = "--档"
                }
                
                val seatState = setting.getSeatVentilatingState(com.hubery.byd.auto.sdk.BYDAutoSettingDevice.SEAT_DRIVER)
                state.seatVentDriver = seatState
                updateVentilationIcon(seatState)

                // 座椅加热：SDK 的 getSeatHeatingState 反编译实现读的是固定属性 0，
                // 读回值不可靠（实测恒为 1），不能用来覆盖用户操作后的乐观状态，
                // 否则每秒同步都会把图标刷回“关闭”，档位也无法递进。
                if (state.seatHeatDriver == -1) {
                    val heatState = setting.getSeatHeatingState(com.hubery.byd.auto.sdk.BYDAutoSettingDevice.SEAT_DRIVER)
                    if (heatState in 1..3) {
                        state.seatHeatDriver = heatState
                    }
                }
                updateHeatingIcon(state.seatHeatDriver)

                val engineState = engine.getEngineVoiceSimulatorState()
                btnEngineSound?.setImageResource(if (engineState == com.hubery.byd.auto.sdk.BYDAutoEngineDevice.ENGINE_VOICE_SIMULATOR_ON) R.drawable.default_quick_panels_engine_voice_w_icon else R.drawable.nav_engine_sound_off)


                val acCycleState = ac.getAcCycleMode()
                state.acCycleMode = acCycleState
                val btnAcCycleMode = floatView?.findViewById<android.widget.ImageView>(R.id.nav_ac_cycle_mode)
                btnAcCycleMode?.setImageResource(if (acCycleState == com.hubery.byd.auto.sdk.BYDAutoAcDevice.AC_CYCLEMODE_INLOOP) R.drawable.nav_common_cycle_mode_inner_w_icon else R.drawable.nav_common_cycle_mode_out_w_icon)
                
                val acVentState = ac.getAcVentilationState()
                state.acVentilationState = acVentState
                val btnAcVentilation = floatView?.findViewById<android.widget.ImageView>(R.id.nav_ac_ventilation)
                btnAcVentilation?.setImageResource(if (acVentState == 1) R.drawable.free_item_ac_ventilate_w_icon else R.drawable.nav_ac_ventilation_off)
            } catch (e: Exception) {
                FileLogger.e("FloatNavBarManager", "Failed to read hardware state for UI sync", e)
            }
        }
    }
}
