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
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.sqrt

internal class PcmAudioIo(
    private val sampleRate: Int = SAMPLE_RATE,
    private val onFrame: (ByteArray) -> Unit,
    private val onAmplitude: (Float) -> Unit
) {
    private val playbackQueue = LinkedBlockingQueue<ByteArray>(200)
    private val playbackLock = Object()

    @Volatile
    private var running = false

    @Volatile
    private var muted = false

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
        val minRecordBuffer = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val frameSize = sampleRate / 50 * 2
        val recordBufferSize = maxOf(minRecordBuffer, frameSize * 4)
        val recorder = createRecorder(recordBufferSize)
        val player = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(frameSize * 8, AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        audioRecord = recorder
        audioTrack = player
        installAudioEffects(recorder.audioSessionId)
        recorder.startRecording()
        player.play()
        running = true
        recordThread = Thread({ recordLoop(frameSize) }, "StepFunPcmRecorder").apply { start() }
        playbackThread = Thread({ playbackLoop() }, "StepFunPcmPlayer").apply { start() }
    }

    fun setMuted(value: Boolean) {
        muted = value
    }

    fun appendPlayback(data: ByteArray) {
        if (!running || data.isEmpty()) return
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
        playbackQueue.clear()
        synchronized(playbackLock) {
            playbackEndPending = false
            playbackDrainCallback = null
            playbackLock.notifyAll()
        }
        runCatching { audioTrack?.stop() }
        runCatching { audioTrack?.flush() }
        if (running) runCatching { audioTrack?.play() }
    }

    fun stop() {
        running = false
        clearPlayback()
        runCatching { audioRecord?.stop() }
        runCatching { audioTrack?.stop() }
        recordThread?.join(300)
        playbackThread?.join(300)
        releaseAudioEffects()
        runCatching { audioRecord?.release() }
        runCatching { audioTrack?.release() }
        audioRecord = null
        audioTrack = null
        recordThread = null
        playbackThread = null
    }

    @SuppressLint("MissingPermission")
    private fun createRecorder(bufferSize: Int): AudioRecord {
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

    private fun recordLoop(frameSize: Int) {
        val buffer = ByteArray(frameSize)
        while (running) {
            val read = audioRecord?.read(buffer, 0, buffer.size) ?: break
            if (read <= 0) continue
            val frame = buffer.copyOf(read)
            dispatchAmplitude(frame)
            if (!muted) onFrame(frame)
        }
    }

    private fun playbackLoop() {
        while (running) {
            val data = playbackQueue.poll(100, TimeUnit.MILLISECONDS)
            if (data != null) {
                runCatching { audioTrack?.play() }
                val written = runCatching { audioTrack?.write(data, 0, data.size) }.getOrDefault(-1) ?: -1
                if (written > 0) dispatchAmplitude(data.copyOf(written))
                continue
            }
            synchronized(playbackLock) {
                if (playbackEndPending && playbackQueue.isEmpty()) {
                    val callback = playbackDrainCallback
                    playbackEndPending = false
                    playbackDrainCallback = null
                    callback?.invoke()
                }
            }
        }
    }

    private fun dispatchAmplitude(data: ByteArray) {
        if (data.size < 2) return
        var sum = 0.0
        var count = 0
        var index = 0
        while (index + 1 < data.size) {
            val sample = (data[index].toInt() and 0xff) or ((data[index + 1].toInt() and 0xff) shl 8)
            sum += sample.toDouble() * sample.toDouble()
            count++
            index += 2
        }
        if (count == 0) return
        val rms = sqrt(sum / count)
        onAmplitude((rms / 32768.0).coerceIn(0.0, 1.0).toFloat().let { abs(it) })
    }

    companion object {
        const val SAMPLE_RATE = 24000

        fun isAecReady(): Boolean {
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
    }
}
