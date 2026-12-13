package me.newbieeming.screen.navigation

import androidx.compose.foundation.Image
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Phonelink
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.android.ddmlib.IDevice
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.openFilePicker
import io.github.vinceglb.filekit.path
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.newbieeming.LocalDialogState
import me.newbieeming.LocalSnackbarHostState
import me.newbieeming.component.GlobalDialog
import me.newbieeming.component.WirelessAdbDialog
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.AdbServerConnection
import me.newbieeming.ddmlib.ApkInstallOptions
import me.newbieeming.ddmlib.DeviceConnection
import me.newbieeming.module.ScrcpySessionManager
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.model.DialogState
import me.newbieeming.screen.app.AppScreen
import me.newbieeming.screen.debug.DebugScreen
import me.newbieeming.screen.file.FilePathRequest
import me.newbieeming.screen.file.FileKeyboard
import me.newbieeming.screen.file.FileScreen
import me.newbieeming.screen.file.acceptsFileDrop
import me.newbieeming.screen.file.extractFilesFromEvent
import me.newbieeming.screen.home.HomeScreen
import me.newbieeming.screen.settings.SettingsScreen
import me.newbieeming.screen.tasks.AdbTasks
import me.newbieeming.screen.tasks.ApkActionDialog
import me.newbieeming.screen.tasks.ApkActionRequest
import me.newbieeming.screen.tasks.TaskDialog
import me.newbieeming.screen.tasks.TaskPanel
import me.newbieeming.screen.tasks.TaskStatus

