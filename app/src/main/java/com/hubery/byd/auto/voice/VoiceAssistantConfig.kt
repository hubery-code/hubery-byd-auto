package com.hubery.byd.auto.voice

import com.hubery.byd.auto.BuildConfig

data class VoicePreset(
    val id: String,
    val label: String
)

enum class VoiceProvider(val id: String, val label: String) {
    DOUBAO("doubao", "豆包实时语音"),
    STEPFUN("stepfun", "StepFun 实时语音"),
    QWEN("qwen", "阿里云 Qwen-Audio 3.1（AOQ SDK）"),
    GLM("glm", "智谱 GLM-Realtime"),
    BAIDU("baidu", "百度端到端 Flex 实时语音");

    val isWebSocketRealtime: Boolean
        get() = this == STEPFUN || this == GLM || this == BAIDU

    val isVisibleInUi: Boolean
        get() = this != BAIDU

    companion object {
        val visibleEntries: List<VoiceProvider>
            get() = entries.filter { it.isVisibleInUi }

        fun fromId(raw: String?): VoiceProvider =
            entries.firstOrNull { it.id == raw?.trim()?.lowercase() } ?: DOUBAO
    }
}

enum class VoiceWaveStyle(val id: String, val label: String) {
    AURORA_RIBBON("aurora_ribbon", "极光丝带流光（方案 A）"),
    SPECTRUM_BARS("spectrum_bars", "能量频谱光柱（方案 B）"),
    NEON_HORIZON("neon_horizon", "极简边缘极光（方案 C）");

    companion object {
        fun fromId(raw: String?): VoiceWaveStyle =
            entries.firstOrNull { it.id == raw?.trim()?.lowercase() } ?: AURORA_RIBBON
    }
}

