package me.newbieeming.screen.app

import androidx.lifecycle.viewModelScope
import com.android.ddmlib.FileListingService
import com.android.ddmlib.IDevice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.newbieeming.base.BaseViewModel
import me.newbieeming.ddmlib.ApkMetadata
import me.newbieeming.ddmlib.AppInfo
import me.newbieeming.ddmlib.DeviceFileEntry
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.ddmlib.DeviceOperate
import me.newbieeming.ddmlib.loadApkMetadata
import me.newbieeming.screen.tasks.AdbTasks
import me.newbieeming.util.NativeFileDialog
import me.newbieeming.util.PreferencesUtil
import java.io.File
import java.io.IOException

class AppViewModel : BaseViewModel<AppUiState>() {
    override val _uiState = MutableStateFlow(
        AppUiState(
            filter = PreferencesUtil.get(PreferencesUtil.PREFERENCES_APP_FILTER, ""),
            auto = PreferencesUtil.get(PreferencesUtil.PREFERENCES_APP_AUTO, true),
            third = PreferencesUtil.get(PreferencesUtil.PREFERENCES_APP_THIRD, false),
            mode = if (PreferencesUtil.get(PreferencesUtil.PREFERENCES_APP_MODE, "ProcessMode") == "AppMode") {
                AppShowMode.AppMode
            } else AppShowMode.ProcessMode
        )
    )

    private var listening = false
    private var loadJob: Job? = null
    private var refreshJob: Job? = null
    private var rootJob: Job? = null
    private var labelJob: Job? = null

    init {
        viewModelScope.launch {
            DeviceManager.device.collect { device ->
                loadJob?.cancel()
                rootJob?.cancel()
                labelJob?.cancel()
                _uiState.update {
                    it.copy(
                        device = device, isRoot = false, appList = emptyList(), appMetadata = emptyMap(),
                        processList = emptyList(), isLoading = false, isLoadingLabels = false
                    )
                }
                if (device != null) {
                    rootJob = launch {
                        val root = withContext(Dispatchers.IO) { runCatching { device.isRoot }.getOrDefault(false) }
                        if (uiState.value.device === device) _uiState.update { it.copy(isRoot = root) }
                    }
                    if (listening) refresh()
                }
            }
        }
    }