@Composable
fun NaviScreen(
    requestedRoute: NaviRoute? = null,
    onRouteHandled: () -> Unit = {},
    viewModel: NaviViewModule = viewModel()
) {
    val state by viewModel.uiState.collectAsState()
    LaunchedEffect(requestedRoute) {
        if (requestedRoute != null) {
            viewModel.onEvent(NaviUiEvent.Navigation.SelectDestination(requestedRoute))
            onRouteHandled()
        }
    }
    val tasks by AdbTasks.tasks.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val dialog = remember { mutableStateOf(DialogState()) }
    var tasksOpen by remember { mutableStateOf(false) }
    var filePathRequest by remember { mutableStateOf<FilePathRequest?>(null) }
    var apkRequest by remember { mutableStateOf<ApkActionRequest?>(null) }
    val fileKeyboard = remember { FileKeyboard() }
    var disconnectTarget by remember { mutableStateOf<DeviceConnection?>(null) }
    val scope = rememberCoroutineScope()

    fun install(request: ApkActionRequest, options: ApkInstallOptions) {
        try {
            viewModel.install(request.apkFiles, request.device, options)
            if (request.otherFiles.isNotEmpty()) request.upload?.invoke(request.otherFiles)
            tasksOpen = true
        } catch (exception: Exception) {
            scope.launch { snackbar.showSnackbar(exception.message.orEmpty()) }
        }
    }

    val selectApk: () -> Unit = {
        val device = DeviceManager.device.value
        if (device != null) {
            tasksOpen = false
            scope.launch {
                try {
                    val file = FileKit.openFilePicker(
                        type = FileKitType.File("apk"),
                        title = uiString("task.install")
                    )
                    if (file == null) {
                        tasksOpen = true
                    } else {
                        val request = ApkActionRequest(device, listOf(file.path), returnToTasks = true)
                        if (request.apkFiles.isNotEmpty()) apkRequest = request
                        else {
                            tasksOpen = true
                            snackbar.showSnackbar(uiString("task.install.invalidApk"))
                        }
                    }
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: Exception) {
                    snackbar.showSnackbar(exception.message.orEmpty())
                }
            }
        }
    }

    val dragTarget = remember {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean {
                val device = DeviceManager.device.value ?: return false
                val request = ApkActionRequest(device, extractFilesFromEvent(event))
                if (request.apkFiles.isEmpty()) return false
                apkRequest = request
                return true
            }
        }
    }

    CompositionLocalProvider(LocalSnackbarHostState provides snackbar, LocalDialogState provides dialog) {
        BoxWithConstraints(
            Modifier.fillMaxSize().onPreviewKeyEvent {
                state.currentRoute == FileRoute && fileKeyboard.preview?.invoke(it) == true
            }.onKeyEvent {
                state.currentRoute == FileRoute && fileKeyboard.unhandled?.invoke(it) == true
            }.dragAndDropTarget(
                shouldStartDragAndDrop = ::acceptsFileDrop,
                target = dragTarget
            )
        ) {
            val availableWidth = maxWidth
            val showTaskPane = availableWidth >= 1150.dp
            val destination = viewModel.destinations.first { it.route == state.currentRoute }
            Row(Modifier.fillMaxSize()) {
                DesktopNavigation(
                    destinations = viewModel.destinations,
                    route = state.currentRoute,
                    onSelect = { viewModel.onEvent(NaviUiEvent.Navigation.SelectDestination(it)) }
                )
                Scaffold(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    containerColor = MaterialTheme.colorScheme.surface,
                    topBar = {
                        WorkspaceBar(
                            title = destination.name,
                            state = state,
                            compact = availableWidth < 800.dp,
                            activeTasks = tasks.count { it.status.active },
                            hasFailure = tasks.any { it.status == TaskStatus.Failed },
                            tasksOpen = tasksOpen,
                            onEvent = viewModel::onEvent,
                            onDisconnect = { disconnectTarget = it },
                            onTasks = { tasksOpen = !tasksOpen }
                        )
                    },
                    snackbarHost = { SnackbarHost(snackbar) }
                ) { padding ->
                    Column(Modifier.fillMaxSize().padding(padding)) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        Row(Modifier.weight(1f).fillMaxWidth()) {
                            NavigationContent(
                                Modifier.fillMaxHeight().weight(1f), state.currentRoute,
                                fileKeyboard = fileKeyboard,
                                filePathRequest = filePathRequest,
                                onApkDrop = { apkRequest = it },
                                onFilePathHandled = { request ->
                                    if (filePathRequest === request) filePathRequest = null
                                },
                                onOpenFileLocation = { target, path ->
                                    if (DeviceManager.device.value === target) {
                                        filePathRequest = FilePathRequest(target, path)
                                        viewModel.onEvent(NaviUiEvent.Navigation.SelectDestination(FileRoute))
                                    }
                                },
                                onOpenFiles = { viewModel.onEvent(NaviUiEvent.Navigation.SelectDestination(FileRoute)) },
                                onOpenTasks = { tasksOpen = true },
                                onOpenSettings = { viewModel.onEvent(NaviUiEvent.Navigation.SelectDestination(SettingsRoute)) }
                            )
                            if (showTaskPane && tasksOpen) {
                                VerticalDivider()
                                TaskPanel(
                                    tasks = tasks, canInstall = state.device != null,
                                    onInstall = selectApk, onDismiss = { tasksOpen = false },
                                    modifier = Modifier.width(336.dp).fillMaxHeight()
                                )
                            }
                        }
                    }
                }
            }
            if (!showTaskPane && tasksOpen) {
                TaskDialog(tasks, state.device != null, selectApk, onDismiss = { tasksOpen = false })
            }
        }
        apkRequest?.let { request ->
            ApkActionDialog(
                request,
                onDismiss = {
                    apkRequest = null
                    if (request.returnToTasks) tasksOpen = true
                },
                onUpload = {
                    apkRequest = null
                    request.upload?.invoke(request.files)
                },
                onInstall = { options ->
                    apkRequest = null
                    install(request, options)
                }
            )
        }
        GlobalDialog()
        disconnectTarget?.let { target ->
            AlertDialog(
                onDismissRequest = { disconnectTarget = null },
                icon = { Icon(Icons.Outlined.LinkOff, null) },
                title = { Text(uiString("device.disconnect")) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(target.name.ifBlank { target.serial }, style = MaterialTheme.typography.titleSmall)
                        Text(target.serial, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(uiString(if (target.wireless) "device.disconnectWirelessHint" else "device.disconnectLocalHint"))
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        disconnectTarget = null
                        scope.launch {
                            try {
                                DeviceManager.disconnectDevice(target.device)
                            } catch (exception: CancellationException) {
                                throw exception
                            } catch (exception: Exception) {
                                snackbar.showSnackbar(uiString("device.disconnectError", exception.message.orEmpty()))
                            }
                        }
                    }) { Text(uiString("device.disconnect")) }
                },
                dismissButton = { TextButton(onClick = { disconnectTarget = null }) { Text(uiString("button.cancel")) } }
            )
        }
    }
}

