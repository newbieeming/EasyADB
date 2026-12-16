package me.newbieeming.screen.navigation

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import me.newbieeming.Config
import me.newbieeming.LocalDialogState
import me.newbieeming.LocalSnackbarHostState
import me.newbieeming.component.DesktopTooltip
import me.newbieeming.component.GlobalDialog
import me.newbieeming.component.LocalExitApplication
import me.newbieeming.component.WirelessAdbDialog
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.AdbServerConnection
import me.newbieeming.ddmlib.ApkInstallOptions
import me.newbieeming.ddmlib.DeviceConnection
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.model.DialogState
import me.newbieeming.module.AppUpdateController
import me.newbieeming.module.AppUpdateUiState
import me.newbieeming.module.ScrcpySessionManager
import me.newbieeming.module.UpdateDownloadPhase
import kotlin.math.roundToInt
import me.newbieeming.screen.app.AppScreen
import me.newbieeming.screen.debug.DebugScreen
import me.newbieeming.screen.file.FileKeyboard
import me.newbieeming.screen.file.FilePathRequest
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
import me.newbieeming.screen.theme.ThemeScreen
import me.newbieeming.theme.LocalDesktopTokens
import org.jetbrains.skiko.hostOs

private val topBarHeight = 50.dp
private val leftRailWidth = 68.dp

data class WindowChromeActions(
    val isMaximized: Boolean,
    val onMinimize: () -> Unit,
    val onToggleMaximize: () -> Unit,
    val onClose: () -> Unit
)

