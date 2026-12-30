package me.newbieeming.screen.file

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.newbieeming.ddmlib.DeviceFileEntry
import me.newbieeming.theme.DesktopTokens
import me.newbieeming.theme.LocalDesktopTokens

private const val ICON_VIEWBOX_SIZE = 48f
private const val MAX_BADGE_CHARS = 4

private const val FOLDER_LIGHT_MIX = 0.28f
private const val FOLDER_TAB_DARK_MIX = 0.14f
private const val FOLDER_GROOVE_DARK_MIX = 0.48f
private const val FOLDER_SHADOW_ALPHA_DARK = 0.34f
private const val FOLDER_SHADOW_ALPHA_LIGHT = 0.16f
private const val FOLDER_LIP_ALPHA_DARK = 0.42f
private const val FOLDER_LIP_ALPHA_LIGHT = 0.50f
private const val FOLDER_GROOVE_ALPHA_DARK = 0.30f
private const val FOLDER_GROOVE_ALPHA_LIGHT = 0.24f

private val PAPER_TOP_DARK = Color(0xFFFBFAF7)
private val PAPER_BOTTOM_DARK = Color(0xFFE3DFD7)
private val PAPER_FOLD_DARK = Color(0xFFD4CFC5)
private val PAPER_TOP_LIGHT = Color(0xFFFFFFFF)
private val PAPER_BOTTOM_LIGHT = Color(0xFFEFEDE8)
private val PAPER_FOLD_LIGHT = Color(0xFFD9D5CC)
private const val PAPER_STROKE_ALPHA = 0.10f
private const val PAPER_FOLD_SHADOW_ALPHA = 0.08f
private const val PAPER_SHADOW_ALPHA_DARK = 0.32f
private const val PAPER_SHADOW_ALPHA_LIGHT = 0.14f

private val IMAGE_FRAME_COLOR = Color(0xFFFFFFFF)
private val IMAGE_SKY_TOP = Color(0xFFF6A27E)
private val IMAGE_SKY_MID = Color(0xFFE77B63)
private val IMAGE_SKY_BOTTOM = Color(0xFF76536E)
private val IMAGE_SUN_COLOR = Color(0xFFFFF3D4)
private val IMAGE_MOUNTAIN_BACK = Color(0xFF3B2B39)
private val IMAGE_MOUNTAIN_FRONT = Color(0xFF281F29)
private const val IMAGE_TINT_MIX = 0.22f
private const val IMAGE_SUN_ALPHA = 0.92f
private const val IMAGE_MOUNTAIN_BACK_ALPHA = 0.82f
private const val IMAGE_MOUNTAIN_FRONT_ALPHA = 0.88f

private val VIDEO_BG_START = Color(0xFF353147)
private val VIDEO_BG_END = Color(0xFF1E1C28)
private const val VIDEO_TINT_MIX = 0.18f
private const val VIDEO_END_TINT_MIX = 0.09f
private const val VIDEO_BORDER_ALPHA = 0.18f
private const val VIDEO_SPROCKET_ALPHA = 0.24f
private const val VIDEO_PLAY_BG_ALPHA = 0.24f
private const val VIDEO_PLAY_STROKE_ALPHA = 0.45f
private const val VIDEO_PLAY_ICON_ALPHA = 0.95f

private val AUDIO_SURFACE_DARK = Color(0xFF282534)
private val AUDIO_SURFACE_LIGHT = Color(0xFF353044)
private const val AUDIO_TINT_MIX = 0.28f
private const val AUDIO_BOTTOM_DARK_MIX = 0.16f
private const val AUDIO_RING_ALPHA = 0.26f
private const val AUDIO_INNER_RING_ALPHA = 0.18f
private const val AUDIO_BADGE_LIGHT_MIX = 0.45f

