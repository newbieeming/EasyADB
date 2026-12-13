package me.newbieeming.component

import org.jetbrains.skiko.OS
import java.awt.image.BufferedImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TraySupportTest {

    @Test
    fun `renderTrayIconImage returns base image when badge disabled or count is zero`() {
        val base = BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB)
        assertSame(base, renderTrayIconImage(base, count = 0, showBadge = true))
        assertSame(base, renderTrayIconImage(base, count = 2, showBadge = false))
    }

    @Test
    fun `renderTrayIconImage renders badged image when enabled and count positive`() {
        val base = BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB)
        val rendered = renderTrayIconImage(base, count = 3, showBadge = true)
        assertNotSame(base, rendered)
        assertTrue(rendered.width >= 64)
        assertEquals(rendered.width, rendered.height)
    }

    @Test
    fun `buildAdbShellTerminalCommand builds platform commands`() {
        val wt = buildAdbShellTerminalCommand("C:\\adb.exe", "ABC123", OS.Windows, hasWindowsTerminal = true)
        assertEquals("wt.exe", wt.first())
        assertTrue(wt.contains("ABC123"))
        assertTrue(wt.contains("shell"))

        val cmd = buildAdbShellTerminalCommand("C:\\adb.exe", "ABC123", OS.Windows, hasWindowsTerminal = false)
        assertEquals("cmd.exe", cmd.first())

        val mac = buildAdbShellTerminalCommand("/usr/local/bin/adb", "ABC123", OS.MacOS)
        assertEquals("osascript", mac.first())

        val linux = buildAdbShellTerminalCommand("/usr/bin/adb", "ABC123", OS.Linux, linuxTerminal = "gnome-terminal")
        assertEquals(listOf("gnome-terminal", "--", "/usr/bin/adb", "-s", "ABC123", "shell"), linux)
    }
}
