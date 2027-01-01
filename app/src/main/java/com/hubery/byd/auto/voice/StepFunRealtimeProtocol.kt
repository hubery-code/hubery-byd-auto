package com.hubery.byd.auto.voice

import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64
import java.util.UUID

sealed class StepFunDownlinkEvent {
    data class SessionCreated(val sessionId: String) : StepFunDownlinkEvent()
    data class SessionUpdated(val sessionId: String) : StepFunDownlinkEvent()
    data object SpeechStarted : StepFunDownlinkEvent()
    data object SpeechStopped : StepFunDownlinkEvent()
    data object SpeechCleared : StepFunDownlinkEvent()
    data class AsrCompleted(val transcript: String, val itemId: String) : StepFunDownlinkEvent()
    data class AssistantTextDelta(val delta: String, val responseId: String) : StepFunDownlinkEvent()
    data class AssistantTextDone(val text: String, val responseId: String) : StepFunDownlinkEvent()
    data class AssistantAudioDone(val responseId: String) : StepFunDownlinkEvent()
    data class ResponseStarted(val responseId: String) : StepFunDownlinkEvent()
    data class FunctionCallsRequested(val items: List<VoiceToolCallRequest>) : StepFunDownlinkEvent()
    data class ResponseDone(
        val responseId: String,
        val status: String,
        val calls: List<VoiceToolCallRequest>,
        val errorCode: String = "",
        val errorMessage: String = ""
    ) : StepFunDownlinkEvent()
    data class ErrorEvent(val code: String, val message: String) : StepFunDownlinkEvent()
    data class Unknown(val type: String) : StepFunDownlinkEvent()
}

object StepFunRealtimeProtocol {
    const val TYPE_SESSION_UPDATE = "session.update"
    const val TYPE_AUDIO_APPEND = "input_audio_buffer.append"
    const val TYPE_AUDIO_COMMIT = "input_audio_buffer.commit"
    const val TYPE_CONVERSATION_ITEM_CREATE = "conversation.item.create"
    const val TYPE_RESPONSE_CREATE = "response.create"
    const val TYPE_RESPONSE_CANCEL = "response.cancel"

    const val TYPE_SESSION_CREATED = "session.created"
    const val TYPE_SESSION_UPDATED = "session.updated"
    const val TYPE_SPEECH_STARTED = "input_audio_buffer.speech_started"
    const val TYPE_SPEECH_STOPPED = "input_audio_buffer.speech_stopped"
    const val TYPE_INPUT_AUDIO_CLEARED = "input_audio_buffer.cleared"
    const val TYPE_SPEECH_BACKCHANNEL = "input_audio_buffer.speech_backchannel"
    const val TYPE_ASR_COMPLETED = "conversation.item.input_audio_transcription.completed"
    const val TYPE_AUDIO_TRANSCRIPT_DELTA = "response.audio_transcript.delta"
    const val TYPE_AUDIO_TRANSCRIPT_DONE = "response.audio_transcript.done"
    const val TYPE_TEXT_DELTA = "response.text.delta"
    const val TYPE_TEXT_DONE = "response.text.done"
    const val TYPE_AUDIO_DELTA = "response.audio.delta"
    const val TYPE_AUDIO_DONE = "response.audio.done"
    const val TYPE_RESPONSE_CREATED = "response.created"
    const val TYPE_OUTPUT_ITEM_DONE = "response.output_item.done"
    const val TYPE_FUNCTION_CALL_DONE = "response.function_call_arguments.done"
    const val TYPE_RESPONSE_DONE = "response.done"
    const val TYPE_ERROR = "error"

    fun normalizeWebSocketUrl(raw: String): String {
        val value = raw.trim()
        return when {
            value.startsWith("wss://", ignoreCase = true) -> "https://${value.substring(6)}"
            value.startsWith("ws://", ignoreCase = true) -> "http://${value.substring(5)}"
            else -> value
        }
    }

    fun buildSessionUpdatePayload(
        config: VoiceAssistantConfig,
        tools: JSONArray? = null,
        eventId: String = "event_${UUID.randomUUID()}"
    ): String {
        val session = JSONObject()
            .put("modalities", JSONArray(listOf("text", "audio")))
            .put(
                "instructions",
                SeeduplexProtocol.buildSystemInstructions(
                    enableVehicleTools = config.enableVehicleTools,
                    allowDoorLockTool = config.allowDoorLockTool,
                    customInstructions = config.customInstructions
                )
            )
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
        if (tools != null && tools.length() > 0) {
            session.put("tools", tools)
            session.put("tool_choice", "auto")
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
        return JSONObject()
            .put("event_id", eventId)
            .put("type", TYPE_AUDIO_APPEND)
            .put("audio", Base64.getEncoder().encodeToString(audio))
            .toString()
    }

    fun buildAudioCommitPayload(
        eventId: String = "event_commit_${UUID.randomUUID()}"
    ): String {
        return JSONObject()
            .put("event_id", eventId)
            .put("type", TYPE_AUDIO_COMMIT)
            .toString()
    }

    fun buildToolOutputPayload(
        output: VoiceToolCallOutput,
        eventId: String = "event_tool_${UUID.randomUUID()}"
    ): String {
        val item = JSONObject()
            .put("type", "function_call_output")
            .put("call_id", output.callId)
            .put("output", output.resultText)
        return JSONObject()
            .put("event_id", eventId)
            .put("type", TYPE_CONVERSATION_ITEM_CREATE)
            .put("item", item)
            .toString()
    }

    fun buildResponseCreatePayload(
        instructions: String? = null,
        eventId: String = "event_response_${UUID.randomUUID()}"
    ): String {
        val root = JSONObject()
            .put("event_id", eventId)
            .put("type", TYPE_RESPONSE_CREATE)
        if (!instructions.isNullOrBlank()) {
            root.put("session", JSONObject().put("instructions", instructions))
        }
        return root.toString()
    }

    fun buildResponseCancelPayload(eventId: String = "event_cancel_${UUID.randomUUID()}"): String {
        return JSONObject()
            .put("event_id", eventId)
            .put("type", TYPE_RESPONSE_CANCEL)
            .toString()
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
                TYPE_AUDIO_TRANSCRIPT_DELTA, TYPE_TEXT_DELTA -> StepFunDownlinkEvent.AssistantTextDelta(
                    delta = json.optString("delta"),
                    responseId = json.optString("response_id")
                )
                TYPE_AUDIO_TRANSCRIPT_DONE, TYPE_TEXT_DONE -> StepFunDownlinkEvent.AssistantTextDone(
                    text = json.optString("text").ifBlank { json.optString("transcript") },
                    responseId = json.optString("response_id")
                )
                TYPE_AUDIO_DONE -> StepFunDownlinkEvent.AssistantAudioDone(json.optString("response_id"))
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
        val normalized = "${code.orEmpty()} ${message.orEmpty()}".lowercase()
        return normalized.contains("response_cancel_not_active") ||
            normalized.contains("no active response") ||
            normalized.contains("no ongoing response") ||
            normalized.contains("response_not_active") ||
            normalized.contains("conversation_already_has_active_response") ||
            normalized.contains("already has an active response") ||
            normalized.contains("input_audio_buffer_commit_empty") ||
            normalized.contains("buffer too small") ||
            normalized.contains("cancellation failed") ||
            normalized.contains("stop_task_error") ||
            normalized.contains("context canceled") ||
            normalized.contains("context cancelled")
    }

    private fun parseFunctionCall(json: JSONObject): VoiceToolCallRequest? {
        val callId = json.optString("call_id").trim()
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
