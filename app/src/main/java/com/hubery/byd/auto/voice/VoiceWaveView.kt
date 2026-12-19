package com.hubery.byd.auto.voice

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

/**
 * Full-width, borderless bottom-edge glowing audio waveform supporting 3 selectable styles:
 * - AURORA_RIBBON (Option A): Layered flowing sine ribbons (cyan -> indigo -> magenta)
 * - SPECTRUM_BARS (Option B): Rounded vertical glowing equalizer bars (cyan -> mint -> sky blue)
 * - NEON_HORIZON  (Option C): Ultra-slim pearlescent aurora edge-glow ribbon
 */
class VoiceWaveView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private data class WaveLayer(
        val frequency: Float,
        val speed: Float,
        val phaseOffset: Float,
        val ampScale: Float,
        val strokeWidthDp: Float,
        val alpha: Int
    )

    private val auroraLayers = listOf(
        WaveLayer(frequency = 2.6f, speed = 1.0f, phaseOffset = 0.0f, ampScale = 1.00f, strokeWidthDp = 3.2f, alpha = 238),
        WaveLayer(frequency = 3.8f, speed = 1.35f, phaseOffset = 1.4f, ampScale = 0.78f, strokeWidthDp = 2.4f, alpha = 192),
        WaveLayer(frequency = 5.1f, speed = 1.75f, phaseOffset = 2.7f, ampScale = 0.56f, strokeWidthDp = 1.9f, alpha = 158),
        WaveLayer(frequency = 1.9f, speed = 0.72f, phaseOffset = 4.1f, ampScale = 0.85f, strokeWidthDp = 2.1f, alpha = 122)
    )

    private val density = resources.displayMetrics.density
    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillRibbonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val wavePath = Path()
    private val ribbonPath = Path()

    private var phase = 0f
    private var targetAmplitude = 0.20f
    private var displayedAmplitude = 0.20f
    private var state: VoiceSessionState = VoiceSessionState.LISTENING
    private var waveStyle: VoiceWaveStyle = VoiceWaveStyle.AURORA_RIBBON
    private var previewMode: Boolean = false

    private var lastGradientWidth = 0
    private var lastGradientHeight = 0
    private var lastPaletteState: VoiceSessionState? = null
    private var lastPaletteStyle: VoiceWaveStyle? = null
    private var frameAnimator: ValueAnimator? = null
    private var lastFrameNanos = 0L

    fun setWaveStyle(newStyle: VoiceWaveStyle) {
        if (waveStyle == newStyle) return
        waveStyle = newStyle
        lastPaletteStyle = null
        invalidate()
    }

    fun setPreviewMode(enabled: Boolean) {
        previewMode = enabled
        if (enabled) {
            targetAmplitude = 0.62f
            displayedAmplitude = 0.62f
        }
        invalidate()
    }

    fun setSessionState(newState: VoiceSessionState) {
        if (state == newState) return
        state = newState
        lastPaletteState = null
        targetAmplitude = when (newState) {
            VoiceSessionState.CONNECTING -> 0.22f
            VoiceSessionState.LISTENING -> 0.24f
            VoiceSessionState.TOOL_EXECUTING -> 0.38f
            VoiceSessionState.SPEAKING -> 0.46f
            VoiceSessionState.ERROR -> 0.14f
            VoiceSessionState.IDLE -> 0.08f
        }
        invalidate()
    }

    fun setAmplitude(level: Float) {
        val clamped = level.coerceIn(0f, 1f)
        val floor = when (state) {
            VoiceSessionState.SPEAKING -> 0.26f
            VoiceSessionState.LISTENING -> 0.18f
            VoiceSessionState.TOOL_EXECUTING -> 0.30f
            VoiceSessionState.CONNECTING -> 0.16f
            else -> 0.08f
        }
        targetAmplitude = floor + clamped * (1f - floor)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startAnimation()
    }

    override fun onDetachedFromWindow() {
        stopAnimation()
        super.onDetachedFromWindow()
    }

    private fun startAnimation() {
        if (frameAnimator != null) return
        lastFrameNanos = System.nanoTime()
        frameAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val now = System.nanoTime()
                val dt = ((now - lastFrameNanos) / 1_000_000_000f).coerceIn(0.005f, 0.05f)
                lastFrameNanos = now

                val speedFactor = when (state) {
                    VoiceSessionState.SPEAKING -> 3.9f
                    VoiceSessionState.TOOL_EXECUTING -> 3.2f
                    VoiceSessionState.LISTENING -> 2.4f
                    VoiceSessionState.CONNECTING -> 1.9f
                    VoiceSessionState.ERROR -> 1.0f
                    VoiceSessionState.IDLE -> 1.2f
                }
                phase += dt * speedFactor

                if (previewMode) {
                    val pulse = 0.56f + 0.16f * sin(phase * 1.15f)
                    displayedAmplitude += (pulse - displayedAmplitude) * 0.16f
                } else {
                    val lerpRate = if (targetAmplitude > displayedAmplitude) 0.26f else 0.09f
                    displayedAmplitude += (targetAmplitude - displayedAmplitude) * lerpRate
                    val decayTarget = when (state) {
                        VoiceSessionState.SPEAKING -> 0.26f
                        VoiceSessionState.LISTENING -> 0.18f
                        VoiceSessionState.TOOL_EXECUTING -> 0.30f
                        VoiceSessionState.CONNECTING -> 0.18f
                        else -> 0.09f
                    }
                    targetAmplitude += (decayTarget - targetAmplitude) * 0.04f
                }

                invalidate()
            }
            start()
        }
    }

    private fun stopAnimation() {
        frameAnimator?.cancel()
        frameAnimator = null
    }

    private fun ensureShaders(w: Int, h: Int) {
        if (w == lastGradientWidth &&
            h == lastGradientHeight &&
            lastPaletteState == state &&
            lastPaletteStyle == waveStyle
        ) return

        lastGradientWidth = w
        lastGradientHeight = h
        lastPaletteState = state
        lastPaletteStyle = waveStyle

        val colors = when {
            state == VoiceSessionState.ERROR -> intArrayOf(
                Color.parseColor("#00F59E0B"),
                Color.parseColor("#FFF59E0B"),
                Color.parseColor("#FFF05A66"),
                Color.parseColor("#FFF59E0B"),
                Color.parseColor("#00F59E0B")
            )
            waveStyle == VoiceWaveStyle.SPECTRUM_BARS -> if (state == VoiceSessionState.SPEAKING) {
                intArrayOf(
                    Color.parseColor("#0022D3EE"),
                    Color.parseColor("#FF2FD4A4"),
                    Color.parseColor("#FF38BDF8"),
                    Color.parseColor("#FF2FD4A4"),
                    Color.parseColor("#0022D3EE")
                )
            } else {
                intArrayOf(
                    Color.parseColor("#0038BDF8"),
                    Color.parseColor("#FF22D3EE"),
                    Color.parseColor("#FF2FD4A4"),
                    Color.parseColor("#FF38BDF8"),
                    Color.parseColor("#0038BDF8")
                )
            }
            waveStyle == VoiceWaveStyle.NEON_HORIZON -> intArrayOf(
                Color.parseColor("#0038BDF8"),
                Color.parseColor("#FF38BDF8"),
                Color.parseColor("#FFA78BFA"),
                Color.parseColor("#FFFB7185"),
                Color.parseColor("#FF34D399"),
                Color.parseColor("#0034D399")
            )
            state == VoiceSessionState.SPEAKING -> intArrayOf(
                Color.parseColor("#0022D3EE"),
                Color.parseColor("#FF22D3EE"),
                Color.parseColor("#FF2FD4A4"),
                Color.parseColor("#FF38BDF8"),
                Color.parseColor("#0038BDF8")
            )
            else -> intArrayOf(
                Color.parseColor("#0038BDF8"),
                Color.parseColor("#FF38BDF8"),
                Color.parseColor("#FF818CF8"),
                Color.parseColor("#FFF472B6"),
                Color.parseColor("#00F472B6")
            )
        }
        val positions = if (colors.size == 6) {
            floatArrayOf(0f, 0.14f, 0.36f, 0.62f, 0.84f, 1f)
        } else {
            floatArrayOf(0f, 0.16f, 0.5f, 0.84f, 1f)
        }
        val strokeShader = LinearGradient(0f, 0f, w.toFloat(), 0f, colors, positions, Shader.TileMode.CLAMP)
        linePaint.shader = strokeShader
        glowPaint.shader = strokeShader

        val auraMidColor = when {
            state == VoiceSessionState.ERROR -> Color.parseColor("#3DF05A66")
            waveStyle == VoiceWaveStyle.SPECTRUM_BARS -> Color.parseColor("#472FD4A4")
            waveStyle == VoiceWaveStyle.NEON_HORIZON -> Color.parseColor("#528B5CF6")
            state == VoiceSessionState.SPEAKING -> Color.parseColor("#4D2FD4A4")
            else -> Color.parseColor("#4D6366F1")
        }
        auraPaint.shader = LinearGradient(
            0f,
            0f,
            0f,
            h.toFloat(),
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, auraMidColor),
            floatArrayOf(0f, if (waveStyle == VoiceWaveStyle.NEON_HORIZON) 0.48f else 0.32f, 1f),
            Shader.TileMode.CLAMP
        )

        val ribbonBaseColor = when {
            state == VoiceSessionState.ERROR -> Color.parseColor("#2EF05A66")
            waveStyle == VoiceWaveStyle.NEON_HORIZON -> Color.parseColor("#40A78BFA")
            state == VoiceSessionState.SPEAKING -> Color.parseColor("#382FD4A4")
            else -> Color.parseColor("#3838BDF8")
        }
        fillRibbonPaint.shader = LinearGradient(
            0f,
            h * 0.18f,
            0f,
            h.toFloat(),
            intArrayOf(Color.TRANSPARENT, ribbonBaseColor),
            null,
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return

        ensureShaders(w, h)
        when (waveStyle) {
            VoiceWaveStyle.AURORA_RIBBON -> drawAuroraRibbon(canvas, w, h)
            VoiceWaveStyle.SPECTRUM_BARS -> drawSpectrumBars(canvas, w, h)
            VoiceWaveStyle.NEON_HORIZON -> drawNeonHorizon(canvas, w, h)
        }
    }

    private fun drawAuroraRibbon(canvas: Canvas, w: Int, h: Int) {
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), auraPaint)

        val baseY = h - 6f * density
        val maxLift = (h - 16f * density).coerceAtLeast(16f * density)
        val breath = 0.90f + 0.10f * sin(phase * 0.9f)
        val amp = (displayedAmplitude * breath).coerceIn(0.06f, 1f)
        val steps = 110
        val wf = w.toFloat()

        val primary = auroraLayers[0]
        ribbonPath.reset()
        ribbonPath.moveTo(0f, h.toFloat())
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val x = t * wf
            val env = sin(t * PI).pow(1.4).toFloat()
            val y = baseY - (
                (sin(t * primary.frequency * 2f * PI + phase * primary.speed) * 0.5 + 0.5).toFloat() *
                    maxLift * amp * env
                )
            ribbonPath.lineTo(x, y)
        }
        ribbonPath.lineTo(wf, h.toFloat())
        ribbonPath.close()
        canvas.drawPath(ribbonPath, fillRibbonPaint)

        for (layer in auroraLayers) {
            wavePath.reset()
            for (i in 0..steps) {
                val t = i.toFloat() / steps
                val x = t * wf
                val env = sin(t * PI).pow(1.5).toFloat()
                val s = sin(t * layer.frequency * 2f * PI + phase * layer.speed + layer.phaseOffset).toFloat()
                val waveHeight = (s * 0.52f + 0.48f) * maxLift * amp * layer.ampScale * env
                val y = baseY - waveHeight
                if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
            }

            glowPaint.strokeWidth = layer.strokeWidthDp * 3.2f * density
            glowPaint.alpha = (layer.alpha * 0.24f).toInt().coerceIn(0, 255)
            canvas.drawPath(wavePath, glowPaint)

            linePaint.strokeWidth = layer.strokeWidthDp * density
            linePaint.alpha = layer.alpha
            canvas.drawPath(wavePath, linePaint)
        }
    }

    private fun drawSpectrumBars(canvas: Canvas, w: Int, h: Int) {
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), auraPaint)

        val wf = w.toFloat()
        val barCount = (w / (10f * density)).toInt().coerceIn(36, 78)
        val gap = wf / (barCount + 1)
        val baseY = h - 8f * density
        val maxBarHeight = (h - 18f * density).coerceAtLeast(18f * density)
        val coreStroke = (gap * 0.36f).coerceIn(2.2f * density, 4.4f * density)
        val glowStroke = coreStroke * 2.5f
        val minDot = 2.6f * density
        val amp = displayedAmplitude.coerceIn(0.08f, 1f)

        linePaint.strokeWidth = coreStroke
        glowPaint.strokeWidth = glowStroke

        for (i in 1..barCount) {
            val t = i.toFloat() / (barCount + 1)
            val x = i * gap
            val env = sin(t * PI).pow(1.45).toFloat()
            val h1 = abs(sin(t * 14f + phase * 1.9f)).toFloat()
            val h2 = abs(sin(t * 27f - phase * 1.3f + 0.8f)).toFloat()
            val energy = (0.35f + 0.65f * (h1 * 0.62f + h2 * 0.38f))
            val barHeight = (minDot + maxBarHeight * amp * env * energy).coerceAtMost(maxBarHeight)
            val topY = baseY - barHeight
            val barAlpha = (90 + 165 * env).toInt().coerceIn(70, 255)

            glowPaint.alpha = (barAlpha * 0.25f).toInt().coerceIn(0, 255)
            canvas.drawLine(x, baseY, x, topY, glowPaint)

            linePaint.alpha = barAlpha
            canvas.drawLine(x, baseY, x, topY, linePaint)
        }
    }

    private fun drawNeonHorizon(canvas: Canvas, w: Int, h: Int) {
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), auraPaint)

        val wf = w.toFloat()
        val baseY = h - 4f * density
        val maxLift = (h * 0.42f).coerceAtLeast(14f * density)
        val amp = displayedAmplitude.coerceIn(0.08f, 1f)
        val steps = 110

        // Soft diffused edge silhouette
        ribbonPath.reset()
        ribbonPath.moveTo(0f, h.toFloat())
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val x = t * wf
            val env = sin(t * PI).pow(1.25).toFloat()
            val crest = (sin(t * 2.2f * 2f * PI + phase * 1.15f) * 0.5 + 0.5).toFloat()
            val y = baseY - (2f * density + crest * maxLift * amp * env)
            ribbonPath.lineTo(x, y)
        }
        ribbonPath.lineTo(wf, h.toFloat())
        ribbonPath.close()
        canvas.drawPath(ribbonPath, fillRibbonPaint)

        // Two ultra-slim luminous horizon ribbons
        for (idx in 0..1) {
            val freq = if (idx == 0) 2.1f else 3.1f
            val speed = if (idx == 0) 1.05f else -1.35f
            val offset = if (idx == 0) 0f else 1.8f
            val scale = if (idx == 0) 1.0f else 0.65f
            wavePath.reset()
            for (i in 0..steps) {
                val t = i.toFloat() / steps
                val x = t * wf
                val env = sin(t * PI).pow(1.35).toFloat()
                val s = (sin(t * freq * 2f * PI + phase * speed + offset) * 0.5 + 0.5).toFloat()
                val y = baseY - (1.8f * density + s * maxLift * amp * scale * env)
                if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
            }
            glowPaint.strokeWidth = (if (idx == 0) 10f else 6.5f) * density
            glowPaint.alpha = if (idx == 0) 92 else 62
            canvas.drawPath(wavePath, glowPaint)

            linePaint.strokeWidth = (if (idx == 0) 2.8f else 1.9f) * density
            linePaint.alpha = if (idx == 0) 245 else 185
            canvas.drawPath(wavePath, linePaint)
        }
    }
}
