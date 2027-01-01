package com.hubery.byd.auto.voice

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import com.hubery.byd.auto.manager.AcPanelLogic
import com.hubery.byd.auto.manager.CarAppLauncher
import com.hubery.byd.auto.manager.CarMediaController
import com.hubery.byd.auto.manager.FloatAcWindowManager
import com.hubery.byd.auto.manager.FloatMinimalAcWindowManager
import com.hubery.byd.auto.manager.LockScreenManager
import com.hubery.byd.auto.manager.MapNavigationManager
import com.hubery.byd.auto.manager.RotationManager
import com.hubery.byd.auto.manager.SodaMusicVoiceController
import com.hubery.byd.auto.manager.VehicleStateManager
import com.hubery.byd.auto.sdk.BYDAutoAcDevice
import com.hubery.byd.auto.sdk.BYDAutoBodyworkDevice
import com.hubery.byd.auto.sdk.BYDAutoDoorLockDevice
import com.hubery.byd.auto.sdk.BYDAutoEngineDevice
import com.hubery.byd.auto.sdk.BYDAutoLightDevice
import com.hubery.byd.auto.sdk.BYDAutoPM2p5Device
import com.hubery.byd.auto.sdk.BYDAutoSettingDevice
import com.hubery.byd.auto.sdk.BYDAutoTyreDevice
import com.hubery.byd.auto.service.BYDCoreService
import com.hubery.byd.auto.service.NavBarAccessibilityService
import com.hubery.byd.auto.util.FileLogger

class BydVehicleControlBackend(context: Context) : VehicleControlBackend {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun controlWindow(target: WindowTarget, action: WindowAction): VehicleOpResult {
        val device = BYDCoreService.bodyworkDevice ?: BYDAutoBodyworkDevice(appContext)
        if (!device.isAvailable) {
            return VehicleOpResult(false, "当前设备未检测到比亚迪车身控制接口")
        }

        val state = when (action) {
            WindowAction.OPEN_FULL -> BYDAutoBodyworkDevice.WINDOW_OPEN_FULL
            WindowAction.OPEN_HALF -> BYDAutoBodyworkDevice.WINDOW_OPEN_HALF
            WindowAction.VENTILATE -> BYDAutoBodyworkDevice.WINDOW_VENTILATE
            WindowAction.CLOSE -> BYDAutoBodyworkDevice.WINDOW_CLOSE
            WindowAction.STOP -> BYDAutoBodyworkDevice.WINDOW_STOP
        }

        val ret = when (target) {
            WindowTarget.DRIVER -> device.setWindowState(BYDAutoBodyworkDevice.WINDOW_DRIVER, state)
            WindowTarget.PASSENGER -> device.setWindowState(BYDAutoBodyworkDevice.WINDOW_PASSENGER, state)
            WindowTarget.REAR_LEFT -> device.setWindowState(BYDAutoBodyworkDevice.WINDOW_REAR_LEFT, state)
            WindowTarget.REAR_RIGHT -> device.setWindowState(BYDAutoBodyworkDevice.WINDOW_REAR_RIGHT, state)
            WindowTarget.LEFT_SIDE -> combineResults(
                device.setWindowState(BYDAutoBodyworkDevice.WINDOW_DRIVER, state),
                device.setWindowState(BYDAutoBodyworkDevice.WINDOW_REAR_LEFT, state)
            )
            WindowTarget.RIGHT_SIDE -> combineResults(
                device.setWindowState(BYDAutoBodyworkDevice.WINDOW_PASSENGER, state),
                device.setWindowState(BYDAutoBodyworkDevice.WINDOW_REAR_RIGHT, state)
            )
            WindowTarget.ALL -> device.setAllWindowState(state, state, state, state)
        }

        FileLogger.i(TAG, "controlWindow target=${target.id} action=${action.id} ret=$ret")
        return if (ret >= 0) {
            VehicleOpResult(true, "已${action.verb}${target.displayName}")
        } else {
            VehicleOpResult(false, "${target.displayName}${action.verb}失败（错误码 $ret）")
        }
    }

    override fun controlSunroof(part: SunroofPart, action: SunroofAction): VehicleOpResult {
        val device = BYDCoreService.bodyworkDevice ?: BYDAutoBodyworkDevice(appContext)
        if (!device.isAvailable) {
            return VehicleOpResult(false, "当前设备未检测到比亚迪车身控制接口")
        }

        val ret = when (part) {
            SunroofPart.MOONROOF -> {
                val cmd = when (action) {
                    SunroofAction.OPEN -> BYDAutoBodyworkDevice.MOON_ROOF_OPEN
                    SunroofAction.OPEN_HALF -> BYDAutoBodyworkDevice.MOON_ROOF_OPEN_HALF
                    SunroofAction.VENTILATE -> BYDAutoBodyworkDevice.MOON_ROOF_VENTILATE
                    SunroofAction.CLOSE -> BYDAutoBodyworkDevice.MOON_ROOF_CLOSE
                    SunroofAction.STOP -> BYDAutoBodyworkDevice.MOON_ROOF_STOP
                }
                device.controlMoonRoof(cmd)
            }
            SunroofPart.SUNSHADE -> {
                val state = when (action) {
                    SunroofAction.OPEN -> BYDAutoBodyworkDevice.SUNSHADE_OPEN
                    SunroofAction.OPEN_HALF -> BYDAutoBodyworkDevice.SUNSHADE_OPEN_HALF
                    SunroofAction.VENTILATE -> BYDAutoBodyworkDevice.SUNSHADE_OPEN_HALF
                    SunroofAction.CLOSE -> BYDAutoBodyworkDevice.SUNSHADE_CLOSE
                    SunroofAction.STOP -> BYDAutoBodyworkDevice.SUNSHADE_STOP
                }
                device.setSunshadeState(state)
            }
        }

        FileLogger.i(TAG, "controlSunroof part=${part.id} action=${action.id} ret=$ret")
        return if (ret >= 0) {
            VehicleOpResult(true, "已${action.verb}${part.displayName}")
        } else {
            VehicleOpResult(false, "${part.displayName}${action.verb}失败（错误码 $ret）")
        }
    }

