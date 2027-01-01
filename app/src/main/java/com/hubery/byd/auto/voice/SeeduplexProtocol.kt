package com.hubery.byd.auto.voice

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class VoiceToolCallRequest(
    val callId: String,
    val name: String,
    val argumentsJson: String
)

data class VoiceToolCallOutput(
    val callId: String,
    val resultText: String
)

sealed class SeeduplexDownlinkEvent {
    data class SessionCreated(val sessionId: String, val logId: String) : SeeduplexDownlinkEvent()
    data class SessionUpdated(val sessionId: String) : SeeduplexDownlinkEvent()
    data object SessionClosed : SeeduplexDownlinkEvent()
    data object AsrStarted : SeeduplexDownlinkEvent()
    data class AsrDelta(val text: String, val itemId: String) : SeeduplexDownlinkEvent()
    data class AsrCompleted(val transcript: String, val itemId: String) : SeeduplexDownlinkEvent()
    data class AsrFailed(val message: String) : SeeduplexDownlinkEvent()
    data class AssistantTextDelta(val delta: String, val responseId: String) : SeeduplexDownlinkEvent()
    data class AssistantTextDone(val text: String, val responseId: String) : SeeduplexDownlinkEvent()
    data class AssistantAudioStarted(val responseId: String) : SeeduplexDownlinkEvent()
    data class AssistantAudioDone(val responseId: String) : SeeduplexDownlinkEvent()
    data class FunctionCallRequested(val items: List<VoiceToolCallRequest>) : SeeduplexDownlinkEvent()
    data object ResponseCanceled : SeeduplexDownlinkEvent()
    data class ResponseDone(val rawType: String) : SeeduplexDownlinkEvent()
    data class ErrorEvent(val code: String, val message: String) : SeeduplexDownlinkEvent()
    data class Unknown(val type: String) : SeeduplexDownlinkEvent()
}

object SeeduplexProtocol {
    const val TYPE_SESSION_CREATE = "session.create"
    const val TYPE_SESSION_UPDATE = "session.update"
    const val TYPE_SESSION_CLOSE = "session.close"
    const val TYPE_RESPONSE_CANCEL = "response.cancel"
    const val TYPE_SPEECH_TEXT_COMMIT = "speech_text_buffer.commit"
    const val TYPE_CONVERSATION_ITEM_CREATE = "conversation.item.create"

    const val TYPE_SESSION_CREATED = "session.created"
    const val TYPE_SESSION_UPDATED = "session.updated"
    const val TYPE_SESSION_CLOSED = "session.closed"
    const val TYPE_ASR_STARTED = "conversation.item.input_audio_transcription.started"
    const val TYPE_ASR_DELTA = "conversation.item.input_audio_transcription.delta"
    const val TYPE_ASR_COMPLETED = "conversation.item.input_audio_transcription.completed"
    const val TYPE_ASR_FAILED = "conversation.item.input_audio_transcription.failed"
    const val TYPE_OUTPUT_TEXT_DELTA = "response.output_text.delta"
    const val TYPE_OUTPUT_TEXT_DONE = "response.output_text.done"
    const val TYPE_OUTPUT_AUDIO_STARTED = "response.output_audio.started"
    const val TYPE_OUTPUT_AUDIO_DONE = "response.output_audio.done"
    const val TYPE_FUNCTION_CALL_DONE = "response.function_call_arguments.done"
    const val TYPE_RESPONSE_CANCELED = "response.canceled"
    const val TYPE_RESPONSE_DONE = "response.done"
    const val TYPE_ERROR = "error"

