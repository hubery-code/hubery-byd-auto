package com.hubery.byd.auto.voice

import org.json.JSONObject

data class VoiceToolExecutionOutcome(
    val output: VoiceToolCallOutput,
    val ok: Boolean,
    val badgeText: String,
    val shouldCloseSessionAfterReply: Boolean = false,
    val postCloseAction: (() -> Unit)? = null,
    val shouldReleaseAudioFocusAfterReply: Boolean = false,
    val postReplyAction: (() -> Unit)? = null
)

class VoiceVehicleToolExecutor(
    private val backend: VehicleControlBackend
) {
    fun execute(call: VoiceToolCallRequest, allowDoorLock: Boolean): VoiceToolExecutionOutcome {
        val args = try {
            if (call.argumentsJson.isBlank()) JSONObject() else JSONObject(call.argumentsJson)
        } catch (e: Exception) {
            return outcome(
                callId = call.callId,
                ok = false,
                detail = "工具参数不是有效 JSON",
                badgeText = "参数解析失败"
            )
        }

        return when (call.name) {
            VoiceVehicleToolRegistry.TOOL_CONTROL_WINDOW -> executeWindow(call.callId, args)
            VoiceVehicleToolRegistry.TOOL_CONTROL_SUNROOF -> executeSunroof(call.callId, args)
            VoiceVehicleToolRegistry.TOOL_CONTROL_AC -> executeAc(call.callId, args)
            VoiceVehicleToolRegistry.TOOL_CONTROL_SEAT -> executeSeat(call.callId, args)
            VoiceVehicleToolRegistry.TOOL_CONTROL_SYSTEM_UI -> executeSystemUi(call.callId, args)
            VoiceVehicleToolRegistry.TOOL_CONTROL_VEHICLE_FEATURE -> executeVehicleFeature(call.callId, args)
            VoiceVehicleToolRegistry.TOOL_NAVIGATE_PRESET -> executeNavigate(call.callId, args)
            VoiceVehicleToolRegistry.TOOL_NAVIGATE_TO -> executeNavigateTo(call.callId, args)
            VoiceVehicleToolRegistry.TOOL_OPEN_APP -> executeOpenApp(call.callId, args)
            VoiceVehicleToolRegistry.TOOL_PLAY_MUSIC -> executePlayMusic(call.callId, args)
            VoiceVehicleToolRegistry.TOOL_CONTROL_MEDIA -> executeControlMedia(call.callId, args)
            VoiceVehicleToolRegistry.TOOL_QUERY_STATUS -> executeQueryStatus(call.callId, args)
            VoiceVehicleToolRegistry.TOOL_CONTROL_DOOR_LOCK -> executeDoorLock(call.callId, args, allowDoorLock)
            VoiceVehicleToolRegistry.TOOL_END_SESSION -> outcome(
                callId = call.callId,
                ok = true,
                detail = "即将结束语音对话",
                badgeText = "对话即将结束",
                shouldCloseSessionAfterReply = true
            )
            else -> outcome(
                callId = call.callId,
                ok = false,
                detail = "未注册的工具：${call.name}",
                badgeText = "未知指令"
            )
        }
    }

    private fun executeWindow(callId: String, args: JSONObject): VoiceToolExecutionOutcome {
        val target = WindowTarget.fromId(args.optString("target"))
            ?: return outcome(callId, false, "缺少或不支持的车窗目标参数 target", "车窗参数无效")
        val action = WindowAction.fromId(args.optString("action"))
            ?: return outcome(callId, false, "缺少或不支持的车窗动作参数 action", "车窗参数无效")

        val op = backend.controlWindow(target, action)
        return outcome(callId, op.ok, op.message, op.message)
    }

    private fun executeSunroof(callId: String, args: JSONObject): VoiceToolExecutionOutcome {
        val part = SunroofPart.fromId(args.optString("part"))
            ?: return outcome(callId, false, "缺少或不支持的部件参数 part", "天窗参数无效")
        val action = SunroofAction.fromId(args.optString("action"))
            ?: return outcome(callId, false, "缺少或不支持的动作参数 action", "天窗参数无效")

        val op = backend.controlSunroof(part, action)
        return outcome(callId, op.ok, op.message, op.message)
    }

    private fun executeAc(callId: String, args: JSONObject): VoiceToolExecutionOutcome {
        val request = AcControlRequest(
            power = args.optBooleanOrNull("power"),
            rearPower = args.optBooleanOrNull("rear_power"),
            driverTemp = args.optIntOrNull("driver_temp"),
            passengerTemp = args.optIntOrNull("passenger_temp"),
            driverTempDelta = args.optIntOrNull("driver_temp_delta"),
            passengerTempDelta = args.optIntOrNull("passenger_temp_delta"),
            windLevel = args.optIntOrNull("wind_level"),
            windLevelDelta = args.optIntOrNull("wind_level_delta"),
            cycleMode = args.optNonBlankString("cycle_mode"),
            windMode = args.optNonBlankString("wind_mode"),
            autoMode = args.optBooleanOrNull("auto_mode"),
            defrostFront = args.optBooleanOrNull("defrost_front"),
            defrostRear = args.optBooleanOrNull("defrost_rear"),
            ventilation = args.optBooleanOrNull("ventilation"),
            compressor = args.optBooleanOrNull("compressor"),
            maxCooling = args.optBooleanOrNull("max_cooling"),
            dualZoneSync = args.optBooleanOrNull("dual_zone_sync"),
            rearWindLevel = args.optIntOrNull("rear_wind_level"),
            rearLock = args.optBooleanOrNull("rear_lock"),
            quickClean = args.optBooleanOrNull("quick_clean"),
            autoClean = args.optBooleanOrNull("auto_clean"),
            anion = args.optBooleanOrNull("anion")
        )
        if (!request.hasAnyField()) {
            return outcome(callId, false, "请至少指定一个空调控制参数", "空调参数为空")
        }
        val op = backend.controlAc(request)
        return outcome(callId, op.ok, op.message, op.message)
    }

    private fun executeSeat(callId: String, args: JSONObject): VoiceToolExecutionOutcome {
        val seat = SeatTarget.fromId(args.optString("seat"))
            ?: return outcome(callId, false, "缺少或不支持的座椅位置 seat", "座椅参数无效")
        val feature = SeatFeature.fromId(args.optString("feature"))
            ?: return outcome(callId, false, "缺少或不支持的座椅功能 feature", "座椅参数无效")
        val level = args.optIntOrNull("level")
        val levelDelta = args.optIntOrNull("level_delta")
        val massageMode = args.optNonBlankString("massage_mode")?.let { raw ->
            MassageMode.fromId(raw)
                ?: return outcome(callId, false, "不支持的按摩模式 massage_mode：$raw", "按摩模式无效")
        }
        if (feature != SeatFeature.MASSAGE) {
            if (level == null) {
                return outcome(callId, false, "缺少座椅档位 level（0~2）", "座椅档位缺失")
            }
            if (levelDelta != null || massageMode != null) {
                return outcome(callId, false, "档位增量与按摩模式仅适用于按摩功能", "座椅参数无效")
            }
        }
        if (feature == SeatFeature.MASSAGE && level != null && levelDelta != null) {
            return outcome(callId, false, "按摩档位 level 与相对增量 level_delta 不能同时传入", "按摩参数无效")
        }
        val effectiveLevel = if (
            feature == SeatFeature.MASSAGE && level == null && levelDelta == null && massageMode == null
        ) {
            1
        } else {
            level
        }

        val op = backend.controlSeat(seat, feature, effectiveLevel, massageMode, levelDelta)
        return outcome(callId, op.ok, op.message, op.message)
    }

    private fun executeSystemUi(callId: String, args: JSONObject): VoiceToolExecutionOutcome {
        val rawAction = args.optNonBlankString("action")
            ?: return outcome(callId, false, "缺少系统界面动作 action", "系统动作缺失")
        val action = SystemUiAction.fromId(rawAction)
            ?: return outcome(callId, false, "不支持的系统界面动作 action：$rawAction", "系统动作无效")
        val firstApp = args.optNonBlankString("first_app")
        val secondApp = args.optNonBlankString("second_app")
        val op = backend.controlSystemUi(action, firstApp, secondApp)
        return outcome(
            callId,
            op.ok,
            op.message,
            op.message,
            op.closeSessionAfterReply,
            op.postCloseAction,
            op.releaseAudioFocusAfterReply,
            op.postReplyAction
        )
    }

    private fun executeVehicleFeature(callId: String, args: JSONObject): VoiceToolExecutionOutcome {
        val request = VehicleFeatureRequest(
            engineSound = args.optBooleanOrNull("engine_sound"),
            engineSoundSource = args.optIntOrNull("engine_sound_source"),
            steeringWheelHeating = args.optBooleanOrNull("steering_wheel_heating"),
            daytimeLight = args.optBooleanOrNull("daytime_light"),
            energyFeedback = args.optNonBlankString("energy_feedback")
        )
        if (!request.hasAnyField()) {
            return outcome(callId, false, "请至少指定一个车辆扩展功能参数", "功能参数为空")
        }
        val op = backend.controlVehicleFeature(request)
        return outcome(
            callId,
            op.ok,
            op.message,
            op.message,
            op.closeSessionAfterReply,
            op.postCloseAction,
            op.releaseAudioFocusAfterReply,
            op.postReplyAction
        )
    }

    private fun executeNavigate(callId: String, args: JSONObject): VoiceToolExecutionOutcome {
        val destination = NavPreset.fromId(args.optString("destination"))
            ?: return outcome(callId, false, "缺少或不支持的目的地 destination", "导航参数无效")
        val op = backend.navigatePreset(destination)
        return outcome(callId, op.ok, op.message, op.message)
    }

    private fun executeNavigateTo(callId: String, args: JSONObject): VoiceToolExecutionOutcome {
        val rawAction = args.optNonBlankString("action") ?: "navigate"
        val action = NavAction.fromId(rawAction)
            ?: return outcome(callId, false, "不支持的导航动作 action：$rawAction", "导航参数无效")
        val destination = args.optNonBlankString("destination")
        if ((action == NavAction.NAVIGATE || action == NavAction.SEARCH_NEARBY) && destination == null) {
            return outcome(callId, false, "缺少目的地或搜索关键词 destination", "导航目的地缺失")
        }
        val op = backend.navigateTo(action, destination)
        return outcome(
            callId,
            op.ok,
            op.message,
            op.message,
            op.closeSessionAfterReply,
            op.postCloseAction,
            op.releaseAudioFocusAfterReply,
            op.postReplyAction
        )
    }

    private fun executeOpenApp(callId: String, args: JSONObject): VoiceToolExecutionOutcome {
        val appName = args.optNonBlankString("app_name")
            ?: return outcome(callId, false, "缺少应用名称参数 app_name", "应用名称缺失")
        val op = backend.openApp(appName)
        return outcome(
            callId,
            op.ok,
            op.message,
            op.message,
            op.closeSessionAfterReply,
            op.postCloseAction,
            op.releaseAudioFocusAfterReply,
            op.postReplyAction
        )
    }

    private fun executePlayMusic(callId: String, args: JSONObject): VoiceToolExecutionOutcome {
        val rawMode = args.optNonBlankString("mode") ?: "search"
        val mode = MusicPlayMode.fromId(rawMode)
            ?: return outcome(callId, false, "不支持的点歌模式 mode：$rawMode", "点歌参数无效")
        val song = args.optNonBlankString("song")
        val artist = args.optNonBlankString("artist")
        val keyword = args.optNonBlankString("keyword")
        val playlist = args.optNonBlankString("playlist")
        val app = args.optNonBlankString("app")

        if (mode == MusicPlayMode.SEARCH && song == null && artist == null && keyword == null) {
            return outcome(callId, false, "搜索点歌时请至少提供歌名 song、歌手 artist 或关键词 keyword", "点歌参数缺失")
        }
        if (mode == MusicPlayMode.PLAYLIST && playlist == null) {
            return outcome(callId, false, "播放歌单时缺少歌单名称 playlist", "歌单名称缺失")
        }

        val op = backend.playMusic(
            MusicPlayRequest(
                mode = mode,
                song = song,
                artist = artist,
                keyword = keyword,
                playlist = playlist,
                app = app
            )
        )
        return outcome(
            callId,
            op.ok,
            op.message,
            op.message,
            op.closeSessionAfterReply,
            op.postCloseAction,
            op.releaseAudioFocusAfterReply,
            op.postReplyAction
        )
    }

    private fun executeControlMedia(callId: String, args: JSONObject): VoiceToolExecutionOutcome {
        val rawAction = args.optNonBlankString("action")
            ?: return outcome(callId, false, "缺少媒体控制动作 action", "媒体参数无效")
        val action = MediaAction.fromId(rawAction)
            ?: return outcome(callId, false, "不支持的媒体控制动作 action：$rawAction", "媒体参数无效")
        val volumePercent = args.optIntOrNull("volume_percent")
        if (action == MediaAction.SET_VOLUME && volumePercent == null) {
            return outcome(callId, false, "设置音量时缺少 volume_percent 参数（0~100）", "音量参数缺失")
        }
        val step = args.optIntOrNull("step")
        val op = backend.controlMedia(action, volumePercent, step)
        return outcome(
            callId,
            op.ok,
            op.message,
            op.message,
            op.closeSessionAfterReply,
            op.postCloseAction,
            op.releaseAudioFocusAfterReply,
            op.postReplyAction
        )
    }

    private fun executeQueryStatus(callId: String, args: JSONObject): VoiceToolExecutionOutcome {
        val scope = StatusScope.fromId(args.optString("scope", "all"))
        val op = backend.queryVehicleStatus(scope)
        return outcome(callId, op.ok, op.message, "已查询车辆状态")
    }

    private fun executeDoorLock(
        callId: String,
        args: JSONObject,
        allowDoorLock: Boolean
    ): VoiceToolExecutionOutcome {
        if (!allowDoorLock) {
            return outcome(
                callId = callId,
                ok = false,
                detail = "出于安全考虑，当前未开启语音控制门锁权限",
                badgeText = "门锁语音控制未开启"
            )
        }
        val lock = when (args.optString("action").trim().lowercase()) {
            "lock" -> true
            "unlock" -> false
            else -> return outcome(callId, false, "缺少或不支持的门锁动作 action", "门锁参数无效")
        }
        val op = backend.controlDoorLock(lock)
        return outcome(callId, op.ok, op.message, op.message)
    }

    private fun outcome(
        callId: String,
        ok: Boolean,
        detail: String,
        badgeText: String,
        shouldCloseSessionAfterReply: Boolean = false,
        postCloseAction: (() -> Unit)? = null,
        shouldReleaseAudioFocusAfterReply: Boolean = false,
        postReplyAction: (() -> Unit)? = null
    ): VoiceToolExecutionOutcome {
        val payload = JSONObject()
            .put("ok", ok)
            .put("detail", detail)
            .toString()
        return VoiceToolExecutionOutcome(
            output = VoiceToolCallOutput(callId = callId, resultText = payload),
            ok = ok,
            badgeText = badgeText,
            shouldCloseSessionAfterReply = shouldCloseSessionAfterReply,
            postCloseAction = postCloseAction,
            shouldReleaseAudioFocusAfterReply = shouldReleaseAudioFocusAfterReply,
            postReplyAction = postReplyAction
        )
    }

    private fun JSONObject.optBooleanOrNull(key: String): Boolean? {
        if (!has(key) || isNull(key)) return null
        val value = opt(key)
        return when (value) {
            is Boolean -> value
            is String -> when (value.trim().lowercase()) {
                "true" -> true
                "false" -> false
                else -> null
            }
            else -> null
        }
    }

    private fun JSONObject.optIntOrNull(key: String): Int? {
        if (!has(key) || isNull(key)) return null
        val value = opt(key)
        return when (value) {
            is Number -> value.toInt()
            is String -> value.trim().toIntOrNull()
            else -> null
        }
    }

    private fun JSONObject.optNonBlankString(key: String): String? {
        if (!has(key) || isNull(key)) return null
        return optString(key).trim().takeIf { it.isNotEmpty() }
    }
}
