package me.newbieeming.theme.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import me.newbieeming.theme.DesktopTokens
import me.newbieeming.theme.ThemeDividerOrnament
import me.newbieeming.theme.ThemeTabBadgePreset

private const val HAT_ROTATION_DEG = 10f
private const val HAT_RED_TOP_DARK_HEX = 0xFFD63842
private const val HAT_RED_BOTTOM_DARK_HEX = 0xFF981D27
private const val HAT_RED_TOP_LIGHT_HEX = 0xFFC4222A
private const val HAT_RED_BOTTOM_LIGHT_HEX = 0xFF8D151D
private const val HAT_FUR_DARK_HEX = 0xFFF6EFE4
private const val HAT_FUR_EDGE_DARK_HEX = 0xFFD4C5B2
private const val HAT_FUR_LIGHT_HEX = 0xFFFFFBF5
private const val HAT_FUR_EDGE_LIGHT_HEX = 0xFFDFD2C0
private const val HAT_HIGHLIGHT_ALPHA = 0.24f
private const val HAT_EDGE_STROKE_RATIO = 0.022f
private const val HAT_HIGHLIGHT_STROKE_RATIO = 0.036f

private const val NEW_YEAR_STAR_PRIMARY_DARK_HEX = 0xFFF7D98C
private const val NEW_YEAR_STAR_SECONDARY_DARK_HEX = 0xFFE8BA5A
private const val NEW_YEAR_STAR_PRIMARY_LIGHT_HEX = 0xFFC99220
private const val NEW_YEAR_STAR_SECONDARY_LIGHT_HEX = 0xFFB88424
private const val NEW_YEAR_HALO_ALPHA_DARK = 0.34f
private const val NEW_YEAR_HALO_ALPHA_LIGHT = 0.24f
private const val STAR_INNER_RATIO = 0.24f

private val DIVIDER_LINE_THICKNESS = 1.dp
private val DIVIDER_ORNAMENT_HEIGHT = 5.dp
private const val DIVIDER_STOP_SOLID = 0.62f
private const val DIVIDER_STOP_GLINT = 0.88f
private const val DIVIDER_GLINT_ALPHA_DARK = 0.56f
private const val DIVIDER_GLINT_ALPHA_LIGHT = 0.48f
private const val DIVIDER_TAIL_ALPHA = 0.24f
private const val DIVIDER_ORNAMENT_ALPHA_DARK = 0.72f
private const val DIVIDER_ORNAMENT_ALPHA_LIGHT = 0.62f

private val OK_HALO_EXTRA_SIZE = 16.dp
private val OK_HALO_RING_WIDTH = 1.dp
private const val OK_HALO_RING_ALPHA_DARK = 0.42f
private const val OK_HALO_RING_ALPHA_LIGHT = 0.32f
private const val OK_HALO_GLOW_ALPHA_DARK = 0.28f
private const val OK_HALO_GLOW_ALPHA_LIGHT = 0.18f

private val STORAGE_BAR_HEIGHT = 6.dp
private val STORAGE_BAR_RADIUS = 3.dp
private val STORAGE_BAR_GAP = 2.dp
private val STORAGE_BAR_BORDER_WIDTH = 1.dp
private const val STORAGE_MIN_SEGMENT = 0.01f
private const val STORAGE_MAX_GAP_RATIO = 0.99f
private const val STORAGE_FULL_RATIO = 0.999f
private const val STORAGE_MIN_EMPTY_WEIGHT = 0.001f
private const val SPARK_GLOW_RADIUS_FACTOR = 2.1f
private const val SPARK_CORE_RADIUS_FACTOR = 0.62f
private const val SPARK_GLOW_ALPHA_DARK = 0.56f
private const val SPARK_GLOW_ALPHA_LIGHT = 0.38f

/**
 * 渲染当前主题对应的选中导航标签角标
 *
 * @param tokens 当前主题令牌，atmosphere 为 null 时不渲染
 * @param modifier 尺寸与偏移修饰符
 */
