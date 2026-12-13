package me.newbieeming.module

import org.jetbrains.skiko.OS
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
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
}
