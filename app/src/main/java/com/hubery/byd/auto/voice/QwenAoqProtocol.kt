package com.hubery.byd.auto.voice

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class QwenAoqRelayEndpoint(
    val routeIndex: Int,
    val endpoint: String,
    val port: Int,
    val tcpPort: Int = 0
)

data class QwenAoqTicket(
    val token: String,
    val sid: String,
    val certFingerprint: String,
    val relayEndpoints: List<QwenAoqRelayEndpoint>,
    val workspaceIdHash: String
)

sealed class QwenAoqDownlinkEvent {
    data class SessionCreated(val sessionId: String) : QwenAoqDownlinkEvent()
    data class SessionUpdated(val sessionId: String) : QwenAoqDownlinkEvent()
    data object SpeechStarted : QwenAoqDownlinkEvent()
    data class SpeechStopped(val invalidTurn: Boolean) : QwenAoqDownlinkEvent()
    data class AsrDelta(val text: String, val stash: String) : QwenAoqDownlinkEvent()
    data class AsrCompleted(val transcript: String, val itemId: String) : QwenAoqDownlinkEvent()
    data class AssistantTextDelta(val delta: String, val responseId: String) : QwenAoqDownlinkEvent()
    data class AssistantTextDone(val text: String, val responseId: String) : QwenAoqDownlinkEvent()
    data class AssistantAudioDone(val responseId: String) : QwenAoqDownlinkEvent()
    data class ResponseStarted(val responseId: String) : QwenAoqDownlinkEvent()
    data class FunctionCallsRequested(val items: List<VoiceToolCallRequest>) : QwenAoqDownlinkEvent()
    data class ResponseDone(
        val responseId: String,
        val status: String,
        val cancelReason: String = "",
        val calls: List<VoiceToolCallRequest> = emptyList(),
        val errorCode: String = "",
        val errorMessage: String = ""
    ) : QwenAoqDownlinkEvent()
    data class ErrorEvent(val errorType: String, val code: String, val message: String) : QwenAoqDownlinkEvent()
    data class Ignored(val type: String) : QwenAoqDownlinkEvent()
}

object QwenAoqProtocol {
    const val DEFAULT_ALLOCATE_PATH = "/api/v1/webrtc/realtime"
    const val HEADER_TRANSPORT = "x-dashscope-rtc-transport"
    const val TRANSPORT_MOQ = "moq"

    const val TYPE_SESSION_UPDATE = "session.update"
    const val TYPE_CONVERSATION_ITEM_CREATE = "conversation.item.create"
    const val TYPE_RESPONSE_CREATE = "response.create"
    const val TYPE_RESPONSE_CANCEL = "response.cancel"

    const val TYPE_SESSION_CREATED = "session.created"
    const val TYPE_SESSION_UPDATED = "session.updated"
    const val TYPE_SPEECH_STARTED = "input_audio_buffer.speech_started"
    const val TYPE_SPEECH_STOPPED = "input_audio_buffer.speech_stopped"
    const val TYPE_ASR_DELTA = "conversation.item.input_audio_transcription.delta"
    const val TYPE_ASR_COMPLETED = "conversation.item.input_audio_transcription.completed"
    const val TYPE_AUDIO_TRANSCRIPT_DELTA = "response.audio_transcript.delta"
    const val TYPE_AUDIO_TRANSCRIPT_DONE = "response.audio_transcript.done"
    const val TYPE_TEXT_DELTA = "response.text.delta"
    const val TYPE_TEXT_DONE = "response.text.done"
    const val TYPE_AUDIO_DONE = "response.audio.done"
    const val TYPE_RESPONSE_CREATED = "response.created"
    const val TYPE_OUTPUT_ITEM_DONE = "response.output_item.done"
    const val TYPE_FUNCTION_CALL_DONE = "response.function_call_arguments.done"
    const val TYPE_RESPONSE_DONE = "response.done"
    const val TYPE_ERROR = "error"

    private const val UNSUPPORTED_HOST_HINT =
        "AOQ 接入需填写百炼业务空间域名（如 https://<WorkspaceId>.cn-beijing.maas.aliyuncs.com 或直接填 WorkspaceId）"

