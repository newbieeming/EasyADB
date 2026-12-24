package me.newbieeming.screen.file.preview

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.style.LineHeightStyle
import com.android.ddmlib.IDevice
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.ApkMetadata
import me.newbieeming.ddmlib.DeviceFileEntry
import me.newbieeming.ddmlib.DeviceFileVersion
import me.newbieeming.ddmlib.SuFlavor
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val MAX_TEXT_PREVIEW_BYTES = 2 * 1024 * 1024L
internal const val MAX_IMAGE_PREVIEW_BYTES = 20 * 1024 * 1024L
internal const val MAX_IMAGE_DIMENSION_PX = 4096
internal const val MAX_SYNTAX_HIGHLIGHT_LINES = 2_000
internal const val MAX_SYNTAX_HIGHLIGHT_CHARS = 200_000
internal const val MAX_SYNTAX_HIGHLIGHT_CHARS_PER_LINE = 4_096
internal const val MAX_EDITABLE_LAYOUT_LINES = 50_000
internal const val MAX_EDITABLE_LAYOUT_CHARS = 1_000_000
internal const val MAX_LAYOUT_DIMENSION_PX = 12_000_000f
internal const val MINIMAP_MAX_LINES = 2_000
internal const val MINIMAP_MAX_LINE_CHARS = 160
internal const val MAX_PREVIEW_FIND_MATCHES = 10_000
internal const val DEFAULT_PREVIEW_FONT_SIZE_SP = 12
internal val PREVIEW_FONT_SIZE_OPTIONS = listOf(10, 11, 12, 13, 14, 16, 18, 20)
internal const val PREVIEW_WINDOW_WIDTH_DP = 960
internal const val PREVIEW_WINDOW_HEIGHT_DP = 640
internal const val PREVIEW_WINDOW_MIN_WIDTH_DP = 640
internal const val PREVIEW_WINDOW_MIN_HEIGHT_DP = 420
internal const val TAB_WIDTH_COLUMNS = 4
private const val PREVIEW_LINE_HEIGHT_RATIO = 20f / 12f
private const val PREVIEW_LINE_HEIGHT_PADDING_SP = 4

internal val PREVIEW_LINE_HEIGHT_STYLE = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None
)

private val imagePreviewExtensions = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")
private val textPreviewExtensions = setOf(
    "txt", "log", "json", "xml", "yml", "yaml", "properties", "prop", "conf", "cfg",
    "ini", "md", "sh", "kt", "java", "py", "js", "ts", "css", "html", "csv",
    "gradle", "toml", "sql", "trace"
)

internal enum class FilePreviewKind {
    Image,
    Text,
    Apk,
    Unsupported
}

/**
 * 按文件名扩展名判定预览类型，目录直接返回不支持
 *
 * @param entry 文件列表条目
 * @return 对应的预览类型
 */
internal fun classifyPreviewKind(entry: DeviceFileEntry): FilePreviewKind {
    if (entry.isDirectory) return FilePreviewKind.Unsupported
    val extension = entry.name.substringAfterLast('.', missingDelimiterValue = "").lowercase()
    return when (extension) {
        in imagePreviewExtensions -> FilePreviewKind.Image
        in textPreviewExtensions -> FilePreviewKind.Text
        "apk" -> FilePreviewKind.Apk
        else -> FilePreviewKind.Unsupported
    }
}

internal data class FilePreviewRequest(
    val id: String,
    val device: IDevice,
    val entry: DeviceFileEntry,
    val siblingFiles: List<DeviceFileEntry>,
    val suFlavor: SuFlavor?
)

internal sealed interface FilePreviewContent {
    data object Loading : FilePreviewContent

    data class Image(
        val bitmap: ImageBitmap,
        val width: Int,
        val height: Int,
        val byteCount: Long
    ) : FilePreviewContent

    data class Text(
        val text: String,
        val lineCount: Int,
        val charsetName: String,
        val truncated: Boolean,
        val byteCount: Long,
        val hasBom: Boolean = false,
        val lineEnding: PreviewLineEnding = PreviewLineEnding.LF,
        val readOnlyReasonKey: String? = null,
        val deviceVersion: DeviceFileVersion? = null,
        val loadedDevice: IDevice? = null
    ) : FilePreviewContent

    data class Apk(
        val metadata: ApkMetadata?,
        val fileSizeBytes: Long?
    ) : FilePreviewContent

    data class Unsupported(
        val reasonKey: String,
        val fileSizeBytes: Long?
    ) : FilePreviewContent

    data class Error(
        val message: String
    ) : FilePreviewContent
}

/**
 * 记录每一行在原文中的起始偏移，提供对数时间复杂度的行号查询
 *
 * @param lineStarts 各逻辑行的起始字符偏移数组
 */
internal class PreviewLineIndex(val lineStarts: IntArray) {
    val lineCount: Int get() = lineStarts.size

