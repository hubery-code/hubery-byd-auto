package com.hubery.byd.auto.voice

/**
 * Reusable audio pipeline configuration for WebSocket Realtime voice providers.
 * Supports symmetric (e.g. 24k/24k) and asymmetric (e.g. 16k/24k) sample rates.
 */
data class RealtimeAudioConfig(
    val captureSampleRate: Int = DEFAULT_SAMPLE_RATE,
    val playbackSampleRate: Int = DEFAULT_SAMPLE_RATE,
    val uplinkFrameDurationMs: Int = DEFAULT_UPLINK_FRAME_MS,
    val playbackChunkDurationMs: Int = DEFAULT_PLAYBACK_CHUNK_MS,
    val initialAecDelayMs: Int = DEFAULT_AEC_DELAY_MS,
    val preferSoftwareAec3: Boolean = true
) {
    init {
        require(captureSampleRate in MIN_SAMPLE_RATE..MAX_SAMPLE_RATE && captureSampleRate % 100 == 0) {
            "captureSampleRate must be a multiple of 100 in [$MIN_SAMPLE_RATE, $MAX_SAMPLE_RATE]: $captureSampleRate"
        }
        require(playbackSampleRate in MIN_SAMPLE_RATE..MAX_SAMPLE_RATE && playbackSampleRate % 100 == 0) {
            "playbackSampleRate must be a multiple of 100 in [$MIN_SAMPLE_RATE, $MAX_SAMPLE_RATE]: $playbackSampleRate"
        }
        require(uplinkFrameDurationMs > 0 && uplinkFrameDurationMs % 10 == 0) {
            "uplinkFrameDurationMs must be a positive multiple of 10ms: $uplinkFrameDurationMs"
        }
        require(playbackChunkDurationMs > 0 && playbackChunkDurationMs % 10 == 0) {
            "playbackChunkDurationMs must be a positive multiple of 10ms: $playbackChunkDurationMs"
        }
        require(initialAecDelayMs in 0..500) {
            "initialAecDelayMs must be in [0, 500]: $initialAecDelayMs"
        }
    }

    /** 10ms mono PCM16 frame size in bytes for capture stream. */
    val capture10msFrameBytes: Int = (captureSampleRate / 100) * 2

    /** 10ms mono PCM16 frame size in bytes for playback stream. */
    val playback10msFrameBytes: Int = (playbackSampleRate / 100) * 2

    /** Uplink callback chunk size in bytes. */
    val uplinkFrameBytes: Int = (capture10msFrameBytes * (uplinkFrameDurationMs / 10))

    /** Playback write & AEC render feed chunk size in bytes. */
    val playbackChunkBytes: Int = (playback10msFrameBytes * (playbackChunkDurationMs / 10))

    companion object {
        const val DEFAULT_SAMPLE_RATE = 24000
        const val MIN_SAMPLE_RATE = 8000
        const val MAX_SAMPLE_RATE = 48000
        const val DEFAULT_UPLINK_FRAME_MS = 40
        const val DEFAULT_PLAYBACK_CHUNK_MS = 20
        const val DEFAULT_AEC_DELAY_MS = 120

        val STEPFUN_24K = RealtimeAudioConfig(
            captureSampleRate = 24000,
            playbackSampleRate = 24000
        )

        val OPENAI_24K = RealtimeAudioConfig(
            captureSampleRate = 24000,
            playbackSampleRate = 24000
        )

        val QWEN_OMNI_16K_24K = RealtimeAudioConfig(
            captureSampleRate = 16000,
            playbackSampleRate = 24000
        )

        val GLM_REALTIME_16K_24K = RealtimeAudioConfig(
            captureSampleRate = 16000,
            playbackSampleRate = 24000
        )

        val BAIDU_16K = RealtimeAudioConfig(
            captureSampleRate = 16000,
            playbackSampleRate = 16000
        )
    }
}
