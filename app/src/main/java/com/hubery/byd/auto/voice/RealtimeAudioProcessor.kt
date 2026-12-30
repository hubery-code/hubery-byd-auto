package com.hubery.byd.auto.voice

import java.io.ByteArrayOutputStream

internal interface RealtimeAudioProcessor : AutoCloseable {
    val captureSampleRate: Int
    val playbackSampleRate: Int
    val isSoftwareAecActive: Boolean
    val modeLabel: String

    fun feedRenderPcm16(pcm16Le: ByteArray, offset: Int = 0, length: Int = pcm16Le.size)
    fun processCapturePcm16(
        pcm16Le: ByteArray,
        offset: Int = 0,
        length: Int = pcm16Le.size,
        streamDelayMs: Int = -1
    ): ByteArray
    fun clearRenderBuffer()
    fun snapshotMetrics(): Aec3Metrics?

    companion object {
        const val MODE_WEBRTC_AEC3 = "WebRTC AEC3 已就绪"

        fun createWebRtcOrNull(
            config: RealtimeAudioConfig,
            bridge: Aec3NativeBridge = WebRtcAec3Native
        ): RealtimeAudioProcessor? {
            if (!config.preferSoftwareAec3 || !bridge.isAvailable()) return null
            val handle = bridge.create(
                captureSampleRate = config.captureSampleRate,
                playbackSampleRate = config.playbackSampleRate,
                initialDelayMs = config.initialAecDelayMs
            )
            if (handle == 0L) return null
            return WebRtcAec3Processor(
                captureSampleRate = config.captureSampleRate,
                playbackSampleRate = config.playbackSampleRate,
                initialHandle = handle,
                bridge = bridge
            )
        }
    }
}

