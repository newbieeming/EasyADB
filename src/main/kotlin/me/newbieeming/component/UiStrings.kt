package me.newbieeming.component

import me.newbieeming.Config
import me.newbieeming.locale.PropertiesLocalization

private val strings = PropertiesLocalization.create(Config.STRINGS_NAME)

internal fun uiString(key: String): String = strings.get(key)

internal fun uiString(key: String, vararg args: Any): String = strings.get(key, *args)
