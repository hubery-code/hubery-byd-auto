package com.hubery.byd.auto.voice

import android.content.Context
import android.os.SystemClock
import android.view.KeyEvent
import com.hubery.byd.auto.manager.CarAppLauncher
import com.hubery.byd.auto.manager.CarMediaController
import com.hubery.byd.auto.manager.MapNavigationManager
import com.hubery.byd.auto.manager.SodaMusicVoiceController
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

    override fun navigateTo(action: NavAction, destination: String?): VehicleOpResult {
        val dest = destination?.trim().orEmpty()
        return when (action) {
            NavAction.NAVIGATE -> {
                if (dest.isEmpty()) {
                    return VehicleOpResult(false, "请告诉我需要导航的目的地")
                }
                val ok = MapNavigationManager.navigateToKeyword(appContext, dest)
                FileLogger.i(TAG, "navigateTo action=navigate dest=$dest ok=$ok")
                if (ok) {
                    VehicleOpResult(true, "已发起前往「$dest」的导航")
                } else {
                    VehicleOpResult(false, "未找到可用的高德地图应用，无法导航到「$dest」")
                }
            }
            NavAction.SEARCH_NEARBY -> {
                if (dest.isEmpty()) {
                    return VehicleOpResult(false, "请告诉我要搜索的附近地点")
                }
                val ok = MapNavigationManager.searchNearby(appContext, dest)
                FileLogger.i(TAG, "navigateTo action=search_nearby keyword=$dest ok=$ok")
                if (ok) {
                    VehicleOpResult(true, "已在地图中搜索附近的「$dest」")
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
            closeSessionAfterReply = true,
            postCloseAction = {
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
                    closeSessionAfterReply = true,
                    postCloseAction = {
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
