package com.hubery.byd.auto.manager

import android.os.Build
import android.view.WindowManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LockScreenAndRotationShellTest {

    @Test
    fun `sleep command uses keycode 223 and marker`() {
        val cmd = LockScreenShell.buildSleepCommand()
        assertEquals(
            "input keyevent 223 && echo ${LockScreenShell.SLEEP_CONFIRM_MARKER}",
            cmd
        )
        assertTrue(LockScreenShell.isSleepConfirmed("${LockScreenShell.SLEEP_CONFIRM_MARKER}\n"))
        assertFalse(LockScreenShell.isSleepConfirmed("Error: permission denied"))
        assertFalse(LockScreenShell.isSleepConfirmed(null))
    }

    @Test
    fun `lock screen policy falls back unless command confirmed and screen off`() {
        assertTrue(LockScreenPolicy.shouldFallbackToBlackScreen(commandConfirmed = false, isScreenStillInteractive = false))
        assertTrue(LockScreenPolicy.shouldFallbackToBlackScreen(commandConfirmed = false, isScreenStillInteractive = true))
        assertTrue(LockScreenPolicy.shouldFallbackToBlackScreen(commandConfirmed = true, isScreenStillInteractive = true))
        assertFalse(LockScreenPolicy.shouldFallbackToBlackScreen(commandConfirmed = true, isScreenStillInteractive = false))
    }

    @Test
    fun `rotation lock and restore commands write expected system settings`() {
        val lockCmd = RotationShell.buildLockLandscapeCommand()
        assertTrue(lockCmd.contains("settings put system accelerometer_rotation 0"))
        assertTrue(lockCmd.contains("settings put system user_rotation 0"))
        assertTrue(lockCmd.contains(RotationShell.ROTATION_OK_MARKER))

        val restoreCmd = RotationShell.buildRestoreRotationCommand()
        assertTrue(restoreCmd.contains("settings put system accelerometer_rotation 1"))
        assertTrue(restoreCmd.contains(RotationShell.ROTATION_OK_MARKER))

        assertTrue(RotationShell.isCommandConfirmed("  ${RotationShell.ROTATION_OK_MARKER}  \n"))
        assertFalse(RotationShell.isCommandConfirmed(""))
        assertFalse(RotationShell.isCommandConfirmed(null))
    }

    @Test
    fun `rotation overlay policy prefers accessibility overlay and falls back cleanly`() {
        assertEquals(
            RotationOverlayPolicy.TYPE_ACCESSIBILITY_OVERLAY,
            RotationOverlayPolicy.resolveOverlayType(
                hasAccessibilityService = true,
                canDrawOverlays = false,
                sdkInt = Build.VERSION_CODES.TIRAMISU
            )
        )
        assertEquals(
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            RotationOverlayPolicy.resolveOverlayType(
                hasAccessibilityService = false,
                canDrawOverlays = true,
                sdkInt = Build.VERSION_CODES.O
            )
        )
        @Suppress("DEPRECATION")
        assertEquals(
            WindowManager.LayoutParams.TYPE_SYSTEM_ALERT,
            RotationOverlayPolicy.resolveOverlayType(
                hasAccessibilityService = false,
                canDrawOverlays = true,
                sdkInt = Build.VERSION_CODES.N_MR1
            )
        )
        assertNull(
            RotationOverlayPolicy.resolveOverlayType(
                hasAccessibilityService = false,
                canDrawOverlays = false,
                sdkInt = Build.VERSION_CODES.TIRAMISU
            )
        )
    }

    @Test
    fun `rotation overlay refresh check detects type upgrades`() {
        assertTrue(
            RotationOverlayPolicy.needsOverlayRefresh(
                currentType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                targetType = RotationOverlayPolicy.TYPE_ACCESSIBILITY_OVERLAY
            )
        )
        assertFalse(
            RotationOverlayPolicy.needsOverlayRefresh(
                currentType = RotationOverlayPolicy.TYPE_ACCESSIBILITY_OVERLAY,
                targetType = RotationOverlayPolicy.TYPE_ACCESSIBILITY_OVERLAY
            )
        )
        assertFalse(
            RotationOverlayPolicy.needsOverlayRefresh(
                currentType = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                targetType = null
            )
        )
    }
}
