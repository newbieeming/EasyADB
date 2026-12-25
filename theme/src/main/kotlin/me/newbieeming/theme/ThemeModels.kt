package me.newbieeming.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp

enum class ThemePreset(
    val titleKey: String,
    val descKey: String,
    val badgeKey: String? = null
) {
    PrecisionRuled(
        "theme.preset.precisionRuled",
        "theme.preset.precisionRuled.desc",
        "theme.preset.badge.default"
    ),
    ObsidianBlue(
        "theme.preset.obsidianBlue",
        "theme.preset.obsidianBlue.desc"
    ),
    TransitIndigo(
        "theme.preset.transitIndigo",
        "theme.preset.transitIndigo.desc"
    ),
    TitaniumMono(
        "theme.preset.titaniumMono",
        "theme.preset.titaniumMono.desc"
    ),
    NordicMist(
        "theme.preset.nordicMist",
        "theme.preset.nordicMist.desc"
    ),
    KyotoSage(
        "theme.preset.kyotoSage",
        "theme.preset.kyotoSage.desc"
    ),
    VelvetHolly(
        "theme.preset.velvetHolly",
        "theme.preset.velvetHolly.desc",
        "theme.preset.badge.christmas"
    ),
    NewYearGala(
        "theme.preset.newYearGala",
        "theme.preset.newYearGala.desc",
        "theme.preset.badge.newYear"
    )
}

@Immutable
sealed interface ThemeAssetSource {
    val cacheKey: String
    val exportAssetPath: String

    @Immutable
    data class Classpath(
        val resourcePath: String,
        override val exportAssetPath: String
    ) : ThemeAssetSource {
        override val cacheKey: String get() = "cp:$resourcePath"
    }

    @Immutable
    data class LocalFile(
        val filePath: String,
        override val exportAssetPath: String,
        val contentHash: String
    ) : ThemeAssetSource {
        override val cacheKey: String get() = "file:$filePath#$contentHash"
    }
}

enum class ThemeDecorPreset {
    None,
    Christmas,
    NewYear
}

enum class ThemeBackdropAlignment {
    BottomEnd,
    Center,
    TopEnd,
    BottomStart,
    Fill
}

enum class ThemeBackdropScale {
    Crop,
    Fit,
    FillBounds
}

enum class ThemeTabBadgePreset {
    None,
    SantaHat,
    Starburst
}

enum class ThemeDividerOrnament {
    None,
    Diamond,
    Holly
}

@Immutable
data class ThemeBackdropSpec(
    val source: ThemeAssetSource,
    val alpha: Float,
    val alignment: ThemeBackdropAlignment = ThemeBackdropAlignment.BottomEnd,
    val scale: ThemeBackdropScale = ThemeBackdropScale.Crop
)

@Immutable
data class ThemeAmbientGlowSpec(
    val primary: Color,
    val secondary: Color,
    val alpha: Float
)

@Immutable
data class ThemeTabBadgeSpec(
    val preset: ThemeTabBadgePreset = ThemeTabBadgePreset.None,
    val image: ThemeAssetSource? = null
)

@Immutable
data class ThemeDividerSpec(
    val shimmerColor: Color,
    val secondaryColor: Color? = null,
    val ornament: ThemeDividerOrnament = ThemeDividerOrnament.None,
    val ornamentColor: Color? = null
)

@Immutable
data class ThemeOkHaloSpec(
    val enabled: Boolean = true,
    val ringColor: Color? = null
)

@Immutable
data class ThemeProgressSparkSpec(
    val enabled: Boolean = true,
    val highlightColor: Color? = null
)

@Immutable
data class ThemeAtmosphere(
    val backdrop: ThemeBackdropSpec? = null,
    val ambientGlow: ThemeAmbientGlowSpec? = null,
    val decorPreset: ThemeDecorPreset = ThemeDecorPreset.None,
    val tabBadge: ThemeTabBadgeSpec? = null,
    val divider: ThemeDividerSpec? = null,
    val okHalo: ThemeOkHaloSpec? = null,
    val progressSpark: ThemeProgressSparkSpec? = null
) {
    val hasImageAssets: Boolean
        get() = backdrop != null || tabBadge?.image != null
}

enum class AppearanceMode(val titleKey: String) {
    System("theme.system"),
    Light("theme.light"),
    Dark("theme.night")
}

@Immutable
data class FileIconPalette(
    val folder: Color,
    val apk: Color,
    val image: Color,
    val media: Color,
    val archive: Color,
    val code: Color,
    val document: Color,
    val log: Color,
    val favorite: Color
)

