package me.newbieeming.screen.file

import androidx.lifecycle.viewModelScope
import com.android.ddmlib.IDevice
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.dialogs.FileKitMode
import io.github.vinceglb.filekit.dialogs.openDirectoryPicker
import io.github.vinceglb.filekit.dialogs.openFilePicker
import io.github.vinceglb.filekit.path
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.newbieeming.ddmlib.ClipboardUtil
import me.newbieeming.FILE_SPLIT
import me.newbieeming.base.BaseViewModel
import me.newbieeming.ddmlib.DeviceFileEntry
import me.newbieeming.ddmlib.DeviceOperate
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.ddmlib.DevicePathType
import me.newbieeming.ddmlib.Log
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.screen.tasks.AdbTasks

class FileViewModel internal constructor(
    private val selectedDevice: StateFlow<IDevice?>,
    private val readPathType: suspend (IDevice, String) -> DevicePathType = DeviceOperate::pathType,
    private val listDirectory: suspend (IDevice, String) -> List<DeviceFileEntry>
) : BaseViewModel<FileUiState>() {

    constructor() : this(DeviceManager.device, listDirectory = DeviceOperate::ls)

    companion object {
        private const val TAG = "FileViewModel"
        private const val FILTER_DEBOUNCE_DELAY = 300L // 防抖动延迟时间（毫秒）
    }

    override val _uiState: MutableStateFlow<FileUiState> =
        MutableStateFlow(
            FileUiState(
                uploadTipText = getString("file.upload.dragTip"),
                favorites = PreferencesUtil.getFavorites()
            )
        )

    // Holds the unfiltered entries for the device and path in the current UI state.
    private var directoryEntries: List<DeviceFileEntry> = emptyList()
    private var listingJob: Job? = null
    private var filterJob: Job? = null
    private var hasOpened = false

    init {
        viewModelScope.launch {
            selectedDevice.collect { device ->
                if (uiState.value.device !== device) {
                    filterJob?.cancel()
                    resetDirectory(uiState.value.parentPath, device)
                }
            }
        }
    }

    fun onPageOpened() {
        // The device observer loads the initial directory, including an empty one.
        if (hasOpened && listingJob?.isActive != true && isCurrentDirectory(uiState.value)) {
            refreshCurrentDirectory()
        }
        hasOpened = true
    }

    fun onEvent(event: FileUiEvent) {
        if (event is FileUiEvent.UI) {
            handleUIEvent(event)
            return
        }

        val directory = uiState.value
        viewModelScope.launch {
            when (event) {
                is FileUiEvent.Navigation -> if (isCurrentDirectory(directory)) {
                    handleNavigationEvent(event, directory)
                }
                is FileUiEvent.Drag -> handleDragEvent(event)
                is FileUiEvent.Favorites -> handleFavoritesEvent(event)
                is FileUiEvent.UI -> Unit
            }
        }
    }

    fun onFileOperation(event: FileUiEvent.FileOperation, directory: FileUiState) {
        val device = directory.device ?: return
        viewModelScope.launch {
            if (!isCurrentDirectory(directory)) {
                handleToast(getString("file.operation.contextChanged"))
                return@launch
            }

            try {
                handleFileOperationEvent(event, directory, device)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.e(TAG, "File operation failed", exception)
                if (isCurrentDirectory(directory)) {
                    handleToast(getString("file.operation.failed", exception.message.orEmpty()))
                }
            }
        }
    }

    private suspend fun handleNavigationEvent(event: FileUiEvent.Navigation, directory: FileUiState) {
        when (event) {
            is FileUiEvent.Navigation.Refresh -> refreshCurrentDirectory()
            is FileUiEvent.Navigation.NavigateToPath -> navigateToPath(event.path)
            is FileUiEvent.Navigation.OpenPath -> openPath(event.path, directory.device ?: return)
            is FileUiEvent.Navigation.JumpToClipboardPath -> handleJumpToClipboardPath(directory)
            is FileUiEvent.Navigation.NavigateToFavorite -> handleNavigateToFavorite(event.favoritePath, directory)
        }
    }

    private suspend fun handleFileOperationEvent(
        event: FileUiEvent.FileOperation,
        directory: FileUiState,
        device: IDevice
    ) {
        when (event) {
            is FileUiEvent.FileOperation.Imported -> handleImported(directory, device)
            is FileUiEvent.FileOperation.UploadFiles -> handleUploadFiles(event.files, directory, device)
            is FileUiEvent.FileOperation.DownloadFiles -> handleDownloadFiles(event.files, directory, device)
            is FileUiEvent.FileOperation.DeleteFiles -> handleDeleteFiles(event.files, directory, device)
            is FileUiEvent.FileOperation.CreateFolder -> handleCreateFolder(event.folderName, directory, device)
            is FileUiEvent.FileOperation.CreateFile -> handleCreateFile(event.fileName, directory, device)
            is FileUiEvent.FileOperation.RenameFile -> handleRenameFile(event.oldPath, event.newName, directory, device)
        }
    }

    private fun handleDragEvent(event: FileUiEvent.Drag) {
        when (event) {
            is FileUiEvent.Drag.StartDrag -> handleStartDrag()
            is FileUiEvent.Drag.DragEnd -> handleDragEnd()
        }
    }

    private fun handleFavoritesEvent(event: FileUiEvent.Favorites) {
        when (event) {
            is FileUiEvent.Favorites.ToggleFavorite -> handleToggleFavorite(event.filePath)
            is FileUiEvent.Favorites.SetFavorites -> handleSetFavorites(event.filePaths, event.favorite)
            is FileUiEvent.Favorites.RefreshFavorites -> handleRefreshFavorites()
        }
    }

    private fun handleUIEvent(event: FileUiEvent.UI) {
        when (event) {
            is FileUiEvent.UI.Toast -> handleToast(event.message)
            is FileUiEvent.UI.CopyPath -> {
                try {
                    ClipboardUtil.setSysClipboardText(event.path)
                    handleToast(getString("file.copyPath.success"))
                } catch (exception: IllegalStateException) {
                    Log.e(TAG, "Could not copy path to clipboard", exception)
                    handleToast(getString("file.copyPath.failed"))
                }
            }
            is FileUiEvent.UI.UpdateFilter -> handleUpdateFilterWithDebounce(event.filter)
            is FileUiEvent.UI.ToggleSelectionMode -> toggleSelectionMode()
            is FileUiEvent.UI.EnterSelectionMode -> enterSelectionMode(event.filePath)
            is FileUiEvent.UI.ToggleFileSelection -> toggleFileSelection(event.filePath)
            is FileUiEvent.UI.SelectAllFiles -> selectAllFiles()
        }
    }

    fun calculatePath(parentPath: String, fileName: String): String {
        return if (parentPath.endsWith(FILE_SPLIT)) {
            parentPath + fileName
        } else {
            "$parentPath$FILE_SPLIT$fileName"
        }
    }

    private fun isCurrentDirectory(directory: FileUiState): Boolean =
        directory.device != null && directory.device === selectedDevice.value &&
            directory.device === uiState.value.device && directory.parentPath == uiState.value.parentPath

    internal fun openPath(path: String, expectedDevice: IDevice) {
        val directory = uiState.value
        if (directory.device !== expectedDevice || !isCurrentDirectory(directory)) return
        if (!path.startsWith('/') || '\u0000' in path) {
            handleToast(getString("file.pathUnavailable", path))
            return
        }
        refreshCurrentDirectory(path.trimEnd('/').ifEmpty { "/" })
    }

    private fun refreshCurrentDirectory(pathToResolve: String? = null) {
        listingJob?.cancel()
        val origin = uiState.value
        val device = origin.device ?: return
        _uiState.update { it.copy(isLoading = true, listingError = if (pathToResolve == null) null else it.listingError) }
        listingJob = viewModelScope.launch {
            var directory = origin
            var resolving = pathToResolve != null
            try {
                if (pathToResolve != null) {
                    val type = readPathType(device, pathToResolve)
                    ensureActive()
                    if (!isCurrentDirectory(origin)) return@launch
                    val destination = when (type) {
                        DevicePathType.Directory -> pathToResolve
                        DevicePathType.File -> parentDirectory(pathToResolve)
                        DevicePathType.Missing -> {
                            _uiState.update {
                                it.copy(isLoading = false, toast = getString("file.pathUnavailable", pathToResolve))
                            }
                            return@launch
                        }
                    }
                    filterJob?.cancel()
                    setDirectory(destination, device, loading = true)
                    directory = uiState.value
                    resolving = false
                }
                val entries = listDirectory(device, directory.parentPath)
                ensureActive()
                if (isCurrentDirectory(directory)) {
                    directoryEntries = entries
                    publishEntries(uiState.value.filterStr)
                    _uiState.update { it.copy(isLoading = false) }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                // DDMLib can report a cancelled shell read as a TimeoutException.
                ensureActive()
                if (isCurrentDirectory(directory)) {
                    val path = if (resolving) pathToResolve.orEmpty() else directory.parentPath
                    Log.e(TAG, "Could not open $path", exception)
                    val message = getString("file.list.failed", exception.message.orEmpty())
                    _uiState.update {
                        it.copy(isLoading = false, listingError = if (resolving) it.listingError else message, toast = message)
                    }
                }
            }
        }
    }

    private fun resetDirectory(path: String, device: IDevice?) {
        setDirectory(path, device, loading = false)
        refreshCurrentDirectory()
    }

    private fun setDirectory(path: String, device: IDevice?, loading: Boolean) {
        directoryEntries = emptyList()
        _uiState.update {
            it.copy(
                device = device,
                parentPath = path,
                children = emptyList(),
                isLoading = loading,
                listingError = null,
                filterStr = "",
                isDragging = false,
                isSelectionMode = false,
                selectedFilePaths = emptySet()
            )
        }
    }

    private fun navigateToPath(path: String) {
        filterJob?.cancel()
        resetDirectory(path, uiState.value.device)
    }

    private fun handleUpdateFilterWithDebounce(filter: String) {
        _uiState.update { it.copy(filterStr = filter) }
        val directory = uiState.value
        filterJob?.cancel()
        filterJob = viewModelScope.launch {
            delay(FILTER_DEBOUNCE_DELAY)
            if (isCurrentDirectory(directory)) publishEntries(filter)
        }
    }

    private fun publishEntries(filter: String) {
        val filteredEntries = if (filter.isBlank()) directoryEntries else {
            directoryEntries.filter { it.name.contains(filter, ignoreCase = true) }
        }
        _uiState.update { state ->
            state.copy(
                children = filteredEntries,
                selectedFilePaths = state.selectedFilePaths.intersect(
                    filteredEntries.map { it.absolutePath }.toSet()
                )
            )
        }
    }

    // 拖拽事件处理方法
    private fun handleStartDrag() {
        _uiState.value = _uiState.value.copy(
            isDragging = true
        )
    }

    private fun handleDragEnd() {
        _uiState.value = _uiState.value.copy(
            isDragging = false
        )
    }

    private fun toggleSelectionMode() {
        _uiState.update {
            it.copy(
                isSelectionMode = !it.isSelectionMode,
                selectedFilePaths = emptySet()
            )
        }
    }

    private fun toggleFileSelection(filePath: String) {
        if (!uiState.value.isSelectionMode) return

        _uiState.update {
            val selectedPaths = it.selectedFilePaths
            it.copy(
                selectedFilePaths = if (filePath in selectedPaths) {
                    selectedPaths - filePath
                } else {
                    selectedPaths + filePath
                }
            )
        }
    }

    private fun enterSelectionMode(filePath: String) {
        _uiState.update {
            it.copy(
                isSelectionMode = true,
                selectedFilePaths = setOf(filePath)
            )
        }
    }

    private fun selectAllFiles() {
        _uiState.update {
            if (it.children.isEmpty()) {
                it
            } else {
                it.copy(
                    isSelectionMode = true,
                    selectedFilePaths = it.children.mapTo(mutableSetOf()) { file -> file.absolutePath }
                )
            }
        }
    }

    private suspend fun handleUploadFiles(files: List<String>, directory: FileUiState, device: IDevice) {
        if (files.isEmpty()) return
        val task = AdbTasks.upload(device, files, directory.parentPath)
        handleToast(getString("tasks.added"))
        task.join()
        if (isCurrentDirectory(directory)) refreshCurrentDirectory()
    }

    private suspend fun handleDownloadFiles(
        files: List<DeviceFileEntry>,
        directory: FileUiState,
        device: IDevice
    ) {
        if (files.isEmpty()) return
        val localPath = FileKit.openDirectoryPicker(getString("file.saveTo"))?.path ?: return
        if (!isCurrentDirectory(directory)) {
            handleToast(getString("file.operation.contextChanged"))
            return
        }
        AdbTasks.download(device, files, localPath)
        handleToast(getString("tasks.added"))
    }

    private suspend fun handleDeleteFiles(
        files: List<DeviceFileEntry>,
        directory: FileUiState,
        device: IDevice
    ) {
        if (files.isEmpty()) return
        DeviceOperate.rm(device, files.map { it.absolutePath })
        if (isCurrentDirectory(directory)) {
            _uiState.update { it.copy(isSelectionMode = false, selectedFilePaths = emptySet()) }
            refreshCurrentDirectory()
        }
    }

    private suspend fun handleImported(directory: FileUiState, device: IDevice) {
        val files = FileKit.openFilePicker(mode = FileKitMode.Multiple()) ?: return
        if (!isCurrentDirectory(directory)) {
            handleToast(getString("file.operation.contextChanged"))
            return
        }
        handleUploadFiles(files.map { it.path }, directory, device)
    }

    private fun isValidName(name: String): Boolean =
        name.isNotBlank() && name != "." && name != ".." && '/' !in name && '\u0000' !in name

    private suspend fun handleCreateFolder(folderName: String, directory: FileUiState, device: IDevice) {
        if (!isValidName(folderName)) {
            handleToast(getString("file.operation.invalidName"))
            return
        }

        val path = calculatePath(directory.parentPath, folderName)
        DeviceOperate.mkdir(device, path, 755)
        if (isCurrentDirectory(directory)) {
            handleToast(getString("file.create.folder.success", folderName))
            refreshCurrentDirectory()
        }
    }

    private suspend fun handleCreateFile(fileName: String, directory: FileUiState, device: IDevice) {
        if (!isValidName(fileName)) {
            handleToast(getString("file.operation.invalidName"))
            return
        }

        val path = calculatePath(directory.parentPath, fileName)
        DeviceOperate.touch(device, path)
        if (isCurrentDirectory(directory)) {
            handleToast(getString("file.create.file.success", fileName))
            refreshCurrentDirectory()
        }
    }

    private suspend fun handleRenameFile(oldPath: String, newName: String, directory: FileUiState, device: IDevice) {
        if (!isValidName(newName)) {
            handleToast(getString("file.operation.invalidName"))
            return
        }

        val parentPath = oldPath.substringBeforeLast(FILE_SPLIT).ifEmpty { FILE_SPLIT }
        DeviceOperate.mv(device, oldPath, calculatePath(parentPath, newName))
        if (isCurrentDirectory(directory)) {
            handleToast(getString("file.rename.success"))
            refreshCurrentDirectory()
        }
    }

    private fun handleToast(message: String) {
        _uiState.update { it.copy(toast = message) }
    }

    private suspend fun handleJumpToClipboardPath(directory: FileUiState) {
        val device = directory.device ?: return
        try {
            val clipboardText = withContext(Dispatchers.IO) { ClipboardUtil.getSysClipboardText() }
            if (!isCurrentDirectory(directory)) return
            if (clipboardText.isNullOrBlank()) {
                handleToast(getString("file.jumpToClipboard.emptyClipboard"))
                return
            }

            val path = clipboardText
            if (!path.startsWith(FILE_SPLIT)) {
                handleToast(getString("file.jumpToClipboard.invalidPath"))
                return
            }

            val fileEntry = getFileEntry(device, path)
            if (!isCurrentDirectory(directory)) return
            if (fileEntry == null) {
                handleToast(getString("file.jumpToClipboard.pathNotExist"))
                return
            }
            navigateToPath(if (fileEntry.isDirectory) path else parentPathOf(path))
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.e(TAG, "Error jumping to clipboard path", exception)
            if (isCurrentDirectory(directory)) handleToast(getString("file.jumpToClipboard.invalidPath"))
        }
    }

    private suspend fun getFileEntry(device: IDevice, path: String): DeviceFileEntry? {
        val fileName = path.substringAfterLast(FILE_SPLIT)
        return DeviceOperate.ls(device, parentPathOf(path)).find { it.name == fileName }
    }

    private fun parentPathOf(path: String) = path.substringBeforeLast(FILE_SPLIT).ifEmpty { FILE_SPLIT }

    // 收藏夹相关处理方法
    private fun handleToggleFavorite(filePath: String) {
        val currentFavorites = _uiState.value.favorites
        val updatedFavorites = if (PreferencesUtil.isFavorite(filePath)) {
            PreferencesUtil.removeFavorite(filePath)
            currentFavorites - filePath
        } else {
            PreferencesUtil.addFavorite(filePath)
            currentFavorites + filePath
        }

        _uiState.value = _uiState.value.copy(favorites = updatedFavorites)
    }

    private fun handleSetFavorites(filePaths: Set<String>, favorite: Boolean) {
        if (filePaths.isEmpty()) return

        val updatedFavorites = _uiState.value.favorites.toMutableSet().apply {
            if (favorite) addAll(filePaths) else removeAll(filePaths)
        }.toList()
        PreferencesUtil.setFavorites(updatedFavorites)
        _uiState.value = _uiState.value.copy(favorites = updatedFavorites)
    }

    private fun handleRefreshFavorites() {
        val favorites = PreferencesUtil.getFavorites()
        _uiState.value = _uiState.value.copy(favorites = favorites)
    }

    private suspend fun handleNavigateToFavorite(favoritePath: String, directory: FileUiState) {
        val device = directory.device ?: return
        try {
            val fileEntry = getFileEntry(device, favoritePath)
            if (!isCurrentDirectory(directory)) return
            if (fileEntry == null) {
                handleToast(getString("favorites.pathNotExist", favoritePath))
                return
            }
            navigateToPath(if (fileEntry.isDirectory) favoritePath else parentPathOf(favoritePath))
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.e(TAG, "Error navigating to favorite: $favoritePath", exception)
            if (isCurrentDirectory(directory)) {
                handleToast(getString("favorites.navigationError", exception.message.orEmpty()))
            }
        }
    }
}
