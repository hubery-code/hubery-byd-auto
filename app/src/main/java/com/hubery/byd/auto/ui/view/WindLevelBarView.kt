package com.hubery.byd.auto.ui.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

/**
 * 分段式风量控制条（支持点击任意档位与水平滑动，支持 7 档/4 档）。
 */
class WindLevelBarView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var maxLevel: Int = 7
        set(value) {
            val coerced = value.coerceIn(1, 10)
            if (field != coerced) {
                field = coerced
                if (level > field) level = field
                invalidate()
            }
        }

    var level: Int = 1
        set(value) {
            val coerced = value.coerceIn(0, maxLevel)
            if (field != coerced) {
                field = coerced
                invalidate()
            }
        }

    var onLevelSelected: ((Int) -> Unit)? = null

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF1F2D3D.toInt()
    }
    private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val segRect = RectF()
    private var lastDispatchedLevel = -1

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f || maxLevel <= 0) return

        val density = resources.displayMetrics.density
        val padH = 4f * density
        val barH = (h * 0.44f).coerceAtLeast(14f * density)
        val top = (h - barH) * 0.5f
        val bottom = top + barH
        val gap = 4f * density
        val availW = w - padH * 2f - gap * (maxLevel - 1)
        if (availW <= 0f) return
        val segW = availW / maxLevel
        val radius = 5f * density

        activePaint.shader = LinearGradient(
            padH,
            0f,
            w - padH,
            0f,
            0xFF1688F8.toInt(),
            0xFF3EA6FF.toInt(),
            Shader.TileMode.CLAMP
        )

        for (i in 0 until maxLevel) {
            val left = padH + i * (segW + gap)
            val right = left + segW
            segRect.set(left, top, right, bottom)
            val paint = if (i < level) activePaint else trackPaint
            canvas.drawRoundRect(segRect, radius, radius, paint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                lastDispatchedLevel = -1
                updateLevelFromTouch(event.x)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                updateLevelFromTouch(event.x)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }

    private fun updateLevelFromTouch(touchX: Float) {
        val w = width.toFloat()
        if (w <= 0f || maxLevel <= 0) return
        val ratio = (touchX / w).coerceIn(0f, 1f)
        val target = ((ratio * maxLevel).toInt() + 1).coerceIn(1, maxLevel)
        if (target != level || target != lastDispatchedLevel) {
            level = target
            if (target != lastDispatchedLevel) {
                lastDispatchedLevel = target
                onLevelSelected?.invoke(target)
            }
        }
    }
}
