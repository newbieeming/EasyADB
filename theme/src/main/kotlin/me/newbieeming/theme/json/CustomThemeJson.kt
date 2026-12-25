package me.newbieeming.theme.json

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.google.gson.GsonBuilder
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonSyntaxException
import kotlinx.coroutines.CancellationException
import me.newbieeming.theme.DesktopTokens
import me.newbieeming.theme.FileIconPalette
import me.newbieeming.theme.ThemeAmbientGlowSpec
import me.newbieeming.theme.ThemeAssetSource
import me.newbieeming.theme.ThemeAtmosphere
import me.newbieeming.theme.ThemeBackdropAlignment
import me.newbieeming.theme.ThemeBackdropScale
import me.newbieeming.theme.ThemeBackdropSpec
import me.newbieeming.theme.ThemeDecorPreset
import me.newbieeming.theme.ThemeDefinition
import me.newbieeming.theme.ThemeDividerOrnament
import me.newbieeming.theme.ThemeDividerSpec
import me.newbieeming.theme.ThemeOkHaloSpec
import me.newbieeming.theme.ThemePreset
import me.newbieeming.theme.ThemeProgressSparkSpec
import me.newbieeming.theme.ThemeTabBadgePreset
import me.newbieeming.theme.ThemeTabBadgeSpec
import me.newbieeming.theme.builtInTokensFor
import java.math.BigDecimal
import java.security.MessageDigest
import java.util.Locale

data class CustomThemeDocument(
    val schemaVersion: Int? = CustomThemeJsonCodec.LEGACY_SCHEMA_VERSION,
    val id: String? = null,
    val name: String? = null,
    val description: String? = null,
    val controlRadius: Float? = null,
    val surfaceRadius: Float? = null,
    val light: ThemeModeDocument? = null,
    val dark: ThemeModeDocument? = null
)

data class ThemeModeDocument(
    val canvas: String? = null,
    val chrome: String? = null,
    val panel: String? = null,
    val card: String? = null,
    val controlFill: String? = null,
    val rule: String? = null,
    val ink: String? = null,
    val muted: String? = null,
    val accent: String? = null,
    val onAccent: String? = null,
    val accentSoft: String? = null,
    val statusOnline: String? = null,
    val statusOnlineSoft: String? = null,
    val statusWarn: String? = null,
    val statusWarnSoft: String? = null,
    val statusDanger: String? = null,
    val statusDangerSoft: String? = null,
    val fileIcons: FileIconPaletteDocument? = null,
    val controlRadius: Float? = null,
    val surfaceRadius: Float? = null,
    val atmosphere: ThemeAtmosphereDocument? = null
)

data class FileIconPaletteDocument(
    val folder: String? = null,
    val apk: String? = null,
    val image: String? = null,
    val media: String? = null,
    val archive: String? = null,
    val code: String? = null,
    val document: String? = null,
    val log: String? = null,
    val favorite: String? = null
)

data class ThemeAtmosphereDocument(
    val backdrop: ThemeBackdropDocument? = null,
    val ambientGlow: ThemeAmbientGlowDocument? = null,
    val decorPreset: String? = null,
    val tabBadge: ThemeTabBadgeDocument? = null,
    val divider: ThemeDividerDocument? = null,
    val okHalo: ThemeOkHaloDocument? = null,
    val progressSpark: ThemeProgressSparkDocument? = null
) {
    fun isEmpty(): Boolean = backdrop == null &&
        ambientGlow == null &&
        decorPreset == null &&
        tabBadge == null &&
        divider == null &&
        okHalo == null &&
        progressSpark == null
}

data class ThemeBackdropDocument(
    val image: String? = null,
    val alpha: Float? = null,
    val alignment: String? = null,
    val scale: String? = null
)

data class ThemeAmbientGlowDocument(
    val primary: String? = null,
    val secondary: String? = null,
    val alpha: Float? = null
)

data class ThemeTabBadgeDocument(
    val preset: String? = null,
    val image: String? = null
)

data class ThemeDividerDocument(
    val shimmerColor: String? = null,
    val secondaryColor: String? = null,
    val ornament: String? = null,
    val ornamentColor: String? = null
)

data class ThemeOkHaloDocument(
    val enabled: Boolean? = null,
    val ringColor: String? = null
)

data class ThemeProgressSparkDocument(
    val enabled: Boolean? = null,
    val highlightColor: String? = null
)

sealed interface ThemeJsonError {
    data object EmptyInput : ThemeJsonError
    data class InvalidSyntax(val detail: String) : ThemeJsonError
    data class InvalidFieldType(val field: String, val expected: String) : ThemeJsonError
    data class InvalidRadius(val field: String, val value: String) : ThemeJsonError
    data class UnsupportedSchemaVersion(val version: Int) : ThemeJsonError
    data object MissingName : ThemeJsonError
    data object MissingModes : ThemeJsonError
    data class MissingColor(val field: String) : ThemeJsonError
    data class InvalidColor(val field: String, val value: String) : ThemeJsonError
    data class InvalidAtmosphere(val field: String, val detail: String) : ThemeJsonError
    data class AssetRequiresZip(val field: String, val path: String) : ThemeJsonError
    data class InvalidZipStructure(val detail: String) : ThemeJsonError
    data object MissingThemeJson : ThemeJsonError
    data class MissingAsset(val path: String) : ThemeJsonError
    data class InvalidAsset(val path: String, val detail: String) : ThemeJsonError
    data class PackageTooLarge(val detail: String) : ThemeJsonError
}