@Composable
fun ThemeTabAccentBadge(
    tokens: DesktopTokens,
    modifier: Modifier = Modifier
) {
    val tabBadge = tokens.atmosphere?.tabBadge ?: return
    val image = tabBadge.image
    if (image != null) {
        val bitmap = rememberThemeAssetBitmap(image) ?: return
        Image(
            bitmap = bitmap,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = modifier
        )
        return
    }
    when (tabBadge.preset) {
        ThemeTabBadgePreset.SantaHat -> ChristmasTabHat(isDark = tokens.isDark, modifier = modifier)
        ThemeTabBadgePreset.Starburst -> NewYearTabStar(isDark = tokens.isDark, modifier = modifier)
        ThemeTabBadgePreset.None -> Unit
    }
}

/**
 * 渲染选中导航标签右上角的极简圣诞帽角标
 *
 * @param isDark 当前是否为深色模式，用于调整帽身绯红与毛边对比度
 * @param modifier 尺寸与偏移修饰符
 */
@Composable
fun ChristmasTabHat(
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val redTop = Color(if (isDark) HAT_RED_TOP_DARK_HEX else HAT_RED_TOP_LIGHT_HEX)
    val redBottom = Color(if (isDark) HAT_RED_BOTTOM_DARK_HEX else HAT_RED_BOTTOM_LIGHT_HEX)
    val furColor = Color(if (isDark) HAT_FUR_DARK_HEX else HAT_FUR_LIGHT_HEX)
    val furEdge = Color(if (isDark) HAT_FUR_EDGE_DARK_HEX else HAT_FUR_EDGE_LIGHT_HEX)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        rotate(degrees = HAT_ROTATION_DEG, pivot = Offset(w * 0.45f, h * 0.65f)) {
            val conePath = Path().apply {
                moveTo(w * 0.14f, h * 0.68f)
                cubicTo(w * 0.18f, h * 0.26f, w * 0.44f, h * 0.05f, w * 0.66f, h * 0.16f)
                cubicTo(w * 0.78f, h * 0.22f, w * 0.86f, h * 0.36f, w * 0.90f, h * 0.54f)
                cubicTo(w * 0.81f, h * 0.48f, w * 0.74f, h * 0.44f, w * 0.68f, h * 0.42f)
                cubicTo(w * 0.60f, h * 0.47f, w * 0.58f, h * 0.58f, w * 0.58f, h * 0.68f)
                close()
            }
            drawPath(
                path = conePath,
                brush = Brush.linearGradient(
                    colors = listOf(redTop, redBottom),
                    start = Offset(w * 0.20f, h * 0.12f),
                    end = Offset(w * 0.82f, h * 0.68f)
                )
            )
            val foldHighlight = Path().apply {
                moveTo(w * 0.26f, h * 0.59f)
                cubicTo(w * 0.30f, h * 0.34f, w * 0.46f, h * 0.18f, w * 0.61f, h * 0.25f)
            }
            drawPath(
                path = foldHighlight,
                color = furColor.copy(alpha = HAT_HIGHLIGHT_ALPHA),
                style = Stroke(width = w * HAT_HIGHLIGHT_STROKE_RATIO, cap = StrokeCap.Round)
            )

            val edgeStroke = Stroke(width = (w * HAT_EDGE_STROKE_RATIO).coerceAtLeast(0.7f))
            val brimTopLeft = Offset(w * 0.08f, h * 0.62f)
            val brimSize = Size(w * 0.55f, h * 0.22f)
            val brimCorner = CornerRadius(brimSize.height * 0.5f, brimSize.height * 0.5f)
            drawRoundRect(color = furColor, topLeft = brimTopLeft, size = brimSize, cornerRadius = brimCorner)
            drawRoundRect(color = furEdge, topLeft = brimTopLeft, size = brimSize, cornerRadius = brimCorner, style = edgeStroke)

            val pomCenter = Offset(w * 0.90f, h * 0.56f)
            val pomRadius = w * 0.095f
            drawCircle(color = furColor, radius = pomRadius, center = pomCenter)
            drawCircle(color = furEdge, radius = pomRadius, center = pomCenter, style = edgeStroke)
        }
    }
}

