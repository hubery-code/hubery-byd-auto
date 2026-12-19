package com.hubery.byd.auto.voice

import android.content.Context
import com.hubery.byd.auto.manager.MapNavigationManager
import com.hubery.byd.auto.manager.VehicleStateManager
import com.hubery.byd.auto.sdk.BYDAutoAcDevice
import com.hubery.byd.auto.sdk.BYDAutoBodyworkDevice
import com.hubery.byd.auto.sdk.BYDAutoDoorLockDevice
import com.hubery.byd.auto.sdk.BYDAutoSettingDevice
import com.hubery.byd.auto.service.BYDCoreService
import com.hubery.byd.auto.util.FileLogger

class BydVehicleControlBackend(context: Context) : VehicleControlBackend {

    private val appContext = context.applicationContext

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
            val temp = raw.coerceIn(18, 32)
            record(
                "主驾温度设为${temp}度",
                ac.setAcTemperature(BYDAutoAcDevice.AREA_DRIVER, temp, 1, 1)
            ) {
                stateManager.acDriverTemp = temp
            }
        }

        request.passengerTemp?.let { raw ->
            val temp = raw.coerceIn(18, 32)
            record(
                "副驾温度设为${temp}度",
                ac.setAcTemperature(BYDAutoAcDevice.AREA_PASSENGER, temp, 1, 1)
            ) {
                stateManager.acPassengerTemp = temp
            }
        }

        request.windLevel?.let { raw ->
            val level = raw.coerceIn(1, 7)
            record("风量设为${level}档", ac.setAcWindLevel(level)) {
                stateManager.acWindLevel = level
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

    override fun controlSeat(seat: SeatTarget, feature: SeatFeature, level: Int): VehicleOpResult {
        val setting = BYDCoreService.settingDevice ?: BYDAutoSettingDevice(appContext)
        if (!setting.isAvailable) {
            return VehicleOpResult(false, "当前设备未检测到比亚迪座椅控制接口")
        }

        val area = when (seat) {
            SeatTarget.DRIVER -> BYDAutoSettingDevice.SEAT_DRIVER
            SeatTarget.PASSENGER -> BYDAutoSettingDevice.SEAT_PASSENGER
        }
        val safeLevel = level.coerceIn(0, 2)
        val sdkState = when (safeLevel) {
            0 -> BYDAutoSettingDevice.SEAT_STATE_OFF
            1 -> BYDAutoSettingDevice.SEAT_STATE_LOW
            else -> BYDAutoSettingDevice.SEAT_STATE_HIGH
        }

        val ret = when (feature) {
            SeatFeature.VENTILATION -> setting.setSeatVentilatingState(area, sdkState)
            SeatFeature.HEATING -> setting.setSeatHeatingState(area, sdkState)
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
                parts.add("车门：主驾$driverDoor，副驾$passengerDoor")
            } else if (scope == StatusScope.BODYWORK) {
                parts.add("车身状态：接口未连接")
            }
        }

        val ok = ac?.isAvailable == true || body?.isAvailable == true
        val message = if (parts.isNotEmpty()) parts.joinToString("；") else "当前未检测到可用的车辆状态接口"
        return VehicleOpResult(ok = ok, message = message)
    }

    override fun controlDoorLock(lock: Boolean): VehicleOpResult {
        val door = BYDCoreService.doorLockDevice ?: BYDAutoDoorLockDevice(appContext)
        if (!door.isAvailable) {
            return VehicleOpResult(false, "当前设备未检测到比亚迪门锁控制接口")
        }
        if (lock) {
            door.lockDoors()
        } else {
            door.unlockDoors()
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
