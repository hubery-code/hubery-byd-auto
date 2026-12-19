package com.hubery.byd.auto.voice

import org.json.JSONObject

data class VoiceToolExecutionOutcome(
    val output: VoiceToolCallOutput,
    val ok: Boolean,
    val badgeText: String,
    val shouldCloseSessionAfterReply: Boolean = false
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
            VoiceVehicleToolRegistry.TOOL_NAVIGATE_PRESET -> executeNavigate(call.callId, args)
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
            windLevel = args.optIntOrNull("wind_level"),
            cycleMode = args.optNonBlankString("cycle_mode"),
            windMode = args.optNonBlankString("wind_mode"),
            autoMode = args.optBooleanOrNull("auto_mode"),
            defrostFront = args.optBooleanOrNull("defrost_front"),
            defrostRear = args.optBooleanOrNull("defrost_rear"),
            ventilation = args.optBooleanOrNull("ventilation")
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
            ?: return outcome(callId, false, "缺少座椅档位 level（0~2）", "座椅档位缺失")

        val op = backend.controlSeat(seat, feature, level)
        return outcome(callId, op.ok, op.message, op.message)
    }

    private fun executeNavigate(callId: String, args: JSONObject): VoiceToolExecutionOutcome {
        val destination = NavPreset.fromId(args.optString("destination"))
            ?: return outcome(callId, false, "缺少或不支持的目的地 destination", "导航参数无效")
        val op = backend.navigatePreset(destination)
        return outcome(callId, op.ok, op.message, op.message)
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
        shouldCloseSessionAfterReply: Boolean = false
    ): VoiceToolExecutionOutcome {
        val payload = JSONObject()
            .put("ok", ok)
            .put("detail", detail)
            .toString()
        return VoiceToolExecutionOutcome(
            output = VoiceToolCallOutput(callId = callId, resultText = payload),
            ok = ok,
            badgeText = badgeText,
            shouldCloseSessionAfterReply = shouldCloseSessionAfterReply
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