    override fun controlAc(request: AcControlRequest): VehicleOpResult {
        if (!request.hasAnyField()) {
            return VehicleOpResult(false, "未指定有效的空调控制参数")
        }
        val ac = BYDCoreService.acDevice ?: BYDAutoAcDevice(appContext)
        if (!ac.isAvailable) {
            return VehicleOpResult(false, "当前设备未检测到比亚迪空调控制接口")
        }

        val stateManager = VehicleStateManager.getInstance()
        val done = mutableListOf<String>()
        val failed = mutableListOf<String>()

        fun record(label: String, ret: Int, onSuccess: (() -> Unit)? = null) {
            if (ret >= 0) {
                onSuccess?.invoke()
                done.add(label)
            } else {
                failed.add("$label(码$ret)")
            }
        }

        request.power?.let { on ->
            record(if (on) "开启空调" else "关闭空调", if (on) ac.start() else ac.stop()) {
                stateManager.acStartState = if (on) BYDAutoAcDevice.AC_POWER_ON else BYDAutoAcDevice.AC_POWER_OFF
            }
        }

        request.rearPower?.let { on ->
            record(
                if (on) "开启后排空调" else "关闭后排空调",
                if (on) ac.startRearAc() else ac.stopRearAc()
            ) {
                stateManager.rearAcStartState = if (on) BYDAutoAcDevice.AC_POWER_ON else BYDAutoAcDevice.AC_POWER_OFF
            }
        }

        request.driverTemp?.let { raw ->
            val temp = raw.coerceIn(BYDAutoAcDevice.TEMP_MIN_C, BYDAutoAcDevice.TEMP_MAX_C)
            record(
                "主驾温度设为${temp}度",
                ac.setAcTemperature(BYDAutoAcDevice.AREA_DRIVER, temp, 1, 1)
            ) {
                stateManager.acDriverTemp = temp
            }
        }

        request.passengerTemp?.let { raw ->
            val temp = raw.coerceIn(BYDAutoAcDevice.TEMP_MIN_C, BYDAutoAcDevice.TEMP_MAX_C)
            record(
                "副驾温度设为${temp}度",
                ac.setAcTemperature(BYDAutoAcDevice.AREA_PASSENGER, temp, 1, 1)
            ) {
                stateManager.acPassengerTemp = temp
            }
        }

        request.driverTempDelta?.let { delta ->
            if (request.driverTemp == null && delta != 0) {
                val base = resolveCurrentTemp(ac, BYDAutoAcDevice.AREA_DRIVER, stateManager.acDriverTemp)
                val target = (base + delta).coerceIn(BYDAutoAcDevice.TEMP_MIN_C, BYDAutoAcDevice.TEMP_MAX_C)
                record(
                    "主驾温度调至${target}度",
                    ac.setAcTemperature(BYDAutoAcDevice.AREA_DRIVER, target, 1, 1)
                ) {
                    stateManager.acDriverTemp = target
                }
            }
        }

        request.passengerTempDelta?.let { delta ->
            if (request.passengerTemp == null && delta != 0) {
                val base = resolveCurrentTemp(ac, BYDAutoAcDevice.AREA_PASSENGER, stateManager.acPassengerTemp)
                val target = (base + delta).coerceIn(BYDAutoAcDevice.TEMP_MIN_C, BYDAutoAcDevice.TEMP_MAX_C)
                record(
                    "副驾温度调至${target}度",
                    ac.setAcTemperature(BYDAutoAcDevice.AREA_PASSENGER, target, 1, 1)
                ) {
                    stateManager.acPassengerTemp = target
                }
            }
        }

        request.windLevel?.let { raw ->
            val level = raw.coerceIn(1, 7)
            record("风量设为${level}档", ac.setAcWindLevel(level)) {
                stateManager.acWindLevel = level
            }
        }

        request.windLevelDelta?.let { delta ->
            if (request.windLevel == null && delta != 0) {
                val rawCur = ac.getAcWindLevel()
                val base = when {
                    rawCur in 1..7 -> rawCur
                    stateManager.acWindLevel in 1..7 -> stateManager.acWindLevel
                    else -> 3
                }
                val target = (base + delta).coerceIn(1, 7)
                record("风量调至${target}档", ac.setAcWindLevel(target)) {
                    stateManager.acWindLevel = target
                }
            }
        }

        request.cycleMode?.let { mode ->
            val target = when (mode.trim().lowercase()) {
                "inner", "in", "inloop" -> BYDAutoAcDevice.AC_CYCLEMODE_INLOOP to "内循环"
                "outer", "out", "outloop" -> BYDAutoAcDevice.AC_CYCLEMODE_OUTLOOP to "外循环"
                else -> null
            }
            if (target != null) {
                record("切换为${target.second}", ac.setAcCycleMode(target.first)) {
                    stateManager.acCycleMode = target.first
                }
            } else {
                failed.add("不支持的循环模式($mode)")
            }
        }

        request.windMode?.let { mode ->
            val target = when (mode.trim().lowercase()) {
                "face" -> BYDAutoAcDevice.AC_WINDMODE_FACE to "吹面"
                "foot" -> BYDAutoAcDevice.AC_WINDMODE_FOOT to "吹脚"
                "face_foot", "facefoot" -> BYDAutoAcDevice.AC_WINDMODE_FACEFOOT to "吹面吹脚"
                "defrost" -> BYDAutoAcDevice.AC_WINDMODE_DEFROST to "除雾吹风"
                "foot_defrost", "footdefrost" -> BYDAutoAcDevice.AC_WINDMODE_FOOTDEFROST to "吹脚除霜"
                "face_foot_defrost", "facefootdefrost" -> BYDAutoAcDevice.AC_WINDMODE_FACEFOOTDEFROST to "全面除霜"
                "face_defrost", "facedefrost" -> BYDAutoAcDevice.AC_WINDMODE_FACEDEFROST to "吹面除霜"
                else -> null
            }
            if (target != null) {
                record("出风设为${target.second}", ac.setAcWindMode(target.first)) {
                    stateManager.acWindMode = target.first
                }
            } else {
                failed.add("不支持的出风模式($mode)")
            }
        }

        request.autoMode?.let { auto ->
            val mode = if (auto) BYDAutoAcDevice.AC_CTRLMODE_AUTO else BYDAutoAcDevice.AC_CTRLMODE_MANUAL
            record(if (auto) "设为自动模式" else "设为手动模式", ac.setAcControlMode(mode)) {
                stateManager.acControlMode = mode
            }
        }

        request.defrostFront?.let { on ->
            val state = if (on) 1 else 0
            record(
                if (on) "开启前挡除霜" else "关闭前挡除霜",
                ac.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_FRONT, state)
            ) {
                stateManager.acDefrostFront = state
            }
        }