private const val PAPER_GLYPH_SIZE_RATIO = 0.34f
private const val PAPER_GLYPH_OFFSET_Y_RATIO = -0.05f
private const val PAPER_BADGE_FONT_RATIO = 0.155f
private const val PAPER_BADGE_OFFSET_Y_RATIO = 0.255f
private const val AUDIO_GLYPH_SIZE_RATIO = 0.40f
private const val AUDIO_GLYPH_OFFSET_Y_RATIO = -0.07f
private const val AUDIO_BADGE_OFFSET_Y_RATIO = 0.24f

private sealed interface GridIconSpec {
    data object Folder : GridIconSpec
    data object Image : GridIconSpec
    data object Video : GridIconSpec
    data class Audio(val badge: String) : GridIconSpec
    data class Paper(
        val glyph: ImageVector,
        val badge: String,
        val accent: Color
    ) : GridIconSpec
}

/**
 * 渲染 macOS Finder 风格的网格文件语义图标
 *
 * @param entry 目标设备文件条目
 * @param iconSize 图标正方形尺寸
 * @param modifier 外层布局修饰符
 */
@Composable
internal fun FileGridIcon(
    entry: DeviceFileEntry,
    iconSize: Dp,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDesktopTokens.current
    when (val spec = classifyGridIcon(entry, tokens)) {
        GridIconSpec.Folder -> FolderGridIcon(
            iconSize = iconSize,
            baseColor = tokens.fileIcons.folder,
            isDark = tokens.isDark,
            modifier = modifier
        )
        GridIconSpec.Image -> ImageThumbnailGridIcon(
            iconSize = iconSize,
            accentColor = tokens.fileIcons.image,
            isDark = tokens.isDark,
            modifier = modifier
        )
        GridIconSpec.Video -> VideoMediaGridIcon(
            iconSize = iconSize,
            accentColor = tokens.fileIcons.media,
            isDark = tokens.isDark,
            modifier = modifier
        )
        is GridIconSpec.Audio -> AudioMediaGridIcon(
            iconSize = iconSize,
            badge = spec.badge,
            accentColor = tokens.fileIcons.media,
            isDark = tokens.isDark,
            modifier = modifier
        )
        is GridIconSpec.Paper -> PaperDocumentGridIcon(
            iconSize = iconSize,
            spec = spec,
            isDark = tokens.isDark,
            modifier = modifier
        )
    }
}

private fun classifyGridIcon(entry: DeviceFileEntry, tokens: DesktopTokens): GridIconSpec {
    if (entry.isDirectory) return GridIconSpec.Folder
    val ext = entry.name.substringAfterLast('.', missingDelimiterValue = "").lowercase()
    val palette = tokens.fileIcons
    val shortBadge = ext.uppercase().take(MAX_BADGE_CHARS).ifEmpty { "FILE" }
    return when (ext) {
        "png", "jpg", "jpeg", "webp", "gif", "bmp", "svg" -> GridIconSpec.Image
        "mp4", "mkv", "mov" -> GridIconSpec.Video
        "mp3", "wav", "flac" -> GridIconSpec.Audio(shortBadge)
        "apk", "aab", "xapk" -> GridIconSpec.Paper(Icons.Filled.Android, shortBadge, palette.apk)
        "zip", "tar", "gz", "7z", "rar", "jar" -> GridIconSpec.Paper(Icons.Filled.FolderZip, shortBadge, palette.archive)
        "json", "xml", "yml", "yaml", "properties", "sh", "kt", "java", "py", "prop" ->
            GridIconSpec.Paper(Icons.Outlined.DataObject, shortBadge, palette.code)
        "md", "pdf", "doc", "docx" -> GridIconSpec.Paper(Icons.Filled.Description, shortBadge, palette.document)
        "log", "txt", "trace", "perfetto" ->
            GridIconSpec.Paper(Icons.AutoMirrored.Outlined.Article, shortBadge, palette.log)
        else -> GridIconSpec.Paper(Icons.AutoMirrored.Outlined.InsertDriveFile, shortBadge, tokens.muted)
    }
}

