package com.hubery.byd.auto.voice

import android.content.Context
import com.hubery.byd.auto.util.FileLogger

object VoiceAssistantConfigStore {
    private const val TAG = "VoiceConfigStore"
    private const val PREFS_NAME = "voice_assistant_prefs"
    private const val KEY_SCHEMA_VERSION = "config_schema_version"
    private const val CURRENT_SCHEMA_VERSION = 7

    private const val KEY_API_KEY = "api_key"
    private const val KEY_PROVIDER = "provider"
    private const val KEY_STEPFUN_API_KEY = "stepfun_api_key"
    private const val KEY_STEPFUN_PRESET = "stepfun_preset"
    private const val KEY_STEPFUN_URL = "stepfun_url"
    private const val KEY_STEPFUN_MODEL = "stepfun_model"
    private const val KEY_STEPFUN_VOICE_ID = "stepfun_voice_id"
    private const val KEY_QWEN_API_KEY = "qwen_api_key"
    private const val KEY_QWEN_PRESET = "qwen_preset"
    private const val KEY_QWEN_URL = "qwen_url"
    private const val KEY_QWEN_MODEL = "qwen_model"
    private const val KEY_QWEN_VOICE_ID = "qwen_voice_id"
    private const val KEY_GLM_API_KEY = "glm_api_key"
    private const val KEY_GLM_PRESET = "glm_preset"
    private const val KEY_GLM_URL = "glm_url"
    private const val KEY_GLM_MODEL = "glm_model"
    private const val KEY_GLM_VOICE_ID = "glm_voice_id"
    private const val KEY_BAIDU_API_KEY = "baidu_api_key"
    private const val KEY_BAIDU_PRESET = "baidu_preset"
    private const val KEY_BAIDU_URL = "baidu_url"
    private const val KEY_BAIDU_MODEL = "baidu_model"
    private const val KEY_BAIDU_VOICE_ID = "baidu_voice_id"
    private const val KEY_DIALOG_ADDRESS = "dialog_address"
    private const val KEY_DIALOG_URI = "dialog_uri"
    private const val KEY_FRONTIER_URL = "frontier_url"
    private const val KEY_USE_QUIC = "use_quic_transport"
    private const val KEY_SHOW_FLOATING_BALL = "show_floating_ball"
    private const val KEY_WAVE_STYLE = "voice_wave_style"
    private const val KEY_BALL_POS_VERSION = "ball_pos_version"
    private const val CURRENT_BALL_POS_VERSION = 2
    private const val KEY_BALL_POS_Y = "ball_pos_y"
    private const val KEY_BALL_EDGE_RIGHT = "ball_edge_right"
    private const val KEY_MODEL_VERSION = "model_version"
    private const val KEY_VOICE_ID = "voice_id"
    private const val KEY_ENABLE_VEHICLE_TOOLS = "enable_vehicle_tools"
    private const val KEY_ALLOW_DOOR_LOCK_TOOL = "allow_door_lock_tool"
    private const val KEY_ENABLE_GREETING = "enable_greeting"
    private const val KEY_GREETING_TEXT = "greeting_text"
    private const val KEY_IDLE_TIMEOUT_SECONDS = "idle_timeout_seconds"
    private const val KEY_CUSTOM_INSTRUCTIONS = "custom_instructions"

