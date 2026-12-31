package com.hubery.byd.auto.voice

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QwenAoqProtocolTest {

    @Test
    fun `qwen preset contains only audio 31 models and custom`() {
        assertEquals(
            listOf(
                QwenPreset.AUDIO_31_FLASH,
                QwenPreset.AUDIO_31_PLUS,
                QwenPreset.CUSTOM
            ),
            QwenPreset.entries
        )
        assertEquals("qwen-audio-3.1-realtime-flash", QwenPreset.AUDIO_31_FLASH.model)
        assertEquals("qwen-audio-3.1-realtime-plus", QwenPreset.AUDIO_31_PLUS.model)
        assertEquals("longanqian_v3.1", QwenPreset.AUDIO_31_FLASH.defaultVoiceId)
        assertFalse(QwenPreset.AUDIO_31_FLASH.model.contains("omni", ignoreCase = true))
        assertEquals(
            QwenPreset.AUDIO_31_FLASH,
            QwenPreset.infer("qwen-audio-3.1-realtime-flash", "https://token-plan.cn-beijing.maas.aliyuncs.com")
        )
        assertEquals(
            QwenPreset.AUDIO_31_PLUS,
            QwenPreset.infer("qwen-audio-3.1-realtime-plus", "wss://token-plan.cn-beijing.maas.aliyuncs.com/api-ws/v1/realtime")
        )
        assertEquals(
            QwenPreset.AUDIO_31_FLASH,
            QwenPreset.infer("qwen-audio-3.1-realtime-flash", "https://ws-custom123.cn-beijing.maas.aliyuncs.com")
        )
        assertEquals(
            QwenPreset.CUSTOM,
            QwenPreset.infer("qwen-audio-unknown", "https://ws-custom123.cn-beijing.maas.aliyuncs.com")
        )
        assertEquals(QwenPreset.AUDIO_31_PLUS, QwenPreset.fromId("qwen_audio_31_plus"))
    }

    @Test
    fun `resolveAllocateUrl normalizes workspace id domain and wss urls`() {
        assertEquals(
            "https://token-plan.cn-beijing.maas.aliyuncs.com/api/v1/webrtc/realtime?model=qwen-audio-3.1-realtime-flash",
            QwenAoqProtocol.resolveAllocateUrl("token-plan", "qwen-audio-3.1-realtime-flash")
        )
        assertEquals(
            "https://llm-abc123.cn-beijing.maas.aliyuncs.com/api/v1/webrtc/realtime?model=qwen-audio-3.1-realtime-flash",
            QwenAoqProtocol.resolveAllocateUrl("llm-abc123", "qwen-audio-3.1-realtime-flash")
        )
        assertEquals(
            "https://llm-abc123.cn-beijing.maas.aliyuncs.com/api/v1/webrtc/realtime?model=qwen-audio-3.1-realtime-plus",
            QwenAoqProtocol.resolveAllocateUrl("llm-abc123.cn-beijing.maas.aliyuncs.com", "qwen-audio-3.1-realtime-plus")
        )
        assertEquals(
            "https://llm-abc123.cn-beijing.maas.aliyuncs.com/api/v1/webrtc/realtime?model=qwen-audio-3.1-realtime-flash",
            QwenAoqProtocol.resolveAllocateUrl("wss://llm-abc123.cn-beijing.maas.aliyuncs.com/api-ws/v1/realtime", "qwen-audio-3.1-realtime-flash")
        )
        assertEquals(
            "https://llm-abc123.ap-southeast-1.maas.aliyuncs.com/api/v1/webrtc/realtime?model=custom-model",
            QwenAoqProtocol.resolveAllocateUrl(
                "https://llm-abc123.ap-southeast-1.maas.aliyuncs.com/api/v1/webrtc/realtime?model=custom-model",
                "ignored-model"
            )
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `resolveAllocateUrl rejects legacy dashscope host with clear guidance`() {
        QwenAoqProtocol.resolveAllocateUrl("wss://dashscope.aliyuncs.com/api-ws/v1/realtime", "qwen-audio-3.1-realtime-flash")
    }

    @Test
    fun `parseAllocateResponse maps ticket fields and falls back route index`() {
        val json = """
            {
              "sid": "sid-001",
              "aoqTokenForClient": "tok-abc",
              "clientRelayCertFingerprint": "sha256/deadbeef",
              "clientRelayEndpoints": [
                {"endpoint": "121.199.1.2", "port": 8443},
                {"endpoint": "121.199.1.3", "port": 8444, "route_index": 5, "tcp_port": 8445}
              ],
              "extraInfo": {"workspaceIdHash": "hash-xyz"}
            }
        """.trimIndent()
        val ticket = QwenAoqProtocol.parseAllocateResponse(json)
        assertEquals("tok-abc", ticket.token)
        assertEquals("sid-001", ticket.sid)
        assertEquals("sha256/deadbeef", ticket.certFingerprint)
        assertEquals("hash-xyz", ticket.workspaceIdHash)
        assertEquals(2, ticket.relayEndpoints.size)
        assertEquals(0, ticket.relayEndpoints[0].routeIndex)
        assertEquals(5, ticket.relayEndpoints[1].routeIndex)
        assertEquals(8445, ticket.relayEndpoints[1].tcpPort)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `parseAllocateResponse fails when relays missing`() {
        QwenAoqProtocol.parseAllocateResponse("""{"sid":"s","aoqTokenForClient":"t","clientRelayEndpoints":[]}""")
    }

    @Test
    fun `buildSessionUpdatePayload uses smart_turn_v2 voice emotion and nested tools`() {
        val cfg = VoiceAssistantConfig(
            provider = VoiceProvider.QWEN,
            qwenVoiceId = "longanqian_v3.1",
            enableVehicleTools = true,
            allowDoorLockTool = false
        )
        val tools = VoiceVehicleToolRegistry.buildStepFunToolsJsonArray(allowDoorLock = false)
        val root = JSONObject(QwenAoqProtocol.buildSessionUpdatePayload(cfg, tools, "evt-aoq"))
        assertEquals("session.update", root.getString("type"))
        val session = root.getJSONObject("session")
        assertEquals("longanqian_v3.1", session.getString("voice"))
        assertEquals("pcm", session.getString("input_audio_format"))
        assertEquals("pcm", session.getString("output_audio_format"))
        assertTrue(session.getBoolean("enable_speech_emotion"))
        val turn = session.getJSONObject("turn_detection")
        assertEquals("smart_turn_v2", turn.getString("type"))
        assertEquals("medium", turn.getString("eagerness"))
        assertTrue(session.getJSONArray("tools").getJSONObject(0).has("function"))
        assertEquals(
            "control_window",
            session.getJSONArray("tools").getJSONObject(0).getJSONObject("function").getString("name")
        )
    }

    @Test
    fun `tool output and response create match official fun-audiochat schema`() {
        val output = JSONObject(
            QwenAoqProtocol.buildToolOutputPayload(
                VoiceToolCallOutput("call-42", """{"ok":true}"""),
                "evt-out"
            )
        )
        assertEquals("conversation.item.create", output.getString("type"))
        assertEquals("function_call_output", output.getJSONObject("item").getString("type"))
        assertEquals("call-42", output.getJSONObject("item").getString("call_id"))

        val respCreate = JSONObject(QwenAoqProtocol.buildResponseCreatePayload("evt-resp"))
        assertEquals("response.create", respCreate.getString("type"))
        assertTrue(respCreate.has("response"))
        assertFalse(respCreate.has("session"))
        assertEquals("audio", respCreate.getJSONObject("response").getJSONArray("modalities").getString(0))
    }

    @Test
    fun `parseDownlinkEvent handles smart turn invalid ambient calls cancel and errors`() {
        val invalidStop = QwenAoqProtocol.parseDownlinkEvent(
            """{"type":"input_audio_buffer.speech_stopped","reason":"turn_invalid"}"""
        )
        assertTrue((invalidStop as QwenAoqDownlinkEvent.SpeechStopped).invalidTurn)

        val asrDelta = QwenAoqProtocol.parseDownlinkEvent(
            """{"type":"conversation.item.input_audio_transcription.delta","text":"打开","stash":"空调"}"""
        )
        asrDelta as QwenAoqDownlinkEvent.AsrDelta
        assertEquals("打开", asrDelta.text)
        assertEquals("空调", asrDelta.stash)

        val ambient = QwenAoqProtocol.parseDownlinkEvent(
            """{"type":"conversation.item.ambient_audio_transcription.delta","text":"嗯"}"""
        )
        assertTrue(ambient is QwenAoqDownlinkEvent.Ignored)

        val callDone = QwenAoqProtocol.parseDownlinkEvent(
            """{"type":"response.function_call_arguments.done","call_id":"c1","name":"control_ac","arguments":"{\"power\":true}"}"""
        )
        callDone as QwenAoqDownlinkEvent.FunctionCallsRequested
        assertEquals("c1", callDone.items.single().callId)
        assertEquals("control_ac", callDone.items.single().name)

        val cancelled = QwenAoqProtocol.parseDownlinkEvent(
            """{"type":"response.done","response":{"id":"r1","status":"cancelled","status_details":{"reason":"turn_detected"}}}"""
        )
        cancelled as QwenAoqDownlinkEvent.ResponseDone
        assertEquals("cancelled", cancelled.status)
        assertEquals("turn_detected", cancelled.cancelReason)

        val recoverable = QwenAoqProtocol.parseDownlinkEvent(
            """{"type":"error","error":{"type":"invalid_request_error","code":"invalid_value","message":"Cannot create response while another response is in progress."}}"""
        )
        recoverable as QwenAoqDownlinkEvent.ErrorEvent
        assertTrue(QwenAoqProtocol.isRecoverableError(recoverable.errorType, recoverable.code, recoverable.message))

        assertFalse(QwenAoqProtocol.isRecoverableError("server_error", "internal", "LLM connection failed"))
    }
}