@Composable
private fun FolderGridIcon(
    iconSize: Dp,
    baseColor: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val tabColor = lerp(baseColor, Color.Black, FOLDER_TAB_DARK_MIX)
    val topLight = lerp(baseColor, Color.White, FOLDER_LIGHT_MIX)
    val grooveColor = lerp(baseColor, Color.Black, FOLDER_GROOVE_DARK_MIX)
    val shadowAlpha = if (isDark) FOLDER_SHADOW_ALPHA_DARK else FOLDER_SHADOW_ALPHA_LIGHT
    val lipAlpha = if (isDark) FOLDER_LIP_ALPHA_DARK else FOLDER_LIP_ALPHA_LIGHT
    val grooveAlpha = if (isDark) FOLDER_GROOVE_ALPHA_DARK else FOLDER_GROOVE_ALPHA_LIGHT

    Canvas(modifier = modifier.size(iconSize)) {
        val unit = size.minDimension / ICON_VIEWBOX_SIZE
        val radius = 3.2f * unit

        // 底部轻投影增强层级感
        drawRoundRect(
            color = Color.Black.copy(alpha = shadowAlpha),
            topLeft = Offset(3.4f * unit, 17.0f * unit),
            size = Size(41.2f * unit, 24.4f * unit),
            cornerRadius = CornerRadius(radius, radius)
        )

        // 后层标签页与背板
        val backPath = Path().apply {
            moveTo(3f * unit, 12.2f * unit)
            quadraticTo(3f * unit, 9f * unit, 6.2f * unit, 9f * unit)
            lineTo(16.4f * unit, 9f * unit)
            quadraticTo(18.2f * unit, 9f * unit, 19.2f * unit, 10.6f * unit)
            lineTo(20.4f * unit, 12.2f * unit)
            quadraticTo(21.1f * unit, 13.3f * unit, 22.6f * unit, 13.3f * unit)
            lineTo(41.8f * unit, 13.3f * unit)
            quadraticTo(45f * unit, 13.3f * unit, 45f * unit, 16.5f * unit)
            lineTo(45f * unit, 36.8f * unit)
            quadraticTo(45f * unit, 40f * unit, 41.8f * unit, 40f * unit)
            lineTo(6.2f * unit, 40f * unit)
            quadraticTo(3f * unit, 40f * unit, 3f * unit, 36.8f * unit)
            close()
        }
        drawPath(backPath, color = tabColor)

        // 前层主体垂直渐变
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(topLight, baseColor),
                startY = 15.2f * unit,
                endY = 40f * unit
            ),
            topLeft = Offset(3f * unit, 15.2f * unit),
            size = Size(42f * unit, 24.8f * unit),
            cornerRadius = CornerRadius(radius, radius)
        )

        // 顶部高光棱线
        drawLine(
            color = Color.White.copy(alpha = lipAlpha),
            start = Offset(6.2f * unit, 15.8f * unit),
            end = Offset(41.8f * unit, 15.8f * unit),
            strokeWidth = 1f * unit
        )

        // 底部折痕暗线
        drawLine(
            color = grooveColor.copy(alpha = grooveAlpha),
            start = Offset(3.6f * unit, 36.2f * unit),
            end = Offset(44.4f * unit, 36.2f * unit),
            strokeWidth = 0.9f * unit
        )
    }
}

@Composable
private fun PaperDocumentGridIcon(
    iconSize: Dp,
    spec: GridIconSpec.Paper,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val paperTop = if (isDark) PAPER_TOP_DARK else PAPER_TOP_LIGHT
    val paperBottom = if (isDark) PAPER_BOTTOM_DARK else PAPER_BOTTOM_LIGHT
    val foldColor = if (isDark) PAPER_FOLD_DARK else PAPER_FOLD_LIGHT
    val shadowAlpha = if (isDark) PAPER_SHADOW_ALPHA_DARK else PAPER_SHADOW_ALPHA_LIGHT
    val density = LocalDensity.current
    val badgeFontSize = with(density) { (iconSize * PAPER_BADGE_FONT_RATIO).toSp() }

    Box(modifier = modifier.size(iconSize), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(iconSize)) {
            drawPaperSheet(paperTop, paperBottom, foldColor, shadowAlpha)
        }
        Icon(
            imageVector = spec.glyph,
            contentDescription = null,
            tint = spec.accent,
            modifier = Modifier
                .size(iconSize * PAPER_GLYPH_SIZE_RATIO)
                .offset(y = iconSize * PAPER_GLYPH_OFFSET_Y_RATIO)
        )
        Text(
            text = spec.badge,
            color = spec.accent,
            fontSize = badgeFontSize,
            lineHeight = badgeFontSize,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.offset(y = iconSize * PAPER_BADGE_OFFSET_Y_RATIO)
        )
    }
}

