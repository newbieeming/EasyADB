package me.newbieeming.screen.debug

import java.util.Locale

private val FLAGS_PATTERN = Regex("""-?(?:0[xX][0-9a-fA-F]+|\d+)""")

/** 构建 am broadcast 命令；Action、额外参数和高级选项统一使用 Shell 单引号转义。 */
fun validateAndBuildBroadcastCommand(
    action: String,
    extras: List<BroadcastExtra>,
    advanced: BroadcastAdvancedOptions = BroadcastAdvancedOptions()
): BroadcastCommandPreview {
    val normalizedAction = action.trim()
    require(normalizedAction.isNotEmpty()) { "Action is required" }

    val arguments = mutableListOf("am", "broadcast")
    val user = advanced.user.trim()
    if (user.isNotEmpty()) {
        val normalizedUser = when {
            user.equals("current", ignoreCase = true) -> "current"
            user.equals("all", ignoreCase = true) -> "all"
            user.isNotEmpty() && user.all(Char::isDigit) && user.toLongOrNull() != null -> user
            else -> throw IllegalArgumentException("User must be current, all, or a non-negative integer")
        }
        arguments += "--user"
        arguments += shellQuote(normalizedUser)
    }
    arguments += "-a"
    arguments += shellQuote(normalizedAction)
    advanced.packageName.trim().takeIf(String::isNotEmpty)?.let {
        arguments += "-p"
        arguments += shellQuote(it)
    }
    advanced.component.trim().takeIf(String::isNotEmpty)?.let {
        arguments += "-n"
        arguments += shellQuote(it)
    }
    advanced.flags.trim().takeIf(String::isNotEmpty)?.let {
        require(FLAGS_PATTERN.matches(it)) { "Flags must be a decimal or 0x hexadecimal integer" }
        arguments += "-f"
        arguments += shellQuote(it)
    }

    extras.forEachIndexed { index, extra ->
        val key = extra.key.trim()
        require(key.isNotEmpty()) { "Extra ${index + 1} key is required" }
        arguments += extra.type.option
        arguments += shellQuote(key)
        if (!extra.type.needsValue) return@forEachIndexed
        arguments += shellQuote(normalizeExtraValue(extra, index))
    }

    val command = arguments.joinToString(" ")
    return BroadcastCommandPreview(command = command, preview = "adb shell $command")
}

fun validateAndBuildBroadcastCommand(profile: BroadcastActionProfile): BroadcastCommandPreview =
    validateAndBuildBroadcastCommand(profile.action, profile.extras, profile.advanced)

private fun normalizeExtraValue(extra: BroadcastExtra, index: Int): String {
    // 各 Extra 类型在生成命令前完成校验与规范化，数组参数保持原有分隔顺序。
    val value = extra.value.trim()
    return when (extra.type) {
        BroadcastExtraType.String -> extra.value
        BroadcastExtraType.Boolean -> {
            require(value.equals("true", ignoreCase = true) || value.equals("false", ignoreCase = true)) {
                "Extra ${index + 1} must be true or false"
            }
            value.lowercase(Locale.ROOT)
        }
        BroadcastExtraType.Int -> {
            require(value.toIntOrNull() != null) { "Extra ${index + 1} must be an integer" }
            value
        }
        BroadcastExtraType.Long -> {
            require(value.toLongOrNull() != null) { "Extra ${index + 1} must be a long integer" }
            value
        }
        BroadcastExtraType.Float -> {
            require(value.toFloatOrNull()?.isFinite() == true) { "Extra ${index + 1} must be a finite number" }
            value
        }
        BroadcastExtraType.StringArray -> {
            require(value.isNotEmpty() && value.split(',').all(String::isNotBlank)) {
                "Extra ${index + 1} must contain one or more comma-separated strings"
            }
            extra.value
        }
        BroadcastExtraType.IntArray -> {
            val items = value.split(',')
            require(items.isNotEmpty() && items.all { it.trim().toIntOrNull() != null }) {
                "Extra ${index + 1} must contain comma-separated integers"
            }
            items.joinToString(",") { it.trim() }
        }
        BroadcastExtraType.Null -> ""
    }
}

private fun shellQuote(value: String): String = "'${value.replace("'", "'\\''")}'"
