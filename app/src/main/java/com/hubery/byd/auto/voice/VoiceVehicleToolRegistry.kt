package com.hubery.byd.auto.voice

import org.json.JSONArray
import org.json.JSONObject

object VoiceVehicleToolRegistry {
    const val TOOL_CONTROL_WINDOW = "control_window"
    const val TOOL_CONTROL_SUNROOF = "control_sunroof"
    const val TOOL_CONTROL_AC = "control_ac"
    const val TOOL_CONTROL_SEAT = "control_seat"
    const val TOOL_CONTROL_SYSTEM_UI = "control_system_ui"
    const val TOOL_CONTROL_VEHICLE_FEATURE = "control_vehicle_feature"
    const val TOOL_NAVIGATE_PRESET = "navigate_preset"
    const val TOOL_NAVIGATE_TO = "navigate_to"
    const val TOOL_OPEN_APP = "open_app"
    const val TOOL_PLAY_MUSIC = "play_music"
    const val TOOL_CONTROL_MEDIA = "control_media"
    const val TOOL_QUERY_STATUS = "query_vehicle_status"
    const val TOOL_CONTROL_DOOR_LOCK = "control_door_lock"
    const val TOOL_END_SESSION = "end_voice_session"

    fun buildToolsJsonArray(allowDoorLock: Boolean): JSONArray {
        val tools = JSONArray()
        tools.put(controlWindowTool())
        tools.put(controlSunroofTool())
        tools.put(controlAcTool())
        tools.put(controlSeatTool())
        tools.put(controlSystemUiTool())
        tools.put(controlVehicleFeatureTool())
        tools.put(navigatePresetTool())
        tools.put(navigateToTool())
        tools.put(openAppTool())
        tools.put(playMusicTool())
        tools.put(controlMediaTool())
        tools.put(queryStatusTool())
        if (allowDoorLock) {
            tools.put(controlDoorLockTool())
        }
        tools.put(endSessionTool())
        return tools
    }

    fun buildStepFunToolsJsonArray(allowDoorLock: Boolean): JSONArray {
        val source = buildToolsJsonArray(allowDoorLock)
        val wrapped = JSONArray()
        for (index in 0 until source.length()) {
            val tool = source.getJSONObject(index)
            val function = JSONObject()
                .put("name", tool.getString("name"))
                .put("description", tool.getString("description"))
                .put("parameters", tool.getJSONObject("parameters"))
            wrapped.put(
                JSONObject()
                    .put("type", "function")
                    .put("function", function)
            )
        }
        return wrapped
    }

    /**
     * 面向小上下文窗口实时模型（如 GLM-Realtime 8K）的精简工具定义。
     * 严格保留所有工具名、参数键、类型、枚举与 required 列表，仅压缩冗长描述文案。
     */
    fun buildCompactToolsJsonArray(allowDoorLock: Boolean): JSONArray {
        val tools = JSONArray()
        tools.put(compactControlWindowTool())
        tools.put(compactControlSunroofTool())
        tools.put(compactControlAcTool())
        tools.put(compactControlSeatTool())
        tools.put(compactControlSystemUiTool())
        tools.put(compactControlVehicleFeatureTool())
        tools.put(compactNavigatePresetTool())
        tools.put(compactNavigateToTool())
        tools.put(compactOpenAppTool())
        tools.put(compactPlayMusicTool())
        tools.put(compactControlMediaTool())
        tools.put(compactQueryStatusTool())
        if (allowDoorLock) {
            tools.put(compactControlDoorLockTool())
        }
        tools.put(compactEndSessionTool())
        return tools
    }

