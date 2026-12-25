package me.newbieeming.screen.file.preview

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.DeviceFileEntry
import me.newbieeming.theme.DesktopTokens
import me.newbieeming.theme.LocalDesktopTokens
import kotlin.math.roundToInt

private const val CHECKER_SQUARE_DP = 12
private const val CHECKER_ALPHA = 0.55f
private const val CHECKER_PARITY = 2
private const val IMAGE_VIEWPORT_PADDING_DP = 20
private const val IMAGE_ZOOM_MIN = 0.01f
private const val IMAGE_ZOOM_MAX = 8f
private const val IMAGE_FIT_MAX_ZOOM = 1f
private const val IMAGE_ZOOM_FACTOR = 1.25f
private const val IMAGE_FIT_MIN_VIEWPORT_DP = 1f
private const val ZOOM_PERCENT_WIDTH_DP = 46
private const val ZOOM_BUTTON_HEIGHT_DP = 24
private const val PERCENT_ROUNDING_FORMAT = "%d%%"

/**
 * 渲染受视口约束的图片预览，通过 graphicsLayer 实现放大与拖动避免 requiredSize 超过 Compose 尺寸上限
 *
 * @param content 图片内容
 * @param entry 当前文件
 * @param zoom 用户指定的缩放比例，null 表示适应视口
 * @param onZoomChange 更新用户缩放比例
 * @param onEffectiveZoomChange 更新实际显示比例
 */
@Composable
internal fun PreviewImageBody(
    content: FilePreviewContent.Image,
    entry: DeviceFileEntry,
    zoom: Float?,
    onZoomChange: (Float?) -> Unit,
    onEffectiveZoomChange: (Float) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val density = LocalDensity.current
    val imageWidthDp = (content.width / density.density).coerceAtLeast(1f)
    val imageHeightDp = (content.height / density.density).coerceAtLeast(1f)
    var panOffset by remember(entry.absolutePath, zoom == null) { mutableStateOf(Offset.Zero) }
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val fitZoom = calculateFitZoom(
            viewportWidth = maxWidth.value,
            viewportHeight = maxHeight.value,
            imageWidth = imageWidthDp,
            imageHeight = imageHeightDp
        )
        val currentZoom = (zoom ?: fitZoom).coerceIn(IMAGE_ZOOM_MIN, IMAGE_ZOOM_MAX)
        val visualScale = (currentZoom / fitZoom).coerceAtLeast(IMAGE_ZOOM_MIN)
        val maxPanX = with(density) {
            ((imageWidthDp * currentZoom - (maxWidth.value - IMAGE_VIEWPORT_PADDING_DP * 2)).coerceAtLeast(0f) / 2f).dp.toPx()
        }
        val maxPanY = with(density) {
            ((imageHeightDp * currentZoom - (maxHeight.value - IMAGE_VIEWPORT_PADDING_DP * 2)).coerceAtLeast(0f) / 2f).dp.toPx()
        }
        val clampedPan = Offset(
            panOffset.x.coerceIn(-maxPanX, maxPanX),
            panOffset.y.coerceIn(-maxPanY, maxPanY)
        )
        SideEffect { onEffectiveZoomChange(currentZoom) }
        PreviewCheckerboard(Modifier.matchParentSize(), tokens)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(IMAGE_VIEWPORT_PADDING_DP.dp)
                .clipToBounds()
                .pointerInput(maxPanX, maxPanY) {
                    if (maxPanX <= 0f && maxPanY <= 0f) return@pointerInput
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        panOffset = Offset(
                            (panOffset.x + dragAmount.x).coerceIn(-maxPanX, maxPanX),
                            (panOffset.y + dragAmount.y).coerceIn(-maxPanY, maxPanY)
                        )
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = content.bitmap,
                contentDescription = entry.name,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = visualScale
                        scaleY = visualScale
                        translationX = clampedPan.x
                        translationY = clampedPan.y
                    },
                contentScale = ContentScale.Fit
            )
        }
        PreviewZoomBar(
            zoom = currentZoom,
            onZoomIn = { onZoomChange((currentZoom * IMAGE_ZOOM_FACTOR).coerceAtMost(IMAGE_ZOOM_MAX)) },
            onZoomOut = { onZoomChange((currentZoom / IMAGE_ZOOM_FACTOR).coerceAtLeast(IMAGE_ZOOM_MIN)) },
            onFit = {
                panOffset = Offset.Zero
                onZoomChange(null)
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = PREVIEW_CONTENT_PADDING_DP.dp)
        )
    }
}

