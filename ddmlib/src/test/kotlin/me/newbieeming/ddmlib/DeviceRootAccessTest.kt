package me.newbieeming.ddmlib

import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DeviceRootAccessTest {
    @Test
    fun detectsPermissionDeniedErrors() {
        assertTrue(DeviceRootAccess.isPermissionDeniedError("find: .: Permission denied"))
        assertTrue(DeviceRootAccess.isPermissionDeniedError("ls: /data: permission denied"))
        assertTrue(DeviceRootAccess.isPermissionDeniedError("Operation not permitted"))
        assertFalse(DeviceRootAccess.isPermissionDeniedError("No such file or directory"))
        assertFalse(DeviceRootAccess.isPermissionDeniedError(null))
    }

    @Test
    fun wrapsSuCommandsForAospAndDashCFlavors() {
        val cmd = "ls '/data/my dir'"
        assertEquals(
            "su 0 sh -c 'ls '\\''/data/my dir'\\'''",
            DeviceRootAccess.wrapSuCommand(cmd, SuFlavor.AospZero)
        )
        assertEquals(
            "su -c 'ls '\\''/data/my dir'\\'''",
            DeviceRootAccess.wrapSuCommand(cmd, SuFlavor.DashC)
        )
    }

    @Test
    fun parsesAospZeroProbe() {
        val status = DeviceRootAccess.parsePrivilegeProbe(
            """
            uid=2000
            debuggable=1
            buildType=userdebug
            suPath=/system/xbin/su
            suZeroUid=0
            """.trimIndent()
        )
        assertEquals(2000, status.uid)
        assertFalse(status.isAdbRoot)
        assertTrue(status.debuggable)
        assertEquals("userdebug", status.buildType)
        assertEquals("/system/xbin/su", status.suPath)
        assertEquals(SuFlavor.AospZero, status.suFlavor)
        assertTrue(status.canRestartAdbRoot)
        assertTrue(status.canUseSu)
    }

    @Test
    fun parsesDashCProbe() {
        val status = DeviceRootAccess.parsePrivilegeProbe(
            """
            uid=2000
            debuggable=0
            buildType=user
            suPath=/system/bin/su
            suZeroUid=
            suDashCUid=0
            """.trimIndent()
        )
        assertFalse(status.isAdbRoot)
        assertFalse(status.canRestartAdbRoot)
        assertTrue(status.canUseSu)
        assertEquals(SuFlavor.DashC, status.suFlavor)
    }

    @Test
    fun parsesAlreadyRootProbe() {
        val status = DeviceRootAccess.parsePrivilegeProbe(
            """
            uid=0
            debuggable=1
            buildType=userdebug
            suPath=/system/xbin/su
            """.trimIndent()
        )
        assertTrue(status.isAdbRoot)
        assertFalse(status.canRestartAdbRoot)
        assertFalse(status.canUseSu)
        assertNull(status.suFlavor)
    }

    @Test
    fun parsesRestartAdbRootResponses() {
        assertTrue(DeviceRootAccess.parseRestartAdbRootOutput("adbd is already running as root"))
        assertFalse(DeviceRootAccess.parseRestartAdbRootOutput("restarting adbd as root"))
        assertFailsWith<IOException> {
            DeviceRootAccess.parseRestartAdbRootOutput("adbd cannot run as root in production builds")
        }
    }

    @Test
    fun buildsAtomicWriteScriptWithoutTruncatingTarget() {
        val script = DeviceRootAccess.buildAtomicWriteScript(
            stagedPath = "/data/local/tmp/.easyadb-write-1/file.xml",
            remotePath = "/data/data/pkg/shared_prefs/file.xml",
            tempPath = "/data/data/pkg/shared_prefs/.easyadb-tmp-1",
            expectedVersion = DeviceFileVersion(100, 200, 300)
        )
        assertFalse(script.contains("> '/data/data/pkg/shared_prefs/file.xml'"))
        assertTrue(script.contains("mv -f --"))
        assertTrue(script.contains("EASYADB_CONFLICT"))
        assertTrue(script.contains("chcon"))
        assertTrue(script.contains("chown"))
        assertTrue(script.contains("chmod"))
        assertTrue(script.contains("tr -d"))
    }

    @Test
    fun parsesRemoteFileStatKindsAndVersions() {
        val regular = DeviceRootAccess.parseRemoteFileStat("regular file|123|456|789")
        assertEquals(RemoteFileKind.RegularFile, regular?.kind)
        assertEquals(123L, regular?.size)
        assertEquals(DeviceFileVersion(123, 456, 789), regular?.version)
        assertEquals(RemoteFileKind.Special, DeviceRootAccess.parseRemoteFileStat("fifo|0|456|789")?.kind)
        assertEquals(RemoteFileKind.Directory, DeviceRootAccess.parseRemoteFileStat("directory|4096|1|2")?.kind)
        assertEquals(RemoteFileKind.Missing, DeviceRootAccess.parseRemoteFileStat("MISSING")?.kind)
    }
}
