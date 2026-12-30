package com.hubery.byd.auto.voice

import android.view.Gravity

/**
 * 字幕窗口的落点几何（纯逻辑，无 Android 视图依赖，可独立单测）。
 *
 * 全部用 WindowManager 的 gravity 语义表达，不换算真实屏幕高度，避免不同车机
 * 窗口坐标系（是否含系统状态栏/导航栏）带来的偏差：
 * - 九宫格：上/中/下三行分别用 TOP / CENTER_VERTICAL / BOTTOM 锚定；底行与音波条
 *   用同一套 BOTTOM + 底边距，保证默认「底部居中」与历史位置逐像素一致。
 * - 跟随悬浮球：与悬浮球共用 TOP|START 绝对坐标，字幕排在球正下方，放不下时翻到球上方。
 */
internal object VoiceSubtitlePlacement {

    /** 窗口落点：gravity 决定 (x, y) 相对哪条边起算 */
    data class Placement(val gravity: Int, val x: Int, val y: Int)

    /**
     * 悬浮球未显示时按九宫格落点。
     * [topInsetPx] 是顶行离窗口顶边的距离，[bottomInsetPx] 是底行离窗口底边的距离
     * （应等于音波条的底边距 + 字幕在音波条上的内缩），左右两列离边 [sideMarginPx]。
     */
    fun forGrid(
        anchor: VoiceSubtitleAnchor,
        sideMarginPx: Int,
        topInsetPx: Int,
        bottomInsetPx: Int
    ): Placement {
        val horizontal = anchor.column.gravity
        val x = if (horizontal == Gravity.CENTER_HORIZONTAL) 0 else sideMarginPx
        val y = when (anchor.row) {
            VoiceSubtitleRow.TOP -> topInsetPx
            VoiceSubtitleRow.MIDDLE -> 0
            VoiceSubtitleRow.BOTTOM -> bottomInsetPx
        }
        return Placement(anchor.row.gravity or horizontal, x, y)
    }

    /**
     * 悬浮球显示时跟随球：字幕排在球正下方，横向与球贴边的一侧对齐；
     * 球下方放不下就翻到球上方；两边都放不下时选空间大的一侧，并夹在上下安全边界内。
     * 所有坐标与悬浮球窗口同一坐标系（TOP|START）。
     */
    fun forBall(
        pillWidthPx: Int,
        pillHeightPx: Int,
        ballLeftPx: Int,
        ballTopPx: Int,
        ballSizePx: Int,
        screenWidthPx: Int,
        topLimitPx: Int,
        bottomLimitPx: Int,
        gapPx: Int,
        sideMarginPx: Int
    ): Placement {
        val ballRight = ballLeftPx + ballSizePx
        val ballBottom = ballTopPx + ballSizePx

        val ballOnRightHalf = ballLeftPx + ballSizePx / 2 >= screenWidthPx / 2
        val wantedX = if (ballOnRightHalf) ballRight - pillWidthPx else ballLeftPx
        // 与球对齐优先于通用边距：夹边量取球自己离屏幕边缘的距离，贴边的球不会把字幕顶偏
        val edgeSlack = minOf(sideMarginPx, ballLeftPx, screenWidthPx - ballRight).coerceAtLeast(0)
        val maxX = (screenWidthPx - edgeSlack - pillWidthPx).coerceAtLeast(edgeSlack)
        val x = wantedX.coerceIn(edgeSlack, maxX)

        val needed = pillHeightPx + gapPx
        val roomBelow = bottomLimitPx - ballBottom
        val roomAbove = ballTopPx - topLimitPx
        val placeBelow = when {
            roomBelow >= needed -> true
            roomAbove >= needed -> false
            else -> roomBelow >= roomAbove
        }
        val wantedY = if (placeBelow) ballBottom + gapPx else ballTopPx - gapPx - pillHeightPx
        val maxY = (bottomLimitPx - pillHeightPx).coerceAtLeast(topLimitPx)
        val y = wantedY.coerceIn(topLimitPx, maxY)

        return Placement(Gravity.TOP or Gravity.START, x, y)
    }
}