private fun DrawScope.drawPaperSheet(
    paperTop: Color,
    paperBottom: Color,
    foldColor: Color,
    shadowAlpha: Float
) {
    val unit = size.minDimension / ICON_VIEWBOX_SIZE
    val corner = 2.5f * unit

    // 纸张底部微投影
    drawRoundRect(
        color = Color.Black.copy(alpha = shadowAlpha),
        topLeft = Offset(8.5f * unit, 5.2f * unit),
        size = Size(31f * unit, 40.5f * unit),
        cornerRadius = CornerRadius(corner, corner)
    )

    // 0.78:1 纵向折角纸张主体
    val sheetPath = Path().apply {
        moveTo(10.5f * unit, 3.5f * unit)
        lineTo(28.7f * unit, 3.5f * unit)
        lineTo(39.5f * unit, 14.3f * unit)
        lineTo(39.5f * unit, 42f * unit)
        quadraticTo(39.5f * unit, 44.5f * unit, 37f * unit, 44.5f * unit)
        lineTo(10.5f * unit, 44.5f * unit)
        quadraticTo(8f * unit, 44.5f * unit, 8f * unit, 42f * unit)
        lineTo(8f * unit, 6f * unit)
        quadraticTo(8f * unit, 3.5f * unit, 10.5f * unit, 3.5f * unit)
        close()
    }
    drawPath(
        path = sheetPath,
        brush = Brush.verticalGradient(
            colors = listOf(paperTop, paperBottom),
            startY = 3.5f * unit,
            endY = 44.5f * unit
        )
    )
    drawPath(
        path = sheetPath,
        color = Color.Black.copy(alpha = PAPER_STROKE_ALPHA),
        style = Stroke(width = 0.75f * unit)
    )

    // 右上角折耳与折痕阴影
    val foldPath = Path().apply {
        moveTo(28.7f * unit, 3.5f * unit)
        lineTo(28.7f * unit, 11.8f * unit)
        quadraticTo(28.7f * unit, 14.3f * unit, 31.2f * unit, 14.3f * unit)
        lineTo(39.5f * unit, 14.3f * unit)
        close()
    }
    drawPath(foldPath, color = foldColor)

    val foldShadow = Path().apply {
        moveTo(28.7f * unit, 14.3f * unit)
        lineTo(39.5f * unit, 14.3f * unit)
        lineTo(28.7f * unit, 17.5f * unit)
        close()
    }
    drawPath(foldShadow, color = Color.Black.copy(alpha = PAPER_FOLD_SHADOW_ALPHA))
}