    fun load(context: Context): VoiceAssistantConfig {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val defaults = VoiceAssistantConfig()
        val storedVersion = prefs.getInt(KEY_SCHEMA_VERSION, 1)
        val rawQuic = prefs.getBoolean(KEY_USE_QUIC, defaults.useQuicTransport)
        // Migrate v1 installs (which defaulted to QUIC + openspeech mismatch) to stable WebSocket.
        val effectiveQuic = if (storedVersion < 2) false else rawQuic

        val rawStepFunModel = prefs.getString(KEY_STEPFUN_MODEL, defaults.stepFunModel)
            ?.trim()?.ifEmpty { defaults.stepFunModel } ?: defaults.stepFunModel
        val rawStepFunUrl = prefs.getString(KEY_STEPFUN_URL, defaults.stepFunUrl)
            ?.trim()?.ifEmpty { defaults.stepFunUrl } ?: defaults.stepFunUrl
        val rawStepFunPresetId = prefs.getString(KEY_STEPFUN_PRESET, null)
        val migratedLegacy25 = rawStepFunModel.equals("stepaudio-2.5-realtime", ignoreCase = true) ||
            rawStepFunPresetId.equals("stepaudio_25_payg", ignoreCase = true) ||
            rawStepFunPresetId.equals("stepaudio_25_step_plan", ignoreCase = true)
        val stepFunPreset: StepFunPreset
        val stepFunModel: String
        val stepFunUrl: String
        if (migratedLegacy25) {
            val migratedPreset = if (
                rawStepFunPresetId.equals("stepaudio_25_step_plan", ignoreCase = true) ||
                rawStepFunUrl.contains("/step_plan/", ignoreCase = true)
            ) {
                StepFunPreset.AUDIO_3_STEP_PLAN
            } else {
                StepFunPreset.AUDIO_3_PAYG
            }
            stepFunPreset = migratedPreset
            stepFunModel = migratedPreset.model
            stepFunUrl = migratedPreset.url
        } else {
            val storedStepFunPreset = StepFunPreset.fromId(rawStepFunPresetId)
            stepFunModel = rawStepFunModel
            stepFunUrl = rawStepFunUrl
            stepFunPreset = when {
                storedStepFunPreset == StepFunPreset.CUSTOM -> StepFunPreset.CUSTOM
                storedStepFunPreset != null && storedStepFunPreset.matches(stepFunModel, stepFunUrl) ->
                    storedStepFunPreset
                else -> StepFunPreset.infer(stepFunModel, stepFunUrl)
            }
        }

        val rawQwenModel = prefs.getString(KEY_QWEN_MODEL, defaults.qwenModel)
            ?.trim()?.ifEmpty { defaults.qwenModel } ?: defaults.qwenModel
        val rawQwenUrl = prefs.getString(KEY_QWEN_URL, defaults.qwenUrl)
            ?.trim()?.ifEmpty { defaults.qwenUrl } ?: defaults.qwenUrl
        val rawQwenVoiceId = prefs.getString(KEY_QWEN_VOICE_ID, defaults.qwenVoiceId)
            ?.trim()?.ifEmpty { defaults.qwenVoiceId } ?: defaults.qwenVoiceId
        val rawQwenPresetId = prefs.getString(KEY_QWEN_PRESET, null)
        val migratedLegacyQwenOmni =
            rawQwenModel.contains("omni", ignoreCase = true) ||
                rawQwenUrl.contains("dashscope.aliyuncs.com", ignoreCase = true) ||
                rawQwenUrl.contains("dashscope-intl.aliyuncs.com", ignoreCase = true) ||
                rawQwenPresetId.equals("qwen38_omni_flash", ignoreCase = true) ||
                rawQwenPresetId.equals("qwen3_omni_flash", ignoreCase = true) ||
                rawQwenPresetId.equals("qwen_omni_turbo", ignoreCase = true)
        val legacyOmniVoices = setOf("cherry", "serena", "ethan", "chelsie", "tina")
        val qwenPreset: QwenPreset
        val qwenModel: String
        val qwenUrl: String
        val qwenVoiceId: String
        if (migratedLegacyQwenOmni) {
            qwenPreset = QwenPreset.AUDIO_31_FLASH
            qwenModel = qwenPreset.model
            qwenUrl = qwenPreset.url
            qwenVoiceId = if (rawQwenVoiceId.lowercase() in legacyOmniVoices) {
                qwenPreset.defaultVoiceId
            } else {
                rawQwenVoiceId
            }
        } else {
            val storedQwenPreset = QwenPreset.fromId(rawQwenPresetId)
            qwenModel = rawQwenModel
            qwenUrl = rawQwenUrl
            qwenVoiceId = rawQwenVoiceId
            qwenPreset = when {
                storedQwenPreset == QwenPreset.CUSTOM -> QwenPreset.CUSTOM
                storedQwenPreset != null && storedQwenPreset.matches(qwenModel, qwenUrl) -> storedQwenPreset
                else -> QwenPreset.infer(qwenModel, qwenUrl)
            }
        }

        val glmModel = prefs.getString(KEY_GLM_MODEL, defaults.glmModel)
            ?.trim()?.ifEmpty { defaults.glmModel } ?: defaults.glmModel
        val glmUrl = prefs.getString(KEY_GLM_URL, defaults.glmUrl)
            ?.trim()?.ifEmpty { defaults.glmUrl } ?: defaults.glmUrl
        val storedGlmPreset = GlmPreset.fromId(prefs.getString(KEY_GLM_PRESET, null))
        val glmPreset = when {
            storedGlmPreset == GlmPreset.CUSTOM -> GlmPreset.CUSTOM
            storedGlmPreset != null && storedGlmPreset.matches(glmModel, glmUrl) -> storedGlmPreset
            else -> GlmPreset.infer(glmModel, glmUrl)
        }
        val rawGlmVoiceId = prefs.getString(KEY_GLM_VOICE_ID, defaults.glmVoiceId)
            ?.trim()?.ifEmpty { defaults.glmVoiceId } ?: defaults.glmVoiceId
        val migratedLegacyGlmVoice = GlmPreset.isLegacyRemovedVoice(rawGlmVoiceId)
        val glmVoiceId = if (migratedLegacyGlmVoice) defaults.glmVoiceId else rawGlmVoiceId

        val baiduModel = prefs.getString(KEY_BAIDU_MODEL, defaults.baiduModel)
            ?.trim()?.ifEmpty { defaults.baiduModel } ?: defaults.baiduModel
        val baiduUrl = prefs.getString(KEY_BAIDU_URL, defaults.baiduUrl)
            ?.trim()?.ifEmpty { defaults.baiduUrl } ?: defaults.baiduUrl
        val storedBaiduPreset = BaiduPreset.fromId(prefs.getString(KEY_BAIDU_PRESET, null))
        val baiduPreset = when {
            storedBaiduPreset == BaiduPreset.CUSTOM -> BaiduPreset.CUSTOM
            storedBaiduPreset != null && storedBaiduPreset.matches(baiduModel, baiduUrl) -> storedBaiduPreset
            else -> BaiduPreset.infer(baiduModel, baiduUrl)
        }

        val config = VoiceAssistantConfig(
            apiKey = prefs.getString(KEY_API_KEY, "") ?: "",
            provider = VoiceProvider.fromId(prefs.getString(KEY_PROVIDER, null)),
            stepFunApiKey = prefs.getString(KEY_STEPFUN_API_KEY, "") ?: "",
            stepFunPreset = stepFunPreset,
            stepFunUrl = stepFunUrl,
            stepFunModel = stepFunModel,
            stepFunVoiceId = prefs.getString(KEY_STEPFUN_VOICE_ID, defaults.stepFunVoiceId)
                ?.trim()?.ifEmpty { defaults.stepFunVoiceId } ?: defaults.stepFunVoiceId,
            qwenApiKey = prefs.getString(KEY_QWEN_API_KEY, "") ?: "",
            qwenPreset = qwenPreset,
            qwenUrl = qwenUrl,
            qwenModel = qwenModel,
            qwenVoiceId = qwenVoiceId,
            glmApiKey = prefs.getString(KEY_GLM_API_KEY, "") ?: "",
            glmPreset = glmPreset,
            glmUrl = glmUrl,
            glmModel = glmModel,
            glmVoiceId = glmVoiceId,
            baiduApiKey = prefs.getString(KEY_BAIDU_API_KEY, "") ?: "",
            baiduPreset = baiduPreset,
            baiduUrl = baiduUrl,
            baiduModel = baiduModel,
            baiduVoiceId = prefs.getString(KEY_BAIDU_VOICE_ID, defaults.baiduVoiceId)
                ?.trim()?.ifEmpty { defaults.baiduVoiceId } ?: defaults.baiduVoiceId,
            dialogAddress = prefs.getString(KEY_DIALOG_ADDRESS, defaults.dialogAddress)
                ?.trim()?.ifEmpty { defaults.dialogAddress } ?: defaults.dialogAddress,
            dialogUri = prefs.getString(KEY_DIALOG_URI, defaults.dialogUri)
                ?.trim()?.ifEmpty { defaults.dialogUri } ?: defaults.dialogUri,
            frontierUrl = prefs.getString(KEY_FRONTIER_URL, defaults.frontierUrl)
                ?.trim()?.ifEmpty { defaults.frontierUrl } ?: defaults.frontierUrl,
            useQuicTransport = effectiveQuic,
            showFloatingBall = prefs.getBoolean(KEY_SHOW_FLOATING_BALL, defaults.showFloatingBall),
            waveStyle = VoiceWaveStyle.fromId(prefs.getString(KEY_WAVE_STYLE, null)),
            modelVersion = prefs.getString(KEY_MODEL_VERSION, defaults.modelVersion)
                ?.trim()?.ifEmpty { defaults.modelVersion } ?: defaults.modelVersion,
            voiceId = prefs.getString(KEY_VOICE_ID, defaults.voiceId)
                ?.trim()?.ifEmpty { defaults.voiceId } ?: defaults.voiceId,
            enableVehicleTools = prefs.getBoolean(KEY_ENABLE_VEHICLE_TOOLS, defaults.enableVehicleTools),
            allowDoorLockTool = prefs.getBoolean(KEY_ALLOW_DOOR_LOCK_TOOL, defaults.allowDoorLockTool),
            enableGreeting = prefs.getBoolean(KEY_ENABLE_GREETING, defaults.enableGreeting),
            greetingText = prefs.getString(KEY_GREETING_TEXT, defaults.greetingText)
                ?.trim()?.ifEmpty { defaults.greetingText } ?: defaults.greetingText,
            idleTimeoutSeconds = prefs.getInt(KEY_IDLE_TIMEOUT_SECONDS, defaults.idleTimeoutSeconds)
                .coerceIn(
                    VoiceAssistantConfig.MIN_IDLE_TIMEOUT_SECONDS,
                    VoiceAssistantConfig.MAX_IDLE_TIMEOUT_SECONDS
                ),
            customInstructions = prefs.getString(KEY_CUSTOM_INSTRUCTIONS, "") ?: ""
        )

        if (storedVersion < CURRENT_SCHEMA_VERSION ||
            migratedLegacy25 ||
            migratedLegacyQwenOmni ||
            migratedLegacyGlmVoice
        ) {
            prefs.edit()
                .putInt(KEY_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION)
                .putBoolean(KEY_USE_QUIC, effectiveQuic)
                .putString(KEY_STEPFUN_PRESET, stepFunPreset.id)
                .putString(KEY_STEPFUN_MODEL, stepFunModel)
                .putString(KEY_STEPFUN_URL, stepFunUrl)
                .putString(KEY_QWEN_PRESET, qwenPreset.id)
                .putString(KEY_QWEN_MODEL, qwenModel)
                .putString(KEY_QWEN_URL, qwenUrl)
                .putString(KEY_QWEN_VOICE_ID, qwenVoiceId)
                .putString(KEY_GLM_VOICE_ID, glmVoiceId)
                .apply()
            FileLogger.i(
                TAG,
                "Migrated voice config schema $storedVersion -> $CURRENT_SCHEMA_VERSION " +
                    "(useQuic=$effectiveQuic, migratedLegacy25=$migratedLegacy25, " +
                    "migratedLegacyQwenOmni=$migratedLegacyQwenOmni, " +
                    "migratedLegacyGlmVoice=$migratedLegacyGlmVoice, " +
                    "stepFunPreset=${stepFunPreset.id}, qwenPreset=${qwenPreset.id})"
            )
        }
        return config
    }

