package me.newbieeming.theme.json

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.google.gson.GsonBuilder
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonSyntaxException
import me.newbieeming.theme.DesktopTokens
import me.newbieeming.theme.FileIconPalette
import me.newbieeming.theme.ThemeDefinition
import me.newbieeming.theme.ThemePreset
import me.newbieeming.theme.builtInTokensFor
import java.math.BigDecimal
import java.security.MessageDigest
import java.util.Locale

data class CustomThemeDocument(
    val schemaVersion: Int? = 1,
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
    val surfaceRadius: Float? = null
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
}

sealed interface ThemeParseResult {
    data class Success(val theme: ThemeDefinition) : ThemeParseResult
    data class Failure(val error: ThemeJsonError) : ThemeParseResult
}

object CustomThemeJsonCodec {
    const val CURRENT_SCHEMA_VERSION = 1
    const val CUSTOM_ID_PREFIX = "custom:"
    const val FILE_PREFIX = "theme-"
    private const val MAX_BARE_ID_LENGTH = 48
    private const val MAX_CONTROL_RADIUS = 24f
    private const val MAX_SURFACE_RADIUS = 28f

    private val CANONICAL_BARE_ID_REGEX = Regex("^[a-z0-9](?:[a-z0-9_-]{0,46}[a-z0-9])?$")

    private val gson = GsonBuilder()
        .setPrettyPrinting()
        .disableHtmlEscaping()
        .create()

    private val defaultDarkTokens by lazy { builtInTokensFor(ThemePreset.PrecisionRuled, dark = true) }
    private val defaultLightTokens by lazy { builtInTokensFor(ThemePreset.PrecisionRuled, dark = false) }

    fun parse(json: String): ThemeParseResult {
        val trimmed = json.trim()
        if (trimmed.isEmpty()) return ThemeParseResult.Failure(ThemeJsonError.EmptyInput)

        val rootElement = try {
            JsonParser.parseString(trimmed)
        } catch (e: JsonSyntaxException) {
            return ThemeParseResult.Failure(ThemeJsonError.InvalidSyntax(e.message.orEmpty()))
        } catch (e: Exception) {
            return ThemeParseResult.Failure(ThemeJsonError.InvalidSyntax(e.message.orEmpty()))
        }

        if (!rootElement.isJsonObject) {
            return ThemeParseResult.Failure(ThemeJsonError.InvalidFieldType("root", "object"))
        }
        val root = rootElement.asJsonObject

        return try {
            val version = readOptionalInt(root, "schemaVersion", "schemaVersion") ?: CURRENT_SCHEMA_VERSION
            if (version != CURRENT_SCHEMA_VERSION) {
                return ThemeParseResult.Failure(ThemeJsonError.UnsupportedSchemaVersion(version))
            }

            val name = readOptionalString(root, "name", "name")?.trim().orEmpty()
            if (name.isEmpty()) return ThemeParseResult.Failure(ThemeJsonError.MissingName)

            val rawId = readOptionalString(root, "id", "id")
            val description = readOptionalString(root, "description", "description")?.trim().orEmpty()
            val topControlRadius = (readOptionalRadius(root, "controlRadius", "controlRadius") ?: 6f)
                .coerceIn(0f, MAX_CONTROL_RADIUS)
            val topSurfaceRadius = (readOptionalRadius(root, "surfaceRadius", "surfaceRadius") ?: 10f)
                .coerceIn(0f, MAX_SURFACE_RADIUS)

            val lightObj = readOptionalObject(root, "light", "light")
            val darkObj = readOptionalObject(root, "dark", "dark")
            if (lightObj == null && darkObj == null) {
                return ThemeParseResult.Failure(ThemeJsonError.MissingModes)
            }

            val id = normalizeCustomId(rawId, name)

            val lightParsed = lightObj?.let {
                parseMode(
                    mode = it,
                    modeName = "light",
                    themeId = id,
                    isDark = false,
                    fallbackControlRadius = topControlRadius,
                    fallbackSurfaceRadius = topSurfaceRadius
                )
            }
            val darkParsed = darkObj?.let {
                parseMode(
                    mode = it,
                    modeName = "dark",
                    themeId = id,
                    isDark = true,
                    fallbackControlRadius = topControlRadius,
                    fallbackSurfaceRadius = topSurfaceRadius
                )
            }

            val lightTokens = lightParsed ?: darkParsed!!.copy(isDark = false)
            val darkTokens = darkParsed ?: lightParsed!!.copy(isDark = true)

            ThemeParseResult.Success(
                ThemeDefinition(
                    id = id,
                    name = name,
                    description = description,
                    light = lightTokens,
                    dark = darkTokens,
                    isBuiltIn = false,
                    builtInPreset = null
                )
            )
        } catch (e: FieldParseException) {
            ThemeParseResult.Failure(e.error)
        }
    }

