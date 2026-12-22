package me.newbieeming.screen.uihierarchy

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.component.uiString
import me.newbieeming.theme.LocalDesktopTokens
import kotlin.math.min

@Composable
internal fun UiHierarchyScreenshotCard(
    state: UiHierarchyUiState,
    viewModel: UiHierarchyViewModel,
    modifier: Modifier
) {
    val tokens = LocalDesktopTokens.current
    val selectedNode = state.selectedNode
    Box(modifier = modifier.background(tokens.card)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Outlined.PhotoCamera,
                    contentDescription = null,
                    tint = tokens.accent,
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = uiString("uihierarchy.screenshot.title"),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.ink,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = uiString(
                        "uihierarchy.screenshot.dimensions",
                        state.screenshotWidth,
                        state.screenshotHeight
                    ),
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    color = tokens.muted
                )
            }
            HorizontalDivider(thickness = 1.dp, color = tokens.rule)
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(tokens.panel)
            ) {
                val screenshot = state.screenshot ?: return@BoxWithConstraints
                val imageRect = fittedImageRect(
                    container = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat()),
                    imageWidth = state.screenshotWidth,
                    imageHeight = state.screenshotHeight
                )
                if (imageRect.width > 0f && imageRect.height > 0f) {
                    // 图像与描边使用同一个拟合矩形，选框和点击坐标也按该矩形换算。
                    val density = LocalDensity.current
                    val left = with(density) { imageRect.left.toDp() }
                    val top = with(density) { imageRect.top.toDp() }
                    val width = with(density) { imageRect.width.toDp() }
                    val height = with(density) { imageRect.height.toDp() }
                    Box(
                        modifier = Modifier
                            .offset(left, top)
                            .size(width, height)
                            .border(1.dp, tokens.rule)
                    ) {
                        Image(
                            bitmap = screenshot,
                            contentDescription = uiString("uihierarchy.screenshot.title"),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(
                            state.screenshotWidth,
                            state.screenshotHeight,
                            state.tree
                        ) {
                            detectTapGestures { offset ->
                                val container = Size(size.width.toFloat(), size.height.toFloat())
                                mapScreenshotPoint(
                                    offset = offset,
                                    container = container,
                                    imageWidth = state.screenshotWidth,
                                    imageHeight = state.screenshotHeight
                                )?.let { point ->
                                    viewModel.hitTestScreenshot(point.first, point.second)
                                }
                            }
                        }
                ) {
                    if (selectedNode == null || !selectedNode.hasValidBounds) return@Canvas
                    val imageRect = fittedImageRect(
                        container = size,
                        imageWidth = state.screenshotWidth,
                        imageHeight = state.screenshotHeight
                    )
                    if (imageRect.width <= 0f || imageRect.height <= 0f) return@Canvas
                    val scaleX = imageRect.width / state.screenshotWidth
                    val scaleY = imageRect.height / state.screenshotHeight
                    val left = imageRect.left + selectedNode.bounds.left * scaleX
                    val top = imageRect.top + selectedNode.bounds.top * scaleY
                    val boxSize = Size(
                        selectedNode.bounds.width * scaleX,
                        selectedNode.bounds.height * scaleY
                    )
                    drawRect(
                        color = tokens.accent.copy(alpha = 0.14f),
                        topLeft = Offset(left, top),
                        size = boxSize
                    )
                    drawRect(
                        color = tokens.accent,
                        topLeft = Offset(left, top),
                        size = boxSize,
                        style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Miter)
                    )
                }
            }
        }
    }
}

private fun fittedImageRect(
    container: Size,
    imageWidth: Int,
    imageHeight: Int
): Rect {
    if (imageWidth <= 0 || imageHeight <= 0 || container.width <= 0f || container.height <= 0f) {
        return Rect.Zero
    }
    val scale = min(container.width / imageWidth, container.height / imageHeight)
    val width = imageWidth * scale
    val height = imageHeight * scale
    val left = (container.width - width) / 2f
    val top = (container.height - height) / 2f
    return Rect(offset = Offset(left, top), size = Size(width, height))
}

private fun mapScreenshotPoint(
    offset: Offset,
    container: Size,
    imageWidth: Int,
    imageHeight: Int
): Pair<Int, Int>? {
    val rect = fittedImageRect(container, imageWidth, imageHeight)
    if (rect.width <= 0f || rect.height <= 0f || !rect.contains(offset)) return null
    val x = ((offset.x - rect.left) / rect.width * imageWidth)
        .toInt()
        .coerceIn(0, imageWidth - 1)
    val y = ((offset.y - rect.top) / rect.height * imageHeight)
        .toInt()
        .coerceIn(0, imageHeight - 1)
    return x to y
}