    fun save(context: Context, config: VoiceAssistantConfig) {
        val safeTimeout = config.clampedIdleTimeoutSeconds()
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION)
            .putString(KEY_API_KEY, config.apiKey.trim())
            .putString(KEY_PROVIDER, config.provider.id)
            .putString(KEY_STEPFUN_API_KEY, config.stepFunApiKey.trim())
            .putString(KEY_STEPFUN_PRESET, config.stepFunPreset.id)
            .putString(KEY_STEPFUN_URL, config.stepFunUrl.trim().ifEmpty { VoiceAssistantConfig.DEFAULT_STEPFUN_URL })
            .putString(KEY_STEPFUN_MODEL, config.stepFunModel.trim().ifEmpty { VoiceAssistantConfig.DEFAULT_STEPFUN_MODEL })
            .putString(KEY_STEPFUN_VOICE_ID, config.stepFunVoiceId.trim().ifEmpty { VoiceAssistantConfig.DEFAULT_STEPFUN_VOICE_ID })
            .putString(KEY_QWEN_API_KEY, config.qwenApiKey.trim())
            .putString(KEY_QWEN_PRESET, config.qwenPreset.id)
            .putString(KEY_QWEN_URL, config.qwenUrl.trim().ifEmpty { VoiceAssistantConfig.DEFAULT_QWEN_URL })
            .putString(KEY_QWEN_MODEL, config.qwenModel.trim().ifEmpty { VoiceAssistantConfig.DEFAULT_QWEN_MODEL })
            .putString(KEY_QWEN_VOICE_ID, config.qwenVoiceId.trim().ifEmpty { VoiceAssistantConfig.DEFAULT_QWEN_VOICE_ID })
            .putString(KEY_GLM_API_KEY, config.glmApiKey.trim())
            .putString(KEY_GLM_PRESET, config.glmPreset.id)
            .putString(KEY_GLM_URL, config.glmUrl.trim().ifEmpty { VoiceAssistantConfig.DEFAULT_GLM_URL })
            .putString(KEY_GLM_MODEL, config.glmModel.trim().ifEmpty { VoiceAssistantConfig.DEFAULT_GLM_MODEL })
            .putString(KEY_GLM_VOICE_ID, config.glmVoiceId.trim().ifEmpty { VoiceAssistantConfig.DEFAULT_GLM_VOICE_ID })
            .putString(KEY_BAIDU_API_KEY, config.baiduApiKey.trim())
            .putString(KEY_BAIDU_PRESET, config.baiduPreset.id)
            .putString(KEY_BAIDU_URL, config.baiduUrl.trim().ifEmpty { VoiceAssistantConfig.DEFAULT_BAIDU_URL })
            .putString(KEY_BAIDU_MODEL, config.baiduModel.trim().ifEmpty { VoiceAssistantConfig.DEFAULT_BAIDU_MODEL })
            .putString(KEY_BAIDU_VOICE_ID, config.baiduVoiceId.trim().ifEmpty { VoiceAssistantConfig.DEFAULT_BAIDU_VOICE_ID })
            .putString(KEY_DIALOG_ADDRESS, config.dialogAddress.trim().ifEmpty { VoiceAssistantConfig.DEFAULT_DIALOG_ADDRESS })
            .putString(KEY_DIALOG_URI, config.dialogUri.trim().ifEmpty { VoiceAssistantConfig.DEFAULT_DIALOG_URI })
            .putString(KEY_FRONTIER_URL, config.frontierUrl.trim().ifEmpty { VoiceAssistantConfig.DEFAULT_FRONTIER_URL })
            .putBoolean(KEY_USE_QUIC, config.useQuicTransport)
            .putBoolean(KEY_SHOW_FLOATING_BALL, config.showFloatingBall)
            .putString(KEY_WAVE_STYLE, config.waveStyle.id)
            .putString(KEY_MODEL_VERSION, config.modelVersion.trim().ifEmpty { VoiceAssistantConfig.DEFAULT_MODEL_VERSION })
            .putString(KEY_VOICE_ID, config.voiceId.trim().ifEmpty { VoiceAssistantConfig.DEFAULT_VOICE_ID })
            .putBoolean(KEY_ENABLE_VEHICLE_TOOLS, config.enableVehicleTools)
            .putBoolean(KEY_ALLOW_DOOR_LOCK_TOOL, config.allowDoorLockTool)
            .putBoolean(KEY_ENABLE_GREETING, config.enableGreeting)
            .putString(KEY_GREETING_TEXT, config.greetingText.trim().ifEmpty { VoiceAssistantConfig.DEFAULT_GREETING_TEXT })
            .putInt(KEY_IDLE_TIMEOUT_SECONDS, safeTimeout)
            .putString(KEY_CUSTOM_INSTRUCTIONS, config.customInstructions.trim())
            .apply()

