package com.hubery.byd.auto.voice

interface RealtimePresetOption {
    val id: String
    val label: String
    val shortLabel: String
    val model: String
    val url: String
    val defaultVoiceId: String
    val voicePresets: List<VoicePreset>
    val hint: String
    val isCustom: Boolean
}

private fun normalizeRealtimePresetUrl(raw: String): String {
    return raw.trim().removeSuffix("/").substringBefore("?")
}

private fun extractRealtimePresetHost(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    val withoutScheme = trimmed.substringAfter("://", trimmed)
    val hostPort = withoutScheme.substringBefore("/").substringBefore("?").substringBefore("#")
    return hostPort.substringBefore(":").trim().lowercase()
}

private val QWEN_AUDIO_31_VOICES = listOf(
    VoicePreset("longanqian_v3.1", "龙安千 3.1（官方默认女声）"),
    VoicePreset("longanlingxin_v3.1", "龙安灵心 3.1"),
    VoicePreset("longanlingxi_v3.1", "龙安灵犀 3.1"),
    VoicePreset("longanxiaoxin_v3.1", "龙安小新 3.1"),
    VoicePreset("longanlufeng_v3.1", "龙安陆风 3.1")
)

enum class QwenPreset(
    override val id: String,
    override val label: String,
    override val shortLabel: String,
    override val model: String,
    override val url: String,
    override val defaultVoiceId: String,
    override val voicePresets: List<VoicePreset>,
    override val hint: String
) : RealtimePresetOption {
    AUDIO_31_FLASH(
        id = "qwen_audio_31_flash",
        label = "Qwen-Audio 3.1 Flash（AOQ SDK · 推荐）",
        shortLabel = "Qwen 3.1 Flash · AOQ",
        model = "qwen-audio-3.1-realtime-flash",
        url = "https://token-plan.cn-beijing.maas.aliyuncs.com",
        defaultVoiceId = "longanqian_v3.1",
        voicePresets = QWEN_AUDIO_31_VOICES,
        hint = "阿里云官方 AOQ SDK（QUIC + Opus + 内置 3A + smart_turn_v2）。地址填百炼业务空间域名（如 https://<WorkspaceId>.cn-beijing.maas.aliyuncs.com，或直接填 WorkspaceId；Token Plan 保持 token-plan 即可）。"
    ),
    AUDIO_31_PLUS(
        id = "qwen_audio_31_plus",
        label = "Qwen-Audio 3.1 Plus（AOQ SDK）",
        shortLabel = "Qwen 3.1 Plus · AOQ",
        model = "qwen-audio-3.1-realtime-plus",
        url = "https://token-plan.cn-beijing.maas.aliyuncs.com",
        defaultVoiceId = "longanqian_v3.1",
        voicePresets = QWEN_AUDIO_31_VOICES,
        hint = "3.1 Plus 高阶版，走官方 AOQ SDK（QUIC + Opus + smart_turn_v2）。"
    ),
    CUSTOM(
        id = "custom",
        label = "自定义阿里云 AOQ 接入",
        shortLabel = "Qwen · 自定义",
        model = "",
        url = "",
        defaultVoiceId = "",
        voicePresets = QWEN_AUDIO_31_VOICES,
        hint = "手动填写模型、业务空间域名（或仅填 WorkspaceId）和音色 ID。"
    );

    override val isCustom: Boolean
        get() = this == CUSTOM

    fun matches(model: String?, url: String?): Boolean {
        return !isCustom &&
            this.model == model.orEmpty().trim() &&
            extractRealtimePresetHost(this.url) == extractRealtimePresetHost(url.orEmpty())
    }

    companion object {
        fun fromId(raw: String?): QwenPreset? =
            entries.firstOrNull { it.id == raw?.trim()?.lowercase() }

        fun infer(model: String?, url: String?): QwenPreset =
            entries.firstOrNull { it.matches(model, url) } ?: CUSTOM
    }
}

private val GLM_REALTIME_VOICES = listOf(
    VoicePreset("tongtong", "彤彤（默认女声）"),
    VoicePreset("xiaochen", "小晨（通用男声）"),
    VoicePreset("female-tianmei", "甜美女性"),
    VoicePreset("female-shaonv", "少女"),
    VoicePreset("male-qn-daxuesheng", "青年大学生"),
    VoicePreset("male-qn-jingying", "精英青年"),
    VoicePreset("lovely_girl", "萌萌女童")
)