/**
 * 渲染选中导航标签右上角的鎏金双星角标
 *
 * @param isDark 当前是否为深色模式，用于调整星芒亮度与光晕透明度
 * @param modifier 尺寸与偏移修饰符
 */
@Composable
fun NewYearTabStar(
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val primary = Color(if (isDark) NEW_YEAR_STAR_PRIMARY_DARK_HEX else NEW_YEAR_STAR_PRIMARY_LIGHT_HEX)
    val secondary = Color(if (isDark) NEW_YEAR_STAR_SECONDARY_DARK_HEX else NEW_YEAR_STAR_SECONDARY_LIGHT_HEX)
    val haloAlpha = if (isDark) NEW_YEAR_HALO_ALPHA_DARK else NEW_YEAR_HALO_ALPHA_LIGHT

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val mainCenter = Offset(w * 0.45f, h * 0.54f)
        val haloRadius = h * 0.44f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(secondary.copy(alpha = haloAlpha), Color.Transparent),
                center = mainCenter,
                radius = haloRadius
            ),
            radius = haloRadius,
            center = mainCenter
        )
        drawAccentStar(center = mainCenter, outerRadius = h * 0.40f, color = primary)
        drawAccentStar(center = Offset(w * 0.79f, h * 0.24f), outerRadius = h * 0.16f, color = secondary)
        drawCircle(color = primary.copy(alpha = 0.88f), radius = h * 0.048f, center = Offset(w * 0.21f, h * 0.23f))
    }
}

/**
 * 渲染适配主题氛围的水平分割线，普通主题回退标准 1dp 细线
 *
 * @param tokens 当前主题令牌
 * @param modifier 外部布局修饰符
 * @param showEndOrnament 是否在右侧末端绘制微型节日装饰端点
 */
@Composable
fun ThemeAccentDivider(
    tokens: DesktopTokens,
    modifier: Modifier = Modifier,
    showEndOrnament: Boolean = true
) {
    val divider = tokens.atmosphere?.divider
    if (divider == null) {
        HorizontalDivider(modifier = modifier, thickness = DIVIDER_LINE_THICKNESS, color = tokens.rule)
        return
    }
    val hasOrnament = showEndOrnament && divider.ornament != ThemeDividerOrnament.None
    val height = if (hasOrnament) DIVIDER_ORNAMENT_HEIGHT else DIVIDER_LINE_THICKNESS
    val isDark = tokens.isDark
    val glintAlpha = if (isDark) DIVIDER_GLINT_ALPHA_DARK else DIVIDER_GLINT_ALPHA_LIGHT
    val ornamentAlpha = if (isDark) DIVIDER_ORNAMENT_ALPHA_DARK else DIVIDER_ORNAMENT_ALPHA_LIGHT
    val shimmerColor = divider.shimmerColor
    val secondaryColor = divider.secondaryColor ?: shimmerColor
    val ornamentColor = divider.ornamentColor ?: shimmerColor

    Canvas(modifier = modifier.fillMaxWidth().height(height)) {
        val midY = size.height * 0.5f
        val endX = if (hasOrnament) size.width - height.toPx() * 0.8f else size.width
        drawLine(
            brush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0f to tokens.rule,
                    DIVIDER_STOP_SOLID to tokens.rule,
                    DIVIDER_STOP_GLINT to shimmerColor.copy(alpha = glintAlpha),
                    1f to secondaryColor.copy(alpha = DIVIDER_TAIL_ALPHA)
                ),
                startX = 0f,
                endX = endX.coerceAtLeast(1f)
            ),
            start = Offset(0f, midY),
            end = Offset(endX.coerceAtLeast(0f), midY),
            strokeWidth = DIVIDER_LINE_THICKNESS.toPx()
        )
        if (!hasOrnament) return@Canvas
        drawDividerOrnament(
            ornament = divider.ornament,
            midY = midY,
            secondaryColor = secondaryColor,
            ornamentColor = ornamentColor,
            ornamentAlpha = ornamentAlpha
        )
    }
}

