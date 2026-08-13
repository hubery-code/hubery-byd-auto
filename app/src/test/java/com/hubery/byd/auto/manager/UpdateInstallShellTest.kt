package com.hubery.byd.auto.manager

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateInstallShellTest {

    @Test
    fun `stage command copies external apk to package manager readable path`() {
        val command = UpdateInstallShell.buildStageCommand(
            "/storage/emulated/0/Android/data/com.hubery.byd.auto/files/Download/update.apk"
        )

        assertTrue(command.contains("cp \"/storage/emulated/0/Android/data/"))
        assertTrue(command.contains("\"${UpdateInstallShell.STAGED_APK_PATH}\""))
        assertTrue(command.contains("chmod 0644"))
    }

    @Test
    fun `stage succeeds only when marker is returned`() {
        assertTrue(UpdateInstallShell.isStageSuccessful("__HUBERY_APK_STAGED__\n"))
        assertFalse(UpdateInstallShell.isStageSuccessful("cp: Permission denied"))
        assertFalse(UpdateInstallShell.isStageSuccessful(null))
    }

    @Test
    fun `install succeeds only for standalone package manager success line`() {
        assertTrue(
            UpdateInstallShell.isInstallSuccessful(
                "Success\n__HUBERY_INSTALL_EXIT__=0\n"
            )
        )
        assertFalse(
            UpdateInstallShell.isInstallSuccessful(
                "Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE]\n"
            )
        )
        assertFalse(UpdateInstallShell.isInstallSuccessful(null))
    }

    @Test
    fun `install command always removes staged apk`() {
        val command = UpdateInstallShell.buildInstallCommand()

        assertTrue(command.contains("pm install -r"))
        assertTrue(command.contains("rm -f \"${UpdateInstallShell.STAGED_APK_PATH}\""))
    }
}
