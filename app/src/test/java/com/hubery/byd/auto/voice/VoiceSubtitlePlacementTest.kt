package com.hubery.byd.auto.voice

import android.view.Gravity
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceSubtitlePlacementTest {

    // 车机常见口径：1920 宽、density 1.5，球 72dp = 108px，贴边 6dp = 9px
    private val screenWidth = 1920
    private val ballSize = 108
    private val ballLeftX = 9
    private val ballRightX = screenWidth - ballSize - 9
    private val topLimit = 48
    private val navTop = 990
    private val gap = 12
    private val sideMargin = 24

    private fun grid(anchor: VoiceSubtitleAnchor) =
        VoiceSubtitlePlacement.forGrid(anchor, sideMargin, 60, 114)

    private fun ball(
        pillWidth: Int = 300,
        pillHeight: Int = 60,
        ballLeft: Int,
        ballTop: Int,
        topLimit: Int = this.topLimit,
        bottomLimit: Int = navTop
    ) = VoiceSubtitlePlacement.forBall(
        pillWidthPx = pillWidth, pillHeightPx = pillHeight,
        ballLeftPx = ballLeft, ballTopPx = ballTop, ballSizePx = ballSize,
        screenWidthPx = screenWidth, topLimitPx = topLimit, bottomLimitPx = bottomLimit,
        gapPx = gap, sideMarginPx = sideMargin
    )

    @Test
    fun `default bottom center keeps the legacy strip anchoring`() {
        // 音波条底边距 90px，字幕在音波条上再内缩 16dp(24px) —— 必须和历史位置逐像素一致
        val placement = grid(VoiceSubtitleAnchor.BOTTOM_CENTER)

        assertEquals(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, placement.gravity)
        assertEquals(0, placement.x)
        assertEquals(114, placement.y)
    }

    @Test
    fun `grid rows and columns map to their own gravity and margins`() {
        val topLeft = grid(VoiceSubtitleAnchor.TOP_LEFT)
        assertEquals(Gravity.TOP or Gravity.START, topLeft.gravity)
        assertEquals(sideMargin, topLeft.x)
        assertEquals(60, topLeft.y)

        val topRight = grid(VoiceSubtitleAnchor.TOP_RIGHT)
        assertEquals(Gravity.TOP or Gravity.END, topRight.gravity)
        assertEquals(sideMargin, topRight.x)

        val middleLeft = grid(VoiceSubtitleAnchor.MIDDLE_LEFT)
        assertEquals(Gravity.CENTER_VERTICAL or Gravity.START, middleLeft.gravity)
        assertEquals(0, middleLeft.y)

        val center = grid(VoiceSubtitleAnchor.CENTER)
        assertEquals(Gravity.CENTER_VERTICAL or Gravity.CENTER_HORIZONTAL, center.gravity)
        assertEquals(0, center.x)
        assertEquals(0, center.y)

        val bottomRight = grid(VoiceSubtitleAnchor.BOTTOM_RIGHT)
        assertEquals(Gravity.BOTTOM or Gravity.END, bottomRight.gravity)
        assertEquals(sideMargin, bottomRight.x)
        assertEquals(114, bottomRight.y)
    }

    @Test
    fun `follows below the ball aligned to its right edge when the ball is on the right`() {
        val placement = ball(ballLeft = ballRightX, ballTop = 300)

        assertEquals(Gravity.TOP or Gravity.START, placement.gravity)
        assertEquals(ballRightX + ballSize - 300, placement.x)
        assertEquals(300 + ballSize + gap, placement.y)
    }

    @Test
    fun `follows below the ball aligned to its left edge when the ball is on the left`() {
        val placement = ball(ballLeft = ballLeftX, ballTop = 300)

        assertEquals(ballLeftX, placement.x)
        assertEquals(300 + ballSize + gap, placement.y)
    }

    @Test
    fun `flips above the ball when it sits at the bottom with no room below`() {
        // 球贴底：顶 879、底 987，导航栏顶 990 → 下方只剩 3px，放不下 60 + 12
        val placement = ball(ballLeft = ballRightX, ballTop = 879)

        assertEquals(879 - gap - 60, placement.y)
    }

    @Test
    fun `picks the roomier side and clamps into the safe area when neither side fits`() {
        // 上方 50px、下方 42px，都放不下 72 → 选空间大的上方，再夹到 topLimit=400
        val above = ball(ballLeft = ballLeftX, ballTop = 450, topLimit = 400, bottomLimit = 600)
        assertEquals(400, above.y)

        // 上方 10px、下方 82px（够 72）→ 放下方：518 + 12
        val below = ball(ballLeft = ballLeftX, ballTop = 410, topLimit = 400, bottomLimit = 600)
        assertEquals(530, below.y)
    }

    @Test
    fun `edge snapped ball keeps alignment instead of being pushed in by the generic margin`() {
        // 球离右边 9px，通用边距 24px：对齐优先，字幕右边缘仍是球的右边缘
        // （若误用通用边距，maxX 会是 1920-24-300=1596 < 对齐值，这里就会断言失败）
        val aligned = ball(ballLeft = ballRightX, ballTop = 300)
        assertEquals(ballRightX + ballSize - 300, aligned.x)

        // 字幕比可用宽度还宽：退到球自己的边距，不出屏
        val huge = ball(pillWidth = 5000, ballLeft = ballRightX, ballTop = 300)
        assertEquals(9, huge.x)
    }

    @Test
    fun `anchor ids round trip and unknown ids fall back to bottom center`() {
        assertEquals(VoiceSubtitleAnchor.TOP_LEFT, VoiceSubtitleAnchor.fromId("top_left"))
        assertEquals(VoiceSubtitleAnchor.TOP_RIGHT, VoiceSubtitleAnchor.fromId(" TOP_RIGHT "))
        assertEquals(VoiceSubtitleAnchor.BOTTOM_CENTER, VoiceSubtitleAnchor.fromId("nope"))
        assertEquals(VoiceSubtitleAnchor.BOTTOM_CENTER, VoiceSubtitleAnchor.fromId(null))
        VoiceSubtitleAnchor.entries.forEach { assertEquals(it, VoiceSubtitleAnchor.fromId(it.id)) }
    }
}
