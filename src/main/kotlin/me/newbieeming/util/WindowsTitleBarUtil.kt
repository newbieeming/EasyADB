package me.newbieeming.util

import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.Structure
import me.newbieeming.theme.DesktopTokens
import java.awt.Color as AwtColor
import java.awt.Container
import java.awt.Window

object WindowsTitleBarUtil {
    private const val DWMWA_USE_IMMERSIVE_DARK_MODE = 20
    private const val DWMWA_WINDOW_CORNER_PREFERENCE = 33
    private const val DWMWA_BORDER_COLOR = 34
    private const val DWM_CAPTION_COLOR = 35
    private const val DWM_TEXT_COLOR = 36

    private const val DWMWCP_DONOTROUND = 1
    private const val DWMWCP_ROUND = 2

    private val dwmapi by lazy { NativeLibrary.getInstance("dwmapi") }
    private val setWindowAttribute by lazy { dwmapi.getFunction("DwmSetWindowAttribute") }
    private val extendFrameIntoClientArea by lazy { dwmapi.getFunction("DwmExtendFrameIntoClientArea") }

    @Structure.FieldOrder("cxLeftWidth", "cxRightWidth", "cyTopHeight", "cyBottomHeight")
    class Margins(
        @JvmField var cxLeftWidth: Int = 0,
        @JvmField var cxRightWidth: Int = 0,
        @JvmField var cyTopHeight: Int = 0,
        @JvmField var cyBottomHeight: Int = 1
    ) : Structure()

    fun apply(
        window: ComposeWindow,
        tokens: DesktopTokens,
        titleBarAlpha: Float = 1f,
        isMaximized: Boolean = false
    ) {
        applyWindowBackground(window, tokens.canvas)
        val hwnd = Native.getComponentPointer(window) ?: return
        val base = if (tokens.isDark) Color.Black else Color.White
        val clampedAlpha = titleBarAlpha.coerceIn(0.4f, 1f)
        val captionColor = tokens.chrome.copy(alpha = clampedAlpha).compositeOver(base)
        runCatching { setIntAttribute(hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE, if (tokens.isDark) 1 else 0) }
        runCatching {
            setIntAttribute(
                hwnd,
                DWMWA_WINDOW_CORNER_PREFERENCE,
                if (isMaximized) DWMWCP_DONOTROUND else DWMWCP_ROUND
            )
        }
        runCatching { setIntAttribute(hwnd, DWMWA_BORDER_COLOR, tokens.rule.toWindowsColorRef()) }
        runCatching { setIntAttribute(hwnd, DWM_CAPTION_COLOR, captionColor.toWindowsColorRef()) }
        runCatching { setIntAttribute(hwnd, DWM_TEXT_COLOR, tokens.ink.toWindowsColorRef()) }
        runCatching {
            val margins = Margins(0, 0, 0, if (isMaximized) 0 else 1)
            extendFrameIntoClientArea.invokeInt(arrayOf(hwnd, margins))
        }
    }

    fun applyWindowBackground(window: Window, canvas: Color) {
        val awtColor = AwtColor(
            (canvas.red * 255).toInt().coerceIn(0, 255),
            (canvas.green * 255).toInt().coerceIn(0, 255),
            (canvas.blue * 255).toInt().coerceIn(0, 255)
        )
        window.background = awtColor
        if (window is javax.swing.JFrame) {
            window.rootPane?.background = awtColor
            window.contentPane?.background = awtColor
            applyRecursiveBackground(window.contentPane, awtColor)
        }
    }

    private fun applyRecursiveBackground(container: Container?, color: AwtColor) {
        container ?: return
        container.background = color
        for (child in container.components) {
            child.background = color
            if (child is Container) applyRecursiveBackground(child, color)
        }
    }

    private fun setIntAttribute(hwnd: Pointer, attribute: Int, value: Int) {
        val mem = Memory(Int.SIZE_BYTES.toLong()).apply {
            setInt(0, value)
        }
        setWindowAttribute.invokeInt(
            arrayOf(hwnd, attribute, mem, Int.SIZE_BYTES),
        )
    }
}

private fun Color.toWindowsColorRef(): Int {
    val red = (red * 255).toInt() and 0xFF
    val green = (green * 255).toInt() and 0xFF
    val blue = (blue * 255).toInt() and 0xFF
    return red or (green shl 8) or (blue shl 16)
}