    fun encode(
        theme: ThemeDefinition,
        resolvedName: String = theme.name,
        resolvedDescription: String = theme.description,
        exportId: String? = null
    ): String {
        val rawId = exportId ?: theme.id.removePrefix(CUSTOM_ID_PREFIX)
        val doc = CustomThemeDocument(
            schemaVersion = CURRENT_SCHEMA_VERSION,
            id = rawId,
            name = resolvedName,
            description = resolvedDescription,
            controlRadius = theme.dark.controlRadius.value,
            surfaceRadius = theme.dark.surfaceRadius.value,
            light = theme.light.toDocument(),
            dark = theme.dark.toDocument()
        )
        return gson.toJson(doc)
    }

    /**
     * Produces a canonical, idempotent custom theme ID (`custom:<slug>`).
     * - Clean ASCII IDs (`^[a-z0-9](?:[a-z0-9_-]{0,46}[a-z0-9])?$`) are preserved verbatim.
     * - Inputs requiring sanitization, case folding, truncation, or non-ASCII conversion
     *   receive a deterministic 8-char SHA-256 suffix so distinct inputs do not silently collide
     *   and repeated normalization always yields the exact same ID.
     */
    fun normalizeCustomId(rawId: String?, fallbackName: String): String {
        val explicit = rawId?.trim().orEmpty().removePrefix(CUSTOM_ID_PREFIX).trim()
        val source = explicit.ifEmpty { fallbackName.trim() }
        if (CANONICAL_BARE_ID_REGEX.matches(source)) {
            return "$CUSTOM_ID_PREFIX$source"
        }
        val hash = shortHash(source)
        val maxPrefixLen = MAX_BARE_ID_LENGTH - 1 - hash.length // 39
        val prefix = source
            .lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9_-]+"), "-")
            .trim('-', '_')
            .take(maxPrefixLen)
            .trimEnd('-', '_')
        val bare = if (prefix.isNotEmpty()) "$prefix-$hash" else "theme-$hash"
        return "$CUSTOM_ID_PREFIX$bare"
    }

    /**
     * Generates a cross-platform safe filename stem (`theme-<slug>`) that avoids
     * Windows reserved device names (`CON`, `NUL`, `AUX`, `PRN`, `COM1`, `LPT1`, etc.).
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

    internal fun parseHexColor(raw: String): Color? {
        val cleaned = raw.trim().removePrefix("#")
        if (cleaned.length != 3 && cleaned.length != 6 && cleaned.length != 8) return null
        if (!cleaned.all(::isAsciiHexDigit)) return null
        val argb = when (cleaned.length) {
            3 -> {
                val r = cleaned[0].digitToInt(16)
                val g = cleaned[1].digitToInt(16)
                val b = cleaned[2].digitToInt(16)
                (0xFFL shl 24) or ((r * 17L) shl 16) or ((g * 17L) shl 8) or (b * 17L)
            }
            6 -> 0xFF000000L or cleaned.toLong(16)
            8 -> cleaned.toLong(16)
            else -> return null
        }
        return Color(argb.toInt())
    }

    internal fun Color.toHexString(): String {
        val argb = toArgb()
        val alpha = (argb ushr 24) and 0xFF
        val rgb = argb and 0xFFFFFF
        return if (alpha == 0xFF) {
            String.format(Locale.ROOT, "#%06X", rgb)
        } else {
            String.format(Locale.ROOT, "#%08X", argb)
        }
    }

    private fun isAsciiHexDigit(ch: Char): Boolean =
        ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F'

    private fun parseMode(
        mode: JsonObject,
        modeName: String,
        themeId: String,
        isDark: Boolean,
        fallbackControlRadius: Float,
        fallbackSurfaceRadius: Float
    ): DesktopTokens {
        fun requiredColor(field: String): Color {
            val path = "$modeName.$field"
            val raw = readOptionalString(mode, field, path)
            if (raw.isNullOrBlank()) throw FieldParseException(ThemeJsonError.MissingColor(path))
            return parseHexColor(raw) ?: throw FieldParseException(ThemeJsonError.InvalidColor(path, raw))
        }

        fun optionalColor(obj: JsonObject?, field: String, path: String, fallback: () -> Color): Color {
            if (obj == null) return fallback()
            val raw = readOptionalString(obj, field, path)
            if (raw.isNullOrBlank()) return fallback()
            return parseHexColor(raw) ?: throw FieldParseException(ThemeJsonError.InvalidColor(path, raw))
        }

        val canvas = requiredColor("canvas")
        val chrome = requiredColor("chrome")
        val panel = requiredColor("panel")
        val card = requiredColor("card")
        val controlFill = requiredColor("controlFill")
        val rule = requiredColor("rule")
        val ink = requiredColor("ink")
        val muted = requiredColor("muted")
        val accent = requiredColor("accent")
        val onAccent = requiredColor("onAccent")
        val accentSoft = optionalColor(mode, "accentSoft", "$modeName.accentSoft") {
            lerp(canvas, accent, if (isDark) 0.22f else 0.14f)
        }
        val statusOnline = requiredColor("statusOnline")
        val statusOnlineSoft = optionalColor(mode, "statusOnlineSoft", "$modeName.statusOnlineSoft") {
            lerp(canvas, statusOnline, if (isDark) 0.20f else 0.13f)
        }
        val statusWarn = requiredColor("statusWarn")
        val statusWarnSoft = optionalColor(mode, "statusWarnSoft", "$modeName.statusWarnSoft") {
            lerp(canvas, statusWarn, if (isDark) 0.20f else 0.14f)
        }
        val statusDanger = requiredColor("statusDanger")
        val statusDangerSoft = optionalColor(mode, "statusDangerSoft", "$modeName.statusDangerSoft") {
            lerp(canvas, statusDanger, if (isDark) 0.20f else 0.13f)
        }

        val defaultIcons = if (isDark) defaultDarkTokens.fileIcons else defaultLightTokens.fileIcons
        val iconsObj = readOptionalObject(mode, "fileIcons", "$modeName.fileIcons")
        val fileIcons = FileIconPalette(
            folder = optionalColor(iconsObj, "folder", "$modeName.fileIcons.folder") { defaultIcons.folder },
            apk = optionalColor(iconsObj, "apk", "$modeName.fileIcons.apk") { defaultIcons.apk },
            image = optionalColor(iconsObj, "image", "$modeName.fileIcons.image") { defaultIcons.image },
            media = optionalColor(iconsObj, "media", "$modeName.fileIcons.media") { defaultIcons.media },
            archive = optionalColor(iconsObj, "archive", "$modeName.fileIcons.archive") { defaultIcons.archive },
            code = optionalColor(iconsObj, "code", "$modeName.fileIcons.code") { defaultIcons.code },
            document = optionalColor(iconsObj, "document", "$modeName.fileIcons.document") { defaultIcons.document },
            log = optionalColor(iconsObj, "log", "$modeName.fileIcons.log") { defaultIcons.log },
            favorite = optionalColor(iconsObj, "favorite", "$modeName.fileIcons.favorite") { defaultIcons.favorite }
        )

        val controlRadius = (readOptionalRadius(mode, "controlRadius", "$modeName.controlRadius")
            ?: fallbackControlRadius).coerceIn(0f, MAX_CONTROL_RADIUS).dp
        val surfaceRadius = (readOptionalRadius(mode, "surfaceRadius", "$modeName.surfaceRadius")
            ?: fallbackSurfaceRadius).coerceIn(0f, MAX_SURFACE_RADIUS).dp

        return DesktopTokens(
            themeId = themeId,
            isDark = isDark,
            canvas = canvas,
            chrome = chrome,
            panel = panel,
            card = card,
            controlFill = controlFill,
            rule = rule,
            ink = ink,
            muted = muted,
            accent = accent,
            onAccent = onAccent,
            accentSoft = accentSoft,
            statusOnline = statusOnline,
            statusOnlineSoft = statusOnlineSoft,
            statusWarn = statusWarn,
            statusWarnSoft = statusWarnSoft,
            statusDanger = statusDanger,
            statusDangerSoft = statusDangerSoft,
            fileIcons = fileIcons,
            controlRadius = controlRadius,
            surfaceRadius = surfaceRadius
        )
    }

    private fun readOptionalString(obj: JsonObject, key: String, path: String): String? {
        val el = obj.get(key) ?: return null
        if (el.isJsonNull) return null
        if (!el.isJsonPrimitive || !el.asJsonPrimitive.isString) {
            throw FieldParseException(ThemeJsonError.InvalidFieldType(path, "string"))
        }
        return el.asString
    }

    private fun readOptionalObject(obj: JsonObject, key: String, path: String): JsonObject? {
        val el = obj.get(key) ?: return null
        if (el.isJsonNull) return null
        if (!el.isJsonObject) {
            throw FieldParseException(ThemeJsonError.InvalidFieldType(path, "object"))
        }
        return el.asJsonObject
    }

    private fun readOptionalInt(obj: JsonObject, key: String, path: String): Int? {
        val el = obj.get(key) ?: return null
        if (el.isJsonNull) return null
        if (!el.isJsonPrimitive || !el.asJsonPrimitive.isNumber) {
            throw FieldParseException(ThemeJsonError.InvalidFieldType(path, "integer"))
        }
        return try {
            BigDecimal(el.asString).intValueExact()
        } catch (_: Exception) {
            throw FieldParseException(ThemeJsonError.InvalidFieldType(path, "integer"))
        }
    }

    private fun readOptionalRadius(obj: JsonObject, key: String, path: String): Float? {
        val el = obj.get(key) ?: return null
        if (el.isJsonNull) return null
        if (!el.isJsonPrimitive || !el.asJsonPrimitive.isNumber) {
            throw FieldParseException(ThemeJsonError.InvalidFieldType(path, "number"))
        }
        val raw = el.asString.trim()
        val parsedDecimal = try {
            BigDecimal(raw)
        } catch (_: Exception) {
            throw FieldParseException(ThemeJsonError.InvalidRadius(path, raw))
        }
        if (raw.startsWith("-") || parsedDecimal.signum() < 0) {
            throw FieldParseException(ThemeJsonError.InvalidRadius(path, raw))
        }
        val parsedDouble = raw.toDoubleOrNull()
        if (parsedDouble == null || !parsedDouble.isFinite() || parsedDouble > Float.MAX_VALUE.toDouble()) {
            throw FieldParseException(ThemeJsonError.InvalidRadius(path, raw))
        }
        val parsedFloat = parsedDouble.toFloat()
        if (!parsedFloat.isFinite()) {
            throw FieldParseException(ThemeJsonError.InvalidRadius(path, raw))
        }
        return parsedFloat
    }

    private fun DesktopTokens.toDocument(): ThemeModeDocument = ThemeModeDocument(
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
        surfaceRadius = surfaceRadius.value
    )

    private fun shortHash(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(4).joinToString("") { "%02x".format(it) }
    }

    private class FieldParseException(val error: ThemeJsonError) : RuntimeException()
}
