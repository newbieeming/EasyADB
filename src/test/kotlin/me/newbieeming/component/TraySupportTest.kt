package me.newbieeming.component

import me.newbieeming.util.WindowsTaskbarUtil
import org.jetbrains.skiko.OS
import java.awt.image.BufferedImage
import java.awt.image.MultiResolutionImage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TraySupportTest {

    @Test
    fun `resolveTaskbarDark prefers Windows SystemUsesLightTheme and falls back otherwise`() {
        assertEquals(true, WindowsTaskbarUtil.resolveTaskbarDark(systemUsesLightTheme = 0, fallbackIsDark = false))
        assertEquals(false, WindowsTaskbarUtil.resolveTaskbarDark(systemUsesLightTheme = 1, fallbackIsDark = true))
        assertEquals(true, WindowsTaskbarUtil.resolveTaskbarDark(systemUsesLightTheme = null, fallbackIsDark = true))
        assertEquals(false, WindowsTaskbarUtil.resolveTaskbarDark(systemUsesLightTheme = 2, fallbackIsDark = false))
        assertEquals(true, WindowsTaskbarUtil.isTaskbarDark(fallbackIsDark = true, os = OS.Linux))
        assertEquals(false, WindowsTaskbarUtil.isTaskbarDark(fallbackIsDark = false, os = OS.Linux))
    }

    @Test
    fun `resolveTrayClickAction matches platform conventions for macOS and Windows`() {
        // macOS: left click opens menu-bar popup, right click restores window
        assertEquals(
            TrayClickAction.ShowPopup,
            resolveTrayClickAction(isLeftButton = true, isRightButton = false, isPopupTrigger = false, clickCount = 1, os = OS.MacOS)
        )
        assertNull(
            resolveTrayClickAction(isLeftButton = true, isRightButton = false, isPopupTrigger = false, clickCount = 2, os = OS.MacOS)
        )
        assertEquals(
            TrayClickAction.RestoreWindow,
            resolveTrayClickAction(isLeftButton = false, isRightButton = true, isPopupTrigger = false, clickCount = 1, os = OS.MacOS)
        )
        assertEquals(
            TrayClickAction.RestoreWindow,
            resolveTrayClickAction(isLeftButton = true, isRightButton = false, isPopupTrigger = true, clickCount = 1, os = OS.MacOS)
        )

        // Windows / Linux: right click opens tray popup (with Exit), left click restores window
        assertEquals(
            TrayClickAction.ShowPopup,
            resolveTrayClickAction(isLeftButton = false, isRightButton = true, isPopupTrigger = false, clickCount = 1, os = OS.Windows)
        )
        assertEquals(
            TrayClickAction.ShowPopup,
            resolveTrayClickAction(isLeftButton = false, isRightButton = true, isPopupTrigger = true, clickCount = 1, os = OS.Windows)
        )
        assertEquals(
            TrayClickAction.RestoreWindow,
            resolveTrayClickAction(isLeftButton = true, isRightButton = false, isPopupTrigger = false, clickCount = 1, os = OS.Windows)
        )
        assertEquals(
            TrayClickAction.RestoreWindow,
            resolveTrayClickAction(isLeftButton = true, isRightButton = false, isPopupTrigger = false, clickCount = 2, os = OS.Windows)
        )
    }

    @Test
    fun `renderTrayIconImage returns base image on non-macOS when badge disabled or count is zero`() {
        val base = BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB)
        assertSame(base, renderTrayIconImage(base, count = 0, showBadge = true, os = OS.Windows))
        assertSame(base, renderTrayIconImage(base, count = 2, showBadge = false, os = OS.Windows))
    }

    @Test
    fun `renderTrayIconImage renders badged image when enabled and count positive`() {
        val base = BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB)
        val macImage = createPlatformTrayIconImage(base, count = 3, showBadge = true, os = OS.MacOS)
        assertTrue(macImage is MultiResolutionImage)
        val variants = macImage.resolutionVariants
        assertEquals(2, variants.size)
        assertEquals(21, variants[0].getHeight(null))
        assertEquals(42, variants[1].getHeight(null))
        assertTrue(variants[1].getWidth(null) > variants[1].getHeight(null))

        val winRendered = renderTrayIconImage(base, count = 3, showBadge = true, os = OS.Windows)
        assertEquals(winRendered.width, winRendered.height)
        assertTrue(winRendered.width >= 64)
    }

    @Test
    fun `renderTrayIconImage renders monochrome silhouette with eye cutouts and side count`() {
        val base = BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB).apply {
            for (y in 8 until 24) {
                for (x in 8 until 24) {
                    setRGB(x, y, 0xFF66BB6A.toInt())
                }
            }
            // Black eye pixel inside green body
            setRGB(12, 16, 0xFF000000.toInt())
        }

        val macMono = renderTrayIconImage(
            base,
            count = 0,
            showBadge = false,
            monochrome = true,
            isDarkTheme = false,
            os = OS.MacOS,
            targetHeight = 42
        )
        assertEquals(42, macMono.height)
        assertEquals(0xFFFFFFFF.toInt(), macMono.getRGB(macMono.width / 2, macMono.height / 2))
        val macEyeX = (macMono.width - 4) / 4 + 2
        assertEquals(0, (macMono.getRGB(macEyeX, macMono.height / 2) ushr 24) and 0xFF)

        val winLightMono = renderTrayIconImage(
            base,
            count = 0,
            showBadge = false,
            monochrome = true,
            isDarkTheme = false,
            os = OS.Windows
        )
        assertEquals(64, winLightMono.width)
        assertEquals(0xFF1C1B1F.toInt(), winLightMono.getRGB(32, 32))
        assertEquals(0, (winLightMono.getRGB(22, 32) ushr 24) and 0xFF)

        val monoBadged = renderTrayIconImage(
            base,
            count = 2,
            showBadge = true,
            monochrome = true,
            isDarkTheme = false,
            os = OS.MacOS,
            targetHeight = 42
        )
        assertTrue(monoBadged.width > monoBadged.height)
        assertEquals(42, monoBadged.height)
        var hasColoredPixel = false
        var rightSideOpaquePixels = 0
        val rightStart = (monoBadged.width * 0.65).toInt()
        for (y in 0 until monoBadged.height) {
            for (x in 0 until monoBadged.width) {
                val argb = monoBadged.getRGB(x, y)
                val a = (argb ushr 24) and 0xFF
                if (a > 0) {
                    val r = (argb ushr 16) and 0xFF
                    val g = (argb ushr 8) and 0xFF
                    val b = argb and 0xFF
                    if (r != g || g != b) hasColoredPixel = true
                    if (x >= rightStart) rightSideOpaquePixels++
                }
            }
        }
        assertEquals(false, hasColoredPixel)
        assertTrue(rightSideOpaquePixels > 0)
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