        request.defrostRear?.let { on ->
            val state = if (on) 1 else 0
            record(
                if (on) "开启后挡除霜" else "关闭后挡除霜",
                ac.setAcDefrostState(BYDAutoAcDevice.AC_DEFROST_REAR, state)
            ) {
                stateManager.acDefrostRear = state
            }
        }

        request.ventilation?.let { on ->
            val state = if (on) BYDAutoAcDevice.AC_VENTILATION_ON else BYDAutoAcDevice.AC_VENTILATION_OFF
            record(if (on) "开启空调通风" else "关闭空调通风", ac.setAcVentilationState(state)) {
                stateManager.acVentilationState = state
            }
        }

        request.compressor?.let { on ->
            val state = if (on) BYDAutoAcDevice.AC_COMPRESSOR_ON else BYDAutoAcDevice.AC_COMPRESSOR_OFF
            record(if (on) "开启压缩机制冷" else "关闭压缩机制冷", ac.setAcCompressorMode(state)) {
                stateManager.acCompressorMode = state
            }
        }

        request.maxCooling?.let { on ->
            val state = if (on) BYDAutoAcDevice.AC_MAX_COOLING_ON else BYDAutoAcDevice.AC_MAX_COOLING_OFF
            record(if (on) "开启最大制冷" else "关闭最大制冷", ac.setAcMaxCoolingState(state)) {
                stateManager.acMaxCooling = state
            }
        }

        request.dualZoneSync?.let { sync ->
            val mode = if (sync) BYDAutoAcDevice.AC_TEMPCTRL_SEPARATE_OFF else BYDAutoAcDevice.AC_TEMPCTRL_SEPARATE_ON
            record(if (sync) "同步主副驾温度" else "开启双区独立温控", ac.setAcTemperatureControlMode(mode)) {
                stateManager.acTempControlMode = mode
            }
        }

        request.rearWindLevel?.let { raw ->
            val level = raw.coerceIn(1, 7)
            record("后排风量设为${level}档", ac.setRearAcWindLevel(level)) {
                stateManager.rearAcWindLevel = level
            }
        }

        request.rearLock?.let { locked ->
            val state = if (locked) BYDAutoAcDevice.AC_REAR_LOCK_ON else BYDAutoAcDevice.AC_REAR_LOCK_OFF
            record(if (locked) "锁定后排空调按键" else "解锁后排空调按键", ac.setRearAcLockState(state)) {
                stateManager.rearAcLockState = state
            }
        }

        request.quickClean?.let { on ->
            val state = if (on) BYDAutoAcDevice.QUICK_CLEAN_OPEN else BYDAutoAcDevice.QUICK_CLEAN_CLOSE
            record(if (on) "开启快速净化" else "关闭快速净化", ac.setQuickCleanAirState(state))
        }

        request.autoClean?.let { on ->
            val state = if (on) BYDAutoAcDevice.AUTO_CLEAN_AIR_ON else BYDAutoAcDevice.AUTO_CLEAN_AIR_OFF
            record(if (on) "开启自动净化" else "关闭自动净化", ac.setAutoCleanAirState(state))
        }

        request.anion?.let { on ->
            val pm = BYDAutoPM2p5Device(appContext)
            if (!pm.isAvailable) {
                failed.add("负离子(接口不可用)")
            } else {
                val state = if (on) BYDAutoPM2p5Device.STATE_OPEN else BYDAutoPM2p5Device.STATE_CLOSE
                record(if (on) "开启负离子发生器" else "关闭负离子发生器", pm.setPM2p5AnionDetectState(state))
            }
        }

        val summary = buildString {
            if (done.isNotEmpty()) append("已").append(done.joinToString("，"))
            if (failed.isNotEmpty()) {
                if (isNotEmpty()) append("；")
                append("失败：").append(failed.joinToString("，"))
            }
        }.ifEmpty { "未执行任何空调操作" }

