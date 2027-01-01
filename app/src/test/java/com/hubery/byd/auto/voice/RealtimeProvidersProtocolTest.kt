package com.hubery.byd.auto.voice

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class RealtimeProvidersProtocolTest {

    @Test
    fun `presets infer and match defaults accurately`() {
        assertEquals(
            GlmPreset.REALTIME_FLASH,
            GlmPreset.infer("glm-realtime-flash", "wss://open.bigmodel.cn/api/paas/v4/realtime")
        )
        assertEquals(
            GlmPreset.REALTIME_AIR,
            GlmPreset.infer("glm-realtime-air", "wss://open.bigmodel.cn/api/paas/v4/realtime")
        )
        assertEquals(GlmPreset.CUSTOM, GlmPreset.infer("other", "wss://example.com/ws"))

        assertEquals(
            BaiduPreset.FLEX_V1,
            BaiduPreset.infer("qianfan-realtime-flex-v1", "wss://aip.baidubce.com/ws/2.0/speech/v1/realtime")
        )
        assertEquals(
            listOf(BaiduPreset.FLEX_V1, BaiduPreset.CUSTOM),
            BaiduPreset.entries
        )
        assertEquals(
            BaiduPreset.CUSTOM,
            BaiduPreset.infer("audio-realtime-far", "wss://aip.baidubce.com/ws/2.0/speech/v1/realtime")
        )
        assertNull(BaiduPreset.fromId("baidu_lite_near"))
    }

    @Test
    fun `audioConfigFor returns expected sample rates per ws provider`() {
        val stepFun = RealtimeWebSocketProtocol.audioConfigFor(VoiceProvider.STEPFUN)
        assertEquals(24000, stepFun.captureSampleRate)
        assertEquals(24000, stepFun.playbackSampleRate)

        val glm = RealtimeWebSocketProtocol.audioConfigFor(VoiceProvider.GLM)
        assertEquals(16000, glm.captureSampleRate)
        assertEquals(24000, glm.playbackSampleRate)

        val baidu = RealtimeWebSocketProtocol.audioConfigFor(VoiceProvider.BAIDU)
        assertEquals(16000, baidu.captureSampleRate)
        assertEquals(16000, baidu.playbackSampleRate)
    }

    @Test
    fun `glm protocol edge cases stay recoverable and aligned with server vad`() {
        assertTrue(RealtimeWebSocketProtocol.isRecoverableError("stop_task_error", "no active task"))
        assertTrue(RealtimeWebSocketProtocol.isRecoverableError("response_cancel_not_active", ""))
        assertTrue(
            RealtimeWebSocketProtocol.isRecoverableError(
                "model_query_error",
                """request failed: Post "https://api-internal-mm.zhipuai-infra.cn/v1/chat/completions": context canceled"""
            )
        )
        assertTrue(RealtimeWebSocketProtocol.isRecoverableError("model_query_error", "context cancelled"))

        val cancelled = RealtimeWebSocketProtocol.parseDownlinkEvent(
            """{"type":"response.cancelled","response":{"id":"r2","status":"cancelled"}}"""
        )
        assertTrue(cancelled is StepFunDownlinkEvent.ResponseDone)
        assertEquals("cancelled", (cancelled as StepFunDownlinkEvent.ResponseDone).status)

        assertTrue(RealtimeWebSocketProtocol.shouldSendCancelOnSpeechStarted(VoiceProvider.STEPFUN))
        assertFalse(RealtimeWebSocketProtocol.shouldSendCancelOnSpeechStarted(VoiceProvider.GLM))

        assertTrue(GlmPreset.isLegacyRemovedVoice("chuichui"))
        assertTrue(GlmPreset.isLegacyRemovedVoice("Douji"))
        assertFalse(GlmPreset.isLegacyRemovedVoice("tongtong"))
    }

    @Test
    fun `provider transport flags separate sdk and websocket providers`() {
        assertFalse(VoiceProvider.DOUBAO.isWebSocketRealtime)
        assertFalse(VoiceProvider.QWEN.isWebSocketRealtime)
        assertTrue(VoiceProvider.STEPFUN.isWebSocketRealtime)
        assertTrue(VoiceProvider.GLM.isWebSocketRealtime)
        assertTrue(VoiceProvider.BAIDU.isWebSocketRealtime)
        assertEquals(
            listOf(VoiceProvider.DOUBAO, VoiceProvider.STEPFUN, VoiceProvider.QWEN, VoiceProvider.GLM),
            VoiceProvider.visibleEntries
        )
        assertFalse(VoiceProvider.BAIDU.isVisibleInUi)
    }

    @Test
    fun `buildConnectionSpec handles bearer headers model deduplication and baidu access token`() {
        val stepFunSpec = RealtimeWebSocketProtocol.buildConnectionSpec(
            VoiceAssistantConfig(provider = VoiceProvider.STEPFUN),
            "sk-step-test"
        )
        assertEquals(
            "https://api.stepfun.com/v1/realtime?model=stepaudio-3-realtime",
            stepFunSpec.url
        )
        assertEquals("Bearer sk-step-test", stepFunSpec.authHeader)

        val glmSpec = RealtimeWebSocketProtocol.buildConnectionSpec(
            VoiceAssistantConfig(provider = VoiceProvider.GLM),
            "glm-id.secret"
        )
        assertEquals(
            "https://open.bigmodel.cn/api/paas/v4/realtime",
            glmSpec.url
        )
        assertEquals("Bearer glm-id.secret", glmSpec.authHeader)

        val baiduKeySpec = RealtimeWebSocketProtocol.buildConnectionSpec(
            VoiceAssistantConfig(provider = VoiceProvider.BAIDU),
            "bce-v3/ALTAK-fake/sig"
        )
        assertEquals(
            "https://aip.baidubce.com/ws/2.0/speech/v1/realtime?model=qianfan-realtime-flex-v1",
            baiduKeySpec.url
        )
        assertEquals("Bearer bce-v3/ALTAK-fake/sig", baiduKeySpec.authHeader)

        val baiduTokenSpec = RealtimeWebSocketProtocol.buildConnectionSpec(
            VoiceAssistantConfig(provider = VoiceProvider.BAIDU),
            "24.1234567890.token"
        )
        assertEquals(
            "https://aip.baidubce.com/ws/2.0/speech/v1/realtime?model=qianfan-realtime-flex-v1&access_token=24.1234567890.token",
            baiduTokenSpec.url
        )
        assertNull(baiduTokenSpec.authHeader)
    }

    @Test
    fun `buildSessionUpdatePayload matches glm and baidu formats`() {
        val glmCfg = VoiceAssistantConfig(provider = VoiceProvider.GLM, glmVoiceId = "xiaochen")
        val glmTools = RealtimeWebSocketProtocol.buildToolsJsonArray(VoiceProvider.GLM, allowDoorLock = false)
        val glmRoot = JSONObject(
            RealtimeWebSocketProtocol.buildSessionUpdatePayload(glmCfg, glmTools, "evt-g")
        )
        assertTrue(glmRoot.getLong("client_timestamp") > 0L)
        val glmSession = glmRoot.getJSONObject("session")
        assertEquals("glm-realtime-flash", glmSession.getString("model"))
        assertEquals("pcm", glmSession.getString("input_audio_format"))
        assertEquals("pcm", glmSession.getString("output_audio_format"))
        assertEquals("xiaochen", glmSession.getString("voice"))
        assertEquals("audio", glmSession.getJSONObject("beta_fields").getString("chat_mode"))
        assertEquals("e2e", glmSession.getJSONObject("beta_fields").getString("tts_source"))
        assertFalse(glmSession.getJSONObject("beta_fields").getBoolean("auto_search"))
        assertFalse(glmSession.getJSONArray("tools").getJSONObject(0).has("function"))
        assertEquals("control_window", glmSession.getJSONArray("tools").getJSONObject(0).getString("name"))
        for (index in 0 until glmSession.getJSONArray("tools").length()) {
            val params = glmSession.getJSONArray("tools")
                .getJSONObject(index)
                .getJSONObject("parameters")
            assertTrue("tool #$index missing required list", params.has("required"))
            val required = params.getJSONArray("required")
            assertTrue("tool #$index has empty required", required.length() > 0)
            for (reqIndex in 0 until required.length()) {
                assertTrue(params.getJSONObject("properties").has(required.getString(reqIndex)))
            }
        }

        val glmGreetingCfg = VoiceAssistantConfig(
            provider = VoiceProvider.GLM,
            enableGreeting = true,
            greetingText = "你好呀"
        )
        val glmGreetingSession = JSONObject(
            RealtimeWebSocketProtocol.buildSessionUpdatePayload(glmGreetingCfg, null, "evt-g2")
        ).getJSONObject("session")
        val greetingConfig = glmGreetingSession.getJSONObject("beta_fields").getJSONObject("greeting_config")
        assertTrue(greetingConfig.getBoolean("enable"))
        assertEquals("你好呀", greetingConfig.getString("content"))

        val baiduDefaultVoiceCfg = VoiceAssistantConfig(provider = VoiceProvider.BAIDU, baiduVoiceId = "default")
        val baiduTools = RealtimeWebSocketProtocol.buildToolsJsonArray(VoiceProvider.BAIDU, allowDoorLock = false)
        val baiduSessionDefault = JSONObject(
            RealtimeWebSocketProtocol.buildSessionUpdatePayload(baiduDefaultVoiceCfg, baiduTools, "evt-b1")
        ).getJSONObject("session")
        assertEquals("pcm16", baiduSessionDefault.getString("input_audio_format"))
        assertEquals("pcm16", baiduSessionDefault.getString("output_audio_format"))
        assertFalse(baiduSessionDefault.has("voice"))
        assertFalse(baiduSessionDefault.getJSONArray("tools").getJSONObject(0).has("function"))

        val baiduCustomVoiceCfg = VoiceAssistantConfig(provider = VoiceProvider.BAIDU, baiduVoiceId = "BV700_streaming")
        val baiduSessionCustom = JSONObject(
            RealtimeWebSocketProtocol.buildSessionUpdatePayload(baiduCustomVoiceCfg, baiduTools, "evt-b2")
        ).getJSONObject("session")
        assertEquals("BV700_streaming", baiduSessionCustom.getString("voice"))
    }

    @Test
    fun `downlink parser handles audio and transcript event variants and call id fallback`() {
        val pcm = byteArrayOf(1, 2, 3, 4)
        val b64 = Base64.getEncoder().encodeToString(pcm)

        val audioEvent1 = JSONObject("""{"type":"response.audio.delta","delta":"$b64"}""")
        val audioEvent2 = JSONObject("""{"type":"response.output_audio.delta","delta":"$b64"}""")
        val audioEvent3 = JSONObject("""{"type":"session.output_audio.delta","audio":"$b64"}""")
        assertArrayEquals(pcm, RealtimeWebSocketProtocol.extractAudioDeltaBytes(audioEvent1))
        assertArrayEquals(pcm, RealtimeWebSocketProtocol.extractAudioDeltaBytes(audioEvent2))
        assertArrayEquals(pcm, RealtimeWebSocketProtocol.extractAudioDeltaBytes(audioEvent3))

        val transcriptDelta = RealtimeWebSocketProtocol.parseDownlinkEvent(
            """{"type":"response.output_audio_transcript.delta","delta":"你好","response_id":"r1"}"""
        )
        assertTrue(transcriptDelta is StepFunDownlinkEvent.AssistantTextDelta)
        assertEquals("你好", (transcriptDelta as StepFunDownlinkEvent.AssistantTextDelta).delta)

        val audioDone = RealtimeWebSocketProtocol.parseDownlinkEvent(
            """{"type":"response.output_audio.done","response_id":"r1"}"""
        )
        assertTrue(audioDone is StepFunDownlinkEvent.AssistantAudioDone)

        val callWithIdFallback = RealtimeWebSocketProtocol.parseDownlinkEvent(
            """{"type":"response.function_call_arguments.done","id":"fallback-call","name":"control_ac","arguments":{"power":true}}"""
        )
        assertTrue(callWithIdFallback is StepFunDownlinkEvent.FunctionCallsRequested)
        val call = (callWithIdFallback as StepFunDownlinkEvent.FunctionCallsRequested).items.single()
        assertNotNull(call)
        assertEquals("fallback-call", call.callId)
        assertEquals("control_ac", call.name)
    }

    @Test
    fun `glm function call without call_id and client event payloads match official sdk`() {
        val officialCall = RealtimeWebSocketProtocol.parseDownlinkEvent(
            """{"event_id":"evt-1","type":"response.function_call_arguments.done","response_id":"resp-9","output_index":0,"name":"control_ac","arguments":"{\"power\":true}"}"""
        )
        assertTrue(officialCall is StepFunDownlinkEvent.FunctionCallsRequested)
        val parsed = (officialCall as StepFunDownlinkEvent.FunctionCallsRequested).items.single()
        assertEquals("control_ac", parsed.name)
        assertTrue(parsed.callId.startsWith(RealtimeWebSocketProtocol.SYNTHETIC_CALL_ID_PREFIX))

        val glmToolOutSynthetic = JSONObject(
            RealtimeWebSocketProtocol.buildToolOutputPayload(
                output = VoiceToolCallOutput(callId = parsed.callId, resultText = """{"ok":true}"""),
                provider = VoiceProvider.GLM,
                eventId = "evt-tool-1",
                clientTimestampMs = 12345L
            )
        )
        assertEquals(12345L, glmToolOutSynthetic.getLong("client_timestamp"))
        assertFalse(glmToolOutSynthetic.getJSONObject("item").has("call_id"))
        assertEquals("realtime.item", glmToolOutSynthetic.getJSONObject("item").getString("object"))
        assertEquals("""{"ok":true}""", glmToolOutSynthetic.getJSONObject("item").getString("output"))

        val glmToolOutRealId = JSONObject(
            RealtimeWebSocketProtocol.buildToolOutputPayload(
                output = VoiceToolCallOutput(callId = "call-real-1", resultText = """{"ok":true}"""),
                provider = VoiceProvider.GLM,
                eventId = "evt-tool-2",
                clientTimestampMs = 12345L
            )
        )
        assertEquals("call-real-1", glmToolOutRealId.getJSONObject("item").getString("call_id"))

        val glmResponseCreate = JSONObject(
            RealtimeWebSocketProtocol.buildResponseCreatePayload(
                instructions = "你好",
                provider = VoiceProvider.GLM,
                eventId = "evt-resp-1",
                clientTimestampMs = 12345L
            )
        )
        assertEquals(12345L, glmResponseCreate.getLong("client_timestamp"))
        assertFalse(glmResponseCreate.has("session"))
        assertEquals("你好", glmResponseCreate.getJSONObject("response").getString("instructions"))

        val baiduResponseCreate = JSONObject(
            RealtimeWebSocketProtocol.buildResponseCreatePayload(
                instructions = "你好",
                provider = VoiceProvider.BAIDU,
                eventId = "evt-resp-baidu"
            )
        )
        assertFalse(baiduResponseCreate.has("session"))
        assertFalse(baiduResponseCreate.has("client_timestamp"))
        assertEquals("你好", baiduResponseCreate.getJSONObject("response").getString("instructions"))

        val stepResponseCreate = JSONObject(
            RealtimeWebSocketProtocol.buildResponseCreatePayload(
                instructions = "你好",
                provider = VoiceProvider.STEPFUN,
                eventId = "evt-resp-2",
                clientTimestampMs = 12345L
            )
        )
        assertFalse(stepResponseCreate.has("response"))
        assertEquals("你好", stepResponseCreate.getJSONObject("session").getString("instructions"))

        val glmAudioAppend = JSONObject(
            RealtimeWebSocketProtocol.buildAudioAppendPayload(
                audio = byteArrayOf(1, 2, 3),
                provider = VoiceProvider.GLM,
                eventId = "evt-audio-1",
                clientTimestampMs = 12345L
            )
        )
        assertEquals(12345L, glmAudioAppend.getLong("client_timestamp"))

        val glmCancel = JSONObject(
            RealtimeWebSocketProtocol.buildResponseCancelPayload(
                provider = VoiceProvider.GLM,
                eventId = "evt-cancel-1",
                clientTimestampMs = 12345L
            )
        )
        assertEquals(12345L, glmCancel.getLong("client_timestamp"))

        val glmCommit = JSONObject(
            RealtimeWebSocketProtocol.buildAudioCommitPayload(
                provider = VoiceProvider.GLM,
                eventId = "evt-commit-glm",
                clientTimestampMs = 12345L
            )
        )
        assertEquals("input_audio_buffer.commit", glmCommit.getString("type"))
        assertEquals("evt-commit-glm", glmCommit.getString("event_id"))
        assertEquals(12345L, glmCommit.getLong("client_timestamp"))

        val stepCommit = JSONObject(
            RealtimeWebSocketProtocol.buildAudioCommitPayload(
                provider = VoiceProvider.STEPFUN,
                eventId = "evt-commit-step",
                clientTimestampMs = 12345L
            )
        )
        assertEquals("input_audio_buffer.commit", stepCommit.getString("type"))
        assertEquals("evt-commit-step", stepCommit.getString("event_id"))
        assertFalse(stepCommit.has("client_timestamp"))
    }

    @Test
    fun `effectiveApiKeyForProvider returns independent key per provider`() {
        val cfg = VoiceAssistantConfig(
            apiKey = "doubao-k",
            stepFunApiKey = "step-k",
            qwenApiKey = "qwen-k",
            glmApiKey = "glm-k",
            baiduApiKey = "baidu-k"
        )
        assertEquals("doubao-k", cfg.effectiveApiKeyForProvider(VoiceProvider.DOUBAO))
        assertEquals("step-k", cfg.effectiveApiKeyForProvider(VoiceProvider.STEPFUN))
        assertEquals("qwen-k", cfg.effectiveApiKeyForProvider(VoiceProvider.QWEN))
        assertEquals("glm-k", cfg.effectiveApiKeyForProvider(VoiceProvider.GLM))
        assertEquals("baidu-k", cfg.effectiveApiKeyForProvider(VoiceProvider.BAIDU))
    }

    @Test
    fun `glm session update payload stays compact while preserving all tool names and keys`() {
        val glmCfg = VoiceAssistantConfig(provider = VoiceProvider.GLM)
        val glmTools = RealtimeWebSocketProtocol.buildToolsJsonArray(VoiceProvider.GLM, allowDoorLock = false)
        val payload = RealtimeWebSocketProtocol.buildSessionUpdatePayload(glmCfg, glmTools, "evt-g-compact")
        assertTrue(
            "Expected compact GLM payload length < 7600 chars, got ${payload.length}",
            payload.length < 7600
        )
        assertTrue(
            "Expected compact GLM payload UTF-8 bytes < 9500, got ${payload.toByteArray(Charsets.UTF_8).size}",
            payload.toByteArray(Charsets.UTF_8).size < 9500
        )

        val fullTools = VoiceVehicleToolRegistry.buildToolsJsonArray(allowDoorLock = false)
        val actualTools = JSONObject(payload).getJSONObject("session").getJSONArray("tools")
        assertEquals(fullTools.length(), actualTools.length())

        for (index in 0 until fullTools.length()) {
            val expectedTool = fullTools.getJSONObject(index)
            val actualTool = actualTools.getJSONObject(index)
            assertEquals(expectedTool.getString("name"), actualTool.getString("name"))

            val expectedProps = expectedTool.getJSONObject("parameters").getJSONObject("properties")
            val actualParams = actualTool.getJSONObject("parameters")
            val actualProps = actualParams.getJSONObject("properties")
            val expectedKeys = expectedProps.keys()
            while (expectedKeys.hasNext()) {
                val key = expectedKeys.next()
                assertTrue("tool ${expectedTool.getString("name")} missing key $key", actualProps.has(key))
            }

            val required = actualParams.getJSONArray("required")
            assertTrue("tool ${actualTool.getString("name")} required must be non-empty", required.length() > 0)
            for (reqIndex in 0 until required.length()) {
                assertTrue(actualProps.has(required.getString(reqIndex)))
            }
        }
    }

    @Test
    fun `shouldRequestPostToolResponse skips redundant stepfun and glm reply after spoken action`() {
        assertFalse(
            RealtimeWebSocketProtocol.shouldRequestPostToolResponse(
                provider = VoiceProvider.STEPFUN,
                initialResponseProducedAudio = true,
                allCallsSucceeded = true,
                executedToolNames = listOf(VoiceVehicleToolRegistry.TOOL_CONTROL_AC)
            )
        )
        assertTrue(
            RealtimeWebSocketProtocol.shouldRequestPostToolResponse(
                provider = VoiceProvider.STEPFUN,
                initialResponseProducedAudio = true,
                allCallsSucceeded = true,
                executedToolNames = listOf(VoiceVehicleToolRegistry.TOOL_QUERY_STATUS)
            )
        )
        assertTrue(
            RealtimeWebSocketProtocol.shouldRequestPostToolResponse(
                provider = VoiceProvider.STEPFUN,
                initialResponseProducedAudio = true,
                allCallsSucceeded = false,
                executedToolNames = listOf(VoiceVehicleToolRegistry.TOOL_CONTROL_AC)
            )
        )
        assertTrue(
            RealtimeWebSocketProtocol.shouldRequestPostToolResponse(
                provider = VoiceProvider.STEPFUN,
                initialResponseProducedAudio = false,
                allCallsSucceeded = true,
                executedToolNames = listOf(VoiceVehicleToolRegistry.TOOL_CONTROL_AC)
            )
        )
        assertFalse(
            RealtimeWebSocketProtocol.shouldRequestPostToolResponse(
                provider = VoiceProvider.GLM,
                initialResponseProducedAudio = true,
                allCallsSucceeded = true,
                executedToolNames = listOf(VoiceVehicleToolRegistry.TOOL_CONTROL_AC)
            )
        )
        assertTrue(
            RealtimeWebSocketProtocol.shouldRequestPostToolResponse(
                provider = VoiceProvider.GLM,
                initialResponseProducedAudio = true,
                allCallsSucceeded = true,
                executedToolNames = listOf(VoiceVehicleToolRegistry.TOOL_QUERY_STATUS)
            )
        )
        assertTrue(
            RealtimeWebSocketProtocol.shouldRequestPostToolResponse(
                provider = VoiceProvider.GLM,
                initialResponseProducedAudio = true,
                allCallsSucceeded = false,
                executedToolNames = listOf(VoiceVehicleToolRegistry.TOOL_CONTROL_AC)
            )
        )
        assertTrue(
            RealtimeWebSocketProtocol.shouldRequestPostToolResponse(
                provider = VoiceProvider.GLM,
                initialResponseProducedAudio = false,
                allCallsSucceeded = true,
                executedToolNames = listOf(VoiceVehicleToolRegistry.TOOL_CONTROL_AC)
            )
        )
    }
}
