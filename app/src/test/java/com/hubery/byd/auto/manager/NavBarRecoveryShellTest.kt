package com.hubery.byd.auto.manager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavBarRecoveryShellTest {

    @Test
    fun `relaunch runs in detached shell and stops app before starting it`() {
        val command = NavBarRecoveryShell.buildDetachedRelaunchCommand()

        assertTrue(command.contains("trap '' HUP;"))
        assertTrue(command.contains("/system/bin/nohup /system/bin/setsid /system/bin/sh -c"))
        assertTrue(command.contains("</dev/null >/dev/null 2>&1"))
        assertTrue(command.contains("sleep 2; am force-stop ${NavBarRecoveryShell.PACKAGE_NAME}"))
        assertTrue(command.contains("am start-foreground-service -n ${NavBarRecoveryShell.CORE_SERVICE_COMPONENT}"))
        // 自愈重启只恢复后台服务和导航栏，不能拉起主界面
        assertFalse(command.contains("am start -n"))
        assertFalse(command.contains("MainActivity"))
        assertTrue(
            command.indexOf("am force-stop") < command.indexOf("am start-foreground-service")
        )
        assertTrue(command.endsWith("& sleep 1; echo ${NavBarRecoveryShell.SCHEDULE_MARKER}"))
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
    }
}
