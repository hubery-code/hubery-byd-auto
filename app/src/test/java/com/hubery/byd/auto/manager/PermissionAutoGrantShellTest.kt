package com.hubery.byd.auto.manager

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionAutoGrantShellTest {

    private val pkg = "com.hubery.byd.auto"

    @Test
    fun `android 10 grants include storage and secure settings without android 12 bluetooth`() {
        val commands = PermissionAutoGrantShell.buildRuntimePermissionGrants(pkg, sdkInt = 29)

        assertTrue(commands.contains("pm grant $pkg android.permission.WRITE_SECURE_SETTINGS"))
        assertTrue(commands.contains("pm grant $pkg android.permission.ACCESS_FINE_LOCATION"))
        assertTrue(commands.contains("pm grant $pkg android.permission.READ_LOGS"))
        assertTrue(commands.contains("pm grant $pkg android.permission.RECORD_AUDIO"))
        assertTrue(commands.contains("pm grant $pkg android.permission.READ_EXTERNAL_STORAGE"))
        assertTrue(commands.contains("pm grant $pkg android.permission.WRITE_EXTERNAL_STORAGE"))
        assertFalse(commands.any { it.contains("BLUETOOTH_SCAN") })
        assertFalse(commands.any { it.contains("BLUETOOTH_CONNECT") })
        assertFalse(commands.any { it.contains("BLUETOOTH_ADVERTISE") })
    }

    @Test
    fun `android 12 plus grants include bluetooth runtime permissions and omit legacy storage`() {
        val commands = PermissionAutoGrantShell.buildRuntimePermissionGrants(pkg, sdkInt = 34)

        assertTrue(commands.contains("pm grant $pkg android.permission.WRITE_SECURE_SETTINGS"))
        assertTrue(commands.contains("pm grant $pkg android.permission.ACCESS_FINE_LOCATION"))
        assertTrue(commands.contains("pm grant $pkg android.permission.READ_LOGS"))
        assertTrue(commands.contains("pm grant $pkg android.permission.RECORD_AUDIO"))
        assertTrue(commands.contains("pm grant $pkg android.permission.BLUETOOTH_SCAN"))
        assertTrue(commands.contains("pm grant $pkg android.permission.BLUETOOTH_CONNECT"))
        assertTrue(commands.contains("pm grant $pkg android.permission.BLUETOOTH_ADVERTISE"))
        assertFalse(commands.any { it.contains("WRITE_EXTERNAL_STORAGE") })
    }

    @Test
    fun `appops and whitelist commands cover overlay install background and doze`() {
        val commands29 = PermissionAutoGrantShell.buildAppOpsAndWhitelistCommands(pkg, sdkInt = 29)
        assertTrue(commands29.contains("appops set $pkg SYSTEM_ALERT_WINDOW allow"))
        assertTrue(commands29.contains("appops set $pkg REQUEST_INSTALL_PACKAGES allow"))
        assertTrue(commands29.contains("appops set $pkg RUN_IN_BACKGROUND allow"))
        assertTrue(commands29.contains("appops set $pkg RUN_ANY_IN_BACKGROUND allow"))
        assertTrue(commands29.contains("dumpsys deviceidle whitelist +$pkg"))
        assertFalse(commands29.any { it.contains("MANAGE_EXTERNAL_STORAGE") })

        val commands31 = PermissionAutoGrantShell.buildAppOpsAndWhitelistCommands(pkg, sdkInt = 31)
        assertTrue(commands31.contains("appops set $pkg MANAGE_EXTERNAL_STORAGE allow"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `rejects unsafe package name`() {
        PermissionAutoGrantShell.buildRuntimePermissionGrants("com.bad;rm -rf /", 29)
    }

    @Test
    fun `empty command output is success but explicit errors are failures`() {
        assertFalse(PermissionAutoGrantShell.isCommandOutputFailure(null))
        assertFalse(PermissionAutoGrantShell.isCommandOutputFailure(""))
        assertFalse(PermissionAutoGrantShell.isCommandOutputFailure("Success"))

        assertTrue(
            PermissionAutoGrantShell.isCommandOutputFailure(
                "Error: java.lang.SecurityException: Permission Denial"
            )
        )
        assertTrue(
            PermissionAutoGrantShell.isCommandOutputFailure(
                "Failure [not a changeable permission type]"
            )
        )
    }

    @Test
    fun `byd grants include critical vehicle permissions`() {
        val permissions = PermissionAutoGrantShell.buildBydPermissionGrantEntries(pkg)
            .map { it.first }
            .toSet()

        assertTrue(permissions.contains("android.permission.BYDAUTO_ENGINE_GET"))
        assertTrue(permissions.contains("android.permission.BYDAUTO_ENGINE_SET"))
        assertTrue(permissions.contains("android.permission.BYDAUTO_TYRE_GET"))
        assertTrue(permissions.contains("android.permission.BYDAUTO_TYRE_SET"))
        assertTrue(permissions.contains("android.permission.BYDAUTO_PM2P5_GET"))
        assertTrue(permissions.contains("android.permission.BYDAUTO_PM2P5_SET"))
        assertEquals(85, permissions.size)
    }

    @Test
    fun `byd grant commands use validated package name`() {
        val commands = PermissionAutoGrantShell.buildBydPermissionGrants(pkg)

        assertTrue(commands.all { it.startsWith("pm grant $pkg android.permission.BYDAUTO_") })
    }
}