    private fun compactControlWindowTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "target",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("driver", "passenger", "rear_left", "rear_right", "left_side", "right_side", "all")))
                    .put("description", "driver主驾/passenger副驾/rear_left左后/rear_right右后/left_side左侧/right_side右侧/all全部")
            )
            .put(
                "action",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("open_full", "open_half", "ventilate", "close", "stop")))
                    .put("description", "open_full全开/open_half半开/ventilate透气/close关/stop停")
            )
        return functionTool(
            name = TOOL_CONTROL_WINDOW,
            description = "控制车窗；仅说左/右边且未说明前后时先追问",
            properties = properties,
            required = listOf("target", "action")
        )
    }

    private fun compactControlSunroofTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "part",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("moonroof", "sunshade")))
                    .put("description", "moonroof天窗/sunshade天幕或遮阳帘")
            )
            .put(
                "action",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("open", "open_half", "ventilate", "close", "stop")))
                    .put("description", "open开/open_half半开/ventilate透气/close关/stop停")
            )
        return functionTool(
            name = TOOL_CONTROL_SUNROOF,
            description = "控制天窗(moonroof)或天幕/遮阳帘(sunshade)",
            properties = properties,
            required = listOf("part", "action")
        )
    }

    private fun compactControlAcTool(): JSONObject {
        val properties = JSONObject()
            .put("power", JSONObject().put("type", "boolean").put("description", "前空调开关"))
            .put("rear_power", JSONObject().put("type", "boolean").put("description", "后空调开关"))
            .put("driver_temp", JSONObject().put("type", "integer").put("description", "主驾温度17-33"))
            .put("passenger_temp", JSONObject().put("type", "integer").put("description", "副驾温度17-33"))
            .put("driver_temp_delta", JSONObject().put("type", "integer").put("description", "主驾调温±"))
            .put("passenger_temp_delta", JSONObject().put("type", "integer").put("description", "副驾调温±"))
            .put("wind_level", JSONObject().put("type", "integer").put("description", "风量1-7"))
            .put("wind_level_delta", JSONObject().put("type", "integer").put("description", "风量±"))
            .put(
                "cycle_mode",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("inner", "outer")))
                    .put("description", "内inner/外outer")
            )
            .put(
                "wind_mode",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("face", "foot", "face_foot", "defrost", "foot_defrost", "face_foot_defrost", "face_defrost")))
                    .put("description", "吹风模式")
            )
            .put("auto_mode", JSONObject().put("type", "boolean").put("description", "自动空调"))
            .put("defrost_front", JSONObject().put("type", "boolean").put("description", "前除霜"))
            .put("defrost_rear", JSONObject().put("type", "boolean").put("description", "后除霜"))
            .put("ventilation", JSONObject().put("type", "boolean").put("description", "通风"))
            .put("compressor", JSONObject().put("type", "boolean").put("description", "A/C制冷"))
            .put("max_cooling", JSONObject().put("type", "boolean").put("description", "最大制冷"))
            .put("dual_zone_sync", JSONObject().put("type", "boolean").put("description", "温区同步"))
            .put("rear_wind_level", JSONObject().put("type", "integer").put("description", "后风量1-7"))
            .put("rear_lock", JSONObject().put("type", "boolean").put("description", "后排锁"))
            .put("quick_clean", JSONObject().put("type", "boolean").put("description", "快速净化"))
            .put("auto_clean", JSONObject().put("type", "boolean").put("description", "自动净化"))
            .put("anion", JSONObject().put("type", "boolean").put("description", "负离子"))
        return functionTool(
            name = TOOL_CONTROL_AC,
            description = "控制空调和净化，按需传参",
            properties = properties,
            required = emptyList()
        )
    }

    private fun compactControlSeatTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "seat",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("driver", "passenger", "rear_left", "rear_right")))
                    .put("description", "位置")
            )
            .put(
                "feature",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("ventilation", "heating", "massage")))
                    .put("description", "通风/加热/按摩")
            )
            .put("level", JSONObject().put("type", "integer").put("description", "0关;通风加热1-2;按摩1-3,默认1"))
            .put("level_delta", JSONObject().put("type", "integer").put("description", "按摩档位±"))
            .put(
                "massage_mode",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("wave", "pulse", "stretch", "waist", "shoulder")))
                    .put("description", "按摩模式")
            )
        return functionTool(
            name = TOOL_CONTROL_SEAT,
            description = "座椅通风加热按摩",
            properties = properties,
            required = listOf("seat", "feature")
        )
    }

    private fun compactControlSystemUiTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "action",
                JSONObject()
                    .put("type", "string")
                    .put(
                        "enum",
                        JSONArray(
                            listOf(
                                "home", "back", "recents", "split_screen", "lock_screen",
                                "show_nav_bar", "hide_nav_bar", "open_ac_panel", "close_ac_panel",
                                "open_minimal_ac_panel", "close_minimal_ac_panel",
                                "force_landscape_on", "force_landscape_off"
                            )
                        )
                    )
                    .put("description", "系统界面动作")
            )
            .put("first_app", JSONObject().put("type", "string").put("description", "分屏应用1"))
            .put("second_app", JSONObject().put("type", "string").put("description", "分屏应用2"))
        return functionTool(
            name = TOOL_CONTROL_SYSTEM_UI,
            description = "桌面/返回/任务/分屏/息屏/导航栏/空调面板/横屏",
            properties = properties,
            required = listOf("action")
        )
    }

    private fun compactControlVehicleFeatureTool(): JSONObject {
        val properties = JSONObject()
            .put("engine_sound", JSONObject().put("type", "boolean").put("description", "模拟音开关"))
            .put("engine_sound_source", JSONObject().put("type", "integer").put("description", "音源1-3"))
            .put("steering_wheel_heating", JSONObject().put("type", "boolean").put("description", "方向盘加热"))
            .put("daytime_light", JSONObject().put("type", "boolean").put("description", "日行灯"))
            .put(
                "energy_feedback",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("standard", "large")))
                    .put("description", "standard标准/large较大")
            )
        return functionTool(
            name = TOOL_CONTROL_VEHICLE_FEATURE,
            description = "模拟音/方向盘加热/日行灯/能量回馈",
            properties = properties,
            required = emptyList()
        )
    }

    private fun compactNavigatePresetTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "destination",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("home", "company")))
                    .put("description", "home家/company公司")
            )
        return functionTool(
            name = TOOL_NAVIGATE_PRESET,
            description = "回家或去公司导航",
            properties = properties,
            required = listOf("destination")
        )
    }

    private fun compactNavigateToTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "action",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("navigate", "search_nearby", "exit")))
                    .put("description", "导航/搜附近/退出")
            )
            .put("destination", JSONObject().put("type", "string").put("description", "地点或关键词"))
        return functionTool(
            name = TOOL_NAVIGATE_TO,
            description = "高德导航/搜附近/退出导航",
            properties = properties,
            required = listOf("action")
        )
    }

    private fun compactOpenAppTool(): JSONObject {
        val properties = JSONObject()
            .put("app_name", JSONObject().put("type", "string").put("description", "应用名"))
        return functionTool(
            name = TOOL_OPEN_APP,
            description = "打开车机应用",
            properties = properties,
            required = listOf("app_name")
        )
    }

    private fun compactPlayMusicTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "mode",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("search", "recommend", "favorite", "recent", "playlist")))
                    .put("description", "搜索/推荐/收藏/最近/歌单")
            )
            .put("song", JSONObject().put("type", "string").put("description", "歌名"))
            .put("artist", JSONObject().put("type", "string").put("description", "歌手"))
            .put("keyword", JSONObject().put("type", "string").put("description", "关键词"))
            .put("playlist", JSONObject().put("type", "string").put("description", "歌单名"))
            .put("app", JSONObject().put("type", "string").put("description", "应用名，默认汽水音乐"))
        return functionTool(
            name = TOOL_PLAY_MUSIC,
            description = "汽水音乐点歌，自动拉起应用勿再调open_app",
            properties = properties,
            required = emptyList()
        )
    }

    private fun compactControlMediaTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "action",
                JSONObject()
                    .put("type", "string")
                    .put(
                        "enum",
                        JSONArray(
                            listOf(
                                "play", "pause", "toggle", "next", "previous",
                                "volume_up", "volume_down", "set_volume", "mute", "unmute",
                                "favorite", "unfavorite", "mode_single", "mode_random", "mode_loop"
                            )
                        )
                    )
                    .put("description", "播控/音量/收藏/模式")
            )
            .put("volume_percent", JSONObject().put("type", "integer").put("description", "音量0-100"))
            .put("step", JSONObject().put("type", "integer").put("description", "步数1-10"))
        return functionTool(
            name = TOOL_CONTROL_MEDIA,
            description = "媒体播放/切歌/音量/收藏/循环模式",
            properties = properties,
            required = listOf("action")
        )
    }

    private fun compactQueryStatusTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "scope",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("all", "ac", "bodywork", "battery", "tyre", "pm25", "features")))
                    .put("description", "all综合/ac空调/bodywork车身/battery电量/tyre胎压/pm25/features扩展")
            )
        return functionTool(
            name = TOOL_QUERY_STATUS,
            description = "查询车辆状态",
            properties = properties,
            required = emptyList()
        )
    }

    private fun compactControlDoorLockTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "action",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("lock", "unlock")))
                    .put("description", "lock锁车/unlock解锁")
            )
        return functionTool(
            name = TOOL_CONTROL_DOOR_LOCK,
            description = "控制门锁锁定/解锁",
            properties = properties,
            required = listOf("action")
        )
    }

    private fun compactEndSessionTool(): JSONObject {
        val properties = JSONObject()
            .put("reason", JSONObject().put("type", "string").put("description", "原因"))
        return functionTool(
            name = TOOL_END_SESSION,
            description = "用户说退出/再见/拜拜/退下时结束对话",
            properties = properties,
            required = listOf("reason")
        )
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
            .put("driver_temp", JSONObject().put("type", "integer").put("description", "主驾目标温度，范围 17~33。"))
            .put("passenger_temp", JSONObject().put("type", "integer").put("description", "副驾目标温度，范围 17~33。"))
            .put("driver_temp_delta", JSONObject().put("type", "integer").put("description", "主驾相对调温（如 +1=升高1度，-2=降低2度）。"))
            .put("passenger_temp_delta", JSONObject().put("type", "integer").put("description", "副驾相对调温（如 +1=升高1度，-2=降低2度）。"))
            .put("wind_level", JSONObject().put("type", "integer").put("description", "风量档位，范围 1~7。"))
            .put("wind_level_delta", JSONObject().put("type", "integer").put("description", "相对风量调节（如 +1=风大一点，-1=风小一点）。"))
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
                    .put(
                        "enum",
                        JSONArray(
                            listOf(
                                "face",
                                "foot",
                                "face_foot",
                                "defrost",
                                "foot_defrost",
                                "face_foot_defrost",
                                "face_defrost"
                            )
                        )
                    )
                    .put("description", "出风模式：face=吹面，foot=吹脚，face_foot=吹面吹脚，defrost=除霜除雾，foot_defrost=吹脚除霜，face_foot_defrost=全面除霜，face_defrost=吹面除霜。")
            )
            .put("auto_mode", JSONObject().put("type", "boolean").put("description", "true=自动空调，false=手动空调。"))
            .put("defrost_front", JSONObject().put("type", "boolean").put("description", "前挡除霜开关。"))
            .put("defrost_rear", JSONObject().put("type", "boolean").put("description", "后挡除霜开关。"))
            .put("ventilation", JSONObject().put("type", "boolean").put("description", "空调通风开关。"))
            .put("compressor", JSONObject().put("type", "boolean").put("description", "A/C 压缩机制冷开关。"))
            .put("max_cooling", JSONObject().put("type", "boolean").put("description", "最大制冷开关。"))
            .put("dual_zone_sync", JSONObject().put("type", "boolean").put("description", "温区同步开关：true=主副驾同步，false=双区独立温控。"))
            .put("rear_wind_level", JSONObject().put("type", "integer").put("description", "后排空调风量档位，范围 1~7。"))
            .put("rear_lock", JSONObject().put("type", "boolean").put("description", "后排空调按键锁开关。"))
            .put("quick_clean", JSONObject().put("type", "boolean").put("description", "快速净化开关。"))
            .put("auto_clean", JSONObject().put("type", "boolean").put("description", "自动净化开关。"))
            .put("anion", JSONObject().put("type", "boolean").put("description", "负离子发生器开关。"))

        return functionTool(
            name = TOOL_CONTROL_AC,
            description = "控制车辆空调与净化（开关、后排空调、主副驾温度及相对调温、风量及相对调风、内外循环、出风模式、自动/手动、前后除霜、通风、A/C压缩机、最大制冷、温区同步、后排风量与后排锁、快速/自动净化、负离子）。至少传一个需要调整的字段。",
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
                    .put("enum", JSONArray(listOf("driver", "passenger", "rear_left", "rear_right")))
                    .put("description", "座椅位置：driver=主驾，passenger=副驾，rear_left=左后，rear_right=右后。")
            )
            .put(
                "feature",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("ventilation", "heating", "massage")))
                    .put("description", "功能：ventilation=通风，heating=加热，massage=按摩。")
            )
            .put(
                "level",
                JSONObject()
                    .put("type", "integer")
                    .put("description", "档位：通风/加热为 0=关闭,1=一档,2=二档；按摩为 0=关闭,1~3=强度档位。按摩未传 level、level_delta 和 massage_mode 时默认开启一档。")
            )
            .put(
                "level_delta",
                JSONObject()
                    .put("type", "integer")
                    .put("description", "按摩相对档位调节，如 1=调大一档，-1=调小一档。仅 feature=massage 时有效，不能与 level 同时传。")
            )
            .put(
                "massage_mode",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("wave", "pulse", "stretch", "waist", "shoulder")))
                    .put("description", "可选按摩模式：wave=波浪，pulse=脉冲，stretch=舒展，waist=腰部，shoulder=肩部。仅 feature=massage 时有效；未传档位时若按摩处于关闭状态会自动开启一档。")
            )

        return functionTool(
            name = TOOL_CONTROL_SEAT,
            description = "控制四门座椅（主驾、副驾、左后、右后）的通风、加热与按摩。按摩支持开关、1~3档强度、相对调档和波浪/脉冲/舒展/腰部/肩部模式；打开按摩未指定强度时默认一档，关闭传 level=0。",
            properties = properties,
            required = listOf("seat", "feature")
        )
    }

    private fun controlSystemUiTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "action",
                JSONObject()
                    .put("type", "string")
                    .put(
                        "enum",
                        JSONArray(
                            listOf(
                                "home",
                                "back",
                                "recents",
                                "split_screen",
                                "lock_screen",
                                "show_nav_bar",
                                "hide_nav_bar",
                                "open_ac_panel",
                                "close_ac_panel",
                                "open_minimal_ac_panel",
                                "close_minimal_ac_panel",
                                "force_landscape_on",
                                "force_landscape_off"
                            )
                        )
                    )
                    .put(
                        "description",
                        "动作：home=回到桌面，back=返回上一页，recents=打开最近任务，split_screen=切换分屏（可配合 first_app/second_app），lock_screen=息屏/锁屏，show_nav_bar=显示自定义导航栏，hide_nav_bar=隐藏自定义导航栏，open_ac_panel=打开空调面板，close_ac_panel=关闭空调面板，open_minimal_ac_panel=打开极简空调浮窗，close_minimal_ac_panel=关闭极简空调浮窗，force_landscape_on=开启强制横屏，force_landscape_off=关闭强制横屏。"
                    )
            )
            .put(
                "first_app",
                JSONObject()
                    .put("type", "string")
                    .put("description", "可选，分屏时的第一个应用名称（如“高德地图”）。仅 action=split_screen 时有效。")
            )
            .put(
                "second_app",
                JSONObject()
                    .put("type", "string")
                    .put("description", "可选，分屏时的第二个应用名称（如“汽水音乐”）。仅 action=split_screen 时有效。")
            )

        return functionTool(
            name = TOOL_CONTROL_SYSTEM_UI,
            description = "执行车机系统与界面操作：回到桌面、返回、最近任务、分屏（支持指定双应用如高德+汽水音乐分屏）、息屏/锁屏、显示或隐藏导航栏、打开或关闭空调面板/极简空调浮窗、开启或关闭强制横屏。禁止用 open_app 去找“分屏”或“桌面”。",
            properties = properties,
            required = listOf("action")
        )
    }

    private fun controlVehicleFeatureTool(): JSONObject {
        val properties = JSONObject()
            .put("engine_sound", JSONObject().put("type", "boolean").put("description", "引擎模拟音（模拟声浪）开关，true=开，false=关。"))
            .put("engine_sound_source", JSONObject().put("type", "integer").put("description", "引擎模拟音音源编号，范围 1~3。"))
            .put("steering_wheel_heating", JSONObject().put("type", "boolean").put("description", "方向盘加热开关，true=开，false=关。"))
            .put("daytime_light", JSONObject().put("type", "boolean").put("description", "日间行车灯开关，true=开，false=关。"))
            .put(
                "energy_feedback",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("standard", "large")))
                    .put("description", "能量回馈强度：standard=标准，large=较大。")
            )

        return functionTool(
            name = TOOL_CONTROL_VEHICLE_FEATURE,
            description = "控制车辆扩展功能：引擎模拟音（模拟声浪）开关与音源、方向盘加热、日间行车灯、能量回馈模式。禁止用 open_app 去找“模拟音”或“模拟声”。至少传一个字段。",
            properties = properties,
            required = emptyList()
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

    private fun navigateToTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "action",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("navigate", "search_nearby", "exit")))
                    .put("description", "动作：navigate=导航到目的地（默认），search_nearby=搜索附近地点，exit=退出当前导航。")
            )
            .put(
                "destination",
                JSONObject()
                    .put("type", "string")
                    .put("description", "目的地或附近搜索关键词（如“深圳北站”、“充电桩”、“加油站”、“停车场”）。当 action 为 navigate 或 search_nearby 时必填。")
            )

        return functionTool(
            name = TOOL_NAVIGATE_TO,
            description = "使用车机高德地图搜索任意目的地、搜索附近地点（如充电站/加油站/停车场），或退出当前导航。不要把“重新规划路线”等操作语句当作地点名。",
            properties = properties,
            required = listOf("action")
        )
    }

    private fun openAppTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "app_name",
                JSONObject()
                    .put("type", "string")
                    .put("description", "要打开的车机应用名称或别名（如“汽水音乐”、“高德地图”、“微信”、“B站”、“酷我音乐”、“设置”）。")
            )

        return functionTool(
            name = TOOL_OPEN_APP,
            description = "打开车机上已安装的任意应用。",
            properties = properties,
            required = listOf("app_name")
        )
    }

    private fun playMusicTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "mode",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("search", "recommend", "favorite", "recent", "playlist")))
                    .put(
                        "description",
                        "点歌模式：search=搜索并播放指定歌曲/歌手/风格（默认），recommend=每日推荐，favorite=我喜欢的/收藏歌曲，recent=最近播放，playlist=播放我的指定歌单。"
                    )
            )
            .put("song", JSONObject().put("type", "string").put("description", "歌曲名，如“晴天”。"))
            .put("artist", JSONObject().put("type", "string").put("description", "歌手名，如“周杰伦”。"))
            .put("keyword", JSONObject().put("type", "string").put("description", "音乐风格/场景或模糊搜索关键词，如“轻音乐”、“摇滚”。"))
            .put("playlist", JSONObject().put("type", "string").put("description", "歌单名称，仅在 mode=playlist 时必填。"))
            .put("app", JSONObject().put("type", "string").put("description", "目标音乐应用名称，默认“汽水音乐”。"))

        return functionTool(
            name = TOOL_PLAY_MUSIC,
            description = "通过汽水音乐车机版直接搜索并播放指定歌曲、歌手、风格，或播放每日推荐、我喜欢的歌、最近播放、指定歌单。当用户说“打开汽水音乐并播放xxx”时直接调用此工具即可（会自动拉起汽水音乐），无需再单独调用 open_app。",
            properties = properties,
            required = emptyList()
        )
    }

    private fun controlMediaTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "action",
                JSONObject()
                    .put("type", "string")
                    .put(
                        "enum",
                        JSONArray(
                            listOf(
                                "play",
                                "pause",
                                "toggle",
                                "next",
                                "previous",
                                "volume_up",
                                "volume_down",
                                "set_volume",
                                "mute",
                                "unmute",
                                "favorite",
                                "unfavorite",
                                "mode_single",
                                "mode_random",
                                "mode_loop"
                            )
                        )
                    )
                    .put(
                        "description",
                        "媒体控制动作：play=播放/继续播放，pause=暂停，toggle=播放或暂停切换，next=下一首，previous=上一首，volume_up=调大音量，volume_down=调小音量，set_volume=设置音量百分比，mute=静音，unmute=取消静音，favorite=收藏当前歌曲，unfavorite=取消收藏当前歌曲，mode_single=单曲循环，mode_random=随机播放，mode_loop=列表循环。"
                    )
            )
            .put(
                "volume_percent",
                JSONObject()
                    .put("type", "integer")
                    .put("description", "目标媒体音量百分比，范围 0~100。仅在 action=set_volume 时必填。")
            )
            .put(
                "step",
                JSONObject()
                    .put("type", "integer")
                    .put("description", "可选的音量调节步数，范围 1~10；不传则按约 10% 幅度调节。")
            )

        return functionTool(
            name = TOOL_CONTROL_MEDIA,
            description = "控制当前车机媒体播放、音量、收藏与播放模式（播放、暂停、上一首、下一首、调大/调小/设置媒体音量、静音/取消静音、收藏/取消收藏、单曲循环/随机播放/列表循环）。",
            properties = properties,
            required = listOf("action")
        )
    }

    private fun queryStatusTool(): JSONObject {
        val properties = JSONObject()
            .put(
                "scope",
                JSONObject()
                    .put("type", "string")
                    .put("enum", JSONArray(listOf("all", "ac", "bodywork", "battery", "tyre", "pm25", "features")))
                    .put("description", "查询范围：all=综合，ac=空调，bodywork=车门后备箱引擎盖，battery=电量，tyre=四轮胎压，pm25=车内外PM2.5与负离子，features=模拟音/方向盘加热/日行灯/能量回馈。")
            )

        return functionTool(
            name = TOOL_QUERY_STATUS,
            description = "查询当前车辆空调、车门车身、电量、胎压、PM2.5或模拟音等扩展功能状态。",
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
            .put("required", JSONArray(required))
        return JSONObject()
            .put("type", "function")
            .put("name", name)
            .put("description", description)
            .put("parameters", params)
    }
}