    fun onEvent(event: AppUiEvent) {
        val target = uiState.value.device
        viewModelScope.launch {
            when (event) {
                is AppUiEvent.Settings -> updateSettings(event)
                AppUiEvent.Lifecycle.Show -> {
                    listening = true
                    refresh(replacePending = false)
                    updateAutoRefresh()
                }
                AppUiEvent.Lifecycle.Dispose -> {
                    listening = false
                    refreshJob?.cancel()
                    loadJob?.cancel()
                    stopLoadingLabels()
                }
                is AppUiEvent.AppOperation -> {
                    if (target == null || DeviceManager.device.value !== target) return@launch
                    if (event is AppUiEvent.AppOperation.ExtractApk) {
                        extractApk(target, event.packageName, event.paths)
                        return@launch
                    }
                    if (event is AppUiEvent.AppOperation.RefreshDetails) {
                        _uiState.update { it.copy(appRevision = it.appRevision + 1) }
                        return@launch
                    }
                    try {
                        val isPermissionOp = event is AppUiEvent.AppOperation.GrantPermission ||
                            event is AppUiEvent.AppOperation.RevokePermission ||
                            event is AppUiEvent.AppOperation.GrantPermissions ||
                            event is AppUiEvent.AppOperation.RevokePermissions
                        withContext(Dispatchers.IO) {
                            when (event) {
                                is AppUiEvent.AppOperation.Kill -> DeviceOperate.kill(event.pids, target)
                                is AppUiEvent.AppOperation.ForceStop -> DeviceOperate.forceStop(event.applicationId, target)
                                is AppUiEvent.AppOperation.StartApp -> DeviceOperate.startApp(event.packageName, target)
                                is AppUiEvent.AppOperation.ClearData -> DeviceOperate.clear(event.packageName, target)
                                is AppUiEvent.AppOperation.Uninstall ->
                                    DeviceOperate.uninstall(event.packageName, target)?.let { throw IOException(it) }
                                is AppUiEvent.AppOperation.GrantPermission ->
                                    DeviceOperate.grantPermission(event.packageName, event.permission, target)
                                is AppUiEvent.AppOperation.RevokePermission ->
                                    DeviceOperate.revokePermission(event.packageName, event.permission, target)
                                is AppUiEvent.AppOperation.GrantPermissions ->
                                    event.permissions.forEach { DeviceOperate.grantPermission(event.packageName, it, target) }
                                is AppUiEvent.AppOperation.RevokePermissions ->
                                    event.permissions.forEach { DeviceOperate.revokePermission(event.packageName, it, target) }
                                is AppUiEvent.AppOperation.ExtractApk,
                                AppUiEvent.AppOperation.RefreshDetails -> Unit
                            }
                        }
                        if (isPermissionOp) {
                            if (DeviceManager.device.value === target) {
                                _uiState.update { it.copy(appRevision = it.appRevision + 1) }
                            }
                        } else if (listening && DeviceManager.device.value === target) {
                            refresh()
                        }
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (exception: Exception) {
                        ensureActive()
                        if (DeviceManager.device.value === target) {
                            _uiState.update {
                                it.copy(
                                    appRevision = it.appRevision + 1,
                                    message = getString("file.operation.failed", exception.message.orEmpty())
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun clearMessage(message: String) {
        _uiState.update { if (it.message == message) it.copy(message = "") else it }
    }

    private suspend fun extractApk(device: IDevice, packageName: String, paths: List<String>) {
        val validPaths = paths.filter(String::isNotBlank)
        if (validPaths.isEmpty()) return
        val dir = NativeFileDialog.pickDirectory(title = getString("app.extractApk.selectDir")) ?: return
        val targetDir = withContext(Dispatchers.IO) {
            val multiplePackages = validPaths.size > 1
            val target = when (multiplePackages) {
                true -> File(dir, packageName).apply { mkdirs() }
                false -> dir
            }
            target.absolutePath
        }
        val entries = validPaths.map { apkPath ->
            val fileName = if (validPaths.size == 1) "$packageName.apk" else apkPath.substringAfterLast('/')
            DeviceFileEntry(
                name = fileName,
                absolutePath = apkPath,
                permissions = "",
                size = "",
                date = "",
                time = "",
                type = FileListingService.TYPE_FILE
            )
        }
        AdbTasks.download(device, entries, targetDir)
        _uiState.update { it.copy(message = getString("app.extractApk.started", targetDir)) }
    }

    private fun updateSettings(event: AppUiEvent.Settings) {
        when (event) {
            is AppUiEvent.Settings.ChangeFilter -> {
                if (event.filter == null) {
                    _uiState.update { it.copy(appMetadata = it.appMetadata.filterValues { archive -> archive != null }) }
                    refresh()
                }
                else {
                    _uiState.update { it.copy(filter = event.filter) }
                    PreferencesUtil.set(PreferencesUtil.PREFERENCES_APP_FILTER, event.filter)
                }
            }
            is AppUiEvent.Settings.ChangeAppMode -> {
                if (uiState.value.mode == event.mode) return
                stopLoadingLabels()
                _uiState.update { it.copy(mode = event.mode) }
                PreferencesUtil.set(
                    PreferencesUtil.PREFERENCES_APP_MODE,
                    if (event.mode == AppShowMode.AppMode) "AppMode" else "ProcessMode"
                )
                refresh()
                updateAutoRefresh()
            }
            AppUiEvent.Settings.ChangeAuto -> {
                _uiState.update { it.copy(auto = !it.auto) }
                PreferencesUtil.set(PreferencesUtil.PREFERENCES_APP_AUTO, uiState.value.auto)
                updateAutoRefresh()
            }
            AppUiEvent.Settings.ChangeThird -> {
                _uiState.update { it.copy(third = !it.third) }
                PreferencesUtil.set(PreferencesUtil.PREFERENCES_APP_THIRD, uiState.value.third)
                refresh()
            }
        }
    }

    private fun updateAutoRefresh() {
        refreshJob?.cancel()
        if (!listening || !uiState.value.auto || uiState.value.mode != AppShowMode.ProcessMode) return
        refreshJob = viewModelScope.launch {
            while (isActive) {
                delay(1500)
                refresh(replacePending = false)
            }
        }
    }

    private fun refresh(replacePending: Boolean = true) {
        if (!replacePending && loadJob?.isActive == true) return
        loadJob?.cancel()
        val snapshot = uiState.value
        val target = snapshot.device ?: return
        if (snapshot.mode == AppShowMode.AppMode) stopLoadingLabels()
        _uiState.update { it.copy(isLoading = true) }
        loadJob = viewModelScope.launch {
            try {
                val apps = if (snapshot.mode == AppShowMode.AppMode) {
                    DeviceOperate.getAppList("", snapshot.third, target)
                } else null
                val processes = if (snapshot.mode == AppShowMode.ProcessMode) {
                    DeviceOperate.getProcessList("", target)
                } else null
                ensureActive()
                if (DeviceManager.device.value === target) {
                    _uiState.update {
                        it.copy(
                            appList = apps ?: it.appList, processList = processes ?: it.processList,
                            appMetadata = if (apps == null || snapshot.third) it.appMetadata
                            else it.appMetadata.filterKeys { key -> key in apps },
                            appRevision = if (apps == null) it.appRevision else it.appRevision + 1, isLoading = false
                        )
                    }
                    if (apps != null && listening) loadAppLabels(apps, target)
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                ensureActive()
                if (DeviceManager.device.value === target) {
                    _uiState.update { it.copy(isLoading = false, message = exception.message.orEmpty()) }
                }
            }
        }
    }

    private fun stopLoadingLabels() {
        labelJob?.cancel()
        _uiState.update { it.copy(isLoadingLabels = false) }
    }

    private fun loadAppLabels(apps: List<AppInfo>, target: IDevice) {
        val snapshot = uiState.value
        val query = snapshot.filter.trim()
        val pending = apps.filterNot(snapshot.appMetadata::containsKey).sortedBy {
            query.isNotEmpty() && !it.packageName.contains(query, ignoreCase = true)
        }
        if (pending.isEmpty()) return
        _uiState.update { it.copy(isLoadingLabels = true) }
        labelJob = viewModelScope.launch {
            val batch = LinkedHashMap<AppInfo, ApkMetadata?>(LABEL_BATCH_SIZE)
            var lastFlushMs = System.currentTimeMillis()
            fun flushBatch() {
                if (batch.isEmpty()) return
                val snapshotBatch = LinkedHashMap(batch)
                batch.clear()
                _uiState.update { it.copy(appMetadata = it.appMetadata + snapshotBatch) }
            }
            for (app in pending) {
                val archive = app.loadApkMetadata(target)
                ensureActive()
                if (DeviceManager.device.value !== target) return@launch
                batch[app] = archive
                val now = System.currentTimeMillis()
                if (batch.size >= LABEL_BATCH_SIZE || now - lastFlushMs >= LABEL_FLUSH_INTERVAL_MS) {
                    flushBatch()
                    lastFlushMs = now
                }
            }
            flushBatch()
            _uiState.update { it.copy(isLoadingLabels = false) }
        }
    }

    private companion object {
        const val LABEL_BATCH_SIZE = 8
        const val LABEL_FLUSH_INTERVAL_MS = 150L
    }
}
