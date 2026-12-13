package com.hubery.byd.auto.manager

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.hubery.byd.auto.R
import com.hubery.byd.auto.sdk.BYDAutoAcDevice
import com.hubery.byd.auto.sdk.BYDAutoPM2p5Device
import com.hubery.byd.auto.sdk.BYDAutoSettingDevice
import com.hubery.byd.auto.service.BYDCoreService
import com.hubery.byd.auto.ui.view.AcAirflowView
import com.hubery.byd.auto.ui.view.CabinSeatsView
import com.hubery.byd.auto.ui.view.WindLevelBarView
import com.hubery.byd.auto.util.FileLogger
import kotlin.math.abs

@SuppressLint("StaticFieldLeak")
object FloatAcWindowManager {

    private const val TAG = "FloatAcWindowManager"
    private const val AUTO_HIDE_MS = 30_000L
    private const val COMMAND_COOLDOWN_MS = 1_800L
    private const val SYNC_INTERVAL_MS = 1_000L

    private const val COLOR_TEXT_ACTIVE = 0xFFFFFFFF.toInt()
    private const val COLOR_TEXT_NORMAL = 0xFFE2ECF6.toInt()
    private const val COLOR_TEXT_MUTED = 0xFF90A4B8.toInt()
    private const val COLOR_TEXT_ACCENT = 0xFF3EA6FF.toInt()
    private const val COLOR_CHAIR_ACTIVE = 0xFF3EA6FF.toInt()
    private const val COLOR_CHAIR_INACTIVE = 0xFF344B63.toInt()

    private enum class MainTab {
        CLIMATE,
        SEAT_THERMAL,
        MASSAGE,
        PURIFIER,
        SETTINGS
    }

    private var windowManager: WindowManager? = null
    private var floatView: View? = null
    var isShowing = false
        private set

    private val handler = Handler(Looper.getMainLooper())
    private var acDevice: BYDAutoAcDevice? = null
    private var settingDevice: BYDAutoSettingDevice? = null
    private var pm2p5Device: BYDAutoPM2p5Device? = null

    private var lastInteractionTime = 0L
    private var lastCommandTime = 0L

    // 当前页签与子页签状态
    private var activeTab = MainTab.CLIMATE
    private var isClimateRear = false
    private var isSeatRear = false
    private var isMassageRear = false

    // 局部乐观状态缓存
    private var anionState = BYDAutoPM2p5Device.STATE_CLOSE
    private var quickCleanState = BYDAutoAcDevice.QUICK_CLEAN_CLOSE
    private var autoCleanState = BYDAutoAcDevice.AUTO_CLEAN_AIR_OFF
    private var antivirusState = -1
    private var antivirusCountdown = -1
    private var pm25InValue = -1
    private var pm25OutValue = -1
    private var pm25InLevel = -1
    private var pm25OutLevel = -1
    private var pm25PowerState = 0
    private var pm25TimeCheckState = 0
    private var pm25DoorCheckState = 0

    private var steeringHeatState = BYDAutoSettingDevice.STEERING_HEAT_OFF
    private var autoAirMode = -1
    private var autoWindLevel = -1
    private var btWindState = -1
    private var pauseCycleState = -1
    private var tunnelCycleState = -1
    private var rearPanelLockTime = -1
    private var remoteCtrlTime = -1
    private var rearMaxWindLevel = 7

    private val massageLevelMap = mutableMapOf(
        BYDAutoSettingDevice.SEAT_DRIVER to BYDAutoSettingDevice.MASSAGE_LEVEL_OFF,
        BYDAutoSettingDevice.SEAT_PASSENGER to BYDAutoSettingDevice.MASSAGE_LEVEL_OFF,
        BYDAutoSettingDevice.SEAT_REAR_LEFT to BYDAutoSettingDevice.MASSAGE_LEVEL_OFF,
        BYDAutoSettingDevice.SEAT_REAR_RIGHT to BYDAutoSettingDevice.MASSAGE_LEVEL_OFF
    )
    private val massageModeMap = mutableMapOf(
        BYDAutoSettingDevice.SEAT_DRIVER to BYDAutoSettingDevice.MASSAGE_MODE_CLOSE,
        BYDAutoSettingDevice.SEAT_PASSENGER to BYDAutoSettingDevice.MASSAGE_MODE_CLOSE,
        BYDAutoSettingDevice.SEAT_REAR_LEFT to BYDAutoSettingDevice.MASSAGE_MODE_CLOSE,
        BYDAutoSettingDevice.SEAT_REAR_RIGHT to BYDAutoSettingDevice.MASSAGE_MODE_CLOSE
    )

    // ==================== 视图引用 ====================

    // Header & Sidebar
    private var tvHeaderPm25: TextView? = null
    private var tvHeaderOutTemp: TextView? = null
    private var tvHeaderAcStatus: TextView? = null
    private var tabContainers: Map<MainTab, LinearLayout> = emptyMap()
    private var tabIcons: Map<MainTab, ImageView> = emptyMap()
    private var tabTexts: Map<MainTab, TextView> = emptyMap()
    private var pageViews: Map<MainTab, View> = emptyMap()

    // Climate Page
    private var tvSubtabClimateFront: TextView? = null
    private var indSubtabClimateFront: View? = null
    private var tvSubtabClimateRear: TextView? = null
    private var indSubtabClimateRear: View? = null
    private var llClimateFrontPills: View? = null
    private var llClimateRearPills: View? = null

    private var btnClimateFrontPower: View? = null
    private var tvClimateFrontPower: TextView? = null
    private var btnClimateFrontAuto: TextView? = null
    private var btnClimateFrontAc: TextView? = null
    private var btnClimateFrontMax: View? = null
    private var tvClimateFrontMax: TextView? = null
    private var btnClimateFrontDual: TextView? = null
    private var btnClimateFrontDefrost: View? = null
    private var tvClimateFrontDefrost: TextView? = null
    private var btnClimateRearDefrost: View? = null
    private var tvClimateRearDefrost: TextView? = null
    private var btnClimateCycle: View? = null
    private var ivClimateCycle: ImageView? = null
    private var btnClimateVentilation: TextView? = null

    private var btnClimateRearPower: View? = null
    private var tvClimateRearPower: TextView? = null
    private var btnClimateRearAuto: TextView? = null
    private var btnClimateRearLock: TextView? = null

    private var tvTempLeftPrev: TextView? = null
    private var tvTempLeftCurrent: TextView? = null
    private var tvTempLeftNext: TextView? = null
    private var tvTempLeftLabel: TextView? = null
    private var tvTempRightPrev: TextView? = null
    private var tvTempRightCurrent: TextView? = null
    private var tvTempRightNext: TextView? = null
    private var tvTempRightLabel: TextView? = null

    private var acAirflowView: AcAirflowView? = null
    private var btnClimateAnion: TextView? = null
    private var btnWindDirDefrost: View? = null
    private var btnWindDirFace: View? = null
    private var btnWindDirFoot: View? = null
    private var windLevelBar: WindLevelBarView? = null
    private var tvWindLevelValue: TextView? = null

    // Seat Thermal Page
    private var tvSubtabSeatFront: TextView? = null
    private var indSubtabSeatFront: View? = null
    private var tvSubtabSeatRear: TextView? = null
    private var indSubtabSeatRear: View? = null
    private var llSeatFrontExtras: View? = null
    private var btnSteeringHeatOff: TextView? = null
    private var btnSteeringHeatOn: TextView? = null
    private var btnMirrorDefrostOff: TextView? = null
    private var btnMirrorDefrostOn: TextView? = null
    private var tvSeatLeftTitle: TextView? = null
    private var tvSeatRightTitle: TextView? = null
    private var cabinSeatsView: CabinSeatsView? = null
    private var seatLeftHeatBtns: List<TextView> = emptyList()
    private var seatLeftVentBtns: List<TextView> = emptyList()
    private var seatRightHeatBtns: List<TextView> = emptyList()
    private var seatRightVentBtns: List<TextView> = emptyList()

    // Massage Page
    private var subtabMassageFront: TextView? = null
    private var subtabMassageRear: TextView? = null
    private var tvMassageLeftLabel: TextView? = null
    private var tvMassageRightLabel: TextView? = null
    private var ivMassageChairLeft: ImageView? = null
    private var ivMassageChairRight: ImageView? = null
    private var massageLeftLevelBtns: List<TextView> = emptyList()
    private var massageRightLevelBtns: List<TextView> = emptyList()
    private var massageLeftModeMap: Map<Int, View> = emptyMap()
    private var massageRightModeMap: Map<Int, View> = emptyMap()

    // Purifier Page
    private var tvPm25InValue: TextView? = null
    private var tvPm25InLevel: TextView? = null
    private var tvPm25OutValue: TextView? = null
    private var tvPm25OutLevel: TextView? = null
    private var btnPurifierQuick: View? = null
    private var tvPurifierQuickSub: TextView? = null
    private var btnPurifierAuto: View? = null
    private var tvPurifierAutoSub: TextView? = null
    private var btnPurifierAnion: View? = null
    private var tvPurifierAnionSub: TextView? = null
    private var tvAntivirusStatus: TextView? = null
    private var btnPm25Power: TextView? = null
    private var btnPm25TimeCheck: TextView? = null
    private var btnPm25DoorCheck: TextView? = null

    // Settings Page
    private var btnAutoAirEco: TextView? = null
    private var btnAutoAirComfort: TextView? = null
    private var btnAutoWindSmall: TextView? = null
    private var btnAutoWindMedium: TextView? = null
    private var btnAutoWindLarge: TextView? = null
    private var btnBtWindOff: TextView? = null
    private var btnBtWindOn: TextView? = null
    private var btnPauseCycleOff: TextView? = null
    private var btnPauseCycleOn: TextView? = null
    private var btnTunnelCycleOff: TextView? = null
    private var btnTunnelCycleOn: TextView? = null
    private var rearLockTimeBtns: Map<Int, TextView> = emptyMap()
    private var remoteTimeBtns: Map<Int, TextView> = emptyMap()

    private val syncRunnable = object : Runnable {
        override fun run() {
            if (!isShowing) return
            if (System.currentTimeMillis() - lastInteractionTime > AUTO_HIDE_MS) {
                hide()
                return
            }
            syncHardwareState()
            handler.postDelayed(this, SYNC_INTERVAL_MS)
        }
    }

    @SuppressLint("InflateParams")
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

            val themedContext = ContextThemeWrapper(context, R.style.Theme_Hubery_Car)
            floatView = LayoutInflater.from(themedContext).inflate(R.layout.layout_float_ac_window, null)

            acDevice = BYDCoreService.acDevice ?: BYDAutoAcDevice(context.applicationContext)
            settingDevice = BYDCoreService.settingDevice ?: BYDAutoSettingDevice(context.applicationContext)
            pm2p5Device = BYDAutoPM2p5Device(context.applicationContext)

            bindViews(floatView!!)
            setupListeners()
            applyTabSelection(activeTab)

            windowManager?.addView(floatView, layoutParams)
            isShowing = true

            lastInteractionTime = System.currentTimeMillis()
            attachInteractionTracker(floatView!!)

