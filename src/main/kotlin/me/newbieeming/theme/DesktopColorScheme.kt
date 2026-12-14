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
import androidx.compose.ui.unit.dp
import me.newbieeming.Config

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
    val preset: Config.ThemePreset,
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

val LocalDesktopTokens = staticCompositionLocalOf {
    desktopTokensFor(Config.ThemePreset.PrecisionRuled, dark = true)
}

internal fun desktopTokensFor(preset: Config.ThemePreset, dark: Boolean): DesktopTokens = when (preset) {
    Config.ThemePreset.PrecisionRuled -> if (dark) {
        DesktopTokens(
            preset = preset,
            isDark = true,
            canvas = Color(0xFF1B1B19),
            chrome = Color(0xFF22211F),
            panel = Color(0xFF201F1D),
            card = Color(0xFF262522),
            controlFill = Color(0xFF2E2D29),
            rule = Color(0xFF3A3833),
            ink = Color(0xFFF3F0E9),
            muted = Color(0xFFA8A39A),
            accent = Color(0xFFEE7056),
            onAccent = Color(0xFFFFFFFF),
            accentSoft = Color(0xFF3B241E),
            statusOnline = Color(0xFF4ADE80),
            statusOnlineSoft = Color(0xFF1B3426),
            statusWarn = Color(0xFFF5B041),
            statusWarnSoft = Color(0xFF362916),
            statusDanger = Color(0xFFF46E5D),
            statusDangerSoft = Color(0xFF3A201E),
            fileIcons = FileIconPalette(
                folder = Color(0xFFE8A85A),
                apk = Color(0xFF6DD49A),
                image = Color(0xFFEE8268),
                media = Color(0xFFE88AA3),
                archive = Color(0xFFDFAC5C),
                code = Color(0xFF66C9BE),
                document = Color(0xFF8FB0DE),
                log = Color(0xFFB0AAA0),
                favorite = Color(0xFFF4C152)
            ),
            controlRadius = 6.dp,
            surfaceRadius = 10.dp
        )
    } else {
        DesktopTokens(
            preset = preset,
            isDark = false,
            canvas = Color(0xFFF8F6F1),
            chrome = Color(0xFFEFECE5),
            panel = Color(0xFFF2EFE8),
            card = Color(0xFFFFFFFF),
            controlFill = Color(0xFFF5F2EB),
            rule = Color(0xFFDCD7CC),
            ink = Color(0xFF1A1917),
            muted = Color(0xFF68635A),
            accent = Color(0xFFD14B34),
            onAccent = Color(0xFFFFFFFF),
            accentSoft = Color(0xFFF9E6E2),
            statusOnline = Color(0xFF15803D),
            statusOnlineSoft = Color(0xFFE2F5E9),
            statusWarn = Color(0xFFB45309),
            statusWarnSoft = Color(0xFFFEF3C7),
            statusDanger = Color(0xFFDC2626),
            statusDangerSoft = Color(0xFFFEECEB),
            fileIcons = FileIconPalette(
                folder = Color(0xFFC97A2B),
                apk = Color(0xFF2B8A56),
                image = Color(0xFFC84B31),
                media = Color(0xFFB84366),
                archive = Color(0xFFB4691E),
                code = Color(0xFF1A8479),
                document = Color(0xFF476DA3),
                log = Color(0xFF736D63),
                favorite = Color(0xFFD48806)
            ),
            controlRadius = 6.dp,
            surfaceRadius = 10.dp
        )
    }

    Config.ThemePreset.ObsidianBlue -> if (dark) {
        DesktopTokens(
            preset = preset,
            isDark = true,
            canvas = Color(0xFF14141A),
            chrome = Color(0xFF1B1B23),
            panel = Color(0xFF191921),
            card = Color(0xFF20202A),
            controlFill = Color(0xFF282836),
            rule = Color(0xFF333244),
            ink = Color(0xFFECEAF5),
            muted = Color(0xFF9E9BB0),
            accent = Color(0xFF5694FF),
            onAccent = Color(0xFFFFFFFF),
            accentSoft = Color(0xFF21314F),
            statusOnline = Color(0xFF34D399),
            statusOnlineSoft = Color(0xFF17302A),
            statusWarn = Color(0xFFF59E0B),
            statusWarnSoft = Color(0xFF302615),
            statusDanger = Color(0xFFF87171),
            statusDangerSoft = Color(0xFF341E23),
            fileIcons = FileIconPalette(
                folder = Color(0xFF5BA4FF),
                apk = Color(0xFF34D399),
                image = Color(0xFFA78BFA),
                media = Color(0xFFF472B6),
                archive = Color(0xFFFBBF24),
                code = Color(0xFF38BDF8),
                document = Color(0xFF818CF8),
                log = Color(0xFF9CA3B8),
                favorite = Color(0xFFFACC15)
            ),
            controlRadius = 8.dp,
            surfaceRadius = 12.dp
        )
    } else {
        DesktopTokens(
            preset = preset,
            isDark = false,
            canvas = Color(0xFFF6F7FA),
            chrome = Color(0xFFECEFF5),
            panel = Color(0xFFF0F2F7),
            card = Color(0xFFFFFFFF),
            controlFill = Color(0xFFF3F5FA),
            rule = Color(0xFFDCE0EB),
            ink = Color(0xFF181A24),
            muted = Color(0xFF5D6275),
            accent = Color(0xFF2563EB),
            onAccent = Color(0xFFFFFFFF),
            accentSoft = Color(0xFFE4EDFE),
            statusOnline = Color(0xFF16A34A),
            statusOnlineSoft = Color(0xFFE3F7EA),
            statusWarn = Color(0xFFD97706),
            statusWarnSoft = Color(0xFFFEF3C7),
            statusDanger = Color(0xFFDC2626),
            statusDangerSoft = Color(0xFFFEECEC),
            fileIcons = FileIconPalette(
                folder = Color(0xFF2563EB),
                apk = Color(0xFF16A34A),
                image = Color(0xFF7C3AED),
                media = Color(0xFFDB2777),
                archive = Color(0xFFD97706),
                code = Color(0xFF0284C7),
                document = Color(0xFF4F46E5),
                log = Color(0xFF64748B),
                favorite = Color(0xFFCA8A04)
            ),
            controlRadius = 8.dp,
            surfaceRadius = 12.dp
        )
    }

    Config.ThemePreset.TransitIndigo -> if (dark) {
        DesktopTokens(
            preset = preset,
            isDark = true,
            canvas = Color(0xFF101622),
            chrome = Color(0xFF161E2E),
            panel = Color(0xFF141C2A),
            card = Color(0xFF1A2436),
            controlFill = Color(0xFF212E44),
            rule = Color(0xFF2A3954),
            ink = Color(0xFFECF2FA),
            muted = Color(0xFF8FA1BD),
            accent = Color(0xFF2DD4BF),
            onAccent = Color(0xFF082220),
            accentSoft = Color(0xFF173536),
            statusOnline = Color(0xFF34D399),
            statusOnlineSoft = Color(0xFF15322A),
            statusWarn = Color(0xFFF59E0B),
            statusWarnSoft = Color(0xFF2E2514),
            statusDanger = Color(0xFFF87171),
            statusDangerSoft = Color(0xFF321D24),
            fileIcons = FileIconPalette(
                folder = Color(0xFF2DD4BF),
                apk = Color(0xFF4ADE80),
                image = Color(0xFF60A5FA),
                media = Color(0xFFFB7185),
                archive = Color(0xFFF59E0B),
                code = Color(0xFF22D3EE),
                document = Color(0xFF93A8F4),
                log = Color(0xFF8FA3BF),
                favorite = Color(0xFFFBBF24)
            ),
            controlRadius = 7.dp,
            surfaceRadius = 10.dp
        )
    } else {
        DesktopTokens(
            preset = preset,
            isDark = false,
            canvas = Color(0xFFF2F6FA),
            chrome = Color(0xFFE6EDF5),
            panel = Color(0xFFEBF1F8),
            card = Color(0xFFFFFFFF),
            controlFill = Color(0xFFF1F5FA),
            rule = Color(0xFFCFD9E6),
            ink = Color(0xFF0F172A),
            muted = Color(0xFF55657D),
            accent = Color(0xFF059669),
            onAccent = Color(0xFFFFFFFF),
            accentSoft = Color(0xFFDCF5EC),
            statusOnline = Color(0xFF059669),
            statusOnlineSoft = Color(0xFFDCF5EC),
            statusWarn = Color(0xFFD97706),
            statusWarnSoft = Color(0xFFFEF3C7),
            statusDanger = Color(0xFFDC2626),
            statusDangerSoft = Color(0xFFFEECEC),
            fileIcons = FileIconPalette(
                folder = Color(0xFF0D9488),
                apk = Color(0xFF15803D),
                image = Color(0xFF2563EB),
                media = Color(0xFFE11D48),
                archive = Color(0xFFD97706),
                code = Color(0xFF0891B2),
                document = Color(0xFF4338CA),
                log = Color(0xFF52657D),
                favorite = Color(0xFFD97706)
            ),
            controlRadius = 7.dp,
            surfaceRadius = 10.dp
        )
    }
}

internal fun DesktopTokens.toMaterial3ColorScheme(): ColorScheme = if (isDark) {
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

internal fun DesktopTokens.toMaterial3Shapes(): Shapes = Shapes(
    extraSmall = RoundedCornerShape(controlRadius),
    small = RoundedCornerShape(controlRadius),
    medium = RoundedCornerShape(surfaceRadius),
    large = RoundedCornerShape(surfaceRadius),
    extraLarge = RoundedCornerShape(surfaceRadius + 4.dp)
)
