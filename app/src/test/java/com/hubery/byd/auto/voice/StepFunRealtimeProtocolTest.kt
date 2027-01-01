package com.hubery.byd.auto.voice

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class StepFunRealtimeProtocolTest {

    @Test
    fun `websocket urls normalize to okhttp http schemes`() {
        assertEquals(
            "https://api.stepfun.com/v1/realtime",
            StepFunRealtimeProtocol.normalizeWebSocketUrl("wss://api.stepfun.com/v1/realtime")
        )
        assertEquals(
            "https://api.stepfun.com/step_plan/v1/realtime",
            StepFunRealtimeProtocol.normalizeWebSocketUrl("wss://api.stepfun.com/step_plan/v1/realtime")
        )
        assertEquals(
            "http://localhost:8080/realtime",
            StepFunRealtimeProtocol.normalizeWebSocketUrl("ws://localhost:8080/realtime")
        )
        assertEquals(
            "https://api.stepfun.com/v1/realtime",
            StepFunRealtimeProtocol.normalizeWebSocketUrl("https://api.stepfun.com/v1/realtime")
        )
    }

    @Test
    fun `session update uses pcm16 server vad and wrapped function tools`() {
        val config = VoiceAssistantConfig(
            provider = VoiceProvider.STEPFUN,
            stepFunVoiceId = "wenrounansheng",
            enableVehicleTools = true,
            allowDoorLockTool = false
        )
        val tools = VoiceVehicleToolRegistry.buildStepFunToolsJsonArray(allowDoorLock = false)
        val root = JSONObject(
            StepFunRealtimeProtocol.buildSessionUpdatePayload(
                config = config,
                tools = tools,
                eventId = "evt-session"
            )
        )

        assertEquals("session.update", root.getString("type"))
        assertEquals("evt-session", root.getString("event_id"))
        val session = root.getJSONObject("session")
        assertEquals("pcm16", session.getString("input_audio_format"))
        assertEquals("pcm16", session.getString("output_audio_format"))
        assertEquals("wenrounansheng", session.getString("voice"))
        val turnDetection = session.getJSONObject("turn_detection")
        assertEquals("server_vad", turnDetection.getString("type"))
        assertEquals(0.6, turnDetection.getDouble("threshold"), 0.001)
        assertEquals(300, turnDetection.getInt("prefix_padding_ms"))
        assertEquals(500, turnDetection.getInt("silence_duration_ms"))

        val firstTool = session.getJSONArray("tools").getJSONObject(0)
        assertEquals("function", firstTool.getString("type"))
        assertEquals("auto", session.getString("tool_choice"))
        assertFalse(firstTool.has("name"))
        assertEquals("control_window", firstTool.getJSONObject("function").getString("name"))
        assertEquals("object", firstTool.getJSONObject("function").getJSONObject("parameters").getString("type"))
    }

    @Test
    fun `audio commit payload uses expected event type`() {
        val root = JSONObject(StepFunRealtimeProtocol.buildAudioCommitPayload("evt-commit"))
        assertEquals("input_audio_buffer.commit", root.getString("type"))
        assertEquals("evt-commit", root.getString("event_id"))
    }

    @Test
    fun `parser maps cleared and speech backchannel to SpeechCleared`() {
        val cleared = StepFunRealtimeProtocol.parseDownlinkEvent("""{"type":"input_audio_buffer.cleared"}""")
        val backchannel = StepFunRealtimeProtocol.parseDownlinkEvent("""{"type":"input_audio_buffer.speech_backchannel"}""")
        assertTrue(cleared is StepFunDownlinkEvent.SpeechCleared)
        assertTrue(backchannel is StepFunDownlinkEvent.SpeechCleared)
    }

    @Test
    fun `audio append payload contains base64 pcm bytes`() {
        val pcm = byteArrayOf(0, 0, 1, 0, 2, 0)
        val root = JSONObject(StepFunRealtimeProtocol.buildAudioAppendPayload(pcm, "evt-audio"))

        assertEquals("input_audio_buffer.append", root.getString("type"))
        assertEquals("evt-audio", root.getString("event_id"))
        val decoded = Base64.getDecoder().decode(root.getString("audio"))
        assertTrue(pcm.contentEquals(decoded))
    }

    @Test
    fun `tool output payload uses function_call_output item`() {
        val root = JSONObject(
            StepFunRealtimeProtocol.buildToolOutputPayload(
                VoiceToolCallOutput("call-1", """{"ok":true,"detail":"已打开"}"""),
                "evt-tool"
            )
        )

        assertEquals("conversation.item.create", root.getString("type"))
        val item = root.getJSONObject("item")
        assertEquals("function_call_output", item.getString("type"))
        assertEquals("call-1", item.getString("call_id"))
        assertTrue(item.getString("output").contains("已打开"))
    }

    @Test
    fun `parser handles function call done and response done output`() {
        val callDone = StepFunRealtimeProtocol.parseDownlinkEvent(
            """
            {
              "type": "response.function_call_arguments.done",
              "call_id": "call-1",
              "name": "control_ac",
              "arguments": "{\"driver_temp\":24}"
            }
            """.trimIndent()
        ) as StepFunDownlinkEvent.FunctionCallsRequested

        assertEquals(1, callDone.items.size)
        assertEquals("call-1", callDone.items[0].callId)
        assertEquals("control_ac", callDone.items[0].name)
        assertTrue(callDone.items[0].argumentsJson.contains("24"))

        val responseDone = StepFunRealtimeProtocol.parseDownlinkEvent(
            """
            {
              "type": "response.done",
              "response": {
                "id": "resp-1",
                "status": "completed",
                "output": [
                  {"type": "function_call", "call_id": "call-2", "name": "control_window", "arguments": "{\"target\":\"driver\"}"}
                ]
              }
            }
            """.trimIndent()
        ) as StepFunDownlinkEvent.ResponseDone

        assertEquals("resp-1", responseDone.responseId)
        assertEquals(1, responseDone.calls.size)
        assertEquals("call-2", responseDone.calls[0].callId)
    }

    @Test
    fun `parser handles function call from output item done`() {
        val event = StepFunRealtimeProtocol.parseDownlinkEvent(
            """
            {
              "type": "response.output_item.done",
              "item": {
                "type": "function_call",
                "call_id": "call-3",
                "name": "control_ac",
                "arguments": "{\"power\":true}"
              }
            }
            """.trimIndent()
        ) as StepFunDownlinkEvent.FunctionCallsRequested

        assertEquals(1, event.items.size)
        assertEquals("call-3", event.items[0].callId)
        assertEquals("control_ac", event.items[0].name)
    }

    @Test
    fun `session created does not start audio before session updated`() {
        val created = StepFunRealtimeProtocol.parseDownlinkEvent(
            """{"type":"session.created","session":{"id":"sess-1"}}"""
        )
        val updated = StepFunRealtimeProtocol.parseDownlinkEvent(
            """{"type":"session.updated","session":{"id":"sess-1"}}"""
        )

        assertTrue(created is StepFunDownlinkEvent.SessionCreated)
        assertTrue(updated is StepFunDownlinkEvent.SessionUpdated)
    }

    @Test
    fun `stepfun tool registry excludes door lock unless enabled`() {
        val disabled = VoiceVehicleToolRegistry.buildStepFunToolsJsonArray(allowDoorLock = false)
        val enabled = VoiceVehicleToolRegistry.buildStepFunToolsJsonArray(allowDoorLock = true)
        val disabledNames = (0 until disabled.length()).map {
            disabled.getJSONObject(it).getJSONObject("function").getString("name")
        }
        val enabledNames = (0 until enabled.length()).map {
            enabled.getJSONObject(it).getJSONObject("function").getString("name")
        }

        assertFalse(disabledNames.contains(VoiceVehicleToolRegistry.TOOL_CONTROL_DOOR_LOCK))
        assertTrue(enabledNames.contains(VoiceVehicleToolRegistry.TOOL_CONTROL_DOOR_LOCK))
    }

    @Test
    fun `recoverable errors classify benign protocol races separately from fatal errors`() {
        assertTrue(StepFunRealtimeProtocol.isRecoverableError("response_cancel_not_active", ""))
        assertTrue(
            StepFunRealtimeProtocol.isRecoverableError(
                "conversation_already_has_active_response",
                "Conversation already has an active response"
            )
        )
        assertTrue(StepFunRealtimeProtocol.isRecoverableError("", "No active response found"))
        assertTrue(StepFunRealtimeProtocol.isRecoverableError("", "no ongoing response to cancel"))
        assertTrue(StepFunRealtimeProtocol.isRecoverableError("response_not_active", ""))
        assertFalse(StepFunRealtimeProtocol.isRecoverableError("401", "invalid_api_key"))
        assertFalse(StepFunRealtimeProtocol.isRecoverableError("insufficient_quota", "quota exceeded"))
    }

    @Test
    fun `response done extracts status details error for failed turns`() {
        val event = StepFunRealtimeProtocol.parseDownlinkEvent(
            """
            {
              "type": "response.done",
              "response": {
                "id": "resp-fail-1",
                "status": "failed",
                "status_details": {
                  "type": "failed",
                  "error": {
                    "code": "server_error",
                    "message": "temporary upstream failure"
                  }
                },
                "output": []
              }
            }
            """.trimIndent()
        ) as StepFunDownlinkEvent.ResponseDone

        assertEquals("resp-fail-1", event.responseId)
        assertEquals("failed", event.status)
        assertEquals("server_error", event.errorCode)
        assertEquals("temporary upstream failure", event.errorMessage)
    }

    @Test
    fun `pcm16 rms decodes signed negative samples accurately`() {
        val nearSilence = byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFE.toByte(), 0xFF.toByte())
        val nearSilenceAmp = PcmAudioIo.computeRmsAmplitude(nearSilence)
        assertTrue("Expected near-zero amplitude for -1/-2 PCM16, got $nearSilenceAmp", nearSilenceAmp < 0.001f)

        val fullScaleNeg = byteArrayOf(0x00, 0x80.toByte(), 0xFF.toByte(), 0x7F)
        val fullScaleAmp = PcmAudioIo.computeRmsAmplitude(fullScaleNeg)
        assertTrue("Expected ~1.0 amplitude for full-scale PCM16, got $fullScaleAmp", fullScaleAmp > 0.99f)
    }

    @Test
    fun `echo gate blocks uplink during playback queue and tail holdoff`() {
        assertTrue(PcmAudioIo.isEchoGated(playbackGated = true, queueEmpty = true, nowElapsedMs = 2000L, holdoffUntilMs = 1000L))
        assertTrue(PcmAudioIo.isEchoGated(playbackGated = false, queueEmpty = false, nowElapsedMs = 2000L, holdoffUntilMs = 1000L))
        assertTrue(PcmAudioIo.isEchoGated(playbackGated = false, queueEmpty = true, nowElapsedMs = 999L, holdoffUntilMs = 1000L))
        assertFalse(PcmAudioIo.isEchoGated(playbackGated = false, queueEmpty = true, nowElapsedMs = 1000L, holdoffUntilMs = 1000L))
    }
}
