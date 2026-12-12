package com.hubery.byd.auto.manager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
}
