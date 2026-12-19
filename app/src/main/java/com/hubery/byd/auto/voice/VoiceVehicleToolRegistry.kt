package com.hubery.byd.auto.voice

import org.json.JSONArray
import org.json.JSONObject

object VoiceVehicleToolRegistry {
    const val TOOL_CONTROL_WINDOW = "control_window"
    const val TOOL_CONTROL_SUNROOF = "control_sunroof"
    const val TOOL_CONTROL_AC = "control_ac"
    const val TOOL_CONTROL_SEAT = "control_seat"
    const val TOOL_NAVIGATE_PRESET = "navigate_preset"
    const val TOOL_QUERY_STATUS = "query_vehicle_status"
    const val TOOL_CONTROL_DOOR_LOCK = "control_door_lock"
    const val TOOL_END_SESSION = "end_voice_session"

    fun buildToolsJsonArray(allowDoorLock: Boolean): JSONArray {
        val tools = JSONArray()
        tools.put(controlWindowTool())
        tools.put(controlSunroofTool())
        tools.put(controlAcTool())
        tools.put(controlSeatTool())
        tools.put(navigatePresetTool())
        tools.put(queryStatusTool())
        if (allowDoorLock) {
            tools.put(controlDoorLockTool())
        }
        tools.put(endSessionTool())
        return tools
    }

    private fun controlWindowTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "target",
                JSONObject()
                    .put("type", "string")
                    .put(
                        "enum",
                        JSONArray(listOf("driver", "passenger", "rear_left", "rear_right", "left_side", "right_side", "all"))
                    )
                    .put(
                        "description",
                        "目标车窗：driver=主驾(左前)，passenger=副驾(右前)，rear_left=左后，rear_right=右后，left_side=左侧两扇，right_side=右侧两扇，all=全部。"
                    )
            )
            .put(
                "action",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("open_full", "open_half", "ventilate", "close", "stop")))
                    .put("description", "动作：open_full=全开/打开，open_half=半开，ventilate=透气/留缝，close=关闭，stop=停止。")
            )

        return functionTool(
            name = TOOL_CONTROL_WINDOW,
            description = "控制比亚迪车窗开合。重要：当用户只说“打开左边车窗”/“关闭左边车窗”/“打开右边车窗”而没有明确是前窗、后窗还是两扇一起时，禁止调用此工具，必须先追问确认（左前主驾、左后，还是左侧两个）。仅在位置明确或用户确认后调用。",
            properties = properties,
            required = listOf("target", "action")
        )
    }

    private fun controlSunroofTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "part",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("moonroof", "sunshade")))
                    .put("description", "部件：moonroof=天窗，sunshade=遮阳帘。")
            )
            .put(
                "action",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("open", "open_half", "ventilate", "close", "stop")))
                    .put("description", "动作：open=打开，open_half=半开，ventilate=透气/起翘，close=关闭，stop=停止。")
            )

        return functionTool(
            name = TOOL_CONTROL_SUNROOF,
            description = "控制天窗或遮阳帘。",
            properties = properties,
            required = listOf("part", "action")
        )
    }

    private fun controlAcTool(): JSONObject {
        val properties = JSONObject()
            .put("power", JSONObject().put("type", "boolean").put("description", "前排空调开关，true=开，false=关。"))
            .put("rear_power", JSONObject().put("type", "boolean").put("description", "后排空调开关，true=开，false=关。"))
            .put("driver_temp", JSONObject().put("type", "integer").put("description", "主驾目标温度，范围 18~32。"))
            .put("passenger_temp", JSONObject().put("type", "integer").put("description", "副驾目标温度，范围 18~32。"))
            .put("wind_level", JSONObject().put("type", "integer").put("description", "风量档位，范围 1~7。"))
            .put(
                "cycle_mode",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("inner", "outer")))
                    .put("description", "循环模式：inner=内循环，outer=外循环。")
            )
            .put(
                "wind_mode",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("face", "foot", "face_foot", "defrost")))
                    .put("description", "出风模式：face=吹面，foot=吹脚，face_foot=吹面吹脚，defrost=除霜除雾。")
            )
            .put("auto_mode", JSONObject().put("type", "boolean").put("description", "true=自动空调，false=手动空调。"))
            .put("defrost_front", JSONObject().put("type", "boolean").put("description", "前挡除霜开关。"))
            .put("defrost_rear", JSONObject().put("type", "boolean").put("description", "后挡除霜开关。"))
            .put("ventilation", JSONObject().put("type", "boolean").put("description", "空调通风开关。"))

        return functionTool(
            name = TOOL_CONTROL_AC,
            description = "控制车辆空调（开关、后排空调、主副驾温度、风量、内外循环、吹风模式、自动/手动、前后除霜、通风）。至少传一个需要调整的字段。",
            properties = properties,
            required = emptyList()
        )
    }

    private fun controlSeatTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "seat",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("driver", "passenger")))
                    .put("description", "座椅位置：driver=主驾，passenger=副驾。")
            )
            .put(
                "feature",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("ventilation", "heating")))
                    .put("description", "功能：ventilation=通风，heating=加热。")
            )
            .put(
                "level",
                JSONObject()
                    .put("type", "integer")
                    .put("description", "档位：0=关闭，1=一档/低档，2=二档/高档。")
            )

        return functionTool(
            name = TOOL_CONTROL_SEAT,
            description = "控制主驾或副驾座椅通风与加热档位。",
            properties = properties,
            required = listOf("seat", "feature", "level")
        )
    }

    private fun navigatePresetTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "destination",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("home", "company")))
                    .put("description", "预设目的地：home=回家，company=去公司。")
            )

        return functionTool(
            name = TOOL_NAVIGATE_PRESET,
            description = "使用车机高德地图发起回家或去公司导航。",
            properties = properties,
            required = listOf("destination")
        )
    }

    private fun queryStatusTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "scope",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("all", "ac", "bodywork", "battery")))
                    .put("description", "查询范围：all=综合，ac=空调，bodywork=车门车身，battery=电量。")
            )

        return functionTool(
            name = TOOL_QUERY_STATUS,
            description = "查询当前车辆空调、车门或电量状态。",
            properties = properties,
            required = emptyList()
        )
    }

    private fun controlDoorLockTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "action",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("lock", "unlock")))
                    .put("description", "门锁动作：lock=全车锁门，unlock=全车解锁。")
            )

        return functionTool(
            name = TOOL_CONTROL_DOOR_LOCK,
            description = "控制全车门锁锁定或解锁（高安全操作）。",
            properties = properties,
            required = listOf("action")
        )
    }

    private fun endSessionTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "reason",
                JSONObject()
                    .put("type", "string")
                    .put("description", "用户表达结束对话的原因。")
            )

        return functionTool(
            name = TOOL_END_SESSION,
            description = "仅在用户明确表示退出、再见、拜拜、不聊了、关闭语音助手时调用，以在回复后自动结束通话。",
            properties = properties,
            required = listOf("reason")
        )
    }

    private fun functionTool(
        name: String,
        description: String,
        properties: JSONObject,
        required: List<String>
    ): JSONObject {
        val params = JSONObject()
            .put("type", "object")
            .put("properties", properties)
        if (required.isNotEmpty()) {
            params.put("required", JSONArray(required))
        }
        return JSONObject()
            .put("type", "function")
            .put("name", name)
            .put("description", description)
            .put("parameters", params)
    }
}
