package com.hubery.byd.auto.voice

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64
import java.util.UUID

data class RealtimeConnectionSpec(
    val url: String,
    val authHeader: String?,
    val audioConfig: RealtimeAudioConfig,
    val providerLabel: String
)

object RealtimeWebSocketProtocol {
    const val SYNTHETIC_CALL_ID_PREFIX = "synthetic_call_"
    const val TYPE_SESSION_UPDATE = StepFunRealtimeProtocol.TYPE_SESSION_UPDATE
    const val TYPE_AUDIO_APPEND = StepFunRealtimeProtocol.TYPE_AUDIO_APPEND
    const val TYPE_AUDIO_COMMIT = StepFunRealtimeProtocol.TYPE_AUDIO_COMMIT
    const val TYPE_CONVERSATION_ITEM_CREATE = StepFunRealtimeProtocol.TYPE_CONVERSATION_ITEM_CREATE
    const val TYPE_RESPONSE_CREATE = StepFunRealtimeProtocol.TYPE_RESPONSE_CREATE
    const val TYPE_RESPONSE_CANCEL = StepFunRealtimeProtocol.TYPE_RESPONSE_CANCEL

    const val TYPE_SESSION_CREATED = StepFunRealtimeProtocol.TYPE_SESSION_CREATED
    const val TYPE_SESSION_UPDATED = StepFunRealtimeProtocol.TYPE_SESSION_UPDATED
    const val TYPE_SPEECH_STARTED = StepFunRealtimeProtocol.TYPE_SPEECH_STARTED
    const val TYPE_SPEECH_STOPPED = StepFunRealtimeProtocol.TYPE_SPEECH_STOPPED
    const val TYPE_INPUT_AUDIO_CLEARED = StepFunRealtimeProtocol.TYPE_INPUT_AUDIO_CLEARED
    const val TYPE_SPEECH_BACKCHANNEL = StepFunRealtimeProtocol.TYPE_SPEECH_BACKCHANNEL
    const val TYPE_ASR_COMPLETED = StepFunRealtimeProtocol.TYPE_ASR_COMPLETED
    const val TYPE_AUDIO_TRANSCRIPT_DELTA = StepFunRealtimeProtocol.TYPE_AUDIO_TRANSCRIPT_DELTA
    const val TYPE_OUTPUT_AUDIO_TRANSCRIPT_DELTA = "response.output_audio_transcript.delta"
    const val TYPE_AUDIO_TRANSCRIPT_DONE = StepFunRealtimeProtocol.TYPE_AUDIO_TRANSCRIPT_DONE
    const val TYPE_OUTPUT_AUDIO_TRANSCRIPT_DONE = "response.output_audio_transcript.done"
    const val TYPE_TEXT_DELTA = StepFunRealtimeProtocol.TYPE_TEXT_DELTA
    const val TYPE_TEXT_DONE = StepFunRealtimeProtocol.TYPE_TEXT_DONE
    const val TYPE_AUDIO_DELTA = StepFunRealtimeProtocol.TYPE_AUDIO_DELTA
    const val TYPE_OUTPUT_AUDIO_DELTA = "response.output_audio.delta"
    const val TYPE_SESSION_OUTPUT_AUDIO_DELTA = "session.output_audio.delta"
    const val TYPE_AUDIO_DONE = StepFunRealtimeProtocol.TYPE_AUDIO_DONE
    const val TYPE_OUTPUT_AUDIO_DONE = "response.output_audio.done"
    const val TYPE_SESSION_OUTPUT_AUDIO_DONE = "session.output_audio.done"
    const val TYPE_RESPONSE_CREATED = StepFunRealtimeProtocol.TYPE_RESPONSE_CREATED
    const val TYPE_OUTPUT_ITEM_DONE = StepFunRealtimeProtocol.TYPE_OUTPUT_ITEM_DONE
    const val TYPE_FUNCTION_CALL_DONE = StepFunRealtimeProtocol.TYPE_FUNCTION_CALL_DONE
    const val TYPE_RESPONSE_DONE = StepFunRealtimeProtocol.TYPE_RESPONSE_DONE
    const val TYPE_RESPONSE_CANCELLED = "response.cancelled"
    const val TYPE_ERROR = StepFunRealtimeProtocol.TYPE_ERROR

    private val AUDIO_DELTA_TYPES = setOf(
        TYPE_AUDIO_DELTA,
        TYPE_OUTPUT_AUDIO_DELTA,
        TYPE_SESSION_OUTPUT_AUDIO_DELTA
    )