internal class WebRtcAec3Processor internal constructor(
    override val captureSampleRate: Int,
    override val playbackSampleRate: Int,
    initialHandle: Long,
    private val bridge: Aec3NativeBridge = WebRtcAec3Native
) : RealtimeAudioProcessor {

    constructor(
        captureSampleRate: Int,
        playbackSampleRate: Int,
        initialDelayMs: Int,
        bridge: Aec3NativeBridge = WebRtcAec3Native
    ) : this(
        captureSampleRate = captureSampleRate,
        playbackSampleRate = playbackSampleRate,
        initialHandle = if (bridge.isAvailable()) {
            bridge.create(captureSampleRate, playbackSampleRate, initialDelayMs)
        } else {
            0L
        },
        bridge = bridge
    )

    override val isSoftwareAecActive: Boolean
        get() = synchronized(lock) { handle != 0L && !closed }

    override val modeLabel: String = RealtimeAudioProcessor.MODE_WEBRTC_AEC3

    private val lock = Any()
    private val renderFrameBytes = (playbackSampleRate / 100) * 2
    private val captureFrameBytes = (captureSampleRate / 100) * 2

    private var handle: Long = initialHandle
    private var closed: Boolean = false

    private val renderTailBuffer = ByteArray(renderFrameBytes)
    private var renderTailSize = 0

    private val captureTailBuffer = ByteArray(captureFrameBytes)
    private var captureTailSize = 0
    private val captureOutputScratch = ByteArray(captureFrameBytes)
    private val metricsScratch = DoubleArray(3)

    override fun feedRenderPcm16(pcm16Le: ByteArray, offset: Int, length: Int) {
        if (length <= 0 || offset < 0 || offset > pcm16Le.size) return
        val safeLength = minOf(length, pcm16Le.size - offset)
        if (safeLength <= 0) return

        synchronized(lock) {
            if (closed || handle == 0L) return
            var pos = offset
            var remaining = safeLength

            if (renderTailSize > 0) {
                val needed = renderFrameBytes - renderTailSize
                val toCopy = minOf(needed, remaining)
                System.arraycopy(pcm16Le, pos, renderTailBuffer, renderTailSize, toCopy)
                renderTailSize += toCopy
                pos += toCopy
                remaining -= toCopy
                if (renderTailSize == renderFrameBytes) {
                    bridge.analyzeRender(handle, renderTailBuffer, 0, renderFrameBytes)
                    renderTailSize = 0
                }
            }

            while (remaining >= renderFrameBytes) {
                bridge.analyzeRender(handle, pcm16Le, pos, renderFrameBytes)
                pos += renderFrameBytes
                remaining -= renderFrameBytes
            }

            if (remaining > 0) {
                System.arraycopy(pcm16Le, pos, renderTailBuffer, 0, remaining)
                renderTailSize = remaining
            }
        }
    }

    override fun processCapturePcm16(
        pcm16Le: ByteArray,
        offset: Int,
        length: Int,
        streamDelayMs: Int
    ): ByteArray {
        if (length <= 0 || offset < 0 || offset > pcm16Le.size) return EMPTY_BYTES
        val safeLength = minOf(length, pcm16Le.size - offset)
        if (safeLength <= 0) return EMPTY_BYTES

        synchronized(lock) {
            if (closed || handle == 0L) return EMPTY_BYTES
            var pos = offset
            var remaining = safeLength
            var outStream: ByteArrayOutputStream? = null

            // Fast path: exact single 10ms frame with no residual tail.
            if (captureTailSize == 0 && remaining == captureFrameBytes) {
                val ok = bridge.processCapture(
                    handle = handle,
                    inputPcm16Le = pcm16Le,
                    offsetBytes = pos,
                    lengthBytes = captureFrameBytes,
                    outputPcm16Le = captureOutputScratch,
                    delayMs = streamDelayMs
                )
                return if (ok) {
                    captureOutputScratch.copyOf(captureFrameBytes)
                } else {
                    pcm16Le.copyOfRange(pos, pos + captureFrameBytes)
                }
            }

            if (captureTailSize > 0) {
                val needed = captureFrameBytes - captureTailSize
                val toCopy = minOf(needed, remaining)
                System.arraycopy(pcm16Le, pos, captureTailBuffer, captureTailSize, toCopy)
                captureTailSize += toCopy
                pos += toCopy
                remaining -= toCopy
                if (captureTailSize == captureFrameBytes) {
                    val output = outStream ?: ByteArrayOutputStream(safeLength + captureFrameBytes).also {
                        outStream = it
                    }
                    processSingleCaptureFrame(captureTailBuffer, 0, streamDelayMs, output)
                    captureTailSize = 0
                }
            }

            while (remaining >= captureFrameBytes) {
                val output = outStream ?: ByteArrayOutputStream(safeLength).also {
                    outStream = it
                }
                processSingleCaptureFrame(pcm16Le, pos, streamDelayMs, output)
                pos += captureFrameBytes
                remaining -= captureFrameBytes
            }

            if (remaining > 0) {
                System.arraycopy(pcm16Le, pos, captureTailBuffer, 0, remaining)
                captureTailSize = remaining
            }

            return outStream?.toByteArray() ?: EMPTY_BYTES
        }
    }

    override fun clearRenderBuffer() {
        synchronized(lock) {
            renderTailSize = 0
        }
    }

    override fun snapshotMetrics(): Aec3Metrics? {
        synchronized(lock) {
            if (closed || handle == 0L) return null
            if (!bridge.getMetrics(handle, metricsScratch)) return null
            return Aec3Metrics(
                echoReturnLossDb = metricsScratch[0],
                echoReturnLossEnhancementDb = metricsScratch[1],
                delayMs = metricsScratch[2].toInt()
            )
        }
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            renderTailSize = 0
            captureTailSize = 0
            val toDestroy = handle
            handle = 0L
            if (toDestroy != 0L) {
                bridge.destroy(toDestroy)
            }
        }
    }

    private fun processSingleCaptureFrame(
        source: ByteArray,
        offset: Int,
        streamDelayMs: Int,
        out: ByteArrayOutputStream
    ) {
        val ok = bridge.processCapture(
            handle = handle,
            inputPcm16Le = source,
            offsetBytes = offset,
            lengthBytes = captureFrameBytes,
            outputPcm16Le = captureOutputScratch,
            delayMs = streamDelayMs
        )
        if (ok) {
            out.write(captureOutputScratch, 0, captureFrameBytes)
        } else {
            out.write(source, offset, captureFrameBytes)
        }
    }

    companion object {
        private val EMPTY_BYTES = ByteArray(0)
    }
}
