package me.newbieeming.module

import org.jetbrains.skiko.OS
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppUpdaterTest {

    @Test
    fun `semver parses standard and prefixed versions`() {
        assertEquals(SemVer(2, 0, 0), SemVer.parse("2.0.0"))
        assertEquals(SemVer(2, 1, 3), SemVer.parse("v2.1.3"))
        assertEquals(SemVer(2, 1, 0, "beta.1"), SemVer.parse("V2.1.0-beta.1+build123"))
        assertNull(SemVer.parse(""))
        assertNull(SemVer.parse("invalid-tag"))
    }

    @Test
    fun `semver ordering compares major minor patch and prerelease`() {
        val v200 = SemVer.parse("2.0.0")!!
        val v201 = SemVer.parse("v2.0.1")!!
        val v210Beta = SemVer.parse("2.1.0-beta.1")!!
        val v210 = SemVer.parse("2.1.0")!!

        assertTrue(v200 < v201)
        assertTrue(v201 < v210Beta)
        assertTrue(v210Beta < v210)
    }

    @Test
    fun `parseChecksums extracts lowercase sha256 by filename`() {
        val sample = """
            # comment line
            A1B2C3D4E5F60718293A4B5C6D7E8F901234567890ABCDEF1234567890ABCDEF  EasyADB-2.1.0.msi
            0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef *release-artifacts/EasyADB-2.1.0-windows-x64-portable.zip
            invalid_hash  ignored.zip
        """.trimIndent()

        val map = AppUpdater.parseChecksums(sample)
        assertEquals(2, map.size)
        assertEquals(
            "a1b2c3d4e5f60718293a4b5c6d7e8f901234567890abcdef1234567890abcdef",
            map["easyadb-2.1.0.msi"]
        )
        assertEquals(
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
            map["easyadb-2.1.0-windows-x64-portable.zip"]
        )
    }

    @Test
    fun `selectBestAsset prefers matching install kind and architecture`() {
        val assets = listOf(
            GitHubAsset("checksums.txt"),
            GitHubAsset("EasyADB-2.1.0.msi"),
            GitHubAsset("EasyADB-2.1.0-windows-x64-portable.zip"),
            GitHubAsset("EasyADB-2.1.0-windows-arm64-portable.zip"),
            GitHubAsset("EasyADB-2.1.0.dmg"),
            GitHubAsset("EasyADB-2.1.0-macos-arm64-portable.zip"),
            GitHubAsset("EasyADB-2.1.0.deb"),
            GitHubAsset("EasyADB-2.1.0-linux-x64-portable.zip")
        )

        val winPortable = AppUpdater.selectBestAsset(assets, OS.Windows, "x64", InstallKind.WindowsPortable)
        assertNotNull(winPortable)
        assertEquals("EasyADB-2.1.0-windows-x64-portable.zip", winPortable.name)

        val winMsi = AppUpdater.selectBestAsset(assets, OS.Windows, "x64", InstallKind.WindowsMsi)
        assertNotNull(winMsi)
        assertEquals("EasyADB-2.1.0.msi", winMsi.name)

        val macPortable = AppUpdater.selectBestAsset(assets, OS.MacOS, "arm64", InstallKind.MacOsPortable)
        assertNotNull(macPortable)
        assertEquals("EasyADB-2.1.0-macos-arm64-portable.zip", macPortable.name)

        val linuxDeb = AppUpdater.selectBestAsset(assets, OS.Linux, "x64", InstallKind.LinuxDeb)
        assertNotNull(linuxDeb)
        assertEquals("EasyADB-2.1.0.deb", linuxDeb.name)
    }

    @Test
    fun `detectInstallKind identifies dev java executable as DevOrUnknown`() {
        val devExe = Path.of("C:/Users/Test/.jdks/jdk-17/bin/java.exe")
        assertEquals(InstallKind.DevOrUnknown, AppUpdater.detectInstallKind(OS.Windows, devExe))
    }

    @Test
    fun `parseExpandedAssetsHtml extracts release assets for tag`() {
        val html = """
            <ul>
              <li><a href="/newbieeming/EasyADB/releases/download/2.0.2/EasyADB-2.0.2.msi">MSI</a></li>
              <li><a href="/newbieeming/EasyADB/releases/download/2.0.2/EasyADB-2.0.2-windows-x64-portable.zip">ZIP</a></li>
              <li><a href="/newbieeming/EasyADB/releases/download/2.0.2/checksums.txt">checksums</a></li>
            </ul>
        """.trimIndent()
        val assets = AppUpdater.parseExpandedAssetsHtml(html, "2.0.2")
        assertEquals(3, assets.size)
        assertEquals("EasyADB-2.0.2.msi", assets[0].name)
        assertEquals(
            "https://github.com/newbieeming/EasyADB/releases/download/2.0.2/EasyADB-2.0.2-windows-x64-portable.zip",
            assets[1].browserDownloadUrl
        )
    }

    @Test
    fun `extractChangelogNotes extracts matching version section`() {
        val md = """
            # Changelog

            ## [2.0.2] - 2026-12-13

            ### Added
            - Tray badge & quick card

            ---

            ## [2.0.1] - 2026-12-13
            - Updater
        """.trimIndent()
        val notes = AppUpdater.extractChangelogNotes(md, "2.0.2")
        assertTrue(notes.contains("Tray badge & quick card"))
        assertTrue(!notes.contains("Updater"))
    }

    @Test
    fun `findCachedDownload reuses verified package and deletes corrupted cache`() {
        val dir = Files.createTempDirectory("easyadb-updater-cache-test")
        try {
            val payload = "easyadb-dmg-payload-2.0.4".toByteArray()
            val file = dir.resolve("EasyADB-2.0.4.dmg")
            Files.write(file, payload)
            val hash = AppUpdater.computeSha256(file)

            val validInfo = UpdateInfo(
                version = "2.0.4",
                tagName = "2.0.4",
                title = "2.0.4",
                releaseNotes = "",
                htmlUrl = "",
                publishedAt = "",
                prerelease = false,
                asset = GitHubAsset(name = "EasyADB-2.0.4.dmg", size = payload.size.toLong()),
                sha256 = hash,
                installKind = InstallKind.MacOsDmg
            )
            assertEquals(file.normalize(), AppUpdater.findCachedDownload(validInfo, dir))

            val wrongSizeInfo = validInfo.copy(
                asset = GitHubAsset(name = "EasyADB-2.0.4.dmg", size = payload.size.toLong() + 10L)
            )
            assertNull(AppUpdater.findCachedDownload(wrongSizeInfo, dir))
            assertFalse(Files.exists(file))

            Files.write(file, payload)
            val wrongHashInfo = validInfo.copy(sha256 = "0".repeat(64))
            assertNull(AppUpdater.findCachedDownload(wrongHashInfo, dir))
            assertFalse(Files.exists(file))
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `resolveMacAppBundle and preferredInstallAction cover macOS self-update and fallback`() {
        val appExe = Path.of("/Applications/EasyADB.app/Contents/MacOS/EasyADB")
        val bundle = AppUpdater.resolveMacAppBundle(appExe)
        assertEquals(Path.of("/Applications/EasyADB.app"), bundle)
        assertNull(AppUpdater.resolveMacAppBundle(Path.of("/Users/dev/.jdks/jdk-17/bin/java")))

        val macDmgInfo = UpdateInfo(
            version = "2.0.4",
            tagName = "2.0.4",
            title = "2.0.4",
            releaseNotes = "",
            htmlUrl = "",
            publishedAt = "",
            prerelease = false,
            asset = GitHubAsset(name = "EasyADB-2.0.4.dmg"),
            sha256 = null,
            installKind = InstallKind.MacOsDmg
        )

        assertEquals(
            InstallAction.SelfUpdateAndRestart,
            AppUpdater.preferredInstallAction(
                info = macDmgInfo,
                os = OS.MacOS,
                executablePath = appExe,
                existsCheck = { true },
                isWritableCheck = { true }
            )
        )
        assertEquals(
            InstallAction.LaunchInstallerAndExit,
            AppUpdater.preferredInstallAction(
                info = macDmgInfo,
                os = OS.MacOS,
                executablePath = appExe,
                existsCheck = { true },
                isWritableCheck = { false }
            )
        )
        assertEquals(
            InstallAction.OpenExternalInstaller,
            AppUpdater.preferredInstallAction(
                info = macDmgInfo.copy(installKind = InstallKind.DevOrUnknown),
                os = OS.MacOS,
                executablePath = Path.of("/Users/dev/.jdks/jdk-17/bin/java")
            )
        )

        val macPortableInfo = macDmgInfo.copy(
            asset = GitHubAsset(name = "EasyADB-2.0.4-macos-arm64-portable.zip"),
            installKind = InstallKind.MacOsPortable
        )
        assertEquals(
            InstallAction.SelfUpdateAndRestart,
            AppUpdater.preferredInstallAction(
                info = macPortableInfo,
                os = OS.MacOS,
                executablePath = Path.of("/Users/test/Apps/EasyADB.app/Contents/MacOS/EasyADB"),
                existsCheck = { true },
                isWritableCheck = { true }
            )
        )
    }

    @Test
    fun `buildMacSelfUpdateScript quotes paths and includes dmg mount, rollback and relaunch`() {
        val script = AppUpdater.buildMacSelfUpdateScript(
            pid = 4242L,
            packageFile = Path.of("/Users/cheng/App's Dir/EasyADB-2.0.4.dmg"),
            targetApp = Path.of("/Applications/EasyADB.app"),
            stagingDir = Path.of("/tmp/easyadb staging"),
            scriptPath = Path.of("/tmp/easyadb-update.sh"),
            logFile = Path.of("/tmp/updates/last-update.log"),
            isDmg = true
        )
        assertTrue(script.contains("PID='4242'"))
        assertTrue(script.contains("'/Users/cheng/App'\\''s Dir/EasyADB-2.0.4.dmg'"))
        assertTrue(script.contains("hdiutil attach -nobrowse -readonly -mountpoint"))
        assertTrue(script.contains("ditto \"\$SRC_APP\" \"\$NEW_APP\""))
        assertTrue(script.contains("mv \"\$BACKUP_APP\" \"\$TARGET_APP\""))
        assertTrue(script.contains("rm -rf \"\$NEW_APP\""))
        assertTrue(script.contains("open -n \"\$TARGET_APP\""))
        if (org.jetbrains.skiko.hostOs.isMacOS) {
            val tmp = Files.createTempFile("easyadb-script-syntax-", ".sh")
            try {
                Files.writeString(tmp, script)
                val rc = ProcessBuilder("/bin/sh", "-n", tmp.toString()).start().waitFor()
                assertEquals(0, rc, "Generated macOS update script failed /bin/sh -n syntax check")
            } finally {
                Files.deleteIfExists(tmp)
            }
        }
    }
}