private fun DrawScope.drawDividerOrnament(
    ornament: ThemeDividerOrnament,
    midY: Float,
    secondaryColor: Color,
    ornamentColor: Color,
    ornamentAlpha: Float
) {
    when (ornament) {
        ThemeDividerOrnament.Diamond -> {
            val r = 2.4.dp.toPx()
            val cx = size.width - r
            val diamond = Path().apply {
                moveTo(cx, midY - r)
                lineTo(cx + r, midY)
                lineTo(cx, midY + r)
                lineTo(cx - r, midY)
                close()
            }
            drawPath(path = diamond, color = ornamentColor.copy(alpha = ornamentAlpha))
        }
        ThemeDividerOrnament.Holly -> {
            val dotRadius = 2.0.dp.toPx()
            val cx = size.width - dotRadius - 1.dp.toPx()
            drawLine(
                color = secondaryColor.copy(alpha = ornamentAlpha),
                start = Offset(cx - 5.dp.toPx(), midY - 1.6.dp.toPx()),
                end = Offset(cx - 1.8.dp.toPx(), midY),
                strokeWidth = 1.1.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawLine(
                color = secondaryColor.copy(alpha = ornamentAlpha),
                start = Offset(cx - 5.dp.toPx(), midY + 1.6.dp.toPx()),
                end = Offset(cx - 1.8.dp.toPx(), midY),
                strokeWidth = 1.1.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawCircle(color = ornamentColor.copy(alpha = ornamentAlpha), radius = dotRadius, center = Offset(cx, midY))
        }
        ThemeDividerOrnament.None -> Unit
    }
}

/**
 * 渲染方向盘中心 OK 按钮背后的柔和光晕与细线外环
 *
 * @param tokens 当前主题令牌，未启用 okHalo 时不渲染
 * @param buttonSize OK 按钮直径
 * @param modifier 外部对齐修饰符
 */
@Composable
fun ThemeOkButtonHalo(
    tokens: DesktopTokens,
    buttonSize: Dp,
    modifier: Modifier = Modifier
) {
    val okHalo = tokens.atmosphere?.okHalo?.takeIf { it.enabled } ?: return
    val haloSize = buttonSize + OK_HALO_EXTRA_SIZE
    val isDark = tokens.isDark
    val glowAlpha = if (isDark) OK_HALO_GLOW_ALPHA_DARK else OK_HALO_GLOW_ALPHA_LIGHT
    val ringAlpha = if (isDark) OK_HALO_RING_ALPHA_DARK else OK_HALO_RING_ALPHA_LIGHT
    val ringColor = okHalo.ringColor ?: tokens.accent

    Canvas(modifier = modifier.size(haloSize)) {
        val center = Offset(size.width * 0.5f, size.height * 0.5f)
        val outerRadius = size.minDimension * 0.5f
        val ringRadius = outerRadius - 2.dp.toPx()
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(tokens.accent.copy(alpha = glowAlpha), Color.Transparent),
                center = center,
                radius = outerRadius
            ),
            radius = outerRadius,
            center = center
        )
        drawCircle(
            color = ringColor.copy(alpha = ringAlpha),
            radius = ringRadius,
            center = center,
            style = Stroke(width = OK_HALO_RING_WIDTH.toPx())
        )
    }
}