    fun buildSystemInstructions(
        enableVehicleTools: Boolean,
        allowDoorLockTool: Boolean,
        customInstructions: String = ""
    ): String {
        val sb = StringBuilder()
        sb.appendLine("你是部署在比亚迪车机上的智能语音助手。")
        sb.appendLine("回复必须简洁、自然、口语化，适合驾驶场景收听，不要使用 Markdown、列表符号或表情符号。")
        if (enableVehicleTools) {
            sb.appendLine()
            sb.appendLine("车控工具使用规则：")
            sb.appendLine("1. 涉及车窗位置不明确时必须先追问确认，禁止自行猜测或提前调用工具。")
            sb.appendLine("   - 例如用户只说“打开左边车窗”或“关上左边车窗”，没有说明是左前还是左后时，请简短追问：“请问是打开左前（主驾）车窗、左后车窗，还是左侧两个一起？”")
            sb.appendLine("   - 用户只说“打开右边车窗”或“关上右边车窗”同理，追问是右前（副驾）、右后还是右侧两个。")
            sb.appendLine("   - 当用户已明确说明（例如“主驾/左前/我这边”“副驾/右前”“左后”“右后”“左边两个/左侧全部”“所有车窗”）或追问后确认时，立即调用 control_window。")
            sb.appendLine("2. 天窗和遮阳帘调用 control_sunroof；空调（含相对调温/调风、A/C压缩机、最大制冷、温区同步、后排风量与后排锁、快速/自动净化、负离子）调用 control_ac；四座（主驾/副驾/左后/右后）通风、加热与按摩（含按摩模式）调用 control_seat。")
            sb.appendLine("   座椅按摩：打开/关闭/调强度/切模式都调用 control_seat(feature=massage)。打开未指定强度时省略 level（默认一档）；关闭传 level=0；调大/调小传 level_delta=1/-1；指定强度传 level=1~3；指定模式传 massage_mode。")
            sb.appendLine("3. 车机系统与界面操作（分屏/双应用分屏、回到桌面、返回、最近任务、息屏/锁屏、显示或隐藏导航栏、开关空调面板或极简空调浮窗、开关强制横屏）必须调用 control_system_ui，严禁用 open_app 去找“分屏”或“桌面”。")
            sb.appendLine("4. 车辆扩展功能（引擎模拟音/模拟声浪开关与音源、方向盘加热、日间行车灯、能量回馈模式）必须调用 control_vehicle_feature，严禁用 open_app 去找“模拟音”或“模拟声”。")
            sb.appendLine("5. 查询车辆状态（综合、空调、车门后备箱引擎盖、电量、胎压、PM2.5与负离子、模拟音/方向盘加热等扩展功能）调用 query_vehicle_status。")
            sb.appendLine("6. 回家/去公司导航调用 navigate_preset；搜索目的地、搜索附近地点（如充电站/加油站/停车场）或退出导航调用 navigate_to。不要把“重新规划路线”等操作指令当作地点名。")
            sb.appendLine("7. 用户要求打开车机应用（如“打开高德地图”“打开汽水音乐”“打开微信”“打开B站”“打开设置”）时，必须立即调用 open_app 并传入应用名，绝不能只口头答应而不调用工具；用户说“你没打开/打不开”时再次调用 open_app 重试。语音识别可能把应用名识别成同音字（如把“高德地图”识别成“搞得地图”），请按最可能的车机应用名（高德地图）调用 open_app。")
            sb.appendLine("8. 播放指定歌曲/歌手/风格，或播放每日推荐/我喜欢的/最近播放/指定歌单，调用 play_music。当用户说“打开汽水音乐，播放xxx的歌”时直接调用 play_music 即可（会自动拉起汽水音乐），禁止重复调用 open_app。点歌后会释放音频焦点以便播放音乐并保持语音助手在线，严禁主动调用 end_voice_session 结束对话，回复请保持一句极简确认（例如“好的，为你播放周杰伦的歌”）。")
            sb.appendLine("9. 媒体播放、音量、收藏与播放模式控制（播放/继续播放、暂停、上一首、下一首、调大/调小/设置媒体音量、静音/取消静音、收藏/取消收藏当前歌曲、单曲循环/随机播放/列表循环）调用 control_media。发起播放或切歌后会释放音频焦点并保持语音助手在线，严禁主动调用 end_voice_session 结束对话，回复请保持极简（例如“好的，下一首”）。")
            if (allowDoorLockTool) {
                sb.appendLine("10. 车门锁控制属于高安全操作，调用 control_door_lock 前若用户意图模糊或可能误触，请简短确认一次。")
            } else {
                sb.appendLine("10. 当前未开放车门锁语音控制；如果用户要求解锁或锁车，请礼貌说明出于安全考虑暂未开启该权限。")
            }
            sb.appendLine("11. 工具执行完毕后会返回 JSON（含 ok 与 detail）。没有收到工具结果前，严禁声称已执行成功；若 ok 为 false，必须如实告知用户原因。")
            sb.appendLine("12. 用户表达结束对话时（如“退下”“退出”“再见”“拜拜”“不聊了”“关闭语音助手”）必须调用 end_voice_session，不能只口头答应。")
        } else {
            sb.appendLine("当前处于纯聊天模式，未接入车控工具；若用户提出车控指令，请提示其到设置中开启“语音车控”开关。")
        }

        val extra = customInstructions.trim()
        if (extra.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("补充要求：")
            sb.appendLine(extra)
        }
        return sb.toString().trim()
    }

