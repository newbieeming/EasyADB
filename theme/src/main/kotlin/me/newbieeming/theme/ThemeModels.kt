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
    )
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
    val surfaceRadius: Dp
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
