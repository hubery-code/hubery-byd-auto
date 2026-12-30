package com.hubery.byd.auto.voice

import android.content.Context
import com.hubery.byd.auto.util.FileLogger

object VoiceAssistantConfigStore {
    private const val TAG = "VoiceConfigStore"
    private const val PREFS_NAME = "voice_assistant_prefs"
    private const val KEY_SCHEMA_VERSION = "config_schema_version"
    private const val CURRENT_SCHEMA_VERSION = 5

    private const val KEY_API_KEY = "api_key"
    private const val KEY_PROVIDER = "provider"
    private const val KEY_STEPFUN_API_KEY = "stepfun_api_key"
    private const val KEY_STEPFUN_PRESET = "stepfun_preset"
    private const val KEY_STEPFUN_URL = "stepfun_url"
    private const val KEY_STEPFUN_MODEL = "stepfun_model"
    private const val KEY_STEPFUN_VOICE_ID = "stepfun_voice_id"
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

        val config = VoiceAssistantConfig(
            apiKey = prefs.getString(KEY_API_KEY, "") ?: "",
            provider = VoiceProvider.fromId(prefs.getString(KEY_PROVIDER, null)),
            stepFunApiKey = prefs.getString(KEY_STEPFUN_API_KEY, "") ?: "",
            stepFunPreset = stepFunPreset,
            stepFunUrl = stepFunUrl,
            stepFunModel = stepFunModel,
            stepFunVoiceId = prefs.getString(KEY_STEPFUN_VOICE_ID, defaults.stepFunVoiceId)
                ?.trim()?.ifEmpty { defaults.stepFunVoiceId } ?: defaults.stepFunVoiceId,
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

        if (storedVersion < CURRENT_SCHEMA_VERSION || migratedLegacy25) {
            prefs.edit()
                .putInt(KEY_SCHEMA_VERSION, CURRENT_SCHEMA_VERSION)
                .putBoolean(KEY_USE_QUIC, effectiveQuic)
                .putString(KEY_STEPFUN_PRESET, stepFunPreset.id)
                .putString(KEY_STEPFUN_MODEL, stepFunModel)
                .putString(KEY_STEPFUN_URL, stepFunUrl)
                .apply()
            FileLogger.i(
                TAG,
                "Migrated voice config schema $storedVersion -> $CURRENT_SCHEMA_VERSION " +
                    "(useQuic=$effectiveQuic, migratedLegacy25=$migratedLegacy25, stepFunPreset=${stepFunPreset.id})"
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
            "Voice config saved key=${maskedApiKey(config.effectiveApiKey())}" +
                " provider=${config.provider.id}" +
                " stepFunPreset=${config.stepFunPreset.id}" +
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