@Composable
private fun ImageThumbnailGridIcon(
    iconSize: Dp,
    accentColor: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val skyTop = lerp(IMAGE_SKY_TOP, accentColor, IMAGE_TINT_MIX)
    val skyMid = lerp(IMAGE_SKY_MID, accentColor, IMAGE_TINT_MIX)
    val shadowAlpha = if (isDark) FOLDER_SHADOW_ALPHA_DARK else FOLDER_SHADOW_ALPHA_LIGHT

    Canvas(modifier = modifier.size(iconSize)) {
        val unit = size.minDimension / ICON_VIEWBOX_SIZE
        val outerCorner = CornerRadius(3f * unit, 3f * unit)
        val innerCorner = CornerRadius(1.6f * unit, 1.6f * unit)

        drawRoundRect(
            color = Color.Black.copy(alpha = shadowAlpha),
            topLeft = Offset(3.4f * unit, 9.6f * unit),
            size = Size(41.2f * unit, 31.6f * unit),
            cornerRadius = outerCorner
        )
        drawRoundRect(
            color = IMAGE_FRAME_COLOR,
            topLeft = Offset(3f * unit, 8f * unit),
            size = Size(42f * unit, 32f * unit),
            cornerRadius = outerCorner
        )
        drawRoundRect(
            color = Color.Black.copy(alpha = PAPER_STROKE_ALPHA),
            topLeft = Offset(3f * unit, 8f * unit),
            size = Size(42f * unit, 32f * unit),
            cornerRadius = outerCorner,
            style = Stroke(width = 0.8f * unit)
        )
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(skyTop, skyMid, IMAGE_SKY_BOTTOM),
                startY = 10.6f * unit,
                endY = 37.4f * unit
            ),
            topLeft = Offset(5.6f * unit, 10.6f * unit),
            size = Size(36.8f * unit, 26.8f * unit),
            cornerRadius = innerCorner
        )
        drawCircle(
            color = IMAGE_SUN_COLOR.copy(alpha = IMAGE_SUN_ALPHA),
            radius = 3.8f * unit,
            center = Offset(33.5f * unit, 18.2f * unit)
        )

        val backMountain = Path().apply {
            moveTo(5.6f * unit, 37.4f * unit)
            lineTo(15.8f * unit, 24.8f * unit)
            lineTo(23.2f * unit, 33.1f * unit)
            lineTo(28.4f * unit, 27.7f * unit)
            lineTo(42.4f * unit, 37.4f * unit)
            close()
        }
        drawPath(backMountain, color = IMAGE_MOUNTAIN_BACK.copy(alpha = IMAGE_MOUNTAIN_BACK_ALPHA))

        val frontMountain = Path().apply {
            moveTo(16f * unit, 37.4f * unit)
            lineTo(25.5f * unit, 28.2f * unit)
            lineTo(33f * unit, 34.2f * unit)
            lineTo(42.4f * unit, 30f * unit)
            lineTo(42.4f * unit, 37.4f * unit)
            close()
        }
        drawPath(frontMountain, color = IMAGE_MOUNTAIN_FRONT.copy(alpha = IMAGE_MOUNTAIN_FRONT_ALPHA))
    }
}

@Composable
private fun VideoMediaGridIcon(
    iconSize: Dp,
    accentColor: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val bgStart = lerp(VIDEO_BG_START, accentColor, VIDEO_TINT_MIX)
    val bgEnd = lerp(VIDEO_BG_END, accentColor, VIDEO_END_TINT_MIX)
    val shadowAlpha = if (isDark) FOLDER_SHADOW_ALPHA_DARK else FOLDER_SHADOW_ALPHA_LIGHT

    Canvas(modifier = modifier.size(iconSize)) {
        val unit = size.minDimension / ICON_VIEWBOX_SIZE
        val frameCorner = CornerRadius(4f * unit, 4f * unit)
        val sprocketCorner = CornerRadius(0.8f * unit, 0.8f * unit)

        drawRoundRect(
            color = Color.Black.copy(alpha = shadowAlpha),
            topLeft = Offset(3.4f * unit, 10.6f * unit),
            size = Size(41.2f * unit, 29.6f * unit),
            cornerRadius = frameCorner
        )
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(bgStart, bgEnd),
                start = Offset(3f * unit, 9f * unit),
                end = Offset(45f * unit, 39f * unit)
            ),
            topLeft = Offset(3f * unit, 9f * unit),
            size = Size(42f * unit, 30f * unit),
            cornerRadius = frameCorner
        )
        drawRoundRect(
            color = Color.White.copy(alpha = VIDEO_BORDER_ALPHA),
            topLeft = Offset(3f * unit, 9f * unit),
            size = Size(42f * unit, 30f * unit),
            cornerRadius = frameCorner,
            style = Stroke(width = 1f * unit)
        )

        val sprocketY = floatArrayOf(12.5f, 18.5f, 24.5f, 30.5f)
        for (y in sprocketY) {
            drawRoundRect(
                color = Color.White.copy(alpha = VIDEO_SPROCKET_ALPHA),
                topLeft = Offset(6f * unit, y * unit),
                size = Size(3.5f * unit, 3f * unit),
                cornerRadius = sprocketCorner
            )
            drawRoundRect(
                color = Color.White.copy(alpha = VIDEO_SPROCKET_ALPHA),
                topLeft = Offset(38.5f * unit, y * unit),
                size = Size(3.5f * unit, 3f * unit),
                cornerRadius = sprocketCorner
            )
        }

        val center = Offset(24f * unit, 24f * unit)
        drawCircle(
            color = Color.White.copy(alpha = VIDEO_PLAY_BG_ALPHA),
            radius = 8f * unit,
            center = center
        )
        drawCircle(
            color = Color.White.copy(alpha = VIDEO_PLAY_STROKE_ALPHA),
            radius = 8f * unit,
            center = center,
            style = Stroke(width = 1f * unit)
        )
        val playTriangle = Path().apply {
            moveTo(21.8f * unit, 19.8f * unit)
            lineTo(29f * unit, 24f * unit)
            lineTo(21.8f * unit, 28.2f * unit)
            close()
        }
        drawPath(playTriangle, color = Color.White.copy(alpha = VIDEO_PLAY_ICON_ALPHA))
    }
}