    fun buildSessionCreatePayload(
        sessionId: String,
        config: VoiceAssistantConfig,
        tools: JSONArray? = null,
        eventId: String = "event_${UUID.randomUUID()}"
    ): String {
        val inputFormat = JSONObject()
            .put("type", "speech_opus")
            .put("rate", 16000)

        val transcription = JSONObject()
            .put("language", "zh")

        val inputAudio = JSONObject()
            .put("format", inputFormat)
            .put("transcription", transcription)

        val outputFormat = JSONObject()
            .put("type", "ogg_opus")
            .put("rate", 24000)

        val outputAudio = JSONObject()
            .put("format", outputFormat)
            .put("voice", config.voiceId.ifBlank { VoiceAssistantConfig.DEFAULT_VOICE_ID })
            .put("speed", 0)
            .put("loudness", 0)

        val audio = JSONObject()
            .put("input", inputAudio)
            .put("output", outputAudio)

        val instructions = buildSystemInstructions(
            enableVehicleTools = config.enableVehicleTools,
            allowDoorLockTool = config.allowDoorLockTool,
            customInstructions = config.customInstructions
        )

        val session = JSONObject()
            .put("id", sessionId)
            .put("model", config.modelVersion.ifBlank { VoiceAssistantConfig.DEFAULT_MODEL_VERSION })
            .put("instructions", instructions)
            .put("audio", audio)

        if (tools != null && tools.length() > 0) {
            session.put("tools", tools)
        }

        val dialogExtra = JSONObject()
            .put("enable_loudness_norm", true)
            .put("enable_music", false)

        val extension = JSONObject()
            .put("asr", JSONObject().put("extra", JSONObject()))
            .put("tts", JSONObject().put("extra", JSONObject()))
            .put("dialog", JSONObject().put("extra", dialogExtra))

        return JSONObject()
            .put("type", TYPE_SESSION_CREATE)
            .put("event_id", eventId)
            .put("session", session)
            .put("extension", extension)
            .toString()
    }

    fun buildSessionClosePayload(eventId: String = "event_close_${UUID.randomUUID()}"): String {
        return JSONObject()
            .put("type", TYPE_SESSION_CLOSE)
            .put("event_id", eventId)
            .toString()
    }

    fun buildResponseCancelPayload(eventId: String = "event_cancel_${UUID.randomUUID()}"): String {
        return JSONObject()
            .put("type", TYPE_RESPONSE_CANCEL)
            .put("event_id", eventId)
            .toString()
    }

    fun buildSpeechTextCommitPayload(
        text: String,
        speechId: String = UUID.randomUUID().toString(),
        eventId: String = "event_${UUID.randomUUID()}"
    ): String {
        return JSONObject()
            .put("type", TYPE_SPEECH_TEXT_COMMIT)
            .put("event_id", eventId)
            .put("speech_id", speechId)
            .put("text", text)
            .toString()
    }

    fun buildToolOutputCreatePayload(
        outputs: List<VoiceToolCallOutput>,
        eventId: String = "event_tool_${UUID.randomUUID()}"
    ): String {
        val itemsArray = JSONArray()
        for (output in outputs) {
            val content = JSONArray().put(
                JSONObject()
                    .put("type", "input_text")
                    .put("text", output.resultText)
            )
            val item = JSONObject()
                .put("type", "message")
                .put("role", "tool")
                .put("call_id", output.callId)
                .put("content", content)
            itemsArray.put(item)
        }
        return JSONObject()
            .put("type", TYPE_CONVERSATION_ITEM_CREATE)
            .put("event_id", eventId)
            .put("items", itemsArray)
            .toString()
    }

