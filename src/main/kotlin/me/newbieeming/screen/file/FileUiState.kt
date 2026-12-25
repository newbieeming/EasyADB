package me.newbieeming.screen.file

import me.newbieeming.ddmlib.DeviceFileEntry
import me.newbieeming.ddmlib.DevicePrivilegeStatus
import me.newbieeming.ddmlib.FilePrivilegeMode
import me.newbieeming.ddmlib.SuFlavor
import com.android.ddmlib.IDevice

data class FileUiState(
    val device: IDevice? = null,
    val parentPath: String = "/sdcard",
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val children: List<DeviceFileEntry> = emptyList(),
    val isLoading: Boolean = false,
    val listingError: String? = null,
    val isPermissionDenied: Boolean = false,
    val privilegeMode: FilePrivilegeMode = FilePrivilegeMode.Shell,
    val privilegeStatus: DevicePrivilegeStatus? = null,
    val isSwitchingPrivilege: Boolean = false,
    val isDragging: Boolean = false,  // 是否处于拖拽状态
    val uploadTipText: String = "", // 上传提示文本
    val toast: String = "",
    val filterStr: String = "",
    val favorites: List<String> = emptyList(), // 收藏夹列表
    val isSelectionMode: Boolean = false, // 是否为选中模式
    val selectedFilePaths: Set<String> = emptySet() // 选中的文件路径列表
) {
    val activeSuFlavor: SuFlavor?
        get() = if (privilegeMode == FilePrivilegeMode.Su) privilegeStatus?.suFlavor else null
}
