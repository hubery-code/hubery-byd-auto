package com.hubery.byd.auto.manager

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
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

    private const val ACCESSIBILITY_OVERLAY_TYPE = 2032

    private var windowManager: WindowManager? = null
    private var floatView: View? = null
    private var currentWindowType = 0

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
    private var prewarmAcPanelRunnable: Runnable? = null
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

        // 普通 APPLICATION_OVERLAY 的层级低于系统 NavigationBar，
        // 放在底部只会和系统导航栏图标重叠。没有无障碍服务时宁可不显示，
        // 等 onServiceConnected 后再创建 TYPE_ACCESSIBILITY_OVERLAY。
        if (!isAccService) {
            FileLogger.w(
                "FloatNavBarManager",
                "Accessibility service not ready; skip nav bar to avoid system nav bar overlap"
            )
            return
        }

        if (isShowing) {
            // 只有无障碍悬浮层才能真正盖住系统 NavigationBar。
            // 如果当前还是普通 APPLICATION_OVERLAY（层级低于系统栏），
            // 必须重新创建，否则会出现两套导航栏图标重叠。
            val needsAccessibilityRefresh =
                isAccService && currentWindowType != ACCESSIBILITY_OVERLAY_TYPE
            if (!needsAccessibilityRefresh) {
                return
            }
            FileLogger.i(
                "FloatNavBarManager",
                "Refreshing nav bar overlay type=$currentWindowType -> $ACCESSIBILITY_OVERLAY_TYPE"
            )
            hide()
        }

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

            // 能压住系统 NavigationBar 的窗口类型；前面已确保 only accessibility context.
            val type = ACCESSIBILITY_OVERLAY_TYPE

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

            val manager = windowManager
            if (manager == null) {
                FileLogger.e("FloatNavBarManager", "WindowManager unavailable, skip nav bar")
                return
            }
            try {
                manager.addView(floatView, layoutParams)
            } catch (e: Exception) {
                // 不再降级成 TYPE_APPLICATION_OVERLAY：它压不住系统导航栏，
                // 会重新引入两套导航栏重叠的问题。
                FileLogger.e(
                    "FloatNavBarManager",
                    "Failed to add accessibility overlay; skip nav bar instead of overlapping system bar",
                    e
                )
                return
            }

            isShowing = true
            currentWindowType = layoutParams.type
            
            updateAcUi(VehicleStateManager.getInstance())
            handler.postDelayed(syncRunnable, 1000)
            prewarmAcPanelRunnable?.let { handler.removeCallbacks(it) }
            prewarmAcPanelRunnable = Runnable { FloatAcWindowManager.prewarm(appContext) }.also {
                handler.postDelayed(it, 1_500L)
            }
            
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
            currentWindowType = 0
            handler.removeCallbacks(syncRunnable)
            prewarmAcPanelRunnable?.let { handler.removeCallbacks(it) }
            prewarmAcPanelRunnable = null
            floatView = null
        } catch (e: Exception) {
            FileLogger.e("FloatNavBarManager", "Failed to remove float view", e)
        }
    }

    /**
     * 获取当前悬浮导航栏在屏幕上的顶部 Y 坐标与高度（px），未显示或未附着时返回 null。
     */
    fun getNavBarTopAndHeightOnScreen(): Pair<Int, Int>? {
        val view = floatView ?: return null
        if (!isShowing || !view.isAttachedToWindow || view.height <= 0) return null
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        return loc[1] to view.height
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
            btnAcVentilation?.setImageResource(if (targetState == 1) R.drawable.free_item_ac_ventilate_s_icon else R.drawable.nav_ac_ventilation_off)
            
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
            3 -> R.drawable.nav_seat_vent_2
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
                btnAcVentilation?.setImageResource(if (acVentState == 1) R.drawable.free_item_ac_ventilate_s_icon else R.drawable.nav_ac_ventilation_off)
            } catch (e: Exception) {
                FileLogger.e("FloatNavBarManager", "Failed to read hardware state for UI sync", e)
            }
        }
    }
}
