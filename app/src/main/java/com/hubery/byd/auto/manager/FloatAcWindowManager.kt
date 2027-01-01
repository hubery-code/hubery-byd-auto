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
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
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
import com.hubery.byd.auto.ui.view.TouchTrackingFrameLayout
import com.hubery.byd.auto.ui.view.WindLevelBarView
import com.hubery.byd.auto.util.FileLogger
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

@SuppressLint("StaticFieldLeak")
object FloatAcWindowManager {

    private const val TAG = "FloatAcWindowManager"
    private const val AUTO_HIDE_MS = AcPanelLogic.AUTO_HIDE_DELAY_MS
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

    private data class HeaderSnapshot(
        val acAvailable: Boolean,
        val acStartState: Int,
        val acOutTemp: Int,
        val pm25InValue: Int?,
        val pm25OutValue: Int?,
        val pm25InLevel: Int?,
        val pm25OutLevel: Int?,
        val anionState: Int?
    )

    private data class ClimateSnapshot(
        val acStartState: Int,
        val acControlMode: Int,
        val acCompressorMode: Int,
        val acMaxCooling: Int,
        val acTempControlMode: Int,
        val acDefrostFront: Int,
        val acDefrostRear: Int,
        val acCycleMode: Int,
        val acVentilationState: Int,
        val acWindMode: Int,
        val acWindLevel: Int,
        val acDriverTemp: Int,
        val acPassengerTemp: Int,
        val rearAcStartState: Int,
        val rearAcControlMode: Int,
        val rearAcWindLevel: Int,
        val rearAcWindMode: Int,
        val rearAcTemp: Int,
        val rearMaxWindLevel: Int,
        val rearAcLockState: Int
    )

    private data class SeatThermalSnapshot(
        val acDefrostRear: Int?,
        val steeringHeatState: Int?,
        val seatVentByArea: Map<Int, Int>,
        val seatHeatByArea: Map<Int, Int>
    )

    private data class MassageSnapshot(
        val levelByArea: Map<Int, Int>,
        val modeByArea: Map<Int, Int>
    )

    private data class PurifierSnapshot(
        val quickCleanState: Int?,
        val autoCleanState: Int?,
        val antivirusState: Int?,
        val antivirusCountdown: Int?,
        val pm25PowerState: Int?,
        val pm25TimeCheckState: Int?,
        val pm25DoorCheckState: Int?
    )

    private data class SettingsSnapshot(
        val autoAirMode: Int?,
        val autoWindLevel: Int?,
        val btWindState: Int?,
        val pauseCycleState: Int?,
        val tunnelCycleState: Int?,
        val rearPanelLockTime: Int?,
        val remoteCtrlTime: Int?
    )

    private sealed interface TabSnapshot {
        data class Climate(val data: ClimateSnapshot) : TabSnapshot
        data class SeatThermal(val data: SeatThermalSnapshot) : TabSnapshot
        data class Massage(val data: MassageSnapshot) : TabSnapshot
        data class Purifier(val data: PurifierSnapshot) : TabSnapshot
        data class Settings(val data: SettingsSnapshot) : TabSnapshot
    }

    private data class SyncSnapshot(
        val reconnectedOnly: Boolean,
        val header: HeaderSnapshot?,
        val tab: TabSnapshot?
    )

    @Volatile
    private var appContext: Context? = null
    private var windowManager: WindowManager? = null
    private var floatView: TouchTrackingFrameLayout? = null
    private var cardContainer: View? = null

    @Volatile
    var isShowing = false
        private set

