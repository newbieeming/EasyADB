package me.newbieeming.screen.app

import com.android.ddmlib.IDevice
import me.newbieeming.ddmlib.ApkMetadata
import me.newbieeming.ddmlib.AppInfo
import me.newbieeming.ddmlib.ProcessInfo

data class AppUiState(
    val filter: String = "",
    val auto: Boolean = true,
    val third: Boolean = true,
    val mode: AppShowMode = AppShowMode.ProcessMode,
    val processList: List<ProcessInfo> = emptyList(),
    val appList: List<AppInfo> = emptyList(),
    val appMetadata: Map<AppInfo, ApkMetadata?> = emptyMap(),
    val appRevision: Long = 0,
    val device: IDevice? = null,
    val isRoot: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadingLabels: Boolean = false,
    val message: String = ""
)

sealed class AppShowMode {
    object AppMode : AppShowMode()
    object ProcessMode : AppShowMode()
}
