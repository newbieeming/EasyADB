package me.newbieeming.module

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.jetbrains.skiko.OS
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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
    fun `extractPackageVersion parses updater packages and ignores non-package files`() {
        assertEquals(SemVer(2, 0, 6), AppUpdater.extractPackageVersion("EasyADB-2.0.6.msi"))
        assertEquals(SemVer(2, 0, 6), AppUpdater.extractPackageVersion("EasyADB-2.0.6.dmg"))
        assertEquals(SemVer(2, 0, 6), AppUpdater.extractPackageVersion("EasyADB-2.0.6.deb"))
        assertEquals(SemVer(2, 0, 4), AppUpdater.extractPackageVersion("easyadb_2.0.4-1_amd64.deb"))
        assertEquals(SemVer(2, 0, 6), AppUpdater.extractPackageVersion("easyadb_2.0.6-1_arm64.deb"))
        assertEquals(SemVer(2, 0, 4), AppUpdater.extractPackageVersion("easyadb_2.0.4_amd64.deb"))
        assertEquals(
            SemVer(2, 0, 7, "beta.1"),
            AppUpdater.extractPackageVersion("easyadb_2.0.7-beta.1-1_amd64.deb")
        )
        assertEquals(SemVer(2, 0, 6), AppUpdater.extractPackageVersion("EasyADB-2.0.6-windows-x64-portable.zip"))
        assertEquals(SemVer(2, 0, 6), AppUpdater.extractPackageVersion("EasyADB-2.0.6-linux-x64-portable.tar.gz"))
        assertEquals(SemVer(2, 0, 6), AppUpdater.extractPackageVersion("EasyADB-2.0.6-setup.exe"))
        assertEquals(SemVer(2, 0, 6), AppUpdater.extractPackageVersion("EasyADB-2.0.6-portable.zip"))
        assertEquals(
            SemVer(2, 0, 7, "beta.1"),
            AppUpdater.extractPackageVersion("EasyADB-2.0.7-beta.1-windows-x64-setup.exe")
        )
        assertEquals(
            SemVer(2, 0, 7, "rc.2"),
            AppUpdater.extractPackageVersion("easyadb-2.0.7-rc.2-macos-arm64-portable.zip")
        )

        assertNull(AppUpdater.extractPackageVersion("last-update.log"))
        assertNull(AppUpdater.extractPackageVersion("checksums.txt"))
        assertNull(AppUpdater.extractPackageVersion("EasyADB-2.0.6.msi.part"))
        assertNull(AppUpdater.extractPackageVersion("OtherApp-2.0.6.msi"))
        assertNull(AppUpdater.extractPackageVersion("EasyADB-notes.zip"))
        assertNull(AppUpdater.extractPackageVersion("EasyADB-2.0.6-logs.zip"))
        assertNull(AppUpdater.extractPackageVersion("EasyADB-2.0.6-backup.tar.gz"))
        assertNull(AppUpdater.extractPackageVersion("EasyADB-2.0.6-tool.exe"))
    }

    @Test
    fun `cleanupStaleFiles removes all older packages once any older package exceeds 7 days`() {
        val dir = Files.createTempDirectory("easyadb-cleanup-expired-test")
        try {
            val nowMs = 1_800_000_000_000L
            val dayMs = 24L * 3600L * 1000L
            val hourMs = 3600L * 1000L

            val oldExpiredDeb = Files.writeString(dir.resolve("easyadb_2.0.4-1_amd64.deb"), "old-deb")
            Files.setLastModifiedTime(oldExpiredDeb, FileTime.fromMillis(nowMs - 8 * dayMs))

            val oldRecent = Files.writeString(dir.resolve("EasyADB-2.0.5-windows-x64-portable.zip"), "old2")
            Files.setLastModifiedTime(oldRecent, FileTime.fromMillis(nowMs - 2 * dayMs))

            val currentPkg = Files.writeString(dir.resolve("EasyADB-2.0.6.msi"), "cur")
            Files.setLastModifiedTime(currentPkg, FileTime.fromMillis(nowMs - 10 * dayMs))

            val currentDeb = Files.writeString(dir.resolve("easyadb_2.0.6-1_amd64.deb"), "cur-deb")
            Files.setLastModifiedTime(currentDeb, FileTime.fromMillis(nowMs - 10 * dayMs))

            val newerPkg = Files.writeString(dir.resolve("EasyADB-2.0.7-windows-x64-setup.exe"), "new")
            Files.setLastModifiedTime(newerPkg, FileTime.fromMillis(nowMs - 10 * dayMs))

            val userLogsZip = Files.writeString(dir.resolve("EasyADB-2.0.6-logs.zip"), "user-logs")
            Files.setLastModifiedTime(userLogsZip, FileTime.fromMillis(nowMs - 10 * dayMs))

            val logFile = Files.writeString(dir.resolve("last-update.log"), "log")
            Files.setLastModifiedTime(logFile, FileTime.fromMillis(nowMs - 30 * dayMs))

            val stalePartFile = Files.writeString(dir.resolve("EasyADB-2.0.7.msi.123.part"), "stale-part")
            Files.setLastModifiedTime(stalePartFile, FileTime.fromMillis(nowMs - 2 * hourMs))

            val activePartFile = Files.writeString(dir.resolve("EasyADB-2.0.7.msi.456.part"), "active-part")
            Files.setLastModifiedTime(activePartFile, FileTime.fromMillis(nowMs - 5 * 60_000L))

            val staleStaging = Files.createDirectories(dir.resolve("staging-1000"))
            Files.writeString(staleStaging.resolve("temp.txt"), "stale")
            Files.setLastModifiedTime(staleStaging, FileTime.fromMillis(nowMs - 25 * hourMs))

            val freshStaging = Files.createDirectories(dir.resolve("staging-2000"))
            Files.writeString(freshStaging.resolve("temp.txt"), "fresh")
            Files.setLastModifiedTime(freshStaging, FileTime.fromMillis(nowMs - 2 * hourMs))

            AppUpdater.cleanupStaleFiles(currentVersion = "2.0.6", baseDir = dir, nowMs = nowMs)

            assertFalse(Files.exists(oldExpiredDeb), "Expired old DEB package should be deleted")
            assertFalse(Files.exists(oldRecent), "All old packages < currentVersion should be deleted once threshold triggers")
            assertTrue(Files.exists(currentPkg), "Package == currentVersion must be preserved")
            assertTrue(Files.exists(currentDeb), "DEB package == currentVersion must be preserved")
            assertTrue(Files.exists(newerPkg), "Package > currentVersion must be preserved")
            assertTrue(Files.exists(userLogsZip), "Non-installer zip like EasyADB-2.0.6-logs.zip must never be deleted")
            assertTrue(Files.exists(logFile), "last-update.log must never be deleted")
            assertFalse(Files.exists(stalePartFile), "Stale .part file > 1h old should be deleted")
            assertTrue(Files.exists(activePartFile), "Recent .part file < 1h old from concurrent instance must be preserved")
            assertFalse(Files.exists(staleStaging), "staging-* dir > 24h old should be deleted")
            assertTrue(Files.exists(freshStaging), "staging-* dir <= 24h old should be preserved")
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `cleanupStaleFiles keeps older packages when none exceed 7 days`() {
        val dir = Files.createTempDirectory("easyadb-cleanup-recent-test")
        try {
            val nowMs = 1_800_000_000_000L
            val dayMs = 24L * 3600L * 1000L
            val hourMs = 3600L * 1000L

            val old6d = Files.writeString(dir.resolve("EasyADB-2.0.4.msi"), "old")
            Files.setLastModifiedTime(old6d, FileTime.fromMillis(nowMs - 6 * dayMs))

            val old2d = Files.writeString(dir.resolve("EasyADB-2.0.5.msi"), "old2")
            Files.setLastModifiedTime(old2d, FileTime.fromMillis(nowMs - 2 * dayMs))

            val stalePartFile = Files.writeString(dir.resolve("EasyADB-2.0.7.zip.part"), "part")
            Files.setLastModifiedTime(stalePartFile, FileTime.fromMillis(nowMs - 2 * hourMs))

            AppUpdater.cleanupStaleFiles(currentVersion = "2.0.6", baseDir = dir, nowMs = nowMs)

            assertTrue(Files.exists(old6d), "Older packages should be kept when none exceed 7 days")
            assertTrue(Files.exists(old2d), "Older packages should be kept when none exceed 7 days")
            assertFalse(Files.exists(stalePartFile), "Stale .part file should still be deleted")
        } finally {
            dir.toFile().deleteRecursively()
        }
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
            GitHubAsset("EasyADB-2.1.0-windows-x64-setup.exe"),
            GitHubAsset("EasyADB-2.1.0-windows-x64-portable.zip"),
            GitHubAsset("EasyADB-2.1.0-windows-arm64-portable.zip"),
            GitHubAsset("EasyADB-2.1.0.dmg"),
            GitHubAsset("EasyADB-2.1.0-macos-arm64-portable.zip"),
            GitHubAsset("EasyADB-2.1.0.deb"),
            GitHubAsset("EasyADB-2.1.0-linux-x64-portable.tar.gz"),
            GitHubAsset("EasyADB-2.1.0-linux-x64-portable.zip")
        )

        val winPortable = AppUpdater.selectBestAsset(assets, OS.Windows, "x64", InstallKind.WindowsPortable)
        assertNotNull(winPortable)
        assertEquals("EasyADB-2.1.0-windows-x64-portable.zip", winPortable.name)

        val winMsi = AppUpdater.selectBestAsset(assets, OS.Windows, "x64", InstallKind.WindowsMsi)
        assertNotNull(winMsi)
        assertEquals("EasyADB-2.1.0-windows-x64-setup.exe", winMsi.name)

        val winInno = AppUpdater.selectBestAsset(assets, OS.Windows, "x64", InstallKind.WindowsInno)
        assertNotNull(winInno)
        assertEquals("EasyADB-2.1.0-windows-x64-setup.exe", winInno.name)

        val macPortable = AppUpdater.selectBestAsset(assets, OS.MacOS, "arm64", InstallKind.MacOsPortable)
        assertNotNull(macPortable)
        assertEquals("EasyADB-2.1.0-macos-arm64-portable.zip", macPortable.name)

        val linuxDeb = AppUpdater.selectBestAsset(assets, OS.Linux, "x64", InstallKind.LinuxDeb)
        assertNotNull(linuxDeb)
        assertEquals("EasyADB-2.1.0.deb", linuxDeb.name)

        val linuxPortable = AppUpdater.selectBestAsset(assets, OS.Linux, "x64", InstallKind.LinuxPortable)
        assertNotNull(linuxPortable)
        assertEquals("EasyADB-2.1.0-linux-x64-portable.tar.gz", linuxPortable.name)

        val linuxZipOnly = AppUpdater.selectBestAsset(
            assets.filterNot { it.name.endsWith(".tar.gz") },
            OS.Linux,
            "x64",
            InstallKind.LinuxPortable
        )
        assertNotNull(linuxZipOnly)
        assertEquals("EasyADB-2.1.0-linux-x64-portable.zip", linuxZipOnly.name)

        // Strict architecture matching: never pick mismatched CPU arch
        assertNull(
            AppUpdater.selectBestAsset(
                listOf(GitHubAsset("EasyADB-2.1.0-macos-arm64-portable.zip")),
                OS.MacOS,
                "x64",
                InstallKind.MacOsPortable
            )
        )
        assertNull(
            AppUpdater.selectBestAsset(
                listOf(
                    GitHubAsset("EasyADB-2.1.0-linux-x64-portable.tar.gz"),
                    GitHubAsset("easyadb_2.1.0-1_amd64.deb")
                ),
                OS.Linux,
                "arm64",
                InstallKind.LinuxPortable
            )
        )
        assertNull(
            AppUpdater.selectBestAsset(
                listOf(GitHubAsset("easyadb_2.1.0-1_amd64.deb")),
                OS.Linux,
                "arm64",
                InstallKind.LinuxDeb
            )
        )
        assertNull(
            AppUpdater.selectBestAsset(
                listOf(GitHubAsset("EasyADB-2.1.0-windows-x64-setup.exe")),
                OS.Windows,
                "arm64",
                InstallKind.WindowsInno
            )
        )

        // Legacy Windows MSI installations seamlessly migrate to Inno Setup (.exe), while falling back to .msi
        // only when no compatible -setup.exe is published; WindowsInno and WindowsPortable remain strictly isolated.
        val winMsiToExe = AppUpdater.selectBestAsset(
            listOf(
                GitHubAsset("EasyADB-2.1.0-windows-x64-setup.exe"),
                GitHubAsset("EasyADB-2.1.0-windows-x64-portable.zip")
            ),
            OS.Windows,
            "x64",
            InstallKind.WindowsMsi
        )
        assertNotNull(winMsiToExe)
        assertEquals("EasyADB-2.1.0-windows-x64-setup.exe", winMsiToExe.name)

        val winMsiLegacyFallback = AppUpdater.selectBestAsset(
            listOf(
                GitHubAsset("EasyADB-2.1.0.msi"),
                GitHubAsset("EasyADB-2.1.0-windows-x64-portable.zip")
            ),
            OS.Windows,
            "x64",
            InstallKind.WindowsMsi
        )
        assertNotNull(winMsiLegacyFallback)
        assertEquals("EasyADB-2.1.0.msi", winMsiLegacyFallback.name)

        assertNull(
            AppUpdater.selectBestAsset(
                listOf(GitHubAsset("EasyADB-2.1.0-windows-x64-portable.zip")),
                OS.Windows,
                "x64",
                InstallKind.WindowsMsi
            )
        )
        assertNull(
            AppUpdater.selectBestAsset(
                listOf(
                    GitHubAsset("EasyADB-2.1.0.msi"),
                    GitHubAsset("EasyADB-2.1.0-windows-x64-portable.zip")
                ),
                OS.Windows,
                "x64",
                InstallKind.WindowsInno
            )
        )
        assertNull(
            AppUpdater.selectBestAsset(
                listOf(
                    GitHubAsset("EasyADB-2.1.0.msi"),
                    GitHubAsset("EasyADB-2.1.0-windows-x64-setup.exe")
                ),
                OS.Windows,
                "x64",
                InstallKind.WindowsPortable
            )
        )
    }

    @Test
    fun `detectInstallKind prioritizes portable marker, then Inno, then Windows MSI registry, then legacy heuristics`() {
        val devExe = Path.of("C:/Users/Test/.jdks/jdk-17/bin/java.exe")
        assertEquals(InstallKind.DevOrUnknown, AppUpdater.detectInstallKind(OS.Windows, devExe))

        val tempDir = Files.createTempDirectory("easyadb-install-detect-test")
        try {
            val exe = Files.writeString(tempDir.resolve("EasyADB.exe"), "")
            // Legacy portable without .portable marker (writable non-ProgramFiles, no Inno, no MSI)
            assertEquals(
                InstallKind.WindowsPortable,
                AppUpdater.detectInstallKind(OS.Windows, exe, windowsMsiCheck = { false })
            )

            // Custom-path MSI installed into a writable non-ProgramFiles dir is detected via MSI registry
            assertEquals(
                InstallKind.WindowsMsi,
                AppUpdater.detectInstallKind(OS.Windows, exe, windowsMsiCheck = { true })
            )

            // Inno uninstaller identifies WindowsInno
            Files.writeString(tempDir.resolve("unins000.exe"), "")
            assertEquals(
                InstallKind.WindowsInno,
                AppUpdater.detectInstallKind(OS.Windows, exe, windowsMsiCheck = { false })
            )

            // Explicit .portable marker always wins (even if dir is read-only or inside Program Files)
            Files.writeString(tempDir.resolve(AppUpdater.PORTABLE_MARKER_FILE), "portable\n")
            assertEquals(
                InstallKind.WindowsPortable,
                AppUpdater.detectInstallKind(
                    os = OS.Windows,
                    executablePath = exe,
                    isWritableCheck = { false },
                    windowsMsiCheck = { true }
                )
            )
        } finally {
            tempDir.toFile().deleteRecursively()
        }

        val programFilesExe = Path.of("C:/Program Files/EasyADB/EasyADB.exe")
        assertEquals(
            InstallKind.WindowsPortable,
            AppUpdater.detectInstallKind(
                os = OS.Windows,
                executablePath = programFilesExe,
                portableMarkerCheck = { true },
                innoUninstallerCheck = { false },
                windowsMsiCheck = { false },
                isWritableCheck = { false }
            )
        )
        assertEquals(
            InstallKind.WindowsMsi,
            AppUpdater.detectInstallKind(
                os = OS.Windows,
                executablePath = Path.of("D:/Apps/EasyADB/EasyADB.exe"),
                portableMarkerCheck = { false },
                innoUninstallerCheck = { false },
                windowsMsiCheck = { false },
                isWritableCheck = { false }
            )
        )
        assertEquals(
            InstallKind.WindowsInno,
            AppUpdater.detectInstallKind(
                os = OS.Windows,
                executablePath = Path.of("D:/Apps/EasyADB/EasyADB.exe"),
                portableMarkerCheck = { false },
                innoUninstallerCheck = { true },
                windowsMsiCheck = { false },
                isWritableCheck = { false }
            )
        )

        // Linux & macOS honor explicit .portable marker even under /opt or /Applications
        assertEquals(
            InstallKind.LinuxPortable,
            AppUpdater.detectInstallKind(
                os = OS.Linux,
                executablePath = Path.of("/opt/EasyADB/bin/EasyADB"),
                portableMarkerCheck = { true }
            )
        )
        assertEquals(
            InstallKind.LinuxDeb,
            AppUpdater.detectInstallKind(
                os = OS.Linux,
                executablePath = Path.of("/opt/easyadb/bin/EasyADB"),
                portableMarkerCheck = { false }
            )
        )
        assertEquals(
            InstallKind.MacOsPortable,
            AppUpdater.detectInstallKind(
                os = OS.MacOS,
                executablePath = Path.of("/Applications/EasyADB.app/Contents/MacOS/EasyADB"),
                portableMarkerCheck = { true }
            )
        )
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

            // HTML fallback with unknown size AND missing sha256 must never trust an unverified file
            Files.write(file, payload)
            val unverifiedInfo = validInfo.copy(
                asset = GitHubAsset(name = "EasyADB-2.0.4.dmg", size = 0L),
                sha256 = null
            )
            assertNull(AppUpdater.findCachedDownload(unverifiedInfo, dir))
            assertTrue(Files.exists(file), "Unverified lookup should decline reuse without deleting unrelated file")
        } finally {
            dir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `preferredInstallAction routes Windows, macOS, Linux, and DevOrUnknown cleanly`() {
        val appExe = Path.of("/Applications/EasyADB.app/Contents/MacOS/EasyADB")
        val bundle = AppUpdater.resolveMacAppBundle(appExe)
        assertEquals(Path.of("/Applications/EasyADB.app").toAbsolutePath().normalize(), bundle)
        assertNull(AppUpdater.resolveMacAppBundle(Path.of("/Users/dev/.jdks/jdk-17/bin/java")))

        val macDmgInfo = UpdateInfo(
            version = "2.0.7",
            tagName = "2.0.7",
            title = "2.0.7",
            releaseNotes = "",
            htmlUrl = "",
            publishedAt = "",
            prerelease = false,
            asset = GitHubAsset(name = "EasyADB-2.0.7.dmg"),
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
                isWritableCheck = { true },
                isReadOnlyMacCheck = { false }
            )
        )
        assertEquals(
            InstallAction.SelfUpdateAndRestart,
            AppUpdater.preferredInstallAction(
                info = macDmgInfo,
                os = OS.MacOS,
                executablePath = appExe,
                existsCheck = { true },
                isWritableCheck = { false },
                isReadOnlyMacCheck = { false }
            )
        )
        // Read-only mounted DMG or App Translocation must not attempt in-place overwrite
        assertEquals(
            InstallAction.OpenExternalInstaller,
            AppUpdater.preferredInstallAction(
                info = macDmgInfo,
                os = OS.MacOS,
                executablePath = Path.of("/Volumes/EasyADB/EasyADB.app/Contents/MacOS/EasyADB"),
                existsCheck = { true },
                isWritableCheck = { false },
                isReadOnlyMacCheck = { true }
            )
        )
        assertTrue(
            AppUpdater.isReadOnlyOrTranslocatedMacApp(
                Path.of("/private/var/folders/xx/AppTranslocation/UUID/d/EasyADB.app"),
                isReadOnlyFileStoreCheck = { false }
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
            asset = GitHubAsset(name = "EasyADB-2.0.7-macos-arm64-portable.zip"),
            installKind = InstallKind.MacOsPortable
        )
        assertEquals(
            InstallAction.SelfUpdateAndRestart,
            AppUpdater.preferredInstallAction(
                info = macPortableInfo,
                os = OS.MacOS,
                executablePath = Path.of("/Users/test/Apps/EasyADB.app/Contents/MacOS/EasyADB"),
                existsCheck = { true },
                isWritableCheck = { false },
                isReadOnlyMacCheck = { false }
            )
        )

        val winMsiInfo = macDmgInfo.copy(
            asset = GitHubAsset(name = "EasyADB-2.0.7.msi"),
            installKind = InstallKind.WindowsMsi
        )
        assertEquals(
            InstallAction.SelfUpdateAndRestart,
            AppUpdater.preferredInstallAction(info = winMsiInfo, os = OS.Windows)
        )
        assertEquals(
            InstallAction.OpenExternalInstaller,
            AppUpdater.preferredInstallAction(
                info = winMsiInfo.copy(installKind = InstallKind.DevOrUnknown),
                os = OS.Windows
            )
        )

        val winInnoInfo = macDmgInfo.copy(
            asset = GitHubAsset(name = "EasyADB-2.0.7-windows-x64-setup.exe"),
            installKind = InstallKind.WindowsInno
        )
        assertEquals(
            InstallAction.SelfUpdateAndRestart,
            AppUpdater.preferredInstallAction(info = winInnoInfo, os = OS.Windows)
        )
        assertEquals(
            InstallAction.SelfUpdateAndRestart,
            AppUpdater.preferredInstallAction(
                info = winInnoInfo.copy(installKind = InstallKind.WindowsMsi),
                os = OS.Windows
            )
        )

        val winPortableInfo = macDmgInfo.copy(
            asset = GitHubAsset(name = "EasyADB-2.0.7-windows-x64-portable.zip"),
            installKind = InstallKind.WindowsPortable
        )
        assertEquals(
            InstallAction.SelfUpdateAndRestart,
            AppUpdater.preferredInstallAction(
                info = winPortableInfo,
                os = OS.Windows,
                executablePath = Path.of("D:/Tools/EasyADB/EasyADB.exe"),
                existsCheck = { true },
                isWritableCheck = { true }
            )
        )
        assertEquals(
            InstallAction.OpenDownloadedFile,
            AppUpdater.preferredInstallAction(
                info = winPortableInfo,
                os = OS.Windows,
                executablePath = Path.of("C:/Program Files/EasyADB/EasyADB.exe"),
                existsCheck = { true },
                isWritableCheck = { false }
            )
        )
        // Writable dir with read-only EasyADB.exe must also fall back safely
        val roExe = Path.of("D:/Tools/EasyADB/EasyADB.exe")
        assertEquals(
            InstallAction.OpenDownloadedFile,
            AppUpdater.preferredInstallAction(
                info = winPortableInfo,
                os = OS.Windows,
                executablePath = roExe,
                existsCheck = { true },
                isWritableCheck = { it != roExe.toAbsolutePath().normalize() }
            )
        )

        val linuxPortableInfo = macDmgInfo.copy(
            asset = GitHubAsset(name = "EasyADB-2.0.7-linux-x64-portable.tar.gz"),
            installKind = InstallKind.LinuxPortable
        )
        val linuxExe = Path.of("/home/test/EasyADB/bin/EasyADB")
        assertEquals(
            InstallAction.SelfUpdateAndRestart,
            AppUpdater.preferredInstallAction(
                info = linuxPortableInfo,
                os = OS.Linux,
                executablePath = linuxExe,
                existsCheck = { true },
                isWritableCheck = { true }
            )
        )
        assertEquals(
            InstallAction.OpenDownloadedFile,
            AppUpdater.preferredInstallAction(
                info = linuxPortableInfo,
                os = OS.Linux,
                executablePath = linuxExe,
                existsCheck = { true },
                isWritableCheck = { false }
            )
        )
        // Shared Linux prefixes like ~/.local or /usr/local must NEVER be resolved as EasyADB appRoot
        assertNull(
            AppUpdater.resolveLinuxAppRoot(
                Path.of("/home/test/.local/bin/EasyADB"),
                markerExistsCheck = { true }
            )
        )
        assertNull(
            AppUpdater.resolveLinuxAppRoot(
                Path.of("/usr/local/bin/EasyADB"),
                markerExistsCheck = { true }
            )
        )
        assertEquals(
            InstallAction.OpenDownloadedFile,
            AppUpdater.preferredInstallAction(
                info = linuxPortableInfo,
                os = OS.Linux,
                executablePath = Path.of("/home/test/.local/bin/EasyADB"),
                existsCheck = { true },
                isWritableCheck = { true }
            )
        )
    }

    @Test
    fun `buildWindowsMsiUpdateScript uses parameterized PS 5_1 safe COM probe, SHA256 verify, no-reboot and recovery`() {
        val script = AppUpdater.buildWindowsMsiUpdateScript()
        val curlyPath = Path.of("C:/Users/O\u2019Neil/AppData/Local/EasyADB/updates/EasyADB-2.0.7.msi")
        val args = AppUpdater.buildWindowsMsiUpdateArgs(
            pid = 4242L,
            msiFile = curlyPath,
            appExePath = Path.of("C:/Program Files/EasyADB/EasyADB.exe"),
            scriptPath = Path.of("C:/Temp/easyadb-msi-update.ps1"),
            logFile = Path.of("C:/Temp/last-update.log"),
            requiresElevation = true,
            expectedSha256 = "A".repeat(64)
        )
        // Zero user paths interpolated in script source (curly quotes are passed via CLI args only)
        assertFalse(script.contains("O\u2019Neil"))
        assertTrue(args.contains(curlyPath.toAbsolutePath().normalize().toString()))
        assertTrue(args.contains("-ExpectedSha256"))
        assertTrue(args.contains("a".repeat(64)))
        assertTrue(args.contains("-RequiresElevation"))

        assertTrue(script.contains("param("))
        assertTrue(script.contains("Invoke-ComMethod"))
        assertTrue(script.contains("InvokeMember"))
        assertTrue(script.contains("PSObject.BaseObject"))
        assertTrue(script.contains("Get-FileHash -LiteralPath \$MsiPath -Algorithm SHA256"))
        assertTrue(script.contains("Timed out waiting for EasyADB processes to exit"))
        assertTrue(script.contains("'/passive'"))
        assertTrue(script.contains("'/norestart'"))
        assertTrue(script.contains("'REBOOT=ReallySuppress'"))
        assertTrue(script.contains("'MSIRESTARTMANAGERCONTROL=Disable'"))
        assertTrue(script.contains("'MSIFASTINSTALL=7'"))
        assertTrue(script.contains("INSTALLDIR=\""))
        assertTrue(script.contains("WindowsInstaller.Installer"))
        assertTrue(script.contains("SELECT Name FROM _Storages WHERE Name ="))
        assertTrue(script.contains("TRANSFORMS=:\$lcid"))
        assertTrue(script.contains("elseif (\$exitCode -eq 3010)"))
        assertTrue(script.contains("Test-PendingRenameForDir"))
        assertTrue(script.contains("Start-EasyAdbIfPresent"))
        assertTrue(script.contains("'RunAs'"))
        assertTrue(script.contains("Remove-Item -LiteralPath \$ScriptPath"))
    }

    @Test
    fun `buildWindowsInnoUpdateScript uses parameterized args, scope flag, SHA256 verify, and UAC cancel recovery`() {
        val script = AppUpdater.buildWindowsInnoUpdateScript()
        val argsElevated = AppUpdater.buildWindowsInnoUpdateArgs(
            pid = 7777L,
            setupExe = Path.of("C:/Users/O\u2019Neil/EasyADB-2.0.7-windows-x64-setup.exe"),
            appExePath = Path.of("C:/Program Files/EasyADB/EasyADB.exe"),
            scriptPath = Path.of("C:/Temp/easyadb-inno-update.ps1"),
            logFile = Path.of("C:/Temp/last-update.log"),
            requiresElevation = true,
            expectedSha256 = "b".repeat(64)
        )
        assertTrue(argsElevated.contains("-RequiresElevation"))
        assertTrue(argsElevated.contains("1"))
        assertTrue(argsElevated.contains("-ExpectedSha256"))

        assertTrue(script.contains("param("))
        assertTrue(script.contains("Get-FileHash -LiteralPath \$SetupExe -Algorithm SHA256"))
        assertTrue(script.contains("'/ALLUSERS'"))
        assertTrue(script.contains("'/CURRENTUSER'"))
        assertTrue(script.contains("'/SILENT'"))
        assertTrue(script.contains("'/CLOSEAPPLICATIONS'"))
        assertTrue(script.contains("'/FORCECLOSEAPPLICATIONS'"))
        assertTrue(script.contains("'/NORESTART'"))
        assertTrue(script.contains("'/SUPPRESSMSGBOXES'"))
        assertTrue(script.contains("/DIR=\""))
        assertTrue(script.contains("TrimEnd('\\')"))
        assertTrue(script.contains("Programs\\EasyADB\\EasyADB.exe"))
        assertTrue(script.contains("Timed out waiting for EasyADB processes to exit"))
        assertTrue(script.contains("Start-EasyAdbIfPresent"))
        assertTrue(script.contains("Remove-Item -LiteralPath \$ScriptPath"))
    }

    @Test
    fun `requiresWindowsInnoElevation preserves per-machine scope for MSI migrations and custom-dir Inno upgrades`() {
        val customExe = Path.of("D:/Apps/EasyADB/EasyADB.exe")
        val programFilesExe = Path.of("C:/Program Files/EasyADB/EasyADB.exe")

        // Custom-path HKLM MSI must elevate (/ALLUSERS) so EasyADB.iss can uninstall the HKLM MSI cleanly
        assertTrue(
            AppUpdater.requiresWindowsInnoElevation(
                installKind = InstallKind.WindowsMsi,
                executablePath = customExe,
                innoScope = WindowsInstallScope.None,
                msiScope = WindowsInstallScope.PerMachine,
                inProgramFilesCheck = { false },
                isWritableCheck = { true }
            )
        )
        // Heuristic WindowsMsi fallback without explicit PerUser registration also elevates by default
        assertTrue(
            AppUpdater.requiresWindowsInnoElevation(
                installKind = InstallKind.WindowsMsi,
                executablePath = customExe,
                innoScope = WindowsInstallScope.None,
                msiScope = WindowsInstallScope.None,
                inProgramFilesCheck = { false },
                isWritableCheck = { true }
            )
        )
        // Explicit per-user HKCU MSI in a writable non-ProgramFiles dir stays /CURRENTUSER
        assertFalse(
            AppUpdater.requiresWindowsInnoElevation(
                installKind = InstallKind.WindowsMsi,
                executablePath = customExe,
                innoScope = WindowsInstallScope.None,
                msiScope = WindowsInstallScope.PerUser,
                inProgramFilesCheck = { false },
                isWritableCheck = { true }
            )
        )
        // Custom-dir system-wide Inno (migrated from HKLM MSI) must keep /ALLUSERS on subsequent updates
        assertTrue(
            AppUpdater.requiresWindowsInnoElevation(
                installKind = InstallKind.WindowsInno,
                executablePath = customExe,
                innoScope = WindowsInstallScope.PerMachine,
                msiScope = WindowsInstallScope.None,
                inProgramFilesCheck = { false },
                isWritableCheck = { true }
            )
        )
        // Standard per-user Inno install stays /CURRENTUSER unless in Program Files, read-only, or co-located with HKLM MSI
        assertFalse(
            AppUpdater.requiresWindowsInnoElevation(
                installKind = InstallKind.WindowsInno,
                executablePath = customExe,
                innoScope = WindowsInstallScope.PerUser,
                msiScope = WindowsInstallScope.None,
                inProgramFilesCheck = { false },
                isWritableCheck = { true }
            )
        )
        assertTrue(
            AppUpdater.requiresWindowsInnoElevation(
                installKind = InstallKind.WindowsInno,
                executablePath = programFilesExe,
                innoScope = WindowsInstallScope.None,
                msiScope = WindowsInstallScope.None,
                inProgramFilesCheck = { true },
                isWritableCheck = { true }
            )
        )
        assertTrue(
            AppUpdater.requiresWindowsInnoElevation(
                installKind = InstallKind.WindowsInno,
                executablePath = customExe,
                innoScope = WindowsInstallScope.None,
                msiScope = WindowsInstallScope.PerMachine,
                inProgramFilesCheck = { false },
                isWritableCheck = { true }
            )
        )
    }

    @Test
    fun `inno setup script keeps ASCII encoding and matches localized MSI migration messages`() {
        val issPath = Path.of("packaging/windows/EasyADB.iss")
        val issBytes = Files.readAllBytes(issPath)
        assertTrue(issBytes.all { (it.toInt() and 0xFF) < 0x80 }, "EasyADB.iss must stay pure ASCII to avoid ISCC ANSI decoding issues")
        val iss = String(issBytes, Charsets.US_ASCII)
        assertTrue(iss.contains("AppId={{" + AppUpdater.INNO_UNINSTALL_KEY.removeSuffix("_is1").removePrefix("{")))
        assertTrue(iss.contains("DefaultDirName={code:GetDefaultInstallDir}"))
        assertTrue(iss.contains("function IsGuidProductCode("))
        assertTrue(iss.contains("function IsVerifiedEasyAdbMsiEntry("))
        assertTrue(iss.contains("procedure StopRunningEasyAdbInDirs("))
        assertTrue(iss.contains("function HasPendingFileRenameForDirs("))
        assertTrue(iss.contains("function UninstallMsiProductCode("))
        assertTrue(iss.contains("function IsUpdatingIndependentUserInnoInstall("))
        assertTrue(iss.contains("procedure CancelButtonClick("))
        assertTrue(iss.contains("SaveStringsToUTF8File("))
        assertFalse(iss.contains("taskkill.exe"), "Must not globally kill unrelated EasyADB.exe instances")
        assertTrue(iss.contains("english.MsiMigrationRequiresAdmin="))
        assertTrue(iss.contains("english.MsiMigrationUninstallFailed="))
        assertTrue(iss.contains("english.MsiMigrationPendingReboot="))

        for (langFile in listOf(
            "packaging/windows/inno-langs/ChineseSimplified.isl",
            "packaging/windows/inno-langs/ChineseTraditional.isl"
        )) {
            val content = Files.readString(Path.of(langFile), Charsets.UTF_8)
            assertTrue(content.contains("MsiMigrationRequiresAdmin="), "$langFile missing MsiMigrationRequiresAdmin")
            assertTrue(content.contains("MsiMigrationUninstallFailed="), "$langFile missing MsiMigrationUninstallFailed")
            assertTrue(content.contains("MsiMigrationPendingReboot="), "$langFile missing MsiMigrationPendingReboot")
        }

        // Verify x86 and ambiguous multi-arch EXE assets are rejected on x64
        val badArchAssets = listOf(
            GitHubAsset(name = "EasyADB-2.0.8-windows-x86-setup.exe", browserDownloadUrl = "https://example.invalid/x86.exe", size = 50_000_000L),
            GitHubAsset(name = "EasyADB-2.0.8-windows-x64-arm64-setup.exe", browserDownloadUrl = "https://example.invalid/multi.exe", size = 50_000_000L),
            GitHubAsset(name = "EasyADB-2.0.8-windows-x64.msi", browserDownloadUrl = "https://example.invalid/x64.msi", size = 50_000_000L)
        )
        val picked = AppUpdater.selectBestAsset(
            assets = badArchAssets,
            os = OS.Windows,
            arch = "x64",
            installKind = InstallKind.WindowsMsi
        )
        assertEquals("EasyADB-2.0.8-windows-x64.msi", picked?.name)

        // Verify Inno self-updater passes /NOCANCEL and uses exact exe full-path comparison
        val innoScript = AppUpdater.buildWindowsInnoUpdateScript()
        assertTrue(innoScript.contains("'/NOCANCEL'"))
        assertTrue(innoScript.contains("[System.IO.Path]::GetFullPath("))
    }

    @Test
    fun `buildWindowsPortableUpdateScript aborts on timeout or locked exe and mirrors app and runtime`() {
        val script = AppUpdater.buildWindowsPortableUpdateScript()
        val args = AppUpdater.buildWindowsPortableUpdateArgs(
            pid = 8888L,
            sourceDir = Path.of("C:/Temp/staging/EasyADB"),
            targetDir = Path.of("D:/O\u2019Neil/EasyADB"),
            exeName = "EasyADB.exe",
            stagingDir = Path.of("C:/Temp/staging"),
            scriptPath = Path.of("C:/Temp/easyadb-update.ps1"),
            logFile = Path.of("C:/Temp/last-update.log")
        )
        assertTrue(args.contains("-PidToWait"))
        assertTrue(args.contains("8888"))
        assertFalse(script.contains("O\u2019Neil"))

        assertTrue(script.contains("param("))
        assertTrue(script.contains("Timed out waiting for EasyADB processes to exit"))
        assertTrue(script.contains("[System.IO.FileShare]::None"))
        assertTrue(script.contains("foreach (\$sub in @('app', 'runtime'))"))
        assertTrue(script.contains("robocopy"))
        assertTrue(script.contains("/MIR"))
        assertTrue(script.contains("\$LASTEXITCODE -ge 8"))
        assertTrue(script.contains("Start-Process -FilePath \$targetExe"))
        assertTrue(script.contains("Remove-Item -LiteralPath \$StagingDir"))
        assertTrue(script.contains("Remove-Item -LiteralPath \$ScriptPath"))

        if (org.jetbrains.skiko.hostOs.isWindows) {
            val dir = Files.createTempDirectory("easyadb-ps-ast-test")
            try {
                val scripts = mapOf(
                    "msi.ps1" to AppUpdater.buildWindowsMsiUpdateScript(),
                    "inno.ps1" to AppUpdater.buildWindowsInnoUpdateScript(),
                    "portable.ps1" to AppUpdater.buildWindowsPortableUpdateScript()
                )
                val paths = scripts.map { (name, content) ->
                    val file = dir.resolve(name)
                    Files.writeString(file, content)
                    file.toAbsolutePath().toString()
                }
                val joined = paths.joinToString(",") { "'" + it.replace("'", "''") + "'" }
                val psCmd = "\$errs = 0; foreach (\$p in @($joined)) { \$t = \$null; \$e = \$null; " +
                    "[void][System.Management.Automation.Language.Parser]::ParseFile(\$p, [ref]\$t, [ref]\$e); " +
                    "if (\$e.Count -gt 0) { Write-Error (\$p + ': ' + (\$e -join '; ')); \$errs += \$e.Count } }; exit \$errs"
                val proc = ProcessBuilder("powershell.exe", "-NoProfile", "-Command", psCmd)
                    .redirectErrorStream(true)
                    .start()
                val output = proc.inputStream.bufferedReader().readText()
                val rc = proc.waitFor()
                assertEquals(0, rc, "Generated Windows PowerShell scripts failed PS 5.1 AST syntax check:\n$output")
            } finally {
                dir.toFile().deleteRecursively()
            }
        }
    }

    @Test
    fun `buildMacSelfUpdateScript verifies checksum and arch and uses inline osascript without mutable swap script`() {
        assertEquals(
            "'/Users/cheng/App'\\''s Dir/EasyADB-2.0.4.dmg'",
            AppUpdater.shellQuote("/Users/cheng/App's Dir/EasyADB-2.0.4.dmg")
        )
        val macPkg = Path.of("/Users/cheng/App's Dir/EasyADB-2.0.4.dmg")
        val writableScript = AppUpdater.buildMacSelfUpdateScript(
            pid = 4242L,
            packageFile = macPkg,
            targetApp = Path.of("/Applications/EasyADB.app"),
            stagingDir = Path.of("/tmp/easyadb staging"),
            scriptPath = Path.of("/tmp/easyadb-update.sh"),
            logFile = Path.of("/tmp/updates/last-update.log"),
            isDmg = true,
            requiresAdmin = false,
            expectedSha256 = "c".repeat(64)
        )
        assertTrue(writableScript.contains("PID='4242'"))
        assertTrue(writableScript.contains(AppUpdater.shellQuote(macPkg.toAbsolutePath().normalize().toString())))
        assertTrue(writableScript.contains("App'\\''s Dir"))
        assertTrue(writableScript.contains("shasum -a 256"))
        assertTrue(writableScript.contains("lipo -archs"))
        assertTrue(writableScript.contains("hdiutil attach -nobrowse -readonly -mountpoint"))
        assertTrue(writableScript.contains("ditto \"\$SRC_APP\" \"\$NEW_APP\""))
        assertTrue(writableScript.contains("mv \"\$BACKUP_APP\" \"\$TARGET_APP\""))
        assertTrue(writableScript.contains("rm -rf \"\$NEW_APP\""))
        assertTrue(writableScript.contains("open -n \"\$TARGET_APP\""))
        assertFalse(writableScript.contains("osascript"))

        val adminScript = AppUpdater.buildMacSelfUpdateScript(
            pid = 4242L,
            packageFile = Path.of("/Users/cheng/App's Dir/EasyADB-2.0.7.dmg"),
            targetApp = Path.of("/Applications/EasyADB.app"),
            stagingDir = Path.of("/tmp/easyadb staging"),
            scriptPath = Path.of("/tmp/easyadb-update.sh"),
            logFile = Path.of("/tmp/updates/last-update.log"),
            isDmg = true,
            requiresAdmin = true,
            expectedSha256 = "d".repeat(64)
        )
        assertFalse(adminScript.contains("swap.sh"), "Must never write mutable swap.sh to user-writable staging dir")
        assertTrue(adminScript.contains("/usr/bin/osascript"))
        assertTrue(adminScript.contains("with administrator privileges"))
        assertTrue(adminScript.contains("Contents/Info.plist"))
        assertTrue(adminScript.contains("easyadb-swap"))
        assertTrue(adminScript.contains("Admin replacement cancelled or failed"))
        assertTrue(adminScript.contains("open -n \"\$TARGET_APP\""))

        if (org.jetbrains.skiko.hostOs.isMacOS) {
            for (script in listOf(writableScript, adminScript)) {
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

    @Test
    fun `buildLinuxPortableUpdateScript verifies EasyADB markers, stages on target fs, and supports rollback`() {
        val script = AppUpdater.buildLinuxPortableUpdateScript(
            pid = 5151L,
            sourceDir = Path.of("/tmp/staging/EasyADB"),
            targetDir = Path.of("/home/test/EasyADB"),
            relativeExePath = "bin/EasyADB",
            stagingDir = Path.of("/tmp/staging"),
            scriptPath = Path.of("/tmp/easyadb-linux-update.sh"),
            logFile = Path.of("/home/test/.easyAdb/updates/last-update.log")
        )
        assertTrue(script.contains("lib/app/EasyADB.cfg"))
        assertTrue(script.contains("lib/runtime"))
        assertTrue(script.contains("NEW_STAGE="))
        assertTrue(script.contains("BACKUP_STAGE="))
        assertTrue(script.contains("rollback()"))
        assertTrue(script.contains(".portable"))
        assertTrue(script.contains("[ -d \"\$TARGET_DIR/.portable\" ]"))
        assertFalse(script.contains("rm -rf \"\${'$'}TARGET_DIR/bin\"".replace("\${'$'}", "\$")))
        assertFalse(script.contains("rm -rf \"\$TARGET_DIR/\$sub\""))
    }

    @Test
    fun `extractTarGzSafely extracts valid archive and blocks traversal and unsafe symlinks`() {
        val dir = Files.createTempDirectory("easyadb-targz-test")
        try {
            val validArchive = dir.resolve("valid.tar.gz")
            Files.newOutputStream(validArchive).use { fos ->
                GzipCompressorOutputStream(fos).use { gzos ->
                    TarArchiveOutputStream(gzos).use { tos ->
                        val payload = "#!/bin/sh\necho ok\n".toByteArray()
                        val entry = TarArchiveEntry("EasyADB/bin/EasyADB")
                        entry.size = payload.size.toLong()
                        entry.mode = 0b111_101_101
                        tos.putArchiveEntry(entry)
                        tos.write(payload)
                        tos.closeArchiveEntry()
                    }
                }
            }

            val outDir = dir.resolve("out")
            AppUpdater.extractTarGzSafely(validArchive, outDir)
            val extracted = outDir.resolve("EasyADB/bin/EasyADB")
            assertTrue(Files.isRegularFile(extracted))
            assertEquals("#!/bin/sh\necho ok\n", Files.readString(extracted))

            val evilArchive = dir.resolve("evil.tar.gz")
            Files.newOutputStream(evilArchive).use { fos ->
                GzipCompressorOutputStream(fos).use { gzos ->
                    TarArchiveOutputStream(gzos).use { tos ->
                        val payload = "bad".toByteArray()
                        val entry = TarArchiveEntry("../escape.txt")
                        entry.size = payload.size.toLong()
                        tos.putArchiveEntry(entry)
                        tos.write(payload)
                        tos.closeArchiveEntry()
                    }
                }
            }
            assertFailsWith<IOException> {
                AppUpdater.extractTarGzSafely(evilArchive, dir.resolve("out-evil"))
            }

            // Absolute symlink target must be rejected
            val absSymlinkArchive = dir.resolve("evil-abs-symlink.tar.gz")
            Files.newOutputStream(absSymlinkArchive).use { fos ->
                GzipCompressorOutputStream(fos).use { gzos ->
                    TarArchiveOutputStream(gzos).use { tos ->
                        val linkEntry = TarArchiveEntry("EasyADB/evil", TarArchiveEntry.LF_SYMLINK)
                        linkEntry.linkName = "/etc/passwd"
                        tos.putArchiveEntry(linkEntry)
                        tos.closeArchiveEntry()
                    }
                }
            }
            assertFailsWith<IOException> {
                AppUpdater.extractTarGzSafely(absSymlinkArchive, dir.resolve("out-abs-symlink"))
            }

            // Hardlink entry must be rejected
            val hardlinkArchive = dir.resolve("evil-hardlink.tar.gz")
            Files.newOutputStream(hardlinkArchive).use { fos ->
                GzipCompressorOutputStream(fos).use { gzos ->
                    TarArchiveOutputStream(gzos).use { tos ->
                        val linkEntry = TarArchiveEntry("EasyADB/hard", TarArchiveEntry.LF_LINK)
                        linkEntry.linkName = "EasyADB/bin/EasyADB"
                        tos.putArchiveEntry(linkEntry)
                        tos.closeArchiveEntry()
                    }
                }
            }
            assertFailsWith<IOException> {
                AppUpdater.extractTarGzSafely(hardlinkArchive, dir.resolve("out-hardlink"))
            }
        } finally {
            dir.toFile().deleteRecursively()
        }
    }
}
