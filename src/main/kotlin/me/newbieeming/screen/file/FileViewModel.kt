package me.newbieeming.screen.file

import androidx.lifecycle.viewModelScope
import com.android.ddmlib.IDevice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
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
import me.newbieeming.ddmlib.DevicePrivilegeStatus
import me.newbieeming.ddmlib.DeviceRootAccess
import me.newbieeming.ddmlib.FilePrivilegeMode
import me.newbieeming.ddmlib.Log
import me.newbieeming.ddmlib.SuFlavor
import me.newbieeming.util.NativeFileDialog
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.screen.tasks.AdbTasks

class FileViewModel internal constructor(
    private val selectedDevice: StateFlow<IDevice?>,
    private val readPathType: suspend (IDevice, String) -> DevicePathType = DeviceOperate::pathType,
    private val readPathTypeWithPrivilege: (suspend (IDevice, String, SuFlavor?) -> DevicePathType)? = null,
    private val listDirectoryWithPrivilege: (suspend (IDevice, String, SuFlavor?) -> List<DeviceFileEntry>)? = null,
    private val probePrivilege: suspend (IDevice) -> DevicePrivilegeStatus? = { device ->
        try {
            DeviceRootAccess.probePrivilegeStatus(device)
        } catch (exception: CancellationException) {
            throw exception
        } catch (_: Exception) {
            null
        }
    },
    private val restartAdbRoot: suspend (IDevice) -> Boolean = { device ->
        val executable = checkNotNull(DeviceManager.adbExecutablePath.value) { "ADB is not configured" }
        DeviceRootAccess.restartAdbAsRoot(device, executable)
    },
    private val rootPollIntervalMs: Long = 300L,
    private val rootWaitAttempts: Int = 34,
    private val readViewMode: () -> FileViewMode = PreferencesUtil::getFileViewMode,
    private val saveViewMode: (FileViewMode) -> Unit = PreferencesUtil::setFileViewMode,
    private val pickDownloadDirectory: suspend (String) -> String? = { title ->
        NativeFileDialog.pickDirectory(title = title)?.absolutePath
    },
    private val enqueueDownload: (IDevice, List<DeviceFileEntry>, String, SuFlavor?) -> Unit = { device, files, localPath, suFlavor ->
        AdbTasks.download(device, files, localPath, suFlavor)
    },
    private val listDirectory: suspend (IDevice, String) -> List<DeviceFileEntry>
) : BaseViewModel<FileUiState>() {

    constructor() : this(
        selectedDevice = DeviceManager.device,
        readPathType = DeviceOperate::pathType,
        readPathTypeWithPrivilege = DeviceRootAccess::pathType,
        listDirectoryWithPrivilege = DeviceRootAccess::ls,
        listDirectory = DeviceOperate::ls
    )

    companion object {
        private const val TAG = "FileViewModel"
        private const val FILTER_DEBOUNCE_DELAY = 300L // 防抖动延迟时间（毫秒）
        private const val PERMISSION_DENIED_FALLBACK = "Permission denied"
    }

    override val _uiState: MutableStateFlow<FileUiState> =
        MutableStateFlow(
            FileUiState(
                uploadTipText = getString("file.upload.dragTip"),
                favorites = PreferencesUtil.getFavorites(),
                viewMode = readViewMode()
            )
        )

    // 保存当前设备与目录的未筛选条目列表
    private var directoryEntries: List<DeviceFileEntry> = emptyList()
    private var listingJob: Job? = null
    private var filterJob: Job? = null
    private var privilegeJob: Job? = null
    private var hasOpened = false
    private var explicitSelectionMode = false
    private val navigationHistory = FileNavigationHistory()
    // 权限不足时记录待提权后解析类型的目标路径
    private var pendingPathResolution: String? = null

    init {
        viewModelScope.launch {
            selectedDevice.collect { device ->
                if (uiState.value.device !== device) {
                    val sameSerialSwitchingRoot = uiState.value.isSwitchingPrivilege &&
                        device != null &&
                        uiState.value.device?.serialNumber == device.serialNumber
                    filterJob?.cancel()
                    if (!sameSerialSwitchingRoot) {
                        navigationHistory.clear()
                        pendingPathResolution = null
                        privilegeJob?.cancel()
                        _uiState.update {
                            it.copy(
                                privilegeMode = FilePrivilegeMode.Shell,
                                privilegeStatus = null,
                                isPermissionDenied = false,
                                isSwitchingPrivilege = false,
                                canGoBack = navigationHistory.canGoBack(),
                                canGoForward = navigationHistory.canGoForward()
                            )
                        }
                    }
                    resetDirectory(uiState.value.parentPath, device)
                    if (device != null && !sameSerialSwitchingRoot) {
                        refreshPrivilegeStatus(device)
                    }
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
                is FileUiEvent.Privilege -> handlePrivilegeEvent(event, directory)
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
            is FileUiEvent.Navigation.GoBack -> navigateBack()
            is FileUiEvent.Navigation.GoForward -> navigateForward()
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
            is FileUiEvent.UI.SetViewMode -> setViewMode(event.mode)
            is FileUiEvent.UI.ToggleSelectionMode -> toggleSelectionMode()
            is FileUiEvent.UI.EnterSelectionMode -> enterSelectionMode(event.filePath)
            is FileUiEvent.UI.ToggleFileSelection -> toggleFileSelection(event.filePath)
            is FileUiEvent.UI.SelectSingle -> selectSingle(event.filePath)
            is FileUiEvent.UI.ToggleItemSelection -> toggleItemSelection(event.filePath)
            is FileUiEvent.UI.SelectRange -> selectRange(event.targetPath, event.visiblePaths, event.additive)
            is FileUiEvent.UI.MoveFocus -> moveFocus(
                targetPath = event.targetPath,
                extendRange = event.extendRange,
                focusOnly = event.focusOnly,
                visiblePaths = event.visiblePaths,
                additive = event.additive
            )
            is FileUiEvent.UI.SelectAllFiles -> selectAllFiles()
            is FileUiEvent.UI.ClearSelection -> clearSelection()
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

    internal fun openPath(path: String, expectedDevice: IDevice, isDirectory: Boolean = false) {
        val directory = uiState.value
        if (directory.device !== expectedDevice || !isCurrentDirectory(directory)) return
        if (!path.startsWith('/') || '\u0000' in path) {
            handleToast(getString("file.pathUnavailable", path))
            return
        }
        val normalizedPath = path.trimEnd('/').ifEmpty { "/" }
        if (isDirectory) navigateToPath(normalizedPath)
        else refreshCurrentDirectory(normalizedPath)
    }

    private suspend fun resolvePathType(device: IDevice, path: String, suFlavor: SuFlavor?): DevicePathType =
        readPathTypeWithPrivilege?.invoke(device, path, suFlavor) ?: readPathType(device, path)

    private suspend fun resolveDirectory(device: IDevice, path: String, suFlavor: SuFlavor?): List<DeviceFileEntry> =
        listDirectoryWithPrivilege?.invoke(device, path, suFlavor) ?: listDirectory(device, path)

    private fun refreshPrivilegeStatus(device: IDevice) {
        privilegeJob?.cancel()
        privilegeJob = viewModelScope.launch {
            val status = probePrivilege(device)
            ensureActive()
            if (uiState.value.device !== device || status == null) return@launch
            _uiState.update { state ->
                val mode = when {
                    status.isAdbRoot -> FilePrivilegeMode.AdbRoot
                    state.privilegeMode == FilePrivilegeMode.Su && status.canUseSu -> FilePrivilegeMode.Su
                    else -> FilePrivilegeMode.Shell
                }
                state.copy(privilegeStatus = status, privilegeMode = mode)
            }
        }
    }

    private fun handlePrivilegeEvent(event: FileUiEvent.Privilege, directory: FileUiState) {
        when (event) {
            is FileUiEvent.Privilege.RestartAdbRoot -> {
                privilegeJob?.cancel()
                privilegeJob = viewModelScope.launch { handleRestartAdbRoot(directory) }
            }
            is FileUiEvent.Privilege.EnableSuMode -> {
                privilegeJob?.cancel()
                privilegeJob = viewModelScope.launch { handleEnableSuMode(directory) }
            }
            is FileUiEvent.Privilege.DisableSuMode -> {
                if (uiState.value.device !== directory.device) return
                filterJob?.cancel()
                directoryEntries = emptyList()
                explicitSelectionMode = false
                _uiState.update {
                    it.withSelection(FileSelectionLogic.clearSelection()).copy(
                        children = emptyList(),
                        privilegeMode = if (it.privilegeStatus?.isAdbRoot == true) {
                            FilePrivilegeMode.AdbRoot
                        } else {
                            FilePrivilegeMode.Shell
                        }
                    )
                }
                refreshCurrentDirectory()
            }
        }
    }

    private suspend fun handleEnableSuMode(directory: FileUiState) {
        val device = directory.device ?: return
        val status = uiState.value.privilegeStatus ?: probePrivilege(device)
        currentCoroutineContext().ensureActive()
        if (uiState.value.device !== device) return
        if (status?.isAdbRoot == true) {
            explicitSelectionMode = false
            _uiState.update {
                it.withSelection(FileSelectionLogic.clearSelection()).copy(
                    privilegeStatus = status,
                    privilegeMode = FilePrivilegeMode.AdbRoot,
                    isPermissionDenied = false
                )
            }
            refreshCurrentDirectory()
            return
        }
        if (status == null || !status.canUseSu) {
            _uiState.update {
                it.copy(
                    privilegeStatus = status ?: it.privilegeStatus,
                    toast = getString("file.root.suUnavailable")
                )
            }
            return
        }
        explicitSelectionMode = false
        _uiState.update {
            it.withSelection(FileSelectionLogic.clearSelection()).copy(
                privilegeStatus = status,
                privilegeMode = FilePrivilegeMode.Su,
                isPermissionDenied = false
            )
        }
        refreshCurrentDirectory()
    }

    private suspend fun handleRestartAdbRoot(directory: FileUiState) {
        val device = directory.device ?: return
        if (uiState.value.isSwitchingPrivilege) return
        _uiState.update { it.copy(isSwitchingPrivilege = true) }
        try {
            val alreadyRoot = restartAdbRoot(device)
            if (alreadyRoot) {
                val status = probePrivilege(device)
                currentCoroutineContext().ensureActive()
                if (uiState.value.device?.serialNumber == device.serialNumber) {
                    explicitSelectionMode = false
                    _uiState.update {
                        it.withSelection(FileSelectionLogic.clearSelection()).copy(
                            isSwitchingPrivilege = false,
                            privilegeMode = FilePrivilegeMode.AdbRoot,
                            privilegeStatus = status ?: it.privilegeStatus?.copy(isAdbRoot = true),
                            isPermissionDenied = false,
                            toast = getString("file.root.alreadyRoot")
                        )
                    }
                    refreshCurrentDirectory()
                }
                return
            }

            var activeDevice: IDevice? = null
            var rootStatus: DevicePrivilegeStatus? = null
            for (attempt in 0 until rootWaitAttempts) {
                delay(rootPollIntervalMs)
                val candidate = selectedDevice.value
                if (candidate != null && candidate.serialNumber == device.serialNumber && candidate.isOnline) {
                    val status = probePrivilege(candidate)
                    if (status?.isAdbRoot == true) {
                        activeDevice = candidate
                        rootStatus = status
                        break
                    }
                }
            }
            currentCoroutineContext().ensureActive()
            val current = selectedDevice.value
            if (activeDevice != null && rootStatus != null && current === activeDevice) {
                explicitSelectionMode = false
                _uiState.update {
                    it.withSelection(FileSelectionLogic.clearSelection()).copy(
                        device = activeDevice,
                        isSwitchingPrivilege = false,
                        privilegeMode = FilePrivilegeMode.AdbRoot,
                        privilegeStatus = rootStatus,
                        isPermissionDenied = false,
                        toast = getString("file.root.adbRootSuccess")
                    )
                }
                refreshCurrentDirectory()
            } else if (uiState.value.device?.serialNumber == device.serialNumber) {
                _uiState.update {
                    it.copy(
                        isSwitchingPrivilege = false,
                        toast = getString("file.root.adbRootTimeout")
                    )
                }
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.e(TAG, "Failed to restart adbd as root", exception)
            if (uiState.value.device?.serialNumber == device.serialNumber) {
                _uiState.update {
                    it.copy(
                        isSwitchingPrivilege = false,
                        toast = getString("file.root.adbRootFailed", exception.message.orEmpty())
                    )
                }
            }
        }
    }

    private fun refreshCurrentDirectory(
        pathToResolve: String? = null,
        missingMessage: (String) -> String = { getString("file.pathUnavailable", it) }
    ) {
        listingJob?.cancel()
        val origin = uiState.value
        val device = origin.device ?: return
        val suFlavor = origin.activeSuFlavor
        val targetToResolve = pathToResolve ?: pendingPathResolution?.takeIf { it == origin.parentPath }
        _uiState.update {
            it.copy(
                isLoading = true,
                listingError = if (targetToResolve == null) null else it.listingError,
                isPermissionDenied = if (targetToResolve == null) false else it.isPermissionDenied
            )
        }
        listingJob = viewModelScope.launch {
            var directory = origin
            var resolving = targetToResolve != null
            try {
                if (targetToResolve != null) {
                    val type = resolvePathType(device, targetToResolve, suFlavor)
                    ensureActive()
                    if (!isCurrentDirectory(origin)) return@launch
                    val destination = when (type) {
                        DevicePathType.Directory -> {
                            pendingPathResolution = null
                            targetToResolve
                        }
                        DevicePathType.File -> {
                            pendingPathResolution = null
                            parentDirectory(targetToResolve)
                        }
                        DevicePathType.PermissionDenied -> {
                            enterPermissionDeniedTarget(
                                origin = origin,
                                targetPath = targetToResolve,
                                device = device,
                                errorMessage = getString("file.list.failed", PERMISSION_DENIED_FALLBACK)
                            )
                            return@launch
                        }
                        DevicePathType.Missing -> {
                            pendingPathResolution = null
                            val message = missingMessage(targetToResolve)
                            _uiState.update { state ->
                                if (pathToResolve != null) {
                                    state.copy(isLoading = false, toast = message)
                                } else {
                                    state.copy(
                                        isLoading = false,
                                        isPermissionDenied = false,
                                        listingError = message,
                                        toast = message
                                    )
                                }
                            }
                            return@launch
                        }
                    }
                    filterJob?.cancel()
                    navigationHistory.record(origin.parentPath, destination)
                    setDirectory(destination, device, loading = true)
                    directory = uiState.value
                    resolving = false
                }
                val entries = resolveDirectory(device, directory.parentPath, directory.activeSuFlavor)
                ensureActive()
                if (isCurrentDirectory(directory)) {
                    directoryEntries = entries
                    publishEntries(uiState.value.filterStr)
                    _uiState.update { it.copy(isLoading = false, isPermissionDenied = false) }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                // DDMLib can report a cancelled shell read as a TimeoutException.
                ensureActive()
                if (isCurrentDirectory(directory)) {
                    val denied = DeviceRootAccess.isPermissionDeniedError(exception.message)
                    if (resolving && denied && targetToResolve != null) {
                        enterPermissionDeniedTarget(
                            origin = origin,
                            targetPath = targetToResolve,
                            device = device,
                            errorMessage = getString("file.list.failed", exception.message.orEmpty())
                        )
                        return@launch
                    }
                    val path = if (resolving) targetToResolve.orEmpty() else directory.parentPath
                    Log.e(TAG, "Could not open $path", exception)
                    val message = getString("file.list.failed", exception.message.orEmpty())
                    if (!resolving && denied) {
                        directoryEntries = emptyList()
                        explicitSelectionMode = false
                    }
                    _uiState.update { state ->
                        val base = if (!resolving && denied) {
                            state.withSelection(FileSelectionLogic.clearSelection()).copy(children = emptyList())
                        } else {
                            state
                        }
                        base.copy(
                            isLoading = false,
                            listingError = if (resolving) state.listingError else message,
                            isPermissionDenied = if (resolving) state.isPermissionDenied else denied,
                            toast = message
                        )
                    }
                    if (!resolving && denied && uiState.value.privilegeStatus == null) {
                        refreshPrivilegeStatus(device)
                    }
                }
            }
        }
    }

    /**
     * 直接切换到受限目标路径的提权引导页，提权后再重新解析目标类型并打开
     *
     * @param origin 发起跳转前的目录状态
     * @param targetPath 待提权后解析的目标路径
     * @param device 当前设备
     * @param errorMessage 权限错误提示文本
     */
    private fun enterPermissionDeniedTarget(
        origin: FileUiState,
        targetPath: String,
        device: IDevice,
        errorMessage: String
    ) {
        filterJob?.cancel()
        pendingPathResolution = targetPath
        navigationHistory.record(origin.parentPath, targetPath)
        directoryEntries = emptyList()
        explicitSelectionMode = false
        _uiState.update {
            it.withSelection(FileSelectionLogic.clearSelection()).copy(
                device = device,
                parentPath = targetPath,
                children = emptyList(),
                isLoading = false,
                listingError = errorMessage,
                isPermissionDenied = true,
                filterStr = "",
                isDragging = false,
                canGoBack = navigationHistory.canGoBack(),
                canGoForward = navigationHistory.canGoForward(),
                toast = ""
            )
        }
        if (uiState.value.privilegeStatus == null) {
            refreshPrivilegeStatus(device)
        }
    }

    private fun resetDirectory(path: String, device: IDevice?) {
        setDirectory(path, device, loading = false)
        refreshCurrentDirectory()
    }

    private fun setDirectory(path: String, device: IDevice?, loading: Boolean) {
        if (path != pendingPathResolution) pendingPathResolution = null
        directoryEntries = emptyList()
        explicitSelectionMode = false
        _uiState.update {
            it.withSelection(FileSelectionLogic.clearSelection()).copy(
                device = device,
                parentPath = path,
                children = emptyList(),
                isLoading = loading,
                listingError = null,
                isPermissionDenied = false,
                filterStr = "",
                isDragging = false,
                canGoBack = navigationHistory.canGoBack(),
                canGoForward = navigationHistory.canGoForward()
            )
        }
    }

    private fun navigateToPath(path: String, recordHistory: Boolean = true) {
        val destination = path.trimEnd('/').ifEmpty { "/" }
        if (recordHistory) navigationHistory.record(uiState.value.parentPath, destination)
        filterJob?.cancel()
        resetDirectory(destination, uiState.value.device)
    }

    private fun navigateBack() {
        val destination = navigationHistory.goBack(uiState.value.parentPath) ?: return
        navigateToPath(destination, recordHistory = false)
    }

    private fun navigateForward() {
        val destination = navigationHistory.goForward(uiState.value.parentPath) ?: return
        navigateToPath(destination, recordHistory = false)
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
        val visiblePaths = filteredEntries.map { it.absolutePath }
        _uiState.update { state ->
            val reconciled = FileSelectionLogic.reconcileVisible(
                current = state.selectionSnapshot(),
                visiblePaths = visiblePaths,
                preserveEmptySelectionMode = explicitSelectionMode
            )
            state.withSelection(reconciled).copy(children = filteredEntries)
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

    private fun setViewMode(mode: FileViewMode) {
        if (_uiState.value.viewMode == mode) return
        saveViewMode(mode)
        _uiState.update { it.copy(viewMode = mode) }
    }

    private fun toggleSelectionMode() {
        _uiState.update { state ->
            if (state.isSelectionMode) {
                explicitSelectionMode = false
                state.withSelection(FileSelectionLogic.clearSelection())
            } else {
                explicitSelectionMode = true
                state.copy(isSelectionMode = true)
            }
        }
    }

    private fun toggleFileSelection(filePath: String) {
        if (!uiState.value.isSelectionMode) return
        toggleItemSelection(filePath)
    }

    private fun enterSelectionMode(filePath: String) {
        explicitSelectionMode = true
        _uiState.update { state ->
            state.withSelection(
                FileSelectionSnapshot(
                    selectedPaths = setOf(filePath),
                    anchorPath = filePath,
                    focusedPath = filePath,
                    isSelectionMode = true
                )
            )
        }
    }

    private fun selectSingle(filePath: String) {
        explicitSelectionMode = false
        _uiState.update { state ->
            state.withSelection(FileSelectionLogic.selectSingle(filePath))
        }
    }

    private fun toggleItemSelection(filePath: String) {
        _uiState.update { state ->
            val updated = FileSelectionLogic.toggleSelection(
                current = state.selectionSnapshot(),
                path = filePath,
                preserveEmptySelectionMode = explicitSelectionMode
            )
            state.withSelection(updated)
        }
    }

    private fun selectRange(targetPath: String, visiblePaths: List<String>, additive: Boolean) {
        _uiState.update { state ->
            val paths = visiblePaths.ifEmpty { state.children.map { it.absolutePath } }
            val updated = FileSelectionLogic.selectRange(
                current = state.selectionSnapshot(),
                targetPath = targetPath,
                visiblePaths = paths,
                additive = additive
            )
            state.withSelection(updated)
        }
    }

    private fun moveFocus(
        targetPath: String,
        extendRange: Boolean,
        focusOnly: Boolean,
        visiblePaths: List<String>,
        additive: Boolean
    ) {
        if (!extendRange && !focusOnly) {
            explicitSelectionMode = false
        }
        _uiState.update { state ->
            val paths = visiblePaths.ifEmpty { state.children.map { it.absolutePath } }
            val updated = FileSelectionLogic.moveFocusToTarget(
                current = state.selectionSnapshot(),
                targetPath = targetPath,
                visiblePaths = paths,
                extendRange = extendRange,
                focusOnly = focusOnly,
                additive = additive
            )
            state.withSelection(updated)
        }
    }

    private fun selectAllFiles() {
        _uiState.update { state ->
            if (state.children.isEmpty()) {
                state
            } else {
                val paths = state.children.map { it.absolutePath }
                val pathSet = paths.toSet()
                val firstPath = paths.first()
                state.withSelection(
                    FileSelectionSnapshot(
                        selectedPaths = pathSet,
                        anchorPath = state.selectionAnchorPath?.takeIf { it in pathSet } ?: firstPath,
                        focusedPath = state.focusedFilePath?.takeIf { it in pathSet } ?: firstPath,
                        isSelectionMode = true
                    )
                )
            }
        }
    }

    private fun clearSelection() {
        explicitSelectionMode = false
        _uiState.update { state ->
            state.withSelection(FileSelectionLogic.clearSelection())
        }
    }

    private suspend fun handleUploadFiles(files: List<String>, directory: FileUiState, device: IDevice) {
        if (files.isEmpty()) return
        val task = AdbTasks.upload(device, files, directory.parentPath, directory.activeSuFlavor)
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
        val localPath = pickDownloadDirectory(getString("file.saveTo")) ?: return
        if (!isCurrentDirectory(directory)) {
            handleToast(getString("file.operation.contextChanged"))
            return
        }
        enqueueDownload(device, files, localPath, directory.activeSuFlavor)
        val toastKey = when {
            files.none { it.isDirectory } -> "tasks.added"
            directory.activeSuFlavor != null -> "tasks.added.withFoldersSu"
            else -> "tasks.added.withFolders"
        }
        handleToast(getString(toastKey))
    }

    private suspend fun handleDeleteFiles(
        files: List<DeviceFileEntry>,
        directory: FileUiState,
        device: IDevice
    ) {
        if (files.isEmpty()) return
        DeviceRootAccess.rm(device, files.map { it.absolutePath }, directory.activeSuFlavor)
        if (isCurrentDirectory(directory)) {
            explicitSelectionMode = false
            _uiState.update { it.withSelection(FileSelectionLogic.clearSelection()) }
            refreshCurrentDirectory()
        }
    }

    private suspend fun handleImported(directory: FileUiState, device: IDevice) {
        val files = NativeFileDialog.pickFiles(title = getString("file.upload")) ?: return
        if (!isCurrentDirectory(directory)) {
            handleToast(getString("file.operation.contextChanged"))
            return
        }
        handleUploadFiles(files.map { it.absolutePath }, directory, device)
    }

    private fun isValidName(name: String): Boolean =
        name.isNotBlank() && name != "." && name != ".." && '/' !in name && '\u0000' !in name

    private suspend fun handleCreateFolder(folderName: String, directory: FileUiState, device: IDevice) {
        if (!isValidName(folderName)) {
            handleToast(getString("file.operation.invalidName"))
            return
        }

        val path = calculatePath(directory.parentPath, folderName)
        DeviceRootAccess.mkdir(device, path, 755, directory.activeSuFlavor)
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
        DeviceRootAccess.touch(device, path, directory.activeSuFlavor)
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
        DeviceRootAccess.mv(device, oldPath, calculatePath(parentPath, newName), directory.activeSuFlavor)
        if (isCurrentDirectory(directory)) {
            handleToast(getString("file.rename.success"))
            refreshCurrentDirectory()
        }
    }

    private fun handleToast(message: String) {
        _uiState.update { it.copy(toast = message) }
    }

    private suspend fun handleJumpToClipboardPath(directory: FileUiState) {
        if (directory.device == null) return
        try {
            val clipboardText = withContext(Dispatchers.IO) { ClipboardUtil.getSysClipboardText() }
            if (!isCurrentDirectory(directory)) return
            val trimmed = clipboardText?.trim().orEmpty()
            if (trimmed.isEmpty()) {
                handleToast(getString("file.jumpToClipboard.emptyClipboard"))
                return
            }
            if (!trimmed.startsWith(FILE_SPLIT) || '\u0000' in trimmed) {
                handleToast(getString("file.jumpToClipboard.invalidPath"))
                return
            }
            val normalized = trimmed.trimEnd('/').ifEmpty { FILE_SPLIT }
            refreshCurrentDirectory(
                pathToResolve = normalized,
                missingMessage = { getString("file.jumpToClipboard.pathNotExist") }
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.e(TAG, "Error jumping to clipboard path", exception)
            if (isCurrentDirectory(directory)) handleToast(getString("file.jumpToClipboard.invalidPath"))
        }
    }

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

    private fun handleNavigateToFavorite(favoritePath: String, directory: FileUiState) {
        if (directory.device == null) return
        val normalized = favoritePath.trimEnd('/').ifEmpty { FILE_SPLIT }
        if (!normalized.startsWith(FILE_SPLIT) || '\u0000' in normalized) {
            handleToast(getString("favorites.pathNotExist", favoritePath))
            return
        }
        refreshCurrentDirectory(
            pathToResolve = normalized,
            missingMessage = { getString("favorites.pathNotExist", favoritePath) }
        )
    }
}