    fun resolveAllocateUrl(rawEndpoint: String, model: String): String {
        val trimmed = rawEndpoint.trim()
        require(trimmed.isNotEmpty()) { UNSUPPORTED_HOST_HINT }

        val candidate = when {
            trimmed.startsWith("wss://", ignoreCase = true) -> "https://${trimmed.substring(6)}"
            trimmed.startsWith("ws://", ignoreCase = true) -> "http://${trimmed.substring(5)}"
            trimmed.startsWith("https://", ignoreCase = true) ||
                trimmed.startsWith("http://", ignoreCase = true) -> trimmed
            !trimmed.contains("/") && !trimmed.contains(".") ->
                "https://$trimmed.cn-beijing.maas.aliyuncs.com$DEFAULT_ALLOCATE_PATH"
            else -> "https://$trimmed"
        }

        val httpUrl = candidate.toHttpUrl()
        val host = httpUrl.host.lowercase()
        if (host == "dashscope.aliyuncs.com" || host == "dashscope-intl.aliyuncs.com") {
            throw IllegalArgumentException(UNSUPPORTED_HOST_HINT)
        }

        val builder = httpUrl.newBuilder()
        if (!httpUrl.encodedPath.contains("/webrtc/realtime")) {
            builder.encodedPath(DEFAULT_ALLOCATE_PATH)
        }
        val cleanModel = model.trim()
        if (httpUrl.queryParameter("model").isNullOrBlank() && cleanModel.isNotEmpty()) {
            builder.setQueryParameter("model", cleanModel)
        }
        return builder.build().toString()
    }

    fun parseAllocateResponse(responseText: String): QwenAoqTicket {
        val root = JSONObject(responseText)
        val token = root.optString("aoqTokenForClient").trim()
        val sid = root.optString("sid").trim()
        val certFingerprint = root.optString("clientRelayCertFingerprint").trim()
        val endpointsArr = root.optJSONArray("clientRelayEndpoints")
        val endpoints = mutableListOf<QwenAoqRelayEndpoint>()
        if (endpointsArr != null) {
            for (index in 0 until endpointsArr.length()) {
                val item = endpointsArr.optJSONObject(index) ?: continue
                val endpoint = item.optString("endpoint").trim()
                val port = item.optInt("port", 0)
                if (endpoint.isEmpty() || port <= 0) continue
                val routeIndex = if (item.has("route_index")) item.optInt("route_index", index) else index
                val tcpPort = item.optInt("tcp_port", 0)
                endpoints.add(
                    QwenAoqRelayEndpoint(
                        routeIndex = routeIndex,
                        endpoint = endpoint,
                        port = port,
                        tcpPort = tcpPort
                    )
                )
            }
        }
        require(token.isNotEmpty()) { "AOQ 响应缺少 aoqTokenForClient" }
        require(sid.isNotEmpty()) { "AOQ 响应缺少 sid" }
        require(endpoints.isNotEmpty()) { "AOQ 响应缺少可用的 clientRelayEndpoints" }
        val workspaceIdHash = root.optJSONObject("extraInfo")?.optString("workspaceIdHash").orEmpty().trim()
        return QwenAoqTicket(
            token = token,
            sid = sid,
            certFingerprint = certFingerprint,
            relayEndpoints = endpoints,
            workspaceIdHash = workspaceIdHash
        )
    }