@Composable
fun NaviScreen(
    requestedRoute: NaviRoute? = null,
    onRouteHandled: () -> Unit = {},
    titleBarAlpha: Float = 1f,
    windowChrome: WindowChromeActions? = null,
    draggableTopBar: @Composable (@Composable () -> Unit) -> Unit = { it() },
    viewModel: NaviViewModule = viewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val navPosition by Config.navBarPosition.collectAsState()
    val tokens = LocalDesktopTokens.current
    LaunchedEffect(requestedRoute) {
        if (requestedRoute != null) {
            viewModel.onEvent(NaviUiEvent.Navigation.SelectDestination(requestedRoute))
            onRouteHandled()
        }
    }
    val tasks by AdbTasks.tasks.collectAsState()
    val updateState by AppUpdateController.state.collectAsState()
    val exitApp = LocalExitApplication.current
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
                !updateState.dialogVisible && state.currentRoute == FileRoute && fileKeyboard.preview?.invoke(it) == true
            }.onKeyEvent {
                !updateState.dialogVisible && state.currentRoute == FileRoute && fileKeyboard.unhandled?.invoke(it) == true
            }.dragAndDropTarget(
                shouldStartDragAndDrop = ::acceptsFileDrop,
                target = dragTarget
            )
        ) {
            val availableWidth = maxWidth
            val showTaskPane = availableWidth >= 1150.dp
            val taskPaneVisible = showTaskPane && tasksOpen
            val compactTop = availableWidth < 860.dp

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                containerColor = tokens.canvas,
                snackbarHost = { DesktopToastHost(snackbar) }
            ) { padding ->
                Column(Modifier.fillMaxSize().padding(padding)) {
                    draggableTopBar {
                        SlimWorkspaceTopBar(
                            destinations = viewModel.destinations,
                            currentRoute = state.currentRoute,
                            showTopNav = navPosition == Config.NavBarPosition.Top,
                            state = state,
                            compact = compactTop,
                            titleBarAlpha = titleBarAlpha,
                            activeTasks = tasks.count { it.status.active },
                            hasFailure = tasks.any { it.status == TaskStatus.Failed },
                            tasksOpen = tasksOpen,
                            updateState = updateState,
                            windowChrome = windowChrome,
                            onToggleNavPosition = {
                                if (updateState.dialogVisible) AppUpdateController.dismissDialog()
                                val next = if (navPosition == Config.NavBarPosition.Top) {
                                    Config.NavBarPosition.Left
                                } else {
                                    Config.NavBarPosition.Top
                                }
                                Config.setNavBarPosition(next)
                            },
                            onSelectRoute = {
                                if (updateState.dialogVisible) AppUpdateController.dismissDialog()
                                viewModel.onEvent(NaviUiEvent.Navigation.SelectDestination(it))
                            },
                            onEvent = { event ->
                                if (updateState.dialogVisible) AppUpdateController.dismissDialog()
                                viewModel.onEvent(event)
                            },
                            onDisconnect = { disconnectTarget = it },
                            onTasks = {
                                if (updateState.dialogVisible) AppUpdateController.dismissDialog()
                                tasksOpen = !tasksOpen
                            },
                            onUpdateClick = {
                                when {
                                    updateState.isInstalling -> Unit
                                    updateState.isReadyToInstall -> {
                                        AppUpdateController.installReadyUpdate(
                                            formatFailed = { uiString("settings.update.dialog.installFailed", it) },
                                            onExitApplication = exitApp
                                        )
                                    }
                                    updateState.dialogVisible -> AppUpdateController.dismissDialog()
                                    else -> AppUpdateController.openDialog(showSkipButton = true)
                                }
                            }
                        )
                    }
                    HorizontalDivider(thickness = 1.dp, color = tokens.rule)

                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        if (navPosition == Config.NavBarPosition.Left) {
                            LeftNavigationRail(
                                destinations = viewModel.destinations,
                                route = state.currentRoute,
                                onSelect = { viewModel.onEvent(NaviUiEvent.Navigation.SelectDestination(it)) }
                            )
                            VerticalDivider(thickness = 1.dp, color = tokens.rule)
                        }
                        NavigationContent(
                            modifier = Modifier.fillMaxHeight().weight(1f),
                            route = state.currentRoute,
                            fileKeyboard = fileKeyboard,
                            filePathRequest = filePathRequest,
                            taskPaneOpen = taskPaneVisible,
                            onCloseTaskPane = { tasksOpen = false },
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
                            onOpenSettings = { viewModel.onEvent(NaviUiEvent.Navigation.SelectDestination(SettingsRoute)) },
                            onOpenTheme = { viewModel.onEvent(NaviUiEvent.Navigation.SelectDestination(ThemeRoute)) }
                        )
                        if (taskPaneVisible) {
                            VerticalDivider(thickness = 1.dp, color = tokens.rule)
                            TaskPanel(
                                tasks = tasks,
                                canInstall = state.device != null,
                                onInstall = selectApk,
                                onDismiss = { tasksOpen = false },
                                modifier = Modifier.width(332.dp).fillMaxHeight()
                            )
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
private fun SlimWorkspaceTopBar(
    destinations: List<NaviDestination>,
    currentRoute: NaviRoute,
    showTopNav: Boolean,
    state: NaviUiState,
    compact: Boolean,
    titleBarAlpha: Float,
    activeTasks: Int,
    hasFailure: Boolean,
    tasksOpen: Boolean,
    updateState: AppUpdateUiState,
    windowChrome: WindowChromeActions?,
    onToggleNavPosition: () -> Unit,
    onSelectRoute: (NaviRoute) -> Unit,
    onEvent: (NaviUiEvent) -> Unit,
    onDisconnect: (DeviceConnection) -> Unit,
    onTasks: () -> Unit,
    onUpdateClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val primaryDestinations = remember(destinations) {
        destinations.filterNot { it.route == SettingsRoute }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(topBarHeight)
            .background(tokens.chrome.copy(alpha = titleBarAlpha.coerceIn(0.4f, 1f)))
            .padding(end = if (windowChrome != null) 0.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.width(if (hostOs.isMacOS) 82.dp else 10.dp))
        NavLayoutToggleButton(
            showTopNav = showTopNav,
            onClick = onToggleNavPosition
        )
        Spacer(Modifier.width(6.dp))
        Image(
            painter = painterResource("icon/android.png"),
            contentDescription = "EasyADB",
            modifier = Modifier.size(20.dp)
        )

        if (!showTopNav) {
            val activeTitle = destinations.firstOrNull { it.route == currentRoute }?.name
            if (activeTitle != null) {
                Spacer(Modifier.width(10.dp))
                Box(Modifier.width(1.dp).height(14.dp).background(tokens.rule))
                Spacer(Modifier.width(10.dp))
                Text(
                    text = activeTitle,
                    fontSize = 12.5.sp,
                    color = tokens.muted,
                    maxLines = 1
                )
            }
            Spacer(Modifier.weight(1f))
        } else {
            Spacer(Modifier.weight(1f))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                primaryDestinations.forEach { destination ->
                    TopNavTab(
                        label = destination.name,
                        selected = currentRoute == destination.route,
                        onClick = { onSelectRoute(destination.route) }
                    )
                }
            }
            Spacer(Modifier.weight(1f))
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            DeviceSelectorPill(
                state = state,
                compact = compact,
                onEvent = onEvent,
                onDisconnect = onDisconnect,
                onOpenSettings = { onSelectRoute(SettingsRoute) }
            )
            if (updateState.hasActiveUpdate) {
                UpdateTopBarButton(
                    state = updateState,
                    compact = compact,
                    onClick = onUpdateClick
                )
            }
            TasksIconButton(
                activeTasks = activeTasks,
                hasFailure = hasFailure,
                open = tasksOpen,
                onClick = onTasks
            )
            val settingsLabel = destinations.firstOrNull { it.route == SettingsRoute }?.name ?: "Settings"
            TopBarIconButton(
                tooltip = settingsLabel,
                selected = currentRoute == SettingsRoute,
                onClick = { onSelectRoute(SettingsRoute) }
            ) { tint ->
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = settingsLabel,
                    tint = tint,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (windowChrome != null) {
            Spacer(Modifier.width(6.dp))
            Box(Modifier.width(1.dp).height(16.dp).background(tokens.rule))
            Spacer(Modifier.width(2.dp))
            WindowsCaptionButtons(windowChrome)
        }
    }
}

@Composable
private fun TopNavTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val shape = RoundedCornerShape(tokens.controlRadius)
    val bg = when {
        selected -> tokens.controlFill
        hovered -> tokens.controlFill.copy(alpha = 0.55f)
        else -> Color.Transparent
    }
    Box(
        modifier = Modifier
            .height(30.dp)
            .clip(shape)
            .background(bg)
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = when {
                selected -> tokens.ink
                hovered -> tokens.ink.copy(alpha = 0.88f)
                else -> tokens.muted
            },
            maxLines = 1
        )
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 1.dp)
                    .width(18.dp)
                    .height(2.dp)
                    .clip(CircleShape)
                    .background(tokens.accent)
            )
        }
    }
}

