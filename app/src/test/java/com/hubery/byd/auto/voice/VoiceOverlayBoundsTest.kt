package com.hubery.byd.auto.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceOverlayBoundsTest {

    @Test
    fun `DiLink 4_0 with nav bar bounds does not double subtract nav height`() {
        val navTop = VoiceOverlayBounds.resolveNavBarTopPx(
            appHeightPx = 990,
            realHeightPx = 1080,
            navBarTopOnScreenPx = 990,
            fallbackNavHeightPx = 90
        )
        val bottomMargin = VoiceOverlayBounds.computeBottomOverlayMarginPx(
            appHeightPx = 990,
            realHeightPx = 1080,
            navBarTopOnScreenPx = 990,
            fallbackNavHeightPx = 90
        )
        val maxY = VoiceOverlayBounds.computeBallMaxY(
            minYPx = 48,
            appHeightPx = 990,
            realHeightPx = 1080,
            navBarTopOnScreenPx = 990,
            fallbackNavHeightPx = 90,
            ballSizePx = 108,
            clearancePx = 3
        )

        assertEquals(990, navTop)
        assertEquals(0, bottomMargin)
        assertEquals(879, maxY)
    }

    @Test
    fun `DiLink 4_0 at boot before nav bar layout uses app height without double subtraction`() {
        val navTop = VoiceOverlayBounds.resolveNavBarTopPx(
            appHeightPx = 990,
            realHeightPx = 1080,
            navBarTopOnScreenPx = null,
            fallbackNavHeightPx = 90
        )
        val bottomMargin = VoiceOverlayBounds.computeBottomOverlayMarginPx(
            appHeightPx = 990,
            realHeightPx = 1080,
            navBarTopOnScreenPx = null,
            fallbackNavHeightPx = 90
        )
        val maxY = VoiceOverlayBounds.computeBallMaxY(
            minYPx = 48,
            appHeightPx = 990,
            realHeightPx = 1080,
            navBarTopOnScreenPx = null,
            fallbackNavHeightPx = 90,
            ballSizePx = 108,
            clearancePx = 3
        )

        assertEquals(990, navTop)
        assertEquals(0, bottomMargin)
        assertEquals(879, maxY)
    }

    @Test
    fun `full-bleed immersive display with nav bar bounds offsets overlay above nav bar`() {
        val navTop = VoiceOverlayBounds.resolveNavBarTopPx(
            appHeightPx = 1080,
            realHeightPx = 1080,
            navBarTopOnScreenPx = 990,
            fallbackNavHeightPx = 90
        )
        val bottomMargin = VoiceOverlayBounds.computeBottomOverlayMarginPx(
            appHeightPx = 1080,
            realHeightPx = 1080,
            navBarTopOnScreenPx = 990,
            fallbackNavHeightPx = 90
        )
        val maxY = VoiceOverlayBounds.computeBallMaxY(
            minYPx = 48,
            appHeightPx = 1080,
            realHeightPx = 1080,
            navBarTopOnScreenPx = 990,
            fallbackNavHeightPx = 90,
            ballSizePx = 108,
            clearancePx = 3
        )

        assertEquals(990, navTop)
        assertEquals(90, bottomMargin)
        assertEquals(879, maxY)
    }

    @Test
    fun `full-bleed immersive display before nav bar layout falls back to default nav height`() {
        val navTop = VoiceOverlayBounds.resolveNavBarTopPx(
            appHeightPx = 1080,
            realHeightPx = 1080,
            navBarTopOnScreenPx = null,
            fallbackNavHeightPx = 90
        )
        val bottomMargin = VoiceOverlayBounds.computeBottomOverlayMarginPx(
            appHeightPx = 1080,
            realHeightPx = 1080,
            navBarTopOnScreenPx = null,
            fallbackNavHeightPx = 90
        )
        val maxY = VoiceOverlayBounds.computeBallMaxY(
            minYPx = 48,
            appHeightPx = 1080,
            realHeightPx = 1080,
            navBarTopOnScreenPx = null,
            fallbackNavHeightPx = 90,
            ballSizePx = 108,
            clearancePx = 3
        )

        assertEquals(990, navTop)
        assertEquals(90, bottomMargin)
        assertEquals(879, maxY)
    }
}
