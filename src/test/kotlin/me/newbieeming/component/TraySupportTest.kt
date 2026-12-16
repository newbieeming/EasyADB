package me.newbieeming.component

import me.newbieeming.util.WindowsTaskbarUtil
import org.jetbrains.skiko.OS
import java.awt.image.BufferedImage
import java.awt.image.MultiResolutionImage
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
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
    fun `renderTrayIconImage renders full-size colored app tile on Windows when badge disabled or count is zero`() {
        val base = BufferedImage(80, 80, BufferedImage.TYPE_INT_ARGB).apply {
            for (y in 20 until 60) {
                for (x in 5 until 75) {
                    setRGB(x, y, 0x894EAF54.toInt())
                }
            }
        }
        val appTile = BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB).apply {
            for (y in 0 until 64) {
                for (x in 0 until 64) {
                    setRGB(x, y, 0xFFFFFFFF.toInt())
                }
            }
            for (y in 18 until 48) {
                for (x in 10 until 54) {
                    setRGB(x, y, 0xFF4CCE4F.toInt())
                }
            }
        }

        // With coloredIconImage, Windows tray icon fills full optical height & width (26x26 inside 28x28)
        val winTile28 = renderTrayIconImage(
            baseImage = base,
            count = 0,
            showBadge = false,
            monochrome = false,
            isDarkTheme = true,
            os = OS.Windows,
            targetHeight = 28,
            coloredIconImage = appTile
        )
        assertEquals(28, winTile28.width)
        assertEquals(28, winTile28.height)
        // Outer pad is 1px at 28px -> (1, 1) and (26, 26) are filled opaque tile pixels
        assertTrue(((winTile28.getRGB(1, 1) ushr 24) and 0xFF) > 200)
        assertTrue(((winTile28.getRGB(26, 26) ushr 24) and 0xFF) > 200)

        // Fallback without coloredIconImage normalizes semi-transparent green alpha to opaque
        val fallback = renderTrayIconImage(
            baseImage = base,
            count = 2,
            showBadge = false,
            monochrome = false,
            isDarkTheme = true,
            os = OS.Windows,
            targetHeight = 32,
            coloredIconImage = null
        )
        assertEquals(32, fallback.width)
        assertEquals(32, fallback.height)
        val centerAlpha = (fallback.getRGB(16, 16) ushr 24) and 0xFF
        assertTrue(centerAlpha >= 245, "Expected opaque normalized green center alpha, got $centerAlpha")

        // Windows platform tray icon provides multi-resolution variants for all Windows DPI scales
        val winPlatform = createPlatformTrayIconImage(
            baseImage = base,
            count = 0,
            showBadge = false,
            monochrome = false,
            isDarkTheme = true,
            os = OS.Windows,
            coloredIconImage = appTile
        )
        assertTrue(winPlatform is MultiResolutionImage)
        assertEquals(
            WINDOWS_TRAY_ICON_SIZES,
            winPlatform.resolutionVariants.map { it.getWidth(null) }
        )

        // Real bundled icon/logo.png + icon/android.png render cleanly into window & tray icons
        val bundledLogo = Thread.currentThread().contextClassLoader
            .getResourceAsStream("icon/logo.png")
            ?.use(ImageIO::read)
        assertTrue(bundledLogo != null, "Bundled src/main/resources/icon/logo.png must exist")
        val windowIcons = buildMultiResolutionWindowIcons(bundledLogo)
        assertEquals(WINDOWS_WINDOW_ICON_SIZES, windowIcons.map { it.width })
        assertEquals(WINDOWS_WINDOW_ICON_SIZES, windowIcons.map { it.height })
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

        // Verify 16x16 small Windows tray badge renders "99" and "99+" without right-edge overflow
        for (highCount in listOf(99, 100)) {
            val smallBadged = renderTrayIconImage(
                baseImage = base,
                count = highCount,
                showBadge = true,
                monochrome = false,
                isDarkTheme = true,
                os = OS.Windows,
                targetHeight = 16
            )
            assertEquals(16, smallBadged.width)
            assertEquals(16, smallBadged.height)
            // Text pixels must be drawn on the right half
            var rightPixels = 0
            for (y in 0 until 16) {
                for (x in 8 until 16) {
                    if (((smallBadged.getRGB(x, y) ushr 24) and 0xFF) > 60) rightPixels++
                }
            }
            assertTrue(rightPixels > 0, "Expected visible badge digits for count=$highCount at 16x16")
        }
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
        val macEyeAlpha = (macMono.getRGB(macEyeX, macMono.height / 2) ushr 24) and 0xFF
        assertTrue(macEyeAlpha < 80, "Expected transparent/cutout macOS eye alpha < 80, got $macEyeAlpha")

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
        // Verify eye cutout in the left half of the silhouette has low interpolated alpha (< 80 vs opaque 255 body)
        val minEyeAlpha = (12..26).minOf { x -> (winLightMono.getRGB(x, 32) ushr 24) and 0xFF }
        assertTrue(minEyeAlpha < 80, "Expected transparent eye cutout alpha < 80 in Windows monochrome silhouette, got $minEyeAlpha")

        // Verify wide non-square Android head preserves aspect ratio without vertical stretching
        val wideBase = BufferedImage(80, 80, BufferedImage.TYPE_INT_ARGB).apply {
            for (y in 18..62) {
                for (x in 2..78) {
                    setRGB(x, y, 0xFF4EAF54.toInt())
                }
            }
        }
        val wideMono = renderTrayIconImage(
            wideBase,
            count = 0,
            showBadge = false,
            monochrome = true,
            isDarkTheme = true,
            os = OS.Windows,
            targetHeight = 64
        )
        var minX = 64; var maxX = -1; var minY = 64; var maxY = -1
        for (y in 0 until 64) {
            for (x in 0 until 64) {
                if (((wideMono.getRGB(x, y) ushr 24) and 0xFF) > 10) {
                    if (x < minX) minX = x; if (x > maxX) maxX = x
                    if (y < minY) minY = y; if (y > maxY) maxY = y
                }
            }
        }
        val renderedRatio = (maxX - minX + 1).toDouble() / (maxY - minY + 1).toDouble()
        val expectedRatio = 77.0 / 45.0
        assertTrue(
            kotlin.math.abs(renderedRatio - expectedRatio) < 0.12,
            "Monochrome silhouette distorted aspect ratio: rendered=$renderedRatio expected=$expectedRatio"
        )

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