    fun audioConfigFor(provider: VoiceProvider): RealtimeAudioConfig {
        return when (provider) {
            VoiceProvider.STEPFUN -> RealtimeAudioConfig.STEPFUN_24K
            VoiceProvider.GLM -> RealtimeAudioConfig.GLM_REALTIME_16K_24K
            VoiceProvider.BAIDU -> RealtimeAudioConfig.BAIDU_16K
            VoiceProvider.DOUBAO, VoiceProvider.QWEN -> RealtimeAudioConfig.STEPFUN_24K
        }
    }

    fun providerShortName(provider: VoiceProvider): String {
        return when (provider) {
            VoiceProvider.DOUBAO -> "豆包"
            VoiceProvider.STEPFUN -> "StepFun"
            VoiceProvider.QWEN -> "阿里云 Qwen 3.1"
            VoiceProvider.GLM -> "智谱 GLM-Realtime"
            VoiceProvider.BAIDU -> "百度 Flex"
        }
    }

    fun normalizeWebSocketUrl(raw: String): String {
        return StepFunRealtimeProtocol.normalizeWebSocketUrl(raw)
    }

    fun buildConnectionSpec(config: VoiceAssistantConfig, apiKey: String): RealtimeConnectionSpec {
        val provider = config.provider
        require(provider.isWebSocketRealtime) {
            "Provider ${provider.id} does not use RealtimeWebSocketProtocol"
        }
        val trimmedKey = apiKey.trim()
        val (rawUrl, model) = when (provider) {
            VoiceProvider.STEPFUN -> config.stepFunUrl to config.stepFunModel
            VoiceProvider.GLM -> config.glmUrl to config.glmModel
            VoiceProvider.BAIDU -> config.baiduUrl to config.baiduModel
            VoiceProvider.DOUBAO, VoiceProvider.QWEN -> error("unreachable")
        }

        val httpUrl = normalizeWebSocketUrl(rawUrl).toHttpUrl()
        val urlBuilder = httpUrl.newBuilder()
        if (provider != VoiceProvider.GLM &&
            httpUrl.queryParameter("model").isNullOrBlank() &&
            model.isNotBlank()
        ) {
            urlBuilder.setQueryParameter("model", model.trim())
        }

        val authHeader = if (provider == VoiceProvider.BAIDU && trimmedKey.startsWith("24.")) {
            if (httpUrl.queryParameter("access_token").isNullOrBlank()) {
                urlBuilder.setQueryParameter("access_token", trimmedKey)
            }
            null
        } else {
            "Bearer $trimmedKey"
        }

        return RealtimeConnectionSpec(
            url = urlBuilder.build().toString(),
            authHeader = authHeader,
            audioConfig = audioConfigFor(provider),
            providerLabel = providerShortName(provider)
        )
    }

    fun buildToolsJsonArray(provider: VoiceProvider, allowDoorLock: Boolean): JSONArray {
        return when (provider) {
            VoiceProvider.STEPFUN ->
                VoiceVehicleToolRegistry.buildStepFunToolsJsonArray(allowDoorLock)
            VoiceProvider.GLM ->
                normalizeGlmTools(VoiceVehicleToolRegistry.buildCompactToolsJsonArray(allowDoorLock))
            VoiceProvider.BAIDU, VoiceProvider.DOUBAO, VoiceProvider.QWEN ->
                VoiceVehicleToolRegistry.buildToolsJsonArray(allowDoorLock)
        }
    }

    /**
     * GLM 服务端在转发工具 schema 时会把空的 parameters.required 变成 null，
     * 导致模型查询返回 422（required: Input should be a valid list）。
     * 对没有必填参数的工具补一个固定值占位必填项，保证 required 始终非空。
     */
    private fun normalizeGlmTools(tools: JSONArray): JSONArray {
        val normalized = JSONArray()
        for (index in 0 until tools.length()) {
            val tool = tools.getJSONObject(index)
            val params = tool.optJSONObject("parameters") ?: JSONObject()
            val required = params.optJSONArray("required")
            if (required == null || required.length() == 0) {
                val properties = params.optJSONObject("properties") ?: JSONObject().also {
                    params.put("properties", it)
                }
                properties.put(
                    "ack",
                    JSONObject()
                        .put("type", "string")
                        .put("enum", JSONArray(listOf("ok")))
                        .put("description", "固定传ok")
                )
                params.put("required", JSONArray(listOf("ack")))
                tool.put("parameters", params)
            }
            normalized.put(tool)
        }
        return normalized
    }