        FileLogger.i(TAG, "controlAc summary=$summary")
        return VehicleOpResult(ok = failed.isEmpty() && done.isNotEmpty(), message = summary)
    }

    override fun controlSeat(
        seat: SeatTarget,
        feature: SeatFeature,
        level: Int?,
        massageMode: MassageMode?,
        levelDelta: Int?
    ): VehicleOpResult {
        val setting = BYDCoreService.settingDevice ?: BYDAutoSettingDevice(appContext)
        if (!setting.isAvailable) {
            return VehicleOpResult(false, "当前设备未检测到比亚迪座椅控制接口")
        }

        val area = when (seat) {
            SeatTarget.DRIVER -> BYDAutoSettingDevice.SEAT_DRIVER
            SeatTarget.PASSENGER -> BYDAutoSettingDevice.SEAT_PASSENGER
            SeatTarget.REAR_LEFT -> BYDAutoSettingDevice.SEAT_REAR_LEFT
            SeatTarget.REAR_RIGHT -> BYDAutoSettingDevice.SEAT_REAR_RIGHT
        }

        if (feature == SeatFeature.MASSAGE) {
            val done = mutableListOf<String>()
            val failed = mutableListOf<String>()
            val currentMode = setting.getMassageMode(area)
            val currentLevel = setting.getMassageLevel(area)
            val (targetMode, targetLevel) = AcPanelLogic.resolveMassageTarget(
                currentMode = currentMode,
                currentLevel = currentLevel,
                targetLevel = level,
                targetMode = massageMode?.sdkCode,
                levelDelta = levelDelta
            )
            if (targetLevel == BYDAutoSettingDevice.MASSAGE_LEVEL_OFF) {
                val modeRet = setting.setMassageMode(area, BYDAutoSettingDevice.MASSAGE_MODE_CLOSE)
                if (modeRet >= 0) {
                    done.add("关闭")
                } else {
                    failed.add("按摩模式(码$modeRet)")
                }
            } else {
                val currentModeActive = currentMode in
                    BYDAutoSettingDevice.MASSAGE_MODE_WAVE..BYDAutoSettingDevice.MASSAGE_MODE_SHOULDER
                if (massageMode != null || !currentModeActive) {
                    val modeRet = setting.setMassageMode(area, targetMode)
                    if (modeRet >= 0) {
                        done.add("模式设为${massageModeName(targetMode)}")
                    } else {
                        failed.add("按摩模式(码$modeRet)")
                    }
                }
                if (level != null || levelDelta != null || currentLevel <= BYDAutoSettingDevice.MASSAGE_LEVEL_OFF) {
                    val levelRet = setting.setMassageLevel(area, targetLevel)
                    if (levelRet >= 0) {
                        done.add("档位设为${targetLevel}档")
                    } else {
                        failed.add("按摩档位(码$levelRet)")
                    }
                }
            }

            val summary = buildString {
                if (failed.isEmpty()) {
                    append("已将${seat.displayName}按摩")
                    if (targetLevel == BYDAutoSettingDevice.MASSAGE_LEVEL_OFF) {
                        append("关闭")
                    } else {
                        append(done.joinToString("，"))
                    }
                } else {
                    if (done.isNotEmpty()) append("已将${seat.displayName}按摩").append(done.joinToString("，"))
                    if (isNotEmpty()) append("；")
                    append("失败：").append(failed.joinToString("，"))
                }
            }.ifEmpty { "${seat.displayName}按摩未执行任何操作" }

            FileLogger.i(
                TAG,
                "controlSeat massage seat=${seat.id} level=$level delta=$levelDelta mode=${massageMode?.id} " +
                    "current=($currentMode,$currentLevel) target=($targetMode,$targetLevel) summary=$summary"
            )
            return VehicleOpResult(ok = failed.isEmpty() && done.isNotEmpty(), message = summary)
        }

        val safeLevel = (level ?: return VehicleOpResult(false, "缺少座椅档位 level（0~2）")).coerceIn(0, 2)
        val sdkState = when (safeLevel) {
            0 -> BYDAutoSettingDevice.SEAT_STATE_OFF
            1 -> BYDAutoSettingDevice.SEAT_STATE_LOW
            else -> BYDAutoSettingDevice.SEAT_STATE_HIGH
        }

        val ret = when (feature) {
            SeatFeature.VENTILATION -> setting.setSeatVentilatingState(area, sdkState)
            SeatFeature.HEATING -> setting.setSeatHeatingState(area, sdkState)
            SeatFeature.MASSAGE -> -1
        }

        FileLogger.i(TAG, "controlSeat seat=${seat.id} feature=${feature.id} level=$safeLevel ret=$ret")
        return if (ret >= 0) {
            val stateManager = VehicleStateManager.getInstance()
            if (seat == SeatTarget.DRIVER) {
                if (feature == SeatFeature.VENTILATION) {
                    stateManager.seatVentDriver = sdkState
                } else {
                    stateManager.seatHeatDriver = sdkState
                }
            }
            val levelText = if (safeLevel == 0) "关闭" else "设为${safeLevel}档"
            VehicleOpResult(true, "已将${seat.displayName}${feature.displayName}$levelText")
        } else {
            VehicleOpResult(false, "${seat.displayName}${feature.displayName}调节失败（错误码 $ret）")
        }
    }

    private fun massageModeName(mode: Int): String {
        if (mode == BYDAutoSettingDevice.MASSAGE_MODE_CLOSE) return "关闭"
        return MassageMode.entries.firstOrNull { it.sdkCode == mode }?.displayName ?: "默认"
    }

    override fun controlSystemUi(
        action: SystemUiAction,
        firstApp: String?,
        secondApp: String?
    ): VehicleOpResult {
        FileLogger.i(TAG, "controlSystemUi action=${action.id} firstApp=$firstApp secondApp=$secondApp")
        return when (action) {
            SystemUiAction.HOME -> {
                if (NavBarAccessibilityService.isRunning) {
                    sendNavAccessibilityBroadcast(NavBarAccessibilityService.ACTION_PERFORM_HOME)
                    VehicleOpResult(true, "已回到桌面")
                } else {
                    val ok = runCatching {
                        val intent = Intent(Intent.ACTION_MAIN).apply {
                            addCategory(Intent.CATEGORY_HOME)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        appContext.startActivity(intent)
                    }.isSuccess
                    VehicleOpResult(ok, if (ok) "已回到桌面" else "回到桌面失败")
                }
            }
            SystemUiAction.BACK -> {
                if (!NavBarAccessibilityService.isRunning) {
                    return VehicleOpResult(false, "无障碍服务未运行，无法执行返回操作")
                }
                sendNavAccessibilityBroadcast(NavBarAccessibilityService.ACTION_PERFORM_BACK)
                VehicleOpResult(true, "已返回上一页")
            }
            SystemUiAction.RECENTS -> {
                if (!NavBarAccessibilityService.isRunning) {
                    return VehicleOpResult(false, "无障碍服务未运行，无法打开最近任务")
                }
                sendNavAccessibilityBroadcast(NavBarAccessibilityService.ACTION_PERFORM_RECENTS)
                VehicleOpResult(true, "已打开最近任务")
            }
            SystemUiAction.SPLIT_SCREEN -> handleSplitScreen(firstApp, secondApp)
            SystemUiAction.LOCK_SCREEN -> {
                VehicleOpResult(
                    ok = true,
                    message = "即将为您息屏",
                    closeSessionAfterReply = true,
                    postCloseAction = { LockScreenManager.performLockScreen(appContext) }
                )
            }
            SystemUiAction.SHOW_NAV_BAR -> {
                if (!NavBarAccessibilityService.isRunning) {
                    return VehicleOpResult(false, "无障碍服务未运行，无法显示导航栏")
                }
                sendNavAccessibilityBroadcast(NavBarAccessibilityService.ACTION_SHOW_NAV_BAR)
                VehicleOpResult(true, "已显示自定义导航栏")
            }
            SystemUiAction.HIDE_NAV_BAR -> {
                if (!NavBarAccessibilityService.isRunning) {
                    return VehicleOpResult(false, "无障碍服务未运行，无法隐藏导航栏")
                }
                sendNavAccessibilityBroadcast(NavBarAccessibilityService.ACTION_HIDE_NAV_BAR)
                VehicleOpResult(true, "已隐藏自定义导航栏")
            }
            SystemUiAction.OPEN_AC_PANEL -> {
                FloatAcWindowManager.show(appContext)
                VehicleOpResult(true, "已打开空调面板")
            }
            SystemUiAction.CLOSE_AC_PANEL -> {
                FloatAcWindowManager.hide()
                VehicleOpResult(true, "已关闭空调面板")
            }
            SystemUiAction.OPEN_MINIMAL_AC_PANEL -> {
                FloatMinimalAcWindowManager.show(appContext)
                VehicleOpResult(true, "已打开极简空调浮窗")
            }
            SystemUiAction.CLOSE_MINIMAL_AC_PANEL -> {
                FloatMinimalAcWindowManager.hide()
                VehicleOpResult(true, "已关闭极简空调浮窗")
            }
            SystemUiAction.FORCE_LANDSCAPE_ON -> {
                RotationManager.forceLandscape(appContext)
                VehicleOpResult(true, "已开启强制横屏")
            }
            SystemUiAction.FORCE_LANDSCAPE_OFF -> {
                RotationManager.removeForceLandscape(appContext)
                VehicleOpResult(true, "已关闭强制横屏")
            }
        }
    }

    private fun handleSplitScreen(firstApp: String?, secondApp: String?): VehicleOpResult {
        if (!NavBarAccessibilityService.isRunning) {
            return VehicleOpResult(false, "无障碍服务未运行，无法执行分屏操作")
        }
        val first = firstApp?.trim()?.takeIf { it.isNotEmpty() }
        val second = secondApp?.trim()?.takeIf { it.isNotEmpty() }

        return when {
            first != null && second != null -> {
                val r1 = CarAppLauncher.launchAppByName(appContext, first)
                if (!r1.ok) {
                    return VehicleOpResult(false, r1.message)
                }
                mainHandler.postDelayed({
                    sendNavAccessibilityBroadcast(NavBarAccessibilityService.ACTION_PERFORM_SPLIT_SCREEN)
                    mainHandler.postDelayed({
                        CarAppLauncher.launchAppByName(appContext, second)
                    }, 550L)
                }, 450L)
                VehicleOpResult(true, "正在为您将「$first」和「$second」分屏显示")
            }
            first != null || second != null -> {
                val target = second ?: first!!
                sendNavAccessibilityBroadcast(NavBarAccessibilityService.ACTION_PERFORM_SPLIT_SCREEN)
                mainHandler.postDelayed({
                    CarAppLauncher.launchAppByName(appContext, target)
                }, 550L)
                VehicleOpResult(true, "正在切换分屏并打开「$target」")
            }
            else -> {
                sendNavAccessibilityBroadcast(NavBarAccessibilityService.ACTION_PERFORM_SPLIT_SCREEN)
                VehicleOpResult(true, "已切换分屏模式")
            }
        }
    }

    private fun sendNavAccessibilityBroadcast(actionStr: String): Boolean {
        return runCatching {
            val intent = Intent(actionStr).apply {
                setPackage(appContext.packageName)
            }
            appContext.sendBroadcast(intent)
        }.onFailure { error ->
            FileLogger.e(TAG, "Failed to send accessibility broadcast action=$actionStr", error)
        }.isSuccess
    }

    override fun controlVehicleFeature(request: VehicleFeatureRequest): VehicleOpResult {
        if (!request.hasAnyField()) {
            return VehicleOpResult(false, "请至少指定一个车辆扩展功能参数")
        }
        val done = mutableListOf<String>()
        val failed = mutableListOf<String>()

        fun record(label: String, ret: Int) {
            if (ret >= 0) done.add(label) else failed.add("$label(码$ret)")
        }

        if (request.engineSound != null || request.engineSoundSource != null) {
            val engine = BYDAutoEngineDevice(appContext)
            if (!engine.isAvailable) {
                failed.add("模拟音(接口不可用)")
            } else {
                request.engineSound?.let { on ->
                    val state = if (on) {
                        BYDAutoEngineDevice.ENGINE_VOICE_SIMULATOR_ON
                    } else {
                        BYDAutoEngineDevice.ENGINE_VOICE_SIMULATOR_OFF
                    }
                    record(if (on) "开启引擎模拟音" else "关闭引擎模拟音", engine.setEngineVoiceSimulatorState(state))
                }
                request.engineSoundSource?.let { src ->
                    val clamped = src.coerceIn(1, 3)
                    record("模拟音音源设为${clamped}", engine.setEngineSimulatorVoiceSource(clamped))
                }
            }
        }

        request.steeringWheelHeating?.let { on ->
            val setting = BYDCoreService.settingDevice ?: BYDAutoSettingDevice(appContext)
            if (!setting.isAvailable) {
                failed.add("方向盘加热(接口不可用)")
            } else {
                val state = if (on) {
                    BYDAutoSettingDevice.STEERING_HEAT_ON
                } else {
                    BYDAutoSettingDevice.STEERING_HEAT_OFF
                }
                record(if (on) "开启方向盘加热" else "关闭方向盘加热", setting.setSteeringWheelHeatingState(state))
            }
        }

        request.daytimeLight?.let { on ->
            val light = BYDAutoLightDevice(appContext)
            if (!light.isAvailable) {
                failed.add("日行灯(接口不可用)")
            } else {
                record(if (on) "开启日行灯" else "关闭日行灯", light.setDayTimeLightState(if (on) 1 else 0))
            }
        }

        request.energyFeedback?.let { raw ->
            val setting = BYDCoreService.settingDevice ?: BYDAutoSettingDevice(appContext)
            if (!setting.isAvailable) {
                failed.add("能量回馈(接口不可用)")
            } else {
                when (raw.trim().lowercase()) {
                    "standard", "normal", "low" -> record("能量回馈设为标准", setting.setEnergyFeedback(1))
                    "large", "high", "strong" -> record("能量回馈设为较大", setting.setEnergyFeedback(2))
                    else -> failed.add("不支持的能量回馈模式($raw)")
                }
            }
        }

        val summary = buildString {
            if (done.isNotEmpty()) append("已").append(done.joinToString("，"))
            if (failed.isNotEmpty()) {
                if (isNotEmpty()) append("；")
                append("失败：").append(failed.joinToString("，"))
            }
        }.ifEmpty { "未执行任何车辆功能操作" }

        FileLogger.i(TAG, "controlVehicleFeature summary=$summary")
        return VehicleOpResult(ok = failed.isEmpty() && done.isNotEmpty(), message = summary)
    }

    override fun navigatePreset(destination: NavPreset): VehicleOpResult {
        val ok = when (destination) {
            NavPreset.HOME -> MapNavigationManager.navigateHome(appContext)
            NavPreset.COMPANY -> MapNavigationManager.navigateToCompany(appContext)
        }
        FileLogger.i(TAG, "navigatePreset dest=${destination.id} ok=$ok")
        return if (ok) {
            VehicleOpResult(true, "已发起${destination.displayName}导航")
        } else {
            VehicleOpResult(false, "未找到可用的高德地图应用，无法发起${destination.displayName}导航")
        }
    }

    override fun navigateTo(action: NavAction, destination: String?): VehicleOpResult {
        val dest = destination?.trim().orEmpty()
        return when (action) {
            NavAction.NAVIGATE -> {
                if (dest.isEmpty()) {
                    return VehicleOpResult(false, "请告诉我需要导航的目的地")
                }
                val norm = dest.replace(Regex("\\s+"), "")
                when {
                    norm in setOf("家", "回家", "我的家") -> return navigatePreset(NavPreset.HOME)
                    norm in setOf("公司", "去公司", "单位") -> return navigatePreset(NavPreset.COMPANY)
                    norm.contains("附近") && norm.contains("充电") -> return navigateTo(NavAction.SEARCH_NEARBY, dest)
                }
                val isBydMap = MapNavigationManager.isBydAutoMapTarget(appContext)
                val ok = MapNavigationManager.navigateToKeyword(appContext, dest)
                FileLogger.i(TAG, "navigateTo action=navigate dest=$dest isBydMap=$isBydMap ok=$ok")
                if (ok) {
                    if (isBydMap) {
                        VehicleOpResult(true, "已在高德地图搜索「$dest」，请在地图上选择目标开始导航")
                    } else {
                        VehicleOpResult(true, "已发起前往「$dest」的导航")
                    }
                } else {
                    VehicleOpResult(false, "未找到可用的高德地图应用，无法导航到「$dest」")
                }
            }
            NavAction.SEARCH_NEARBY -> {
                if (dest.isEmpty()) {
                    return VehicleOpResult(false, "请告诉我要搜索的附近地点")
                }
                val isBydMap = MapNavigationManager.isBydAutoMapTarget(appContext)
                val isCharging = MapNavigationManager.isChargingKeyword(dest)
                val ok = MapNavigationManager.searchNearby(appContext, dest)
                FileLogger.i(TAG, "navigateTo action=search_nearby keyword=$dest isBydMap=$isBydMap isCharging=$isCharging ok=$ok")
                if (ok) {
                    if (isBydMap && isCharging) {
                        VehicleOpResult(true, "已在高德地图打开附近充电站搜索")
                    } else {
                        VehicleOpResult(true, "已在高德地图搜索附近的「$dest」")
                    }
                } else {
                    VehicleOpResult(false, "未找到可用的高德地图应用，无法搜索附近的「$dest」")
                }
            }
            NavAction.EXIT -> {
                val ok = MapNavigationManager.exitNavigation(appContext)
                FileLogger.i(TAG, "navigateTo action=exit ok=$ok")
                if (ok) {
                    VehicleOpResult(true, "已发送退出导航指令")
                } else {
                    VehicleOpResult(false, "当前高德地图版本不支持退出导航指令或未安装")
                }
            }
        }
    }

    override fun openApp(appName: String): VehicleOpResult {
        val result = CarAppLauncher.launchAppByName(appContext, appName)
        return VehicleOpResult(ok = result.ok, message = result.message)
    }

    override fun playMusic(request: MusicPlayRequest): VehicleOpResult {
        if (!SodaMusicVoiceController.isSupportedMusicAppQuery(request.app)) {
            val targetApp = request.app?.trim().orEmpty()
            return VehicleOpResult(
                ok = false,
                message = "目前仅支持通过汽水音乐车机版直接点歌播放，暂不支持「$targetApp」直达点歌"
            )
        }
        if (!SodaMusicVoiceController.isInstalled(appContext)) {
            return VehicleOpResult(ok = false, message = "车机上未安装汽水音乐车机版")
        }

        val commandSpec: Triple<String, String, String> = when (request.mode) {
            MusicPlayMode.SEARCH -> {
                val param = SodaMusicVoiceController.buildSearchMusicParamJson(
                    song = request.song,
                    artist = request.artist,
                    keyword = request.keyword
                ) ?: return VehicleOpResult(false, "请告诉我歌名、歌手或想听的音乐类型")
                val label = SodaMusicVoiceController.formatSearchLabel(
                    song = request.song,
                    artist = request.artist,
                    keyword = request.keyword
                )
                Triple(
                    SodaMusicVoiceController.METHOD_SEARCH_MUSIC,
                    param,
                    "即将在汽水音乐为您播放$label"
                )
            }
            MusicPlayMode.RECOMMEND -> Triple(
                SodaMusicVoiceController.METHOD_PLAY_RECOMMEND,
                "{}",
                "即将在汽水音乐为您播放推荐歌曲"
            )
            MusicPlayMode.FAVORITE -> Triple(
                SodaMusicVoiceController.METHOD_PLAY_FAVORITE,
                "{}",
                "即将在汽水音乐为您播放我喜欢的歌曲"
            )
            MusicPlayMode.RECENT -> Triple(
                SodaMusicVoiceController.METHOD_PLAY_LATELY,
                "{}",
                "即将在汽水音乐为您播放最近听过的歌曲"
            )
            MusicPlayMode.PLAYLIST -> {
                val param = SodaMusicVoiceController.buildPlaylistParamJson(request.playlist)
                    ?: return VehicleOpResult(false, "请告诉我要播放的歌单名称")
                Triple(
                    SodaMusicVoiceController.METHOD_PLAY_MY_SONG_LIST,
                    param,
                    "即将在汽水音乐为您播放歌单「${request.playlist?.trim()}」"
                )
            }
        }

        val (method, paramJson, summary) = commandSpec
        val launched = SodaMusicVoiceController.launchToForeground(appContext)
        val launchedAtMs = if (launched) SystemClock.elapsedRealtime() else 0L
        FileLogger.i(TAG, "playMusic mode=${request.mode.id} method=$method launched=$launched param=$paramJson")

        return VehicleOpResult(
            ok = true,
            message = summary,
            closeSessionAfterReply = false,
            releaseAudioFocusAfterReply = true,
            postReplyAction = {
                SodaMusicVoiceController.scheduleOperationAfterWarmup(
                    context = appContext,
                    launchedAtMs = launchedAtMs,
                    method = method,
                    paramJson = paramJson
                )
            }
        )
    }

    override fun controlMedia(
        action: MediaAction,
        volumePercent: Int?,
        step: Int?
    ): VehicleOpResult {
        return when (action) {
            MediaAction.PLAY,
            MediaAction.NEXT,
            MediaAction.PREVIOUS -> {
                val keyCode = when (action) {
                    MediaAction.PLAY -> KeyEvent.KEYCODE_MEDIA_PLAY
                    MediaAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
                    MediaAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                    else -> KeyEvent.KEYCODE_MEDIA_PLAY
                }
                FileLogger.i(TAG, "controlMedia action=${action.id} deferred after audio focus release")
                VehicleOpResult(
                    ok = true,
                    message = "即将为您${action.displayName}",
                    closeSessionAfterReply = false,
                    releaseAudioFocusAfterReply = true,
                    postReplyAction = {
                        CarMediaController.dispatchMediaKey(appContext, keyCode)
                    }
                )
            }
            MediaAction.PAUSE -> {
                val ok = CarMediaController.dispatchMediaKey(appContext, KeyEvent.KEYCODE_MEDIA_PAUSE)
                VehicleOpResult(ok, if (ok) "已暂停播放" else "发送暂停指令失败")
            }
            MediaAction.TOGGLE -> {
                val ok = CarMediaController.dispatchMediaKey(appContext, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                VehicleOpResult(ok, if (ok) "已切换播放状态" else "发送播放/暂停指令失败")
            }
            MediaAction.VOLUME_UP -> {
                val (ok, msg) = CarMediaController.adjustMediaVolume(appContext, isIncrease = true, step = step)
                VehicleOpResult(ok, msg)
            }
            MediaAction.VOLUME_DOWN -> {
                val (ok, msg) = CarMediaController.adjustMediaVolume(appContext, isIncrease = false, step = step)
                VehicleOpResult(ok, msg)
            }
            MediaAction.SET_VOLUME -> {
                if (volumePercent == null) {
                    return VehicleOpResult(false, "请指定要设置的音量百分比（0~100）")
                }
                val (ok, msg) = CarMediaController.setMediaVolumePercent(appContext, volumePercent)
                VehicleOpResult(ok, msg)
            }
            MediaAction.MUTE -> {
                val (ok, msg) = CarMediaController.setMediaMute(appContext, mute = true)
                VehicleOpResult(ok, msg)
            }
            MediaAction.UNMUTE -> {
                val (ok, msg) = CarMediaController.setMediaMute(appContext, mute = false)
                VehicleOpResult(ok, msg)
            }
            MediaAction.FAVORITE -> sendSodaControl(
                method = SodaMusicVoiceController.METHOD_COLLECT,
                successMsg = "已收藏当前歌曲",
                failMsg = "收藏当前歌曲失败"
            )
            MediaAction.UNFAVORITE -> sendSodaControl(
                method = SodaMusicVoiceController.METHOD_UNCOLLECT,
                successMsg = "已取消收藏当前歌曲",
                failMsg = "取消收藏失败"
            )
            MediaAction.MODE_SINGLE -> sendSodaControl(
                method = SodaMusicVoiceController.METHOD_SET_PLAY_PATTERN,
                paramJson = SodaMusicVoiceController.buildPlayPatternParamJson(
                    SodaMusicVoiceController.PATTERN_SINGLE
                ),
                successMsg = "已切换为单曲循环",
                failMsg = "切换单曲循环失败"
            )
            MediaAction.MODE_RANDOM -> sendSodaControl(
                method = SodaMusicVoiceController.METHOD_SET_PLAY_PATTERN,
                paramJson = SodaMusicVoiceController.buildPlayPatternParamJson(
                    SodaMusicVoiceController.PATTERN_RANDOM
                ),
                successMsg = "已切换为随机播放",
                failMsg = "切换随机播放失败"
            )
            MediaAction.MODE_LOOP -> sendSodaControl(
                method = SodaMusicVoiceController.METHOD_SET_PLAY_PATTERN,
                paramJson = SodaMusicVoiceController.buildPlayPatternParamJson(
                    SodaMusicVoiceController.PATTERN_LOOP
                ),
                successMsg = "已切换为列表循环",
                failMsg = "切换列表循环失败"
            )
        }
    }

    private fun sendSodaControl(
        method: String,
        paramJson: String = "{}",
        successMsg: String,
        failMsg: String
    ): VehicleOpResult {
        if (!SodaMusicVoiceController.isInstalled(appContext)) {
            return VehicleOpResult(false, "车机上未安装汽水音乐车机版")
        }
        val ok = SodaMusicVoiceController.sendControlBroadcast(appContext, method, paramJson)
        return VehicleOpResult(ok, if (ok) successMsg else failMsg)
    }

    override fun queryVehicleStatus(scope: StatusScope): VehicleOpResult {
        val state = VehicleStateManager.getInstance()
        val ac = BYDCoreService.acDevice
        val body = BYDCoreService.bodyworkDevice
        val parts = mutableListOf<String>()

        if (scope == StatusScope.ALL || scope == StatusScope.AC) {
            val power = state.acStartState
            val driverTemp = if (state.acDriverTemp > 0) "${state.acDriverTemp}度" else "未知"
            val passengerTemp = if (state.acPassengerTemp > 0) "${state.acPassengerTemp}度" else "未知"
            val wind = if (state.acWindLevel > 0) "${state.acWindLevel}档" else "未知"
            val powerText = when (power) {
                BYDAutoAcDevice.AC_POWER_ON -> "开启"
                BYDAutoAcDevice.AC_POWER_OFF -> "关闭"
                else -> if (ac?.isAvailable == true) "未知" else "接口未连接"
            }
            val cycleText = when (state.acCycleMode) {
                BYDAutoAcDevice.AC_CYCLEMODE_INLOOP -> "内循环"
                BYDAutoAcDevice.AC_CYCLEMODE_OUTLOOP -> "外循环"
                else -> "未知"
            }
            parts.add("空调：$powerText，主驾$driverTemp，副驾$passengerTemp，风量$wind，$cycleText")
        }

        if (scope == StatusScope.ALL || scope == StatusScope.BATTERY) {
            val battery = body?.takeIf { it.isAvailable }?.getBatteryCapacity() ?: -1
            if (battery in 0..100) {
                parts.add("电量：${battery}%")
            } else if (scope == StatusScope.BATTERY) {
                parts.add("电量：暂不可读取")
            }
        }

        if (scope == StatusScope.ALL || scope == StatusScope.BODYWORK) {
            if (body != null && body.isAvailable) {
                val driverDoor = formatDoor(body.getDoorState(BYDAutoBodyworkDevice.DRIVER_DOOR))
                val passengerDoor = formatDoor(body.getDoorState(BYDAutoBodyworkDevice.PASSENGER_DOOR))
                val rearLeftDoor = formatDoor(body.getDoorState(BYDAutoBodyworkDevice.REAR_LEFT))
                val rearRightDoor = formatDoor(body.getDoorState(BYDAutoBodyworkDevice.REAR_RIGHT))
                val trunk = formatDoor(body.getDoorState(BYDAutoBodyworkDevice.TRUNK))
                val hood = formatDoor(body.getDoorState(BYDAutoBodyworkDevice.HOOD))
                parts.add("车身：主驾门$driverDoor，副驾门$passengerDoor，左后门$rearLeftDoor，右后门$rearRightDoor，后备箱$trunk，引擎盖$hood")
            } else if (scope == StatusScope.BODYWORK) {
                parts.add("车身状态：接口未连接")
            }
        }

        if (scope == StatusScope.ALL || scope == StatusScope.TYRE) {
            val tyre = BYDAutoTyreDevice(appContext)
            if (tyre.isAvailable) {
                val lf = tyre.getTyrePressureValue(BYDAutoTyreDevice.TYRE_LEFT_FRONT)
                val rf = tyre.getTyrePressureValue(BYDAutoTyreDevice.TYRE_RIGHT_FRONT)
                val lr = tyre.getTyrePressureValue(BYDAutoTyreDevice.TYRE_LEFT_REAR)
                val rr = tyre.getTyrePressureValue(BYDAutoTyreDevice.TYRE_RIGHT_REAR)
                val items = buildList {
                    if (lf > 0) add("左前$lf")
                    if (rf > 0) add("右前$rf")
                    if (lr > 0) add("左后$lr")
                    if (rr > 0) add("右后$rr")
                }
                if (items.isNotEmpty()) {
                    parts.add("胎压：${items.joinToString("，")}")
                } else if (scope == StatusScope.TYRE) {
                    parts.add("胎压：暂不可读取")
                }
            } else if (scope == StatusScope.TYRE) {
                parts.add("胎压：接口未连接")
            }
        }

        if (scope == StatusScope.ALL || scope == StatusScope.PM25) {
            val pm = BYDAutoPM2p5Device(appContext)
            if (pm.isAvailable) {
                val values = pm.getPM2p5Value()
                val anion = pm.getPM2p5AnionState()
                val pmParts = buildList {
                    if (values != null && values.size >= 2) {
                        if (values[0] >= 0) add("车内${values[0]}")
                        if (values[1] >= 0) add("车外${values[1]}")
                    }
                    when (anion) {
                        BYDAutoPM2p5Device.STATE_OPEN -> add("负离子开启")
                        BYDAutoPM2p5Device.STATE_CLOSE -> add("负离子关闭")
                    }
                }
                if (pmParts.isNotEmpty()) {
                    parts.add("PM2.5：${pmParts.joinToString("，")}")
                } else if (scope == StatusScope.PM25) {
                    parts.add("PM2.5：暂不可读取")
                }
            } else if (scope == StatusScope.PM25) {
                parts.add("PM2.5：接口未连接")
            }
        }

        if (scope == StatusScope.FEATURES) {
            val featParts = mutableListOf<String>()
            val engine = BYDAutoEngineDevice(appContext)
            if (engine.isAvailable) {
                val simState = engine.getEngineVoiceSimulatorState()
                val simText = when (simState) {
                    BYDAutoEngineDevice.ENGINE_VOICE_SIMULATOR_ON -> "开启"
                    BYDAutoEngineDevice.ENGINE_VOICE_SIMULATOR_OFF -> "关闭"
                    else -> "未知"
                }
                val src = engine.getEngineSimulatorVoiceSource()
                val srcText = if (src > 0) "（音源$src）" else ""
                featParts.add("引擎模拟音$simText$srcText")
            }
            val setting = BYDCoreService.settingDevice ?: BYDAutoSettingDevice(appContext)
            if (setting.isAvailable) {
                val wheelHeat = when (setting.getSteeringWheelHeatingState()) {
                    BYDAutoSettingDevice.STEERING_HEAT_ON -> "开启"
                    BYDAutoSettingDevice.STEERING_HEAT_OFF -> "关闭"
                    else -> "未知"
                }
                val feedback = when (setting.getEnergyFeedback()) {
                    1 -> "标准"
                    2 -> "较大"
                    else -> "未知"
                }
                featParts.add("方向盘加热$wheelHeat")
                featParts.add("能量回馈$feedback")
            }
            val light = BYDAutoLightDevice(appContext)
            if (light.isAvailable) {
                val drl = when (light.getDayTimeLightState()) {
                    1 -> "开启"
                    0 -> "关闭"
                    else -> "未知"
                }
                featParts.add("日行灯$drl")
            }
            if (featParts.isNotEmpty()) {
                parts.add("扩展功能：${featParts.joinToString("，")}")
            } else {
                parts.add("扩展功能：接口未连接")
            }
        }

        val ok = parts.isNotEmpty() && !(parts.size == 1 && parts[0].contains("接口未连接"))
        val message = if (parts.isNotEmpty()) parts.joinToString("；") else "当前未检测到可用的车辆状态接口"
        return VehicleOpResult(ok = ok, message = message)
    }

    private fun resolveCurrentTemp(ac: BYDAutoAcDevice, area: Int, cached: Int): Int {
        val raw = ac.getTemprature(area)
        return when {
            raw in BYDAutoAcDevice.TEMP_MIN_C..BYDAutoAcDevice.TEMP_MAX_C -> raw
            cached in BYDAutoAcDevice.TEMP_MIN_C..BYDAutoAcDevice.TEMP_MAX_C -> cached
            else -> 24
        }
    }

    override fun controlDoorLock(lock: Boolean): VehicleOpResult {
        val door = BYDCoreService.doorLockDevice ?: BYDAutoDoorLockDevice(appContext)
        if (!door.isAvailable) {
            return VehicleOpResult(false, "当前设备未检测到比亚迪门锁控制接口")
        }
        val result = door.setLocked(lock)
        if (result < 0) {
            return VehicleOpResult(false, "门锁指令发送失败")
        }
        FileLogger.i(TAG, "controlDoorLock lock=$lock invoked")
        return VehicleOpResult(true, if (lock) "已发送全车落锁指令" else "已发送全车解锁指令")
    }

    private fun combineResults(first: Int, second: Int): Int {
        return when {
            first >= 0 && second >= 0 -> 0
            first < 0 -> first
            else -> second
        }
    }

    private fun formatDoor(state: Int): String = when (state) {
        0 -> "已关"
        1 -> "未关"
        else -> "未知"
    }

    companion object {
        private const val TAG = "BydVehicleBackend"
    }
}
