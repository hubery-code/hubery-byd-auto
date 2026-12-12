package com.hubery.byd.auto.manager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavBarRecoveryShellTest {

    @Test
    fun `relaunch runs in detached shell and stops app before starting it`() {
        val command = NavBarRecoveryShell.buildDetachedRelaunchCommand()

        assertTrue(command.contains("/system/bin/nohup /system/bin/setsid /system/bin/sh -c"))
        assertTrue(command.contains("am force-stop ${NavBarRecoveryShell.PACKAGE_NAME}"))
        assertTrue(command.contains("am start-foreground-service -n ${NavBarRecoveryShell.CORE_SERVICE_COMPONENT}"))
        assertTrue(command.contains("am start -n ${NavBarRecoveryShell.MAIN_ACTIVITY_COMPONENT}"))
        assertTrue(
            command.indexOf("am force-stop") < command.indexOf("am start-foreground-service")
        )
        assertTrue(command.endsWith("& echo ${NavBarRecoveryShell.SCHEDULE_MARKER}"))
    }

    @Test
    fun `schedule is confirmed only by standalone marker line`() {
        assertTrue(
            NavBarRecoveryShell.isScheduleConfirmed(
                "some adb output\n${NavBarRecoveryShell.SCHEDULE_MARKER}\n"
            )
        )
        assertFalse(NavBarRecoveryShell.isScheduleConfirmed(null))
        assertFalse(NavBarRecoveryShell.isScheduleConfirmed(""))
        assertFalse(
            NavBarRecoveryShell.isScheduleConfirmed(
                "prefix${NavBarRecoveryShell.SCHEDULE_MARKER}suffix"
            )
        )
    }

    @Test
    fun `marker is stable and package components match application id`() {
        assertEquals("__HUBERY_RELAUNCH_SCHEDULED__", NavBarRecoveryShell.SCHEDULE_MARKER)
        assertEquals("com.hubery.byd.auto", NavBarRecoveryShell.PACKAGE_NAME)
        assertEquals(
            "com.hubery.byd.auto/.service.BYDCoreService",
            NavBarRecoveryShell.CORE_SERVICE_COMPONENT
        )
        assertEquals(
            "com.hubery.byd.auto/.ui.MainActivity",
            NavBarRecoveryShell.MAIN_ACTIVITY_COMPONENT
        )
    }
}
