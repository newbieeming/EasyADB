package me.newbieeming.model

import androidx.compose.material.Colors
import androidx.compose.material.lightColors
import androidx.compose.ui.graphics.Color
import me.newbieeming.Config
import me.newbieeming.locale.PropertiesLocalization
import me.newbieeming.theme.*

private val strings =
    PropertiesLocalization.create(Config.STRINGS_NAME)

sealed class Theme(val key: String, val color: Colors) {
    val label: String get() = strings.get(key)

    object Light : Theme("theme.light", light)
    object Night : Theme("theme.night", night)
    object System : Theme(
        "theme.system", lightColors(
            primary = Color.White,
            background = Color.White,
            onPrimary = Color.Black
        )
    )

    class Other(key: String, color: Colors) : Theme(key, color)
}