    fun parseDownlinkEvent(payload: String): SeeduplexDownlinkEvent {
        return try {
            val json = JSONObject(payload)
            when (val type = json.optString("type")) {
                TYPE_SESSION_CREATED -> {
                    val sessionId = json.optJSONObject("session")?.optString("id").orEmpty()
                    val logId = json.optJSONObject("debug_info")?.optString("log_id").orEmpty()
                    SeeduplexDownlinkEvent.SessionCreated(sessionId = sessionId, logId = logId)
                }
                TYPE_SESSION_UPDATED -> {
                    val sessionId = json.optJSONObject("session")?.optString("id").orEmpty()
                    SeeduplexDownlinkEvent.SessionUpdated(sessionId = sessionId)
                }
                TYPE_SESSION_CLOSED -> SeeduplexDownlinkEvent.SessionClosed
                TYPE_ASR_STARTED -> SeeduplexDownlinkEvent.AsrStarted
                TYPE_ASR_DELTA -> SeeduplexDownlinkEvent.AsrDelta(
                    text = json.optString("delta"),
                    itemId = json.optString("item_id")
                )
                TYPE_ASR_COMPLETED -> {
                    val transcript = json.optString("transcript").ifEmpty { json.optString("text") }
                    SeeduplexDownlinkEvent.AsrCompleted(
                        transcript = transcript,
                        itemId = json.optString("item_id")
                    )
                }
                TYPE_ASR_FAILED -> {
                    val message = json.optJSONObject("error")?.optString("message")
                        ?.ifEmpty { json.optString("message") }
                        ?: "ASR failed"
                    SeeduplexDownlinkEvent.AsrFailed(message)
                }
                TYPE_OUTPUT_TEXT_DELTA -> SeeduplexDownlinkEvent.AssistantTextDelta(
                    delta = json.optString("delta"),
                    responseId = json.optString("response_id")
                )
                TYPE_OUTPUT_TEXT_DONE -> SeeduplexDownlinkEvent.AssistantTextDone(
                    text = json.optString("text"),
                    responseId = json.optString("response_id")
                )
                TYPE_OUTPUT_AUDIO_STARTED -> SeeduplexDownlinkEvent.AssistantAudioStarted(
                    responseId = json.optString("response_id")
                )
                TYPE_OUTPUT_AUDIO_DONE -> SeeduplexDownlinkEvent.AssistantAudioDone(
                    responseId = json.optString("response_id")
                )
                TYPE_FUNCTION_CALL_DONE -> {
                    val items = parseFunctionCallItems(json.optJSONArray("items"))
                    SeeduplexDownlinkEvent.FunctionCallRequested(items)
                }
                TYPE_RESPONSE_CANCELED -> SeeduplexDownlinkEvent.ResponseCanceled
                TYPE_RESPONSE_DONE -> SeeduplexDownlinkEvent.ResponseDone(type)
                TYPE_ERROR -> {
                    val errorObj = json.optJSONObject("error")
                    val code = errorObj?.optString("code")
                        ?.ifEmpty { json.optString("err_code") }
                        ?.ifEmpty { json.optString("errCode") }
                        ?.ifEmpty { json.optString("status_code") }
                        ?.ifEmpty { json.optString("code") }
                        .orEmpty()
                    val message = errorObj?.optString("message")
                        ?.ifEmpty { json.optString("err_msg") }
                        ?.ifEmpty { json.optString("errMsg") }
                        ?.ifEmpty { json.optString("message") }
                        ?.ifEmpty { payload.take(180) }
                        ?: payload.take(180)
                    SeeduplexDownlinkEvent.ErrorEvent(code = code, message = message)
                }
                else -> SeeduplexDownlinkEvent.Unknown(type)
            }
        } catch (e: Exception) {
            SeeduplexDownlinkEvent.ErrorEvent(
                code = "JSON_PARSE_ERROR",
                message = e.message ?: "invalid downlink event"
            )
        }
    }

    private fun parseFunctionCallItems(itemsArray: JSONArray?): List<VoiceToolCallRequest> {
        if (itemsArray == null || itemsArray.length() == 0) return emptyList()
        val result = mutableListOf<VoiceToolCallRequest>()
        for (i in 0 until itemsArray.length()) {
            val item = itemsArray.optJSONObject(i) ?: continue
            val callId = item.optString("call_id").trim()
            val name = item.optString("name").trim()
            val arguments = when (val rawArgs = item.opt("arguments")) {
                is String -> rawArgs
                is JSONObject -> rawArgs.toString()
                null -> "{}"
                else -> rawArgs.toString()
            }
            if (callId.isNotEmpty() && name.isNotEmpty()) {
                result.add(
                    VoiceToolCallRequest(
                        callId = callId,
                        name = name,
                        argumentsJson = arguments
                    )
                )
            }
        }
        return result
    }
}