/**
 * 渲染内部存储进度条，启用 progressSpark 且非高占用警示态时使用渐变填充与末端星光点缀
 *
 * @param ratio 已用空间占比，范围 0f..1f
 * @param isHighUsage 是否处于高占用警示态
 * @param tokens 当前主题令牌
 * @param modifier 外部布局修饰符
 */
@Composable
fun ThemeStorageProgressBar(
    ratio: Float,
    isHighUsage: Boolean,
    tokens: DesktopTokens,
    modifier: Modifier = Modifier
) {
    val progressSpark = if (isHighUsage) null else tokens.atmosphere?.progressSpark?.takeIf { it.enabled }
    val solidFill = if (isHighUsage) tokens.statusDanger else tokens.accent
    val highlightColor = progressSpark?.highlightColor ?: tokens.accent
    val fillBrush = if (progressSpark != null) {
        Brush.horizontalGradient(listOf(tokens.accent, highlightColor))
    } else {
        Brush.horizontalGradient(listOf(solidFill, solidFill))
    }
    val shape = RoundedCornerShape(STORAGE_BAR_RADIUS)

    Box(modifier = modifier.fillMaxWidth().height(STORAGE_BAR_HEIGHT)) {
        Row(modifier = Modifier.fillMaxWidth().fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
            if (ratio > 0f) {
                Box(modifier = Modifier.weight(ratio.coerceIn(STORAGE_MIN_SEGMENT, 1f)).fillMaxHeight()) {
                    Box(modifier = Modifier.matchParentSize().background(fillBrush, shape))
                    if (progressSpark != null && ratio < STORAGE_FULL_RATIO) {
                        SparkTipDot(
                            color = highlightColor,
                            isDark = tokens.isDark,
                            modifier = Modifier.align(Alignment.CenterEnd)
                        )
                    }
                }
            }
            if (ratio in STORAGE_MIN_SEGMENT..STORAGE_MAX_GAP_RATIO) {
                Spacer(Modifier.width(STORAGE_BAR_GAP))
            }
            if (ratio < STORAGE_FULL_RATIO) {
                Box(
                    modifier = Modifier
                        .weight((1f - ratio).coerceAtLeast(STORAGE_MIN_EMPTY_WEIGHT))
                        .fillMaxHeight()
                        .background(tokens.controlFill, shape)
                        .border(STORAGE_BAR_BORDER_WIDTH, tokens.rule, shape)
                )
            }
        }
    }
}

@Composable
private fun SparkTipDot(
    color: Color,
    isDark: Boolean,
    modifier: Modifier = Modifier
) {
    val glowAlpha = if (isDark) SPARK_GLOW_ALPHA_DARK else SPARK_GLOW_ALPHA_LIGHT
    Canvas(modifier = modifier.size(STORAGE_BAR_HEIGHT)) {
        val center = Offset(size.width, size.height * 0.5f)
        val baseRadius = size.height * 0.5f
        val glowRadius = baseRadius * SPARK_GLOW_RADIUS_FACTOR
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(color.copy(alpha = glowAlpha), Color.Transparent),
                center = center,
                radius = glowRadius
            ),
            radius = glowRadius,
            center = center
        )
        drawCircle(color = color, radius = baseRadius * SPARK_CORE_RADIUS_FACTOR, center = center)
    }
}

private fun DrawScope.drawAccentStar(center: Offset, outerRadius: Float, color: Color) {
    val innerRadius = outerRadius * STAR_INNER_RATIO
    val path = Path().apply {
        moveTo(center.x, center.y - outerRadius)
        lineTo(center.x + innerRadius, center.y - innerRadius)
        lineTo(center.x + outerRadius, center.y)
        lineTo(center.x + innerRadius, center.y + innerRadius)
        lineTo(center.x, center.y + outerRadius)
        lineTo(center.x - innerRadius, center.y + innerRadius)
        lineTo(center.x - outerRadius, center.y)
        lineTo(center.x - innerRadius, center.y - innerRadius)
        close()
    }
    drawPath(path = path, color = color)
}