    fun buildGlmSystemInstructions(
        enableVehicleTools: Boolean,
        allowDoorLockTool: Boolean,
        customInstructions: String = ""
    ): String {
        val sb = StringBuilder()
        sb.appendLine("你是比亚迪车机语音助手。回复简短口语化，不用Markdown、列表或表情。")
        if (enableVehicleTools) {
            sb.appendLine("收到明确车控指令必须立刻调用对应工具并用一句话简短确认，不要反问：")
            sb.appendLine("- 空调开关/内外循环/风量/温度/除霜/净化调 control_ac")
            sb.appendLine("- 天窗调 control_sunroof(moonroof)；天幕/遮阳帘调 control_sunroof(sunshade)")
            sb.appendLine("- 座椅通风/加热/按摩调 control_seat")
            sb.appendLine("- 按摩开关/强度/模式调 control_seat(feature=massage)：打开省略level默认1档，关闭level=0，调大/小level_delta=1/-1，强度level=1~3，模式massage_mode")
            sb.appendLine("- 桌面/返回/最近任务/分屏/息屏/导航栏/空调面板/横屏调 control_system_ui，勿用 open_app")
            sb.appendLine("- 模拟音/方向盘加热/日行灯/能量回馈调 control_vehicle_feature，勿用 open_app")
            sb.appendLine("- 回家/去公司调 navigate_preset；目的地导航/搜附近/退出导航调 navigate_to")
            sb.appendLine("- 打开应用调 open_app（兼容同音字如搞得地图→高德地图）")
            sb.appendLine("- 点歌直接调 play_music（勿同时调 open_app）；播控/音量/收藏调 control_media；这两类勿调 end_voice_session")
            sb.appendLine("- 查车况调 query_vehicle_status；退出/再见/拜拜/退下调 end_voice_session")
            sb.appendLine("仅当用户只说“左边车窗”或“右边车窗”且未说明前后时，简短追问左前/左后或右前/右后；其余明确指令直接调 control_window 或对应工具。")
            if (allowDoorLockTool) {
                sb.appendLine("门锁 control_door_lock 意图模糊时先确认一次。")
            } else {
                sb.appendLine("未开放车门锁控制，若要求锁车/解锁请说明安全原因。")
            }
            sb.appendLine("工具返回 ok=false 时如实说明原因。")
        } else {
            sb.appendLine("当前未开启车控工具，提出车控时提示去设置开启。")
        }
        val extra = customInstructions.trim()
        if (extra.isNotEmpty()) {
            sb.appendLine("补充要求：$extra")
        }
        return sb.toString().trim()
    }

    fun buildSessionUpdatePayload(
        config: VoiceAssistantConfig,
        tools: JSONArray? = null,
        eventId: String = "event_${UUID.randomUUID()}",
        clientTimestampMs: Long = System.currentTimeMillis()
    ): String {
        val instructions = if (config.provider == VoiceProvider.GLM) {
            buildGlmSystemInstructions(
                enableVehicleTools = config.enableVehicleTools,
                allowDoorLockTool = config.allowDoorLockTool,
                customInstructions = config.customInstructions
            )
        } else {
            SeeduplexProtocol.buildSystemInstructions(
                enableVehicleTools = config.enableVehicleTools,
                allowDoorLockTool = config.allowDoorLockTool,
                customInstructions = config.customInstructions
            )
        }
        val session = JSONObject()
            .put("modalities", JSONArray(listOf("text", "audio")))
            .put("instructions", instructions)

        when (config.provider) {
            VoiceProvider.STEPFUN, VoiceProvider.DOUBAO, VoiceProvider.QWEN -> {
                session
                    .put("voice", config.stepFunVoiceId.ifBlank { VoiceAssistantConfig.DEFAULT_STEPFUN_VOICE_ID })
                    .put("input_audio_format", "pcm16")
                    .put("output_audio_format", "pcm16")
                    .put(
                        "turn_detection",
                        JSONObject()
                            .put("type", "server_vad")
                            .put("threshold", 0.6)
                            .put("prefix_padding_ms", 300)
                            .put("silence_duration_ms", 500)
                    )
            }
            VoiceProvider.GLM -> {
                val betaFields = JSONObject()
                    .put("chat_mode", "audio")
                    .put("tts_source", "e2e")
                    .put("auto_search", false)
                if (config.enableGreeting && config.greetingText.isNotBlank()) {
                    betaFields.put(
                        "greeting_config",
                        JSONObject()
                            .put("enable", true)
                            .put("content", config.greetingText)
                    )
                }
                session
                    .put("model", config.glmModel.ifBlank { VoiceAssistantConfig.DEFAULT_GLM_MODEL })
                    .put("voice", config.glmVoiceId.ifBlank { VoiceAssistantConfig.DEFAULT_GLM_VOICE_ID })
                    .put("input_audio_format", "pcm")
                    .put("output_audio_format", "pcm")
                    .put("turn_detection", JSONObject().put("type", "server_vad"))
                    .put("beta_fields", betaFields)
            }
            VoiceProvider.BAIDU -> {
                val voiceId = config.baiduVoiceId.trim()
                if (voiceId.isNotEmpty() && !voiceId.equals("default", ignoreCase = true)) {
                    session.put("voice", voiceId)
                }
                session
                    .put("input_audio_format", "pcm16")
                    .put("output_audio_format", "pcm16")
                    .put("turn_detection", JSONObject().put("type", "server_vad"))
            }
        }

        if (tools != null && tools.length() > 0) {
            session.put("tools", tools)
            if (config.provider == VoiceProvider.STEPFUN) {
                session.put("tool_choice", "auto")
            }
        }

        val root = JSONObject()
            .put("event_id", eventId)
            .put("type", TYPE_SESSION_UPDATE)
            .put("session", session)
        if (config.provider == VoiceProvider.GLM) {
            root.put("client_timestamp", clientTimestampMs)
        }
        return root.toString()
    }

