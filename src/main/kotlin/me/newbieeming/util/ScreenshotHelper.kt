package me.newbieeming.util

import com.android.ddmlib.IDevice
import me.newbieeming.ddmlib.ClipboardUtil
import me.newbieeming.ddmlib.DeviceOperate
import me.newbieeming.ddmlib.Log
import me.newbieeming.screenshotSaveAbsolutePath
import me.newbieeming.screenshotSaveEnabled
import java.awt.Image
import java.awt.image.BufferedImage
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.imageio.ImageIO

internal object ScreenshotHelper {
    private const val TAG = "ScreenshotHelper"
    private val TS_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")

    fun capture(device: IDevice): String? {
        val image = DeviceOperate.screenshot(device) ?: return null
        ClipboardUtil.setClipboardImage(image)
        if (screenshotSaveEnabled) {
            return saveScreenshot(image)
        }
        return ""
    }

    private fun saveScreenshot(image: Image): String? =
        runCatching {
            val directory = File(screenshotSaveAbsolutePath)
            if (!directory.exists()) directory.mkdirs()
            if (!directory.exists()) {
                Log.e(TAG, "Screenshot save path not available: ${directory.absolutePath}")
                return null
            }
            val bufferedImage = toBufferedImage(image)
            val timestamp = LocalDateTime.now().format(TS_FORMAT)
            val file = File(directory, "screenshot_$timestamp.png")
            ImageIO.write(bufferedImage, "png", file)
            file.absolutePath
        }.onFailure { error ->
            Log.e(TAG, "Save screenshot failed", error)
        }.getOrNull()

    private fun toBufferedImage(image: Image): BufferedImage {
        if (image is BufferedImage) return image
        val width = image.getWidth(null).coerceAtLeast(1)
        val height = image.getHeight(null).coerceAtLeast(1)
        val bufferedImage = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val graphics = bufferedImage.createGraphics()
        graphics.drawImage(image, 0, 0, null)
        graphics.dispose()
        return bufferedImage
    }
}