    private val handler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "FloatAcIo").apply { isDaemon = true }
    }

    @Volatile
    private var acDevice: BYDAutoAcDevice? = null
    @Volatile
    private var settingDevice: BYDAutoSettingDevice? = null
    @Volatile
    private var pm2p5Device: BYDAutoPM2p5Device? = null

    private val showSessionId = AtomicLong(0L)
    private val commandSequence = AtomicLong(0L)
    private val syncInFlight = AtomicBoolean(false)
    private val pendingResync = AtomicBoolean(false)

    @Volatile
    private var lastInteractionTime = 0L
    @Volatile
    private var lastCommandTime = 0L
    @Volatile
    private var lastTempKeyEventAt = 0L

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

    private val autoHideRunnable = Runnable {
        if (isShowing) {
            FileLogger.i(TAG, "Auto-hiding float AC panel after ${AUTO_HIDE_MS}ms inactivity")
            hide()
        }
    }

    private val syncRunnable = object : Runnable {
        override fun run() {
            if (!isShowing) return
            requestAsyncSync(ignoreCooldown = false, forceResyncIfBusy = false)
            handler.postDelayed(this, SYNC_INTERVAL_MS)
        }
    }

    /**
     * 闲时预热视图树与 BYD SDK 包装器，消除首次点击弹窗时的布局膨胀与反射初始化卡顿。
     */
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
        ioExecutor.execute {
            runCatching { ensureDevicesReady(appCtx) }
                .onFailure { FileLogger.w(TAG, "Prewarm device init failed: ${it.message}") }
        }
        FloatMinimalAcWindowManager.prewarm(appCtx)
    }

    fun show(context: Context) {
        val appCtx = context.applicationContext
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { show(appCtx) }
            return
        }
        FloatMinimalAcWindowManager.hide()
        if (isShowing) return

        try {
            appContext = appCtx
            val root = ensureViewInitialized(appCtx)
            val wm = appCtx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            windowManager = wm

            if (root.parent != null) {
                runCatching { wm.removeViewImmediate(root) }
                    .onFailure { runCatching { wm.removeView(root) } }
            }

            applyTabSelection(activeTab)
            renderHeaderUi(VehicleStateManager.getInstance())
            renderActiveTabUi()

            wm.addView(root, createLayoutParams())
            isShowing = true
            PanoramaKeyManager.onAcPanelShown(appCtx)

            showSessionId.incrementAndGet()
            lastCommandTime = 0L
            lastTempKeyEventAt = 0L
            resetAutoHideTimer()

            root.post { updateCardLayout() }

            requestAsyncSync(ignoreCooldown = true, forceResyncIfBusy = true)
            handler.removeCallbacks(syncRunnable)
            handler.postDelayed(syncRunnable, SYNC_INTERVAL_MS)

            FileLogger.i(TAG, "Float AC panel added successfully")
        } catch (e: Exception) {
            FileLogger.e(TAG, "Failed to add float AC panel", e)
            isShowing = false
        }
    }

    fun hide() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post { hide() }
            return
        }
        if (!isShowing) return
        handler.removeCallbacks(autoHideRunnable)
        handler.removeCallbacks(syncRunnable)
        showSessionId.incrementAndGet()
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
            FileLogger.i(TAG, "Float AC panel removed")
        } catch (e: Exception) {
            FileLogger.e(TAG, "Failed to remove float AC panel", e)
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
                stepTemperature(isLeft = true, delta = volumeDelta)
            }
            resetAutoHideTimer()
            return true
        }

        val action = AcPanelKeyPolicy.actionFor(event.keyCode) ?: return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            if (AcPanelKeyPolicy.isTemperatureAction(action)) {
                lastTempKeyEventAt = SystemClock.elapsedRealtime()
            }
            FileLogger.d(
                TAG,
                "Directional key event keyCode=${event.keyCode} action=$action"
            )
            when (action) {
                AcPanelKeyPolicy.Action.TEMP_UP -> stepTemperature(isLeft = true, delta = +1)
                AcPanelKeyPolicy.Action.TEMP_DOWN -> stepTemperature(isLeft = true, delta = -1)
                AcPanelKeyPolicy.Action.FAN_DOWN -> stepWindLevelBy(delta = -1)
                AcPanelKeyPolicy.Action.FAN_UP -> stepWindLevelBy(delta = +1)
            }
        }
        resetAutoHideTimer()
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
            stepTemperature(isLeft = true, delta = if (volumeIncreased) +1 else -1)
        }
        resetAutoHideTimer()
        return true
    }

    private fun canHandleKeys(): Boolean {
        return isShowing && !BluetoothKeyManager.isListeningMode
    }

    private fun stepWindLevelBy(delta: Int) {
        val state = VehicleStateManager.getInstance()
        val current = if (isClimateRear) state.rearAcWindLevel else state.acWindLevel
        val max = if (isClimateRear) rearMaxWindLevel else 7
        applyWindLevel((current + delta).coerceIn(1, max))
    }

    private fun createLayoutParams(): WindowManager.LayoutParams {
        return WindowManager.LayoutParams().apply {
            type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            format = PixelFormat.TRANSLUCENT
            flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            width = WindowManager.LayoutParams.MATCH_PARENT
            height = WindowManager.LayoutParams.MATCH_PARENT
            gravity = Gravity.CENTER
            windowAnimations = 0
        }
    }

    @SuppressLint("InflateParams")
    private fun ensureViewInitialized(appCtx: Context): TouchTrackingFrameLayout {
        floatView?.let { return it }

        val themedContext = ContextThemeWrapper(appCtx, R.style.Theme_Hubery_Car)
        val inflated = LayoutInflater.from(themedContext)
            .inflate(R.layout.layout_float_ac_window, null) as TouchTrackingFrameLayout
        floatView = inflated
        cardContainer = inflated.findViewById(R.id.cl_root_layout)
        inflated.onUserInteraction = { resetAutoHideTimer() }
        inflated.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (isShowing) {
                updateCardLayout()
            }
        }

        bindViews(inflated)
        setupListeners()
        return inflated
    }

    private fun ensureDevicesReady(appCtx: Context) {
        if (acDevice == null) {
            acDevice = BYDCoreService.acDevice ?: BYDAutoAcDevice(appCtx)
        }
        if (settingDevice == null) {
            settingDevice = BYDCoreService.settingDevice ?: BYDAutoSettingDevice(appCtx)
        }
        if (pm2p5Device == null) {
            pm2p5Device = BYDAutoPM2p5Device(appCtx)
        }
    }

    private fun updateCardLayout() {
        val root = floatView ?: return
        val card = cardContainer ?: return
        if (!root.isAttachedToWindow || root.width <= 0 || root.height <= 0) return

        val params = card.layoutParams as? FrameLayout.LayoutParams ?: return
        val rootLoc = IntArray(2)
        root.getLocationOnScreen(rootLoc)
        val navBounds = FloatNavBarManager.getNavBarTopAndHeightOnScreen()
        val navBarTopInRoot = navBounds?.let { it.first - rootLoc[1] }
        val density = root.resources.displayMetrics.density
        val topGapPx = (14 * density).toInt()
        val bottomGapPx = (AcPanelLogic.DEFAULT_NAV_BAR_GAP_DP * density).toInt()
        val layout = AcPanelLogic.computeCardLayoutPx(
            rootWidth = root.width,
            rootHeight = root.height,
            navBarTopInRoot = navBarTopInRoot,
            topGapPx = topGapPx,
            bottomGapPx = bottomGapPx
        )
        val gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        if (params.width != layout.width ||
            params.height != layout.height ||
            params.topMargin != layout.topMargin ||
            params.gravity != gravity
        ) {
            params.width = layout.width
            params.height = layout.height
            params.topMargin = layout.topMargin
            params.gravity = gravity
            card.layoutParams = params
        }
    }

    private fun resetAutoHideTimer() {
        lastInteractionTime = SystemClock.elapsedRealtime()
        handler.removeCallbacks(autoHideRunnable)
        if (isShowing) {
            handler.postDelayed(autoHideRunnable, AUTO_HIDE_MS)
        }
    }

    private fun markUserAction() {
        commandSequence.incrementAndGet()
        lastCommandTime = SystemClock.elapsedRealtime()
        resetAutoHideTimer()
    }

    private fun dispatchDeviceCommand(action: () -> Unit) {
        val ctx = appContext ?: return
        ioExecutor.execute {
            try {
                ensureDevicesReady(ctx)
                action()
            } catch (e: Exception) {
                FileLogger.e(TAG, "Error executing AC panel command", e)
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
                resetAutoHideTimer()
                if (activeTab != tab) {
                    applyTabSelection(tab)
                    renderActiveTabUi()
                    requestAsyncSync(ignoreCooldown = true, forceResyncIfBusy = true)
                }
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
            resetAutoHideTimer()
            if (isClimateRear) {
                isClimateRear = false
                renderClimateUi()
                requestAsyncSync(ignoreCooldown = true, forceResyncIfBusy = true)
            }
        }
        root.findViewById<View>(R.id.subtab_climate_rear)?.setOnClickListener {
            resetAutoHideTimer()
            if (!isClimateRear) {
                isClimateRear = true
                renderClimateUi()
                requestAsyncSync(ignoreCooldown = true, forceResyncIfBusy = true)
            }
        }

        // 前排开关
        btnClimateFrontPower?.setOnClickListener {
            markUserAction()
            val state = VehicleStateManager.getInstance()
            val turnOff = state.acStartState == BYDAutoAcDevice.AC_POWER_ON
            val next = if (turnOff) BYDAutoAcDevice.AC_POWER_OFF else BYDAutoAcDevice.AC_POWER_ON
            state.acStartState = next
            renderClimateUi()
            dispatchDeviceCommand {
                if (turnOff) acDevice?.stop() else acDevice?.start()
            }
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
            state.acControlMode = next
            renderClimateUi()
            dispatchDeviceCommand { acDevice?.setAcControlMode(next) }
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
            state.acCompressorMode = next
            renderClimateUi()
            dispatchDeviceCommand { acDevice?.setAcCompressorMode(next) }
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
            state.acMaxCooling = next
            renderClimateUi()
            dispatchDeviceCommand { acDevice?.setAcMaxCoolingState(next) }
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
            state.acTempControlMode = next
            if (next == BYDAutoAcDevice.AC_TEMPCTRL_SEPARATE_OFF && state.acDriverTemp > 0) {
                state.acPassengerTemp = state.acDriverTemp
            }
            renderClimateUi()
            dispatchDeviceCommand { acDevice?.setAcTemperatureControlMode(next) }
        }

        // 前除霜
        btnClimateFrontDefrost?.setOnClickListener {
            markUserAction()
            val state = VehicleStateManager.getInstance()
            val next = if (state.acDefrostFront == 1) 0 else 1
            state.acDefrostFront = next
            renderClimateUi()
            dispatchDeviceCommand { acDevice?.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_FRONT, next) }
        }

        // 后除霜
        btnClimateRearDefrost?.setOnClickListener {
            markUserAction()
            val state = VehicleStateManager.getInstance()
            val next = if (state.acDefrostRear == 1) 0 else 1
            state.acDefrostRear = next
            renderClimateUi()
            dispatchDeviceCommand { acDevice?.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_REAR, next) }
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
            state.acCycleMode = next
            renderClimateUi()
            dispatchDeviceCommand { acDevice?.setAcCycleMode(next) }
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
            state.acVentilationState = next
            renderClimateUi()
            dispatchDeviceCommand { acDevice?.setAcVentilationState(next) }
        }

        // 后排开关
        btnClimateRearPower?.setOnClickListener {
            markUserAction()
            val state = VehicleStateManager.getInstance()
            val turnOff = state.rearAcStartState == BYDAutoAcDevice.AC_POWER_ON
            val next = if (turnOff) BYDAutoAcDevice.AC_POWER_OFF else BYDAutoAcDevice.AC_POWER_ON
            state.rearAcStartState = next
            renderClimateUi()
            dispatchDeviceCommand {
                if (turnOff) acDevice?.stopRearAc() else acDevice?.startRearAc()
            }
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
            state.rearAcControlMode = next
            renderClimateUi()
            dispatchDeviceCommand { acDevice?.setRearAcControlMode(next) }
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
            state.rearAcLockState = next
            renderClimateUi()
            dispatchDeviceCommand {
                val ret = acDevice?.setRearAcLockState(next) ?: -1
                if (ret < 0) {
                    acDevice?.setAcRearPanelLockState(
                        if (currentlyLocked) BYDAutoAcDevice.AC_REAR_PANEL_LOCK_UNLOCKED
                        else BYDAutoAcDevice.AC_REAR_PANEL_LOCK_LOCKED
                    )
                }
            }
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
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startY = event.y
                    consumedSwipe = false
                    true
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
        val targetArea: Int
        val nextTemp: Int
        if (isClimateRear) {
            nextTemp = AcPanelLogic.stepTemp(state.rearAcTemp, delta)
            targetArea = BYDAutoAcDevice.AREA_REAR
            state.rearAcTemp = nextTemp
        } else if (isLeft) {
            nextTemp = AcPanelLogic.stepTemp(state.acDriverTemp, delta)
            val separate = state.acTempControlMode == BYDAutoAcDevice.AC_TEMPCTRL_SEPARATE_ON
            targetArea = if (separate) BYDAutoAcDevice.AREA_DRIVER else BYDAutoAcDevice.AREA_MAIN_DEPUTY
            state.acDriverTemp = nextTemp
            if (!separate) {
                state.acPassengerTemp = nextTemp
            }
        } else {
            nextTemp = AcPanelLogic.stepTemp(state.acPassengerTemp, delta)
            targetArea = BYDAutoAcDevice.AREA_PASSENGER
            state.acPassengerTemp = nextTemp
        }
        renderClimateUi()
        dispatchDeviceCommand {
            acDevice?.setAcTemperature(
                targetArea,
                nextTemp,
                BYDAutoAcDevice.SOURCE_APP,
                BYDAutoAcDevice.TEMP_UNIT_C
            )
        }
    }

    private fun toggleWindDirection(part: WindDirectionPart) {
        markUserAction()
        val state = VehicleStateManager.getInstance()
        val rear = isClimateRear
        val next = if (rear) {
            AcPanelLogic.toggleRearWindDirection(state.rearAcWindMode, part).also {
                state.rearAcWindMode = it
            }
        } else {
            AcPanelLogic.toggleFrontWindDirection(state.acWindMode, part).also {
                state.acWindMode = it
            }
        }
        renderClimateUi()
        dispatchDeviceCommand {
            if (rear) {
                acDevice?.setRearAcWindMode(next)
            } else {
                acDevice?.setAcWindMode(next)
            }
        }
    }

    private fun applyWindLevel(level: Int) {
        markUserAction()
        val state = VehicleStateManager.getInstance()
        val rear = isClimateRear
        val clamped = if (rear) {
            level.coerceIn(1, rearMaxWindLevel).also { state.rearAcWindLevel = it }
        } else {
            level.coerceIn(1, 7).also { state.acWindLevel = it }
        }
        renderClimateUi()
        dispatchDeviceCommand {
            if (rear) {
                acDevice?.setRearAcWindLevel(clamped)
            } else {
                acDevice?.setAcWindLevel(clamped)
            }
        }
    }

    private fun setupSeatThermalListeners() {
        val root = floatView ?: return

        root.findViewById<View>(R.id.subtab_seat_front)?.setOnClickListener {
            resetAutoHideTimer()
            if (isSeatRear) {
                isSeatRear = false
                renderSeatThermalUi()
                requestAsyncSync(ignoreCooldown = true, forceResyncIfBusy = true)
            }
        }
        root.findViewById<View>(R.id.subtab_seat_rear)?.setOnClickListener {
            resetAutoHideTimer()
            if (!isSeatRear) {
                isSeatRear = true
                renderSeatThermalUi()
                requestAsyncSync(ignoreCooldown = true, forceResyncIfBusy = true)
            }
        }

        btnSteeringHeatOff?.setOnClickListener {
            markUserAction()
            steeringHeatState = BYDAutoSettingDevice.STEERING_HEAT_OFF
            renderSeatThermalUi()
            dispatchDeviceCommand {
                settingDevice?.setSteeringWheelHeatingState(BYDAutoSettingDevice.STEERING_HEAT_OFF)
            }
        }
        btnSteeringHeatOn?.setOnClickListener {
            markUserAction()
            steeringHeatState = BYDAutoSettingDevice.STEERING_HEAT_ON
            renderSeatThermalUi()
            dispatchDeviceCommand {
                settingDevice?.setSteeringWheelHeatingState(BYDAutoSettingDevice.STEERING_HEAT_ON)
            }
        }

        btnMirrorDefrostOff?.setOnClickListener {
            markUserAction()
            VehicleStateManager.getInstance().acDefrostRear = 0
            renderSeatThermalUi()
            dispatchDeviceCommand { acDevice?.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_REAR, 0) }
        }
        btnMirrorDefrostOn?.setOnClickListener {
            markUserAction()
            VehicleStateManager.getInstance().acDefrostRear = 1
            renderSeatThermalUi()
            dispatchDeviceCommand { acDevice?.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_REAR, 1) }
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
        VehicleStateManager.getInstance().setSeatHeat(area, targetState)
        renderSeatThermalUi()
        dispatchDeviceCommand { settingDevice?.setSeatHeatingState(area, targetState) }
    }

    private fun setSeatVent(area: Int, targetState: Int) {
        markUserAction()
        VehicleStateManager.getInstance().setSeatVent(area, targetState)
        renderSeatThermalUi()
        dispatchDeviceCommand { settingDevice?.setSeatVentilatingState(area, targetState) }
    }

    private fun setupMassageListeners() {
        subtabMassageFront?.setOnClickListener {
            resetAutoHideTimer()
            if (isMassageRear) {
                isMassageRear = false
                renderMassageUi()
                requestAsyncSync(ignoreCooldown = true, forceResyncIfBusy = true)
            }
        }
        subtabMassageRear?.setOnClickListener {
            resetAutoHideTimer()
            if (!isMassageRear) {
                isMassageRear = true
                renderMassageUi()
                requestAsyncSync(ignoreCooldown = true, forceResyncIfBusy = true)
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
        massageModeMap[area] = nextMode
        massageLevelMap[area] = nextLevel
        renderMassageUi()
        dispatchDeviceCommand {
            if (nextLevel == BYDAutoSettingDevice.MASSAGE_LEVEL_OFF) {
                settingDevice?.setMassageMode(area, BYDAutoSettingDevice.MASSAGE_MODE_CLOSE)
            } else {
                if (nextMode != curMode) {
                    settingDevice?.setMassageMode(area, nextMode)
                }
                settingDevice?.setMassageLevel(area, nextLevel)
            }
        }
    }

    private fun onMassageModeSelected(area: Int, targetMode: Int) {
        markUserAction()
        val curLevel = massageLevelMap[area] ?: BYDAutoSettingDevice.MASSAGE_LEVEL_OFF
        val (nextMode, nextLevel) = AcPanelLogic.nextMassageOnModeClick(curLevel, targetMode)
        massageModeMap[area] = nextMode
        massageLevelMap[area] = nextLevel
        renderMassageUi()
        dispatchDeviceCommand {
            settingDevice?.setMassageMode(area, nextMode)
            if (nextLevel != curLevel) {
                settingDevice?.setMassageLevel(area, nextLevel)
            }
        }
    }

    private fun setupPurifierListeners() {
        floatView?.findViewById<View>(R.id.btn_pm25_sync)?.setOnClickListener {
            resetAutoHideTimer()
            dispatchDeviceCommand { pm2p5Device?.syncPM2p5AllStatus() }
            requestAsyncSync(ignoreCooldown = true, forceResyncIfBusy = true)
        }

        btnPurifierQuick?.setOnClickListener {
            markUserAction()
            val next = if (quickCleanState == BYDAutoAcDevice.QUICK_CLEAN_OPEN) {
                BYDAutoAcDevice.QUICK_CLEAN_CLOSE
            } else {
                BYDAutoAcDevice.QUICK_CLEAN_OPEN
            }
            quickCleanState = next
            renderPurifierUi()
            dispatchDeviceCommand { acDevice?.setQuickCleanAirState(next) }
        }

        btnPurifierAuto?.setOnClickListener {
            markUserAction()
            val next = if (autoCleanState == BYDAutoAcDevice.AUTO_CLEAN_AIR_ON) {
                BYDAutoAcDevice.AUTO_CLEAN_AIR_OFF
            } else {
                BYDAutoAcDevice.AUTO_CLEAN_AIR_ON
            }
            autoCleanState = next
            renderPurifierUi()
            dispatchDeviceCommand { acDevice?.setAutoCleanAirState(next) }
        }

        btnPurifierAnion?.setOnClickListener {
            toggleAnion()
        }

        btnPm25Power?.setOnClickListener {
            markUserAction()
            val next = if (pm25PowerState == 1) 0 else 1
            pm25PowerState = next
            renderPurifierUi()
            dispatchDeviceCommand { settingDevice?.setPM25Power(next) }
        }

        btnPm25TimeCheck?.setOnClickListener {
            markUserAction()
            val next = if (pm25TimeCheckState == 1) 0 else 1
            pm25TimeCheckState = next
            renderPurifierUi()
            dispatchDeviceCommand { settingDevice?.setPM25TimeCheck(next) }
        }

        btnPm25DoorCheck?.setOnClickListener {
            markUserAction()
            val next = if (pm25DoorCheckState == 1) 0 else 1
            pm25DoorCheckState = next
            renderPurifierUi()
            dispatchDeviceCommand { settingDevice?.setPM25SwitchCheck(next) }
        }
    }

    private fun toggleAnion() {
        markUserAction()
        val next = if (anionState == BYDAutoPM2p5Device.STATE_OPEN) {
            BYDAutoPM2p5Device.STATE_CLOSE
        } else {
            BYDAutoPM2p5Device.STATE_OPEN
        }
        anionState = next
        renderClimateUi()
        renderPurifierUi()
        dispatchDeviceCommand { pm2p5Device?.setPM2p5AnionDetectState(next) }
    }

    private fun setupSettingsListeners() {
        btnAutoAirEco?.setOnClickListener {
            markUserAction()
            autoAirMode = BYDAutoSettingDevice.AC_AUTO_AIR_ECONOMY
            renderSettingsUi()
            dispatchDeviceCommand { settingDevice?.setACAutoAir(BYDAutoSettingDevice.AC_AUTO_AIR_ECONOMY) }
        }
        btnAutoAirComfort?.setOnClickListener {
            markUserAction()
            autoAirMode = BYDAutoSettingDevice.AC_AUTO_AIR_COMFORT
            renderSettingsUi()
            dispatchDeviceCommand { settingDevice?.setACAutoAir(BYDAutoSettingDevice.AC_AUTO_AIR_COMFORT) }
        }

        btnAutoWindSmall?.setOnClickListener {
            markUserAction()
            autoWindLevel = BYDAutoSettingDevice.AC_AUTO_WIND_SMALL
            renderSettingsUi()
            dispatchDeviceCommand { settingDevice?.setACAutoWindLevel(BYDAutoSettingDevice.AC_AUTO_WIND_SMALL) }
        }
        btnAutoWindMedium?.setOnClickListener {
            markUserAction()
            autoWindLevel = BYDAutoSettingDevice.AC_AUTO_WIND_MEDIUM
            renderSettingsUi()
            dispatchDeviceCommand { settingDevice?.setACAutoWindLevel(BYDAutoSettingDevice.AC_AUTO_WIND_MEDIUM) }
        }
        btnAutoWindLarge?.setOnClickListener {
            markUserAction()
            autoWindLevel = BYDAutoSettingDevice.AC_AUTO_WIND_LARGE
            renderSettingsUi()
            dispatchDeviceCommand { settingDevice?.setACAutoWindLevel(BYDAutoSettingDevice.AC_AUTO_WIND_LARGE) }
        }

        btnBtWindOff?.setOnClickListener {
            markUserAction()
            btWindState = 0
            renderSettingsUi()
            dispatchDeviceCommand { settingDevice?.setACBTWind(0) }
        }
        btnBtWindOn?.setOnClickListener {
            markUserAction()
            btWindState = 1
            renderSettingsUi()
            dispatchDeviceCommand { settingDevice?.setACBTWind(1) }
        }

        btnPauseCycleOff?.setOnClickListener {
            markUserAction()
            pauseCycleState = 0
            renderSettingsUi()
            dispatchDeviceCommand { settingDevice?.setACPauseCycle(0) }
        }
        btnPauseCycleOn?.setOnClickListener {
            markUserAction()
            pauseCycleState = 1
            renderSettingsUi()
            dispatchDeviceCommand { settingDevice?.setACPauseCycle(1) }
        }

        btnTunnelCycleOff?.setOnClickListener {
            markUserAction()
            tunnelCycleState = 0
            renderSettingsUi()
            dispatchDeviceCommand { settingDevice?.setACTunnelCycle(0) }
        }
        btnTunnelCycleOn?.setOnClickListener {
            markUserAction()
            tunnelCycleState = 1
            renderSettingsUi()
            dispatchDeviceCommand { settingDevice?.setACTunnelCycle(1) }
        }

        rearLockTimeBtns.forEach { (option, btn) ->
            btn.setOnClickListener {
                markUserAction()
                rearPanelLockTime = option
                renderSettingsUi()
                dispatchDeviceCommand { settingDevice?.setRearAcPanelAutoLockTime(option) }
            }
        }

        remoteTimeBtns.forEach { (option, btn) ->
            btn.setOnClickListener {
                markUserAction()
                remoteCtrlTime = option
                renderSettingsUi()
                dispatchDeviceCommand { acDevice?.setAcRemoteCtrlTime(option) }
            }
        }
    }

    // ==================== 硬件状态同步 ====================

    private fun requestAsyncSync(ignoreCooldown: Boolean, forceResyncIfBusy: Boolean) {
        if (!isShowing) return
        if (!ignoreCooldown && SystemClock.elapsedRealtime() - lastCommandTime < COMMAND_COOLDOWN_MS) {
            return
        }
        if (!syncInFlight.compareAndSet(false, true)) {
            if (forceResyncIfBusy) {
                pendingResync.set(true)
            }
            return
        }

        val session = showSessionId.get()
        val cmdSeq = commandSequence.get()
        val tabSnapshot = activeTab
        val massageRearSnapshot = isMassageRear
        val ctx = appContext ?: run {
            syncInFlight.set(false)
            return
        }

        ioExecutor.execute {
            try {
                if (!isShowing || session != showSessionId.get()) return@execute
                ensureDevicesReady(ctx)
                val snapshot = collectSyncSnapshot(ctx, tabSnapshot, massageRearSnapshot)
                handler.post {
                    applySyncSnapshotOnMain(
                        session = session,
                        cmdSeq = cmdSeq,
                        tabSnapshot = tabSnapshot,
                        ignoreCooldown = ignoreCooldown,
                        snapshot = snapshot
                    )
                }
            } catch (e: Exception) {
                FileLogger.e(TAG, "Error syncing AC panel hardware state", e)
            } finally {
                syncInFlight.set(false)
                if (pendingResync.compareAndSet(true, false) && isShowing) {
                    handler.post {
                        requestAsyncSync(ignoreCooldown = true, forceResyncIfBusy = false)
                    }
                }
            }
        }
    }

    private fun collectSyncSnapshot(
        appCtx: Context,
        tab: MainTab,
        massageRear: Boolean
    ): SyncSnapshot {
        val ac = acDevice
        if (ac == null || !ac.isAvailable) {
            return SyncSnapshot(
                reconnectedOnly = false,
                header = HeaderSnapshot(
                    acAvailable = false,
                    acStartState = -1,
                    acOutTemp = -1,
                    pm25InValue = null,
                    pm25OutValue = null,
                    pm25InLevel = null,
                    pm25OutLevel = null,
                    anionState = null
                ),
                tab = null
            )
        }

        val dTemp = ac.getTemprature(BYDAutoAcDevice.AREA_DRIVER)
        val fan = ac.getAcWindLevel()
        if (dTemp == -1 && fan == -1) {
            ac.reconnect(appCtx)
            settingDevice?.reconnect(appCtx)
            pm2p5Device?.reconnect(appCtx)
            return SyncSnapshot(reconnectedOnly = true, header = null, tab = null)
        }

        val header = readHeaderSnapshot(ac)
        val tabSnapshot = when (tab) {
            MainTab.CLIMATE -> TabSnapshot.Climate(readClimateSnapshot(ac, header.acStartState, dTemp, fan))
            MainTab.SEAT_THERMAL -> TabSnapshot.SeatThermal(readSeatThermalSnapshot(ac))
            MainTab.MASSAGE -> TabSnapshot.Massage(readMassageSnapshot(massageRear))
            MainTab.PURIFIER -> TabSnapshot.Purifier(readPurifierSnapshot(ac))
            MainTab.SETTINGS -> TabSnapshot.Settings(readSettingsSnapshot(ac))
        }
        return SyncSnapshot(reconnectedOnly = false, header = header, tab = tabSnapshot)
    }

    private fun readHeaderSnapshot(ac: BYDAutoAcDevice): HeaderSnapshot {
        val startState = ac.getAcStartState()
        val outTemp = ac.getTemprature(BYDAutoAcDevice.AREA_OUT)
        val pm = pm2p5Device
        var inVal: Int? = null
        var outVal: Int? = null
        var inLvl: Int? = null
        var outLvl: Int? = null
        var anion: Int? = null
        if (pm != null && pm.isAvailable) {
            pm.getPM2p5Value()?.let { values ->
                if (values.isNotEmpty()) inVal = values[0]
                if (values.size > 1) outVal = values[1]
            }
            pm.getPM2p5Level()?.let { levels ->
                if (levels.isNotEmpty()) inLvl = levels[0]
                if (levels.size > 1) outLvl = levels[1]
            }
            val readAnion = pm.getPM2p5AnionState()
            if (readAnion == BYDAutoPM2p5Device.STATE_OPEN || readAnion == BYDAutoPM2p5Device.STATE_CLOSE) {
                anion = readAnion
            }
        }
        return HeaderSnapshot(
            acAvailable = true,
            acStartState = startState,
            acOutTemp = outTemp,
            pm25InValue = inVal,
            pm25OutValue = outVal,
            pm25InLevel = inLvl,
            pm25OutLevel = outLvl,
            anionState = anion
        )
    }

    private fun readClimateSnapshot(
        ac: BYDAutoAcDevice,
        acStartState: Int,
        driverTemp: Int,
        windLevel: Int
    ): ClimateSnapshot {
        val lock = ac.getRearAcLockState()
        val resolvedLock = if (lock == 0 || lock == 1) {
            lock
        } else {
            when (ac.getAcRearPanelLockState()) {
                BYDAutoAcDevice.AC_REAR_PANEL_LOCK_LOCKED -> BYDAutoAcDevice.AC_REAR_LOCK_ON
                else -> BYDAutoAcDevice.AC_REAR_LOCK_OFF
            }
        }
        return ClimateSnapshot(
            acStartState = acStartState,
            acControlMode = ac.getAcControlMode(),
            acCompressorMode = ac.getAcCompressorMode(),
            acMaxCooling = ac.getAcMaxCoolingState(),
            acTempControlMode = ac.getAcTemperatureControlMode(),
            acDefrostFront = ac.getAcDefrostState(BYDAutoAcDevice.AC_DEFROST_FRONT),
            acDefrostRear = ac.getAcDefrostState(BYDAutoAcDevice.AC_DEFROST_REAR),
            acCycleMode = ac.getAcCycleMode(),
            acVentilationState = ac.getAcVentilationState(),
            acWindMode = ac.getAcWindMode(),
            acWindLevel = windLevel,
            acDriverTemp = driverTemp,
            acPassengerTemp = ac.getTemprature(BYDAutoAcDevice.AREA_PASSENGER),
            rearAcStartState = ac.getRearAcStartState(),
            rearAcControlMode = ac.getRearAcControlMode(),
            rearAcWindLevel = ac.getRearAcWindLevel(),
            rearAcWindMode = ac.getRearAcWindMode(),
            rearAcTemp = ac.getTemprature(BYDAutoAcDevice.AREA_REAR),
            rearMaxWindLevel = AcPanelLogic.resolveRearMaxWindLevel(ac.getRearAcMaxWindLevel()),
            rearAcLockState = resolvedLock
        )
    }

    private fun readSeatThermalSnapshot(ac: BYDAutoAcDevice): SeatThermalSnapshot {
        val setting = settingDevice
        val defrostRear = if (ac.isAvailable) ac.getAcDefrostState(BYDAutoAcDevice.AC_DEFROST_REAR) else null
        var steer: Int? = null
        val ventMap = mutableMapOf<Int, Int>()
        val heatMap = mutableMapOf<Int, Int>()
        if (setting != null && setting.isAvailable) {
            val s = setting.getSteeringWheelHeatingState()
            if (s == BYDAutoSettingDevice.STEERING_HEAT_OFF || s == BYDAutoSettingDevice.STEERING_HEAT_ON) {
                steer = s
            }
            val areas = listOf(
                BYDAutoSettingDevice.SEAT_DRIVER,
                BYDAutoSettingDevice.SEAT_PASSENGER,
                BYDAutoSettingDevice.SEAT_REAR_LEFT,
                BYDAutoSettingDevice.SEAT_REAR_RIGHT
            )
            for (area in areas) {
                ventMap[area] = setting.getSeatVentilatingState(area)
                heatMap[area] = setting.getSeatHeatingState(area)
            }
        }
        return SeatThermalSnapshot(
            acDefrostRear = defrostRear,
            steeringHeatState = steer,
            seatVentByArea = ventMap,
            seatHeatByArea = heatMap
        )
    }

    private fun readMassageSnapshot(massageRear: Boolean): MassageSnapshot {
        val setting = settingDevice
        val lvlMap = mutableMapOf<Int, Int>()
        val modeMap = mutableMapOf<Int, Int>()
        if (setting != null && setting.isAvailable) {
            val areas = if (massageRear) {
                listOf(BYDAutoSettingDevice.SEAT_REAR_LEFT, BYDAutoSettingDevice.SEAT_REAR_RIGHT)
            } else {
                listOf(BYDAutoSettingDevice.SEAT_DRIVER, BYDAutoSettingDevice.SEAT_PASSENGER)
            }
            for (area in areas) {
                val lvl = setting.getMassageLevel(area)
                if (lvl in BYDAutoSettingDevice.MASSAGE_LEVEL_OFF..BYDAutoSettingDevice.MASSAGE_LEVEL_3) {
                    lvlMap[area] = lvl
                }
                val mode = setting.getMassageMode(area)
                if (mode in BYDAutoSettingDevice.MASSAGE_MODE_CLOSE..BYDAutoSettingDevice.MASSAGE_MODE_SHOULDER) {
                    modeMap[area] = mode
                }
            }
        }
        return MassageSnapshot(levelByArea = lvlMap, modeByArea = modeMap)
    }

    private fun readPurifierSnapshot(ac: BYDAutoAcDevice): PurifierSnapshot {
        val setting = settingDevice
        var quick: Int? = null
        var autoClean: Int? = null
        var antivirus: Int? = null
        var countdown: Int? = null
        if (ac.isAvailable) {
            val q = ac.getQuickCleanAirState()
            if (q >= 0) quick = q
            val a = ac.getAutoCleanAirState()
            if (a >= 0) autoClean = a
            antivirus = ac.getHighTempAntivirusState()
            countdown = ac.getHighTempAntivirusCountDown()
        }
        var pPower: Int? = null
        var pTime: Int? = null
        var pDoor: Int? = null
        if (setting != null && setting.isAvailable) {
            val p = setting.getPM25Power()
            if (p == 0 || p == 1) pPower = p
            val t = setting.getPM25TimeCheck()
            if (t == 0 || t == 1) pTime = t
            val d = setting.getPM25SwitchCheck()
            if (d == 0 || d == 1) pDoor = d
        }
        return PurifierSnapshot(
            quickCleanState = quick,
            autoCleanState = autoClean,
            antivirusState = antivirus,
            antivirusCountdown = countdown,
            pm25PowerState = pPower,
            pm25TimeCheckState = pTime,
            pm25DoorCheckState = pDoor
        )
    }

    private fun readSettingsSnapshot(ac: BYDAutoAcDevice): SettingsSnapshot {
        val setting = settingDevice
        var airMode: Int? = null
        var windLvl: Int? = null
        var btWind: Int? = null
        var pauseCycle: Int? = null
        var tunnelCycle: Int? = null
        var lockTime: Int? = null
        if (setting != null && setting.isAvailable) {
            val air = setting.getACAutoAir()
            if (air in 1..2) airMode = air
            val wind = setting.getACAutoWindLevel()
            if (wind in 1..3) windLvl = wind
            val bt = setting.getACBTWind()
            if (bt == 0 || bt == 1) btWind = bt
            val pause = setting.getACPauseCycle()
            if (pause == 0 || pause == 1) pauseCycle = pause
            val tunnel = setting.getACTunnelCycle()
            if (tunnel == 0 || tunnel == 1) tunnelCycle = tunnel
            val lt = setting.getRearAcPanelAutoLockTime()
            if (lt in 1..4) lockTime = lt
        }
        var rTime: Int? = null
        if (ac.isAvailable) {
            val rt = ac.getAcRemoteCtrlTime()
            if (rt in 1..5) rTime = rt
        }
        return SettingsSnapshot(
            autoAirMode = airMode,
            autoWindLevel = windLvl,
            btWindState = btWind,
            pauseCycleState = pauseCycle,
            tunnelCycleState = tunnelCycle,
            rearPanelLockTime = lockTime,
            remoteCtrlTime = rTime
        )
    }

    private fun applySyncSnapshotOnMain(
        session: Long,
        cmdSeq: Long,
        tabSnapshot: MainTab,
        ignoreCooldown: Boolean,
        snapshot: SyncSnapshot
    ) {
        if (!isShowing || session != showSessionId.get() || snapshot.reconnectedOnly) return
        if (cmdSeq != commandSequence.get()) return
        if (!ignoreCooldown && SystemClock.elapsedRealtime() - lastCommandTime < COMMAND_COOLDOWN_MS) {
            return
        }

        val state = VehicleStateManager.getInstance()
        snapshot.header?.let { h ->
            if (!h.acAvailable) {
                renderHeaderUi(state)
                return
            }
            state.acStartState = h.acStartState
            state.acOutTemp = h.acOutTemp
            h.pm25InValue?.let { pm25InValue = it }
            h.pm25OutValue?.let { pm25OutValue = it }
            h.pm25InLevel?.let { pm25InLevel = it }
            h.pm25OutLevel?.let { pm25OutLevel = it }
            h.anionState?.let { anionState = it }
            renderHeaderUi(state)
        }

        if (activeTab != tabSnapshot) {
            requestAsyncSync(ignoreCooldown = true, forceResyncIfBusy = true)
            return
        }

        when (val tabData = snapshot.tab) {
            is TabSnapshot.Climate -> {
                val c = tabData.data
                state.acStartState = c.acStartState
                state.acControlMode = c.acControlMode
                state.acCompressorMode = c.acCompressorMode
                state.acMaxCooling = c.acMaxCooling
                state.acTempControlMode = c.acTempControlMode
                state.acDefrostFront = c.acDefrostFront
                state.acDefrostRear = c.acDefrostRear
                state.acCycleMode = c.acCycleMode
                state.acVentilationState = c.acVentilationState
                state.acWindMode = c.acWindMode
                state.acWindLevel = c.acWindLevel
                state.acDriverTemp = c.acDriverTemp
                state.acPassengerTemp = c.acPassengerTemp
                state.rearAcStartState = c.rearAcStartState
                state.rearAcControlMode = c.rearAcControlMode
                state.rearAcWindLevel = c.rearAcWindLevel
                state.rearAcWindMode = c.rearAcWindMode
                state.rearAcTemp = c.rearAcTemp
                rearMaxWindLevel = c.rearMaxWindLevel
                state.rearAcLockState = c.rearAcLockState
                renderClimateUi()
            }
            is TabSnapshot.SeatThermal -> {
                val s = tabData.data
                s.acDefrostRear?.let { state.acDefrostRear = it }
                s.steeringHeatState?.let { steeringHeatState = it }
                s.seatVentByArea.forEach { (area, vent) ->
                    if (vent in BYDAutoSettingDevice.SEAT_STATE_OFF..BYDAutoSettingDevice.SEAT_STATE_HIGH) {
                        state.setSeatVent(area, vent)
                    }
                }
                s.seatHeatByArea.forEach { (area, heat) ->
                    if (AcPanelLogic.shouldAcceptSeatHeatReadback(state.getSeatHeat(area), heat)) {
                        state.setSeatHeat(area, heat)
                    }
                }
                renderSeatThermalUi()
            }
            is TabSnapshot.Massage -> {
                val m = tabData.data
                m.levelByArea.forEach { (area, lvl) -> massageLevelMap[area] = lvl }
                m.modeByArea.forEach { (area, mode) -> massageModeMap[area] = mode }
                renderMassageUi()
            }
            is TabSnapshot.Purifier -> {
                val p = tabData.data
                p.quickCleanState?.let { quickCleanState = it }
                p.autoCleanState?.let { autoCleanState = it }
                p.antivirusState?.let { antivirusState = it }
                p.antivirusCountdown?.let { antivirusCountdown = it }
                p.pm25PowerState?.let { pm25PowerState = it }
                p.pm25TimeCheckState?.let { pm25TimeCheckState = it }
                p.pm25DoorCheckState?.let { pm25DoorCheckState = it }
                renderPurifierUi()
            }
            is TabSnapshot.Settings -> {
                val st = tabData.data
                st.autoAirMode?.let { autoAirMode = it }
                st.autoWindLevel?.let { autoWindLevel = it }
                st.btWindState?.let { btWindState = it }
                st.pauseCycleState?.let { pauseCycleState = it }
                st.tunnelCycleState?.let { tunnelCycleState = it }
                st.rearPanelLockTime?.let { rearPanelLockTime = it }
                st.remoteCtrlTime?.let { remoteCtrlTime = it }
                renderSettingsUi()
            }
            null -> Unit
        }
    }

    // ==================== UI 渲染 ====================

    private fun renderActiveTabUi() {
        when (activeTab) {
            MainTab.CLIMATE -> renderClimateUi()
            MainTab.SEAT_THERMAL -> renderSeatThermalUi()
            MainTab.MASSAGE -> renderMassageUi()
            MainTab.PURIFIER -> renderPurifierUi()
            MainTab.SETTINGS -> renderSettingsUi()
        }
    }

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
}