@Immutable
data class DesktopTokens(
    val themeId: String,
    val isDark: Boolean,
    val canvas: Color,
    val chrome: Color,
    val panel: Color,
    val card: Color,
    val controlFill: Color,
    val rule: Color,
    val ink: Color,
    val muted: Color,
    val accent: Color,
    val onAccent: Color,
    val accentSoft: Color,
    val statusOnline: Color,
    val statusOnlineSoft: Color,
    val statusWarn: Color,
    val statusWarnSoft: Color,
    val statusDanger: Color,
    val statusDangerSoft: Color,
    val fileIcons: FileIconPalette,
    val controlRadius: Dp,
    val surfaceRadius: Dp,
    val atmosphere: ThemeAtmosphere? = null
)

@Immutable
data class ThemeDefinition(
    val id: String,
    val name: String,
    val description: String,
    val light: DesktopTokens,
    val dark: DesktopTokens,
    val isBuiltIn: Boolean,
    val builtInPreset: ThemePreset? = null,
    val badgeKey: String? = null,
    val titleKey: String? = null,
    val descKey: String? = null
) {
    val hasAssets: Boolean
        get() = light.atmosphere?.hasImageAssets == true || dark.atmosphere?.hasImageAssets == true

    fun tokensFor(dark: Boolean): DesktopTokens = if (dark) this.dark else this.light
}

val LocalDesktopTokens = staticCompositionLocalOf {
    builtInTokensFor(ThemePreset.PrecisionRuled, dark = true)
}

fun DesktopTokens.toMaterial3ColorScheme(): ColorScheme = if (isDark) {
    darkColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = accentSoft,
        onPrimaryContainer = ink,
        secondary = muted,
        onSecondary = canvas,
        secondaryContainer = accentSoft,
        onSecondaryContainer = ink,
        tertiary = statusWarn,
        onTertiary = Color(0xFF1E1404),
        tertiaryContainer = statusWarnSoft,
        onTertiaryContainer = ink,
        surface = canvas,
        onSurface = ink,
        surfaceVariant = controlFill,
        onSurfaceVariant = muted,
        surfaceContainerLowest = canvas,
        surfaceContainerLow = panel,
        surfaceContainer = card,
        surfaceContainerHigh = controlFill,
        surfaceContainerHighest = Color(
            red = (controlFill.red + 0.04f).coerceAtMost(1f),
            green = (controlFill.green + 0.04f).coerceAtMost(1f),
            blue = (controlFill.blue + 0.04f).coerceAtMost(1f),
            alpha = 1f
        ),
        surfaceDim = canvas,
        surfaceBright = controlFill,
        outline = muted.copy(alpha = 0.7f),
        outlineVariant = rule,
        background = canvas,
        onBackground = ink,
        error = statusDanger,
        onError = Color.White,
        errorContainer = statusDangerSoft,
        onErrorContainer = statusDanger,
        inverseSurface = ink,
        inverseOnSurface = canvas,
        inversePrimary = accent
    )
} else {
    lightColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = accentSoft,
        onPrimaryContainer = ink,
        secondary = muted,
        onSecondary = Color.White,
        secondaryContainer = accentSoft,
        onSecondaryContainer = ink,
        tertiary = statusWarn,
        onTertiary = Color.White,
        tertiaryContainer = statusWarnSoft,
        onTertiaryContainer = ink,
        surface = canvas,
        onSurface = ink,
        surfaceVariant = controlFill,
        onSurfaceVariant = muted,
        surfaceContainerLowest = card,
        surfaceContainerLow = panel,
        surfaceContainer = chrome,
        surfaceContainerHigh = controlFill,
        surfaceContainerHighest = rule.copy(alpha = 0.55f),
        surfaceDim = chrome,
        surfaceBright = card,
        outline = muted.copy(alpha = 0.65f),
        outlineVariant = rule,
        background = canvas,
        onBackground = ink,
        error = statusDanger,
        onError = Color.White,
        errorContainer = statusDangerSoft,
        onErrorContainer = statusDanger,
        inverseSurface = ink,
        inverseOnSurface = canvas,
        inversePrimary = accent
    )
}

fun DesktopTokens.toMaterial3Shapes(): Shapes = Shapes(
    extraSmall = RoundedCornerShape(controlRadius),
    small = RoundedCornerShape(controlRadius),
    medium = RoundedCornerShape(surfaceRadius),
    large = RoundedCornerShape(surfaceRadius),
    extraLarge = RoundedCornerShape(surfaceRadius + Dp(4f))
)
