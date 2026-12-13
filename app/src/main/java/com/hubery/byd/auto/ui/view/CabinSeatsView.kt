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
import com.hubery.byd.auto.sdk.BYDAutoSettingDevice

/**
 * 俯视座舱座椅示意图（参考 BYD DiLink 原生通风加热座舱视图）。
 */
class CabinSeatsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var isRearRow: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var driverHeat: Int = BYDAutoSettingDevice.SEAT_STATE_OFF
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var driverVent: Int = BYDAutoSettingDevice.SEAT_STATE_OFF
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var passengerHeat: Int = BYDAutoSettingDevice.SEAT_STATE_OFF
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var passengerVent: Int = BYDAutoSettingDevice.SEAT_STATE_OFF
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var rearLeftHeat: Int = BYDAutoSettingDevice.SEAT_STATE_OFF
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var rearLeftVent: Int = BYDAutoSettingDevice.SEAT_STATE_OFF
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var rearRightHeat: Int = BYDAutoSettingDevice.SEAT_STATE_OFF
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var rearRightVent: Int = BYDAutoSettingDevice.SEAT_STATE_OFF
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x446E8AA8
    }
    private val consolePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF1F2B3A.toInt()
    }
    private val seatFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val seatStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val cabinRect = RectF()
    private val seatRect = RectF()
    private val bolsterRect = RectF()
    private val consoleRect = RectF()
    private val mirrorPath = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val density = resources.displayMetrics.density
        outlinePaint.strokeWidth = 1.5f * density

        val cabinLeft = w * 0.14f
        val cabinRight = w * 0.86f
        val cabinTop = h * 0.08f
        val cabinBottom = h * 0.94f

        // 车身轮廓
        cabinRect.set(cabinLeft, cabinTop, cabinRight, cabinBottom)
        bodyPaint.shader = LinearGradient(
            0f,
            cabinTop,
            0f,
            cabinBottom,
            intArrayOf(0xFF1A2534.toInt(), 0xFF101822.toInt(), 0xFF0B111A.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(cabinRect, 26f * density, 26f * density, bodyPaint)
        canvas.drawRoundRect(cabinRect, 26f * density, 26f * density, outlinePaint)

        // 左右后视镜
        drawMirror(canvas, cabinLeft, cabinTop + h * 0.11f, -1f, w * 0.10f, h * 0.07f)
        drawMirror(canvas, cabinRight, cabinTop + h * 0.11f, 1f, w * 0.10f, h * 0.07f)

        // 方向盘（主驾侧）
        val wheelCx = cabinLeft + (cabinRight - cabinLeft) * 0.25f
        val wheelCy = cabinTop + h * 0.11f
        outlinePaint.color = 0x669CB5CF
        canvas.drawOval(
            wheelCx - w * 0.095f,
            wheelCy - h * 0.025f,
            wheelCx + w * 0.095f,
            wheelCy + h * 0.025f,
            outlinePaint
        )
        outlinePaint.color = 0x446E8AA8

        // 中央扶手箱
        val cw = (cabinRight - cabinLeft) * 0.16f
        consoleRect.set(
            w * 0.5f - cw * 0.5f,
            cabinTop + h * 0.09f,
            w * 0.5f + cw * 0.5f,
            cabinTop + h * 0.45f
        )
        canvas.drawRoundRect(consoleRect, 8f * density, 8f * density, consolePaint)

        val seatW = (cabinRight - cabinLeft) * 0.29f
        val seatH = (cabinBottom - cabinTop) * 0.30f
        val leftX = cabinLeft + (cabinRight - cabinLeft) * 0.10f
        val rightX = cabinRight - (cabinRight - cabinLeft) * 0.10f - seatW
        val frontY = cabinTop + (cabinBottom - cabinTop) * 0.16f
        val rearY = cabinTop + (cabinBottom - cabinTop) * 0.57f

        drawSeat(canvas, leftX, frontY, seatW, seatH, !isRearRow, driverHeat, driverVent, density)
        drawSeat(canvas, rightX, frontY, seatW, seatH, !isRearRow, passengerHeat, passengerVent, density)
        drawSeat(canvas, leftX, rearY, seatW, seatH, isRearRow, rearLeftHeat, rearLeftVent, density)
        drawSeat(canvas, rightX, rearY, seatW, seatH, isRearRow, rearRightHeat, rearRightVent, density)
    }

    private fun drawMirror(canvas: Canvas, edgeX: Float, topY: Float, dir: Float, mw: Float, mh: Float) {
        mirrorPath.reset()
        mirrorPath.moveTo(edgeX, topY + mh * 0.5f)
        mirrorPath.quadTo(edgeX + dir * mw * 0.6f, topY - mh * 0.15f, edgeX + dir * mw, topY + mh * 0.2f)
        mirrorPath.quadTo(edgeX + dir * mw * 0.9f, topY + mh * 0.9f, edgeX, topY + mh * 0.78f)
        mirrorPath.close()
        canvas.drawPath(mirrorPath, consolePaint)
        canvas.drawPath(mirrorPath, outlinePaint)
    }

    private fun drawSeat(
        canvas: Canvas,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        rowFocused: Boolean,
        heatState: Int,
        ventState: Int,
        density: Float
    ) {
        val isHeating = heatState == BYDAutoSettingDevice.SEAT_STATE_LOW || heatState == BYDAutoSettingDevice.SEAT_STATE_HIGH
        val isVenting = ventState == BYDAutoSettingDevice.SEAT_STATE_LOW || ventState == BYDAutoSettingDevice.SEAT_STATE_HIGH

        if (isHeating || isVenting) {
            val glowColor = when {
                isHeating && isVenting -> 0x44A855F7
                isHeating -> 0x4DF97316
                else -> 0x4D38BDF8
            }
            glowPaint.color = glowColor
            seatRect.set(x - 4f * density, y - 4f * density, x + w + 4f * density, y + h + 4f * density)
            canvas.drawRoundRect(seatRect, 12f * density, 12f * density, glowPaint)
        }

        val alphaFill = if (rowFocused) 0xFF283749.toInt() else 0x881A2431.toInt()
        seatFillPaint.color = alphaFill
        seatRect.set(x, y, x + w, y + h)
        canvas.drawRoundRect(seatRect, 10f * density, 10f * density, seatFillPaint)

        // 座椅头枕块
        val headW = w * 0.52f
        val headH = h * 0.22f
        bolsterRect.set(x + (w - headW) * 0.5f, y + h * 0.08f, x + (w + headW) * 0.5f, y + h * 0.08f + headH)
        seatFillPaint.color = if (rowFocused) 0xFF33475E.toInt() else 0x88202C3B.toInt()
        canvas.drawRoundRect(bolsterRect, 5f * density, 5f * density, seatFillPaint)

        seatStrokePaint.strokeWidth = (if (isHeating || isVenting) 2.0f else 1.2f) * density
        seatStrokePaint.color = when {
            isHeating -> 0xFFF97316.toInt()
            isVenting -> 0xFF38BDF8.toInt()
            rowFocused -> 0x99708FA8.toInt()
            else -> 0x3360758A
        }
        canvas.drawRoundRect(seatRect, 10f * density, 10f * density, seatStrokePaint)
    }
}
