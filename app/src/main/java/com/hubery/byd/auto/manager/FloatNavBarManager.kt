package com.hubery.byd.auto.manager

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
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
import com.hubery.byd.auto.sdk.BYDAutoEngineDevice
import com.hubery.byd.auto.sdk.BYDAutoSettingDevice
import com.hubery.byd.auto.service.BYDCoreService
import com.hubery.byd.auto.util.FileLogger
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@SuppressLint("StaticFieldLeak")
object FloatNavBarManager : VehicleStateManager.OnStateUpdateListener {

    private const val TAG = "FloatNavBarManager"
    private const val ACCESSIBILITY_OVERLAY_TYPE = 2032
    private const val POLL_INTERVAL_MS = 3_000L
    private const val POLL_ERROR_LOG_INTERVAL_MS = 30_000L

    private var windowManager: WindowManager? = null
    private var floatView: View? = null
    private var currentWindowType = 0
    private val locationBuffer = IntArray(2)

    private var btnVentilationToggle: ImageView? = null
    private var btnHeatingToggle: ImageView? = null
    private var btnEngineSound: ImageView? = null
    private var btnTempDown: ImageView? = null
    private var btnTempUp: ImageView? = null
    private var tvTemp: TextView? = null
    private var btnFanDown: ImageView? = null
    private var btnFanUp: ImageView? = null
    private var tvFanLevel: TextView? = null
    private var btnAcCycleMode: ImageView? = null
    private var btnAcVentilation: ImageView? = null

    private var acDevice: BYDAutoAcDevice? = null
    private var settingDevice: BYDAutoSettingDevice? = null
    private var engineDevice: BYDAutoEngineDevice? = null

