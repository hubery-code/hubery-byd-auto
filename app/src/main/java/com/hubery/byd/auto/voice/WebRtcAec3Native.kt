package com.hubery.byd.auto.voice

data class Aec3Metrics(
    val echoReturnLossDb: Double,
    val echoReturnLossEnhancementDb: Double,
    val delayMs: Int
)

internal interface Aec3NativeBridge {
    fun isAvailable(): Boolean
    fun create(captureSampleRate: Int, playbackSampleRate: Int, initialDelayMs: Int): Long
    fun destroy(handle: Long)
    fun analyzeRender(handle: Long, pcm16Le: ByteArray, offsetBytes: Int, lengthBytes: Int): Boolean
    fun processCapture(
        handle: Long,
        inputPcm16Le: ByteArray,
        offsetBytes: Int,
        lengthBytes: Int,
        outputPcm16Le: ByteArray,
        delayMs: Int
    ): Boolean
    fun getMetrics(handle: Long, outMetrics: DoubleArray): Boolean
}

object WebRtcAec3Native : Aec3NativeBridge {
    private const val LIB_NAME = "hubery_webrtc_aec3"

    @Volatile
    private var loadAttempted = false

    @Volatile
    private var loaded = false

    @Volatile
    private var lastLoadError: String? = null

    private fun ensureLoaded(): Boolean {
        if (loadAttempted) return loaded
        synchronized(this) {
            if (loadAttempted) return loaded
            loadAttempted = true
            try {
                System.loadLibrary(LIB_NAME)
                loaded = true
                lastLoadError = null
            } catch (error: Throwable) {
                loaded = false
                lastLoadError = error.message ?: error.javaClass.simpleName
            }
            return loaded
        }
    }

    override fun isAvailable(): Boolean = ensureLoaded()

    fun loadError(): String? {
        ensureLoaded()
        return lastLoadError
    }

    override fun create(captureSampleRate: Int, playbackSampleRate: Int, initialDelayMs: Int): Long {
        if (!ensureLoaded()) return 0L
        return nativeCreate(captureSampleRate, playbackSampleRate, initialDelayMs)
    }

    override fun destroy(handle: Long) {
        if (handle == 0L || !loaded) return
        nativeDestroy(handle)
    }

    override fun analyzeRender(
        handle: Long,
        pcm16Le: ByteArray,
        offsetBytes: Int,
        lengthBytes: Int
    ): Boolean {
        if (handle == 0L || !loaded) return false
        return nativeAnalyzeRender(handle, pcm16Le, offsetBytes, lengthBytes)
    }

    override fun processCapture(
        handle: Long,
        inputPcm16Le: ByteArray,
        offsetBytes: Int,
        lengthBytes: Int,
        outputPcm16Le: ByteArray,
        delayMs: Int
    ): Boolean {
        if (handle == 0L || !loaded) return false
        return nativeProcessCapture(handle, inputPcm16Le, offsetBytes, lengthBytes, outputPcm16Le, delayMs)
    }

    override fun getMetrics(handle: Long, outMetrics: DoubleArray): Boolean {
        if (handle == 0L || !loaded || outMetrics.size < 3) return false
        return nativeGetMetrics(handle, outMetrics)
    }

    private external fun nativeCreate(
        captureSampleRate: Int,
        playbackSampleRate: Int,
        initialDelayMs: Int
    ): Long

    private external fun nativeDestroy(handle: Long)

    private external fun nativeAnalyzeRender(
        handle: Long,
        pcm16Le: ByteArray,
        offsetBytes: Int,
        lengthBytes: Int
    ): Boolean

    private external fun nativeProcessCapture(
        handle: Long,
        inputPcm16Le: ByteArray,
        offsetBytes: Int,
        lengthBytes: Int,
        outputPcm16Le: ByteArray,
        delayMs: Int
    ): Boolean

    private external fun nativeGetMetrics(handle: Long, outMetrics: DoubleArray): Boolean
}
