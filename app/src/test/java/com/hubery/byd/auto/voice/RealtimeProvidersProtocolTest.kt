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
            QwenPreset.OMNI_38_FLASH,
            QwenPreset.infer("qwen3.8-omni-flash-realtime", "wss://dashscope.aliyuncs.com/api-ws/v1/realtime")
        )
        assertEquals(
            QwenPreset.OMNI_3_FLASH,
            QwenPreset.infer("qwen3-omni-flash-realtime", "wss://dashscope.aliyuncs.com/api-ws/v1/realtime/")
        )
        assertEquals(
            QwenPreset.CUSTOM,
            QwenPreset.infer("qwen3.8-omni-flash-realtime", "wss://ws-123.cn-beijing.maas.aliyuncs.com/api-ws/v1/realtime")
        )
        assertEquals(QwenPreset.OMNI_TURBO, QwenPreset.fromId("qwen_omni_turbo"))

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
            BaiduPreset.PRO_FAR,
            BaiduPreset.infer("audio-realtime-far", "wss://aip.baidubce.com/ws/2.0/speech/v1/realtime")
        )
        assertEquals(
            BaiduPreset.LITE_FAR,
            BaiduPreset.infer("audio-mini-realtime-far", "wss://aip.baidubce.com/ws/2.0/speech/v1/realtime")
        )
        assertEquals(BaiduPreset.LITE_NEAR, BaiduPreset.fromId("baidu_lite_near"))
    }

    @Test
    fun `audioConfigFor returns expected sample rates per provider`() {
        val stepFun = RealtimeWebSocketProtocol.audioConfigFor(VoiceProvider.STEPFUN)
        assertEquals(24000, stepFun.captureSampleRate)
        assertEquals(24000, stepFun.playbackSampleRate)

        val qwen = RealtimeWebSocketProtocol.audioConfigFor(VoiceProvider.QWEN)
        assertEquals(16000, qwen.captureSampleRate)
        assertEquals(24000, qwen.playbackSampleRate)

        val glm = RealtimeWebSocketProtocol.audioConfigFor(VoiceProvider.GLM)
        assertEquals(16000, glm.captureSampleRate)
        assertEquals(24000, glm.playbackSampleRate)

        val baidu = RealtimeWebSocketProtocol.audioConfigFor(VoiceProvider.BAIDU)
        assertEquals(16000, baidu.captureSampleRate)
        assertEquals(16000, baidu.playbackSampleRate)
    }

    @Test
    fun `buildConnectionSpec handles bearer headers model deduplication and baidu access token`() {
        val qwenSpec = RealtimeWebSocketProtocol.buildConnectionSpec(
            VoiceAssistantConfig(provider = VoiceProvider.QWEN),
            "sk-qwen-test"
        )
        assertEquals(
            "https://dashscope.aliyuncs.com/api-ws/v1/realtime?model=qwen3.8-omni-flash-realtime",
            qwenSpec.url
        )
        assertEquals("Bearer sk-qwen-test", qwenSpec.authHeader)

        val qwenCustomWithModel = RealtimeWebSocketProtocol.buildConnectionSpec(
            VoiceAssistantConfig(
                provider = VoiceProvider.QWEN,
                qwenUrl = "wss://ws-abc.cn-beijing.maas.aliyuncs.com/api-ws/v1/realtime?model=custom-qwen",
                qwenModel = "ignored-model"
            ),
            "sk-qwen-ws"
        )
        assertEquals(
            "https://ws-abc.cn-beijing.maas.aliyuncs.com/api-ws/v1/realtime?model=custom-qwen",
            qwenCustomWithModel.url
        )
        assertEquals("Bearer sk-qwen-ws", qwenCustomWithModel.authHeader)

        val glmSpec = RealtimeWebSocketProtocol.buildConnectionSpec(
            VoiceAssistantConfig(provider = VoiceProvider.GLM),
            "glm-id.secret"
        )
        assertEquals(
            "https://open.bigmodel.cn/api/paas/v4/realtime?model=glm-realtime-flash",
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
    fun `buildSessionUpdatePayload matches qwen glm and baidu formats`() {
        val qwenCfg = VoiceAssistantConfig(provider = VoiceProvider.QWEN, qwenVoiceId = "Serena")
        val qwenTools = RealtimeWebSocketProtocol.buildToolsJsonArray(VoiceProvider.QWEN, allowDoorLock = false)
        val qwenSession = JSONObject(
            RealtimeWebSocketProtocol.buildSessionUpdatePayload(qwenCfg, qwenTools, "evt-q")
        ).getJSONObject("session")
        assertEquals("pcm", qwenSession.getString("input_audio_format"))
        assertEquals("pcm", qwenSession.getString("output_audio_format"))
        assertEquals("Serena", qwenSession.getString("voice"))
        assertTrue(qwenSession.getJSONArray("tools").getJSONObject(0).has("function"))

        val glmCfg = VoiceAssistantConfig(provider = VoiceProvider.GLM, glmVoiceId = "xiaochen")
        val glmTools = RealtimeWebSocketProtocol.buildToolsJsonArray(VoiceProvider.GLM, allowDoorLock = false)
        val glmSession = JSONObject(
            RealtimeWebSocketProtocol.buildSessionUpdatePayload(glmCfg, glmTools, "evt-g")
        ).getJSONObject("session")
        assertEquals("glm-realtime-flash", glmSession.getString("model"))
        assertEquals("pcm16", glmSession.getString("input_audio_format"))
        assertEquals("pcm", glmSession.getString("output_audio_format"))
        assertEquals("xiaochen", glmSession.getString("voice"))
        assertEquals("audio", glmSession.getJSONObject("beta_fields").getString("chat_mode"))
        assertEquals("e2e", glmSession.getJSONObject("beta_fields").getString("tts_source"))
        assertFalse(glmSession.getJSONArray("tools").getJSONObject(0).has("function"))
        assertEquals("control_window", glmSession.getJSONArray("tools").getJSONObject(0).getString("name"))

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
}
