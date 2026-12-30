package com.hubery.byd.auto.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StepFunPresetTest {

    @Test
    fun `entries contain only audio 3 presets and custom`() {
        assertEquals(
            listOf(
                StepFunPreset.AUDIO_3_PAYG,
                StepFunPreset.AUDIO_3_STEP_PLAN,
                StepFunPreset.CUSTOM
            ),
            StepFunPreset.entries
        )
    }

    @Test
    fun `audio 3 presets share model and voice but use different billing endpoints`() {
        val payg = StepFunPreset.AUDIO_3_PAYG
        val plan = StepFunPreset.AUDIO_3_STEP_PLAN

        assertEquals("stepaudio-3-realtime", payg.model)
        assertEquals("stepaudio-3-realtime", plan.model)
        assertEquals("wss://api.stepfun.com/v1/realtime", payg.url)
        assertEquals("wss://api.stepfun.com/step_plan/v1/realtime", plan.url)
        assertEquals("qingchunshaonv", payg.defaultVoiceId)
        assertEquals("qingchunshaonv", plan.defaultVoiceId)
        assertTrue(payg.voicePresets.any { it.id == "qingchunshaonv" })
        assertTrue(payg.voicePresets.any { it.id == "linjiajiejie" })
    }

    @Test
    fun `infer distinguishes audio three payg step plan and custom`() {
        assertEquals(
            StepFunPreset.AUDIO_3_PAYG,
            StepFunPreset.infer("stepaudio-3-realtime", "wss://api.stepfun.com/v1/realtime")
        )
        assertEquals(
            StepFunPreset.AUDIO_3_STEP_PLAN,
            StepFunPreset.infer("stepaudio-3-realtime", "wss://api.stepfun.com/step_plan/v1/realtime")
        )
        assertEquals(
            StepFunPreset.CUSTOM,
            StepFunPreset.infer("custom-model", "wss://example.com/realtime")
        )
    }

    @Test
    fun `applyTo updates model endpoint and default voice`() {
        val config = VoiceAssistantConfig(
            stepFunPreset = StepFunPreset.AUDIO_3_PAYG,
            stepFunModel = "old-model",
            stepFunUrl = "wss://old.example.com/realtime",
            stepFunVoiceId = "old-voice"
        )

        val updated = StepFunPreset.AUDIO_3_STEP_PLAN.applyTo(config)

        assertEquals(StepFunPreset.AUDIO_3_STEP_PLAN, updated.stepFunPreset)
        assertEquals("stepaudio-3-realtime", updated.stepFunModel)
        assertEquals("wss://api.stepfun.com/step_plan/v1/realtime", updated.stepFunUrl)
        assertEquals("qingchunshaonv", updated.stepFunVoiceId)
    }

    @Test
    fun `custom preset preserves manually entered connection fields`() {
        val config = VoiceAssistantConfig(
            stepFunModel = "custom-model",
            stepFunUrl = "wss://custom.example.com/realtime",
            stepFunVoiceId = "custom-voice"
        )

        val updated = StepFunPreset.CUSTOM.applyTo(config)

        assertEquals(StepFunPreset.CUSTOM, updated.stepFunPreset)
        assertEquals("custom-model", updated.stepFunModel)
        assertEquals("wss://custom.example.com/realtime", updated.stepFunUrl)
        assertEquals("custom-voice", updated.stepFunVoiceId)
    }
}