    fun buildSessionUpdatePayload(
        config: VoiceAssistantConfig,
        tools: JSONArray? = null,
        eventId: String = "event_${UUID.randomUUID()}"
    ): String {
        val session = JSONObject()
            .put("modalities", JSONArray(listOf("text", "audio")))
            .put("voice", config.qwenVoiceId.ifBlank { VoiceAssistantConfig.DEFAULT_QWEN_VOICE_ID })
            .put("input_audio_format", "pcm")
            .put("output_audio_format", "pcm")
            .put("enable_speech_emotion", true)
            .put(
                "instructions",
                SeeduplexProtocol.buildSystemInstructions(
                    enableVehicleTools = config.enableVehicleTools,
                    allowDoorLockTool = config.allowDoorLockTool,
                    customInstructions = config.customInstructions
                )
            )
            .put(
                "turn_detection",
                JSONObject()
                    .put("type", "smart_turn_v2")
                    .put("eagerness", "medium")
            )
        if (tools != null && tools.length() > 0) {
            session.put("tools", tools)
        }
        return JSONObject()
            .put("event_id", eventId)
            .put("type", TYPE_SESSION_UPDATE)
            .put("session", session)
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

    fun buildGreetingUserItemPayload(
        text: String,
        eventId: String = "event_greet_${UUID.randomUUID()}"
    ): String {
        val content = JSONArray().put(
            JSONObject()
                .put("type", "input_text")
                .put("text", "请原样向我打个招呼：$text")
        )
        val item = JSONObject()
            .put("type", "message")
            .put("role", "user")
            .put("content", content)
        return JSONObject()
            .put("event_id", eventId)
            .put("type", TYPE_CONVERSATION_ITEM_CREATE)
            .put("item", item)
            .toString()
    }

    fun buildResponseCreatePayload(
        eventId: String = "event_response_${UUID.randomUUID()}"
    ): String {
        return JSONObject()
            .put("event_id", eventId)
            .put("type", TYPE_RESPONSE_CREATE)
            .put("response", JSONObject().put("modalities", JSONArray(listOf("audio", "text"))))
            .toString()
    }

    fun buildResponseCancelPayload(
        eventId: String = "event_cancel_${UUID.randomUUID()}"
    ): String {
        return JSONObject()
            .put("event_id", eventId)
            .put("type", TYPE_RESPONSE_CANCEL)
            .toString()
    }

    fun parseDownlinkEvent(payload: String): QwenAoqDownlinkEvent {
        return try {
            val json = JSONObject(payload)
            when (val type = json.optString("type")) {
                TYPE_SESSION_CREATED -> QwenAoqDownlinkEvent.SessionCreated(
                    json.optJSONObject("session")?.optString("id").orEmpty()
                )
                TYPE_SESSION_UPDATED -> QwenAoqDownlinkEvent.SessionUpdated(
                    json.optJSONObject("session")?.optString("id").orEmpty()
                )
                TYPE_SPEECH_STARTED -> QwenAoqDownlinkEvent.SpeechStarted
                TYPE_SPEECH_STOPPED -> QwenAoqDownlinkEvent.SpeechStopped(
                    invalidTurn = json.optString("reason") == "turn_invalid"
                )
                TYPE_ASR_DELTA -> QwenAoqDownlinkEvent.AsrDelta(
                    text = json.optString("text"),
                    stash = json.optString("stash")
                )
                TYPE_ASR_COMPLETED -> QwenAoqDownlinkEvent.AsrCompleted(
                    transcript = json.optString("transcript"),
                    itemId = json.optString("item_id")
                )
                TYPE_AUDIO_TRANSCRIPT_DELTA, TYPE_TEXT_DELTA -> QwenAoqDownlinkEvent.AssistantTextDelta(
                    delta = json.optString("delta"),
                    responseId = json.optString("response_id")
                )
                TYPE_AUDIO_TRANSCRIPT_DONE, TYPE_TEXT_DONE -> QwenAoqDownlinkEvent.AssistantTextDone(
                    text = json.optString("text").ifBlank { json.optString("transcript") },
                    responseId = json.optString("response_id")
                )
                TYPE_AUDIO_DONE -> QwenAoqDownlinkEvent.AssistantAudioDone(json.optString("response_id"))
                TYPE_RESPONSE_CREATED -> QwenAoqDownlinkEvent.ResponseStarted(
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
                        QwenAoqDownlinkEvent.Ignored(type)
                    } else {
                        QwenAoqDownlinkEvent.FunctionCallsRequested(listOf(call))
                    }
                }
                TYPE_FUNCTION_CALL_DONE -> {
                    val call = parseFunctionCall(json)
                    if (call == null) {
                        QwenAoqDownlinkEvent.Ignored(type)
                    } else {
                        QwenAoqDownlinkEvent.FunctionCallsRequested(listOf(call))
                    }
                }
                TYPE_RESPONSE_DONE -> {
                    val response = json.optJSONObject("response")
                    val statusDetails = response?.optJSONObject("status_details")
                    val statusError = statusDetails?.optJSONObject("error")
                    QwenAoqDownlinkEvent.ResponseDone(
                        responseId = response?.optString("id").orEmpty(),
                        status = response?.optString("status").orEmpty(),
                        cancelReason = statusDetails?.optString("reason").orEmpty(),
                        calls = parseFunctionCalls(response?.optJSONArray("output")),
                        errorCode = statusError?.optString("code").orEmpty(),
                        errorMessage = statusError?.optString("message").orEmpty()
                    )
                }
                TYPE_ERROR -> {
                    val error = json.optJSONObject("error")
                    QwenAoqDownlinkEvent.ErrorEvent(
                        errorType = error?.optString("type").orEmpty(),
                        code = error?.optString("code")
                            ?.ifBlank { json.optString("code") }
                            .orEmpty(),
                        message = error?.optString("message")
                            ?.ifBlank { json.optString("message") }
                            .orEmpty()
                    )
                }
                else -> QwenAoqDownlinkEvent.Ignored(type)
            }
        } catch (error: Exception) {
            QwenAoqDownlinkEvent.ErrorEvent(
                errorType = "client_parse_error",
                code = "JSON_PARSE_ERROR",
                message = error.message ?: "invalid AOQ downlink event"
            )
        }
    }

    fun isRecoverableError(errorType: String?, code: String?, message: String?): Boolean {
        val typeLower = errorType.orEmpty().lowercase()
        val combined = "${code.orEmpty()} ${message.orEmpty()}".lowercase()
        if (typeLower == "server_error") return false
        return combined.contains("another response is in progress") ||
            combined.contains("already has an active response") ||
            combined.contains("no active response") ||
            combined.contains("response_cancel_not_active") ||
            combined.contains("cancellation failed") ||
            (typeLower == "invalid_request_error" && combined.contains("cancel"))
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
