package com.hubery.byd.auto.voice

private val STEPFUN_AUDIO3_VOICES = listOf(
    VoicePreset("qingchunshaonv", "清纯少女"),
    VoicePreset("wenrounansheng", "温柔男声"),
    VoicePreset("elegantgentle-female", "气质温婉"),
    VoicePreset("livelybreezy-female", "活力轻快")
)

private val STEPFUN_AUDIO25_VOICES = listOf(
    VoicePreset("linjiajiejie", "邻家姐姐"),
    VoicePreset("qingchunshaonv", "清纯少女"),
    VoicePreset("wenrounansheng", "温柔男声"),
    VoicePreset("elegantgentle-female", "气质温婉"),
    VoicePreset("livelybreezy-female", "活力轻快"),
    VoicePreset("cixingnansheng", "磁性男声"),
    VoicePreset("wenrounvsheng", "温柔女声"),
    VoicePreset("qingjuannvsheng", "清隽女声"),
    VoicePreset("xiaoyue", "小跃"),
    VoicePreset("zixinnansheng", "自信男声"),
    VoicePreset("wenroushunv", "温柔熟女"),
    VoicePreset("jingdiannvsheng", "经典女声"),
    VoicePreset("tianmeinvsheng", "甜美女声"),
    VoicePreset("yinhejingling", "银河精灵"),
    VoicePreset("dushexiaoyu", "温和小宇"),
    VoicePreset("wenrougongzi", "温柔公子"),
    VoicePreset("naishengtuanzi", "奶声团子"),
    VoicePreset("wenxiuxiaozhe", "文秀小哲"),
    VoicePreset("chenwenxiaoyan", "沉稳小砚"),
    VoicePreset("ruanmengzaizai", "软萌仔仔"),
    VoicePreset("zhaoqixiaoduo", "朝气小多"),
    VoicePreset("boyinnansheng", "播音男声"),
    VoicePreset("jilingshaonv", "机灵少女"),
    VoicePreset("linjiameimei", "邻家妹妹"),
    VoicePreset("ruanmengnvsheng", "软萌女声"),
    VoicePreset("yuanqishaonv", "元气少女"),
    VoicePreset("lengyanyujie", "冷艳御姐"),
    VoicePreset("qinqienvsheng", "亲切女声"),
    VoicePreset("youyanvsheng", "优雅女声"),
    VoicePreset("ruyananshi", "儒雅男士"),
    VoicePreset("shenchennanyin", "深沉男音"),
    VoicePreset("yuanqinansheng", "元气男声"),
    VoicePreset("zhixingjiejie", "知性姐姐"),
    VoicePreset("shuangkuaijiejie", "爽快姐姐")
)

private val STEPFUN_ALL_VOICES = (STEPFUN_AUDIO3_VOICES + STEPFUN_AUDIO25_VOICES)
    .distinctBy { it.id }

enum class StepFunPreset(
    val id: String,
    val label: String,
    val shortLabel: String,
    val model: String,
    val url: String,
    val defaultVoiceId: String,
    val voicePresets: List<VoicePreset>,
    val hint: String
) {
    AUDIO_3_PAYG(
        id = "stepaudio_3_payg",
        label = "StepAudio 3 Realtime（按量付费）",
        shortLabel = "StepAudio 3 · 按量",
        model = "stepaudio-3-realtime",
        url = "wss://api.stepfun.com/v1/realtime",
        defaultVoiceId = "qingchunshaonv",
        voicePresets = STEPFUN_AUDIO3_VOICES,
        hint = "0.65 元/会话分钟，双方说话时间均计费；不支持 Step Plan 额度。"
    ),
    AUDIO_25_PAYG(
        id = "stepaudio_25_payg",
        label = "StepAudio 2.5 Realtime（按量付费）",
        shortLabel = "StepAudio 2.5 · 按量",
        model = "stepaudio-2.5-realtime",
        url = "wss://api.stepfun.com/v1/realtime",
        defaultVoiceId = "linjiajiejie",
        voicePresets = STEPFUN_AUDIO25_VOICES,
        hint = "按 Token 计费，使用开放平台按量付费余额。"
    ),
    AUDIO_25_STEP_PLAN(
        id = "stepaudio_25_step_plan",
        label = "StepAudio 2.5 Realtime（Step Plan）",
        shortLabel = "StepAudio 2.5 · Step Plan",
        model = "stepaudio-2.5-realtime",
        url = "wss://api.stepfun.com/step_plan/v1/realtime",
        defaultVoiceId = "linjiajiejie",
        voicePresets = STEPFUN_AUDIO25_VOICES,
        hint = "使用 Step Plan Credit，需已订阅 Step Plan。"
    ),
    CUSTOM(
        id = "custom",
        label = "自定义 StepFun 接入",
        shortLabel = "StepFun · 自定义",
        model = "",
        url = "",
        defaultVoiceId = "",
        voicePresets = STEPFUN_ALL_VOICES,
        hint = "手动填写模型、WebSocket 地址和音色 ID。"
    );

    fun matches(model: String?, url: String?): Boolean {
        return this != CUSTOM &&
            this.model == model.orEmpty().trim() &&
            normalizeUrl(this.url) == normalizeUrl(url.orEmpty())
    }

    fun applyTo(config: VoiceAssistantConfig): VoiceAssistantConfig {
        return config.copy(
            stepFunPreset = this,
            stepFunModel = model.ifBlank { config.stepFunModel },
            stepFunUrl = url.ifBlank { config.stepFunUrl },
            stepFunVoiceId = defaultVoiceId.ifBlank { config.stepFunVoiceId }
        )
    }

    companion object {
        fun fromId(raw: String?): StepFunPreset? =
            entries.firstOrNull { it.id == raw?.trim()?.lowercase() }

        fun infer(model: String?, url: String?): StepFunPreset {
            return entries.firstOrNull { it.matches(model, url) } ?: CUSTOM
        }

        private fun normalizeUrl(raw: String): String {
            return raw.trim().removeSuffix("/").substringBefore("?")
        }
    }
}
