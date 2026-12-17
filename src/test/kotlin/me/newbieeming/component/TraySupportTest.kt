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

        val bundledLogo = Thread.currentThread().contextClassLoader
            .getResourceAsStream("icon/logo.png")
            ?.use(ImageIO::read)
        assertTrue(bundledLogo != null, "Bundled src/main/resources/icon/logo.png must exist")

        val winRendered = renderTrayIconImage(
            baseImage = base,
            count = 3,
            showBadge = true,
            os = OS.Windows,
            coloredIconImage = bundledLogo
        )
        assertEquals(winRendered.width, winRendered.height)
        assertTrue(winRendered.width >= 64)

        // Colored + count on Windows renders full-size tile (26x26 inside 28x28) + emerald corner badge
        val winNoBadge28 = renderTrayIconImage(
            baseImage = base,
            count = 0,
            showBadge = false,
            monochrome = false,
            isDarkTheme = true,
            os = OS.Windows,
            targetHeight = 28,
            coloredIconImage = bundledLogo
        )
        val winBadged28 = renderTrayIconImage(
            baseImage = base,
            count = 1,
            showBadge = true,
            monochrome = false,
            isDarkTheme = true,
            os = OS.Windows,
            targetHeight = 28,
            coloredIconImage = bundledLogo
        )
        val (bw, bh) = measureVisibleSpan(winBadged28)
        assertTrue(bw >= 25 && bh >= 25, "Expected full-size Windows colored+badge tray icon at 28px, got ${bw}x$bh")
        val changedInCorner28 = countChangedPixels(winNoBadge28, winBadged28, 12 until 28, 12 until 28)
        assertTrue(changedInCorner28 >= 60, "Expected corner badge to materially alter bottom-right pixels, changed=$changedInCorner28")

        // Light taskbar colored badge separation halo must punch to full transparency (alpha == 0), not translucent alpha 85
        val winLightNoBadge64 = renderTrayIconImage(
            baseImage = base,
            count = 0,
            showBadge = false,
            monochrome = false,
            isDarkTheme = false,
            os = OS.Windows,
            targetHeight = 64,
            coloredIconImage = bundledLogo
        )
        val winLightBadged64 = renderTrayIconImage(
            baseImage = base,
            count = 1,
            showBadge = true,
            monochrome = false,
            isDarkTheme = false,
            os = OS.Windows,
            targetHeight = 64,
            coloredIconImage = bundledLogo
        )
        var fullyTransparentHaloPixels = 0
        for (y in 20 until 62) {
            for (x in 20 until 62) {
                val beforeAlpha = (winLightNoBadge64.getRGB(x, y) ushr 24) and 0xFF
                val afterAlpha = (winLightBadged64.getRGB(x, y) ushr 24) and 0xFF
                if (beforeAlpha > 200 && afterAlpha == 0) {
                    fullyTransparentHaloPixels++
                }
            }
        }
        assertTrue(
            fullyTransparentHaloPixels >= 20,
            "Expected light-taskbar badge halo to erase underlying tile to alpha=0, found $fullyTransparentHaloPixels"
        )

        // Transparent coloredIconImage falls back cleanly to baseImage on white tile
        val emptyColored = BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB)
        val nonEmptyBase = BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB).apply {
            for (y in 8 until 24) {
                for (x in 8 until 24) {
                    setRGB(x, y, 0xFF4EAF54.toInt())
                }
            }
        }
        val transparentFallback = renderTrayIconImage(
            baseImage = nonEmptyBase,
            count = 0,
            showBadge = false,
            monochrome = false,
            isDarkTheme = true,
            os = OS.Windows,
            targetHeight = 32,
            coloredIconImage = emptyColored
        )
        val (fbW, fbH) = measureVisibleSpan(transparentFallback)
        assertTrue(fbW >= 28 && fbH >= 28, "Transparent coloredIconImage must fall back to full tile, got ${fbW}x$fbH")

        // Verify distinct renders for 1 / 12 / 99 / 99+ and identical output for 100 vs 101 ("99+")
        val renderedByCount = listOf(1, 12, 99, 100, 101).associateWith { c ->
            renderTrayIconImage(
                baseImage = base,
                count = c,
                showBadge = true,
                monochrome = false,
                isDarkTheme = true,
                os = OS.Windows,
                targetHeight = 28,
                coloredIconImage = bundledLogo
            )
        }
        assertTrue(countChangedPixels(renderedByCount.getValue(1), renderedByCount.getValue(12), 0 until 28, 0 until 28) > 10)
        assertTrue(countChangedPixels(renderedByCount.getValue(12), renderedByCount.getValue(99), 0 until 28, 0 until 28) > 10)
        assertTrue(countChangedPixels(renderedByCount.getValue(99), renderedByCount.getValue(100), 0 until 28, 0 until 28) > 10)
        assertEquals(0, countChangedPixels(renderedByCount.getValue(100), renderedByCount.getValue(101), 0 until 28, 0 until 28))

        // Verify 16x16 small Windows tray corner badge renders "1", "99", and "99+" differently from unbadged tile
        val smallNoBadge = renderTrayIconImage(
            baseImage = base,
            count = 0,
            showBadge = false,
            monochrome = false,
            isDarkTheme = true,
            os = OS.Windows,
            targetHeight = 16,
            coloredIconImage = bundledLogo
        )
        for (highCount in listOf(1, 99, 100)) {
            val smallBadged = renderTrayIconImage(
                baseImage = base,
                count = highCount,
                showBadge = true,
                monochrome = false,
                isDarkTheme = true,
                os = OS.Windows,
                targetHeight = 16,
                coloredIconImage = bundledLogo
            )
            assertEquals(16, smallBadged.width)
            assertEquals(16, smallBadged.height)
            val changed = countChangedPixels(smallNoBadge, smallBadged, 0 until 16, 6 until 16)
            assertTrue(changed >= 20, "Expected visible corner badge delta for count=$highCount at 16x16, changed=$changed")
        }
    }

    @Test
    fun `renderTrayIconImage renders monochrome full-size tile on Windows and silhouette on macOS`() {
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

        // Windows monochrome without badge: full-size rounded-square tile with Android head cutout & intact eye dot
        val winLightMono = renderTrayIconImage(
            base,
            count = 0,
            showBadge = false,
            monochrome = true,
            isDarkTheme = false,
            os = OS.Windows
        )
        assertEquals(64, winLightMono.width)
        assertEquals(64, winLightMono.height)
        // Outer tile top-middle is opaque dark foreground (#1C1B1F)
        assertEquals(0xFF1C1B1F.toInt(), winLightMono.getRGB(32, 6))
        // Center of green body is punched out (transparent)
        val centerCutoutAlpha = (winLightMono.getRGB(32, 32) ushr 24) and 0xFF
        assertTrue(centerCutoutAlpha < 40, "Expected punched-out Android body center alpha < 40, got $centerCutoutAlpha")
        // Eye dot inside the punched-out body remains filled with foreground
        val maxEyeAlpha = (18..28).maxOf { x -> (winLightMono.getRGB(x, 32) ushr 24) and 0xFF }
        assertTrue(maxEyeAlpha > 120, "Expected foreground eye dot inside Windows monochrome cutout, got $maxEyeAlpha")

        // Verify all 4 Windows states reach full optical height & width (~26x26 inside 28x28)
        val bundledAndroid = Thread.currentThread().contextClassLoader
            .getResourceAsStream("icon/android.png")
            ?.use(ImageIO::read)
        val bundledLogo = Thread.currentThread().contextClassLoader
            .getResourceAsStream("icon/logo.png")
            ?.use(ImageIO::read)
        assertTrue(bundledAndroid != null && bundledLogo != null)
        for (monochrome in listOf(false, true)) {
            for (showBadge in listOf(false, true)) {
                val rendered28 = renderTrayIconImage(
                    baseImage = bundledAndroid,
                    count = if (showBadge) 1 else 0,
                    showBadge = showBadge,
                    monochrome = monochrome,
                    isDarkTheme = true,
                    os = OS.Windows,
                    targetHeight = 28,
                    coloredIconImage = bundledLogo
                )
                val (spanW, spanH) = measureVisibleSpan(rendered28)
                assertTrue(
                    spanW >= 25 && spanH >= 25,
                    "Expected full-size Windows tray icon (mono=$monochrome, badge=$showBadge), got ${spanW}x$spanH"
                )
                if (monochrome) {
                    assertTrue(
                        isStrictlyGrayscale(rendered28),
                        "Windows dark monochrome tray icon (badge=$showBadge) must not contain colored pixels"
                    )
                }
            }
        }

        // Verify wide non-square Android head preserves inner cutout aspect ratio while tile stays full 1:1 square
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
        val (tileW, tileH) = measureVisibleSpan(wideMono)
        assertTrue(tileW >= 58 && tileH >= 58, "Expected full-size monochrome tile at 64px, got ${tileW}x$tileH")
        var holeMinX = 64; var holeMaxX = -1; var holeMinY = 64; var holeMaxY = -1
        for (y in 8 until 56) {
            for (x in 4 until 60) {
                if (((wideMono.getRGB(x, y) ushr 24) and 0xFF) < 60) {
                    if (x < holeMinX) holeMinX = x; if (x > holeMaxX) holeMaxX = x
                    if (y < holeMinY) holeMinY = y; if (y > holeMaxY) holeMaxY = y
                }
            }
        }
        val cutoutRatio = (holeMaxX - holeMinX + 1).toDouble() / (holeMaxY - holeMinY + 1).toDouble()
        val expectedRatio = 77.0 / 45.0
        assertTrue(
            kotlin.math.abs(cutoutRatio - expectedRatio) < 0.15,
            "Monochrome inner cutout distorted aspect ratio: rendered=$cutoutRatio expected=$expectedRatio"
        )

        // Windows monochrome + multi-digit badge stays strictly grayscale and differs from unbadged tile
        val winMonoNoBadge28 = renderTrayIconImage(
            baseImage = bundledAndroid,
            count = 0,
            showBadge = false,
            monochrome = true,
            isDarkTheme = true,
            os = OS.Windows,
            targetHeight = 28
        )
        for (count in listOf(1, 99, 100)) {
            val winMonoBadged = renderTrayIconImage(
                baseImage = bundledAndroid,
                count = count,
                showBadge = true,
                monochrome = true,
                isDarkTheme = true,
                os = OS.Windows,
                targetHeight = 28
            )
            assertTrue(isStrictlyGrayscale(winMonoBadged), "Monochrome badge count=$count must remain grayscale")
            val changed = countChangedPixels(winMonoNoBadge28, winMonoBadged, 0 until 28, 10 until 28)
            assertTrue(changed >= 35, "Expected visible monochrome corner badge delta for count=$count, changed=$changed")
        }

        // macOS monochrome + badge retains horizontal side-by-side menu-bar layout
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
        assertTrue(isStrictlyGrayscale(monoBadged))
        var rightSideOpaquePixels = 0
        val rightStart = (monoBadged.width * 0.65).toInt()
        for (y in 0 until monoBadged.height) {
            for (x in rightStart until monoBadged.width) {
                if (((monoBadged.getRGB(x, y) ushr 24) and 0xFF) > 0) rightSideOpaquePixels++
            }
        }
        assertTrue(rightSideOpaquePixels > 0)
    }

    private fun measureVisibleSpan(image: BufferedImage): Pair<Int, Int> {
        var minX = image.width
        var maxX = -1
        var minY = image.height
        var maxY = -1
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                if (((image.getRGB(x, y) ushr 24) and 0xFF) > 20) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        return ((maxX - minX + 1).coerceAtLeast(0)) to ((maxY - minY + 1).coerceAtLeast(0))
    }

    private fun countChangedPixels(
        a: BufferedImage,
        b: BufferedImage,
        xs: IntRange,
        ys: IntRange
    ): Int {
        var changed = 0
        for (y in ys) {
            for (x in xs) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) changed++
            }
        }
        return changed
    }

    private fun isStrictlyGrayscale(image: BufferedImage): Boolean {
        for (y in 0 until image.height) {
            for (x in 0 until image.width) {
                val argb = image.getRGB(x, y)
                if (((argb ushr 24) and 0xFF) > 0) {
                    val r = (argb ushr 16) and 0xFF
                    val g = (argb ushr 8) and 0xFF
                    val b = argb and 0xFF
                    if (r != g || g != b) return false
                }
            }
        }
        return true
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