private fun calculateFitZoom(
    viewportWidth: Float,
    viewportHeight: Float,
    imageWidth: Float,
    imageHeight: Float
): Float {
    val availableWidth = (viewportWidth - IMAGE_VIEWPORT_PADDING_DP * 2)
        .coerceAtLeast(IMAGE_FIT_MIN_VIEWPORT_DP)
    val availableHeight = (viewportHeight - IMAGE_VIEWPORT_PADDING_DP * 2)
        .coerceAtLeast(IMAGE_FIT_MIN_VIEWPORT_DP)
    return minOf(availableWidth / imageWidth, availableHeight / imageHeight)
        .coerceIn(IMAGE_ZOOM_MIN, IMAGE_FIT_MAX_ZOOM)
}

@Composable
private fun PreviewCheckerboard(modifier: Modifier, tokens: DesktopTokens) {
    Canvas(modifier) {
        drawRect(tokens.canvas)
        val cell = CHECKER_SQUARE_DP.dp.toPx()
        var y = 0f
        var row = 0
        while (y < size.height) {
            var x = 0f
            var column = 0
            while (x < size.width) {
                if ((row + column) % CHECKER_PARITY == 0) {
                    drawRect(
                        color = tokens.controlFill.copy(alpha = CHECKER_ALPHA),
                        topLeft = Offset(x, y),
                        size = Size(cell, cell)
                    )
                }
                x += cell
                column += 1
            }
            y += cell
            row += 1
        }
    }
}

@Composable
private fun PreviewZoomBar(
    zoom: Float,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onFit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDesktopTokens.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(tokens.controlRadius),
        color = tokens.card.copy(alpha = PREVIEW_FLOATING_ALPHA),
        border = BorderStroke(PREVIEW_HAIRLINE_DP.dp, tokens.rule),
        shadowElevation = PREVIEW_FLOATING_SHADOW_DP.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = PREVIEW_TIGHT_GAP_DP.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PreviewZoomButton("-", onZoomOut)
            Text(
                text = PERCENT_ROUNDING_FORMAT.format((zoom * PREVIEW_PERCENT_SCALE).roundToInt()),
                modifier = Modifier.width(ZOOM_PERCENT_WIDTH_DP.dp),
                color = tokens.ink,
                fontFamily = FontFamily.Monospace,
                fontSize = PREVIEW_SMALL_FONT_SIZE_SP.sp,
                textAlign = TextAlign.Center
            )
            PreviewZoomButton("+", onZoomIn)
            Box(Modifier.width(PREVIEW_HAIRLINE_DP.dp).height(PREVIEW_DIVIDER_SHORT_DP.dp).background(tokens.rule))
            PreviewZoomButton(uiString("file.preview.fit"), onFit)
        }
    }
}

@Composable
private fun PreviewZoomButton(label: String, onClick: () -> Unit) {
    val tokens = LocalDesktopTokens.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(tokens.controlRadius)
    Box(
        modifier = Modifier
            .height(ZOOM_BUTTON_HEIGHT_DP.dp)
            .clip(shape)
            .background(if (hovered) tokens.controlFill else tokens.card.copy(alpha = 0f))
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = PREVIEW_STANDARD_GAP_DP.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = tokens.ink,
            fontSize = PREVIEW_SMALL_FONT_SIZE_SP.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}
