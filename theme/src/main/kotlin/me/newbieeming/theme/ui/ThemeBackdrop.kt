package me.newbieeming.theme.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.newbieeming.theme.DesktopTokens
import me.newbieeming.theme.ThemeAmbientGlowSpec
import me.newbieeming.theme.ThemeAssetSource
import me.newbieeming.theme.ThemeAtmosphere
import me.newbieeming.theme.ThemeBackdropAlignment
import me.newbieeming.theme.ThemeBackdropScale
import me.newbieeming.theme.ThemeDecorPreset
import org.jetbrains.skia.Image as SkiaImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private const val MAX_CACHE_ENTRIES = 6
private const val MAX_CACHE_BYTES = 96L * 1024 * 1024
private const val BYTES_PER_PIXEL = 4L
private const val CACHE_LOAD_FACTOR = 0.75f
private const val MAX_ASSET_BYTES = 5 * 1024 * 1024
private const val MAX_IMAGE_DIMENSION_PX = 2560
private const val STREAM_BUFFER_SIZE = 8192
private const val SHA256_ALGORITHM = "SHA-256"

private const val SNOWFLAKE_ARMS = 6
private const val SNOWFLAKE_BRANCH_RATIO = 0.58f
private const val SNOWFLAKE_BRANCH_LEN_RATIO = 0.34f
private const val SNOWFLAKE_BRANCH_ANGLE_DEG = 42f
private const val FOUR_POINT_INNER_RATIO = 0.24f
private const val DEG_TO_RAD = (PI / 180.0).toFloat()
private const val FULL_CIRCLE_DEG = 360f

private const val GLOW_RADIUS_FACTOR_LARGE = 0.72f
private const val GLOW_RADIUS_FACTOR_MEDIUM = 0.58f
private const val GLOW_RADIUS_FACTOR_RIGHT = 0.65f
private const val SECONDARY_GLOW_ALPHA_RATIO = 0.85f
private const val RIGHT_GLOW_ALPHA_RATIO = 0.65f

private const val VELVET_GOLD_DARK_HEX = 0xFFF2C65E
private const val VELVET_SNOW_DARK_HEX = 0xFFF6F0E8
private const val VELVET_LEAF_DARK_HEX = 0xFF3EBA7E
private const val VELVET_DOT_DARK_HEX = 0xFFE0484D

private const val VELVET_GOLD_LIGHT_HEX = 0xFFBA820A
private const val VELVET_SNOW_LIGHT_HEX = 0xFF9C7B76
private const val VELVET_LEAF_LIGHT_HEX = 0xFF1A6F46
private const val VELVET_DOT_LIGHT_HEX = 0xFFB32028

private const val GALA_GOLD_DARK_HEX = 0xFFE8BA5A
private const val GALA_STAR_DARK_HEX = 0xFFF5CA62
private const val GALA_DUST_DARK_HEX = 0xFFF4F1EA

private const val GALA_STAR_LIGHT_HEX = 0xFF9E6A12
private const val GALA_ACCENT_LIGHT_HEX = 0xFF8B5A0E

private const val ACCENT_STROKE_WIDTH = 1.25f
private const val ARC_STROKE_WIDTH = 1.2f
private const val HORIZON_STROKE_WIDTH = 1.0f
private const val RIBBON_DASH_ON = 4f
private const val RIBBON_DASH_OFF = 6f
private const val PENDANT_STRING_WIDTH = 0.95f
private const val DIAMOND_ASPECT_RATIO = 0.56f
private const val GARLAND_BULB_GLOW_FACTOR = 2.6f
private const val GALA_RIBBON_ALT_DARK_HEX = 0xFFC9963A
private const val GALA_RIBBON_ALT_LIGHT_HEX = 0xFFCFA045
private const val GALA_CONFETTI_ALT_DARK_HEX = 0xFF8FAEE8
private const val GALA_CONFETTI_ALT_LIGHT_HEX = 0xFF647AA6
private const val GALA_BRIGHT_DARK_HEX = 0xFFF7D98C
private const val GALA_BRIGHT_LIGHT_HEX = 0xFFB88218

/**
 * 线程安全的主题图片资源 LRU 缓存，统一负责类路径与本地文件解码及尺寸边界校验
 */
object ThemeAssetImageCache {
    private data class CachedBitmap(
        val bitmap: ImageBitmap,
        val estimatedBytes: Long
    )

    private val cacheLock = Any()
    private val cacheGeneration = AtomicLong(0L)
    private var totalCachedBytes = 0L
    private val entries = LinkedHashMap<String, CachedBitmap>(MAX_CACHE_ENTRIES, CACHE_LOAD_FACTOR, true)

    /**
     * 读取已缓存的主题图片，不触发磁盘或资源解码
     *
     * @param source 图片资源来源
     * @return 命中的位图，未缓存时返回 null
     */
    fun get(source: ThemeAssetSource): ImageBitmap? = synchronized(cacheLock) {
        entries[source.cacheKey]?.bitmap
    }

