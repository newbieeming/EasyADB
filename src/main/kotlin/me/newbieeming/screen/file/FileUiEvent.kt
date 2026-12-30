package me.newbieeming.screen.file

import me.newbieeming.ddmlib.DeviceFileEntry

sealed class FileUiEvent {
    // 导航相关事件
    sealed class Navigation : FileUiEvent() {
        data object Refresh : Navigation()
        data object GoBack : Navigation()
        data object GoForward : Navigation()
        data class NavigateToPath(val path: String) : Navigation()
        data class OpenPath(val path: String) : Navigation()
        data object JumpToClipboardPath : Navigation()
        data class NavigateToFavorite(val favoritePath: String) : Navigation()
    }

    // 文件操作相关事件
    sealed class FileOperation {
        data object Imported : FileOperation()
        data class UploadFiles(val files: List<String>) : FileOperation()
        data class DownloadFiles(val files: List<DeviceFileEntry>) : FileOperation()
        data class DeleteFiles(val files: List<DeviceFileEntry>) : FileOperation()
        data class CreateFolder(val folderName: String) : FileOperation()
        data class CreateFile(val fileName: String) : FileOperation()
        data class RenameFile(val oldPath: String, val newName: String) : FileOperation()
    }

    // 拖拽相关事件
    sealed class Drag : FileUiEvent() {
        data object StartDrag : Drag()
        data object DragEnd : Drag()
    }

    // 权限模式相关事件
    sealed class Privilege : FileUiEvent() {
        data object RestartAdbRoot : Privilege()
        data object EnableSuMode : Privilege()
        data object DisableSuMode : Privilege()
    }

    // 收藏夹相关事件
    sealed class Favorites : FileUiEvent() {
        data class ToggleFavorite(val filePath: String) : Favorites()
        data class SetFavorites(val filePaths: Set<String>, val favorite: Boolean) : Favorites()
        data object RefreshFavorites : Favorites()
    }

    // UI交互相关事件
    sealed class UI : FileUiEvent() {
        data class Toast(val message: String) : UI()
        data class CopyPath(val path: String) : UI()
        data class UpdateFilter(val filter: String) : UI()
        data class SetViewMode(val mode: FileViewMode) : UI()
        data object ToggleSelectionMode : UI()
        data class EnterSelectionMode(val filePath: String) : UI()
        data class ToggleFileSelection(val filePath: String) : UI()
        data class SelectSingle(val filePath: String) : UI()
        data class ToggleItemSelection(val filePath: String) : UI()
        data class SelectRange(
            val targetPath: String,
            val visiblePaths: List<String>,
            val additive: Boolean = false
        ) : UI()
        data class MoveFocus(
            val targetPath: String,
            val extendRange: Boolean = false,
            val focusOnly: Boolean = false,
            val visiblePaths: List<String> = emptyList(),
            val additive: Boolean = false
        ) : UI()
        data object SelectAllFiles : UI()
        data object ClearSelection : UI()
    }
}