            // 初次展示先渲染默认/当前状态，再尝试读取硬件
            renderHeaderUi(VehicleStateManager.getInstance())
            renderClimateUi()
            renderSeatThermalUi()
            renderMassageUi()
            renderPurifierUi()
            renderSettingsUi()
            lastCommandTime = 0L
            syncHardwareState(forceAll = true)
            handler.removeCallbacks(syncRunnable)
            handler.postDelayed(syncRunnable, SYNC_INTERVAL_MS)

            FileLogger.i(TAG, "Float AC panel added successfully")
        } catch (e: Exception) {
            FileLogger.e(TAG, "Failed to add float AC panel", e)
            clearViewRefs()
        }
    }

    fun hide() {
        if (!isShowing) return
        try {
            handler.removeCallbacks(syncRunnable)
            floatView?.let { windowManager?.removeView(it) }
            FileLogger.i(TAG, "Float AC panel removed")
        } catch (e: Exception) {
            FileLogger.e(TAG, "Failed to remove float AC panel", e)
        } finally {
            clearViewRefs()
            isShowing = false
        }
    }

    fun toggle(context: Context) {
        if (isShowing) hide() else show(context)
    }

    private fun markUserAction() {
        lastInteractionTime = System.currentTimeMillis()
        lastCommandTime = lastInteractionTime
    }

    private fun attachInteractionTracker(view: View) {
        view.setOnTouchListener { _, _ ->
            lastInteractionTime = System.currentTimeMillis()
            false
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                attachInteractionTracker(view.getChildAt(i))
            }
        }
    }

    // ==================== 视图绑定 ====================

    private fun bindViews(root: View) {
        tvHeaderPm25 = root.findViewById(R.id.tv_header_pm25)
        tvHeaderOutTemp = root.findViewById(R.id.tv_header_out_temp)
        tvHeaderAcStatus = root.findViewById(R.id.tv_header_ac_status)

        tabContainers = mapOf(
            MainTab.CLIMATE to root.findViewById(R.id.tab_climate),
            MainTab.SEAT_THERMAL to root.findViewById(R.id.tab_seat_thermal),
            MainTab.MASSAGE to root.findViewById(R.id.tab_massage),
            MainTab.PURIFIER to root.findViewById(R.id.tab_purifier),
            MainTab.SETTINGS to root.findViewById(R.id.tab_settings)
        )
        tabIcons = mapOf(
            MainTab.CLIMATE to root.findViewById(R.id.iv_tab_climate),
            MainTab.SEAT_THERMAL to root.findViewById(R.id.iv_tab_seat_thermal),
            MainTab.MASSAGE to root.findViewById(R.id.iv_tab_massage),
            MainTab.PURIFIER to root.findViewById(R.id.iv_tab_purifier),
            MainTab.SETTINGS to root.findViewById(R.id.iv_tab_settings)
        )
        tabTexts = mapOf(
            MainTab.CLIMATE to root.findViewById(R.id.tv_tab_climate),
            MainTab.SEAT_THERMAL to root.findViewById(R.id.tv_tab_seat_thermal),
            MainTab.MASSAGE to root.findViewById(R.id.tv_tab_massage),
            MainTab.PURIFIER to root.findViewById(R.id.tv_tab_purifier),
            MainTab.SETTINGS to root.findViewById(R.id.tv_tab_settings)
        )
        pageViews = mapOf(
            MainTab.CLIMATE to root.findViewById(R.id.page_climate),
            MainTab.SEAT_THERMAL to root.findViewById(R.id.page_seat_thermal),
            MainTab.MASSAGE to root.findViewById(R.id.page_massage),
            MainTab.PURIFIER to root.findViewById(R.id.page_purifier),
            MainTab.SETTINGS to root.findViewById(R.id.page_settings)
        )

        // Climate
        tvSubtabClimateFront = root.findViewById(R.id.tv_subtab_climate_front)
        indSubtabClimateFront = root.findViewById(R.id.ind_subtab_climate_front)
        tvSubtabClimateRear = root.findViewById(R.id.tv_subtab_climate_rear)
        indSubtabClimateRear = root.findViewById(R.id.ind_subtab_climate_rear)
        llClimateFrontPills = root.findViewById(R.id.ll_climate_front_pills)
        llClimateRearPills = root.findViewById(R.id.ll_climate_rear_pills)

        btnClimateFrontPower = root.findViewById(R.id.btn_climate_front_power)
        tvClimateFrontPower = root.findViewById(R.id.tv_climate_front_power)
        btnClimateFrontAuto = root.findViewById(R.id.btn_climate_front_auto)
        btnClimateFrontAc = root.findViewById(R.id.btn_climate_front_ac)
        btnClimateFrontMax = root.findViewById(R.id.btn_climate_front_max)
        tvClimateFrontMax = root.findViewById(R.id.tv_climate_front_max)
        btnClimateFrontDual = root.findViewById(R.id.btn_climate_front_dual)
        btnClimateFrontDefrost = root.findViewById(R.id.btn_climate_front_defrost)
        tvClimateFrontDefrost = root.findViewById(R.id.tv_climate_front_defrost)
        btnClimateRearDefrost = root.findViewById(R.id.btn_climate_rear_defrost)
        tvClimateRearDefrost = root.findViewById(R.id.tv_climate_rear_defrost)
        btnClimateCycle = root.findViewById(R.id.btn_climate_cycle)
        ivClimateCycle = root.findViewById(R.id.iv_climate_cycle)
        btnClimateVentilation = root.findViewById(R.id.btn_climate_ventilation)

        btnClimateRearPower = root.findViewById(R.id.btn_climate_rear_power)
        tvClimateRearPower = root.findViewById(R.id.tv_climate_rear_power)
        btnClimateRearAuto = root.findViewById(R.id.btn_climate_rear_auto)
        btnClimateRearLock = root.findViewById(R.id.btn_climate_rear_lock)

        tvTempLeftPrev = root.findViewById(R.id.tv_temp_left_prev)
        tvTempLeftCurrent = root.findViewById(R.id.tv_temp_left_current)
        tvTempLeftNext = root.findViewById(R.id.tv_temp_left_next)
        tvTempLeftLabel = root.findViewById(R.id.tv_temp_left_label)
        tvTempRightPrev = root.findViewById(R.id.tv_temp_right_prev)
        tvTempRightCurrent = root.findViewById(R.id.tv_temp_right_current)
        tvTempRightNext = root.findViewById(R.id.tv_temp_right_next)
        tvTempRightLabel = root.findViewById(R.id.tv_temp_right_label)

        acAirflowView = root.findViewById(R.id.ac_airflow_view)
        btnClimateAnion = root.findViewById(R.id.btn_climate_anion)
        btnWindDirDefrost = root.findViewById(R.id.btn_wind_dir_defrost)
        btnWindDirFace = root.findViewById(R.id.btn_wind_dir_face)
        btnWindDirFoot = root.findViewById(R.id.btn_wind_dir_foot)
        windLevelBar = root.findViewById(R.id.wind_level_bar)
        tvWindLevelValue = root.findViewById(R.id.tv_wind_level_value)

        // Seat Thermal
        tvSubtabSeatFront = root.findViewById(R.id.tv_subtab_seat_front)
        indSubtabSeatFront = root.findViewById(R.id.ind_subtab_seat_front)
        tvSubtabSeatRear = root.findViewById(R.id.tv_subtab_seat_rear)
        indSubtabSeatRear = root.findViewById(R.id.ind_subtab_seat_rear)
        llSeatFrontExtras = root.findViewById(R.id.ll_seat_front_extras)
        btnSteeringHeatOff = root.findViewById(R.id.btn_steering_heat_off)
        btnSteeringHeatOn = root.findViewById(R.id.btn_steering_heat_on)
        btnMirrorDefrostOff = root.findViewById(R.id.btn_mirror_defrost_off)
        btnMirrorDefrostOn = root.findViewById(R.id.btn_mirror_defrost_on)
        tvSeatLeftTitle = root.findViewById(R.id.tv_seat_left_title)
        tvSeatRightTitle = root.findViewById(R.id.tv_seat_right_title)
        cabinSeatsView = root.findViewById(R.id.cabin_seats_view)
        seatLeftHeatBtns = listOf(
            root.findViewById(R.id.btn_seat_left_heat_0),
            root.findViewById(R.id.btn_seat_left_heat_1),
            root.findViewById(R.id.btn_seat_left_heat_2)
        )
        seatLeftVentBtns = listOf(
            root.findViewById(R.id.btn_seat_left_vent_0),
            root.findViewById(R.id.btn_seat_left_vent_1),
            root.findViewById(R.id.btn_seat_left_vent_2)
        )
        seatRightHeatBtns = listOf(
            root.findViewById(R.id.btn_seat_right_heat_0),
            root.findViewById(R.id.btn_seat_right_heat_1),
            root.findViewById(R.id.btn_seat_right_heat_2)
        )
        seatRightVentBtns = listOf(
            root.findViewById(R.id.btn_seat_right_vent_0),
            root.findViewById(R.id.btn_seat_right_vent_1),
            root.findViewById(R.id.btn_seat_right_vent_2)
        )

        // Massage
        subtabMassageFront = root.findViewById(R.id.subtab_massage_front)
        subtabMassageRear = root.findViewById(R.id.subtab_massage_rear)
        tvMassageLeftLabel = root.findViewById(R.id.tv_massage_left_label)
        tvMassageRightLabel = root.findViewById(R.id.tv_massage_right_label)
        ivMassageChairLeft = root.findViewById(R.id.iv_massage_chair_left)
        ivMassageChairRight = root.findViewById(R.id.iv_massage_chair_right)
        massageLeftLevelBtns = listOf(
            root.findViewById(R.id.btn_massage_left_lvl_0),
            root.findViewById(R.id.btn_massage_left_lvl_1),
            root.findViewById(R.id.btn_massage_left_lvl_2),
            root.findViewById(R.id.btn_massage_left_lvl_3)
        )
        massageRightLevelBtns = listOf(
            root.findViewById(R.id.btn_massage_right_lvl_0),
            root.findViewById(R.id.btn_massage_right_lvl_1),
            root.findViewById(R.id.btn_massage_right_lvl_2),
            root.findViewById(R.id.btn_massage_right_lvl_3)
        )
        massageLeftModeMap = mapOf(
            BYDAutoSettingDevice.MASSAGE_MODE_SHOULDER to root.findViewById(R.id.btn_massage_left_shoulder),
            BYDAutoSettingDevice.MASSAGE_MODE_WAIST to root.findViewById(R.id.btn_massage_left_waist),
            BYDAutoSettingDevice.MASSAGE_MODE_STRETCH to root.findViewById(R.id.btn_massage_left_stretch),
            BYDAutoSettingDevice.MASSAGE_MODE_PULSE to root.findViewById(R.id.btn_massage_left_pulse),
            BYDAutoSettingDevice.MASSAGE_MODE_WAVE to root.findViewById(R.id.btn_massage_left_wave)
        )
        massageRightModeMap = mapOf(
            BYDAutoSettingDevice.MASSAGE_MODE_SHOULDER to root.findViewById(R.id.btn_massage_right_shoulder),
            BYDAutoSettingDevice.MASSAGE_MODE_WAIST to root.findViewById(R.id.btn_massage_right_waist),
            BYDAutoSettingDevice.MASSAGE_MODE_STRETCH to root.findViewById(R.id.btn_massage_right_stretch),
            BYDAutoSettingDevice.MASSAGE_MODE_PULSE to root.findViewById(R.id.btn_massage_right_pulse),
            BYDAutoSettingDevice.MASSAGE_MODE_WAVE to root.findViewById(R.id.btn_massage_right_wave)
        )

        // Purifier
        tvPm25InValue = root.findViewById(R.id.tv_pm25_in_value)
        tvPm25InLevel = root.findViewById(R.id.tv_pm25_in_level)
        tvPm25OutValue = root.findViewById(R.id.tv_pm25_out_value)
        tvPm25OutLevel = root.findViewById(R.id.tv_pm25_out_level)
        btnPurifierQuick = root.findViewById(R.id.btn_purifier_quick)
        tvPurifierQuickSub = root.findViewById(R.id.tv_purifier_quick_sub)
        btnPurifierAuto = root.findViewById(R.id.btn_purifier_auto)
        tvPurifierAutoSub = root.findViewById(R.id.tv_purifier_auto_sub)
        btnPurifierAnion = root.findViewById(R.id.btn_purifier_anion)
        tvPurifierAnionSub = root.findViewById(R.id.tv_purifier_anion_sub)
        tvAntivirusStatus = root.findViewById(R.id.tv_antivirus_status)
        btnPm25Power = root.findViewById(R.id.btn_pm25_power)
        btnPm25TimeCheck = root.findViewById(R.id.btn_pm25_time_check)
        btnPm25DoorCheck = root.findViewById(R.id.btn_pm25_door_check)

        // Settings
        btnAutoAirEco = root.findViewById(R.id.btn_set_auto_air_eco)
        btnAutoAirComfort = root.findViewById(R.id.btn_set_auto_air_comfort)
        btnAutoWindSmall = root.findViewById(R.id.btn_set_auto_wind_small)
        btnAutoWindMedium = root.findViewById(R.id.btn_set_auto_wind_medium)
        btnAutoWindLarge = root.findViewById(R.id.btn_set_auto_wind_large)
        btnBtWindOff = root.findViewById(R.id.btn_set_bt_wind_off)
        btnBtWindOn = root.findViewById(R.id.btn_set_bt_wind_on)
        btnPauseCycleOff = root.findViewById(R.id.btn_set_pause_cycle_off)
        btnPauseCycleOn = root.findViewById(R.id.btn_set_pause_cycle_on)
        btnTunnelCycleOff = root.findViewById(R.id.btn_set_tunnel_cycle_off)
        btnTunnelCycleOn = root.findViewById(R.id.btn_set_tunnel_cycle_on)
        rearLockTimeBtns = mapOf(
            BYDAutoSettingDevice.REAR_AC_LOCK_TIME_0S to root.findViewById(R.id.btn_set_rear_lock_0),
            BYDAutoSettingDevice.REAR_AC_LOCK_TIME_5S to root.findViewById(R.id.btn_set_rear_lock_5),
            BYDAutoSettingDevice.REAR_AC_LOCK_TIME_8S to root.findViewById(R.id.btn_set_rear_lock_8),
            BYDAutoSettingDevice.REAR_AC_LOCK_TIME_15S to root.findViewById(R.id.btn_set_rear_lock_15)
        )
        remoteTimeBtns = mapOf(
            1 to root.findViewById(R.id.btn_set_remote_time_10),
            2 to root.findViewById(R.id.btn_set_remote_time_15),
            3 to root.findViewById(R.id.btn_set_remote_time_20),
            4 to root.findViewById(R.id.btn_set_remote_time_25),
            5 to root.findViewById(R.id.btn_set_remote_time_30)
        )
    }

    // ==================== 交互监听 ====================

    private fun setupListeners() {
        val root = floatView ?: return

        root.findViewById<View>(R.id.v_scrim)?.setOnClickListener { hide() }
        root.findViewById<View>(R.id.cl_root_layout)?.setOnClickListener { /* 拦截内部点击 */ }
        root.findViewById<View>(R.id.btn_ac_close)?.setOnClickListener { hide() }

        tabContainers.forEach { (tab, view) ->
            view.setOnClickListener {
                lastInteractionTime = System.currentTimeMillis()
                applyTabSelection(tab)
                syncActiveTabOnly()
            }
        }

        setupClimateListeners()
        setupSeatThermalListeners()
        setupMassageListeners()
        setupPurifierListeners()
        setupSettingsListeners()
    }

    private fun setupClimateListeners() {
        val root = floatView ?: return

        root.findViewById<View>(R.id.subtab_climate_front)?.setOnClickListener {
            lastInteractionTime = System.currentTimeMillis()
            if (isClimateRear) {
                isClimateRear = false
                renderClimateUi()
                syncClimateState()
            }
        }
        root.findViewById<View>(R.id.subtab_climate_rear)?.setOnClickListener {
            lastInteractionTime = System.currentTimeMillis()
            if (!isClimateRear) {
                isClimateRear = true
                renderClimateUi()
                syncClimateState()
            }
        }

        // 前排开关
        btnClimateFrontPower?.setOnClickListener {
            markUserAction()
            val state = VehicleStateManager.getInstance()
            val next = if (state.acStartState == BYDAutoAcDevice.AC_POWER_ON) {
                acDevice?.stop()
                BYDAutoAcDevice.AC_POWER_OFF
            } else {
                acDevice?.start()
                BYDAutoAcDevice.AC_POWER_ON
            }
            state.acStartState = next
            renderClimateUi()
        }

        // 前排自动（注意 BYDAutoAcDevice.AC_CTRLMODE_AUTO = 0）
        btnClimateFrontAuto?.setOnClickListener {
            markUserAction()
            val state = VehicleStateManager.getInstance()
            val next = if (state.acControlMode == BYDAutoAcDevice.AC_CTRLMODE_AUTO) {
                BYDAutoAcDevice.AC_CTRLMODE_MANUAL
            } else {
                BYDAutoAcDevice.AC_CTRLMODE_AUTO
            }
            acDevice?.setAcControlMode(next)
            state.acControlMode = next
            renderClimateUi()
        }

        // 前排 A/C 压缩机
        btnClimateFrontAc?.setOnClickListener {
            markUserAction()
            val state = VehicleStateManager.getInstance()
            val next = if (state.acCompressorMode == BYDAutoAcDevice.AC_COMPRESSOR_ON) {
                BYDAutoAcDevice.AC_COMPRESSOR_OFF
            } else {
                BYDAutoAcDevice.AC_COMPRESSOR_ON
            }
            acDevice?.setAcCompressorMode(next)
            state.acCompressorMode = next
            renderClimateUi()
        }

        // 最大制冷
        btnClimateFrontMax?.setOnClickListener {
            markUserAction()
            val state = VehicleStateManager.getInstance()
            val next = if (state.acMaxCooling == BYDAutoAcDevice.AC_MAX_COOLING_ON) {
                BYDAutoAcDevice.AC_MAX_COOLING_OFF
            } else {
                BYDAutoAcDevice.AC_MAX_COOLING_ON
            }
            acDevice?.setAcMaxCoolingState(next)
            state.acMaxCooling = next
            renderClimateUi()
        }

        // 主副驾分控
        btnClimateFrontDual?.setOnClickListener {
            markUserAction()
            val state = VehicleStateManager.getInstance()
            val next = if (state.acTempControlMode == BYDAutoAcDevice.AC_TEMPCTRL_SEPARATE_ON) {
                BYDAutoAcDevice.AC_TEMPCTRL_SEPARATE_OFF
            } else {
                BYDAutoAcDevice.AC_TEMPCTRL_SEPARATE_ON
            }
            acDevice?.setAcTemperatureControlMode(next)
            state.acTempControlMode = next
            if (next == BYDAutoAcDevice.AC_TEMPCTRL_SEPARATE_OFF && state.acDriverTemp > 0) {
                state.acPassengerTemp = state.acDriverTemp
            }
            renderClimateUi()
        }

        // 前除霜
        btnClimateFrontDefrost?.setOnClickListener {
            markUserAction()
            val state = VehicleStateManager.getInstance()
            val next = if (state.acDefrostFront == 1) 0 else 1
            acDevice?.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_FRONT, next)
            state.acDefrostFront = next
            renderClimateUi()
        }

        // 后除霜
        btnClimateRearDefrost?.setOnClickListener {
            markUserAction()
            val state = VehicleStateManager.getInstance()
            val next = if (state.acDefrostRear == 1) 0 else 1
            acDevice?.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_REAR, next)
            state.acDefrostRear = next
            renderClimateUi()
        }

        // 内外循环
        btnClimateCycle?.setOnClickListener {
            markUserAction()
            val state = VehicleStateManager.getInstance()
            val next = if (state.acCycleMode == BYDAutoAcDevice.AC_CYCLEMODE_INLOOP) {
                BYDAutoAcDevice.AC_CYCLEMODE_OUTLOOP
            } else {
                BYDAutoAcDevice.AC_CYCLEMODE_INLOOP
            }
            acDevice?.setAcCycleMode(next)
            state.acCycleMode = next
            renderClimateUi()
        }

        // 通风模式
        btnClimateVentilation?.setOnClickListener {
            markUserAction()
            val state = VehicleStateManager.getInstance()
            val next = if (state.acVentilationState == BYDAutoAcDevice.AC_VENTILATION_ON) {
                BYDAutoAcDevice.AC_VENTILATION_OFF
            } else {
                BYDAutoAcDevice.AC_VENTILATION_ON
            }
            acDevice?.setAcVentilationState(next)
            state.acVentilationState = next
            renderClimateUi()
        }

        // 后排开关
        btnClimateRearPower?.setOnClickListener {
            markUserAction()
            val state = VehicleStateManager.getInstance()
            val next = if (state.rearAcStartState == BYDAutoAcDevice.AC_POWER_ON) {
                acDevice?.stopRearAc()
                BYDAutoAcDevice.AC_POWER_OFF
            } else {
                acDevice?.startRearAc()
                BYDAutoAcDevice.AC_POWER_ON
            }
            state.rearAcStartState = next
            renderClimateUi()
        }

        // 后排自动
        btnClimateRearAuto?.setOnClickListener {
            markUserAction()
            val state = VehicleStateManager.getInstance()
            val next = if (state.rearAcControlMode == BYDAutoAcDevice.AC_CTRLMODE_AUTO) {
                BYDAutoAcDevice.AC_CTRLMODE_MANUAL
            } else {
                BYDAutoAcDevice.AC_CTRLMODE_AUTO
            }
            acDevice?.setRearAcControlMode(next)
            state.rearAcControlMode = next
            renderClimateUi()
        }

        // 后排按键锁
        btnClimateRearLock?.setOnClickListener {
            markUserAction()
            val state = VehicleStateManager.getInstance()
            val currentlyLocked = state.rearAcLockState == BYDAutoAcDevice.AC_REAR_LOCK_ON
            val next = if (currentlyLocked) {
                BYDAutoAcDevice.AC_REAR_LOCK_OFF
            } else {
                BYDAutoAcDevice.AC_REAR_LOCK_ON
            }
            val ret = acDevice?.setRearAcLockState(next) ?: -1
            if (ret < 0) {
                acDevice?.setAcRearPanelLockState(
                    if (currentlyLocked) BYDAutoAcDevice.AC_REAR_PANEL_LOCK_UNLOCKED
                    else BYDAutoAcDevice.AC_REAR_PANEL_LOCK_LOCKED
                )
            }
            state.rearAcLockState = next
            renderClimateUi()
        }

        // 温度控制：点击箭头 / 点击相邻数字 / 上下滑动
        root.findViewById<View>(R.id.btn_temp_left_up)?.setOnClickListener { stepTemperature(isLeft = true, delta = +1) }
        root.findViewById<View>(R.id.tv_temp_left_prev)?.setOnClickListener { stepTemperature(isLeft = true, delta = +1) }
        root.findViewById<View>(R.id.btn_temp_left_down)?.setOnClickListener { stepTemperature(isLeft = true, delta = -1) }
        root.findViewById<View>(R.id.tv_temp_left_next)?.setOnClickListener { stepTemperature(isLeft = true, delta = -1) }

        root.findViewById<View>(R.id.btn_temp_right_up)?.setOnClickListener { stepTemperature(isLeft = false, delta = +1) }
        root.findViewById<View>(R.id.tv_temp_right_prev)?.setOnClickListener { stepTemperature(isLeft = false, delta = +1) }
        root.findViewById<View>(R.id.btn_temp_right_down)?.setOnClickListener { stepTemperature(isLeft = false, delta = -1) }
        root.findViewById<View>(R.id.tv_temp_right_next)?.setOnClickListener { stepTemperature(isLeft = false, delta = -1) }

        attachVerticalTempSwipe(root.findViewById(R.id.ll_temp_left_column), isLeft = true)
        attachVerticalTempSwipe(root.findViewById(R.id.ll_temp_right_column), isLeft = false)

        // 负离子快捷开关
        btnClimateAnion?.setOnClickListener {
            toggleAnion()
        }

        // 风向控制
        btnWindDirDefrost?.setOnClickListener { toggleWindDirection(WindDirectionPart.DEFROST) }
        btnWindDirFace?.setOnClickListener { toggleWindDirection(WindDirectionPart.FACE) }
        btnWindDirFoot?.setOnClickListener { toggleWindDirection(WindDirectionPart.FOOT) }

        // 风量条与加减按钮
        windLevelBar?.onLevelSelected = { level ->
            applyWindLevel(level)
        }
        root.findViewById<View>(R.id.btn_wind_level_down)?.setOnClickListener {
            val state = VehicleStateManager.getInstance()
            val maxLvl = if (isClimateRear) rearMaxWindLevel else 7
            val cur = if (isClimateRear) state.rearAcWindLevel else state.acWindLevel
            val next = (if (cur > 0) cur - 1 else 1).coerceIn(1, maxLvl)
            applyWindLevel(next)
        }
        root.findViewById<View>(R.id.btn_wind_level_up)?.setOnClickListener {
            val state = VehicleStateManager.getInstance()
            val maxLvl = if (isClimateRear) rearMaxWindLevel else 7
            val cur = if (isClimateRear) state.rearAcWindLevel else state.acWindLevel
            val next = (if (cur > 0) cur + 1 else 1).coerceIn(1, maxLvl)
            applyWindLevel(next)
        }
    }

    private fun attachVerticalTempSwipe(column: View?, isLeft: Boolean) {
        column ?: return
        val touchSlop = ViewConfiguration.get(column.context).scaledTouchSlop
        var startY = 0f
        var consumedSwipe = false
        val stepPx = 30f * column.resources.displayMetrics.density

        column.setOnTouchListener { _, event ->
            lastInteractionTime = System.currentTimeMillis()
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startY = event.y
                    consumedSwipe = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dy = startY - event.y
                    if (abs(dy) >= stepPx.coerceAtLeast(touchSlop.toFloat())) {
                        val delta = if (dy > 0f) +1 else -1
                        stepTemperature(isLeft = isLeft, delta = delta)
                        startY = event.y
                        consumedSwipe = true
                        true
                    } else {
                        false
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val wasSwipe = consumedSwipe
                    consumedSwipe = false
                    wasSwipe
                }
                else -> false
            }
        }
    }

    private fun stepTemperature(isLeft: Boolean, delta: Int) {
        markUserAction()
        val state = VehicleStateManager.getInstance()
        if (isClimateRear) {
            val next = AcPanelLogic.stepTemp(state.rearAcTemp, delta)
            acDevice?.setAcTemperature(
                BYDAutoAcDevice.AREA_REAR,
                next,
                BYDAutoAcDevice.SOURCE_APP,
                BYDAutoAcDevice.TEMP_UNIT_C
            )
            state.rearAcTemp = next
        } else if (isLeft) {
            val next = AcPanelLogic.stepTemp(state.acDriverTemp, delta)
            val separate = state.acTempControlMode == BYDAutoAcDevice.AC_TEMPCTRL_SEPARATE_ON
            val area = if (separate) BYDAutoAcDevice.AREA_DRIVER else BYDAutoAcDevice.AREA_MAIN_DEPUTY
            acDevice?.setAcTemperature(area, next, BYDAutoAcDevice.SOURCE_APP, BYDAutoAcDevice.TEMP_UNIT_C)
            state.acDriverTemp = next
            if (!separate) {
                state.acPassengerTemp = next
            }
        } else {
            val next = AcPanelLogic.stepTemp(state.acPassengerTemp, delta)
            acDevice?.setAcTemperature(
                BYDAutoAcDevice.AREA_PASSENGER,
                next,
                BYDAutoAcDevice.SOURCE_APP,
                BYDAutoAcDevice.TEMP_UNIT_C
            )
            state.acPassengerTemp = next
        }
        renderClimateUi()
    }

    private fun toggleWindDirection(part: WindDirectionPart) {
        markUserAction()
        val state = VehicleStateManager.getInstance()
        if (isClimateRear) {
            val next = AcPanelLogic.toggleRearWindDirection(state.rearAcWindMode, part)
            acDevice?.setRearAcWindMode(next)
            state.rearAcWindMode = next
        } else {
            val next = AcPanelLogic.toggleFrontWindDirection(state.acWindMode, part)
            acDevice?.setAcWindMode(next)
            state.acWindMode = next
        }
        renderClimateUi()
    }

    private fun applyWindLevel(level: Int) {
        markUserAction()
        val state = VehicleStateManager.getInstance()
        if (isClimateRear) {
            val clamped = level.coerceIn(1, rearMaxWindLevel)
            acDevice?.setRearAcWindLevel(clamped)
            state.rearAcWindLevel = clamped
        } else {
            val clamped = level.coerceIn(1, 7)
            acDevice?.setAcWindLevel(clamped)
            state.acWindLevel = clamped
        }
        renderClimateUi()
    }

    private fun setupSeatThermalListeners() {
        val root = floatView ?: return

        root.findViewById<View>(R.id.subtab_seat_front)?.setOnClickListener {
            lastInteractionTime = System.currentTimeMillis()
            if (isSeatRear) {
                isSeatRear = false
                renderSeatThermalUi()
                syncSeatThermalState()
            }
        }
        root.findViewById<View>(R.id.subtab_seat_rear)?.setOnClickListener {
            lastInteractionTime = System.currentTimeMillis()
            if (!isSeatRear) {
                isSeatRear = true
                renderSeatThermalUi()
                syncSeatThermalState()
            }
        }

        btnSteeringHeatOff?.setOnClickListener {
            markUserAction()
            settingDevice?.setSteeringWheelHeatingState(BYDAutoSettingDevice.STEERING_HEAT_OFF)
            steeringHeatState = BYDAutoSettingDevice.STEERING_HEAT_OFF
            renderSeatThermalUi()
        }
        btnSteeringHeatOn?.setOnClickListener {
            markUserAction()
            settingDevice?.setSteeringWheelHeatingState(BYDAutoSettingDevice.STEERING_HEAT_ON)
            steeringHeatState = BYDAutoSettingDevice.STEERING_HEAT_ON
            renderSeatThermalUi()
        }

        btnMirrorDefrostOff?.setOnClickListener {
            markUserAction()
            acDevice?.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_REAR, 0)
            VehicleStateManager.getInstance().acDefrostRear = 0
            renderSeatThermalUi()
        }
        btnMirrorDefrostOn?.setOnClickListener {
            markUserAction()
            acDevice?.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_REAR, 1)
            VehicleStateManager.getInstance().acDefrostRear = 1
            renderSeatThermalUi()
        }

        val stateLevels = listOf(
            BYDAutoSettingDevice.SEAT_STATE_OFF,
            BYDAutoSettingDevice.SEAT_STATE_LOW,
            BYDAutoSettingDevice.SEAT_STATE_HIGH
        )
        seatLeftHeatBtns.forEachIndexed { idx, btn ->
            btn.setOnClickListener {
                val area = if (isSeatRear) BYDAutoSettingDevice.SEAT_REAR_LEFT else BYDAutoSettingDevice.SEAT_DRIVER
                setSeatHeat(area, stateLevels[idx])
            }
        }
        seatLeftVentBtns.forEachIndexed { idx, btn ->
            btn.setOnClickListener {
                val area = if (isSeatRear) BYDAutoSettingDevice.SEAT_REAR_LEFT else BYDAutoSettingDevice.SEAT_DRIVER
                setSeatVent(area, stateLevels[idx])
            }
        }
        seatRightHeatBtns.forEachIndexed { idx, btn ->
            btn.setOnClickListener {
                val area = if (isSeatRear) BYDAutoSettingDevice.SEAT_REAR_RIGHT else BYDAutoSettingDevice.SEAT_PASSENGER
                setSeatHeat(area, stateLevels[idx])
            }
        }
        seatRightVentBtns.forEachIndexed { idx, btn ->
            btn.setOnClickListener {
                val area = if (isSeatRear) BYDAutoSettingDevice.SEAT_REAR_RIGHT else BYDAutoSettingDevice.SEAT_PASSENGER
                setSeatVent(area, stateLevels[idx])
            }
        }
    }

    private fun setSeatHeat(area: Int, targetState: Int) {
        markUserAction()
        settingDevice?.setSeatHeatingState(area, targetState)
        VehicleStateManager.getInstance().setSeatHeat(area, targetState)
        renderSeatThermalUi()
    }

    private fun setSeatVent(area: Int, targetState: Int) {
        markUserAction()
        settingDevice?.setSeatVentilatingState(area, targetState)
        VehicleStateManager.getInstance().setSeatVent(area, targetState)
        renderSeatThermalUi()
    }

    private fun setupMassageListeners() {
        subtabMassageFront?.setOnClickListener {
            lastInteractionTime = System.currentTimeMillis()
            if (isMassageRear) {
                isMassageRear = false
                renderMassageUi()
                syncMassageState()
            }
        }
        subtabMassageRear?.setOnClickListener {
            lastInteractionTime = System.currentTimeMillis()
            if (!isMassageRear) {
                isMassageRear = true
                renderMassageUi()
                syncMassageState()
            }
        }

        massageLeftLevelBtns.forEachIndexed { level, btn ->
            btn.setOnClickListener {
                val area = if (isMassageRear) BYDAutoSettingDevice.SEAT_REAR_LEFT else BYDAutoSettingDevice.SEAT_DRIVER
                onMassageLevelSelected(area, level)
            }
        }
        massageRightLevelBtns.forEachIndexed { level, btn ->
            btn.setOnClickListener {
                val area = if (isMassageRear) BYDAutoSettingDevice.SEAT_REAR_RIGHT else BYDAutoSettingDevice.SEAT_PASSENGER
                onMassageLevelSelected(area, level)
            }
        }
        massageLeftModeMap.forEach { (mode, view) ->
            view.setOnClickListener {
                val area = if (isMassageRear) BYDAutoSettingDevice.SEAT_REAR_LEFT else BYDAutoSettingDevice.SEAT_DRIVER
                onMassageModeSelected(area, mode)
            }
        }
        massageRightModeMap.forEach { (mode, view) ->
            view.setOnClickListener {
                val area = if (isMassageRear) BYDAutoSettingDevice.SEAT_REAR_RIGHT else BYDAutoSettingDevice.SEAT_PASSENGER
                onMassageModeSelected(area, mode)
            }
        }
    }

    private fun onMassageLevelSelected(area: Int, targetLevel: Int) {
        markUserAction()
        val curMode = massageModeMap[area] ?: BYDAutoSettingDevice.MASSAGE_MODE_CLOSE
        val (nextMode, nextLevel) = AcPanelLogic.nextMassageOnLevelClick(curMode, targetLevel)
        if (nextMode != curMode) {
            settingDevice?.setMassageMode(area, nextMode)
        }
        settingDevice?.setMassageLevel(area, nextLevel)
        massageModeMap[area] = nextMode
        massageLevelMap[area] = nextLevel
        renderMassageUi()
    }

    private fun onMassageModeSelected(area: Int, targetMode: Int) {
        markUserAction()
        val curLevel = massageLevelMap[area] ?: BYDAutoSettingDevice.MASSAGE_LEVEL_OFF
        val (nextMode, nextLevel) = AcPanelLogic.nextMassageOnModeClick(curLevel, targetMode)
        settingDevice?.setMassageMode(area, nextMode)
        if (nextLevel != curLevel) {
            settingDevice?.setMassageLevel(area, nextLevel)
        }
        massageModeMap[area] = nextMode
        massageLevelMap[area] = nextLevel
        renderMassageUi()
    }

    private fun setupPurifierListeners() {
        floatView?.findViewById<View>(R.id.btn_pm25_sync)?.setOnClickListener {
            lastInteractionTime = System.currentTimeMillis()
            pm2p5Device?.syncPM2p5AllStatus()
            syncHeaderAndPurifierMetrics()
            renderPurifierUi()
        }

        btnPurifierQuick?.setOnClickListener {
            markUserAction()
            val next = if (quickCleanState == BYDAutoAcDevice.QUICK_CLEAN_OPEN) {
                BYDAutoAcDevice.QUICK_CLEAN_CLOSE
            } else {
                BYDAutoAcDevice.QUICK_CLEAN_OPEN
            }
            acDevice?.setQuickCleanAirState(next)
            quickCleanState = next
            renderPurifierUi()
        }

        btnPurifierAuto?.setOnClickListener {
            markUserAction()
            val next = if (autoCleanState == BYDAutoAcDevice.AUTO_CLEAN_AIR_ON) {
                BYDAutoAcDevice.AUTO_CLEAN_AIR_OFF
            } else {
                BYDAutoAcDevice.AUTO_CLEAN_AIR_ON
            }
            acDevice?.setAutoCleanAirState(next)
            autoCleanState = next
            renderPurifierUi()
        }

        btnPurifierAnion?.setOnClickListener {
            toggleAnion()
        }

        btnPm25Power?.setOnClickListener {
            markUserAction()
            val next = if (pm25PowerState == 1) 0 else 1
            settingDevice?.setPM25Power(next)
            pm25PowerState = next
            renderPurifierUi()
        }

        btnPm25TimeCheck?.setOnClickListener {
            markUserAction()
            val next = if (pm25TimeCheckState == 1) 0 else 1
            settingDevice?.setPM25TimeCheck(next)
            pm25TimeCheckState = next
            renderPurifierUi()
        }

        btnPm25DoorCheck?.setOnClickListener {
            markUserAction()
            val next = if (pm25DoorCheckState == 1) 0 else 1
            settingDevice?.setPM25SwitchCheck(next)
            pm25DoorCheckState = next
            renderPurifierUi()
        }
    }

    private fun toggleAnion() {
        markUserAction()
        val next = if (anionState == BYDAutoPM2p5Device.STATE_OPEN) {
            BYDAutoPM2p5Device.STATE_CLOSE
        } else {
            BYDAutoPM2p5Device.STATE_OPEN
        }
        pm2p5Device?.setPM2p5AnionDetectState(next)
        anionState = next
        renderClimateUi()
        renderPurifierUi()
    }

    private fun setupSettingsListeners() {
        btnAutoAirEco?.setOnClickListener {
            markUserAction()
            settingDevice?.setACAutoAir(BYDAutoSettingDevice.AC_AUTO_AIR_ECONOMY)
            autoAirMode = BYDAutoSettingDevice.AC_AUTO_AIR_ECONOMY
            renderSettingsUi()
        }
        btnAutoAirComfort?.setOnClickListener {
            markUserAction()
            settingDevice?.setACAutoAir(BYDAutoSettingDevice.AC_AUTO_AIR_COMFORT)
            autoAirMode = BYDAutoSettingDevice.AC_AUTO_AIR_COMFORT
            renderSettingsUi()
        }

        btnAutoWindSmall?.setOnClickListener {
            markUserAction()
            settingDevice?.setACAutoWindLevel(BYDAutoSettingDevice.AC_AUTO_WIND_SMALL)
            autoWindLevel = BYDAutoSettingDevice.AC_AUTO_WIND_SMALL
            renderSettingsUi()
        }
        btnAutoWindMedium?.setOnClickListener {
            markUserAction()
            settingDevice?.setACAutoWindLevel(BYDAutoSettingDevice.AC_AUTO_WIND_MEDIUM)
            autoWindLevel = BYDAutoSettingDevice.AC_AUTO_WIND_MEDIUM
            renderSettingsUi()
        }
        btnAutoWindLarge?.setOnClickListener {
            markUserAction()
            settingDevice?.setACAutoWindLevel(BYDAutoSettingDevice.AC_AUTO_WIND_LARGE)
            autoWindLevel = BYDAutoSettingDevice.AC_AUTO_WIND_LARGE
            renderSettingsUi()
        }

        btnBtWindOff?.setOnClickListener {
            markUserAction()
            settingDevice?.setACBTWind(0)
            btWindState = 0
            renderSettingsUi()
        }
        btnBtWindOn?.setOnClickListener {
            markUserAction()
            settingDevice?.setACBTWind(1)
            btWindState = 1
            renderSettingsUi()
        }

        btnPauseCycleOff?.setOnClickListener {
            markUserAction()
            settingDevice?.setACPauseCycle(0)
            pauseCycleState = 0
            renderSettingsUi()
        }
        btnPauseCycleOn?.setOnClickListener {
            markUserAction()
            settingDevice?.setACPauseCycle(1)
            pauseCycleState = 1
            renderSettingsUi()
        }

        btnTunnelCycleOff?.setOnClickListener {
            markUserAction()
            settingDevice?.setACTunnelCycle(0)
            tunnelCycleState = 0
            renderSettingsUi()
        }
        btnTunnelCycleOn?.setOnClickListener {
            markUserAction()
            settingDevice?.setACTunnelCycle(1)
            tunnelCycleState = 1
            renderSettingsUi()
        }

        rearLockTimeBtns.forEach { (option, btn) ->
            btn.setOnClickListener {
                markUserAction()
                settingDevice?.setRearAcPanelAutoLockTime(option)
                rearPanelLockTime = option
                renderSettingsUi()
            }
        }

        remoteTimeBtns.forEach { (option, btn) ->
            btn.setOnClickListener {
                markUserAction()
                acDevice?.setAcRemoteCtrlTime(option)
                remoteCtrlTime = option
                renderSettingsUi()
            }
        }
    }

    // ==================== 硬件状态同步 ====================

    private fun syncHardwareState(forceAll: Boolean = false) {
        if (!forceAll && System.currentTimeMillis() - lastCommandTime < COMMAND_COOLDOWN_MS) {
            return
        }
        try {
            val ac = acDevice ?: return
            val state = VehicleStateManager.getInstance()

            if (!ac.isAvailable) {
                renderHeaderUi(state)
                return
            }

            val dTemp = ac.getTemprature(BYDAutoAcDevice.AREA_DRIVER)
            val fan = ac.getAcWindLevel()
            if (dTemp == -1 && fan == -1) {
                floatView?.context?.applicationContext?.let { appCtx ->
                    ac.reconnect(appCtx)
                    settingDevice?.reconnect(appCtx)
                    pm2p5Device?.reconnect(appCtx)
                }
                return
            }

            syncHeaderAndPurifierMetrics(state)

            if (forceAll) {
                syncClimateState()
                syncSeatThermalState()
                syncMassageState()
                syncPurifierState()
                syncSettingsState()
            } else {
                syncActiveTabOnly()
            }
        } catch (e: Exception) {
            FileLogger.e(TAG, "Error syncing AC panel hardware state", e)
        }
    }

    private fun syncActiveTabOnly() {
        when (activeTab) {
            MainTab.CLIMATE -> syncClimateState()
            MainTab.SEAT_THERMAL -> syncSeatThermalState()
            MainTab.MASSAGE -> syncMassageState()
            MainTab.PURIFIER -> syncPurifierState()
            MainTab.SETTINGS -> syncSettingsState()
        }
    }

    private fun syncHeaderAndPurifierMetrics(state: VehicleStateManager = VehicleStateManager.getInstance()) {
        val ac = acDevice
        if (ac != null && ac.isAvailable) {
            state.acStartState = ac.getAcStartState()
            state.acOutTemp = ac.getTemprature(BYDAutoAcDevice.AREA_OUT)
        }
        val pm = pm2p5Device
        if (pm != null && pm.isAvailable) {
            pm.getPM2p5Value()?.let { values ->
                if (values.isNotEmpty()) pm25InValue = values[0]
                if (values.size > 1) pm25OutValue = values[1]
            }
            pm.getPM2p5Level()?.let { levels ->
                if (levels.isNotEmpty()) pm25InLevel = levels[0]
                if (levels.size > 1) pm25OutLevel = levels[1]
            }
            val anion = pm.getPM2p5AnionState()
            if (anion == BYDAutoPM2p5Device.STATE_OPEN || anion == BYDAutoPM2p5Device.STATE_CLOSE) {
                anionState = anion
            }
        }
        renderHeaderUi(state)
    }

    private fun syncClimateState() {
        val ac = acDevice ?: return
        val state = VehicleStateManager.getInstance()
        if (ac.isAvailable) {
            state.acStartState = ac.getAcStartState()
            state.acControlMode = ac.getAcControlMode()
            state.acCompressorMode = ac.getAcCompressorMode()
            state.acMaxCooling = ac.getAcMaxCoolingState()
            state.acTempControlMode = ac.getAcTemperatureControlMode()
            state.acDefrostFront = ac.getAcDefrostState(BYDAutoAcDevice.AC_DEFROST_FRONT)
            state.acDefrostRear = ac.getAcDefrostState(BYDAutoAcDevice.AC_DEFROST_REAR)
            state.acCycleMode = ac.getAcCycleMode()
            state.acVentilationState = ac.getAcVentilationState()
            state.acWindMode = ac.getAcWindMode()
            state.acWindLevel = ac.getAcWindLevel()
            state.acDriverTemp = ac.getTemprature(BYDAutoAcDevice.AREA_DRIVER)
            state.acPassengerTemp = ac.getTemprature(BYDAutoAcDevice.AREA_PASSENGER)

            state.rearAcStartState = ac.getRearAcStartState()
            state.rearAcControlMode = ac.getRearAcControlMode()
            state.rearAcWindLevel = ac.getRearAcWindLevel()
            state.rearAcWindMode = ac.getRearAcWindMode()
            state.rearAcTemp = ac.getTemprature(BYDAutoAcDevice.AREA_REAR)
            rearMaxWindLevel = AcPanelLogic.resolveRearMaxWindLevel(ac.getRearAcMaxWindLevel())

            val lock = ac.getRearAcLockState()
            state.rearAcLockState = if (lock == 0 || lock == 1) {
                lock
            } else {
                when (ac.getAcRearPanelLockState()) {
                    BYDAutoAcDevice.AC_REAR_PANEL_LOCK_LOCKED -> BYDAutoAcDevice.AC_REAR_LOCK_ON
                    else -> BYDAutoAcDevice.AC_REAR_LOCK_OFF
                }
            }
        }
        renderClimateUi()
    }

    private fun syncSeatThermalState() {
        val setting = settingDevice
        val ac = acDevice
        val state = VehicleStateManager.getInstance()
        if (ac != null && ac.isAvailable) {
            state.acDefrostRear = ac.getAcDefrostState(BYDAutoAcDevice.AC_DEFROST_REAR)
        }
        if (setting != null && setting.isAvailable) {
            val steer = setting.getSteeringWheelHeatingState()
            if (steer == BYDAutoSettingDevice.STEERING_HEAT_OFF || steer == BYDAutoSettingDevice.STEERING_HEAT_ON) {
                steeringHeatState = steer
            }
            val areas = listOf(
                BYDAutoSettingDevice.SEAT_DRIVER,
                BYDAutoSettingDevice.SEAT_PASSENGER,
                BYDAutoSettingDevice.SEAT_REAR_LEFT,
                BYDAutoSettingDevice.SEAT_REAR_RIGHT
            )
            for (area in areas) {
                val vent = setting.getSeatVentilatingState(area)
                if (vent in BYDAutoSettingDevice.SEAT_STATE_OFF..BYDAutoSettingDevice.SEAT_STATE_HIGH) {
                    state.setSeatVent(area, vent)
                }
                val heat = setting.getSeatHeatingState(area)
                if (AcPanelLogic.shouldAcceptSeatHeatReadback(state.getSeatHeat(area), heat)) {
                    state.setSeatHeat(area, heat)
                }
            }
        }
        renderSeatThermalUi()
    }

    private fun syncMassageState() {
        val setting = settingDevice
        if (setting != null && setting.isAvailable) {
            val areas = if (isMassageRear) {
                listOf(BYDAutoSettingDevice.SEAT_REAR_LEFT, BYDAutoSettingDevice.SEAT_REAR_RIGHT)
            } else {
                listOf(BYDAutoSettingDevice.SEAT_DRIVER, BYDAutoSettingDevice.SEAT_PASSENGER)
            }
            for (area in areas) {
                val lvl = setting.getMassageLevel(area)
                if (lvl in BYDAutoSettingDevice.MASSAGE_LEVEL_OFF..BYDAutoSettingDevice.MASSAGE_LEVEL_3) {
                    massageLevelMap[area] = lvl
                }
                val mode = setting.getMassageMode(area)
                if (mode in BYDAutoSettingDevice.MASSAGE_MODE_CLOSE..BYDAutoSettingDevice.MASSAGE_MODE_SHOULDER) {
                    massageModeMap[area] = mode
                }
            }
        }
        renderMassageUi()
    }

    private fun syncPurifierState() {
        val ac = acDevice
        val setting = settingDevice
        if (ac != null && ac.isAvailable) {
            val q = ac.getQuickCleanAirState()
            if (q >= 0) quickCleanState = q
            val a = ac.getAutoCleanAirState()
            if (a >= 0) autoCleanState = a
            antivirusState = ac.getHighTempAntivirusState()
            antivirusCountdown = ac.getHighTempAntivirusCountDown()
        }
        if (setting != null && setting.isAvailable) {
            val p = setting.getPM25Power()
            if (p == 0 || p == 1) pm25PowerState = p
            val t = setting.getPM25TimeCheck()
            if (t == 0 || t == 1) pm25TimeCheckState = t
            val d = setting.getPM25SwitchCheck()
            if (d == 0 || d == 1) pm25DoorCheckState = d
        }
        renderPurifierUi()
    }

    private fun syncSettingsState() {
        val setting = settingDevice
        val ac = acDevice
        if (setting != null && setting.isAvailable) {
            val air = setting.getACAutoAir()
            if (air in 1..2) autoAirMode = air
            val wind = setting.getACAutoWindLevel()
            if (wind in 1..3) autoWindLevel = wind
            val bt = setting.getACBTWind()
            if (bt == 0 || bt == 1) btWindState = bt
            val pause = setting.getACPauseCycle()
            if (pause == 0 || pause == 1) pauseCycleState = pause
            val tunnel = setting.getACTunnelCycle()
            if (tunnel == 0 || tunnel == 1) tunnelCycleState = tunnel
            val lockTime = setting.getRearAcPanelAutoLockTime()
            if (lockTime in 1..4) rearPanelLockTime = lockTime
        }
        if (ac != null && ac.isAvailable) {
            val rTime = ac.getAcRemoteCtrlTime()
            if (rTime in 1..5) remoteCtrlTime = rTime
        }
        renderSettingsUi()
    }

    // ==================== UI 渲染 ====================

    private fun applyTabSelection(selected: MainTab) {
        activeTab = selected
        MainTab.values().forEach { tab ->
            val isSel = tab == selected
            pageViews[tab]?.visibility = if (isSel) View.VISIBLE else View.GONE
            tabContainers[tab]?.setBackgroundResource(if (isSel) R.drawable.bg_ac_sidebar_item_selected else 0)
            tabTexts[tab]?.setTextColor(if (isSel) COLOR_TEXT_ACCENT else COLOR_TEXT_MUTED)
            tabIcons[tab]?.setColorFilter(if (isSel) COLOR_TEXT_ACCENT else COLOR_TEXT_MUTED)
        }
    }

    private fun renderHeaderUi(state: VehicleStateManager) {
        val inText = if (pm25InValue >= 0) pm25InValue.toString() else "--"
        val outText = if (pm25OutValue >= 0) pm25OutValue.toString() else "--"
        tvHeaderPm25?.text = "PM2.5 车内 $inText · 车外 $outText"

        val outTemp = state.acOutTemp
        val validOutTemp = (acDevice?.isAvailable == true) && outTemp in -40..60
        tvHeaderOutTemp?.text = if (validOutTemp) "车外温度 ${outTemp}°C" else "车外温度 --°C"

        val acOn = state.acStartState == BYDAutoAcDevice.AC_POWER_ON
        tvHeaderAcStatus?.text = if (acOn) "前排空调运行中" else "空调已关闭"
        tvHeaderAcStatus?.setBackgroundResource(if (acOn) R.drawable.bg_ac_pill_on else R.drawable.bg_ac_pill_off)
        tvHeaderAcStatus?.setTextColor(if (acOn) COLOR_TEXT_ACTIVE else COLOR_TEXT_MUTED)
    }

    private fun renderClimateUi() {
        val state = VehicleStateManager.getInstance()
        renderHeaderUi(state)

        // 子页签样式
        tvSubtabClimateFront?.setTextColor(if (!isClimateRear) COLOR_TEXT_ACTIVE else COLOR_TEXT_MUTED)
        indSubtabClimateFront?.visibility = if (!isClimateRear) View.VISIBLE else View.INVISIBLE
        tvSubtabClimateRear?.setTextColor(if (isClimateRear) COLOR_TEXT_ACTIVE else COLOR_TEXT_MUTED)
        indSubtabClimateRear?.visibility = if (isClimateRear) View.VISIBLE else View.INVISIBLE

        llClimateFrontPills?.visibility = if (!isClimateRear) View.VISIBLE else View.GONE
        llClimateRearPills?.visibility = if (isClimateRear) View.VISIBLE else View.GONE

        if (!isClimateRear) {
            val frontOn = state.acStartState == BYDAutoAcDevice.AC_POWER_ON
            btnClimateFrontPower?.setBackgroundResource(if (frontOn) R.drawable.bg_ac_pill_on else R.drawable.bg_ac_pill_off)
            tvClimateFrontPower?.text = if (frontOn) "开" else "关"
            tvClimateFrontPower?.setTextColor(if (frontOn) COLOR_TEXT_ACTIVE else COLOR_TEXT_NORMAL)

            val autoOn = state.acControlMode == BYDAutoAcDevice.AC_CTRLMODE_AUTO
            stylePillText(btnClimateFrontAuto, autoOn)

            val compOn = state.acCompressorMode == BYDAutoAcDevice.AC_COMPRESSOR_ON
            stylePillText(btnClimateFrontAc, compOn)

            val maxOn = state.acMaxCooling == BYDAutoAcDevice.AC_MAX_COOLING_ON
            btnClimateFrontMax?.setBackgroundResource(if (maxOn) R.drawable.bg_ac_pill_on else R.drawable.bg_ac_pill_off)
            tvClimateFrontMax?.setTextColor(if (maxOn) COLOR_TEXT_ACTIVE else COLOR_TEXT_NORMAL)

            val dualOn = state.acTempControlMode == BYDAutoAcDevice.AC_TEMPCTRL_SEPARATE_ON
            stylePillText(btnClimateFrontDual, dualOn)

            val fDefrost = state.acDefrostFront == 1
            btnClimateFrontDefrost?.setBackgroundResource(if (fDefrost) R.drawable.bg_ac_pill_on else R.drawable.bg_ac_pill_off)
            tvClimateFrontDefrost?.setTextColor(if (fDefrost) COLOR_TEXT_ACTIVE else COLOR_TEXT_NORMAL)

            val rDefrost = state.acDefrostRear == 1
            btnClimateRearDefrost?.setBackgroundResource(if (rDefrost) R.drawable.bg_ac_pill_on else R.drawable.bg_ac_pill_off)
            tvClimateRearDefrost?.setTextColor(if (rDefrost) COLOR_TEXT_ACTIVE else COLOR_TEXT_NORMAL)

            val inLoop = state.acCycleMode == BYDAutoAcDevice.AC_CYCLEMODE_INLOOP
            btnClimateCycle?.setBackgroundResource(if (inLoop) R.drawable.bg_ac_pill_on else R.drawable.bg_ac_pill_off)
            ivClimateCycle?.setImageResource(if (inLoop) R.drawable.ic_ac_cycle_in else R.drawable.ic_ac_cycle_out)

            val ventOn = state.acVentilationState == BYDAutoAcDevice.AC_VENTILATION_ON
            stylePillText(btnClimateVentilation, ventOn)

            // 温区
            renderTempColumn(
                temp = state.acDriverTemp,
                prevTv = tvTempLeftPrev,
                curTv = tvTempLeftCurrent,
                nextTv = tvTempLeftNext,
                labelTv = tvTempLeftLabel,
                label = "主驾"
            )
            renderTempColumn(
                temp = state.acPassengerTemp,
                prevTv = tvTempRightPrev,
                curTv = tvTempRightCurrent,
                nextTv = tvTempRightNext,
                labelTv = tvTempRightLabel,
                label = "副驾"
            )

            // 负离子与吹风示意图
            btnClimateAnion?.visibility = View.VISIBLE
            val anionOn = anionState == BYDAutoPM2p5Device.STATE_OPEN
            btnClimateAnion?.setBackgroundResource(if (anionOn) R.drawable.bg_ac_circle_on else R.drawable.bg_ac_circle_off)
            btnClimateAnion?.setTextColor(if (anionOn) COLOR_TEXT_ACTIVE else COLOR_TEXT_NORMAL)

            val dirs = AcPanelLogic.decodeWindMode(state.acWindMode)
            btnWindDirDefrost?.visibility = View.VISIBLE
            btnWindDirDefrost?.setBackgroundResource(if (dirs.defrost) R.drawable.bg_ac_circle_on else R.drawable.bg_ac_circle_off)
            btnWindDirFace?.setBackgroundResource(if (dirs.face) R.drawable.bg_ac_circle_on else R.drawable.bg_ac_circle_off)
            btnWindDirFoot?.setBackgroundResource(if (dirs.foot) R.drawable.bg_ac_circle_on else R.drawable.bg_ac_circle_off)

            acAirflowView?.apply {
                isAcOn = frontOn
                isRearMode = false
                windDefrost = dirs.defrost
                windFace = dirs.face
                windFoot = dirs.foot
            }

            // 风量
            val fan = state.acWindLevel.coerceIn(0, 7)
            windLevelBar?.maxLevel = 7
            windLevelBar?.level = fan
            tvWindLevelValue?.text = if (state.acWindLevel > 0) "${state.acWindLevel}档" else "--档"
        } else {
            val rearOn = state.rearAcStartState == BYDAutoAcDevice.AC_POWER_ON
            btnClimateRearPower?.setBackgroundResource(if (rearOn) R.drawable.bg_ac_pill_on else R.drawable.bg_ac_pill_off)
            tvClimateRearPower?.text = if (rearOn) "开" else "关"
            tvClimateRearPower?.setTextColor(if (rearOn) COLOR_TEXT_ACTIVE else COLOR_TEXT_NORMAL)

            val rearAuto = state.rearAcControlMode == BYDAutoAcDevice.AC_CTRLMODE_AUTO
            stylePillText(btnClimateRearAuto, rearAuto)

            val rearLocked = state.rearAcLockState == BYDAutoAcDevice.AC_REAR_LOCK_ON
            stylePillText(btnClimateRearLock, rearLocked)

            renderTempColumn(
                temp = state.rearAcTemp,
                prevTv = tvTempLeftPrev,
                curTv = tvTempLeftCurrent,
                nextTv = tvTempLeftNext,
                labelTv = tvTempLeftLabel,
                label = "后排左"
            )
            renderTempColumn(
                temp = state.rearAcTemp,
                prevTv = tvTempRightPrev,
                curTv = tvTempRightCurrent,
                nextTv = tvTempRightNext,
                labelTv = tvTempRightLabel,
                label = "后排右"
            )

            btnClimateAnion?.visibility = View.GONE
            btnWindDirDefrost?.visibility = View.GONE

            val dirs = AcPanelLogic.decodeWindMode(state.rearAcWindMode)
            btnWindDirFace?.setBackgroundResource(if (dirs.face) R.drawable.bg_ac_circle_on else R.drawable.bg_ac_circle_off)
            btnWindDirFoot?.setBackgroundResource(if (dirs.foot) R.drawable.bg_ac_circle_on else R.drawable.bg_ac_circle_off)

            acAirflowView?.apply {
                isAcOn = rearOn
                isRearMode = true
                windDefrost = false
                windFace = dirs.face
                windFoot = dirs.foot
            }

            val rFan = state.rearAcWindLevel.coerceIn(0, rearMaxWindLevel)
            windLevelBar?.maxLevel = rearMaxWindLevel
            windLevelBar?.level = rFan
            tvWindLevelValue?.text = if (state.rearAcWindLevel > 0) "${state.rearAcWindLevel}档" else "--档"
        }
    }

    private fun renderTempColumn(
        temp: Int,
        prevTv: TextView?,
        curTv: TextView?,
        nextTv: TextView?,
        labelTv: TextView?,
        label: String
    ) {
        curTv?.text = AcPanelLogic.formatTempMain(temp)
        prevTv?.text = AcPanelLogic.formatTempNeighbor(temp, +1)
        nextTv?.text = AcPanelLogic.formatTempNeighbor(temp, -1)
        labelTv?.text = label
    }

    private fun renderSeatThermalUi() {
        val state = VehicleStateManager.getInstance()

        tvSubtabSeatFront?.setTextColor(if (!isSeatRear) COLOR_TEXT_ACTIVE else COLOR_TEXT_MUTED)
        indSubtabSeatFront?.visibility = if (!isSeatRear) View.VISIBLE else View.INVISIBLE
        tvSubtabSeatRear?.setTextColor(if (isSeatRear) COLOR_TEXT_ACTIVE else COLOR_TEXT_MUTED)
        indSubtabSeatRear?.visibility = if (isSeatRear) View.VISIBLE else View.INVISIBLE

        llSeatFrontExtras?.visibility = if (!isSeatRear) View.VISIBLE else View.GONE

        if (!isSeatRear) {
            val steerOn = steeringHeatState == BYDAutoSettingDevice.STEERING_HEAT_ON
            styleSegmentChoice(btnSteeringHeatOff, !steerOn, R.drawable.bg_ac_segment_off_selected)
            styleSegmentChoice(btnSteeringHeatOn, steerOn, R.drawable.bg_ac_pill_heat_on)

            val mirrorOn = state.acDefrostRear == 1
            styleSegmentChoice(btnMirrorDefrostOff, !mirrorOn, R.drawable.bg_ac_segment_off_selected)
            styleSegmentChoice(btnMirrorDefrostOn, mirrorOn, R.drawable.bg_ac_pill_heat_on)
        }

        val leftArea = if (isSeatRear) BYDAutoSettingDevice.SEAT_REAR_LEFT else BYDAutoSettingDevice.SEAT_DRIVER
        val rightArea = if (isSeatRear) BYDAutoSettingDevice.SEAT_REAR_RIGHT else BYDAutoSettingDevice.SEAT_PASSENGER

        tvSeatLeftTitle?.text = if (isSeatRear) "后排左座椅" else "主驾座椅"
        tvSeatRightTitle?.text = if (isSeatRear) "后排右座椅" else "副驾座椅"

        renderThreeLevelSegment(seatLeftHeatBtns, state.getSeatHeat(leftArea), R.drawable.bg_ac_pill_heat_on)
        renderThreeLevelSegment(seatLeftVentBtns, state.getSeatVent(leftArea), R.drawable.bg_ac_pill_on)
        renderThreeLevelSegment(seatRightHeatBtns, state.getSeatHeat(rightArea), R.drawable.bg_ac_pill_heat_on)
        renderThreeLevelSegment(seatRightVentBtns, state.getSeatVent(rightArea), R.drawable.bg_ac_pill_on)

        cabinSeatsView?.apply {
            isRearRow = isSeatRear
            driverHeat = state.seatHeatDriver
            driverVent = state.seatVentDriver
            passengerHeat = state.seatHeatPassenger
            passengerVent = state.seatVentPassenger
            rearLeftHeat = state.seatHeatRearLeft
            rearLeftVent = state.seatVentRearLeft
            rearRightHeat = state.seatHeatRearRight
            rearRightVent = state.seatVentRearRight
        }
    }

    private fun renderMassageUi() {
        subtabMassageFront?.setBackgroundResource(if (!isMassageRear) R.drawable.bg_ac_pill_on else 0)
        subtabMassageFront?.setTextColor(if (!isMassageRear) COLOR_TEXT_ACTIVE else COLOR_TEXT_MUTED)
        subtabMassageRear?.setBackgroundResource(if (isMassageRear) R.drawable.bg_ac_pill_on else 0)
        subtabMassageRear?.setTextColor(if (isMassageRear) COLOR_TEXT_ACTIVE else COLOR_TEXT_MUTED)

        val leftArea = if (isMassageRear) BYDAutoSettingDevice.SEAT_REAR_LEFT else BYDAutoSettingDevice.SEAT_DRIVER
        val rightArea = if (isMassageRear) BYDAutoSettingDevice.SEAT_REAR_RIGHT else BYDAutoSettingDevice.SEAT_PASSENGER

        tvMassageLeftLabel?.text = if (isMassageRear) "后排左座椅" else "主驾座椅"
        tvMassageRightLabel?.text = if (isMassageRear) "后排右座椅" else "副驾座椅"

        val leftLvl = massageLevelMap[leftArea] ?: 0
        val leftMode = massageModeMap[leftArea] ?: BYDAutoSettingDevice.MASSAGE_MODE_CLOSE
        val rightLvl = massageLevelMap[rightArea] ?: 0
        val rightMode = massageModeMap[rightArea] ?: BYDAutoSettingDevice.MASSAGE_MODE_CLOSE

        massageLeftLevelBtns.forEachIndexed { idx, tv ->
            val active = idx == leftLvl
            val bg = if (idx == 0) R.drawable.bg_ac_segment_off_selected else R.drawable.bg_ac_pill_on
            tv.setBackgroundResource(if (active) bg else 0)
            tv.setTextColor(if (active) COLOR_TEXT_ACTIVE else COLOR_TEXT_MUTED)
        }
        massageRightLevelBtns.forEachIndexed { idx, tv ->
            val active = idx == rightLvl
            val bg = if (idx == 0) R.drawable.bg_ac_segment_off_selected else R.drawable.bg_ac_pill_on
            tv.setBackgroundResource(if (active) bg else 0)
            tv.setTextColor(if (active) COLOR_TEXT_ACTIVE else COLOR_TEXT_MUTED)
        }

        massageLeftModeMap.forEach { (mode, v) ->
            val active = leftLvl > 0 && leftMode == mode
            v.setBackgroundResource(if (active) R.drawable.bg_ac_pill_on else R.drawable.bg_ac_pill_off)
        }
        massageRightModeMap.forEach { (mode, v) ->
            val active = rightLvl > 0 && rightMode == mode
            v.setBackgroundResource(if (active) R.drawable.bg_ac_pill_on else R.drawable.bg_ac_pill_off)
        }

        ivMassageChairLeft?.setColorFilter(if (leftLvl > 0) COLOR_CHAIR_ACTIVE else COLOR_CHAIR_INACTIVE)
        ivMassageChairRight?.setColorFilter(if (rightLvl > 0) COLOR_CHAIR_ACTIVE else COLOR_CHAIR_INACTIVE)
    }

    private fun renderPurifierUi() {
        tvPm25InValue?.text = if (pm25InValue >= 0) pm25InValue.toString() else "--"
        tvPm25InLevel?.text = AcPanelLogic.pm25QualityText(pm25InLevel, pm25InValue)
        tvPm25InLevel?.setTextColor(AcPanelLogic.pm25QualityColor(pm25InLevel, pm25InValue))

        tvPm25OutValue?.text = if (pm25OutValue >= 0) pm25OutValue.toString() else "--"
        tvPm25OutLevel?.text = AcPanelLogic.pm25QualityText(pm25OutLevel, pm25OutValue)
        tvPm25OutLevel?.setTextColor(AcPanelLogic.pm25QualityColor(pm25OutLevel, pm25OutValue))

        val quickOn = quickCleanState == BYDAutoAcDevice.QUICK_CLEAN_OPEN ||
            quickCleanState == BYDAutoAcDevice.GET_QUICK_CLEAN_BEGIN
        btnPurifierQuick?.setBackgroundResource(if (quickOn) R.drawable.bg_ac_pill_green_on else R.drawable.bg_ac_pill_off)
        tvPurifierQuickSub?.text = if (quickOn) "正在急速净化" else "已关闭"
        tvPurifierQuickSub?.setTextColor(if (quickOn) COLOR_TEXT_ACTIVE else COLOR_TEXT_MUTED)

        val autoOn = autoCleanState == BYDAutoAcDevice.AUTO_CLEAN_AIR_ON
        btnPurifierAuto?.setBackgroundResource(if (autoOn) R.drawable.bg_ac_pill_green_on else R.drawable.bg_ac_pill_off)
        tvPurifierAutoSub?.text = if (autoOn) "自动监测净化中" else "已关闭"
        tvPurifierAutoSub?.setTextColor(if (autoOn) COLOR_TEXT_ACTIVE else COLOR_TEXT_MUTED)

        val anionOn = anionState == BYDAutoPM2p5Device.STATE_OPEN
        btnPurifierAnion?.setBackgroundResource(if (anionOn) R.drawable.bg_ac_pill_on else R.drawable.bg_ac_pill_off)
        tvPurifierAnionSub?.text = if (anionOn) "释放负离子中" else "已关闭"
        tvPurifierAnionSub?.setTextColor(if (anionOn) COLOR_TEXT_ACTIVE else COLOR_TEXT_MUTED)

        tvAntivirusStatus?.text = when (antivirusState) {
            1 -> if (antivirusCountdown in 1..120) "高温杀菌：进行中（剩余 ${antivirusCountdown} 分）" else "高温杀菌：进行中"
            2 -> "高温杀菌：已完成"
            3 -> "高温杀菌：已中断"
            else -> "高温杀菌：未激活"
        }

        stylePillText(btnPm25Power, pm25PowerState == 1)
        stylePillText(btnPm25TimeCheck, pm25TimeCheckState == 1)
        stylePillText(btnPm25DoorCheck, pm25DoorCheckState == 1)
    }

    private fun renderSettingsUi() {
        styleSegmentPair(
            btnAutoAirEco,
            btnAutoAirComfort,
            secondSelected = autoAirMode == BYDAutoSettingDevice.AC_AUTO_AIR_COMFORT,
            firstSelected = autoAirMode == BYDAutoSettingDevice.AC_AUTO_AIR_ECONOMY
        )

        val windBtns = mapOf(
            BYDAutoSettingDevice.AC_AUTO_WIND_SMALL to btnAutoWindSmall,
            BYDAutoSettingDevice.AC_AUTO_WIND_MEDIUM to btnAutoWindMedium,
            BYDAutoSettingDevice.AC_AUTO_WIND_LARGE to btnAutoWindLarge
        )
        windBtns.forEach { (k, v) -> styleSegmentChoice(v, autoWindLevel == k) }

        styleSegmentPair(
            btnBtWindOff,
            btnBtWindOn,
            secondSelected = btWindState == 1,
            firstSelected = btWindState == 0,
            firstBg = R.drawable.bg_ac_segment_off_selected
        )
        styleSegmentPair(
            btnPauseCycleOff,
            btnPauseCycleOn,
            secondSelected = pauseCycleState == 1,
            firstSelected = pauseCycleState == 0,
            firstBg = R.drawable.bg_ac_segment_off_selected
        )
        styleSegmentPair(
            btnTunnelCycleOff,
            btnTunnelCycleOn,
            secondSelected = tunnelCycleState == 1,
            firstSelected = tunnelCycleState == 0,
            firstBg = R.drawable.bg_ac_segment_off_selected
        )

        rearLockTimeBtns.forEach { (opt, tv) -> styleSegmentChoice(tv, rearPanelLockTime == opt) }
        remoteTimeBtns.forEach { (opt, tv) -> styleSegmentChoice(tv, remoteCtrlTime == opt) }
    }

    // ==================== 样式辅助 ====================

    private fun stylePillText(tv: TextView?, active: Boolean) {
        tv ?: return
        tv.setBackgroundResource(if (active) R.drawable.bg_ac_pill_on else R.drawable.bg_ac_pill_off)
        tv.setTextColor(if (active) COLOR_TEXT_ACTIVE else COLOR_TEXT_NORMAL)
    }

    private fun styleSegmentChoice(tv: TextView?, selected: Boolean, activeBg: Int = R.drawable.bg_ac_pill_on) {
        tv ?: return
        tv.setBackgroundResource(if (selected) activeBg else 0)
        tv.setTextColor(if (selected) COLOR_TEXT_ACTIVE else COLOR_TEXT_MUTED)
    }

    private fun styleSegmentPair(
        first: TextView?,
        second: TextView?,
        secondSelected: Boolean,
        firstSelected: Boolean = !secondSelected,
        activeBg: Int = R.drawable.bg_ac_pill_on,
        firstBg: Int = activeBg
    ) {
        styleSegmentChoice(first, firstSelected, firstBg)
        styleSegmentChoice(second, secondSelected, activeBg)
    }

    private fun renderThreeLevelSegment(btns: List<TextView>, state: Int, activeBg: Int) {
        val activeIdx = when (state) {
            BYDAutoSettingDevice.SEAT_STATE_LOW -> 1
            BYDAutoSettingDevice.SEAT_STATE_HIGH -> 2
            else -> 0
        }
        btns.forEachIndexed { idx, tv ->
            val bg = if (idx == 0) R.drawable.bg_ac_segment_off_selected else activeBg
            styleSegmentChoice(tv, idx == activeIdx, bg)
        }
    }

    private fun clearViewRefs() {
        floatView = null
        tvHeaderPm25 = null
        tvHeaderOutTemp = null
        tvHeaderAcStatus = null
        tabContainers = emptyMap()
        tabIcons = emptyMap()
        tabTexts = emptyMap()
        pageViews = emptyMap()

        tvSubtabClimateFront = null
        indSubtabClimateFront = null
        tvSubtabClimateRear = null
        indSubtabClimateRear = null
        llClimateFrontPills = null
        llClimateRearPills = null
        btnClimateFrontPower = null
        tvClimateFrontPower = null
        btnClimateFrontAuto = null
        btnClimateFrontAc = null
        btnClimateFrontMax = null
        tvClimateFrontMax = null
        btnClimateFrontDual = null
        btnClimateFrontDefrost = null
        tvClimateFrontDefrost = null
        btnClimateRearDefrost = null
        tvClimateRearDefrost = null
        btnClimateCycle = null
        ivClimateCycle = null
        btnClimateVentilation = null
        btnClimateRearPower = null
        tvClimateRearPower = null
        btnClimateRearAuto = null
        btnClimateRearLock = null
        tvTempLeftPrev = null
        tvTempLeftCurrent = null
        tvTempLeftNext = null
        tvTempLeftLabel = null
        tvTempRightPrev = null
        tvTempRightCurrent = null
        tvTempRightNext = null
        tvTempRightLabel = null
        acAirflowView = null
        btnClimateAnion = null
        btnWindDirDefrost = null
        btnWindDirFace = null
        btnWindDirFoot = null
        windLevelBar = null
        tvWindLevelValue = null

        tvSubtabSeatFront = null
        indSubtabSeatFront = null
        tvSubtabSeatRear = null
        indSubtabSeatRear = null
        llSeatFrontExtras = null
        btnSteeringHeatOff = null
        btnSteeringHeatOn = null
        btnMirrorDefrostOff = null
        btnMirrorDefrostOn = null
        tvSeatLeftTitle = null
        tvSeatRightTitle = null
        cabinSeatsView = null
        seatLeftHeatBtns = emptyList()
        seatLeftVentBtns = emptyList()
        seatRightHeatBtns = emptyList()
        seatRightVentBtns = emptyList()

        subtabMassageFront = null
        subtabMassageRear = null
        tvMassageLeftLabel = null
        tvMassageRightLabel = null
        ivMassageChairLeft = null
        ivMassageChairRight = null
        massageLeftLevelBtns = emptyList()
        massageRightLevelBtns = emptyList()
        massageLeftModeMap = emptyMap()
        massageRightModeMap = emptyMap()

        tvPm25InValue = null
        tvPm25InLevel = null
        tvPm25OutValue = null
        tvPm25OutLevel = null
        btnPurifierQuick = null
        tvPurifierQuickSub = null
        btnPurifierAuto = null
        tvPurifierAutoSub = null
        btnPurifierAnion = null
        tvPurifierAnionSub = null
        tvAntivirusStatus = null
        btnPm25Power = null
        btnPm25TimeCheck = null
        btnPm25DoorCheck = null

        btnAutoAirEco = null
        btnAutoAirComfort = null
        btnAutoWindSmall = null
        btnAutoWindMedium = null
        btnAutoWindLarge = null
        btnBtWindOff = null
        btnBtWindOn = null
        btnPauseCycleOff = null
        btnPauseCycleOn = null
        btnTunnelCycleOff = null
        btnTunnelCycleOn = null
        rearLockTimeBtns = emptyMap()
        remoteTimeBtns = emptyMap()
    }
}