sealed interface ThemeParseResult {
    data class Success(val theme: ThemeDefinition) : ThemeParseResult
    data class Failure(val error: ThemeJsonError) : ThemeParseResult
}

internal class ThemeJsonParseAbort(val error: ThemeJsonError) : RuntimeException()

object CustomThemeJsonCodec {
    const val LEGACY_SCHEMA_VERSION = 1
    const val CURRENT_SCHEMA_VERSION = 2
    const val CUSTOM_ID_PREFIX = "custom:"
    const val FILE_PREFIX = "theme-"

    private const val MAX_BARE_ID_LENGTH = 48
    private const val DEFAULT_CONTROL_RADIUS = 6f
    private const val DEFAULT_SURFACE_RADIUS = 10f
    private const val MAX_CONTROL_RADIUS = 24f
    private const val MAX_SURFACE_RADIUS = 28f
    private const val MIN_ALPHA = 0.0
    private const val MAX_ALPHA = 1.0
    private const val DARK_ACCENT_SOFT_MIX = 0.22f
    private const val LIGHT_ACCENT_SOFT_MIX = 0.14f
    private const val DARK_ONLINE_SOFT_MIX = 0.20f
    private const val LIGHT_ONLINE_SOFT_MIX = 0.13f
    private const val DARK_WARN_SOFT_MIX = 0.20f
    private const val LIGHT_WARN_SOFT_MIX = 0.14f
    private const val DARK_DANGER_SOFT_MIX = 0.20f
    private const val LIGHT_DANGER_SOFT_MIX = 0.13f
    private const val HEX_CHANNEL_MULTIPLIER = 17L
    private const val ALPHA_FULL_BYTE = 0xFF
    private const val RGB_MASK = 0xFFFFFF
    private const val SHORT_HASH_BYTES = 4
    private const val RADIX_HEX = 16

    private val CANONICAL_BARE_ID_REGEX = Regex("^[a-z0-9](?:[a-z0-9_-]{0,46}[a-z0-9])?$")
    private val ASSET_RELATIVE_PATH_REGEX = Regex("^assets/[A-Za-z0-9][A-Za-z0-9._-]*\\.(png|jpg|jpeg|webp)$")
    private val NON_ID_CHARS_REGEX = Regex("[^a-z0-9_-]+")

    private const val FIELD_LIGHT = "light"
    private const val FIELD_DARK = "dark"
    private const val FIELD_ATMOSPHERE = "atmosphere"
    private const val ALIGN_BOTTOM_END = "bottomEnd"
    private const val ALIGN_CENTER = "center"
    private const val ALIGN_TOP_END = "topEnd"
    private const val ALIGN_BOTTOM_START = "bottomStart"
    private const val ALIGN_FILL = "fill"
    private const val SCALE_CROP = "crop"
    private const val SCALE_FIT = "fit"
    private const val SCALE_FILL_BOUNDS = "fillBounds"
    private const val DECOR_NONE = "none"
    private const val DECOR_CHRISTMAS = "christmas"
    private const val DECOR_NEW_YEAR = "newYear"
    private const val BADGE_NONE = "none"
    private const val BADGE_SANTA_HAT = "santaHat"
    private const val BADGE_STARBURST = "starburst"
    private const val ORNAMENT_NONE = "none"
    private const val ORNAMENT_DIAMOND = "diamond"
    private const val ORNAMENT_HOLLY = "holly"

    private val gson = GsonBuilder()
        .setPrettyPrinting()
        .disableHtmlEscaping()
        .create()

    private val defaultDarkTokens by lazy { builtInTokensFor(ThemePreset.PrecisionRuled, dark = true) }
    private val defaultLightTokens by lazy { builtInTokensFor(ThemePreset.PrecisionRuled, dark = false) }

