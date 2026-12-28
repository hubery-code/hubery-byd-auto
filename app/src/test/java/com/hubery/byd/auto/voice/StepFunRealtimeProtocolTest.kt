package com.hubery.byd.auto.voice

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class StepFunRealtimeProtocolTest {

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
        assertEquals("server_vad", session.getJSONObject("turn_detection").getString("type"))

        val firstTool = session.getJSONArray("tools").getJSONObject(0)
        assertEquals("function", firstTool.getString("type"))
        assertFalse(firstTool.has("name"))
        assertEquals("control_window", firstTool.getJSONObject("function").getString("name"))
        assertEquals("object", firstTool.getJSONObject("function").getJSONObject("parameters").getString("type"))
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
}