@Composable
private fun NavLayoutToggleButton(
    showTopNav: Boolean,
    onClick: () -> Unit
) {
    val tooltip = uiString(if (showTopNav) "nav.togglePosition.toLeft" else "nav.togglePosition.toTop")
    TopBarIconButton(
        tooltip = tooltip,
        selected = false,
        onClick = onClick
    ) { tint ->
        Canvas(Modifier.size(width = 17.dp, height = 14.dp)) {
            val stroke = 1.3.dp.toPx()
            val radius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx())
            drawRoundRect(
                color = tint,
                topLeft = Offset(stroke / 2f, stroke / 2f),
                size = Size(size.width - stroke, size.height - stroke),
                cornerRadius = radius,
                style = Stroke(width = stroke)
            )
            if (showTopNav) {
                val railX = size.width * 0.34f
                drawLine(
                    color = tint,
                    start = Offset(railX, stroke),
                    end = Offset(railX, size.height - stroke),
                    strokeWidth = stroke
                )
            } else {
                val railW = size.width * 0.32f
                drawRoundRect(
                    color = tint.copy(alpha = 0.85f),
                    topLeft = Offset(stroke, stroke),
                    size = Size(railW, size.height - stroke * 2f),
                    cornerRadius = CornerRadius(1.2.dp.toPx(), 1.2.dp.toPx())
                )
            }
        }
    }
}