    /**
     * 解析主题 JSON 文本，支持 schemaVersion 1 与 2 以及可选的 atmosphere 氛围配置
     *
     * @param json 待解析的主题 JSON 字符串
     * @param assetResolver 解析图片素材相对路径的回调，为 null 时遇到图片字段将返回 AssetRequiresZip
     * @return 解析成功时返回 ThemeDefinition，失败时返回具体 ThemeJsonError
     */
    fun parse(
        json: String,
        assetResolver: ((field: String, relativePath: String) -> ThemeAssetSource)? = null
    ): ThemeParseResult {
        val trimmed = json.trim()
        if (trimmed.isEmpty()) return ThemeParseResult.Failure(ThemeJsonError.EmptyInput)

        val rootElement = try {
            JsonParser.parseString(trimmed)
        } catch (e: JsonSyntaxException) {
            return ThemeParseResult.Failure(ThemeJsonError.InvalidSyntax(e.message.orEmpty()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return ThemeParseResult.Failure(ThemeJsonError.InvalidSyntax(e.message.orEmpty()))
        }

        if (!rootElement.isJsonObject) {
            return ThemeParseResult.Failure(ThemeJsonError.InvalidFieldType("root", "object"))
        }

        return try {
            ThemeParseResult.Success(parseRootObject(rootElement.asJsonObject, assetResolver))
        } catch (e: ThemeJsonParseAbort) {
            ThemeParseResult.Failure(e.error)
        }
    }

    /**
     * 将主题定义序列化为格式化 JSON 字符串
     *
     * @param theme 待导出的主题定义
     * @param resolvedName 写入 JSON 的展示名称
     * @param resolvedDescription 写入 JSON 的描述文案
     * @param exportId 可选的导出 ID，未指定时去除 custom: 前缀
     * @param stripImageAssets 为 true 时移除图片素材字段，仅保留配色与内置装饰样式
     * @return 序列化后的 JSON 字符串，存在非空 atmosphere 时输出 schemaVersion 2
     */
    fun encode(
        theme: ThemeDefinition,
        resolvedName: String = theme.name,
        resolvedDescription: String = theme.description,
        exportId: String? = null,
        stripImageAssets: Boolean = false
    ): String {
        val rawId = exportId ?: theme.id.removePrefix(CUSTOM_ID_PREFIX)
        val lightDoc = theme.light.toDocument(stripImageAssets)
        val darkDoc = theme.dark.toDocument(stripImageAssets)
        val version = if (lightDoc.atmosphere != null || darkDoc.atmosphere != null) {
            CURRENT_SCHEMA_VERSION
        } else {
            LEGACY_SCHEMA_VERSION
        }
        val doc = CustomThemeDocument(
            schemaVersion = version,
            id = rawId,
            name = resolvedName,
            description = resolvedDescription,
            controlRadius = theme.dark.controlRadius.value,
            surfaceRadius = theme.dark.surfaceRadius.value,
            light = lightDoc,
            dark = darkDoc
        )
        return gson.toJson(doc)
    }

    /**
     * 生成规范且幂等的自定义主题 ID（格式 custom:<slug>）
     *
     * @param rawId 原始 ID，可为空
     * @param fallbackName 当 rawId 为空时用于派生的主题名称
     * @return 规范化后的自定义主题 ID
     */
    fun normalizeCustomId(rawId: String?, fallbackName: String): String {
        val explicit = rawId?.trim().orEmpty().removePrefix(CUSTOM_ID_PREFIX).trim()
        val source = explicit.ifEmpty { fallbackName.trim() }
        if (CANONICAL_BARE_ID_REGEX.matches(source)) {
            return "$CUSTOM_ID_PREFIX$source"
        }
        val hash = shortHash(source)
        val maxPrefixLen = MAX_BARE_ID_LENGTH - 1 - hash.length
        val prefix = source
            .lowercase(Locale.ROOT)
            .replace(NON_ID_CHARS_REGEX, "-")
            .trim('-', '_')
            .take(maxPrefixLen)
            .trimEnd('-', '_')
        val bare = if (prefix.isNotEmpty()) "$prefix-$hash" else "theme-$hash"
        return "$CUSTOM_ID_PREFIX$bare"
    }

    /**
     * 生成跨平台安全的存储文件键名（格式 theme-<slug>），避免命中 Windows 保留设备名
     *
     * @param themeId 主题 ID
     * @return 安全的文件或目录键名前缀
     */
    fun safeFileKey(themeId: String): String {
        val bare = themeId.removePrefix(CUSTOM_ID_PREFIX)
        val normalizedBare = if (CANONICAL_BARE_ID_REGEX.matches(bare)) {
            bare
        } else {
            normalizeCustomId(bare, bare).removePrefix(CUSTOM_ID_PREFIX)
        }
        return "$FILE_PREFIX$normalizedBare"
    }

    internal fun isSafeAssetRelativePath(path: String): Boolean =
        !path.contains("..") && ASSET_RELATIVE_PATH_REGEX.matches(path)

    internal fun parseHexColor(raw: String): Color? {
        val cleaned = raw.trim().removePrefix("#")
        if (cleaned.length != 3 && cleaned.length != 6 && cleaned.length != 8) return null
        if (!cleaned.all(::isAsciiHexDigit)) return null
        val argb = when (cleaned.length) {
            3 -> {
                val r = cleaned[0].digitToInt(RADIX_HEX)
                val g = cleaned[1].digitToInt(RADIX_HEX)
                val b = cleaned[2].digitToInt(RADIX_HEX)
                (0xFFL shl 24) or
                    ((r * HEX_CHANNEL_MULTIPLIER) shl 16) or
                    ((g * HEX_CHANNEL_MULTIPLIER) shl 8) or
                    (b * HEX_CHANNEL_MULTIPLIER)
            }
            6 -> 0xFF000000L or cleaned.toLong(RADIX_HEX)
            8 -> cleaned.toLong(RADIX_HEX)
            else -> return null
        }
        return Color(argb.toInt())
    }

    internal fun Color.toHexString(): String {
        val argb = toArgb()
        val alpha = (argb ushr 24) and ALPHA_FULL_BYTE
        val rgb = argb and RGB_MASK
        return if (alpha == ALPHA_FULL_BYTE) {
            String.format(Locale.ROOT, "#%06X", rgb)
        } else {
            String.format(Locale.ROOT, "#%08X", argb)
        }
    }

    private fun parseRootObject(
        root: JsonObject,
        assetResolver: ((field: String, relativePath: String) -> ThemeAssetSource)?
    ): ThemeDefinition {
        val version = readOptionalInt(root, "schemaVersion", "schemaVersion") ?: LEGACY_SCHEMA_VERSION
        if (version != LEGACY_SCHEMA_VERSION && version != CURRENT_SCHEMA_VERSION) {
            throw ThemeJsonParseAbort(ThemeJsonError.UnsupportedSchemaVersion(version))
        }

        val name = readOptionalString(root, "name", "name")?.trim().orEmpty()
        if (name.isEmpty()) throw ThemeJsonParseAbort(ThemeJsonError.MissingName)

        val rawId = readOptionalString(root, "id", "id")
        val description = readOptionalString(root, "description", "description")?.trim().orEmpty()
        val topControlRadius = (readOptionalRadius(root, "controlRadius", "controlRadius") ?: DEFAULT_CONTROL_RADIUS)
            .coerceIn(0f, MAX_CONTROL_RADIUS)
        val topSurfaceRadius = (readOptionalRadius(root, "surfaceRadius", "surfaceRadius") ?: DEFAULT_SURFACE_RADIUS)
            .coerceIn(0f, MAX_SURFACE_RADIUS)

        val lightObj = readOptionalObject(root, FIELD_LIGHT, FIELD_LIGHT)
        val darkObj = readOptionalObject(root, FIELD_DARK, FIELD_DARK)
        if (lightObj == null && darkObj == null) {
            throw ThemeJsonParseAbort(ThemeJsonError.MissingModes)
        }

        val id = normalizeCustomId(rawId, name)
        val lightParsed = lightObj?.let {
            parseMode(it, FIELD_LIGHT, id, isDark = false, topControlRadius, topSurfaceRadius, assetResolver)
        }
        val darkParsed = darkObj?.let {
            parseMode(it, FIELD_DARK, id, isDark = true, topControlRadius, topSurfaceRadius, assetResolver)
        }

        val lightTokens = lightParsed ?: darkParsed!!.copy(isDark = false)
        val darkTokens = darkParsed ?: lightParsed!!.copy(isDark = true)
        return ThemeDefinition(
            id = id,
            name = name,
            description = description,
            light = lightTokens,
            dark = darkTokens,
            isBuiltIn = false,
            builtInPreset = null
        )
    }

    private fun parseMode(
        mode: JsonObject,
        modeName: String,
        themeId: String,
        isDark: Boolean,
        fallbackControlRadius: Float,
        fallbackSurfaceRadius: Float,
        assetResolver: ((field: String, relativePath: String) -> ThemeAssetSource)?
    ): DesktopTokens {
        val canvas = readRequiredColor(mode, "canvas", "$modeName.canvas")
        val accent = readRequiredColor(mode, "accent", "$modeName.accent")
        val statusOnline = readRequiredColor(mode, "statusOnline", "$modeName.statusOnline")
        val statusWarn = readRequiredColor(mode, "statusWarn", "$modeName.statusWarn")
        val statusDanger = readRequiredColor(mode, "statusDanger", "$modeName.statusDanger")

        val defaultIcons = if (isDark) defaultDarkTokens.fileIcons else defaultLightTokens.fileIcons
        val iconsObj = readOptionalObject(mode, "fileIcons", "$modeName.fileIcons")
        val fileIcons = parseFileIcons(iconsObj, modeName, defaultIcons)

        val controlRadius = (readOptionalRadius(mode, "controlRadius", "$modeName.controlRadius")
            ?: fallbackControlRadius).coerceIn(0f, MAX_CONTROL_RADIUS).dp
        val surfaceRadius = (readOptionalRadius(mode, "surfaceRadius", "$modeName.surfaceRadius")
            ?: fallbackSurfaceRadius).coerceIn(0f, MAX_SURFACE_RADIUS).dp

        val atmosphereObj = readOptionalObject(mode, FIELD_ATMOSPHERE, "$modeName.$FIELD_ATMOSPHERE")
        val atmosphere = atmosphereObj?.let {
            parseAtmosphere(it, "$modeName.$FIELD_ATMOSPHERE", assetResolver)
        }

        return DesktopTokens(
            themeId = themeId,
            isDark = isDark,
            canvas = canvas,
            chrome = readRequiredColor(mode, "chrome", "$modeName.chrome"),
            panel = readRequiredColor(mode, "panel", "$modeName.panel"),
            card = readRequiredColor(mode, "card", "$modeName.card"),
            controlFill = readRequiredColor(mode, "controlFill", "$modeName.controlFill"),
            rule = readRequiredColor(mode, "rule", "$modeName.rule"),
            ink = readRequiredColor(mode, "ink", "$modeName.ink"),
            muted = readRequiredColor(mode, "muted", "$modeName.muted"),
            accent = accent,
            onAccent = readRequiredColor(mode, "onAccent", "$modeName.onAccent"),
            accentSoft = readOptionalColor(mode, "accentSoft", "$modeName.accentSoft") {
                lerp(canvas, accent, if (isDark) DARK_ACCENT_SOFT_MIX else LIGHT_ACCENT_SOFT_MIX)
            },
            statusOnline = statusOnline,
            statusOnlineSoft = readOptionalColor(mode, "statusOnlineSoft", "$modeName.statusOnlineSoft") {
                lerp(canvas, statusOnline, if (isDark) DARK_ONLINE_SOFT_MIX else LIGHT_ONLINE_SOFT_MIX)
            },
            statusWarn = statusWarn,
            statusWarnSoft = readOptionalColor(mode, "statusWarnSoft", "$modeName.statusWarnSoft") {
                lerp(canvas, statusWarn, if (isDark) DARK_WARN_SOFT_MIX else LIGHT_WARN_SOFT_MIX)
            },
            statusDanger = statusDanger,
            statusDangerSoft = readOptionalColor(mode, "statusDangerSoft", "$modeName.statusDangerSoft") {
                lerp(canvas, statusDanger, if (isDark) DARK_DANGER_SOFT_MIX else LIGHT_DANGER_SOFT_MIX)
            },
            fileIcons = fileIcons,
            controlRadius = controlRadius,
            surfaceRadius = surfaceRadius,
            atmosphere = atmosphere
        )
    }

    private fun parseFileIcons(
        iconsObj: JsonObject?,
        modeName: String,
        defaults: FileIconPalette
    ): FileIconPalette = FileIconPalette(
        folder = readOptionalColor(iconsObj, "folder", "$modeName.fileIcons.folder") { defaults.folder },
        apk = readOptionalColor(iconsObj, "apk", "$modeName.fileIcons.apk") { defaults.apk },
        image = readOptionalColor(iconsObj, "image", "$modeName.fileIcons.image") { defaults.image },
        media = readOptionalColor(iconsObj, "media", "$modeName.fileIcons.media") { defaults.media },
        archive = readOptionalColor(iconsObj, "archive", "$modeName.fileIcons.archive") { defaults.archive },
        code = readOptionalColor(iconsObj, "code", "$modeName.fileIcons.code") { defaults.code },
        document = readOptionalColor(iconsObj, "document", "$modeName.fileIcons.document") { defaults.document },
        log = readOptionalColor(iconsObj, "log", "$modeName.fileIcons.log") { defaults.log },
        favorite = readOptionalColor(iconsObj, "favorite", "$modeName.fileIcons.favorite") { defaults.favorite }
    )

    private fun parseAtmosphere(
        obj: JsonObject,
        path: String,
        assetResolver: ((field: String, relativePath: String) -> ThemeAssetSource)?
    ): ThemeAtmosphere? {
        val backdrop = readOptionalObject(obj, "backdrop", "$path.backdrop")?.let {
            parseBackdrop(it, "$path.backdrop", assetResolver)
        }
        val ambientGlow = readOptionalObject(obj, "ambientGlow", "$path.ambientGlow")?.let {
            parseAmbientGlow(it, "$path.ambientGlow")
        }
        val decorPreset = parseDecorPreset(
            readOptionalString(obj, "decorPreset", "$path.decorPreset"),
            "$path.decorPreset"
        )
        val tabBadge = readOptionalObject(obj, "tabBadge", "$path.tabBadge")?.let {
            parseTabBadge(it, "$path.tabBadge", assetResolver)
        }
        val divider = readOptionalObject(obj, "divider", "$path.divider")?.let {
            parseDivider(it, "$path.divider")
        }
        val okHalo = readOptionalObject(obj, "okHalo", "$path.okHalo")?.let {
            parseOkHalo(it, "$path.okHalo")
        }
        val progressSpark = readOptionalObject(obj, "progressSpark", "$path.progressSpark")?.let {
            parseProgressSpark(it, "$path.progressSpark")
        }

        val hasAnyField = backdrop != null ||
            ambientGlow != null ||
            decorPreset != ThemeDecorPreset.None ||
            tabBadge != null ||
            divider != null ||
            okHalo != null ||
            progressSpark != null
        if (!hasAnyField) return null

        return ThemeAtmosphere(
            backdrop = backdrop,
            ambientGlow = ambientGlow,
            decorPreset = decorPreset,
            tabBadge = tabBadge,
            divider = divider,
            okHalo = okHalo,
            progressSpark = progressSpark
        )
    }

    private fun parseBackdrop(
        obj: JsonObject,
        path: String,
        assetResolver: ((field: String, relativePath: String) -> ThemeAssetSource)?
    ): ThemeBackdropSpec {
        val imagePath = readRequiredAssetPath(obj, "image", "$path.image")
        val source = resolveAsset(assetResolver, "$path.image", imagePath)
        val alpha = readRequiredAlpha(obj, "alpha", "$path.alpha")
        val alignment = parseBackdropAlignment(
            readOptionalString(obj, "alignment", "$path.alignment"),
            "$path.alignment"
        )
        val scale = parseBackdropScale(
            readOptionalString(obj, "scale", "$path.scale"),
            "$path.scale"
        )
        return ThemeBackdropSpec(source = source, alpha = alpha, alignment = alignment, scale = scale)
    }

    private fun parseAmbientGlow(obj: JsonObject, path: String): ThemeAmbientGlowSpec {
        val primary = readRequiredColor(obj, "primary", "$path.primary")
        val secondary = readRequiredColor(obj, "secondary", "$path.secondary")
        val alpha = readRequiredAlpha(obj, "alpha", "$path.alpha")
        return ThemeAmbientGlowSpec(primary = primary, secondary = secondary, alpha = alpha)
    }

    private fun parseTabBadge(
        obj: JsonObject,
        path: String,
        assetResolver: ((field: String, relativePath: String) -> ThemeAssetSource)?
    ): ThemeTabBadgeSpec? {
        val preset = parseTabBadgePreset(
            readOptionalString(obj, "preset", "$path.preset"),
            "$path.preset"
        )
        val rawImage = readOptionalString(obj, "image", "$path.image")
        val image = if (rawImage != null) {
            val fieldPath = "$path.image"
            validateAssetRelativePath(fieldPath, rawImage)
            resolveAsset(assetResolver, fieldPath, rawImage)
        } else {
            null
        }
        if (preset == ThemeTabBadgePreset.None && image == null) return null
        return ThemeTabBadgeSpec(preset = preset, image = image)
    }

    private fun parseDivider(obj: JsonObject, path: String): ThemeDividerSpec {
        val shimmerColor = readRequiredColor(obj, "shimmerColor", "$path.shimmerColor")
        val secondaryColor = readNullableColor(obj, "secondaryColor", "$path.secondaryColor")
        val ornament = parseDividerOrnament(
            readOptionalString(obj, "ornament", "$path.ornament"),
            "$path.ornament"
        )
        val ornamentColor = readNullableColor(obj, "ornamentColor", "$path.ornamentColor")
        return ThemeDividerSpec(
            shimmerColor = shimmerColor,
            secondaryColor = secondaryColor,
            ornament = ornament,
            ornamentColor = ornamentColor
        )
    }

    private fun parseOkHalo(obj: JsonObject, path: String): ThemeOkHaloSpec {
        val enabled = readOptionalBoolean(obj, "enabled", "$path.enabled") ?: true
        val ringColor = readNullableColor(obj, "ringColor", "$path.ringColor")
        return ThemeOkHaloSpec(enabled = enabled, ringColor = ringColor)
    }

    private fun parseProgressSpark(obj: JsonObject, path: String): ThemeProgressSparkSpec {
        val enabled = readOptionalBoolean(obj, "enabled", "$path.enabled") ?: true
        val highlightColor = readNullableColor(obj, "highlightColor", "$path.highlightColor")
        return ThemeProgressSparkSpec(enabled = enabled, highlightColor = highlightColor)
    }

    private fun resolveAsset(
        assetResolver: ((field: String, relativePath: String) -> ThemeAssetSource)?,
        fieldPath: String,
        relativePath: String
    ): ThemeAssetSource {
        if (assetResolver == null) {
            throw ThemeJsonParseAbort(ThemeJsonError.AssetRequiresZip(fieldPath, relativePath))
        }
        return assetResolver(fieldPath, relativePath)
    }

    private fun readRequiredAssetPath(obj: JsonObject, key: String, path: String): String {
        val raw = readOptionalString(obj, key, path)
            ?: throw ThemeJsonParseAbort(ThemeJsonError.InvalidAtmosphere(path, "missing required asset path"))
        validateAssetRelativePath(path, raw)
        return raw
    }

    private fun validateAssetRelativePath(fieldPath: String, raw: String) {
        if (!isSafeAssetRelativePath(raw)) {
            throw ThemeJsonParseAbort(
                ThemeJsonError.InvalidAtmosphere(
                    fieldPath,
                    "expected assets/<name>.(png|jpg|jpeg|webp) without '..'"
                )
            )
        }
    }

    private fun parseDecorPreset(raw: String?, path: String): ThemeDecorPreset = when (raw) {
        null, DECOR_NONE -> ThemeDecorPreset.None
        DECOR_CHRISTMAS -> ThemeDecorPreset.Christmas
        DECOR_NEW_YEAR -> ThemeDecorPreset.NewYear
        else -> throw ThemeJsonParseAbort(
            ThemeJsonError.InvalidAtmosphere(path, "expected none|christmas|newYear, got '$raw'")
        )
    }

    private fun parseBackdropAlignment(raw: String?, path: String): ThemeBackdropAlignment = when (raw) {
        null, ALIGN_BOTTOM_END -> ThemeBackdropAlignment.BottomEnd
        ALIGN_CENTER -> ThemeBackdropAlignment.Center
        ALIGN_TOP_END -> ThemeBackdropAlignment.TopEnd
        ALIGN_BOTTOM_START -> ThemeBackdropAlignment.BottomStart
        ALIGN_FILL -> ThemeBackdropAlignment.Fill
        else -> throw ThemeJsonParseAbort(
            ThemeJsonError.InvalidAtmosphere(path, "expected bottomEnd|center|topEnd|bottomStart|fill, got '$raw'")
        )
    }

    private fun parseBackdropScale(raw: String?, path: String): ThemeBackdropScale = when (raw) {
        null, SCALE_CROP -> ThemeBackdropScale.Crop
        SCALE_FIT -> ThemeBackdropScale.Fit
        SCALE_FILL_BOUNDS -> ThemeBackdropScale.FillBounds
        else -> throw ThemeJsonParseAbort(
            ThemeJsonError.InvalidAtmosphere(path, "expected crop|fit|fillBounds, got '$raw'")
        )
    }

    private fun parseTabBadgePreset(raw: String?, path: String): ThemeTabBadgePreset = when (raw) {
        null, BADGE_NONE -> ThemeTabBadgePreset.None
        BADGE_SANTA_HAT -> ThemeTabBadgePreset.SantaHat
        BADGE_STARBURST -> ThemeTabBadgePreset.Starburst
        else -> throw ThemeJsonParseAbort(
            ThemeJsonError.InvalidAtmosphere(path, "expected none|santaHat|starburst, got '$raw'")
        )
    }

    private fun parseDividerOrnament(raw: String?, path: String): ThemeDividerOrnament = when (raw) {
        null, ORNAMENT_NONE -> ThemeDividerOrnament.None
        ORNAMENT_DIAMOND -> ThemeDividerOrnament.Diamond
        ORNAMENT_HOLLY -> ThemeDividerOrnament.Holly
        else -> throw ThemeJsonParseAbort(
            ThemeJsonError.InvalidAtmosphere(path, "expected none|diamond|holly, got '$raw'")
        )
    }

    private fun readRequiredColor(obj: JsonObject, key: String, path: String): Color {
        val raw = readOptionalString(obj, key, path)
        if (raw.isNullOrBlank()) throw ThemeJsonParseAbort(ThemeJsonError.MissingColor(path))
        return parseHexColor(raw) ?: throw ThemeJsonParseAbort(ThemeJsonError.InvalidColor(path, raw))
    }

    private fun readOptionalColor(obj: JsonObject?, key: String, path: String, fallback: () -> Color): Color {
        if (obj == null) return fallback()
        val raw = readOptionalString(obj, key, path)
        if (raw.isNullOrBlank()) return fallback()
        return parseHexColor(raw) ?: throw ThemeJsonParseAbort(ThemeJsonError.InvalidColor(path, raw))
    }

    private fun readNullableColor(obj: JsonObject, key: String, path: String): Color? {
        val raw = readOptionalString(obj, key, path) ?: return null
        if (raw.isBlank()) throw ThemeJsonParseAbort(ThemeJsonError.InvalidColor(path, raw))
        return parseHexColor(raw) ?: throw ThemeJsonParseAbort(ThemeJsonError.InvalidColor(path, raw))
    }

    private fun readOptionalString(obj: JsonObject, key: String, path: String): String? {
        val el = obj.get(key) ?: return null
        if (el.isJsonNull) return null
        if (!el.isJsonPrimitive || !el.asJsonPrimitive.isString) {
            throw ThemeJsonParseAbort(ThemeJsonError.InvalidFieldType(path, "string"))
        }
        return el.asString
    }

    private fun readOptionalBoolean(obj: JsonObject, key: String, path: String): Boolean? {
        val el = obj.get(key) ?: return null
        if (el.isJsonNull) return null
        if (!el.isJsonPrimitive || !el.asJsonPrimitive.isBoolean) {
            throw ThemeJsonParseAbort(ThemeJsonError.InvalidFieldType(path, "boolean"))
        }
        return el.asBoolean
    }

    private fun readOptionalObject(obj: JsonObject, key: String, path: String): JsonObject? {
        val el = obj.get(key) ?: return null
        if (el.isJsonNull) return null
        if (!el.isJsonObject) {
            throw ThemeJsonParseAbort(ThemeJsonError.InvalidFieldType(path, "object"))
        }
        return el.asJsonObject
    }

    private fun readOptionalInt(obj: JsonObject, key: String, path: String): Int? {
        val el = obj.get(key) ?: return null
        if (el.isJsonNull) return null
        if (!el.isJsonPrimitive || !el.asJsonPrimitive.isNumber) {
            throw ThemeJsonParseAbort(ThemeJsonError.InvalidFieldType(path, "integer"))
        }
        return try {
            BigDecimal(el.asString).intValueExact()
        } catch (_: Exception) {
            throw ThemeJsonParseAbort(ThemeJsonError.InvalidFieldType(path, "integer"))
        }
    }

    private fun readOptionalRadius(obj: JsonObject, key: String, path: String): Float? {
        val el = obj.get(key) ?: return null
        if (el.isJsonNull) return null
        if (!el.isJsonPrimitive || !el.asJsonPrimitive.isNumber) {
            throw ThemeJsonParseAbort(ThemeJsonError.InvalidFieldType(path, "number"))
        }
        val raw = el.asString.trim()
        val parsedDecimal = try {
            BigDecimal(raw)
        } catch (_: Exception) {
            throw ThemeJsonParseAbort(ThemeJsonError.InvalidRadius(path, raw))
        }
        if (raw.startsWith("-") || parsedDecimal.signum() < 0) {
            throw ThemeJsonParseAbort(ThemeJsonError.InvalidRadius(path, raw))
        }
        val parsedDouble = raw.toDoubleOrNull()
        if (parsedDouble == null || !parsedDouble.isFinite() || parsedDouble > Float.MAX_VALUE.toDouble()) {
            throw ThemeJsonParseAbort(ThemeJsonError.InvalidRadius(path, raw))
        }
        val parsedFloat = parsedDouble.toFloat()
        if (!parsedFloat.isFinite()) {
            throw ThemeJsonParseAbort(ThemeJsonError.InvalidRadius(path, raw))
        }
        return parsedFloat
    }

    private fun readRequiredAlpha(obj: JsonObject, key: String, path: String): Float {
        val el = obj.get(key)
            ?: throw ThemeJsonParseAbort(ThemeJsonError.InvalidAtmosphere(path, "missing required alpha"))
        if (el.isJsonNull || !el.isJsonPrimitive || !el.asJsonPrimitive.isNumber) {
            throw ThemeJsonParseAbort(ThemeJsonError.InvalidFieldType(path, "number"))
        }
        val raw = el.asString.trim()
        val parsedDouble = raw.toDoubleOrNull()
        if (raw.startsWith("-") || parsedDouble == null || !parsedDouble.isFinite() ||
            parsedDouble < MIN_ALPHA || parsedDouble > MAX_ALPHA
        ) {
            throw ThemeJsonParseAbort(
                ThemeJsonError.InvalidAtmosphere(path, "expected finite number in 0..1, got '$raw'")
            )
        }
        return parsedDouble.toFloat()
    }

    private fun DesktopTokens.toDocument(stripImageAssets: Boolean): ThemeModeDocument = ThemeModeDocument(
        canvas = canvas.toHexString(),
        chrome = chrome.toHexString(),
        panel = panel.toHexString(),
        card = card.toHexString(),
        controlFill = controlFill.toHexString(),
        rule = rule.toHexString(),
        ink = ink.toHexString(),
        muted = muted.toHexString(),
        accent = accent.toHexString(),
        onAccent = onAccent.toHexString(),
        accentSoft = accentSoft.toHexString(),
        statusOnline = statusOnline.toHexString(),
        statusOnlineSoft = statusOnlineSoft.toHexString(),
        statusWarn = statusWarn.toHexString(),
        statusWarnSoft = statusWarnSoft.toHexString(),
        statusDanger = statusDanger.toHexString(),
        statusDangerSoft = statusDangerSoft.toHexString(),
        fileIcons = FileIconPaletteDocument(
            folder = fileIcons.folder.toHexString(),
            apk = fileIcons.apk.toHexString(),
            image = fileIcons.image.toHexString(),
            media = fileIcons.media.toHexString(),
            archive = fileIcons.archive.toHexString(),
            code = fileIcons.code.toHexString(),
            document = fileIcons.document.toHexString(),
            log = fileIcons.log.toHexString(),
            favorite = fileIcons.favorite.toHexString()
        ),
        controlRadius = controlRadius.value,
        surfaceRadius = surfaceRadius.value,
        atmosphere = atmosphere?.toDocument(stripImageAssets)
    )

    private fun ThemeAtmosphere.toDocument(stripImageAssets: Boolean): ThemeAtmosphereDocument? {
        val backdropDoc = if (stripImageAssets) null else backdrop?.toDocument()
        val glowDoc = ambientGlow?.let {
            ThemeAmbientGlowDocument(
                primary = it.primary.toHexString(),
                secondary = it.secondary.toHexString(),
                alpha = it.alpha
            )
        }
        val decorValue = decorPreset.toJsonValue()
        val badgeDoc = tabBadge?.toDocument(stripImageAssets)
        val dividerDoc = divider?.let {
            ThemeDividerDocument(
                shimmerColor = it.shimmerColor.toHexString(),
                secondaryColor = it.secondaryColor?.toHexString(),
                ornament = it.ornament.toJsonValue(),
                ornamentColor = it.ornamentColor?.toHexString()
            )
        }
        val haloDoc = okHalo?.let {
            ThemeOkHaloDocument(enabled = it.enabled, ringColor = it.ringColor?.toHexString())
        }
        val sparkDoc = progressSpark?.let {
            ThemeProgressSparkDocument(enabled = it.enabled, highlightColor = it.highlightColor?.toHexString())
        }
        val doc = ThemeAtmosphereDocument(
            backdrop = backdropDoc,
            ambientGlow = glowDoc,
            decorPreset = decorValue,
            tabBadge = badgeDoc,
            divider = dividerDoc,
            okHalo = haloDoc,
            progressSpark = sparkDoc
        )
        return if (doc.isEmpty()) null else doc
    }

    private fun ThemeBackdropSpec.toDocument(): ThemeBackdropDocument = ThemeBackdropDocument(
        image = source.exportAssetPath,
        alpha = alpha,
        alignment = alignment.toJsonValue(),
        scale = scale.toJsonValue()
    )

    private fun ThemeTabBadgeSpec.toDocument(stripImageAssets: Boolean): ThemeTabBadgeDocument? {
        val imagePath = if (stripImageAssets) null else image?.exportAssetPath
        val presetValue = preset.toJsonValue()
        if (presetValue == null && imagePath == null) return null
        return ThemeTabBadgeDocument(preset = presetValue, image = imagePath)
    }

    private fun ThemeBackdropAlignment.toJsonValue(): String = when (this) {
        ThemeBackdropAlignment.BottomEnd -> ALIGN_BOTTOM_END
        ThemeBackdropAlignment.Center -> ALIGN_CENTER
        ThemeBackdropAlignment.TopEnd -> ALIGN_TOP_END
        ThemeBackdropAlignment.BottomStart -> ALIGN_BOTTOM_START
        ThemeBackdropAlignment.Fill -> ALIGN_FILL
    }

    private fun ThemeBackdropScale.toJsonValue(): String = when (this) {
        ThemeBackdropScale.Crop -> SCALE_CROP
        ThemeBackdropScale.Fit -> SCALE_FIT
        ThemeBackdropScale.FillBounds -> SCALE_FILL_BOUNDS
    }

    private fun ThemeDecorPreset.toJsonValue(): String? = when (this) {
        ThemeDecorPreset.None -> null
        ThemeDecorPreset.Christmas -> DECOR_CHRISTMAS
        ThemeDecorPreset.NewYear -> DECOR_NEW_YEAR
    }

    private fun ThemeTabBadgePreset.toJsonValue(): String? = when (this) {
        ThemeTabBadgePreset.None -> null
        ThemeTabBadgePreset.SantaHat -> BADGE_SANTA_HAT
        ThemeTabBadgePreset.Starburst -> BADGE_STARBURST
    }

    private fun ThemeDividerOrnament.toJsonValue(): String? = when (this) {
        ThemeDividerOrnament.None -> null
        ThemeDividerOrnament.Diamond -> ORNAMENT_DIAMOND
        ThemeDividerOrnament.Holly -> ORNAMENT_HOLLY
    }

    private fun isAsciiHexDigit(ch: Char): Boolean =
        ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F'

    private fun shortHash(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(SHORT_HASH_BYTES).joinToString("") { "%02x".format(it) }
    }
}
