package com.hubery.byd.auto.voice

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeeduplexProtocolTest {

    @Test
    fun `system instructions enforce clarification for ambiguous left or right window`() {
        val prompt = SeeduplexProtocol.buildSystemInstructions(
            enableVehicleTools = true,
            allowDoorLockTool = false
        )

        assertTrue(prompt.contains("打开左边车窗"))
        assertTrue(prompt.contains("左前"))
        assertTrue(prompt.contains("左后"))
        assertTrue(prompt.contains("追问"))
        assertTrue(prompt.contains("control_window"))
        assertTrue(prompt.contains("control_system_ui"))
        assertTrue(prompt.contains("control_vehicle_feature"))
        assertTrue(prompt.contains("分屏"))
        assertTrue(prompt.contains("回到桌面"))
        assertTrue(prompt.contains("模拟音"))
        assertTrue(prompt.contains("按摩"))
        assertTrue(prompt.contains("level_delta"))
        assertTrue(prompt.contains("默认一档"))
        assertTrue(prompt.contains("胎压"))
        assertTrue(prompt.contains("PM2.5"))
        assertTrue(prompt.contains("navigate_to"))
        assertTrue(prompt.contains("open_app"))
        assertTrue(prompt.contains("play_music"))
        assertTrue(prompt.contains("control_media"))
        assertTrue(prompt.contains("保持语音助手在线"))
        assertFalse(prompt.contains("点歌后对话会自动结束"))
        assertFalse(prompt.contains("发起播放或切歌后对话会自动结束"))
        assertTrue(prompt.contains("未开放车门锁"))
    }

    @Test
    fun `buildSessionCreatePayload includes tools and exact audio formats`() {
        val config = VoiceAssistantConfig(
            apiKey = "test-key",
            voiceId = "zh_female_vv_jupiter_bigtts",
            modelVersion = "1.2.6.1",
            enableVehicleTools = true,
            allowDoorLockTool = false
        )
        val tools = VoiceVehicleToolRegistry.buildToolsJsonArray(allowDoorLock = false)
        val raw = SeeduplexProtocol.buildSessionCreatePayload(
            sessionId = "sess-123",
            config = config,
            tools = tools,
            eventId = "evt-1"
        )
        val root = JSONObject(raw)

        assertEquals("session.create", root.getString("type"))
        assertEquals("evt-1", root.getString("event_id"))
        val session = root.getJSONObject("session")
        assertEquals("sess-123", session.getString("id"))
        assertEquals("1.2.6.1", session.getString("model"))
        assertEquals("speech_opus", session.getJSONObject("audio").getJSONObject("input").getJSONObject("format").getString("type"))
        assertEquals(16000, session.getJSONObject("audio").getJSONObject("input").getJSONObject("format").getInt("rate"))
        assertEquals("ogg_opus", session.getJSONObject("audio").getJSONObject("output").getJSONObject("format").getString("type"))
        assertEquals(24000, session.getJSONObject("audio").getJSONObject("output").getJSONObject("format").getInt("rate"))
        assertEquals("zh_female_vv_jupiter_bigtts", session.getJSONObject("audio").getJSONObject("output").getString("voice"))

        val parsedTools = session.getJSONArray("tools")
        assertTrue(parsedTools.length() >= 6)
        val names = (0 until parsedTools.length()).map { parsedTools.getJSONObject(it).getString("name") }
        assertTrue(names.contains(VoiceVehicleToolRegistry.TOOL_CONTROL_WINDOW))
        assertTrue(names.contains(VoiceVehicleToolRegistry.TOOL_CONTROL_SEAT))
        assertTrue(names.contains(VoiceVehicleToolRegistry.TOOL_CONTROL_SYSTEM_UI))
        assertTrue(names.contains(VoiceVehicleToolRegistry.TOOL_CONTROL_VEHICLE_FEATURE))
        assertTrue(names.contains(VoiceVehicleToolRegistry.TOOL_NAVIGATE_TO))
        assertTrue(names.contains(VoiceVehicleToolRegistry.TOOL_OPEN_APP))
        assertTrue(names.contains(VoiceVehicleToolRegistry.TOOL_PLAY_MUSIC))
        assertTrue(names.contains(VoiceVehicleToolRegistry.TOOL_CONTROL_MEDIA))
        assertFalse(names.contains(VoiceVehicleToolRegistry.TOOL_CONTROL_DOOR_LOCK))
    }

    @Test
    fun `parseDownlinkEvent parses session created, asr, text, and multi function call`() {
        val created = SeeduplexProtocol.parseDownlinkEvent(
            """{"type":"session.created","session":{"id":"d-1"},"debug_info":{"log_id":"log-9"}}"""
        )
        assertEquals(SeeduplexDownlinkEvent.SessionCreated("d-1", "log-9"), created)

        val asrDelta = SeeduplexProtocol.parseDownlinkEvent(
            """{"type":"conversation.item.input_audio_transcription.delta","item_id":"i1","delta":"打开主驾车窗"}"""
        )
        assertEquals(SeeduplexDownlinkEvent.AsrDelta("打开主驾车窗", "i1"), asrDelta)

        val asrDone = SeeduplexProtocol.parseDownlinkEvent(
            """{"type":"conversation.item.input_audio_transcription.completed","item_id":"i1","transcript":"打开主驾车窗"}"""
        )
        assertEquals(SeeduplexDownlinkEvent.AsrCompleted("打开主驾车窗", "i1"), asrDone)

        val textDelta = SeeduplexProtocol.parseDownlinkEvent(
            """{"type":"response.output_text.delta","response_id":"r1","delta":"好的，"}"""
        )
        assertEquals(SeeduplexDownlinkEvent.AssistantTextDelta("好的，", "r1"), textDelta)

        val fc = SeeduplexProtocol.parseDownlinkEvent(
            """
            {
              "type": "response.function_call_arguments.done",
              "items": [
                {"call_id": "c1", "name": "control_window", "arguments": "{\"target\":\"driver\",\"action\":\"open_full\"}"},
                {"call_id": "c2", "name": "control_ac", "arguments": {"driver_temp": 24}}
              ]
            }
            """.trimIndent()
        ) as SeeduplexDownlinkEvent.FunctionCallRequested
        assertEquals(2, fc.items.size)
        assertEquals("c1", fc.items[0].callId)
        assertEquals("control_window", fc.items[0].name)
        assertEquals("c2", fc.items[1].callId)
        assertEquals("control_ac", fc.items[1].name)

        val err = SeeduplexProtocol.parseDownlinkEvent(
            """{"type":"error","error":{"code":"401001","message":"invalid api key"}}"""
        )
        assertEquals(SeeduplexDownlinkEvent.ErrorEvent("401001", "invalid api key"), err)
    }

    @Test
    fun `buildToolOutputCreatePayload emits tool role item matching call_id`() {
        val raw = SeeduplexProtocol.buildToolOutputCreatePayload(
            outputs = listOf(VoiceToolCallOutput("call-42", """{"ok":true,"detail":"已打开主驾车窗"}""")),
            eventId = "evt-tool"
        )
        val root = JSONObject(raw)
        assertEquals("conversation.item.create", root.getString("type"))
        assertEquals("evt-tool", root.getString("event_id"))
        val item = root.getJSONArray("items").getJSONObject(0)
        assertEquals("message", item.getString("type"))
        assertEquals("tool", item.getString("role"))
        assertEquals("call-42", item.getString("call_id"))
        val content = item.getJSONArray("content").getJSONObject(0)
        assertEquals("input_text", content.getString("type"))
        assertTrue(content.getString("text").contains("已打开主驾车窗"))
    }

    @Test
    fun `config defaults to websocket with floating ball and resolves quic frontier host`() {
        val defaults = VoiceAssistantConfig()
        assertFalse(defaults.useQuicTransport)
        assertTrue(defaults.showFloatingBall)
        assertEquals(
            "wss://openspeech.bytedance.com",
            VoiceAssistantConfigStore.resolveDialogAddress(defaults)
        )

        val quicDefault = defaults.copy(useQuicTransport = true)
        assertEquals(
            "wss://frontier.voice.cn-beijing.volces.com",
            VoiceAssistantConfigStore.resolveDialogAddress(quicDefault)
        )

        val quicCustom = defaults.copy(
            useQuicTransport = true,
            frontierUrl = "wss://custom-frontier.example.com:8443/api/v3/duplex/realtime/dialogue"
        )
        assertEquals(
            "wss://custom-frontier.example.com:8443",
            VoiceAssistantConfigStore.resolveDialogAddress(quicCustom)
        )
    }

    @Test
    fun `voice wave style parses all ids and falls back to aurora ribbon`() {
        assertEquals(VoiceWaveStyle.AURORA_RIBBON, VoiceAssistantConfig().waveStyle)
        assertEquals(VoiceWaveStyle.AURORA_RIBBON, VoiceWaveStyle.fromId("aurora_ribbon"))
        assertEquals(VoiceWaveStyle.SPECTRUM_BARS, VoiceWaveStyle.fromId("spectrum_bars"))
        assertEquals(VoiceWaveStyle.NEON_HORIZON, VoiceWaveStyle.fromId("NEON_HORIZON"))
        assertEquals(VoiceWaveStyle.AURORA_RIBBON, VoiceWaveStyle.fromId("unknown"))
        assertEquals(VoiceWaveStyle.AURORA_RIBBON, VoiceWaveStyle.fromId(null))
    }
}