        FileLogger.i(
            TAG,
            "Voice config saved key=${maskedApiKey(config.effectiveApiKeyForProvider())}" +
                " provider=${config.provider.id}" +
                " stepFunPreset=${config.stepFunPreset.id}" +
                " qwenPreset=${config.qwenPreset.id}" +
                " glmPreset=${config.glmPreset.id}" +
                " baiduPreset=${config.baiduPreset.id}" +
                " quic=${config.useQuicTransport}" +
                " ball=${config.showFloatingBall}" +
                " model=${config.modelVersion}" +
                " voice=${config.voiceId}" +
                " tools=${config.enableVehicleTools}" +
                " doorLock=${config.allowDoorLockTool}" +
                " idle=${safeTimeout}s"
        )
    }

    /**
     * Resolves the effective address host matching the selected transport mode.
     * In QUIC mode, avoids sending Frontier traffic to the plain openspeech host.
     */
    fun resolveDialogAddress(config: VoiceAssistantConfig): String {
        val rawAddress = config.dialogAddress.trim().ifEmpty {
            VoiceAssistantConfig.DEFAULT_DIALOG_ADDRESS
        }
        if (!config.useQuicTransport) {
            return rawAddress
        }
        if (!rawAddress.contains("openspeech.bytedance.com", ignoreCase = true)) {
            return rawAddress
        }
        return extractOrigin(config.frontierUrl) ?: VoiceAssistantConfig.DEFAULT_FRONTIER_ADDRESS
    }

    private fun extractOrigin(url: String): String? {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return null
        return try {
            val uri = java.net.URI(trimmed)
            val scheme = uri.scheme?.takeIf { it.isNotBlank() } ?: return null
            val host = uri.host?.takeIf { it.isNotBlank() } ?: return null
            val portPart = if (uri.port > 0) ":${uri.port}" else ""
            "$scheme://$host$portPart"
        } catch (_: Exception) {
            null
        }
    }

    data class BallPosition(val edgeRight: Boolean, val yPx: Int?)

    fun loadBallPosition(context: Context): BallPosition? {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val hasPos = prefs.contains(KEY_BALL_POS_Y) || prefs.contains(KEY_BALL_EDGE_RIGHT)
        if (!hasPos) return null
        val edgeRight = prefs.getBoolean(KEY_BALL_EDGE_RIGHT, false)
        val posVersion = prefs.getInt(KEY_BALL_POS_VERSION, 1)
        if (posVersion < CURRENT_BALL_POS_VERSION) {
            prefs.edit()
                .putInt(KEY_BALL_POS_VERSION, CURRENT_BALL_POS_VERSION)
                .remove(KEY_BALL_POS_Y)
                .apply()
            FileLogger.i(
                TAG,
                "Migrated ball position schema $posVersion -> $CURRENT_BALL_POS_VERSION (edgeRight=$edgeRight, resetY=true)"
            )
            return BallPosition(edgeRight = edgeRight, yPx = null)
        }
        return if (prefs.contains(KEY_BALL_POS_Y)) {
            BallPosition(edgeRight = edgeRight, yPx = prefs.getInt(KEY_BALL_POS_Y, 0))
        } else {
            BallPosition(edgeRight = edgeRight, yPx = null)
        }
    }

    fun saveBallPosition(context: Context, edgeRight: Boolean, yPx: Int) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_BALL_POS_VERSION, CURRENT_BALL_POS_VERSION)
            .putBoolean(KEY_BALL_EDGE_RIGHT, edgeRight)
            .putInt(KEY_BALL_POS_Y, yPx)
            .apply()
    }

    fun reset(context: Context): VoiceAssistantConfig {
        val defaults = VoiceAssistantConfig()
        save(context, defaults)
        return defaults
    }

    fun maskedApiKey(rawKey: String): String {
        val trimmed = rawKey.trim()
        if (trimmed.isEmpty()) return "<empty>"
        if (trimmed.length <= 8) return "****"
        return "${trimmed.take(4)}****${trimmed.takeLast(4)}"
    }
}
