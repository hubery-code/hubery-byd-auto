package com.hubery.byd.auto.voice

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RealtimeAudioProcessorTest {

    private class FakeAec3NativeBridge(
        private val available: Boolean = true,
        private val createHandle: Long = 101L
    ) : Aec3NativeBridge {
        var createdCount = 0
        var destroyedCount = 0
        var lastCaptureRate = 0
        var lastPlaybackRate = 0
        var lastInitialDelayMs = 0
        var lastDestroyHandle = 0L
        var lastDelayMsPassed = -999
        val renderFrames = mutableListOf<ByteArray>()
        val captureFrames = mutableListOf<ByteArray>()
        var metricsValues: DoubleArray = doubleArrayOf(12.5, 18.25, 96.0)
        var metricsOk = true
        var processCaptureOk = true

        override fun isAvailable(): Boolean = available

        override fun create(captureSampleRate: Int, playbackSampleRate: Int, initialDelayMs: Int): Long {
            createdCount++
            lastCaptureRate = captureSampleRate
            lastPlaybackRate = playbackSampleRate
            lastInitialDelayMs = initialDelayMs
            return createHandle
        }

        override fun destroy(handle: Long) {
            destroyedCount++
            lastDestroyHandle = handle
        }

        override fun analyzeRender(
            handle: Long,
            pcm16Le: ByteArray,
            offsetBytes: Int,
            lengthBytes: Int
        ): Boolean {
            renderFrames.add(pcm16Le.copyOfRange(offsetBytes, offsetBytes + lengthBytes))
            return true
        }

        override fun processCapture(
            handle: Long,
            inputPcm16Le: ByteArray,
            offsetBytes: Int,
            lengthBytes: Int,
            outputPcm16Le: ByteArray,
            delayMs: Int
        ): Boolean {
            lastDelayMsPassed = delayMs
            val slice = inputPcm16Le.copyOfRange(offsetBytes, offsetBytes + lengthBytes)
            captureFrames.add(slice)
            if (!processCaptureOk) return false
            for (i in 0 until lengthBytes) {
                outputPcm16Le[i] = (inputPcm16Le[offsetBytes + i].toInt() xor 0x01).toByte()
            }
            return true
        }

        override fun getMetrics(handle: Long, outMetrics: DoubleArray): Boolean {
            if (!metricsOk || outMetrics.size < 3) return false
            outMetrics[0] = metricsValues[0]
            outMetrics[1] = metricsValues[1]
            outMetrics[2] = metricsValues[2]
            return true
        }
    }

    @Test
    fun `config presets expose expected frame byte sizes`() {
        assertEquals(480, RealtimeAudioConfig.STEPFUN_24K.capture10msFrameBytes)
        assertEquals(480, RealtimeAudioConfig.STEPFUN_24K.playback10msFrameBytes)
        assertEquals(1920, RealtimeAudioConfig.STEPFUN_24K.uplinkFrameBytes)
        assertEquals(960, RealtimeAudioConfig.STEPFUN_24K.playbackChunkBytes)

        assertEquals(320, RealtimeAudioConfig.QWEN_OMNI_16K_24K.capture10msFrameBytes)
        assertEquals(480, RealtimeAudioConfig.QWEN_OMNI_16K_24K.playback10msFrameBytes)
        assertEquals(1280, RealtimeAudioConfig.QWEN_OMNI_16K_24K.uplinkFrameBytes)
        assertEquals(960, RealtimeAudioConfig.QWEN_OMNI_16K_24K.playbackChunkBytes)

        assertEquals(320, RealtimeAudioConfig.GLM_REALTIME_16K_24K.capture10msFrameBytes)
        assertEquals(480, RealtimeAudioConfig.GLM_REALTIME_16K_24K.playback10msFrameBytes)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `config rejects invalid sample rate`() {
        RealtimeAudioConfig(captureSampleRate = 22050)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `config rejects non-10ms uplink frame duration`() {
        RealtimeAudioConfig(uplinkFrameDurationMs = 25)
    }

    @Test
    fun `processor chunks arbitrary render and capture slices strictly into 10ms frames`() {
        val bridge = FakeAec3NativeBridge()
        val processor = RealtimeAudioProcessor.createWebRtcOrNull(RealtimeAudioConfig.STEPFUN_24K, bridge)
        assertNotNull(processor)
        processor!!

        // Render: feed 5ms (240B), then 15ms (720B), then 40ms (1920B), total 60ms = 6 frames of 480B.
        val renderSeq = ByteArray(2880) { (it % 127).toByte() }
        processor.feedRenderPcm16(renderSeq, 0, 240)
        assertEquals(0, bridge.renderFrames.size)
        processor.feedRenderPcm16(renderSeq, 240, 720)
        assertEquals(2, bridge.renderFrames.size)
        processor.feedRenderPcm16(renderSeq, 960, 1920)
        assertEquals(6, bridge.renderFrames.size)
        bridge.renderFrames.forEachIndexed { idx, frame ->
            assertEquals(480, frame.size)
            assertArrayEquals(renderSeq.copyOfRange(idx * 480, (idx + 1) * 480), frame)
        }

        // Capture: feed 5ms (240B) -> empty, then 20ms (960B) -> 2 frames, then 15ms (720B) -> 2 frames.
        val capSeq = ByteArray(1920) { ((it * 3) % 127).toByte() }
        assertEquals(0, processor.processCapturePcm16(capSeq, 0, 240, streamDelayMs = 80).size)
        val out1 = processor.processCapturePcm16(capSeq, 240, 960, streamDelayMs = 85)
        assertEquals(960, out1.size)
        val out2 = processor.processCapturePcm16(capSeq, 1200, 720, streamDelayMs = 90)
        assertEquals(960, out2.size)
        assertEquals(4, bridge.captureFrames.size)
        assertEquals(90, bridge.lastDelayMsPassed)
        bridge.captureFrames.forEachIndexed { idx, frame ->
            assertEquals(480, frame.size)
            assertArrayEquals(capSeq.copyOfRange(idx * 480, (idx + 1) * 480), frame)
        }
        val combinedOut = out1 + out2
        for (i in capSeq.indices) {
            assertEquals((capSeq[i].toInt() xor 0x01).toByte(), combinedOut[i])
        }

        processor.close()
    }

    @Test
    fun `processor supports asymmetric sample rates independently`() {
        val bridge = FakeAec3NativeBridge()
        val processor = RealtimeAudioProcessor.createWebRtcOrNull(RealtimeAudioConfig.QWEN_OMNI_16K_24K, bridge)
        assertNotNull(processor)
        processor!!

        assertEquals(16000, bridge.lastCaptureRate)
        assertEquals(24000, bridge.lastPlaybackRate)

        processor.feedRenderPcm16(ByteArray(960)) // 20ms @ 24kHz = 2 frames of 480B
        assertEquals(2, bridge.renderFrames.size)
        assertEquals(480, bridge.renderFrames[0].size)

        val processed = processor.processCapturePcm16(ByteArray(640), streamDelayMs = 60) // 20ms @ 16kHz = 2 frames of 320B
        assertEquals(640, processed.size)
        assertEquals(2, bridge.captureFrames.size)
        assertEquals(320, bridge.captureFrames[0].size)

        processor.close()
    }

    @Test
    fun `clearRenderBuffer drops half-frame residual so next playback does not shift`() {
        val bridge = FakeAec3NativeBridge()
        val processor = RealtimeAudioProcessor.createWebRtcOrNull(RealtimeAudioConfig.STEPFUN_24K, bridge)!!

        val staleHalf = ByteArray(240) { 0x55 }
        processor.feedRenderPcm16(staleHalf)
        assertEquals(0, bridge.renderFrames.size)

        processor.clearRenderBuffer()

        val freshFrame = ByteArray(480) { 0x11 }
        processor.feedRenderPcm16(freshFrame)
        assertEquals(1, bridge.renderFrames.size)
        assertArrayEquals(freshFrame, bridge.renderFrames[0])

        processor.close()
    }

    @Test
    fun `snapshotMetrics parses values and close is idempotent`() {
        val bridge = FakeAec3NativeBridge()
        val processor = RealtimeAudioProcessor.createWebRtcOrNull(RealtimeAudioConfig.STEPFUN_24K, bridge)!!

        val metrics = processor.snapshotMetrics()
        assertNotNull(metrics)
        assertEquals(12.5, metrics!!.echoReturnLossDb, 0.001)
        assertEquals(18.25, metrics.echoReturnLossEnhancementDb, 0.001)
        assertEquals(96, metrics.delayMs)

        processor.close()
        processor.close()
        assertEquals(1, bridge.destroyedCount)
        assertEquals(101L, bridge.lastDestroyHandle)
        assertFalse(processor.isSoftwareAecActive)
        assertNull(processor.snapshotMetrics())
    }

    @Test
    fun `createWebRtcOrNull returns null when disabled or native unavailable`() {
        val bridge = FakeAec3NativeBridge(available = false)
        assertNull(RealtimeAudioProcessor.createWebRtcOrNull(RealtimeAudioConfig.STEPFUN_24K, bridge))
        assertEquals(0, bridge.createdCount)

        val availableBridge = FakeAec3NativeBridge(available = true)
        val disabledCfg = RealtimeAudioConfig(preferSoftwareAec3 = false)
        assertNull(RealtimeAudioProcessor.createWebRtcOrNull(disabledCfg, availableBridge))
        assertEquals(0, availableBridge.createdCount)
    }

    @Test
    fun `shouldGateCapture disables gating when software AEC3 is active`() {
        assertFalse(
            PcmAudioIo.shouldGateCapture(
                softwareAecActive = true,
                playbackGated = true,
                queueEmpty = false,
                nowElapsedMs = 100L,
                holdoffUntilMs = 5000L
            )
        )
        assertTrue(
            PcmAudioIo.shouldGateCapture(
                softwareAecActive = false,
                playbackGated = true,
                queueEmpty = true,
                nowElapsedMs = 2000L,
                holdoffUntilMs = 1000L
            )
        )
        assertFalse(
            PcmAudioIo.shouldGateCapture(
                softwareAecActive = false,
                playbackGated = false,
                queueEmpty = true,
                nowElapsedMs = 2000L,
                holdoffUntilMs = 1000L
            )
        )
    }

    @Test
    fun `isSoftwareAecConverged requires valid ERL and minimum ERLE`() {
        assertFalse(PcmAudioIo.isSoftwareAecConverged(null))
        assertFalse(PcmAudioIo.isSoftwareAecConverged(Aec3Metrics(-30.0, 0.2, 0)))
        assertFalse(PcmAudioIo.isSoftwareAecConverged(Aec3Metrics(-30.0, 8.0, 120)))
        assertFalse(PcmAudioIo.isSoftwareAecConverged(Aec3Metrics(-12.0, 2.9, 120)))
        assertTrue(PcmAudioIo.isSoftwareAecConverged(Aec3Metrics(-12.0, 3.0, 120)))
        assertTrue(PcmAudioIo.isSoftwareAecConverged(Aec3Metrics(6.5, 14.2, 120)))
    }

    @Test
    fun `shouldGateCaptureWithConvergence protects against unconverged echo while allowing barge in`() {
        // Idle playback -> never gated when software AEC active.
        assertFalse(
            PcmAudioIo.shouldGateCaptureWithConvergence(
                softwareAecActive = true,
                softwareAecConverged = false,
                playbackActive = false,
                playbackGated = false,
                queueEmpty = true,
                nowElapsedMs = 2000L,
                holdoffUntilMs = 1000L,
                captureRms = 0.01f,
                renderRms = 0f
            )
        )
        // Converged AEC3 during playback -> full duplex open.
        assertFalse(
            PcmAudioIo.shouldGateCaptureWithConvergence(
                softwareAecActive = true,
                softwareAecConverged = true,
                playbackActive = true,
                playbackGated = true,
                queueEmpty = false,
                nowElapsedMs = 100L,
                holdoffUntilMs = 5000L,
                captureRms = 0.01f,
                renderRms = 0.2f
            )
        )
        // Unconverged AEC3 during playback with echo-level capture -> suppressed.
        assertTrue(
            PcmAudioIo.shouldGateCaptureWithConvergence(
                softwareAecActive = true,
                softwareAecConverged = false,
                playbackActive = true,
                playbackGated = true,
                queueEmpty = false,
                nowElapsedMs = 100L,
                holdoffUntilMs = 5000L,
                captureRms = 0.05f,
                renderRms = 0.2f
            )
        )
        // Unconverged AEC3 during playback with strong near-end barge-in -> allowed.
        assertFalse(
            PcmAudioIo.shouldGateCaptureWithConvergence(
                softwareAecActive = true,
                softwareAecConverged = false,
                playbackActive = true,
                playbackGated = true,
                queueEmpty = false,
                nowElapsedMs = 100L,
                holdoffUntilMs = 5000L,
                captureRms = 0.22f,
                renderRms = 0.2f
            )
        )
        // Unconverged AEC3 during active barge-in hold -> kept open across volume dip.
        assertFalse(
            PcmAudioIo.shouldGateCaptureWithConvergence(
                softwareAecActive = true,
                softwareAecConverged = false,
                playbackActive = true,
                playbackGated = true,
                queueEmpty = false,
                nowElapsedMs = 100L,
                holdoffUntilMs = 5000L,
                captureRms = 0.02f,
                renderRms = 0.2f,
                bargeInHoldActive = true
            )
        )
        // Fallback non-software AEC obeys standard half-duplex gate.
        assertTrue(
            PcmAudioIo.shouldGateCaptureWithConvergence(
                softwareAecActive = false,
                softwareAecConverged = true,
                playbackActive = false,
                playbackGated = true,
                queueEmpty = true,
                nowElapsedMs = 2000L,
                holdoffUntilMs = 1000L,
                captureRms = 0.5f,
                renderRms = 0.1f
            )
        )
    }

    @Test
    fun `WebRtcAec3Native isAvailable fails safely on JVM`() {
        assertFalse(WebRtcAec3Native.isAvailable())
        assertNotNull(WebRtcAec3Native.loadError())
    }
}