    fun buildAudioAppendPayload(
        audio: ByteArray,
        provider: VoiceProvider = VoiceProvider.STEPFUN,
        eventId: String = "event_${UUID.randomUUID()}",
        clientTimestampMs: Long = System.currentTimeMillis()
    ): String {
        if (provider == VoiceProvider.GLM) {
            return JSONObject()
                .put("event_id", eventId)
                .put("type", TYPE_AUDIO_APPEND)
                .put("audio", Base64.getEncoder().encodeToString(audio))
                .put("client_timestamp", clientTimestampMs)
                .toString()
        }
        return StepFunRealtimeProtocol.buildAudioAppendPayload(audio, eventId)
    }

    fun buildAudioCommitPayload(
        provider: VoiceProvider = VoiceProvider.STEPFUN,
        eventId: String = "event_commit_${UUID.randomUUID()}",
        clientTimestampMs: Long = System.currentTimeMillis()
    ): String {
        if (provider == VoiceProvider.GLM) {
            return JSONObject()
                .put("event_id", eventId)
                .put("type", TYPE_AUDIO_COMMIT)
                .put("client_timestamp", clientTimestampMs)
                .toString()
        }
        return StepFunRealtimeProtocol.buildAudioCommitPayload(eventId)
    }

    fun buildToolOutputPayload(
        output: VoiceToolCallOutput,
        provider: VoiceProvider = VoiceProvider.STEPFUN,
        eventId: String = "event_tool_${UUID.randomUUID()}",
        clientTimestampMs: Long = System.currentTimeMillis()
    ): String {
        if (provider == VoiceProvider.GLM) {
            val item = JSONObject()
                .put("type", "function_call_output")
                .put("object", "realtime.item")
                .put("output", output.resultText)
            if (output.callId.isNotBlank() && !output.callId.startsWith(SYNTHETIC_CALL_ID_PREFIX)) {
                item.put("call_id", output.callId)
            }
            return JSONObject()
                .put("event_id", eventId)
                .put("type", TYPE_CONVERSATION_ITEM_CREATE)
                .put("client_timestamp", clientTimestampMs)
                .put("item", item)
                .toString()
        }
        return StepFunRealtimeProtocol.buildToolOutputPayload(output, eventId)
    }

