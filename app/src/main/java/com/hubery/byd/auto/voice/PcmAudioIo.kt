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
import java.util.concurrent.TimeUnit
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
    }
) {
    private val playbackQueue = LinkedBlockingQueue<ByteArray>(2000)
    private val playbackLock = Object()
    private val playbackGeneration = AtomicInteger(0)
    private val playbackFramesWritten = AtomicLong(0L)

    @Volatile
    private var running = false

    @Volatile
    private var muted = false

    @Volatile
    private var playbackGated = false

    @Volatile
    private var echoHoldoffUntilElapsedMs = 0L

    @Volatile
    private var usingSoftwareAec = false

    val isUsingSoftwareAec: Boolean
        get() = usingSoftwareAec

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
        val playbackChunkSize = config.playbackChunkBytes

        var recorder: AudioRecord? = null
        var player: AudioTrack? = null
        try {
            val minRecordBuffer = AudioRecord.getMinBufferSize(
                config.captureSampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val recordBufferSize = maxOf(minRecordBuffer, captureSliceSize * 4)
            recorder = createRecorder(config.captureSampleRate, recordBufferSize)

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
                .setBufferSizeInBytes(maxOf(playbackChunkSize * 4, minTrackBuffer))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            processor = activeProcessor
            usingSoftwareAec = softwareAecActive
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
                { playbackLoop(playbackChunkSize) },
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
        playbackQueue.offer(data)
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
        playbackFramesWritten.set(0L)
        processor?.clearRenderBuffer()
        synchronized(playbackLock) {
            playbackEndPending = false
            playbackDrainCallback = null
            playbackLock.notifyAll()
        }
        runCatching { audioTrack?.stop() }
        runCatching { audioTrack?.flush() }
        if (running) runCatching { audioTrack?.play() }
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
        runCatching { audioRecord?.release() }
        runCatching { audioTrack?.release() }
        audioRecord = null
        audioTrack = null
        recordThread = null
        playbackThread = null
    }

    @SuppressLint("MissingPermission")
    private fun createRecorder(sampleRate: Int, bufferSize: Int): AudioRecord {
        val sources = listOf(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.MIC
        )
        var lastError: Throwable? = null
        for (source in sources) {
            try {
                val recorder = AudioRecord(
                    source,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferSize
                )
                if (recorder.state == AudioRecord.STATE_INITIALIZED) return recorder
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
        var uplinkFilled = 0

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
                val gated = shouldGateCapture(
                    softwareAecActive = softwareAec,
                    playbackGated = playbackGated,
                    queueEmpty = playbackQueue.isEmpty(),
                    nowElapsedMs = SystemClock.elapsedRealtime(),
                    holdoffUntilMs = echoHoldoffUntilElapsedMs
                )
                if (!gated) {
                    dispatchAmplitude(frame)
                    if (!muted) onFrame(frame)
                }
            }
        }

        val evenRemainder = uplinkFilled and 1.inv()
        val tailGated = shouldGateCapture(
            softwareAecActive = usingSoftwareAec,
            playbackGated = playbackGated,
            queueEmpty = playbackQueue.isEmpty(),
            nowElapsedMs = SystemClock.elapsedRealtime(),
            holdoffUntilMs = echoHoldoffUntilElapsedMs
        )
        if (evenRemainder > 0 && !muted && !tailGated) {
            val tail = uplinkBuffer.copyOf(evenRemainder)
            dispatchAmplitude(tail)
            onFrame(tail)
        }
    }

    private fun playbackLoop(chunkSize: Int) {
        while (running) {
            val data = playbackQueue.poll(100, TimeUnit.MILLISECONDS)
            if (data != null) {
                val gen = playbackGeneration.get()
                var offset = 0
                while (running && offset < data.size && gen == playbackGeneration.get()) {
                    val remaining = data.size - offset
                    val chunkLen = minOf(chunkSize, remaining) and 1.inv()
                    if (chunkLen <= 0) break

                    processor?.feedRenderPcm16(data, offset, chunkLen)

                    runCatching { audioTrack?.play() }
                    val written = runCatching {
                        audioTrack?.write(data, offset, chunkLen)
                    }.getOrDefault(-1) ?: -1

                    if (written > 0) {
                        playbackFramesWritten.addAndGet(written / 2L)
                        val tailMs = if (usingSoftwareAec) {
                            SOFTWARE_AEC_DRAIN_TAIL_MS
                        } else {
                            PLAYBACK_ECHO_HOLDOFF_MS
                        }
                        echoHoldoffUntilElapsedMs = SystemClock.elapsedRealtime() + tailMs
                        dispatchAmplitude(data.copyOfRange(offset, offset + written))
                    } else if (written < 0) {
                        break
                    }
                    offset += chunkLen
                }
                continue
            }

            var callbackToInvoke: (() -> Unit)? = null
            var waitForHoldoff = false
            synchronized(playbackLock) {
                if (playbackEndPending && playbackQueue.isEmpty()) {
                    if (SystemClock.elapsedRealtime() < echoHoldoffUntilElapsedMs) {
                        waitForHoldoff = true
                    } else {
                        playbackGated = false
                        callbackToInvoke = playbackDrainCallback
                        playbackEndPending = false
                        playbackDrainCallback = null
                    }
                }
            }
            if (waitForHoldoff) {
                runCatching { Thread.sleep(20L) }
                continue
            }
            callbackToInvoke?.invoke()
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
        return (playbackQueueMs + RECORD_BUFFER_ESTIMATE_MS).coerceIn(MIN_AEC_DELAY_MS, MAX_AEC_DELAY_MS)
    }

    private fun dispatchAmplitude(data: ByteArray) {
        if (data.size < 2) return
        onAmplitude(computeRmsAmplitude(data))
    }

    companion object {
        const val SAMPLE_RATE = RealtimeAudioConfig.DEFAULT_SAMPLE_RATE
        const val PLAYBACK_ECHO_HOLDOFF_MS = 550L
        const val SOFTWARE_AEC_DRAIN_TAIL_MS = 80L
        private const val RECORD_BUFFER_ESTIMATE_MS = 40
        private const val MIN_AEC_DELAY_MS = 20
        private const val MAX_AEC_DELAY_MS = 250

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
