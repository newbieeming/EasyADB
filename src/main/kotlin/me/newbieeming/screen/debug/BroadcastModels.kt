package me.newbieeming.screen.debug

import com.android.ddmlib.IDevice

enum class BroadcastExtraType(
    val option: String,
    val needsValue: Boolean = true
) {
    String("--es"),
    Boolean("--ez"),
    Int("--ei"),
    Long("--el"),
    Float("--ef"),
    StringArray("--esa"),
    IntArray("--eia"),
    Null("--esn", needsValue = false)
}

data class BroadcastExtra(
    val type: BroadcastExtraType = BroadcastExtraType.String,
    val key: String = "",
    val value: String = ""
)

data class BroadcastAdvancedOptions(
    val packageName: String = "",
    val component: String = "",
    val flags: String = "",
    val user: String = ""
)

data class BroadcastActionProfile(
    val action: String = "",
    val extras: List<BroadcastExtra> = emptyList(),
    val advanced: BroadcastAdvancedOptions = BroadcastAdvancedOptions(),
    val favorite: Boolean = false,
    val updatedAt: Long = 0L
)

data class ReceivedBroadcastItem(
    val signature: String,
    val timestamp: String,
    val action: String,
    val sender: String,
    val target: String,
    val flags: String,
    val extrasSummary: String,
    val hasExtras: Boolean,
    val raw: String
)

data class BroadcastCommandPreview(
    val command: String,
    val preview: String
)

internal data class BroadcastUiState(
    val device: IDevice? = null,
    val action: String = "",
    val extras: List<BroadcastExtra> = emptyList(),
    val advanced: BroadcastAdvancedOptions = BroadcastAdvancedOptions(),
    val favorite: Boolean = false,
    val profiles: List<BroadcastActionProfile> = emptyList(),
    val commandPreview: String? = null,
    val validationError: String? = null,
    val sending: Boolean = false,
    val sendResult: String? = null,
    val sendSucceeded: Boolean? = null,
    val listening: Boolean = false,
    val filterQuery: String = "",
    val received: List<ReceivedBroadcastItem> = emptyList(),
    val receiveError: String? = null
)