    fun buildResponseCreatePayload(
        instructions: String? = null,
        provider: VoiceProvider = VoiceProvider.STEPFUN,
        eventId: String = "event_response_${UUID.randomUUID()}",
        clientTimestampMs: Long = System.currentTimeMillis()
    ): String {
        if (provider == VoiceProvider.GLM) {
            val root = JSONObject()
                .put("event_id", eventId)
                .put("type", TYPE_RESPONSE_CREATE)
                .put("client_timestamp", clientTimestampMs)
            if (!instructions.isNullOrBlank()) {
                root.put("response", JSONObject().put("instructions", instructions))
            }
            return root.toString()
        }
        if (provider == VoiceProvider.BAIDU) {
            val root = JSONObject()
                .put("event_id", eventId)
                .put("type", TYPE_RESPONSE_CREATE)
            if (!instructions.isNullOrBlank()) {
                root.put("response", JSONObject().put("instructions", instructions))
            }
            return root.toString()
        }
        return StepFunRealtimeProtocol.buildResponseCreatePayload(instructions, eventId)
    }

    fun buildResponseCancelPayload(
        provider: VoiceProvider = VoiceProvider.STEPFUN,
        eventId: String = "event_cancel_${UUID.randomUUID()}",
        clientTimestampMs: Long = System.currentTimeMillis()
    ): String {
        if (provider == VoiceProvider.GLM) {
            return JSONObject()
                .put("event_id", eventId)
                .put("type", TYPE_RESPONSE_CANCEL)
                .put("client_timestamp", clientTimestampMs)
                .toString()
        }
        return StepFunRealtimeProtocol.buildResponseCancelPayload(eventId)
    }

    fun isAudioDeltaEvent(json: JSONObject): Boolean {
        return json.optString("type") in AUDIO_DELTA_TYPES
    }

    fun extractAudioDeltaBytes(json: JSONObject): ByteArray? {
        if (!isAudioDeltaEvent(json)) return null
        val encoded = json.optString("delta").ifBlank { json.optString("audio") }
        if (encoded.isBlank()) return null
        return runCatching { Base64.getDecoder().decode(encoded) }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
    }

    fun parseDownlinkEvent(payload: String): StepFunDownlinkEvent {
        return try {
            val json = JSONObject(payload)
            when (val type = json.optString("type")) {
                TYPE_SESSION_CREATED -> {
                    val sessionId = json.optJSONObject("session")?.optString("id").orEmpty()
                    StepFunDownlinkEvent.SessionCreated(sessionId)
                }
                TYPE_SESSION_UPDATED -> {
                    val sessionId = json.optJSONObject("session")?.optString("id").orEmpty()
                    StepFunDownlinkEvent.SessionUpdated(sessionId)
                }
                TYPE_SPEECH_STARTED -> StepFunDownlinkEvent.SpeechStarted
                TYPE_SPEECH_STOPPED -> StepFunDownlinkEvent.SpeechStopped
                TYPE_INPUT_AUDIO_CLEARED,
                TYPE_SPEECH_BACKCHANNEL -> StepFunDownlinkEvent.SpeechCleared
                TYPE_ASR_COMPLETED -> StepFunDownlinkEvent.AsrCompleted(
                    transcript = json.optString("transcript"),
                    itemId = json.optString("item_id")
                )
                TYPE_AUDIO_TRANSCRIPT_DELTA,
                TYPE_OUTPUT_AUDIO_TRANSCRIPT_DELTA,
                TYPE_TEXT_DELTA -> StepFunDownlinkEvent.AssistantTextDelta(
                    delta = json.optString("delta"),
                    responseId = json.optString("response_id")
                )
                TYPE_AUDIO_TRANSCRIPT_DONE,
                TYPE_OUTPUT_AUDIO_TRANSCRIPT_DONE,
                TYPE_TEXT_DONE -> StepFunDownlinkEvent.AssistantTextDone(
                    text = json.optString("text").ifBlank { json.optString("transcript") },
                    responseId = json.optString("response_id")
                )
                TYPE_AUDIO_DONE,
                TYPE_OUTPUT_AUDIO_DONE,
                TYPE_SESSION_OUTPUT_AUDIO_DONE ->
                    StepFunDownlinkEvent.AssistantAudioDone(json.optString("response_id"))
                TYPE_RESPONSE_CREATED -> StepFunDownlinkEvent.ResponseStarted(
                    json.optJSONObject("response")?.optString("id").orEmpty()
                )
                TYPE_OUTPUT_ITEM_DONE -> {
                    val item = json.optJSONObject("item")
                    val call = if (item?.optString("type") == "function_call") {
                        parseFunctionCall(item)
                    } else {
                        null
                    }
                    if (call == null) {
                        StepFunDownlinkEvent.Unknown(type)
                    } else {
                        StepFunDownlinkEvent.FunctionCallsRequested(listOf(call))
                    }
                }
                TYPE_FUNCTION_CALL_DONE -> {
                    val call = parseFunctionCall(json)
                    if (call == null) {
                        StepFunDownlinkEvent.Unknown(type)
                    } else {
                        StepFunDownlinkEvent.FunctionCallsRequested(listOf(call))
                    }
                }
                TYPE_RESPONSE_DONE -> {
                    val response = json.optJSONObject("response")
                    val calls = parseFunctionCalls(response?.optJSONArray("output"))
                    val statusError = response
                        ?.optJSONObject("status_details")
                        ?.optJSONObject("error")
                    StepFunDownlinkEvent.ResponseDone(
                        responseId = response?.optString("id").orEmpty(),
                        status = response?.optString("status").orEmpty(),
                        calls = calls,
                        errorCode = statusError?.optString("code").orEmpty(),
                        errorMessage = statusError?.optString("message").orEmpty()
                    )
                }
                TYPE_RESPONSE_CANCELLED -> {
                    val response = json.optJSONObject("response")
                    StepFunDownlinkEvent.ResponseDone(
                        responseId = response?.optString("id").orEmpty(),
                        status = "cancelled",
                        calls = emptyList(),
                        errorCode = "",
                        errorMessage = ""
                    )
                }
                TYPE_ERROR -> {
                    val error = json.optJSONObject("error")
                    StepFunDownlinkEvent.ErrorEvent(
                        code = error?.optString("code")
                            ?.ifBlank { json.optString("err_code") }
                            ?.ifBlank { json.optString("code") }
                            .orEmpty(),
                        message = error?.optString("message")
                            ?.ifBlank { json.optString("err_msg") }
                            ?.ifBlank { json.optString("message") }
                            .orEmpty()
                    )
                }
                else -> StepFunDownlinkEvent.Unknown(type)
            }
        } catch (error: Exception) {
            StepFunDownlinkEvent.ErrorEvent("JSON_PARSE_ERROR", error.message ?: "invalid downlink event")
        }
    }

