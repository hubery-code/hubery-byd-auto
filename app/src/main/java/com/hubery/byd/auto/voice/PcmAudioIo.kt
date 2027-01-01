package com.hubery.byd.auto.voice

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.SystemClock
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.sqrt

internal class PcmAudioIo(
    private val config: RealtimeAudioConfig = RealtimeAudioConfig(),
    private val onFrame: (ByteArray) -> Unit,
    private val onAmplitude: (Float) -> Unit,
    private val processorFactory: (RealtimeAudioConfig) -> RealtimeAudioProcessor? = {
        RealtimeAudioProcessor.createWebRtcOrNull(it)
    },
    private val onAecMetrics: ((Aec3Metrics, Boolean) -> Unit)? = null
) {
    private class QueuedAudio(val generation: Int, val bytes: ByteArray)

    private val playbackQueue = LinkedBlockingQueue<QueuedAudio>(2000)
    private val playbackLock = Object()
    private val playbackGeneration = AtomicInteger(0)
    private val playbackFramesWritten = AtomicLong(0L)
    private val flushRequested = AtomicBoolean(false)

    @Volatile
    private var running = false

    @Volatile
    private var muted = false

    @Volatile
    private var playbackGated = false

    @Volatile
    private var echoHoldoffUntilElapsedMs = 0L

    @Volatile
    private var bargeInHoldUntilElapsedMs = 0L

    @Volatile
    private var usingSoftwareAec = false

    @Volatile
    private var softwareAecConverged = false

    @Volatile
    private var lastRenderRms = 0f

    @Volatile
    private var lastSpeechRenderElapsedMs = 0L

    @Volatile
    private var activeAudioSourceLabel = "unknown"

    val isUsingSoftwareAec: Boolean
        get() = usingSoftwareAec

    val isSoftwareAecConverged: Boolean
        get() = softwareAecConverged

    val audioSourceLabel: String
        get() = activeAudioSourceLabel

    private var processor: RealtimeAudioProcessor? = null
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var echoCancler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var automaticGainControl: AutomaticGainControl? = null
    private var recordThread: Thread? = null
    private var playbackThread: Thread? = null
    private var playbackEndPending = false
    private var playbackDrainCallback: (() -> Unit)? = null

    fun start() {
        check(!running) { "PCM audio IO already started" }

        val activeProcessor = runCatching { processorFactory(config) }.getOrNull()
        val softwareAecActive = activeProcessor?.isSoftwareAecActive == true

        val captureSliceSize = config.capture10msFrameBytes
        val uplinkFrameSize = config.uplinkFrameBytes
        val playbackFrameSize = config.playback10msFrameBytes

        var recorder: AudioRecord? = null
        var player: AudioTrack? = null
        try {
            val minRecordBuffer = AudioRecord.getMinBufferSize(
                config.captureSampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val recordBufferSize = maxOf(minRecordBuffer, captureSliceSize * 4)
            recorder = createRecorder(config.captureSampleRate, recordBufferSize, softwareAecActive)

            val minTrackBuffer = AudioTrack.getMinBufferSize(
                config.playbackSampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            player = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(config.playbackSampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(playbackFrameSize * 4, minTrackBuffer))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            processor = activeProcessor
            usingSoftwareAec = softwareAecActive
            softwareAecConverged = false
            lastRenderRms = 0f
            lastSpeechRenderElapsedMs = 0L
            flushRequested.set(false)
            audioRecord = recorder
            audioTrack = player
            playbackFramesWritten.set(0L)
            playbackGeneration.incrementAndGet()

            // Avoid stacking system 3A on top of WebRTC AEC3 linear adaptive filtering.
            if (!softwareAecActive) {
                installAudioEffects(recorder.audioSessionId)
            }

            recorder.startRecording()
            player.play()
            running = true
            recordThread = Thread(
                { recordLoop(captureSliceSize, uplinkFrameSize) },
                "RealtimePcmRecorder"
            ).apply { start() }
            playbackThread = Thread(
                { playbackLoop(playbackFrameSize) },
                "RealtimePcmPlayer"
            ).apply { start() }
        } catch (error: Throwable) {
            running = false
            releaseAudioEffects()
            runCatching { recorder?.release() }
            runCatching { player?.release() }
            runCatching { activeProcessor?.close() }
            audioRecord = null
            audioTrack = null
            processor = null
            usingSoftwareAec = false
            softwareAecConverged = false
            activeAudioSourceLabel = "unknown"
            throw error
        }
    }

    fun setMuted(value: Boolean) {
        muted = value
    }

    fun setPlaybackGated(gated: Boolean) {
        playbackGated = gated
        if (gated) {
            val tailMs = if (usingSoftwareAec) SOFTWARE_AEC_DRAIN_TAIL_MS else PLAYBACK_ECHO_HOLDOFF_MS
            echoHoldoffUntilElapsedMs = maxOf(
                echoHoldoffUntilElapsedMs,
                SystemClock.elapsedRealtime() + tailMs
            )
        }
    }

    fun appendPlayback(data: ByteArray) {
        if (!running || data.isEmpty()) return
        playbackGated = true
        val tailMs = if (usingSoftwareAec) SOFTWARE_AEC_DRAIN_TAIL_MS else PLAYBACK_ECHO_HOLDOFF_MS
        echoHoldoffUntilElapsedMs = maxOf(
            echoHoldoffUntilElapsedMs,
            SystemClock.elapsedRealtime() + tailMs
        )
        playbackQueue.offer(QueuedAudio(playbackGeneration.get(), data))
        synchronized(playbackLock) { playbackLock.notifyAll() }
    }

    fun markPlaybackDone(callback: () -> Unit) {
        synchronized(playbackLock) {
            playbackEndPending = true
            playbackDrainCallback = callback
            playbackLock.notifyAll()
        }
    }

    fun clearPlayback() {
        playbackGeneration.incrementAndGet()
        playbackQueue.clear()
        playbackGated = false
        echoHoldoffUntilElapsedMs = 0L
        bargeInHoldUntilElapsedMs = 0L
        lastSpeechRenderElapsedMs = 0L
        lastRenderRms = 0f
        synchronized(playbackLock) {
            playbackEndPending = false
            playbackDrainCallback = null
            playbackLock.notifyAll()
        }
        flushRequested.set(true)
    }

    fun getAecMetrics(): Aec3Metrics? = processor?.snapshotMetrics()

    fun stop() {
        running = false
        clearPlayback()
        runCatching { audioRecord?.stop() }
        runCatching { audioTrack?.stop() }
        recordThread?.join(300)
        playbackThread?.join(300)
        releaseAudioEffects()
        runCatching { processor?.close() }
        processor = null
        usingSoftwareAec = false
        softwareAecConverged = false
        activeAudioSourceLabel = "unknown"
        runCatching { audioRecord?.release() }
        runCatching { audioTrack?.release() }
        audioRecord = null
        audioTrack = null
        recordThread = null
        playbackThread = null
    }

    @SuppressLint("MissingPermission")
    private fun createRecorder(
        sampleRate: Int,
        bufferSize: Int,
        softwareAecActive: Boolean
    ): AudioRecord {
        val sources = if (softwareAecActive) {
            listOf(
                MediaRecorder.AudioSource.VOICE_RECOGNITION to "VOICE_RECOGNITION",
                MediaRecorder.AudioSource.MIC to "MIC",
                MediaRecorder.AudioSource.VOICE_COMMUNICATION to "VOICE_COMMUNICATION"
            )
        } else {
            listOf(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION to "VOICE_COMMUNICATION",
                MediaRecorder.AudioSource.MIC to "MIC"
            )
        }
        var lastError: Throwable? = null
        for ((source, label) in sources) {
            try {
                val recorder = AudioRecord(
                    source,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
                if (recorder.state == AudioRecord.STATE_INITIALIZED) {
                    activeAudioSourceLabel = label
                    return recorder
                }
                recorder.release()
            } catch (error: Throwable) {
                lastError = error
            }
        }
        throw IllegalStateException("Unable to initialize PCM recorder", lastError)
    }

    private fun installAudioEffects(sessionId: Int) {
        runCatching {
            AcousticEchoCanceler.create(sessionId)?.apply {
                setEnabled(true)
                echoCancler = this
            }
        }
        runCatching {
            NoiseSuppressor.create(sessionId)?.apply {
                setEnabled(true)
                noiseSuppressor = this
            }
        }
        runCatching {
            AutomaticGainControl.create(sessionId)?.apply {
                setEnabled(true)
                automaticGainControl = this
            }
        }
    }

    private fun releaseAudioEffects() {
        runCatching { echoCancler?.release() }
        runCatching { noiseSuppressor?.release() }
        runCatching { automaticGainControl?.release() }
        echoCancler = null
        noiseSuppressor = null
        automaticGainControl = null
    }

    private fun recordLoop(sliceSize: Int, uplinkFrameSize: Int) {
        val sliceBuffer = ByteArray(sliceSize)
        var sliceFilled = 0
        val uplinkBuffer = ByteArray(uplinkFrameSize)
        val silenceFrame = ByteArray(uplinkFrameSize)
        var uplinkFilled = 0
        var slicesSinceMetricsPoll = 0
        var lastMetricsLogElapsedMs = 0L

        while (running) {
            val remaining = sliceSize - sliceFilled
            val read = audioRecord?.read(sliceBuffer, sliceFilled, remaining) ?: break
            if (read <= 0) continue
            sliceFilled += read
            if (sliceFilled < sliceSize) continue
            sliceFilled = 0

            val activeProcessor = processor
            val softwareAec = usingSoftwareAec && activeProcessor != null
            val processedSlice = if (softwareAec && activeProcessor != null) {
                if (++slicesSinceMetricsPoll >= METRICS_POLL_INTERVAL_SLICES) {
                    slicesSinceMetricsPoll = 0
                    val metrics = activeProcessor.snapshotMetrics()
                    val converged = isSoftwareAecConverged(metrics)
                    softwareAecConverged = converged
                    val nowMs = SystemClock.elapsedRealtime()
                    if (metrics != null &&
                        onAecMetrics != null &&
                        nowMs - lastSpeechRenderElapsedMs < 500L &&
                        nowMs - lastMetricsLogElapsedMs >= METRICS_LOG_INTERVAL_MS
                    ) {
                        lastMetricsLogElapsedMs = nowMs
                        onAecMetrics.invoke(metrics, converged)
                    }
                }
                activeProcessor.processCapturePcm16(
                    pcm16Le = sliceBuffer,
                    offset = 0,
                    length = sliceSize,
                    streamDelayMs = estimateStreamDelayMs()
                )
            } else {
                sliceBuffer
            }

            if (processedSlice.isEmpty()) continue

            var pos = 0
            while (pos < processedSlice.size) {
                val toCopy = minOf(uplinkFrameSize - uplinkFilled, processedSlice.size - pos)
                System.arraycopy(processedSlice, pos, uplinkBuffer, uplinkFilled, toCopy)
                uplinkFilled += toCopy
                pos += toCopy
                if (uplinkFilled < uplinkFrameSize) continue

                val frame = uplinkBuffer.copyOf(uplinkFrameSize)
                uplinkFilled = 0
                val nowMs = SystemClock.elapsedRealtime()
                val frameRms = computeRmsAmplitude(frame)
                val queueEmpty = playbackQueue.isEmpty()
                val playbackActive = playbackGated ||
                    !queueEmpty ||
                    (nowMs - lastSpeechRenderElapsedMs) < SOFTWARE_AEC_DRAIN_TAIL_MS
                if (softwareAec && !softwareAecConverged && playbackActive) {
                    val strongBargeIn = frameRms >= UNCONVERGED_BARGE_IN_MIN_RMS &&
                        frameRms >= lastRenderRms * UNCONVERGED_BARGE_IN_RATIO
                    if (strongBargeIn) {
                        bargeInHoldUntilElapsedMs = nowMs + UNCONVERGED_BARGE_IN_HOLD_MS
                    }
                }
                val gated = shouldGateCaptureWithConvergence(
                    softwareAecActive = softwareAec,
                    softwareAecConverged = softwareAecConverged,
                    playbackActive = playbackActive,
                    playbackGated = playbackGated,
                    queueEmpty = queueEmpty,
                    nowElapsedMs = nowMs,
                    holdoffUntilMs = echoHoldoffUntilElapsedMs,
                    captureRms = frameRms,
                    renderRms = lastRenderRms,
                    bargeInHoldActive = nowMs < bargeInHoldUntilElapsedMs
                )
                if (!gated) {
                    onAmplitude(frameRms)
                    if (!muted) onFrame(frame)
                } else if (!muted) {
                    onFrame(silenceFrame)
                }
            }
        }

        val evenRemainder = uplinkFilled and 1.inv()
        val nowMs = SystemClock.elapsedRealtime()
        val tailRms = if (evenRemainder >= 2) computeRmsAmplitude(uplinkBuffer.copyOf(evenRemainder)) else 0f
        val queueEmpty = playbackQueue.isEmpty()
        val playbackActive = playbackGated ||
            !queueEmpty ||
            (nowMs - lastSpeechRenderElapsedMs) < SOFTWARE_AEC_DRAIN_TAIL_MS
        val tailGated = shouldGateCaptureWithConvergence(
            softwareAecActive = usingSoftwareAec,
            softwareAecConverged = softwareAecConverged,
            playbackActive = playbackActive,
            playbackGated = playbackGated,
            queueEmpty = queueEmpty,
            nowElapsedMs = nowMs,
            holdoffUntilMs = echoHoldoffUntilElapsedMs,
            captureRms = tailRms,
            renderRms = lastRenderRms
        )
        if (evenRemainder > 0 && !muted && !tailGated) {
            val tail = uplinkBuffer.copyOf(evenRemainder)
            onAmplitude(tailRms)
            onFrame(tail)
        }
    }

    private fun playbackLoop(frameBytes: Int) {
        val renderFrame = ByteArray(frameBytes)
        var currentChunk: QueuedAudio? = null
        var currentOffset = 0

        while (running) {
            if (flushRequested.compareAndSet(true, false)) {
                currentChunk = null
                currentOffset = 0
                val currentGen = playbackGeneration.get()
                while (true) {
                    val peeked = playbackQueue.peek() ?: break
                    if (peeked.generation != currentGen) {
                        playbackQueue.poll()
                    } else {
                        break
                    }
                }
                runCatching { audioTrack?.pause() }
                runCatching { audioTrack?.flush() }
                if (running) runCatching { audioTrack?.play() }
                playbackFramesWritten.set(0L)
                processor?.clearRenderBuffer()
                continue
            }

            renderFrame.fill(0)
            var filled = 0
            val activeGen = playbackGeneration.get()

            while (filled < frameBytes) {
                var chunk = currentChunk
                if (chunk == null || chunk.generation != activeGen || currentOffset >= chunk.bytes.size) {
                    chunk = playbackQueue.poll()
                    currentOffset = 0
                    while (chunk != null && chunk.generation != activeGen) {
                        chunk = playbackQueue.poll()
                    }
                    currentChunk = chunk
                    if (chunk == null) break
                }
                val available = chunk.bytes.size - currentOffset
                val toCopy = minOf(frameBytes - filled, available)
                System.arraycopy(chunk.bytes, currentOffset, renderFrame, filled, toCopy)
                currentOffset += toCopy
                filled += toCopy
                if (currentOffset >= chunk.bytes.size) {
                    currentChunk = null
                    currentOffset = 0
                }
            }

            val hasSpeech = filled > 0
            // Feed AEC3 reference every 10ms (both speech and silence) in lockstep with hardware playback clock.
            processor?.feedRenderPcm16(renderFrame, 0, frameBytes)

            val written = runCatching {
                audioTrack?.write(renderFrame, 0, frameBytes, AudioTrack.WRITE_BLOCKING)
            }.getOrDefault(-1) ?: -1

            if (written > 0) {
                playbackFramesWritten.addAndGet(written / 2L)
                if (hasSpeech) {
                    val now = SystemClock.elapsedRealtime()
                    lastSpeechRenderElapsedMs = now
                    val tailMs = if (usingSoftwareAec) {
                        SOFTWARE_AEC_DRAIN_TAIL_MS
                    } else {
                        PLAYBACK_ECHO_HOLDOFF_MS
                    }
                    echoHoldoffUntilElapsedMs = now + tailMs
                    val rms = computeRmsAmplitude(renderFrame)
                    lastRenderRms = rms
                    onAmplitude(rms)
                } else {
                    lastRenderRms = 0f
                    var callbackToInvoke: (() -> Unit)? = null
                    synchronized(playbackLock) {
                        if (playbackEndPending &&
                            currentChunk == null &&
                            playbackQueue.isEmpty() &&
                            SystemClock.elapsedRealtime() >= echoHoldoffUntilElapsedMs
                        ) {
                            playbackGated = false
                            callbackToInvoke = playbackDrainCallback
                            playbackEndPending = false
                            playbackDrainCallback = null
                        }
                    }
                    callbackToInvoke?.invoke()
                }
            } else if (written < 0) {
                runCatching { Thread.sleep(10L) }
            }
        }
    }

    private fun estimateStreamDelayMs(): Int {
        val track = audioTrack ?: return config.initialAecDelayMs
        val written = playbackFramesWritten.get()
        if (written <= 0L) return config.initialAecDelayMs
        val head = runCatching { track.playbackHeadPosition.toLong() and 0xFFFFFFFFL }.getOrDefault(0L)
        if (head > written) return config.initialAecDelayMs
        val bufferedFrames = written - head
        val playbackQueueMs = ((bufferedFrames * 1000L) / config.playbackSampleRate).toInt()
        val raw = (playbackQueueMs + CAR_HAL_DELAY_ESTIMATE_MS).coerceIn(MIN_AEC_DELAY_MS, MAX_AEC_DELAY_MS)
        return (raw / 10) * 10
    }

    private fun dispatchAmplitude(data: ByteArray) {
        if (data.size < 2) return
        onAmplitude(computeRmsAmplitude(data))
    }

    companion object {
        const val SAMPLE_RATE = RealtimeAudioConfig.DEFAULT_SAMPLE_RATE
        const val PLAYBACK_ECHO_HOLDOFF_MS = 550L
        const val SOFTWARE_AEC_DRAIN_TAIL_MS = 160L
        const val MIN_CONVERGED_ERLE_DB = 3.0
        const val MIN_VALID_ERL_DB = -25.0
        const val UNCONVERGED_BARGE_IN_MIN_RMS = 0.08f
        const val UNCONVERGED_BARGE_IN_RATIO = 0.85f
        const val UNCONVERGED_BARGE_IN_HOLD_MS = 450L
        private const val CAR_HAL_DELAY_ESTIMATE_MS = 140
        private const val MIN_AEC_DELAY_MS = 40
        private const val MAX_AEC_DELAY_MS = 400
        private const val METRICS_POLL_INTERVAL_SLICES = 20
        private const val METRICS_LOG_INTERVAL_MS = 3_000L

        internal fun isEchoGated(
            playbackGated: Boolean,
            queueEmpty: Boolean,
            nowElapsedMs: Long,
            holdoffUntilMs: Long
        ): Boolean {
            return playbackGated || !queueEmpty || nowElapsedMs < holdoffUntilMs
        }

        internal fun shouldGateCapture(
            softwareAecActive: Boolean,
            playbackGated: Boolean,
            queueEmpty: Boolean,
            nowElapsedMs: Long,
            holdoffUntilMs: Long
        ): Boolean {
            if (softwareAecActive) return false
            return isEchoGated(playbackGated, queueEmpty, nowElapsedMs, holdoffUntilMs)
        }

        internal fun isSoftwareAecConverged(metrics: Aec3Metrics?): Boolean {
            if (metrics == null) return false
            return metrics.echoReturnLossEnhancementDb >= MIN_CONVERGED_ERLE_DB &&
                metrics.echoReturnLossDb > MIN_VALID_ERL_DB
        }

        internal fun shouldGateCaptureWithConvergence(
            softwareAecActive: Boolean,
            softwareAecConverged: Boolean,
            playbackActive: Boolean,
            playbackGated: Boolean,
            queueEmpty: Boolean,
            nowElapsedMs: Long,
            holdoffUntilMs: Long,
            captureRms: Float,
            renderRms: Float,
            bargeInHoldActive: Boolean = false
        ): Boolean {
            if (!softwareAecActive) {
                return isEchoGated(playbackGated, queueEmpty, nowElapsedMs, holdoffUntilMs)
            }
            if (!playbackActive && nowElapsedMs >= holdoffUntilMs) {
                return false
            }
            if (softwareAecConverged || bargeInHoldActive) {
                return false
            }
            val strongNearEndBargeIn = captureRms >= UNCONVERGED_BARGE_IN_MIN_RMS &&
                captureRms >= renderRms * UNCONVERGED_BARGE_IN_RATIO
            return !strongNearEndBargeIn
        }

        internal fun computeRmsAmplitude(data: ByteArray): Float {
            if (data.size < 2) return 0f
            var sum = 0.0
            var count = 0
            var index = 0
            while (index + 1 < data.size) {
                val sample = (data[index].toInt() and 0xff) or (data[index + 1].toInt() shl 8)
                sum += sample.toDouble() * sample.toDouble()
                count++
                index += 2
            }
            if (count == 0) return 0f
            val rms = sqrt(sum / count)
            return abs((rms / 32768.0).coerceIn(0.0, 1.0).toFloat())
        }

        private fun isSystemAecAvailable(): Boolean {
            return try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    AcousticEchoCanceler.isAvailable()
                } else {
                    false
                }
            } catch (_: Throwable) {
                false
            }
        }

        fun isAecReady(): Boolean {
            return WebRtcAec3Native.isAvailable() || isSystemAecAvailable()
        }

        fun aecModeLabel(): String {
            return when {
                WebRtcAec3Native.isAvailable() -> RealtimeAudioProcessor.MODE_WEBRTC_AEC3
                isSystemAecAvailable() -> "系统 AEC 已就绪"
                else -> "AEC 不可用（半双工保护）"
            }
        }
    }
}