@Composable
private fun AudioMediaGridIcon(
    iconSize: Dp,
    badge: String,
    accentColor: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val baseBg = if (isDark) AUDIO_SURFACE_DARK else AUDIO_SURFACE_LIGHT
    val cardTop = lerp(baseBg, accentColor, AUDIO_TINT_MIX)
    val cardBottom = lerp(baseBg, Color.Black, AUDIO_BOTTOM_DARK_MIX)
    val shadowAlpha = if (isDark) FOLDER_SHADOW_ALPHA_DARK else FOLDER_SHADOW_ALPHA_LIGHT
    val density = LocalDensity.current
    val badgeFontSize = with(density) { (iconSize * PAPER_BADGE_FONT_RATIO).toSp() }

    Box(modifier = modifier.size(iconSize), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(iconSize)) {
            val unit = size.minDimension / ICON_VIEWBOX_SIZE
            val corner = CornerRadius(6f * unit, 6f * unit)
            drawRoundRect(
                color = Color.Black.copy(alpha = shadowAlpha),
                topLeft = Offset(5.5f * unit, 6.8f * unit),
                size = Size(37f * unit, 37.5f * unit),
                cornerRadius = corner
            )
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(cardTop, cardBottom),
                    startY = 5f * unit,
                    endY = 43f * unit
                ),
                topLeft = Offset(5f * unit, 5f * unit),
                size = Size(38f * unit, 38f * unit),
                cornerRadius = corner
            )
            drawRoundRect(
                color = accentColor.copy(alpha = AUDIO_RING_ALPHA),
                topLeft = Offset(5f * unit, 5f * unit),
                size = Size(38f * unit, 38f * unit),
                cornerRadius = corner,
                style = Stroke(width = 1f * unit)
            )
            drawCircle(
                color = accentColor.copy(alpha = AUDIO_INNER_RING_ALPHA),
                radius = 12f * unit,
                center = Offset(24f * unit, 21f * unit),
                style = Stroke(width = 1f * unit)
            )
        }
        Icon(
            imageVector = Icons.Filled.AudioFile,
            contentDescription = null,
            tint = Color.White.copy(alpha = VIDEO_PLAY_ICON_ALPHA),
            modifier = Modifier
                .size(iconSize * AUDIO_GLYPH_SIZE_RATIO)
                .offset(y = iconSize * AUDIO_GLYPH_OFFSET_Y_RATIO)
        )
        Text(
            text = badge,
            color = lerp(accentColor, Color.White, AUDIO_BADGE_LIGHT_MIX),
            fontSize = badgeFontSize,
            lineHeight = badgeFontSize,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.offset(y = iconSize * AUDIO_BADGE_OFFSET_Y_RATIO)
        )
    }
}
