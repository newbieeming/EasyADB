package me.newbieeming.theme

import androidx.compose.material.Colors
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

internal fun Colors.desktopColorScheme(): ColorScheme {
    val neutral = if (isLight) Color(0xFFFAF9FC) else Color(0xFF141318)
    val ink = if (isLight) Color(0xFF1B1B21) else Color(0xFFE5E1E9)
    val onAccent = if (isLight) Color.White else Color(0xFF131319)
    val accent = primary.withContrastOn(onAccent)
    val container = lerp(neutral, accent, if (isLight) 0.14f else 0.23f)
    return if (isLight) {
        lightColorScheme(
            primary = accent, onPrimary = onAccent,
            primaryContainer = container, onPrimaryContainer = ink,
            secondary = Color(0xFF565D6F), onSecondary = Color.White,
            secondaryContainer = container, onSecondaryContainer = ink,
            surface = neutral, onSurface = ink,
            surfaceVariant = Color(0xFFE6E4ED), onSurfaceVariant = Color(0xFF474651),
            surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF4F2F8),
            surfaceContainer = Color(0xFFEFEDF4), surfaceContainerHigh = Color(0xFFE9E7EF),
            surfaceContainerHighest = Color(0xFFE3E1E9), surfaceDim = Color(0xFFDAD8E0),
            surfaceBright = neutral, outline = Color(0xFF777681), outlineVariant = Color(0xFFC8C5D0),
            background = neutral, onBackground = ink,
            inverseSurface = Color(0xFF302F37), inverseOnSurface = Color(0xFFF3F0F8),
            inversePrimary = lerp(accent, Color.White, 0.55f)
        )
    } else {
        darkColorScheme(
            primary = accent, onPrimary = onAccent,
            primaryContainer = container, onPrimaryContainer = ink,
            secondary = Color(0xFFBFC7DD), onSecondary = Color(0xFF293042),
            secondaryContainer = container, onSecondaryContainer = ink,
            surface = neutral, onSurface = ink,
            surfaceVariant = Color(0xFF464550), onSurfaceVariant = Color(0xFFCAC5D2),
            surfaceContainerLowest = Color(0xFF0F0E13), surfaceContainerLow = Color(0xFF1C1B22),
            surfaceContainer = Color(0xFF211F27), surfaceContainerHigh = Color(0xFF2B2931),
            surfaceContainerHighest = Color(0xFF36343C), surfaceDim = neutral,
            surfaceBright = Color(0xFF3A3841), outline = Color(0xFF95919F), outlineVariant = Color(0xFF484550),
            background = neutral, onBackground = ink,
            inverseSurface = Color(0xFFE5E1E9), inverseOnSurface = Color(0xFF302F37),
            inversePrimary = lerp(accent, Color.Black, 0.45f)
        )
    }
}

internal fun Colors.withDesktopSurfaces(scheme: ColorScheme) = copy(
    primary = scheme.primary,
    onPrimary = scheme.onPrimary,
    secondary = scheme.surfaceContainerLow,
    onSecondary = scheme.onSurface,
    background = scheme.surface,
    onBackground = scheme.onSurface,
    surface = scheme.surfaceContainerLow,
    onSurface = scheme.onSurface,
    error = scheme.error,
    onError = scheme.onError
)

private fun Color.withContrastOn(foreground: Color): Color {
    val foregroundLightness = foreground.luminance()
    val endpoint = if (foregroundLightness > 0.5f) Color.Black else Color.White
    var accent = this
    while (contrast(accent.luminance(), foregroundLightness) < 4.5f) {
        accent = lerp(accent, endpoint, 0.12f)
    }
    return accent
}

private fun contrast(first: Float, second: Float) =
    (maxOf(first, second) + 0.05f) / (minOf(first, second) + 0.05f)
