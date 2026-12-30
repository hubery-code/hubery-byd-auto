package com.hubery.byd.auto.voice

import com.hubery.byd.auto.BuildConfig

data class VoicePreset(
    val id: String,
    val label: String
)

enum class VoiceWaveStyle(val id: String, val label: String) {
    AURORA_RIBBON("aurora_ribbon", "极光丝带流光（方案 A）"),
    SPECTRUM_BARS("spectrum_bars", "能量频谱光柱（方案 B）"),
    NEON_HORIZON("neon_horizon", "极简边缘极光（方案 C）");

    companion object {
        fun fromId(raw: String?): VoiceWaveStyle =
            entries.firstOrNull { it.id == raw?.trim()?.lowercase() } ?: AURORA_RIBBON
    }
}

/** 字幕在九宫格里的行 / 列，设置页预览和落点计算共用 */
enum class VoiceSubtitleRow(val gravity: Int) {
    TOP(android.view.Gravity.TOP),
    MIDDLE(android.view.Gravity.CENTER_VERTICAL),
    BOTTOM(android.view.Gravity.BOTTOM)
}

enum class VoiceSubtitleColumn(val gravity: Int) {
    START(android.view.Gravity.START),
    CENTER(android.view.Gravity.CENTER_HORIZONTAL),
    END(android.view.Gravity.END)
}

/**
 * 对话字幕的固定显示位置（九宫格）。只在悬浮球未显示时生效；
 * 悬浮球显示时字幕改为跟随球下方，见 [VoiceSubtitlePlacement]。
 */
enum class VoiceSubtitleAnchor(
    val id: String,
    val label: String,
    val row: VoiceSubtitleRow,
    val column: VoiceSubtitleColumn
) {
    TOP_LEFT("top_left", "左上", VoiceSubtitleRow.TOP, VoiceSubtitleColumn.START),
    TOP_CENTER("top_center", "中上", VoiceSubtitleRow.TOP, VoiceSubtitleColumn.CENTER),
    TOP_RIGHT("top_right", "右上", VoiceSubtitleRow.TOP, VoiceSubtitleColumn.END),
    MIDDLE_LEFT("middle_left", "左中", VoiceSubtitleRow.MIDDLE, VoiceSubtitleColumn.START),
    CENTER("center", "正中", VoiceSubtitleRow.MIDDLE, VoiceSubtitleColumn.CENTER),
    MIDDLE_RIGHT("middle_right", "右中", VoiceSubtitleRow.MIDDLE, VoiceSubtitleColumn.END),
    BOTTOM_LEFT("bottom_left", "左下", VoiceSubtitleRow.BOTTOM, VoiceSubtitleColumn.START),
    BOTTOM_CENTER("bottom_center", "底部居中", VoiceSubtitleRow.BOTTOM, VoiceSubtitleColumn.CENTER),
    BOTTOM_RIGHT("bottom_right", "右下", VoiceSubtitleRow.BOTTOM, VoiceSubtitleColumn.END);

    companion object {
        fun fromId(raw: String?): VoiceSubtitleAnchor =
            entries.firstOrNull { it.id == raw?.trim()?.lowercase() } ?: BOTTOM_CENTER
    }
}

data class VoiceAssistantConfig(
    val apiKey: String = "",
    val dialogAddress: String = DEFAULT_DIALOG_ADDRESS,
    val dialogUri: String = DEFAULT_DIALOG_URI,
    val frontierUrl: String = DEFAULT_FRONTIER_URL,
    val useQuicTransport: Boolean = false,
    val showFloatingBall: Boolean = true,
    val waveStyle: VoiceWaveStyle = VoiceWaveStyle.AURORA_RIBBON,
    val subtitlePosition: VoiceSubtitleAnchor = VoiceSubtitleAnchor.BOTTOM_CENTER,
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

    fun clampedIdleTimeoutSeconds(): Int = idleTimeoutSeconds.coerceIn(MIN_IDLE_TIMEOUT_SECONDS, MAX_IDLE_TIMEOUT_SECONDS)

    companion object {
        const val DEFAULT_DIALOG_ADDRESS = "wss://openspeech.bytedance.com"
        const val DEFAULT_DIALOG_URI = "/api/v3/duplex/realtime/dialogue"
        const val DEFAULT_FRONTIER_ADDRESS = "wss://frontier.voice.cn-beijing.volces.com"
        const val DEFAULT_FRONTIER_URL =
            "wss://frontier.voice.cn-beijing.volces.com/api/v3/duplex/realtime/dialogue"
        const val DEFAULT_MODEL_VERSION = "1.2.6.1"
        const val DEFAULT_VOICE_ID = "zh_female_vv_jupiter_bigtts"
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
    }
}