data class VoiceAssistantConfig(
    val apiKey: String = "",
    val provider: VoiceProvider = VoiceProvider.DOUBAO,
    val stepFunApiKey: String = "",
    val stepFunPreset: StepFunPreset = StepFunPreset.AUDIO_3_PAYG,
    val stepFunUrl: String = DEFAULT_STEPFUN_URL,
    val stepFunModel: String = DEFAULT_STEPFUN_MODEL,
    val stepFunVoiceId: String = DEFAULT_STEPFUN_VOICE_ID,
    val qwenApiKey: String = "",
    val qwenPreset: QwenPreset = QwenPreset.AUDIO_31_FLASH,
    val qwenUrl: String = DEFAULT_QWEN_URL,
    val qwenModel: String = DEFAULT_QWEN_MODEL,
    val qwenVoiceId: String = DEFAULT_QWEN_VOICE_ID,
    val glmApiKey: String = "",
    val glmPreset: GlmPreset = GlmPreset.REALTIME_FLASH,
    val glmUrl: String = DEFAULT_GLM_URL,
    val glmModel: String = DEFAULT_GLM_MODEL,
    val glmVoiceId: String = DEFAULT_GLM_VOICE_ID,
    val baiduApiKey: String = "",
    val baiduPreset: BaiduPreset = BaiduPreset.FLEX_V1,
    val baiduUrl: String = DEFAULT_BAIDU_URL,
    val baiduModel: String = DEFAULT_BAIDU_MODEL,
    val baiduVoiceId: String = DEFAULT_BAIDU_VOICE_ID,
    val dialogAddress: String = DEFAULT_DIALOG_ADDRESS,
    val dialogUri: String = DEFAULT_DIALOG_URI,
    val frontierUrl: String = DEFAULT_FRONTIER_URL,
    val useQuicTransport: Boolean = false,
    val showFloatingBall: Boolean = true,
    val waveStyle: VoiceWaveStyle = VoiceWaveStyle.AURORA_RIBBON,
    val modelVersion: String = DEFAULT_MODEL_VERSION,
    val voiceId: String = DEFAULT_VOICE_ID,
    val enableVehicleTools: Boolean = true,
    val allowDoorLockTool: Boolean = false,
    val enableGreeting: Boolean = false,
    val greetingText: String = DEFAULT_GREETING_TEXT,
    val idleTimeoutSeconds: Int = DEFAULT_IDLE_TIMEOUT_SECONDS,
    val customInstructions: String = ""
) {
    /**
     * Effective API key prefers user-configured value in SharedPreferences,
     * falling back to optional build-time local.properties key.
     */
    fun effectiveApiKey(fallbackKey: String = BuildConfig.DOUBAO_DEFAULT_API_KEY): String {
        val trimmed = apiKey.trim()
        return if (trimmed.isNotEmpty()) trimmed else fallbackKey.trim()
    }

    fun effectiveStepFunApiKey(fallbackKey: String = BuildConfig.STEPFUN_DEFAULT_API_KEY): String {
        val trimmed = stepFunApiKey.trim()
        return if (trimmed.isNotEmpty()) trimmed else fallbackKey.trim()
    }

    fun effectiveQwenApiKey(fallbackKey: String = BuildConfig.QWEN_DEFAULT_API_KEY): String {
        val trimmed = qwenApiKey.trim()
        return if (trimmed.isNotEmpty()) trimmed else fallbackKey.trim()
    }

    fun effectiveGlmApiKey(fallbackKey: String = BuildConfig.GLM_DEFAULT_API_KEY): String {
        val trimmed = glmApiKey.trim()
        return if (trimmed.isNotEmpty()) trimmed else fallbackKey.trim()
    }

    fun effectiveBaiduApiKey(fallbackKey: String = BuildConfig.BAIDU_DEFAULT_API_KEY): String {
        val trimmed = baiduApiKey.trim()
        return if (trimmed.isNotEmpty()) trimmed else fallbackKey.trim()
    }

    fun effectiveApiKeyForProvider(provider: VoiceProvider = this.provider): String {
        return when (provider) {
            VoiceProvider.DOUBAO -> effectiveApiKey()
            VoiceProvider.STEPFUN -> effectiveStepFunApiKey()
            VoiceProvider.QWEN -> effectiveQwenApiKey()
            VoiceProvider.GLM -> effectiveGlmApiKey()
            VoiceProvider.BAIDU -> effectiveBaiduApiKey()
        }
    }

    fun clampedIdleTimeoutSeconds(): Int = idleTimeoutSeconds.coerceIn(MIN_IDLE_TIMEOUT_SECONDS, MAX_IDLE_TIMEOUT_SECONDS)

    companion object {
        const val DEFAULT_DIALOG_ADDRESS = "wss://openspeech.bytedance.com"
        const val DEFAULT_DIALOG_URI = "/api/v3/duplex/realtime/dialogue"
        const val DEFAULT_FRONTIER_ADDRESS = "wss://frontier.voice.cn-beijing.volces.com"
        const val DEFAULT_FRONTIER_URL =
            "wss://frontier.voice.cn-beijing.volces.com/api/v3/duplex/realtime/dialogue"
        const val DEFAULT_MODEL_VERSION = "1.2.6.1"
        const val DEFAULT_VOICE_ID = "zh_female_vv_jupiter_bigtts"
        const val DEFAULT_STEPFUN_URL = "wss://api.stepfun.com/v1/realtime"
        const val DEFAULT_STEPFUN_MODEL = "stepaudio-3-realtime"
        const val DEFAULT_STEPFUN_VOICE_ID = "qingchunshaonv"
        const val DEFAULT_QWEN_URL = "https://token-plan.cn-beijing.maas.aliyuncs.com"
        const val DEFAULT_QWEN_MODEL = "qwen-audio-3.1-realtime-flash"
        const val DEFAULT_QWEN_VOICE_ID = "longanqian_v3.1"
        const val DEFAULT_GLM_URL = "wss://open.bigmodel.cn/api/paas/v4/realtime"
        const val DEFAULT_GLM_MODEL = "glm-realtime-flash"
        const val DEFAULT_GLM_VOICE_ID = "tongtong"
        const val DEFAULT_BAIDU_URL = "wss://aip.baidubce.com/ws/2.0/speech/v1/realtime"
        const val DEFAULT_BAIDU_MODEL = "qianfan-realtime-flex-v1"
        const val DEFAULT_BAIDU_VOICE_ID = "default"
        const val DEFAULT_GREETING_TEXT = "你好，我在呢"
        const val DEFAULT_IDLE_TIMEOUT_SECONDS = 60
        const val MIN_IDLE_TIMEOUT_SECONDS = 20
        const val MAX_IDLE_TIMEOUT_SECONDS = 300

        val VOICE_PRESETS = listOf(
            VoicePreset("zh_female_vv_jupiter_bigtts", "Vivi 2.0（女声）"),
            VoicePreset("zh_female_xiaohe_jupiter_bigtts", "小何 2.0（女声）"),
            VoicePreset("zh_male_yunzhou_jupiter_bigtts", "云舟 2.0（男声）"),
            VoicePreset("zh_male_xiaotian_jupiter_bigtts", "小天 2.0（男声）")
        )

        val STEPFUN_VOICE_PRESETS = StepFunPreset.AUDIO_3_PAYG.voicePresets
    }
}
