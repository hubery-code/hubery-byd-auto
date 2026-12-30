package com.hubery.byd.auto.voice

import android.content.Context
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import com.hubery.byd.auto.manager.FloatNavBarManager

internal object VoiceOverlayBounds {

    const val DEFAULT_NAV_HEIGHT_DP = 60

    fun resolveNavBarTopPx(
        appHeightPx: Int,
        realHeightPx: Int,
        navBarTopOnScreenPx: Int?,
        fallbackNavHeightPx: Int
    ): Int {
        if (appHeightPx <= 0) return 0
        if (navBarTopOnScreenPx != null && navBarTopOnScreenPx > 0) {
            return navBarTopOnScreenPx.coerceAtMost(appHeightPx)
        }
        if (realHeightPx > appHeightPx) {
            // System navigation bar is already excluded from appHeightPx.
            return appHeightPx
        }
        return (appHeightPx - fallbackNavHeightPx).coerceAtLeast(0)
    }

    fun computeBottomOverlayMarginPx(
        appHeightPx: Int,
        realHeightPx: Int,
        navBarTopOnScreenPx: Int?,
        fallbackNavHeightPx: Int
    ): Int {
        val navTop = resolveNavBarTopPx(
            appHeightPx = appHeightPx,
            realHeightPx = realHeightPx,
            navBarTopOnScreenPx = navBarTopOnScreenPx,
            fallbackNavHeightPx = fallbackNavHeightPx
        )
        return (appHeightPx - navTop).coerceAtLeast(0)
    }

    fun computeBallMaxY(
        minYPx: Int,
        appHeightPx: Int,
        realHeightPx: Int,
        navBarTopOnScreenPx: Int?,
        fallbackNavHeightPx: Int,
        ballSizePx: Int,
        clearancePx: Int
    ): Int {
        val bottomLimit = resolveNavBarTopPx(
            appHeightPx = appHeightPx,
            realHeightPx = realHeightPx,
            navBarTopOnScreenPx = navBarTopOnScreenPx,
            fallbackNavHeightPx = fallbackNavHeightPx
        ) - clearancePx
        return (bottomLimit - ballSizePx).coerceAtLeast(minYPx)
    }

    fun computeBottomOverlayMarginPx(ctx: Context): Int {
        val metrics = ctx.resources.displayMetrics
        val navBounds = FloatNavBarManager.getNavBarTopAndHeightOnScreen()
        return computeBottomOverlayMarginPx(
            appHeightPx = metrics.heightPixels,
            realHeightPx = getRealScreenHeightPx(ctx, metrics.heightPixels),
            navBarTopOnScreenPx = navBounds?.first,
            fallbackNavHeightPx = (DEFAULT_NAV_HEIGHT_DP * metrics.density).toInt()
        )
    }

    /**
     * 悬浮导航栏顶边，与悬浮球窗口同一坐标系（TOP 起算）。
     * 字幕跟随时作为下方安全边界：字幕不能钻到导航栏后面。
     */
    fun computeNavBarTopPx(ctx: Context): Int {
        val metrics = ctx.resources.displayMetrics
        val navBounds = FloatNavBarManager.getNavBarTopAndHeightOnScreen()
        return resolveNavBarTopPx(
            appHeightPx = metrics.heightPixels,
            realHeightPx = getRealScreenHeightPx(ctx, metrics.heightPixels),
            navBarTopOnScreenPx = navBounds?.first,
            fallbackNavHeightPx = (DEFAULT_NAV_HEIGHT_DP * metrics.density).toInt()
        )
    }

    fun computeBallMaxY(
        ctx: Context,
        minYPx: Int,
        ballSizePx: Int,
        clearancePx: Int
    ): Int {
        val metrics = ctx.resources.displayMetrics
        val navBounds = FloatNavBarManager.getNavBarTopAndHeightOnScreen()
        return computeBallMaxY(
            minYPx = minYPx,
            appHeightPx = metrics.heightPixels,
            realHeightPx = getRealScreenHeightPx(ctx, metrics.heightPixels),
            navBarTopOnScreenPx = navBounds?.first,
            fallbackNavHeightPx = (DEFAULT_NAV_HEIGHT_DP * metrics.density).toInt(),
            ballSizePx = ballSizePx,
            clearancePx = clearancePx
        )
    }

    @Suppress("DEPRECATION")
    private fun getRealScreenHeightPx(ctx: Context, fallbackHeightPx: Int): Int {
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            ?: return fallbackHeightPx
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                wm.maximumWindowMetrics.bounds.height()
            } else {
                val realMetrics = DisplayMetrics()
                wm.defaultDisplay?.getRealMetrics(realMetrics)
                if (realMetrics.heightPixels > 0) realMetrics.heightPixels else fallbackHeightPx
            }
        } catch (_: Exception) {
            fallbackHeightPx
        }
    }
}
