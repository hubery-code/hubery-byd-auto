package com.hubery.byd.auto.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StepFunPresetTest {

    @Test
    fun `audio 3 preset uses formal realtime model and payg endpoint`() {
        val preset = StepFunPreset.AUDIO_3_PAYG

        assertEquals("stepaudio-3-realtime", preset.model)
        assertEquals("wss://api.stepfun.com/v1/realtime", preset.url)
        assertEquals("qingchunshaonv", preset.defaultVoiceId)
        assertTrue(preset.voicePresets.any { it.id == "qingchunshaonv" })
    }

    @Test
    fun `audio two point five presets share model but use different billing endpoints`() {
        val payg = StepFunPreset.AUDIO_25_PAYG
        val plan = StepFunPreset.AUDIO_25_STEP_PLAN

        assertEquals("stepaudio-2.5-realtime", payg.model)
        assertEquals("stepaudio-2.5-realtime", plan.model)
        assertEquals("wss://api.stepfun.com/v1/realtime", payg.url)
        assertEquals("wss://api.stepfun.com/step_plan/v1/realtime", plan.url)
        assertEquals("linjiajiejie", payg.defaultVoiceId)
        assertEquals("linjiajiejie", plan.defaultVoiceId)
        assertTrue(payg.voicePresets.any { it.id == "linjiajiejie" })
    }

    @Test
    fun `infer distinguishes audio three audio two point five payg and step plan`() {
        assertEquals(
            StepFunPreset.AUDIO_3_PAYG,
            StepFunPreset.infer("stepaudio-3-realtime", "wss://api.stepfun.com/v1/realtime")
        )
        assertEquals(
            StepFunPreset.AUDIO_25_PAYG,
            StepFunPreset.infer("stepaudio-2.5-realtime", "wss://api.stepfun.com/v1/realtime")
        )
        assertEquals(
            StepFunPreset.AUDIO_25_STEP_PLAN,
            StepFunPreset.infer("stepaudio-2.5-realtime", "wss://api.stepfun.com/step_plan/v1/realtime")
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

        val updated = StepFunPreset.AUDIO_25_STEP_PLAN.applyTo(config)

        assertEquals(StepFunPreset.AUDIO_25_STEP_PLAN, updated.stepFunPreset)
        assertEquals("stepaudio-2.5-realtime", updated.stepFunModel)
        assertEquals("wss://api.stepfun.com/step_plan/v1/realtime", updated.stepFunUrl)
        assertEquals("linjiajiejie", updated.stepFunVoiceId)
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
