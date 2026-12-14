package me.newbieeming.screen.home

import androidx.compose.ui.graphics.vector.ImageVector
import com.android.ddmlib.IDevice

data class HomeUiState(
    val device: IDevice? = null,
    val details: HomeDeviceDetails? = null,
    val wmSize: String? = null,
    val ipAddress: String? = null,
    val memory: String? = null,
    val batteryLevel: String? = null,
    val storage: HomeStorage? = null,
    val currentActivity: String? = null,
    val isWireless: Boolean = false,
    val pointerLocation: Boolean = false,
    val showTouches: Boolean = false,
    val keyEventList: List<Triple<String, ImageVector, Int>> = emptyList(),
    val actionList: List<HomeActionItem> = emptyList()
)

data class HomeStorage(val capacity: Long, val used: Long, val available: Long)

internal fun parseHomeStorage(output: String): HomeStorage? =
    output.lineSequence().mapNotNull { line ->
        val columns = line.trim().split(Regex("\\s+"))
        if (columns.size < 6 || !columns[4].endsWith('%')) return@mapNotNull null
        val sizes = columns.subList(1, 4).map { it.toLongOrNull()?.takeIf { size -> size in 0..Long.MAX_VALUE / 1024 } }
        val capacity = sizes[0]?.takeIf { it > 0 } ?: return@mapNotNull null
        val used = sizes[1]?.takeIf { it <= capacity } ?: return@mapNotNull null
        val available = sizes[2]?.takeIf { it <= capacity } ?: return@mapNotNull null
        HomeStorage(capacity * 1024, used * 1024, available * 1024)
    }.lastOrNull()

data class HomeDeviceDetails(
    val name: String?,
    val androidVersion: String?,
    val apiLevel: String?,
    val build: String?,
    val cpu: String?
)

data class HomeActionItem(
    val titleKey: String,
    val icon: ImageVector,
    val action: HomeAction,
    val needsConfirmation: Boolean = false,
    val confirmationMessageKey: String? = null
)