    /**
     * 查找字符偏移所在的逻辑行号
     *
     * @param offset 文本字符偏移
     * @return 从 0 开始的行号
     */
    fun lineIndexAt(offset: Int): Int {
        if (lineStarts.isEmpty()) return 0
        val target = offset.coerceAtLeast(0)
        var low = 0
        var high = lineStarts.lastIndex
        var result = 0
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lineStarts[mid] <= target) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result
    }

    /**
     * 返回指定逻辑行的起始与结束字符偏移（不包含换行符）
     *
     * @param lineIndex 行号
     * @param textLength 原文总长度
     * @return 起止偏移区间
     */
    fun lineBounds(lineIndex: Int, textLength: Int): IntRange {
        if (lineStarts.isEmpty() || lineIndex !in lineStarts.indices) return 0..0
        val start = lineStarts[lineIndex]
        val end = if (lineIndex + 1 < lineStarts.size) {
            (lineStarts[lineIndex + 1] - 1).coerceAtLeast(start)
        } else {
            textLength
        }
        return start..end
    }
}

/**
 * 为预览文本构建行起点索引
 *
 * @param text 完整预览文本
 * @return 对应的行起点索引
 */
internal fun buildPreviewLineIndex(text: String): PreviewLineIndex {
    if (text.isEmpty()) return PreviewLineIndex(IntArray(0))
    val estimatedLines = (text.length / 40).coerceAtLeast(16)
    var buffer = IntArray(estimatedLines)
    var count = 0
    buffer[count++] = 0
    var cursor = 0
    while (cursor < text.length) {
        val newline = text.indexOf('\n', cursor)
        if (newline < 0) break
        if (count == buffer.size) buffer = buffer.copyOf(buffer.size * 2)
        buffer[count++] = newline + 1
        cursor = newline + 1
    }
    return PreviewLineIndex(buffer.copyOf(count))
}

/**
 * 判断文本是否超出安全的可编辑单段落布局规模
 *
 * @param lineCount 逻辑行数
 * @param charCount 字符总数
 * @param fontSizeSp 当前字号
 * @param density 屏幕像素密度
 * @return true 表示应降级为只读分段预览
 */
internal fun exceedsEditableLayoutBudget(
    lineCount: Int,
    charCount: Int,
    fontSizeSp: Int,
    density: Float
): Boolean {
    if (lineCount > MAX_EDITABLE_LAYOUT_LINES || charCount > MAX_EDITABLE_LAYOUT_CHARS) return true
    val estimatedLinePx = previewLineHeightSp(fontSizeSp) * density.coerceAtLeast(1f)
    return lineCount * estimatedLinePx > MAX_LAYOUT_DIMENSION_PX
}

/**
 * @param siblings 同目录的非目录条目
 * @param path 需要查找的绝对路径
 * @return 条目位置，不存在时返回 -1
 */
internal fun resolveSiblingIndex(siblings: List<DeviceFileEntry>, path: String): Int =
    siblings.indexOfFirst { it.absolutePath == path }

/**
 * @param siblings 同目录的非目录条目
 * @param currentPath 当前文件绝对路径
 * @param delta 相对当前条目的位置变化量
 * @return 循环导航后的兄弟条目，列表为空时返回 null
 */
internal fun nextSibling(
    siblings: List<DeviceFileEntry>,
    currentPath: String,
    delta: Int
): DeviceFileEntry? {
    if (siblings.isEmpty()) return null
    val currentIndex = resolveSiblingIndex(siblings, currentPath)
    if (delta == 0) return siblings.getOrNull(currentIndex)
    val anchor = if (currentIndex >= 0) currentIndex else if (delta > 0) -1 else siblings.size
    return siblings[Math.floorMod(anchor + delta, siblings.size)]
}

/**
 * @param charsetName 文本字符集名称
 * @param lineCount 文本行数
 * @return 只包含字符集与行数的底部摘要
 */
internal fun formatTextFooterSummary(charsetName: String, lineCount: Int): String =
    "$charsetName · ${uiString("file.preview.lines", lineCount)}"

/**
 * @param fontSizeSp 原始字体大小
 * @return 最接近的受支持字体大小
 */
internal fun sanitizePreviewFontSize(fontSizeSp: Int): Int {
    if (fontSizeSp <= PREVIEW_FONT_SIZE_OPTIONS.first()) return PREVIEW_FONT_SIZE_OPTIONS.first()
    if (fontSizeSp >= PREVIEW_FONT_SIZE_OPTIONS.last()) return PREVIEW_FONT_SIZE_OPTIONS.last()
    return PREVIEW_FONT_SIZE_OPTIONS.minBy { abs(it - fontSizeSp) }
}

/**
 * @param fontSizeSp 文本字体大小
 * @return 按比例缩放后且保留足够行间距的行高
 */
internal fun previewLineHeightSp(fontSizeSp: Int): Int {
    val scaled = (fontSizeSp * PREVIEW_LINE_HEIGHT_RATIO).roundToInt()
    return scaled.coerceAtLeast(fontSizeSp + PREVIEW_LINE_HEIGHT_PADDING_SP)
}

/**
 * @param text 待统计文本
 * @return 文本行数，空文本返回 0
 */
internal fun previewLineCount(text: String): Int = if (text.isEmpty()) 0 else text.count { it == '\n' } + 1