    /**
     * 优先从缓存获取主题图片，未命中时按字节上限、哈希与尺寸上限安全解码并写入缓存
     *
     * @param source 图片资源来源
     * @return 解码后的位图，资源缺失或校验失败时返回 null
     */
    fun loadOrGet(source: ThemeAssetSource): ImageBitmap? {
        val startGeneration: Long
        synchronized(cacheLock) {
            entries[source.cacheKey]?.let { return it.bitmap }
            startGeneration = cacheGeneration.get()
        }
        val decoded = decodeSource(source) ?: return null
        val estimatedBytes = decoded.width.toLong() * decoded.height.toLong() * BYTES_PER_PIXEL
        synchronized(cacheLock) {
            if (cacheGeneration.get() != startGeneration) {
                return entries[source.cacheKey]?.bitmap ?: decoded
            }
            entries.put(source.cacheKey, CachedBitmap(decoded, estimatedBytes))?.let { previous ->
                totalCachedBytes -= previous.estimatedBytes
            }
            totalCachedBytes += estimatedBytes
            evictOverBudget()
        }
        return decoded
    }

    /**
     * 按缓存键条件批量淘汰条目
     *
     * @param predicate 返回 true 的条目将被移除
     */
    fun evict(predicate: (cacheKey: String) -> Boolean) {
        synchronized(cacheLock) {
            cacheGeneration.incrementAndGet()
            val iterator = entries.entries.iterator()
            while (iterator.hasNext()) {
                val entry = iterator.next()
                if (predicate(entry.key)) {
                    totalCachedBytes -= entry.value.estimatedBytes
                    iterator.remove()
                }
            }
        }
    }

    /**
     * 清空全部已缓存的主题图片
     */
    fun clear() {
        synchronized(cacheLock) {
            cacheGeneration.incrementAndGet()
            entries.clear()
            totalCachedBytes = 0L
        }
    }

    private fun evictOverBudget() {
        val iterator = entries.entries.iterator()
        while (iterator.hasNext() && (entries.size > MAX_CACHE_ENTRIES || totalCachedBytes > MAX_CACHE_BYTES)) {
            val eldest = iterator.next()
            totalCachedBytes -= eldest.value.estimatedBytes
            iterator.remove()
        }
    }