    private val handler = Handler(Looper.getMainLooper())
    private val pollExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "NavBarStatePoll").apply { isDaemon = true }
    }
    private val pollInFlight = AtomicBoolean(false)
    private var nextPollErrorLogAt = 0L
    private var prewarmAcPanelRunnable: Runnable? = null
    var isShowing = false

    private var lastTempValue = Int.MIN_VALUE
    private var lastFanValue = Int.MIN_VALUE
    private var lastVentIcon = 0
    private var lastHeatIcon = 0
    private var lastEngineIcon = 0
    private var lastCycleIcon = 0
    private var lastAcVentilationIcon = 0

    private val updateAcUiRunnable = Runnable {
        updateAcUi(VehicleStateManager.getInstance())
    }

    private val syncRunnable = object : Runnable {
        override fun run() {
            if (!isShowing) return
            if (pollInFlight.compareAndSet(false, true)) {
                pollExecutor.execute {
                    try {
                        pollNonAcState()
                    } finally {
                        pollInFlight.set(false)
                    }
                }
            }
            handler.postDelayed(this, POLL_INTERVAL_MS)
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

        val stateManager = VehicleStateManager.getInstance()
        acDevice = BYDCoreService.acDevice ?: stateManager.acDevice ?: BYDAutoAcDevice(appContext)
        settingDevice = BYDCoreService.settingDevice ?: settingDevice ?: BYDAutoSettingDevice(appContext)
        engineDevice = engineDevice ?: BYDAutoEngineDevice(appContext)
        stateManager.init(
            context = appContext,
            listener = this,
            acDevice = acDevice,
            bodyworkDevice = BYDCoreService.bodyworkDevice
        )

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
            
            // 使用绝对坐标，确保覆盖系统底层导航栏。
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
                    sendInternalBroadcast(context, "com.hubery.byd.auto.ACTION_PERFORM_BACK")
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
                    sendInternalBroadcast(context, "com.hubery.byd.auto.ACTION_PERFORM_HOME")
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
                    sendInternalBroadcast(context, "com.hubery.byd.auto.ACTION_PERFORM_RECENTS")
                } else {
                    GlobalScope.launch(Dispatchers.IO) {
                        val adb = com.hubery.byd.auto.adb.LocalAdbClient.getInstance(appContext)
                        if (adb.generateConnection()) adb.exec("input keyevent 187")
                    }
                }
            }
            btnSplit?.setOnClickListener {
                FileLogger.i("FloatNavBarManager", "Split Screen clicked, sending broadcast")
                sendInternalBroadcast(context, "com.hubery.byd.auto.ACTION_PERFORM_SPLIT_SCREEN")
            }
            btnLock?.setOnClickListener {
                FileLogger.i("FloatNavBarManager", "Lock Screen clicked, sending broadcast")
                sendInternalBroadcast(context, "com.hubery.byd.auto.ACTION_PERFORM_LOCK_SCREEN")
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
                clearViewReferences()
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
                clearViewReferences()
                return
            }

            isShowing = true
            currentWindowType = layoutParams.type
            resetRenderCache()
            updateAcUi(VehicleStateManager.getInstance())
            com.hubery.byd.auto.voice.FloatVoiceBallManager.ensureShown(appContext)
            handler.removeCallbacks(syncRunnable)
            handler.post(syncRunnable)
            prewarmAcPanelRunnable?.let { handler.removeCallbacks(it) }
            prewarmAcPanelRunnable = Runnable { FloatAcWindowManager.prewarm(appContext) }.also {
                handler.postDelayed(it, 1_500L)
            }
            
            FileLogger.i("FloatNavBarManager", "Float view added successfully")
        } catch (e: Exception) {
            FileLogger.e("FloatNavBarManager", "Failed to add floating view", e)
            clearViewReferences()
        }
    }

    fun hide() {
        if (!isShowing) return
        handler.removeCallbacks(syncRunnable)
        handler.removeCallbacks(updateAcUiRunnable)
        prewarmAcPanelRunnable?.let { handler.removeCallbacks(it) }
        prewarmAcPanelRunnable = null
        try {
            windowManager?.removeView(floatView)
        } catch (e: Exception) {
            FileLogger.e("FloatNavBarManager", "Failed to remove float view", e)
        } finally {
            isShowing = false
            currentWindowType = 0
            floatView = null
            windowManager = null
            clearViewReferences()
        }
    }

    /**
     * 获取当前悬浮导航栏在屏幕上的顶部 Y 坐标与高度（px），未显示或未附着时返回 null。
     */
    fun getNavBarTopAndHeightOnScreen(): Pair<Int, Int>? {
        val view = floatView ?: return null
        if (!isShowing || !view.isAttachedToWindow || view.height <= 0) return null
        view.getLocationOnScreen(locationBuffer)
        return locationBuffer[1] to view.height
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

    private fun sendInternalBroadcast(context: Context, action: String) {
        context.sendBroadcast(Intent(action).setPackage(context.packageName))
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
            val setting = settingDevice ?: return@setOnClickListener

            // 读取乐观状态，防止硬件回调延迟导致连续点击状态错乱。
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
            val setting = settingDevice ?: return@setOnClickListener

            // 读取乐观状态，防止硬件回调延迟导致连续点击状态错乱。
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
            val engine = engineDevice ?: return@setOnClickListener

            val currentState = engine.getEngineVoiceSimulatorState()
            FileLogger.i("FloatNavBarManager", "Current Engine Sound State: $currentState")
            
            val targetState = if (currentState == com.hubery.byd.auto.sdk.BYDAutoEngineDevice.ENGINE_VOICE_SIMULATOR_ON) {
                com.hubery.byd.auto.sdk.BYDAutoEngineDevice.ENGINE_VOICE_SIMULATOR_OFF
            } else {
                com.hubery.byd.auto.sdk.BYDAutoEngineDevice.ENGINE_VOICE_SIMULATOR_ON
            }
            
            engine.setEngineVoiceSimulatorState(targetState)

            // 乐观更新：根据用户反馈，这里的图标需要取反。
            updateEngineIcon(targetState)
        }

        btnAcCycleMode = floatView?.findViewById(R.id.nav_ac_cycle_mode)
        btnAcCycleMode?.setOnClickListener {
            FileLogger.i("FloatNavBarManager", "AC Cycle Mode Toggle clicked")
            val state = VehicleStateManager.getInstance()
            val targetState = if (state.acCycleMode == com.hubery.byd.auto.sdk.BYDAutoAcDevice.AC_CYCLEMODE_INLOOP) {
                com.hubery.byd.auto.sdk.BYDAutoAcDevice.AC_CYCLEMODE_OUTLOOP
            } else {
                com.hubery.byd.auto.sdk.BYDAutoAcDevice.AC_CYCLEMODE_INLOOP
            }
            
            // 乐观更新 UI。
            state.acCycleMode = targetState
            updateCycleIcon(targetState)

            acDevice?.setAcCycleMode(targetState)
        }

        btnAcVentilation = floatView?.findViewById(R.id.nav_ac_ventilation)
        btnAcVentilation?.setOnClickListener {
            FileLogger.i("FloatNavBarManager", "AC Ventilation Toggle clicked")
            val state = VehicleStateManager.getInstance()
            val targetState = if (state.acVentilationState == 1) 0 else 1
            
            state.acVentilationState = targetState
            updateAcVentilationIcon(targetState)
            acDevice?.setAcVentilationState(targetState)
        }
        
        btnTempUp?.setOnClickListener {
            FileLogger.i("FloatNavBarManager", "Temp Up clicked")
            val state = VehicleStateManager.getInstance()
            val currentTemp = if (state.acDriverTemp <= 0) 22 else state.acDriverTemp
            if (currentTemp < 32) {
                val newTemp = currentTemp + 1
                state.acDriverTemp = newTemp
                renderTemperature(newTemp)
                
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
                renderTemperature(newTemp)
                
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
                renderFanLevel(newWind)
                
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
                renderFanLevel(newWind)
                
                acDevice?.setAcWindLevel(newWind)
            }
        }
    }
    
    override fun onAcStateUpdated(state: VehicleStateManager) {
        if (!isShowing) return
        handler.removeCallbacks(updateAcUiRunnable)
        handler.post(updateAcUiRunnable)
    }

    override fun onBodyworkUpdated(state: VehicleStateManager) = Unit

    private fun updateVentilationIcon(state: Int) {
        val resId = when (state) {
            2 -> R.drawable.nav_seat_vent_1
            3 -> R.drawable.nav_seat_vent_2
            else -> R.drawable.nav_seat_vent_0
        }
        if (lastVentIcon == resId) return
        lastVentIcon = resId
        btnVentilationToggle?.setImageResource(resId)
    }

    private fun updateHeatingIcon(state: Int) {
        val resId = when (state) {
            2 -> R.drawable.nav_seat_heat_1
            3 -> R.drawable.nav_seat_heat_2
            else -> R.drawable.nav_seat_heat_0
        }
        if (lastHeatIcon == resId) return
        lastHeatIcon = resId
        btnHeatingToggle?.setImageResource(resId)
    }

    private fun updateEngineIcon(state: Int) {
        val resId = if (state == BYDAutoEngineDevice.ENGINE_VOICE_SIMULATOR_ON) {
            R.drawable.default_quick_panels_engine_voice_w_icon
        } else {
            R.drawable.nav_engine_sound_off
        }
        if (lastEngineIcon == resId) return
        lastEngineIcon = resId
        btnEngineSound?.setImageResource(resId)
    }

    private fun updateCycleIcon(state: Int) {
        val resId = if (state == BYDAutoAcDevice.AC_CYCLEMODE_INLOOP) {
            R.drawable.nav_common_cycle_mode_inner_w_icon
        } else {
            R.drawable.nav_common_cycle_mode_out_w_icon
        }
        if (lastCycleIcon == resId) return
        lastCycleIcon = resId
        btnAcCycleMode?.setImageResource(resId)
    }

    private fun updateAcVentilationIcon(state: Int) {
        val resId = if (state == BYDAutoAcDevice.AC_VENTILATION_ON) {
            R.drawable.free_item_ac_ventilate_s_icon
        } else {
            R.drawable.nav_ac_ventilation_off
        }
        if (lastAcVentilationIcon == resId) return
        lastAcVentilationIcon = resId
        btnAcVentilation?.setImageResource(resId)
    }

    private fun renderTemperature(value: Int) {
        if (lastTempValue == value) return
        lastTempValue = value
        tvTemp?.text = if (value > 0) "$value°" else "--°"
    }

    private fun renderFanLevel(value: Int) {
        if (lastFanValue == value) return
        lastFanValue = value
        tvFanLevel?.text = if (value > 0) "${value}档" else "--档"
    }

    private fun updateAcUi(state: VehicleStateManager) {
        if (!isShowing) return
        renderTemperature(state.acDriverTemp)
        renderFanLevel(state.acWindLevel)
        updateVentilationIcon(state.seatVentDriver)
        updateHeatingIcon(state.seatHeatDriver)
        updateCycleIcon(state.acCycleMode)
        updateAcVentilationIcon(state.acVentilationState)
    }

    private fun pollNonAcState() {
        try {
            val setting = settingDevice ?: return
            val state = VehicleStateManager.getInstance()
            val ventState = setting.getSeatVentilatingState(BYDAutoSettingDevice.SEAT_DRIVER)
            if (ventState in 1..3) state.seatVentDriver = ventState

            // 加热 getter 在部分 SDK 上恒为 1，只在尚无乐观状态时读取一次。
            if (state.seatHeatDriver == -1) {
                val heatState = setting.getSeatHeatingState(BYDAutoSettingDevice.SEAT_DRIVER)
                if (heatState in 1..3) state.seatHeatDriver = heatState
            }

            val engineState = engineDevice?.getEngineVoiceSimulatorState()
            handler.post {
                if (!isShowing) return@post
                updateVentilationIcon(state.seatVentDriver)
                updateHeatingIcon(state.seatHeatDriver)
                engineState?.let(::updateEngineIcon)
            }
        } catch (error: Exception) {
            val now = SystemClock.elapsedRealtime()
            if (now >= nextPollErrorLogAt) {
                nextPollErrorLogAt = now + POLL_ERROR_LOG_INTERVAL_MS
                FileLogger.e(TAG, "Failed to poll nav bar hardware state", error)
            }
        }
    }

    private fun resetRenderCache() {
        lastTempValue = Int.MIN_VALUE
        lastFanValue = Int.MIN_VALUE
        lastVentIcon = 0
        lastHeatIcon = 0
        lastEngineIcon = 0
        lastCycleIcon = 0
        lastAcVentilationIcon = 0
    }

    private fun clearViewReferences() {
        floatView = null
        windowManager = null
        currentWindowType = 0
        btnVentilationToggle = null
        btnHeatingToggle = null
        btnEngineSound = null
        btnTempDown = null
        btnTempUp = null
        tvTemp = null
        btnFanDown = null
        btnFanUp = null
        tvFanLevel = null
        btnAcCycleMode = null
        btnAcVentilation = null
        resetRenderCache()
    }
}
