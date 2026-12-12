package com.hubery.byd.auto.manager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppFreezeShellTest {

    @Test
    fun `validates package names strictly`() {
        assertTrue(AppFreezeShell.isValidPackageName("com.kuwo.car"))
        assertTrue(AppFreezeShell.isValidPackageName("cn.kuwo.kwmusiccar"))
        assertFalse(AppFreezeShell.isValidPackageName("invalid"))
        assertFalse(AppFreezeShell.isValidPackageName("com.bad;reboot"))
        assertFalse(AppFreezeShell.isValidPackageName("com.bad pkg"))
    }

    @Test
    fun `protects core system and vehicle packages from freezing`() {
        assertTrue(AppFreezeShell.isProtectedPackage("com.hubery.byd.auto"))
        assertTrue(AppFreezeShell.isProtectedPackage("com.android.systemui"))
        assertTrue(AppFreezeShell.isProtectedPackage("com.byd.avc"))
        assertTrue(AppFreezeShell.isProtectedPackage("com.android.providers.settings"))
        assertTrue(AppFreezeShell.isProtectedPackage("com.byd.bydautoservice"))
        assertFalse(AppFreezeShell.isProtectedPackage("com.example.music"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `refuses to build freeze command for protected package`() {
        AppFreezeShell.buildFreezeCommand("com.android.systemui")
    }

    @Test
    fun `builds freeze and restore commands with confirmation markers`() {
        val freezeCmd = AppFreezeShell.buildFreezeCommand("com.example.music")
        assertTrue(freezeCmd.contains("pm disable-user --user 0 com.example.music"))
        assertTrue(AppFreezeShell.isFreezeConfirmed("${AppFreezeShell.FREEZE_OK_MARKER}\n"))
        assertFalse(AppFreezeShell.isFreezeConfirmed("Failure"))

        val restoreCmd = AppFreezeShell.buildRestoreCommand("com.example.music")
        assertTrue(restoreCmd.contains("pm enable com.example.music"))
        assertTrue(AppFreezeShell.isEnableConfirmed("${AppFreezeShell.ENABLE_OK_MARKER}\n"))
        assertFalse(AppFreezeShell.isEnableConfirmed(null))
    }

    @Test
    fun `parses pm list packages -d output`() {
        val parsed = AppFreezeShell.parseDisabledPackages(
            """
            package:com.example.one
            package:com.example.two
            invalid line
            package:bad;name
            """.trimIndent()
        )
        assertEquals(setOf("com.example.one", "com.example.two"), parsed)
        assertEquals(emptySet<String>(), AppFreezeShell.parseDisabledPackages(null))
    }
}
