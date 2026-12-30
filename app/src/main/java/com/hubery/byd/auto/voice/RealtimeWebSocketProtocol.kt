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
    const val TYPE_SESSION_UPDATE = StepFunRealtimeProtocol.TYPE_SESSION_UPDATE
    const val TYPE_AUDIO_APPEND = StepFunRealtimeProtocol.TYPE_AUDIO_APPEND
    const val TYPE_CONVERSATION_ITEM_CREATE = StepFunRealtimeProtocol.TYPE_CONVERSATION_ITEM_CREATE
    const val TYPE_RESPONSE_CREATE = StepFunRealtimeProtocol.TYPE_RESPONSE_CREATE
    const val TYPE_RESPONSE_CANCEL = StepFunRealtimeProtocol.TYPE_RESPONSE_CANCEL

    const val TYPE_SESSION_CREATED = StepFunRealtimeProtocol.TYPE_SESSION_CREATED
    const val TYPE_SESSION_UPDATED = StepFunRealtimeProtocol.TYPE_SESSION_UPDATED
    const val TYPE_SPEECH_STARTED = StepFunRealtimeProtocol.TYPE_SPEECH_STARTED
    const val TYPE_SPEECH_STOPPED = StepFunRealtimeProtocol.TYPE_SPEECH_STOPPED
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
    const val TYPE_ERROR = StepFunRealtimeProtocol.TYPE_ERROR

    private val AUDIO_DELTA_TYPES = setOf(
        TYPE_AUDIO_DELTA,
        TYPE_OUTPUT_AUDIO_DELTA,
        TYPE_SESSION_OUTPUT_AUDIO_DELTA
    )

    fun audioConfigFor(provider: VoiceProvider): RealtimeAudioConfig {
        return when (provider) {
            VoiceProvider.STEPFUN -> RealtimeAudioConfig.STEPFUN_24K
            VoiceProvider.QWEN -> RealtimeAudioConfig.QWEN_OMNI_16K_24K
            VoiceProvider.GLM -> RealtimeAudioConfig.GLM_REALTIME_16K_24K
            VoiceProvider.BAIDU -> RealtimeAudioConfig.BAIDU_16K
            VoiceProvider.DOUBAO -> RealtimeAudioConfig.STEPFUN_24K
        }
    }

    fun providerShortName(provider: VoiceProvider): String {
        return when (provider) {
            VoiceProvider.DOUBAO -> "豆包"
            VoiceProvider.STEPFUN -> "StepFun"
            VoiceProvider.QWEN -> "阿里云 Qwen-Omni"
            VoiceProvider.GLM -> "智谱 GLM-Realtime"
            VoiceProvider.BAIDU -> "百度 Flex"
        }
    }

    fun normalizeWebSocketUrl(raw: String): String {
        return StepFunRealtimeProtocol.normalizeWebSocketUrl(raw)
    }

    fun buildConnectionSpec(config: VoiceAssistantConfig, apiKey: String): RealtimeConnectionSpec {
        val provider = config.provider
        val trimmedKey = apiKey.trim()
        val (rawUrl, model) = when (provider) {
            VoiceProvider.STEPFUN -> config.stepFunUrl to config.stepFunModel
            VoiceProvider.QWEN -> config.qwenUrl to config.qwenModel
            VoiceProvider.GLM -> config.glmUrl to config.glmModel
            VoiceProvider.BAIDU -> config.baiduUrl to config.baiduModel
            VoiceProvider.DOUBAO -> config.stepFunUrl to config.stepFunModel
        }

        val httpUrl = normalizeWebSocketUrl(rawUrl).toHttpUrl()
        val urlBuilder = httpUrl.newBuilder()
        if (httpUrl.queryParameter("model").isNullOrBlank() && model.isNotBlank()) {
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
            VoiceProvider.STEPFUN, VoiceProvider.QWEN ->
                VoiceVehicleToolRegistry.buildStepFunToolsJsonArray(allowDoorLock)
            VoiceProvider.GLM, VoiceProvider.BAIDU, VoiceProvider.DOUBAO ->
                VoiceVehicleToolRegistry.buildToolsJsonArray(allowDoorLock)
        }
    }

    fun buildSessionUpdatePayload(
        config: VoiceAssistantConfig,
        tools: JSONArray? = null,
        eventId: String = "event_${UUID.randomUUID()}"
    ): String {
        val instructions = SeeduplexProtocol.buildSystemInstructions(
            enableVehicleTools = config.enableVehicleTools,
            allowDoorLockTool = config.allowDoorLockTool,
            customInstructions = config.customInstructions
        )
        val session = JSONObject()
            .put("modalities", JSONArray(listOf("text", "audio")))
            .put("instructions", instructions)

        when (config.provider) {
            VoiceProvider.STEPFUN, VoiceProvider.DOUBAO -> {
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
            VoiceProvider.QWEN -> {
                session
                    .put("voice", config.qwenVoiceId.ifBlank { VoiceAssistantConfig.DEFAULT_QWEN_VOICE_ID })
                    .put("input_audio_format", "pcm")
                    .put("output_audio_format", "pcm")
                    .put(
                        "turn_detection",
                        JSONObject()
                            .put("type", "server_vad")
                            .put("threshold", 0.5)
                            .put("prefix_padding_ms", 300)
                            .put("silence_duration_ms", 500)
                    )
            }
            VoiceProvider.GLM -> {
                session
                    .put("model", config.glmModel.ifBlank { VoiceAssistantConfig.DEFAULT_GLM_MODEL })
                    .put("voice", config.glmVoiceId.ifBlank { VoiceAssistantConfig.DEFAULT_GLM_VOICE_ID })
                    .put("input_audio_format", "pcm16")
                    .put("output_audio_format", "pcm")
                    .put("turn_detection", JSONObject().put("type", "server_vad"))
                    .put(
                        "beta_fields",
                        JSONObject()
                            .put("chat_mode", "audio")
                            .put("tts_source", "e2e")
                    )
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
        }

        return JSONObject()
            .put("event_id", eventId)
            .put("type", TYPE_SESSION_UPDATE)
            .put("session", session)
            .toString()
    }

    fun buildAudioAppendPayload(
        audio: ByteArray,
        eventId: String = "event_${UUID.randomUUID()}"
    ): String {
        return StepFunRealtimeProtocol.buildAudioAppendPayload(audio, eventId)
    }

    fun buildToolOutputPayload(
        output: VoiceToolCallOutput,
        eventId: String = "event_tool_${UUID.randomUUID()}"
    ): String {
        return StepFunRealtimeProtocol.buildToolOutputPayload(output, eventId)
    }

    fun buildResponseCreatePayload(
        instructions: String? = null,
        eventId: String = "event_response_${UUID.randomUUID()}"
    ): String {
        return StepFunRealtimeProtocol.buildResponseCreatePayload(instructions, eventId)
    }

    fun buildResponseCancelPayload(eventId: String = "event_cancel_${UUID.randomUUID()}"): String {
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

    private fun parseFunctionCall(json: JSONObject): VoiceToolCallRequest? {
        val callId = json.optString("call_id").trim().ifBlank { json.optString("id").trim() }
        val name = json.optString("name").trim()
        if (callId.isEmpty() || name.isEmpty()) return null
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