    private fun decodeSource(source: ThemeAssetSource): ImageBitmap? = try {
        val bytes = readSourceBytes(source) ?: return null
        SkiaImage.makeFromEncoded(bytes).use { image ->
            if (image.width !in 1..MAX_IMAGE_DIMENSION_PX || image.height !in 1..MAX_IMAGE_DIMENSION_PX) {
                return null
            }
            image.toComposeImageBitmap()
        }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private fun readSourceBytes(source: ThemeAssetSource): ByteArray? = when (source) {
        is ThemeAssetSource.Classpath -> {
            val stream = ThemeAssetImageCache::class.java.classLoader.getResourceAsStream(source.resourcePath)
                ?: return null
            stream.use { readBoundedBytes(it, MAX_ASSET_BYTES) }
        }
        is ThemeAssetSource.LocalFile -> readVerifiedLocalFile(source)
    }

    private fun readVerifiedLocalFile(source: ThemeAssetSource.LocalFile): ByteArray? {
        if (source.filePath.isBlank() || source.contentHash.isBlank()) return null
        val leafPath = File(source.filePath).toPath()
        val parentPath = leafPath.parent ?: return null
        if (Files.isSymbolicLink(parentPath) || Files.isSymbolicLink(leafPath)) return null
        if (!Files.isDirectory(parentPath, LinkOption.NOFOLLOW_LINKS)) return null
        if (!Files.isRegularFile(leafPath, LinkOption.NOFOLLOW_LINKS)) return null
        val realParent = parentPath.toRealPath(LinkOption.NOFOLLOW_LINKS)
        val realLeaf = leafPath.toRealPath(LinkOption.NOFOLLOW_LINKS)
        if (realLeaf.parent != realParent) return null
        if (Files.size(realLeaf) > MAX_ASSET_BYTES) return null
        val bytes = Files.newInputStream(realLeaf, LinkOption.NOFOLLOW_LINKS).use {
            readBoundedBytes(it, MAX_ASSET_BYTES)
        } ?: return null
        return if (sha256Hex(bytes).equals(source.contentHash, ignoreCase = true)) bytes else null
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance(SHA256_ALGORITHM).digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}

private data class AccentPoint(val xFraction: Float, val yFraction: Float, val radiusPx: Float, val alpha: Float)
private data class FlakePoint(val xFraction: Float, val yFraction: Float, val sizePx: Float, val angleDeg: Float, val alpha: Float)

private val velvetSnowflakes = listOf(
    AccentPoint(0.06f, 0.16f, 15f, 0.24f),
    AccentPoint(0.14f, 0.08f, 9f, 0.18f),
    AccentPoint(0.08f, 0.80f, 12f, 0.18f),
    AccentPoint(0.24f, 0.90f, 10f, 0.16f),
    AccentPoint(0.76f, 0.12f, 11f, 0.17f),
    AccentPoint(0.92f, 0.22f, 8f, 0.15f)
)

private val velvetBokehDots = listOf(
    AccentPoint(0.12f, 0.22f, 2.2f, 0.22f),
    AccentPoint(0.28f, 0.06f, 1.8f, 0.20f),
    AccentPoint(0.46f, 0.08f, 2.0f, 0.18f),
    AccentPoint(0.68f, 0.07f, 1.9f, 0.22f),
    AccentPoint(0.18f, 0.92f, 2.3f, 0.20f),
    AccentPoint(0.86f, 0.88f, 2.1f, 0.22f)
)

private val galaLeftGoldFlakes = listOf(
    FlakePoint(0.60f, 0.07f, 4.4f, 24f, 0.46f),
    FlakePoint(0.74f, 0.12f, 3.6f, -32f, 0.40f),
    FlakePoint(0.84f, 0.13f, 4.0f, 38f, 0.44f),
    FlakePoint(0.04f, 0.20f, 3.6f, -18f, 0.38f),
    FlakePoint(0.03f, 0.56f, 3.4f, 34f, 0.36f),
    FlakePoint(0.15f, 0.94f, 4.0f, -26f, 0.42f),
    FlakePoint(0.82f, 0.94f, 3.6f, 28f, 0.40f)
)

private val galaLeftAltFlakes = listOf(
    FlakePoint(0.50f, 0.04f, 3.2f, 18f, 0.36f),
    FlakePoint(0.86f, 0.05f, 3.0f, -22f, 0.34f),
    FlakePoint(0.04f, 0.92f, 3.2f, 30f, 0.36f),
    FlakePoint(0.67f, 0.95f, 3.0f, -16f, 0.34f)
)

private val galaRightFlakes = listOf(
    FlakePoint(0.08f, 0.22f, 4.2f, -26f, 0.44f),
    FlakePoint(0.92f, 0.30f, 3.6f, 32f, 0.40f),
    FlakePoint(0.09f, 0.92f, 3.8f, 22f, 0.38f),
    FlakePoint(0.94f, 0.86f, 4.0f, -30f, 0.42f),
    FlakePoint(0.26f, 0.95f, 3.2f, -18f, 0.34f)
)

private val velvetStars = listOf(
    AccentPoint(0.19f, 0.19f, 5.5f, 0.34f),
    AccentPoint(0.84f, 0.07f, 6.0f, 0.36f),
    AccentPoint(0.32f, 0.86f, 4.5f, 0.28f),
    AccentPoint(0.94f, 0.36f, 4.0f, 0.26f)
)

private val galaStarbursts = listOf(
    AccentPoint(0.10f, 0.14f, 7.5f, 0.38f),
    AccentPoint(0.28f, 0.09f, 4.5f, 0.28f),
    AccentPoint(0.82f, 0.13f, 8.0f, 0.42f),
    AccentPoint(0.92f, 0.26f, 5.0f, 0.30f),
    AccentPoint(0.16f, 0.82f, 5.5f, 0.28f),
    AccentPoint(0.68f, 0.88f, 4.5f, 0.26f)
)

private val galaStardust = listOf(
    AccentPoint(0.05f, 0.28f, 1.8f, 0.28f),
    AccentPoint(0.18f, 0.23f, 1.4f, 0.22f),
    AccentPoint(0.38f, 0.14f, 1.6f, 0.20f),
    AccentPoint(0.62f, 0.08f, 1.5f, 0.24f),
    AccentPoint(0.75f, 0.20f, 2.0f, 0.30f),
    AccentPoint(0.89f, 0.09f, 1.6f, 0.26f),
    AccentPoint(0.12f, 0.68f, 1.5f, 0.20f),
    AccentPoint(0.30f, 0.91f, 1.8f, 0.22f),
    AccentPoint(0.54f, 0.93f, 1.4f, 0.20f),
    AccentPoint(0.84f, 0.78f, 1.7f, 0.24f)
)

enum class ThemeBackdropPlacement {
    Left,
    Right,
    Full
}

/**
 * 渲染主题氛围背景层，包括径向柔光、矢量装饰与右侧插画叠加
 *
 * @param tokens 当前主题令牌，atmosphere 为 null 时不渲染任何内容
 * @param placement 氛围层放置区域，左侧仅绘制轻量矢量装饰以跳过图片解码
 * @param modifier 外部布局修饰符
 * @param alphaScale 整体透明度缩放系数，范围 0f..1f，用于高密度列表页弱化背景干扰
 */
@Composable
fun ThemeBackdropLayer(
    tokens: DesktopTokens,
    placement: ThemeBackdropPlacement = ThemeBackdropPlacement.Full,
    modifier: Modifier = Modifier,
    alphaScale: Float = 1f
) {
    val atmosphere = tokens.atmosphere ?: return
    val clampedScale = alphaScale.coerceIn(0f, 1f)
    if (clampedScale <= 0f) return
    val drawAccents = placement == ThemeBackdropPlacement.Left || placement == ThemeBackdropPlacement.Full
    val drawArtwork = placement == ThemeBackdropPlacement.Right || placement == ThemeBackdropPlacement.Full
    val backdrop = if (drawArtwork) atmosphere.backdrop else null
    val artworkBitmap = rememberThemeAssetBitmap(backdrop?.source)

    Box(modifier = modifier.clipToBounds()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawBackdropAtmosphere(
                atmosphere = atmosphere,
                isDark = tokens.isDark,
                placement = placement,
                drawAccents = drawAccents,
                drawArtwork = drawArtwork,
                alphaScale = clampedScale
            )
        }
        if (backdrop != null && artworkBitmap != null) {
            Image(
                bitmap = artworkBitmap,
                contentDescription = null,
                contentScale = backdrop.scale.toContentScale(),
                alignment = backdrop.alignment.toComposeAlignment(),
                alpha = (backdrop.alpha * clampedScale).coerceIn(0f, 1f),
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * 按缓存键异步读取并缓存主题图片资源，命中缓存时直接返回以避免首帧闪烁
 *
 * @param source 图片资源来源，为空时直接返回 null
 * @return 已解码的位图，加载中或失败时返回 null
 */
@Composable
internal fun rememberThemeAssetBitmap(source: ThemeAssetSource?): ImageBitmap? {
    val cacheKey = source?.cacheKey
    val cachedBitmap = remember(cacheKey) {
        source?.let { ThemeAssetImageCache.get(it) }
    }
    val loadedEntry by produceState<Pair<String, ImageBitmap>?>(
        initialValue = null,
        key1 = cacheKey
    ) {
        val target = source ?: return@produceState
        ThemeAssetImageCache.get(target)?.let { hit ->
            value = target.cacheKey to hit
            return@produceState
        }
        val decoded = withContext(Dispatchers.IO) {
            ThemeAssetImageCache.loadOrGet(target)
        }
        if (decoded != null) {
            value = target.cacheKey to decoded
        }
    }
    return cachedBitmap ?: loadedEntry?.takeIf { it.first == cacheKey }?.second
}

private fun DrawScope.drawBackdropAtmosphere(
    atmosphere: ThemeAtmosphere,
    isDark: Boolean,
    placement: ThemeBackdropPlacement,
    drawAccents: Boolean,
    drawArtwork: Boolean,
    alphaScale: Float
) {
    atmosphere.ambientGlow?.let { glow ->
        drawAmbientGlows(glow = glow, placement = placement, alphaScale = alphaScale)
    }
    if (drawAccents) {
        when (atmosphere.decorPreset) {
            ThemeDecorPreset.Christmas -> drawVelvetHollyAccents(isDark, alphaScale)
            ThemeDecorPreset.NewYear -> drawNewYearGalaAccents(isDark, alphaScale)
            ThemeDecorPreset.None -> Unit
        }
    }
    if (drawArtwork) {
        when (atmosphere.decorPreset) {
            ThemeDecorPreset.Christmas -> drawVelvetHollyRightAccents(isDark, alphaScale)
            ThemeDecorPreset.NewYear -> drawNewYearRightAccents(isDark, alphaScale)
            ThemeDecorPreset.None -> Unit
        }
    }
}

private fun ThemeBackdropAlignment.toComposeAlignment(): Alignment = when (this) {
    ThemeBackdropAlignment.BottomEnd -> Alignment.BottomEnd
    ThemeBackdropAlignment.Center -> Alignment.Center
    ThemeBackdropAlignment.TopEnd -> Alignment.TopEnd
    ThemeBackdropAlignment.BottomStart -> Alignment.BottomStart
    ThemeBackdropAlignment.Fill -> Alignment.Center
}

private fun ThemeBackdropScale.toContentScale(): ContentScale = when (this) {
    ThemeBackdropScale.Crop -> ContentScale.Crop
    ThemeBackdropScale.Fit -> ContentScale.Fit
    ThemeBackdropScale.FillBounds -> ContentScale.FillBounds
}

private fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray? {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(STREAM_BUFFER_SIZE)
    var total = 0
    while (true) {
        val count = input.read(buffer)
        if (count < 0) break
        total += count
        if (total > maxBytes) return null
        output.write(buffer, 0, count)
    }
    return if (total > 0) output.toByteArray() else null
}

private fun DrawScope.drawAmbientGlows(
    glow: ThemeAmbientGlowSpec,
    placement: ThemeBackdropPlacement,
    alphaScale: Float
) {
    val minSide = min(size.width, size.height).coerceAtLeast(1f)
    val baseAlpha = glow.alpha.coerceIn(0f, 1f) * alphaScale
    if (baseAlpha <= 0f) return

    if (placement == ThemeBackdropPlacement.Right) {
        val rightAlpha = (baseAlpha * RIGHT_GLOW_ALPHA_RATIO).coerceIn(0f, 1f)
        drawRadialGlow(
            center = Offset(size.width * 0.85f, size.height * 0.78f),
            radius = minSide * GLOW_RADIUS_FACTOR_RIGHT,
            color = glow.primary.copy(alpha = rightAlpha)
        )
        return
    }

    val secondaryAlpha = (baseAlpha * SECONDARY_GLOW_ALPHA_RATIO).coerceIn(0f, 1f)
    drawRadialGlow(
        center = Offset(size.width * 0.08f, size.height * 0.08f),
        radius = minSide * GLOW_RADIUS_FACTOR_LARGE,
        color = glow.primary.copy(alpha = baseAlpha)
    )
    drawRadialGlow(
        center = Offset(size.width * 0.92f, size.height * 0.88f),
        radius = minSide * GLOW_RADIUS_FACTOR_MEDIUM,
        color = glow.secondary.copy(alpha = secondaryAlpha)
    )
}

private fun DrawScope.drawRadialGlow(center: Offset, radius: Float, color: Color) {
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(color, color.copy(alpha = color.alpha * 0.35f), Color.Transparent),
            center = center,
            radius = radius
        ),
        radius = radius,
        center = center
    )
}

private fun DrawScope.drawVelvetHollyAccents(isDark: Boolean, scaleFactor: Float) {
    val snowColor = Color(if (isDark) VELVET_SNOW_DARK_HEX else VELVET_SNOW_LIGHT_HEX)
    val starColor = Color(if (isDark) VELVET_GOLD_DARK_HEX else VELVET_GOLD_LIGHT_HEX)
    val leafColor = Color(if (isDark) VELVET_LEAF_DARK_HEX else VELVET_LEAF_LIGHT_HEX)
    val berryColor = Color(if (isDark) VELVET_DOT_DARK_HEX else VELVET_DOT_LIGHT_HEX)
    val alphaScale = (if (isDark) 1f else 0.78f) * scaleFactor

    velvetSnowflakes.forEach { flake ->
        drawSnowflake(
            center = Offset(size.width * flake.xFraction, size.height * flake.yFraction),
            radius = flake.radiusPx * density.coerceAtLeast(1f) * 0.85f,
            color = snowColor.copy(alpha = flake.alpha * alphaScale)
        )
    }

    velvetStars.forEach { star ->
        drawFourPointStar(
            center = Offset(size.width * star.xFraction, size.height * star.yFraction),
            outerRadius = star.radiusPx * density.coerceAtLeast(1f) * 0.85f,
            color = starColor.copy(alpha = star.alpha * alphaScale)
        )
    }

    drawHollyCluster(
        center = Offset(size.width * 0.91f, size.height * 0.11f),
        scale = density.coerceAtLeast(1f) * 0.9f,
        leafColor = leafColor.copy(alpha = (if (isDark) 0.34f else 0.24f) * scaleFactor),
        berryColor = berryColor.copy(alpha = (if (isDark) 0.48f else 0.36f) * scaleFactor)
    )
    drawFairyLightGarland(isDark = isDark, scaleFactor = scaleFactor)
    drawMinimalPineTree(
        baseCenter = Offset(size.width * 0.068f, size.height * 0.955f),
        scale = density.coerceAtLeast(1f) * 0.9f,
        pineColor = leafColor.copy(alpha = (if (isDark) 0.28f else 0.22f) * scaleFactor),
        starColor = starColor.copy(alpha = (if (isDark) 0.56f else 0.44f) * scaleFactor)
    )
    velvetBokehDots.forEach { dot ->
        drawCircle(
            color = snowColor.copy(alpha = dot.alpha * alphaScale),
            radius = dot.radiusPx * density.coerceAtLeast(1f) * 0.85f,
            center = Offset(size.width * dot.xFraction, size.height * dot.yFraction)
        )
    }
}

private fun DrawScope.drawVelvetHollyRightAccents(isDark: Boolean, scaleFactor: Float) {
    val goldColor = Color(if (isDark) VELVET_GOLD_DARK_HEX else VELVET_GOLD_LIGHT_HEX)
    val berryColor = Color(if (isDark) VELVET_DOT_DARK_HEX else VELVET_DOT_LIGHT_HEX)
    val pineColor = Color(if (isDark) VELVET_LEAF_DARK_HEX else VELVET_LEAF_LIGHT_HEX)
    val snowColor = Color(if (isDark) VELVET_SNOW_DARK_HEX else VELVET_SNOW_LIGHT_HEX)
    val scale = density.coerceAtLeast(1f) * 0.85f
    val lineColor = goldColor.copy(alpha = (if (isDark) 0.44f else 0.38f) * scaleFactor)

    // 3 根挂饰避开居中的方向盘与右上角“键盘方向键”标签区域
    val x1 = size.width * 0.72f
    val y1 = size.height * 0.165f
    drawLine(lineColor, Offset(x1, 0f), Offset(x1, y1), strokeWidth = PENDANT_STRING_WIDTH * scale)
    drawBaubleOrnament(
        center = Offset(x1, y1 + 6f * scale),
        radius = 6f * scale,
        bodyColor = berryColor.copy(alpha = (if (isDark) 0.72f else 0.62f) * scaleFactor),
        capColor = goldColor.copy(alpha = 0.75f * scaleFactor),
        shineColor = snowColor.copy(alpha = 0.34f * scaleFactor)
    )

    val x2 = size.width * 0.77f
    val y2 = size.height * 0.10f
    drawLine(lineColor, Offset(x2, 0f), Offset(x2, y2), strokeWidth = PENDANT_STRING_WIDTH * scale)
    drawFourPointStar(Offset(x2, y2 + 5f * scale), 6.2f * scale, goldColor.copy(alpha = 0.80f * scaleFactor))

    val x3 = size.width * 0.96f
    val y3 = size.height * 0.145f
    drawLine(lineColor, Offset(x3, 0f), Offset(x3, y3), strokeWidth = PENDANT_STRING_WIDTH * scale)
    drawBaubleOrnament(
        center = Offset(x3, y3 + 5.5f * scale),
        radius = 5.5f * scale,
        bodyColor = pineColor.copy(alpha = (if (isDark) 0.72f else 0.60f) * scaleFactor),
        capColor = goldColor.copy(alpha = 0.75f * scaleFactor),
        shineColor = snowColor.copy(alpha = 0.30f * scaleFactor)
    )

    drawSnowflake(Offset(size.width * 0.10f, size.height * 0.90f), 11f * scale, snowColor.copy(alpha = 0.22f * scaleFactor))
    drawFourPointStar(Offset(size.width * 0.08f, size.height * 0.26f), 4.5f * scale, goldColor.copy(alpha = 0.36f * scaleFactor))
}

private fun DrawScope.drawNewYearGalaAccents(isDark: Boolean, scaleFactor: Float) {
    val starColor = Color(if (isDark) GALA_STAR_DARK_HEX else GALA_STAR_LIGHT_HEX)
    val arcColor = Color(if (isDark) GALA_GOLD_DARK_HEX else GALA_ACCENT_LIGHT_HEX)
    val ribbonAlt = Color(if (isDark) GALA_RIBBON_ALT_DARK_HEX else GALA_RIBBON_ALT_LIGHT_HEX)
    val altFlake = Color(if (isDark) GALA_CONFETTI_ALT_DARK_HEX else GALA_CONFETTI_ALT_LIGHT_HEX)
    val dustColor = Color(if (isDark) GALA_DUST_DARK_HEX else GALA_ACCENT_LIGHT_HEX)
    val alphaScale = (if (isDark) 1f else 0.72f) * scaleFactor
    val scale = density.coerceAtLeast(1f) * 0.85f

    drawDoubleRibbon(
        start = Offset(-size.width * 0.02f, size.height * 0.16f),
        c1 = Offset(size.width * 0.20f, size.height * 0.02f),
        c2 = Offset(size.width * 0.56f, size.height * 0.03f),
        end = Offset(size.width * 1.02f, size.height * 0.15f),
        primaryColor = arcColor.copy(alpha = 0.26f * alphaScale),
        dashedColor = ribbonAlt.copy(alpha = 0.19f * alphaScale)
    )
    drawShootingStarArc(
        start = Offset(-size.width * 0.01f, size.height * 0.92f),
        control = Offset(size.width * 0.24f, size.height * 0.84f),
        end = Offset(size.width * 0.52f, size.height * 0.98f),
        color = arcColor.copy(alpha = 0.20f * alphaScale)
    )
    drawShootingStarArc(
        start = Offset(size.width * 0.62f, size.height * 0.98f),
        control = Offset(size.width * 0.80f, size.height * 0.90f),
        end = Offset(size.width * 1.01f, size.height * 0.96f),
        color = ribbonAlt.copy(alpha = 0.18f * alphaScale)
    )

    galaStarbursts.forEach { star ->
        drawFourPointStar(
            center = Offset(size.width * star.xFraction, size.height * star.yFraction),
            outerRadius = star.radiusPx * scale,
            color = starColor.copy(alpha = star.alpha * alphaScale)
        )
    }
    galaLeftGoldFlakes.forEach { flake ->
        drawDiamondFlake(
            center = Offset(size.width * flake.xFraction, size.height * flake.yFraction),
            halfLength = flake.sizePx * scale,
            angleDeg = flake.angleDeg,
            color = arcColor.copy(alpha = flake.alpha * alphaScale)
        )
    }
    galaLeftAltFlakes.forEach { flake ->
        drawDiamondFlake(
            center = Offset(size.width * flake.xFraction, size.height * flake.yFraction),
            halfLength = flake.sizePx * scale,
            angleDeg = flake.angleDeg,
            color = altFlake.copy(alpha = flake.alpha * alphaScale)
        )
    }

    galaStardust.forEach { dot ->
        drawCircle(
            color = dustColor.copy(alpha = dot.alpha * alphaScale),
            radius = dot.radiusPx * scale,
            center = Offset(size.width * dot.xFraction, size.height * dot.yFraction)
        )
    }

    val horizonY = size.height - HORIZON_STROKE_WIDTH
    drawLine(
        brush = Brush.horizontalGradient(
            colors = listOf(
                Color.Transparent,
                arcColor.copy(alpha = 0.28f * alphaScale),
                arcColor.copy(alpha = 0.10f * alphaScale),
                Color.Transparent
            )
        ),
        start = Offset(0f, horizonY),
        end = Offset(size.width, horizonY),
        strokeWidth = HORIZON_STROKE_WIDTH
    )
}

private fun DrawScope.drawNewYearRightAccents(isDark: Boolean, scaleFactor: Float) {
    val goldColor = Color(if (isDark) GALA_GOLD_DARK_HEX else GALA_ACCENT_LIGHT_HEX)
    val brightColor = Color(if (isDark) GALA_BRIGHT_DARK_HEX else GALA_BRIGHT_LIGHT_HEX)
    val scale = density.coerceAtLeast(1f) * 0.85f
    val alphaScale = (if (isDark) 1f else 0.78f) * scaleFactor
    val lineColor = goldColor.copy(alpha = 0.46f * alphaScale)

    // 3 根星光流苏避开居中方向盘与右上角“键盘方向键”标签区域
    val x1 = size.width * 0.72f
    val y1 = size.height * 0.165f
    drawLine(lineColor, Offset(x1, 0f), Offset(x1, y1), strokeWidth = PENDANT_STRING_WIDTH * scale)
    drawDiamondFlake(Offset(x1, y1 * 0.74f), 4.0f * scale, 0f, brightColor.copy(alpha = 0.82f * alphaScale))
    drawCircle(brightColor.copy(alpha = 0.76f * alphaScale), radius = 1.4f * scale, center = Offset(x1, y1 - 8f * scale))
    drawFourPointStar(Offset(x1, y1 + 5.5f * scale), 6.5f * scale, brightColor.copy(alpha = 0.86f * alphaScale))

    val x2 = size.width * 0.77f
    val y2 = size.height * 0.10f
    drawLine(lineColor, Offset(x2, 0f), Offset(x2, y2), strokeWidth = PENDANT_STRING_WIDTH * scale)
    drawCircle(brightColor.copy(alpha = 0.76f * alphaScale), radius = 1.4f * scale, center = Offset(x2, y2 - 8f * scale))
    drawFourPointStar(Offset(x2, y2 + 4.8f * scale), 5.2f * scale, brightColor.copy(alpha = 0.82f * alphaScale))

    val x3 = size.width * 0.96f
    val y3 = size.height * 0.142f
    drawLine(lineColor, Offset(x3, 0f), Offset(x3, y3), strokeWidth = PENDANT_STRING_WIDTH * scale)
    drawCircle(brightColor.copy(alpha = 0.76f * alphaScale), radius = 1.3f * scale, center = Offset(x3, y3 - 10f * scale))
    drawDiamondFlake(Offset(x3, y3 + 6f * scale), 5.5f * scale, 0f, brightColor.copy(alpha = 0.84f * alphaScale))

    drawShootingStarArc(
        start = Offset(size.width * 0.72f, size.height * 0.98f),
        control = Offset(size.width * 0.88f, size.height * 0.86f),
        end = Offset(size.width * 1.01f, size.height * 0.76f),
        color = goldColor.copy(alpha = 0.22f * alphaScale)
    )
    drawShootingStarArc(
        start = Offset(-size.width * 0.02f, size.height * 0.88f),
        control = Offset(size.width * 0.22f, size.height * 0.95f),
        end = Offset(size.width * 0.50f, size.height * 0.99f),
        color = goldColor.copy(alpha = 0.20f * alphaScale)
    )
    galaRightFlakes.forEach { flake ->
        drawDiamondFlake(
            center = Offset(size.width * flake.xFraction, size.height * flake.yFraction),
            halfLength = flake.sizePx * scale,
            angleDeg = flake.angleDeg,
            color = goldColor.copy(alpha = flake.alpha * alphaScale)
        )
    }
}

private fun DrawScope.drawSnowflake(center: Offset, radius: Float, color: Color) {
    val stepDeg = FULL_CIRCLE_DEG / SNOWFLAKE_ARMS
    val branchOffset = radius * SNOWFLAKE_BRANCH_RATIO
    val branchLength = radius * SNOWFLAKE_BRANCH_LEN_RATIO
    for (i in 0 until SNOWFLAKE_ARMS) {
        val angleRad = (i * stepDeg) * DEG_TO_RAD
        val tip = Offset(
            x = center.x + cos(angleRad) * radius,
            y = center.y + sin(angleRad) * radius
        )
        drawLine(color = color, start = center, end = tip, strokeWidth = ACCENT_STROKE_WIDTH, cap = StrokeCap.Round)

        val origin = Offset(
            x = center.x + cos(angleRad) * branchOffset,
            y = center.y + sin(angleRad) * branchOffset
        )
        for (sign in intArrayOf(-1, 1)) {
            val branchRad = angleRad + sign * SNOWFLAKE_BRANCH_ANGLE_DEG * DEG_TO_RAD
            val branchTip = Offset(
                x = origin.x + cos(branchRad) * branchLength,
                y = origin.y + sin(branchRad) * branchLength
            )
            drawLine(color = color, start = origin, end = branchTip, strokeWidth = ACCENT_STROKE_WIDTH, cap = StrokeCap.Round)
        }
    }
}

private fun DrawScope.drawFourPointStar(center: Offset, outerRadius: Float, color: Color) {
    val innerRadius = outerRadius * FOUR_POINT_INNER_RATIO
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

private fun DrawScope.drawHollyCluster(center: Offset, scale: Float, leafColor: Color, berryColor: Color) {
    val leftLeaf = Path().apply {
        moveTo(center.x, center.y)
        quadraticTo(center.x - 10f * scale, center.y - 10f * scale, center.x - 19f * scale, center.y - 2f * scale)
        quadraticTo(center.x - 10f * scale, center.y + 4f * scale, center.x, center.y)
        close()
    }
    val rightLeaf = Path().apply {
        moveTo(center.x, center.y)
        quadraticTo(center.x + 8f * scale, center.y - 11f * scale, center.x + 17f * scale, center.y - 4f * scale)
        quadraticTo(center.x + 11f * scale, center.y + 5f * scale, center.x, center.y)
        close()
    }
    val bottomLeaf = Path().apply {
        moveTo(center.x, center.y)
        quadraticTo(center.x - 5f * scale, center.y + 11f * scale, center.x + 3f * scale, center.y + 17f * scale)
        quadraticTo(center.x + 8f * scale, center.y + 9f * scale, center.x, center.y)
        close()
    }
    drawPath(leftLeaf, leafColor)
    drawPath(rightLeaf, leafColor)
    drawPath(bottomLeaf, leafColor)

    val berryRadius = 2.6f * scale
    drawCircle(berryColor, radius = berryRadius, center = Offset(center.x - 2.6f * scale, center.y - 1.4f * scale))
    drawCircle(berryColor, radius = berryRadius, center = Offset(center.x + 2.8f * scale, center.y - 1.0f * scale))
    drawCircle(berryColor, radius = berryRadius, center = Offset(center.x + 0.2f * scale, center.y + 2.8f * scale))
}

private fun DrawScope.drawShootingStarArc(start: Offset, control: Offset, end: Offset, color: Color) {
    val path = Path().apply {
        moveTo(start.x, start.y)
        quadraticTo(control.x, control.y, end.x, end.y)
    }
    drawPath(
        path = path,
        brush = Brush.linearGradient(
            colors = listOf(Color.Transparent, color, color.copy(alpha = color.alpha * 0.25f)),
            start = start,
            end = end
        ),
        style = Stroke(width = ARC_STROKE_WIDTH, cap = StrokeCap.Round)
    )
}

private fun DrawScope.drawDoubleRibbon(
    start: Offset,
    c1: Offset,
    c2: Offset,
    end: Offset,
    primaryColor: Color,
    dashedColor: Color
) {
    val mainPath = Path().apply {
        moveTo(start.x, start.y)
        cubicTo(c1.x, c1.y, c2.x, c2.y, end.x, end.y)
    }
    drawPath(path = mainPath, color = primaryColor, style = Stroke(width = ARC_STROKE_WIDTH, cap = StrokeCap.Round))

    val shift = 9f * density.coerceAtLeast(1f)
    val subPath = Path().apply {
        moveTo(start.x, start.y + shift)
        cubicTo(c1.x, c1.y + shift, c2.x, c2.y + shift, end.x, end.y + shift)
    }
    val dash = PathEffect.dashPathEffect(floatArrayOf(RIBBON_DASH_ON * density, RIBBON_DASH_OFF * density))
    drawPath(
        path = subPath,
        color = dashedColor,
        style = Stroke(width = HORIZON_STROKE_WIDTH * 0.85f, cap = StrokeCap.Round, pathEffect = dash)
    )
}

private fun DrawScope.drawDiamondFlake(center: Offset, halfLength: Float, angleDeg: Float, color: Color) {
    val halfWidth = halfLength * DIAMOND_ASPECT_RATIO
    rotate(degrees = angleDeg, pivot = center) {
        val diamond = Path().apply {
            moveTo(center.x, center.y - halfLength)
            lineTo(center.x + halfWidth, center.y)
            lineTo(center.x, center.y + halfLength)
            lineTo(center.x - halfWidth, center.y)
            close()
        }
        drawPath(path = diamond, color = color)
    }
}

private fun DrawScope.drawFairyLightGarland(isDark: Boolean, scaleFactor: Float) {
    val wireColor = Color(if (isDark) VELVET_GOLD_DARK_HEX else VELVET_GOLD_LIGHT_HEX)
        .copy(alpha = (if (isDark) 0.24f else 0.19f) * scaleFactor)
    val bulbColors = listOf(
        Color(if (isDark) VELVET_GOLD_DARK_HEX else VELVET_GOLD_LIGHT_HEX),
        Color(if (isDark) VELVET_LEAF_DARK_HEX else VELVET_LEAF_LIGHT_HEX),
        Color(if (isDark) VELVET_DOT_DARK_HEX else VELVET_DOT_LIGHT_HEX)
    )
    val start = Offset(size.width * 0.02f, 0f)
    val control = Offset(size.width * 0.44f, size.height * 0.115f)
    val end = Offset(size.width * 0.90f, 0f)
    val wirePath = Path().apply {
        moveTo(start.x, start.y)
        quadraticTo(control.x, control.y, end.x, end.y)
    }
    drawPath(wirePath, color = wireColor, style = Stroke(width = PENDANT_STRING_WIDTH, cap = StrokeCap.Round))

    val bulbRadius = 2.0f * density.coerceAtLeast(1f) * 0.85f
    val bulbAlpha = (if (isDark) 0.56f else 0.42f) * scaleFactor
    val fractions = floatArrayOf(0.16f, 0.30f, 0.44f, 0.58f, 0.72f, 0.84f)
    fractions.forEachIndexed { index, t ->
        val inv = 1f - t
        val bx = inv * inv * start.x + 2f * inv * t * control.x + t * t * end.x
        val by = inv * inv * start.y + 2f * inv * t * control.y + t * t * end.y
        val center = Offset(bx, by + bulbRadius)
        val tint = bulbColors[index % bulbColors.size]
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(tint.copy(alpha = bulbAlpha * 0.65f), Color.Transparent),
                center = center,
                radius = bulbRadius * GARLAND_BULB_GLOW_FACTOR
            ),
            radius = bulbRadius * GARLAND_BULB_GLOW_FACTOR,
            center = center
        )
        drawCircle(color = tint.copy(alpha = bulbAlpha), radius = bulbRadius, center = center)
    }
}

private fun DrawScope.drawMinimalPineTree(
    baseCenter: Offset,
    scale: Float,
    pineColor: Color,
    starColor: Color
) {
    val treePath = Path().apply {
        moveTo(baseCenter.x, baseCenter.y - 42f * scale)
        lineTo(baseCenter.x + 12f * scale, baseCenter.y - 24f * scale)
        lineTo(baseCenter.x + 6f * scale, baseCenter.y - 24f * scale)
        lineTo(baseCenter.x + 18f * scale, baseCenter.y - 8f * scale)
        lineTo(baseCenter.x - 18f * scale, baseCenter.y - 8f * scale)
        lineTo(baseCenter.x - 6f * scale, baseCenter.y - 24f * scale)
        lineTo(baseCenter.x - 12f * scale, baseCenter.y - 24f * scale)
        close()
    }
    drawPath(path = treePath, color = pineColor, style = Stroke(width = ACCENT_STROKE_WIDTH, cap = StrokeCap.Round))
    drawLine(
        color = pineColor,
        start = Offset(baseCenter.x, baseCenter.y - 8f * scale),
        end = Offset(baseCenter.x, baseCenter.y),
        strokeWidth = ACCENT_STROKE_WIDTH * 1.4f,
        cap = StrokeCap.Round
    )
    drawFourPointStar(Offset(baseCenter.x, baseCenter.y - 45f * scale), 4.6f * scale, starColor)
}

private fun DrawScope.drawBaubleOrnament(
    center: Offset,
    radius: Float,
    bodyColor: Color,
    capColor: Color,
    shineColor: Color
) {
    drawLine(
        color = capColor,
        start = Offset(center.x - radius * 0.36f, center.y - radius),
        end = Offset(center.x + radius * 0.36f, center.y - radius),
        strokeWidth = radius * 0.42f,
        cap = StrokeCap.Round
    )
    drawCircle(color = bodyColor, radius = radius, center = center)
    drawCircle(
        color = shineColor,
        radius = radius * 0.28f,
        center = Offset(center.x - radius * 0.32f, center.y - radius * 0.28f)
    )
}