@Composable
private fun TopBarIconButton(
    tooltip: String,
    selected: Boolean = false,
    onClick: () -> Unit,
    content: @Composable BoxScope.(tint: Color) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val shape = RoundedCornerShape(tokens.controlRadius)
    val bg = when {
        selected -> tokens.controlFill
        hovered -> tokens.controlFill.copy(alpha = 0.7f)
        else -> Color.Transparent
    }
    val tint = when {
        selected -> tokens.accent
        hovered -> tokens.ink
        else -> tokens.muted
    }
    DesktopTooltip(tooltip) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(shape)
                .background(bg)
                .hoverable(interactionSource)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            content(tint)
        }
    }
}

@Composable
private fun TasksIconButton(
    activeTasks: Int,
    hasFailure: Boolean,
    open: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    TopBarIconButton(
        tooltip = uiString("tasks.title"),
        selected = open,
        onClick = onClick
    ) { tint ->
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.Assignment,
            contentDescription = uiString("tasks.title"),
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
        if (activeTasks > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 2.dp)
                    .clip(CircleShape)
                    .background(tokens.accent)
                    .padding(horizontal = 4.dp)
            ) {
                Text(
                    text = activeTasks.toString(),
                    fontSize = 9.sp,
                    lineHeight = 12.sp,
                    color = tokens.onAccent,
                    fontWeight = FontWeight.Bold
                )
            }
        } else if (hasFailure) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 4.dp)
                    .size(6.dp)
                    .background(tokens.statusDanger, CircleShape)
            )
        }
    }
}

@Composable
private fun UpdateTopBarButton(
    state: AppUpdateUiState,
    compact: Boolean,
    onClick: () -> Unit
) {
    val info = state.availableUpdate ?: return
    val tokens = LocalDesktopTokens.current
    val phase = state.phase
    val shape = RoundedCornerShape(tokens.controlRadius)

    when (phase) {
        is UpdateDownloadPhase.Ready -> {
            val tooltip = uiString("nav.update.installReady", info.version)
            val interactionSource = remember { MutableInteractionSource() }
            val hovered by interactionSource.collectIsHoveredAsState()
            DesktopTooltip(tooltip) {
                Surface(
                    onClick = onClick,
                    shape = shape,
                    color = if (hovered) tokens.accent.copy(alpha = 0.88f) else tokens.accent,
                    modifier = Modifier
                        .height(28.dp)
                        .hoverable(interactionSource)
                        .pointerHoverIcon(PointerIcon.Hand)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = if (compact) 7.dp else 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SystemUpdateAlt,
                            contentDescription = tooltip,
                            tint = tokens.onAccent,
                            modifier = Modifier.size(15.dp)
                        )
                        if (!compact) {
                            Text(
                                text = uiString("nav.update.installButton"),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.onAccent,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        UpdateDownloadPhase.Installing -> {
            val tooltip = uiString("nav.update.installing")
            DesktopTooltip(tooltip) {
                Surface(
                    shape = shape,
                    color = tokens.accentSoft,
                    border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.4f)),
                    modifier = Modifier.size(30.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 1.8.dp,
                            color = tokens.accent
                        )
                    }
                }
            }
        }

        is UpdateDownloadPhase.Downloading -> {
            val fraction = phase.progress.fraction
            val pct = ((fraction ?: 0f) * 100f).roundToInt()
            val tooltip = if (fraction != null) {
                uiString("nav.update.downloading", info.version, pct)
            } else {
                uiString("nav.update.downloadingIndeterminate", info.version)
            }
            val animatedFraction by animateFloatAsState(
                targetValue = fraction ?: 0f,
                animationSpec = tween(durationMillis = 120),
                label = "update-ring-fraction"
            )
            val indeterminateAngle = if (fraction == null) {
                val infinite = rememberInfiniteTransition(label = "update-ring-indeterminate")
                infinite.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 1100, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "update-ring-angle"
                ).value
            } else {
                0f
            }
            val interactionSource = remember { MutableInteractionSource() }
            val hovered by interactionSource.collectIsHoveredAsState()
            val bg = when {
                state.dialogVisible -> tokens.controlFill
                hovered -> tokens.controlFill.copy(alpha = 0.7f)
                else -> Color.Transparent
            }
            DesktopTooltip(tooltip) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(bg)
                        .hoverable(interactionSource)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(onClick = onClick),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(Modifier.fillMaxSize().padding(2.dp)) {
                        val strokePx = 2.1.dp.toPx()
                        val inset = strokePx / 2f
                        val arcSize = Size(size.width - strokePx, size.height - strokePx)
                        val topLeft = Offset(inset, inset)
                        drawArc(
                            color = tokens.rule,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx)
                        )
                        if (fraction == null) {
                            drawArc(
                                color = tokens.accent,
                                startAngle = indeterminateAngle - 90f,
                                sweepAngle = 100f,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round)
                            )
                        } else {
                            drawArc(
                                color = tokens.accent,
                                startAngle = -90f,
                                sweepAngle = (animatedFraction * 360f).coerceIn(6f, 360f),
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round)
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Outlined.ArrowDownward,
                        contentDescription = tooltip,
                        tint = tokens.accent,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        else -> {
            val isError = phase is UpdateDownloadPhase.Error
            val tooltip = uiString("nav.update.available", info.version)
            TopBarIconButton(
                tooltip = tooltip,
                selected = state.dialogVisible,
                onClick = onClick
            ) { _ ->
                Icon(
                    imageVector = Icons.Outlined.ArrowUpward,
                    contentDescription = tooltip,
                    tint = if (isError) tokens.statusDanger else tokens.accent,
                    modifier = Modifier.size(17.dp)
                )
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 4.dp, end = 4.dp)
                        .size(6.dp)
                        .background(if (isError) tokens.statusDanger else tokens.accent, CircleShape)
                )
            }
        }
    }
}