    fun isRecoverableError(code: String?, message: String?): Boolean {
        return StepFunRealtimeProtocol.isRecoverableError(code, message)
    }

    fun shouldSendCancelOnSpeechStarted(provider: VoiceProvider): Boolean {
        // GLM 的 server_vad 由服务端托管打断，客户端再发 response.cancel 会触发 stop_task_error
        return provider != VoiceProvider.GLM
    }

    fun shouldRequestPostToolResponse(
        provider: VoiceProvider,
        initialResponseProducedAudio: Boolean,
        allCallsSucceeded: Boolean,
        executedToolNames: Collection<String>
    ): Boolean {
        if (!allCallsSucceeded) return true
        if (executedToolNames.any { it == VoiceVehicleToolRegistry.TOOL_QUERY_STATUS }) return true
        if ((provider == VoiceProvider.STEPFUN || provider == VoiceProvider.GLM) && initialResponseProducedAudio) return false
        return true
    }

    private fun parseFunctionCall(json: JSONObject): VoiceToolCallRequest? {
        val name = json.optString("name").trim()
        if (name.isEmpty()) return null
        val explicitCallId = json.optString("call_id").trim().ifBlank { json.optString("id").trim() }
        val callId = explicitCallId.ifBlank {
            val responseId = json.optString("response_id").trim()
            val eventId = json.optString("event_id").trim()
            when {
                responseId.isNotEmpty() ->
                    "$SYNTHETIC_CALL_ID_PREFIX${responseId}_${json.optInt("output_index", 0)}_$name"
                eventId.isNotEmpty() ->
                    "$SYNTHETIC_CALL_ID_PREFIX$eventId"
                else ->
                    "$SYNTHETIC_CALL_ID_PREFIX${UUID.randomUUID()}"
            }
        }
        val arguments = when (val raw = json.opt("arguments")) {
            is String -> raw
            is JSONObject -> raw.toString()
            null -> "{}"
            else -> raw.toString()
        }
        return VoiceToolCallRequest(callId = callId, name = name, argumentsJson = arguments)
    }

    private fun parseFunctionCalls(items: JSONArray?): List<VoiceToolCallRequest> {
        if (items == null || items.length() == 0) return emptyList()
        val calls = mutableListOf<VoiceToolCallRequest>()
        for (index in 0 until items.length()) {
            val item = items.optJSONObject(index) ?: continue
            if (item.optString("type") != "function_call") continue
            parseFunctionCall(item)?.let(calls::add)
        }
        return calls
    }
}