@Composable
private fun AdbStatusSummary(modifier: Modifier = Modifier) {
    val status by DeviceManager.adbServerStatus.collectAsState()
    val colors = MaterialTheme.colorScheme
    val (connectionKey, dotColor) = when (status.connection) {
        AdbServerConnection.CONNECTING -> "adb.status.connecting" to colors.outline
        AdbServerConnection.READY -> "adb.status.connected" to Color(0xFF358C4B)
        AdbServerConnection.DISCONNECTED -> "adb.status.disconnected" to colors.error
    }
    val connection = uiString(connectionKey)
    val port = uiString("adb.status.port", status.port)
    val devices = uiString("adb.status.devices", status.onlineDeviceCount)
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            Modifier.size(8.dp), shape = CircleShape, color = dotColor
        ) {}
        Text(
            "$connection · $port · $devices",
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DesktopNavigation(
    destinations: List<NaviDestination>,
    route: NaviRoute,
    onSelect: (NaviRoute) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    NavigationRail(
        modifier = Modifier.fillMaxHeight(),
        containerColor = colors.surfaceContainerLow,
        header = {
            Image(painterResource("icon/android.png"), "EasyADB", modifier = Modifier.padding(10.dp).size(32.dp))
        }
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            destinations.forEach { destination ->
                val selected = route == destination.route
                NavigationRailItem(
                    selected = selected,
                    onClick = { onSelect(destination.route) },
                    icon = { Icon(if (selected) destination.selectedIcon else destination.icon, null) },
                    label = { Text(destination.name, maxLines = 1) }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WorkspaceBar(
    title: String,
    state: NaviUiState,
    compact: Boolean,
    activeTasks: Int,
    hasFailure: Boolean,
    tasksOpen: Boolean,
    onEvent: (NaviUiEvent) -> Unit,
    onDisconnect: (DeviceConnection) -> Unit,
    onTasks: () -> Unit
) {
    TopAppBar(
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (compact) AdbStatusSummary()
            }
        },
        actions = {
            if (!compact) AdbStatusSummary(Modifier.padding(end = 12.dp))
            DeviceSelector(state, compact, onEvent, onDisconnect)
            val taskIcon: @Composable () -> Unit = {
                BadgedBox(badge = {
                    if (activeTasks > 0) Badge { Text(activeTasks.toString()) }
                    else if (hasFailure) Badge()
                }) { Icon(Icons.AutoMirrored.Outlined.Assignment, uiString("tasks.title")) }
            }
            if (compact) {
                IconToggleButton(checked = tasksOpen, onCheckedChange = { onTasks() }) { taskIcon() }
            } else {
                TextButton(onClick = onTasks, modifier = Modifier.padding(end = 8.dp)) {
                    taskIcon()
                    Spacer(Modifier.width(8.dp))
                    Text(uiString("tasks.title"))
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
    )
}

@Composable
private fun DeviceSelector(
    state: NaviUiState,
    compact: Boolean,
    onEvent: (NaviUiEvent) -> Unit,
    onDisconnect: (DeviceConnection) -> Unit
) {
    val device = state.device
    val active = state.devices.firstOrNull { it.device === device }
    val mirroringSerials by ScrcpySessionManager.mirroringSerials.collectAsState()
    val description = active?.name?.ifBlank { active.serial } ?: device?.serialNumber ?: uiString("device.select")
    val isMirroring = device != null && device.serialNumber in mirroringSerials
    val status = when {
        device != null && isMirroring -> "${uiString("device.connected")} · ${uiString("device.mirroring")}"
        device != null -> uiString("device.connected")
        state.devices.any { it.detached } -> uiString("device.detached")
        state.devices.any { it.state == IDevice.DeviceState.UNAUTHORIZED } -> uiString("device.unauthorized")
        state.devices.isNotEmpty() -> uiString("device.offline")
        else -> uiString("device.notConnected")
    }
    var showWirelessDialog by remember { mutableStateOf(false) }
    val open = { onEvent(NaviUiEvent.DeviceManagement.ShowDeviceList(true)) }
    Box {
        if (compact) {
            IconButton(open) { Icon(Icons.Outlined.Phonelink, "$description · $status") }
        } else {
            TextButton(onClick = open, modifier = Modifier.widthIn(max = 270.dp)) {
                Icon(Icons.Outlined.Phonelink, null)
                Column(Modifier.weight(1f, fill = false).padding(horizontal = 8.dp)) {
                    Text(description, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (device == null) status else "$status · ${device.serialNumber.takeLast(8)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1
                    )
                }
                Icon(Icons.Default.ArrowDropDown, null)
            }
        }
        val dismiss = { onEvent(NaviUiEvent.DeviceManagement.ShowDeviceList(false)) }
        DropdownMenu(state.devicesListShow, onDismissRequest = dismiss, modifier = Modifier.widthIn(min = 280.dp, max = 384.dp)) {
            if (state.devices.isEmpty()) {
                DropdownMenuItem(text = { Text(uiString("device.empty")) }, enabled = false, onClick = {})
            }
            for (entry in state.devices) {
                val online = entry.state == IDevice.DeviceState.ONLINE
                val baseSecondary = when {
                    entry.disconnecting -> uiString("device.disconnecting")
                    entry.detached && online -> uiString("device.detachedSelect")
                    online -> uiString("device.connected")
                    entry.state == IDevice.DeviceState.UNAUTHORIZED -> uiString("device.unauthorized")
                    else -> uiString("device.offline")
                }
                val secondary = if (entry.serial in mirroringSerials && online) {
                    "$baseSecondary · ${uiString("device.mirroring")}"
                } else {
                    baseSecondary
                }
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(entry.name.ifBlank { entry.serial }, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${entry.serial} · $secondary", style = MaterialTheme.typography.bodySmall, maxLines = 2,
                                overflow = TextOverflow.Ellipsis)
                        }
                    },
                    enabled = online && !entry.disconnecting,
                    trailingIcon = if (entry.device === device) ({ Icon(Icons.Default.Check, null) }) else null,
                    onClick = { onEvent(NaviUiEvent.DeviceManagement.SelectDevice(entry.device)) }
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(uiString("device.wireless")) },
                leadingIcon = { Icon(Icons.Outlined.Wifi, null) },
                onClick = { dismiss(); showWirelessDialog = true }
            )
            DropdownMenuItem(
                text = { Text(uiString("device.refresh")) },
                leadingIcon = { Icon(Icons.Default.Refresh, null) },
                onClick = { onEvent(NaviUiEvent.DeviceManagement.RefreshDevice) }
            )
            if (active != null) {
                DropdownMenuItem(
                    text = { Text(uiString("device.disconnect")) },
                    leadingIcon = { Icon(Icons.Outlined.LinkOff, null) },
                    onClick = { dismiss(); onDisconnect(active) }
                )
            }
        }
    }
    if (showWirelessDialog) {
        WirelessAdbDialog(onDismiss = { showWirelessDialog = false })
    }
}

@Composable
private fun NavigationContent(
    modifier: Modifier,
    route: NaviRoute,
    fileKeyboard: FileKeyboard,
    filePathRequest: FilePathRequest?,
    onApkDrop: (ApkActionRequest) -> Unit,
    onFilePathHandled: (FilePathRequest) -> Unit,
    onOpenFileLocation: (IDevice, String) -> Unit,
    onOpenFiles: () -> Unit,
    onOpenTasks: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val backStack = remember { mutableStateListOf(route) }
    LaunchedEffect(route) {
        if (backStack.last() != route) backStack[backStack.lastIndex] = route
    }
    NavDisplay(
        backStack = backStack,
        onBack = {},
        modifier = modifier,
        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
        entryProvider = { key ->
            NavEntry(key) {
                when (key) {
                    HomeRoute -> HomeScreen(onOpenFiles = onOpenFiles, onOpenTasks = onOpenTasks)
                    AppRoute -> AppScreen(onOpenFileLocation)
                    FileRoute -> FileScreen(filePathRequest, onFilePathHandled, fileKeyboard, onApkDrop)
                    CustomerRoute -> DebugScreen(onOpenSettings = onOpenSettings)
                    SettingsRoute -> SettingsScreen()
                }
            }
        }
    )
}
