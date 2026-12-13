package com.hubery.byd.auto.ui.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View

/**
 * 车机空调吹风动画/示意图视图（参考 BYD DiLink 原生座椅与气流曲线）。
 */
class AcAirflowView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var isAcOn: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var isRearMode: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var windFace: Boolean = true
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var windFoot: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var windDefrost: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var isHeatingTint: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val seatPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val seatStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x5598B9D9
    }
    private val ribbonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val seatPath = Path()
    private val headRect = RectF()
    private val streamPath = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        drawSeatSilhouette(canvas, w, h)

        val streamStartX = w * 0.14f
        val streamEndX = w * 0.54f

        if (!isRearMode) {
            drawAirRibbons(
                canvas = canvas,
                startX = streamStartX,
                endX = streamEndX,
                startY = h * 0.30f,
                ctrl1Y = h * 0.27f,
                ctrl2Y = h * 0.14f,
                endY = h * 0.10f,
                active = isAcOn && windDefrost
            )
        }

        drawAirRibbons(
            canvas = canvas,
            startX = streamStartX,
            endX = streamEndX + w * 0.03f,
            startY = h * 0.50f,
            ctrl1Y = h * 0.49f,
            ctrl2Y = h * 0.48f,
            endY = h * 0.47f,
            active = isAcOn && windFace
        )

        drawAirRibbons(
            canvas = canvas,
            startX = streamStartX,
            endX = streamEndX - w * 0.02f,
            startY = h * 0.70f,
            ctrl1Y = h * 0.72f,
            ctrl2Y = h * 0.79f,
            endY = h * 0.81f,
            active = isAcOn && windFoot
        )
    }

    private fun drawSeatSilhouette(canvas: Canvas, w: Float, h: Float) {
        val seatLeft = w * 0.52f
        val seatRight = w * 0.90f
        val seatTop = h * 0.20f
        val seatBottom = h * 0.86f

        seatPaint.shader = LinearGradient(
            seatLeft,
            seatTop,
            seatRight,
            seatBottom,
            intArrayOf(0xFF4AA8FF.toInt(), 0xFF2166B8.toInt(), 0xFF17447D.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )

        // 头枕
        val headW = w * 0.075f
        val headH = h * 0.115f
        val headCx = w * 0.835f
        val headCy = h * 0.255f
        headRect.set(headCx - headW * 0.5f, headCy - headH * 0.5f, headCx + headW * 0.5f, headCy + headH * 0.5f)
        canvas.save()
        canvas.rotate(16f, headCx, headCy)
        canvas.drawRoundRect(headRect, headW * 0.45f, headW * 0.45f, seatPaint)
        seatStrokePaint.strokeWidth = 1.5f
        canvas.drawRoundRect(headRect, headW * 0.45f, headW * 0.45f, seatStrokePaint)
        canvas.restore()

        // 座椅靠背 + 座垫一体化剪影
        seatPath.reset()
        seatPath.moveTo(w * 0.76f, h * 0.36f)
        seatPath.cubicTo(
            w * 0.84f, h * 0.33f,
            w * 0.86f, h * 0.43f,
            w * 0.80f, h * 0.59f
        )
        seatPath.cubicTo(
            w * 0.76f, h * 0.69f,
            w * 0.69f, h * 0.71f,
            w * 0.61f, h * 0.72f
        )
        seatPath.cubicTo(
            w * 0.56f, h * 0.73f,
            w * 0.51f, h * 0.79f,
            w * 0.47f, h * 0.84f
        )
        seatPath.cubicTo(
            w * 0.44f, h * 0.86f,
            w * 0.39f, h * 0.84f,
            w * 0.42f, h * 0.80f
        )
        seatPath.cubicTo(
            w * 0.48f, h * 0.70f,
            w * 0.53f, h * 0.64f,
            w * 0.61f, h * 0.63f
        )
        seatPath.cubicTo(
            w * 0.67f, h * 0.62f,
            w * 0.70f, h * 0.57f,
            w * 0.73f, h * 0.46f
        )
        seatPath.cubicTo(
            w * 0.74f, h * 0.40f,
            w * 0.74f, h * 0.37f,
            w * 0.76f, h * 0.36f
        )
        seatPath.close()

        canvas.drawPath(seatPath, seatPaint)
        canvas.drawPath(seatPath, seatStrokePaint)
    }

    private fun drawAirRibbons(
        canvas: Canvas,
        startX: Float,
        endX: Float,
        startY: Float,
        ctrl1Y: Float,
        ctrl2Y: Float,
        endY: Float,
        active: Boolean
    ) {
        val density = resources.displayMetrics.density
        val offsets = floatArrayOf(-8f * density, -3f * density, 2f * density, 7f * density)
        val alphas = if (active) intArrayOf(120, 220, 200, 110) else intArrayOf(28, 40, 36, 24)
        val baseColor = when {
            !active -> 0x008BA2BA
            isHeatingTint -> 0x00FF944D
            else -> 0x003EA6FF
        }
        val tipColor = when {
            !active -> 0x008BA2BA
            isHeatingTint -> 0x00FFCA80
            else -> 0x007CE0FF
        }

        val ctrl1X = startX + (endX - startX) * 0.36f
        val ctrl2X = startX + (endX - startX) * 0.72f

        for (i in offsets.indices) {
            val dy = offsets[i]
            val alpha = alphas[i]
            streamPath.reset()
            streamPath.moveTo(startX, startY + dy * 0.45f)
            streamPath.cubicTo(
                ctrl1X, ctrl1Y + dy * 0.75f,
                ctrl2X, ctrl2Y + dy,
                endX, endY + dy * 1.15f
            )
            ribbonPaint.strokeWidth = (if (i == 1 || i == 2) 2.2f else 1.5f) * density
            ribbonPaint.shader = LinearGradient(
                startX,
                startY,
                endX,
                endY,
                (alpha shl 24) or baseColor,
                ((alpha / 3) shl 24) or tipColor,
                Shader.TileMode.CLAMP
            )
            canvas.drawPath(streamPath, ribbonPaint)
        }
    }
}