enum class GlmPreset(
    override val id: String,
    override val label: String,
    override val shortLabel: String,
    override val model: String,
    override val url: String,
    override val defaultVoiceId: String,
    override val voicePresets: List<VoicePreset>,
    override val hint: String
) : RealtimePresetOption {
    REALTIME_FLASH(
        id = "glm_realtime_flash",
        label = "GLM-Realtime-Flash（0.18 元/分钟）",
        shortLabel = "GLM-Realtime · Flash",
        model = "glm-realtime-flash",
        url = "wss://open.bigmodel.cn/api/paas/v4/realtime",
        defaultVoiceId = "tongtong",
        voicePresets = GLM_REALTIME_VOICES,
        hint = "0.18 元/分钟，按时长计费不滚雪球；16k 采集 / 24k 播报，支持实时打断与工具调用。"
    ),
    REALTIME_AIR(
        id = "glm_realtime_air",
        label = "GLM-Realtime-Air（0.30 元/分钟）",
        shortLabel = "GLM-Realtime · Air",
        model = "glm-realtime-air",
        url = "wss://open.bigmodel.cn/api/paas/v4/realtime",
        defaultVoiceId = "tongtong",
        voicePresets = GLM_REALTIME_VOICES,
        hint = "0.30 元/分钟，综合理解更强；16k 采集 / 24k 播报。"
    ),
    CUSTOM(
        id = "custom",
        label = "自定义智谱接入",
        shortLabel = "GLM · 自定义",
        model = "",
        url = "",
        defaultVoiceId = "",
        voicePresets = GLM_REALTIME_VOICES,
        hint = "手动填写模型、WebSocket 地址和音色 ID。"
    );

    override val isCustom: Boolean
        get() = this == CUSTOM

    fun matches(model: String?, url: String?): Boolean {
        return !isCustom &&
            this.model == model.orEmpty().trim() &&
            normalizeRealtimePresetUrl(this.url) == normalizeRealtimePresetUrl(url.orEmpty())
    }

    companion object {
        fun fromId(raw: String?): GlmPreset? =
            entries.firstOrNull { it.id == raw?.trim()?.lowercase() }

        fun infer(model: String?, url: String?): GlmPreset =
            entries.firstOrNull { it.matches(model, url) } ?: CUSTOM
    }
}

private val BAIDU_REALTIME_VOICES = listOf(
    VoicePreset("default", "模型默认音色"),
    VoicePreset("BV700_streaming", "灿灿女声（BV700）")
)

enum class BaiduPreset(
    override val id: String,
    override val label: String,
    override val shortLabel: String,
    override val model: String,
    override val url: String,
    override val defaultVoiceId: String,
    override val voicePresets: List<VoicePreset>,
    override val hint: String
) : RealtimePresetOption {
    FLEX_V1(
        id = "baidu_flex_v1",
        label = "百度 Flex 任务版（qianfan-realtime-flex-v1）",
        shortLabel = "百度 Flex · v1",
        model = "qianfan-realtime-flex-v1",
        url = "wss://aip.baidubce.com/ws/2.0/speech/v1/realtime",
        defaultVoiceId = "default",
        voicePresets = BAIDU_REALTIME_VOICES,
        hint = "百度端到端 Flex 任务版（原生支持 Function Calling），16k 采集 / 16k 播报；支持填千帆 API Key（bce-v3/...）或 access_token（24.xxx）。"
    ),
    PRO_FAR(
        id = "baidu_pro_far",
        label = "百度 Pro 远场版（audio-realtime-far）",
        shortLabel = "百度 Pro · 远场",
        model = "audio-realtime-far",
        url = "wss://aip.baidubce.com/ws/2.0/speech/v1/realtime",
        defaultVoiceId = "default",
        voicePresets = BAIDU_REALTIME_VOICES,
        hint = "Pro 远场版（车载拾音优化），16k 采集 / 16k 播报。"
    ),
    PRO_NEAR(
        id = "baidu_pro_near",
        label = "百度 Pro 近场版（audio-realtime-near）",
        shortLabel = "百度 Pro · 近场",
        model = "audio-realtime-near",
        url = "wss://aip.baidubce.com/ws/2.0/speech/v1/realtime",
        defaultVoiceId = "default",
        voicePresets = BAIDU_REALTIME_VOICES,
        hint = "Pro 近场版，16k 采集 / 16k 播报。"
    ),
    LITE_FAR(
        id = "baidu_lite_far",
        label = "百度 Lite 远场版（audio-mini-realtime-far）",
        shortLabel = "百度 Lite · 远场",
        model = "audio-mini-realtime-far",
        url = "wss://aip.baidubce.com/ws/2.0/speech/v1/realtime",
        defaultVoiceId = "default",
        voicePresets = BAIDU_REALTIME_VOICES,
        hint = "Lite 远场高性能版，16k 采集 / 16k 播报。"
    ),
    LITE_NEAR(
        id = "baidu_lite_near",
        label = "百度 Lite 近场版（audio-mini-realtime-near）",
        shortLabel = "百度 Lite · 近场",
        model = "audio-mini-realtime-near",
        url = "wss://aip.baidubce.com/ws/2.0/speech/v1/realtime",
        defaultVoiceId = "default",
        voicePresets = BAIDU_REALTIME_VOICES,
        hint = "Lite 近场高性能版，16k 采集 / 16k 播报。"
    ),
    CUSTOM(
        id = "custom",
        label = "自定义百度接入",
        shortLabel = "百度 · 自定义",
        model = "",
        url = "",
        defaultVoiceId = "",
        voicePresets = BAIDU_REALTIME_VOICES,
        hint = "手动填写模型、WebSocket 地址和音色 ID。"
    );

    override val isCustom: Boolean
        get() = this == CUSTOM

    fun matches(model: String?, url: String?): Boolean {
        return !isCustom &&
            this.model == model.orEmpty().trim() &&
            normalizeRealtimePresetUrl(this.url) == normalizeRealtimePresetUrl(url.orEmpty())
    }

    companion object {
        fun fromId(raw: String?): BaiduPreset? =
            entries.firstOrNull { it.id == raw?.trim()?.lowercase() }

        fun infer(model: String?, url: String?): BaiduPreset =
            entries.firstOrNull { it.matches(model, url) } ?: CUSTOM
    }
}