@Composable
private fun WindowsCaptionButtons(chrome: WindowChromeActions) {
    val tokens = LocalDesktopTokens.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        CaptionButton(
            hoverBg = tokens.controlFill,
            normalIconColor = tokens.muted,
            hoverIconColor = tokens.ink,
            width = 40.dp,
            onClick = chrome.onMinimize
        ) { color ->
            Canvas(Modifier.size(11.dp)) {
                val y = size.height / 2f
                drawLine(
                    color = color,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.25.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
        CaptionButton(
            hoverBg = tokens.controlFill,
            normalIconColor = tokens.muted,
            hoverIconColor = tokens.ink,
            width = 40.dp,
            onClick = chrome.onToggleMaximize
        ) { color ->
            Canvas(Modifier.size(10.dp)) {
                val stroke = 1.2.dp.toPx()
                if (chrome.isMaximized) {
                    val backOffset = 2.dp.toPx()
                    val frontSize = size.width - backOffset
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(backOffset, 0f),
                        size = Size(frontSize, frontSize),
                        cornerRadius = CornerRadius(1.5.dp.toPx()),
                        style = Stroke(width = stroke)
                    )
                    drawRect(
                        color = tokens.chrome,
                        topLeft = Offset(0f, backOffset),
                        size = Size(frontSize, frontSize)
                    )
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(0f, backOffset),
                        size = Size(frontSize, frontSize),
                        cornerRadius = CornerRadius(1.5.dp.toPx()),
                        style = Stroke(width = stroke)
                    )
                } else {
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(0.5f, 0.5f),
                        size = Size(size.width - 1f, size.height - 1f),
                        cornerRadius = CornerRadius(1.5.dp.toPx()),
                        style = Stroke(width = stroke)
                    )
                }
            }
        }
        CaptionButton(
            hoverBg = Color(0xFFE81123),
            normalIconColor = tokens.muted,
            hoverIconColor = Color.White,
            width = 44.dp,
            onClick = chrome.onClose
        ) { color ->
            Canvas(Modifier.size(10.dp)) {
                val stroke = 1.25.dp.toPx()
                drawLine(
                    color = color,
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = color,
                    start = Offset(size.width, 0f),
                    end = Offset(0f, size.height),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

@Composable
private fun CaptionButton(
    hoverBg: Color,
    normalIconColor: Color,
    hoverIconColor: Color,
    width: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    Box(
        modifier = Modifier
            .width(width)
            .height(topBarHeight)
            .background(if (hovered) hoverBg else Color.Transparent)
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        icon(if (hovered) hoverIconColor else normalIconColor)
    }
}

@Composable
private fun LeftNavigationRail(
    destinations: List<NaviDestination>,
    route: NaviRoute,
    onSelect: (NaviRoute) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val primaryDestinations = destinations.filterNot { it.route == SettingsRoute }
    val settingsDestination = destinations.firstOrNull { it.route == SettingsRoute }

    Column(
        modifier = Modifier
            .width(leftRailWidth)
            .fillMaxHeight()
            .background(tokens.chrome)
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            primaryDestinations.forEach { destination ->
                LeftNavItem(
                    destination = destination,
                    selected = route == destination.route,
                    onClick = { onSelect(destination.route) }
                )
            }
        }
        if (settingsDestination != null) {
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                thickness = 1.dp,
                color = tokens.rule
            )
            LeftNavItem(
                destination = settingsDestination,
                selected = route == settingsDestination.route,
                onClick = { onSelect(settingsDestination.route) }
            )
        }
    }
}

@Composable
private fun LeftNavItem(
    destination: NaviDestination,
    selected: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val shape = RoundedCornerShape(tokens.controlRadius)
    val bg = when {
        selected -> tokens.accentSoft
        hovered -> tokens.controlFill.copy(alpha = 0.7f)
        else -> Color.Transparent
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = if (selected) destination.selectedIcon else destination.icon,
            contentDescription = destination.name,
            tint = if (selected) tokens.accent else tokens.muted,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = destination.name,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) tokens.ink else tokens.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DeviceSelectorPill(
    state: NaviUiState,
    compact: Boolean,
    onEvent: (NaviUiEvent) -> Unit,
    onDisconnect: (DeviceConnection) -> Unit,
    onOpenSettings: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val adbStatus by DeviceManager.adbServerStatus.collectAsState()
    val (adbLabel, adbDotColor) = when (adbStatus.connection) {
        AdbServerConnection.CONNECTING -> uiString("adb.status.connecting") to tokens.muted
        AdbServerConnection.READY -> "ADB :${adbStatus.port}" to tokens.statusOnline
        AdbServerConnection.DISCONNECTED -> uiString("adb.status.disconnected") to tokens.statusDanger
    }

    val device = state.device
    val active = state.devices.firstOrNull { it.device === device }
    val mirroringSerials by ScrcpySessionManager.mirroringSerials.collectAsState()
    val description = active?.name?.ifBlank { active.serial } ?: device?.serialNumber ?: uiString("device.select")
    val isMirroring = device != null && device.serialNumber in mirroringSerials
    val status = when {
        device != null && isMirroring -> uiString("device.mirroring")
        device != null -> uiString("device.connected")
        state.devices.any { it.detached } -> uiString("device.detached")
        state.devices.any { it.state == IDevice.DeviceState.UNAUTHORIZED } -> uiString("device.unauthorized")
        state.devices.isNotEmpty() -> uiString("device.offline")
        else -> uiString("device.notConnected")
    }
    val dotColor = when {
        adbStatus.connection == AdbServerConnection.DISCONNECTED -> tokens.statusDanger
        device != null -> tokens.statusOnline
        else -> tokens.statusWarn
    }
    var showWirelessDialog by remember { mutableStateOf(false) }
    val open = { onEvent(NaviUiEvent.DeviceManagement.ShowDeviceList(true)) }

    Box {
        DesktopTooltip("$adbLabel · $description · $status") {
            Surface(
                onClick = open,
                shape = RoundedCornerShape(tokens.controlRadius),
                color = tokens.controlFill.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, tokens.rule),
                modifier = Modifier
                    .height(30.dp)
                    .widthIn(max = if (compact) 46.dp else 210.dp)
                    .pointerHoverIcon(PointerIcon.Hand)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(Modifier.size(7.dp).background(dotColor, CircleShape))
                    if (!compact) {
                        Text(
                            text = description,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (device != null) tokens.ink else tokens.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(
                            imageVector = Icons.Default.ArrowDropDown,
                            contentDescription = null,
                            tint = tokens.muted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        val dismiss = { onEvent(NaviUiEvent.DeviceManagement.ShowDeviceList(false)) }
        DropdownMenu(
            expanded = state.devicesListShow,
            onDismissRequest = dismiss,
            modifier = Modifier.widthIn(min = 280.dp, max = 384.dp)
        ) {
            DropdownMenuItem(
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(Modifier.size(7.dp).background(adbDotColor, CircleShape))
                        Text(adbLabel, style = MaterialTheme.typography.labelMedium, color = tokens.muted)
                    }
                },
                onClick = { dismiss(); onOpenSettings() }
            )
            HorizontalDivider()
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
                            Text(
                                "${entry.serial} · $secondary",
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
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
    taskPaneOpen: Boolean,
    onCloseTaskPane: () -> Unit,
    onApkDrop: (ApkActionRequest) -> Unit,
    onFilePathHandled: (FilePathRequest) -> Unit,
    onOpenFileLocation: (IDevice, String) -> Unit,
    onOpenFiles: () -> Unit,
    onOpenTasks: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTheme: () -> Unit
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
                    HomeRoute -> HomeScreen(onOpenFiles = onOpenFiles, onOpenTasks = onOpenTasks, onOpenSettings = onOpenSettings)
                    AppRoute -> AppScreen(
                        onOpenFileLocation = onOpenFileLocation,
                        taskPaneOpen = taskPaneOpen,
                        onCloseTaskPane = onCloseTaskPane,
                        onOpenSettings = onOpenSettings
                    )
                    FileRoute -> FileScreen(
                        pathRequest = filePathRequest,
                        onPathHandled = onFilePathHandled,
                        keyboard = fileKeyboard,
                        onApkDrop = onApkDrop,
                        taskPaneOpen = taskPaneOpen,
                        onCloseTaskPane = onCloseTaskPane,
                        onOpenSettings = onOpenSettings
                    )
                    CustomerRoute -> DebugScreen(onOpenSettings = onOpenSettings)
                    ThemeRoute -> ThemeScreen()
                    SettingsRoute -> SettingsScreen(onOpenTheme = onOpenTheme)
                }
            }
        }
    )
}

@Composable
private fun DesktopToastHost(hostState: SnackbarHostState) {
    val tokens = LocalDesktopTokens.current
    SnackbarHost(
        hostState = hostState,
        modifier = Modifier.padding(bottom = 18.dp, start = 16.dp, end = 16.dp)
    ) { data ->
        val message = data.visuals.message
        val isError = message.contains("失败") ||
            message.contains("错误") ||
            message.contains("failed", ignoreCase = true) ||
            message.contains("error", ignoreCase = true)
        val indicatorColor = if (isError) tokens.statusDanger else tokens.statusOnline
        val containerColor = if (tokens.isDark) tokens.controlFill else tokens.card
        val borderColor = if (isError) tokens.statusDanger.copy(alpha = 0.55f) else tokens.rule

        Surface(
            shape = RoundedCornerShape(tokens.surfaceRadius),
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            shadowElevation = if (tokens.isDark) 10.dp else 6.dp,
            modifier = Modifier.widthIn(min = 148.dp, max = 440.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Box(
                    Modifier
                        .size(7.dp)
                        .background(indicatorColor, CircleShape)
                )
                Text(
                    text = message,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = tokens.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                data.visuals.actionLabel?.let { actionLabel ->
                    Text(
                        text = actionLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(tokens.controlRadius))
                            .clickable { data.performAction() }
                            .pointerHoverIcon(PointerIcon.Hand)
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                if (data.visuals.withDismissAction) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = null,
                        tint = tokens.muted,
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .clickable { data.dismiss() }
                            .pointerHoverIcon(PointerIcon.Hand)
                    )
                }
            }
        }
    }
}
