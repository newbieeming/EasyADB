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
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.Usb
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.android.ddmlib.IDevice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.newbieeming.Config
import me.newbieeming.LocalDialogState
import me.newbieeming.LocalSnackbarHostState
import me.newbieeming.component.DesktopTooltip
import me.newbieeming.component.GlobalDialog
import me.newbieeming.component.LocalExitApplication
import me.newbieeming.component.ProvideFocusDismissRoot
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
import me.newbieeming.screen.uihierarchy.UiHierarchyScreen
import me.newbieeming.theme.LocalDesktopTokens
import me.newbieeming.theme.ui.ThemeAccentDivider
import me.newbieeming.theme.ui.ThemeTabAccentBadge
import me.newbieeming.util.NativeFileDialog
import org.jetbrains.skiko.hostOs

private val topBarHeight = 50.dp
private val leftRailWidth = 68.dp
private val LEFT_RAIL_TOP_OUTER_PADDING = 2.dp
private val LEFT_RAIL_SCROLL_TOP_PADDING = 6.dp
private val LEFT_RAIL_BOTTOM_PADDING = 8.dp
private val LEFT_RAIL_HORIZONTAL_PADDING = 6.dp
private val LEFT_NAV_BADGE_WIDTH = 18.dp
private val LEFT_NAV_BADGE_HEIGHT = 14.dp
private val LEFT_NAV_BADGE_OFFSET_X = 3.dp
private val LEFT_NAV_BADGE_OFFSET_Y = (-5).dp
private val TOP_NAV_BADGE_WIDTH = 16.dp
private val TOP_NAV_BADGE_HEIGHT = 13.dp
private val TOP_NAV_BADGE_OFFSET_X = 5.dp
private val TOP_NAV_BADGE_OFFSET_Y = (-5).dp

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
    windowFileKeyboard: FileKeyboard = remember { FileKeyboard() },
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
    var wirelessDialogOpen by remember { mutableStateOf(false) }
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
                    val file = NativeFileDialog.pickFile(
                        title = uiString("task.install"),
                        extensions = setOf("apk")
                    )
                    if (file == null) {
                        tasksOpen = true
                    } else {
                        val request = ApkActionRequest(device, listOf(file.absolutePath), returnToTasks = true)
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
        ProvideFocusDismissRoot(Modifier.fillMaxSize()) { BoxWithConstraints(
            Modifier.fillMaxSize().dragAndDropTarget(
                shouldStartDragAndDrop = ::acceptsFileDrop,
                target = dragTarget
            )
        ) {
            val availableWidth = maxWidth
            val showTaskPane = availableWidth >= 1150.dp
            val taskPaneVisible = showTaskPane && tasksOpen
            val compactTop = availableWidth < 860.dp
            val hasBlockingModal = updateState.dialogVisible ||
                dialog.value.isVisible ||
                apkRequest != null ||
                disconnectTarget != null ||
                state.devicesListShow ||
                wirelessDialogOpen ||
                (tasksOpen && !taskPaneVisible)
            val dispatchFilePreviewKey by rememberUpdatedState<(androidx.compose.ui.input.key.KeyEvent) -> Boolean> { event ->
                !hasBlockingModal && state.currentRoute == FileRoute && fileKeyboard.preview?.invoke(event) == true
            }
            val dispatchFileUnhandledKey by rememberUpdatedState<(androidx.compose.ui.input.key.KeyEvent) -> Boolean> { event ->
                !hasBlockingModal && state.currentRoute == FileRoute && fileKeyboard.unhandled?.invoke(event) == true
            }
            DisposableEffect(windowFileKeyboard) {
                val preview: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = { dispatchFilePreviewKey(it) }
                val unhandled: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = { dispatchFileUnhandledKey(it) }
                windowFileKeyboard.preview = preview
                windowFileKeyboard.unhandled = unhandled
                onDispose {
                    if (windowFileKeyboard.preview === preview) {
                        windowFileKeyboard.preview = null
                        windowFileKeyboard.unhandled = null
                    }
                }
            }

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
                            onOpenWireless = { wirelessDialogOpen = true },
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
                    ThemeAccentDivider(tokens = tokens, showEndOrnament = false)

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
                            onOpenFileLocation = { request ->
                                if (DeviceManager.device.value === request.device) {
                                    filePathRequest = request
                                    viewModel.onEvent(NaviUiEvent.Navigation.SelectDestination(FileRoute))
                                }
                            },
                            onOpenFiles = {
                                viewModel.onEvent(NaviUiEvent.Navigation.SelectDestination(FileRoute))
                            },
                            onOpenTasks = { tasksOpen = true },
                            onOpenSettings = {
                                viewModel.onEvent(NaviUiEvent.Navigation.SelectDestination(SettingsRoute))
                            },
                            onOpenTheme = {
                                viewModel.onEvent(NaviUiEvent.Navigation.SelectDestination(ThemeRoute))
                            }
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
        } }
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
        if (wirelessDialogOpen) {
            WirelessAdbDialog(onDismiss = { wirelessDialogOpen = false })
        }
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
    onOpenWireless: () -> Unit,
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
                onOpenWireless = onOpenWireless,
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
    Box {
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
        if (selected && tokens.atmosphere != null) {
            ThemeTabAccentBadge(
                tokens = tokens,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = TOP_NAV_BADGE_OFFSET_X, y = TOP_NAV_BADGE_OFFSET_Y)
                    .size(width = TOP_NAV_BADGE_WIDTH, height = TOP_NAV_BADGE_HEIGHT)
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
            .padding(
                top = LEFT_RAIL_TOP_OUTER_PADDING,
                bottom = LEFT_RAIL_BOTTOM_PADDING,
                start = LEFT_RAIL_HORIZONTAL_PADDING,
                end = LEFT_RAIL_HORIZONTAL_PADDING
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = LEFT_RAIL_SCROLL_TOP_PADDING),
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
    Box(Modifier.fillMaxWidth()) {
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
        if (selected && tokens.atmosphere != null) {
            ThemeTabAccentBadge(
                tokens = tokens,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = LEFT_NAV_BADGE_OFFSET_X, y = LEFT_NAV_BADGE_OFFSET_Y)
                    .size(width = LEFT_NAV_BADGE_WIDTH, height = LEFT_NAV_BADGE_HEIGHT)
            )
        }
    }
}

@Composable
private fun DeviceSelectorPill(
    state: NaviUiState,
    compact: Boolean,
    onEvent: (NaviUiEvent) -> Unit,
    onDisconnect: (DeviceConnection) -> Unit,
    onOpenWireless: () -> Unit,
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
    val toggle = { onEvent(NaviUiEvent.DeviceManagement.ShowDeviceList(!state.devicesListShow)) }
    val dismiss = { onEvent(NaviUiEvent.DeviceManagement.ShowDeviceList(false)) }

    Box {
        DesktopTooltip("$adbLabel · $description · $status") {
            Surface(
                onClick = toggle,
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

        if (state.devicesListShow) {
            val density = LocalDensity.current
            val positionProvider = remember(density) {
                object : PopupPositionProvider {
                    override fun calculatePosition(
                        anchorBounds: IntRect,
                        windowSize: IntSize,
                        layoutDirection: LayoutDirection,
                        popupContentSize: IntSize
                    ): IntOffset {
                        val verticalGap = with(density) { 6.dp.roundToPx() }
                        val margin = with(density) { 8.dp.roundToPx() }
                        val desiredX = if (layoutDirection == LayoutDirection.Ltr) {
                            anchorBounds.right - popupContentSize.width
                        } else {
                            anchorBounds.left
                        }
                        val maxX = (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin)
                        val x = desiredX.coerceIn(margin, maxX)
                        val belowY = anchorBounds.bottom + verticalGap
                        val aboveY = anchorBounds.top - popupContentSize.height - verticalGap
                        val maxY = (windowSize.height - popupContentSize.height - margin).coerceAtLeast(margin)
                        val y = if (belowY + popupContentSize.height <= windowSize.height - margin || aboveY < margin) {
                            belowY.coerceIn(margin, maxY)
                        } else {
                            aboveY.coerceIn(margin, maxY)
                        }
                        return IntOffset(x, y)
                    }
                }
            }
            Popup(
                popupPositionProvider = positionProvider,
                onDismissRequest = dismiss,
                properties = PopupProperties(focusable = true)
            ) {
                DeviceSelectorPopover(
                    state = state,
                    adbLabel = adbLabel,
                    adbDotColor = adbDotColor,
                    mirroringSerials = mirroringSerials,
                    onSelectDevice = { selected -> onEvent(NaviUiEvent.DeviceManagement.SelectDevice(selected)) },
                    onDisconnect = { entry -> dismiss(); onDisconnect(entry) },
                    onOpenSettings = { dismiss(); onOpenSettings() },
                    onOpenWireless = { dismiss(); onOpenWireless() },
                    onRefresh = { onEvent(NaviUiEvent.DeviceManagement.RefreshDevice) }
                )
            }
        }
    }
}

@Composable
private fun DeviceSelectorPopover(
    state: NaviUiState,
    adbLabel: String,
    adbDotColor: Color,
    mirroringSerials: Set<String>,
    onSelectDevice: (IDevice) -> Unit,
    onDisconnect: (DeviceConnection) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenWireless: () -> Unit,
    onRefresh: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val popoverShape = RoundedCornerShape(tokens.surfaceRadius)
    val availableCount = state.devices.count {
        it.state == IDevice.DeviceState.ONLINE && !it.detached && !it.disconnecting
    }
    val settingsInteraction = remember { MutableInteractionSource() }
    val settingsHovered by settingsInteraction.collectIsHoveredAsState()

    Surface(
        shape = popoverShape,
        color = tokens.card,
        contentColor = tokens.ink,
        shadowElevation = if (tokens.isDark) 12.dp else 8.dp,
        modifier = Modifier.widthIn(min = 368.dp, max = 408.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Zone 1: Compact ADB Telemetry Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(34.dp)
                        .background(tokens.chrome)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Box(Modifier.size(6.dp).background(adbDotColor, CircleShape))
                        Text(
                            text = adbLabel,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = tokens.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "·",
                            fontSize = 11.sp,
                            color = tokens.muted.copy(alpha = 0.6f),
                            maxLines = 1
                        )
                        Text(
                            text = uiString("device.availableCount", availableCount),
                            fontSize = 11.sp,
                            color = tokens.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        modifier = Modifier
                            .height(22.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (settingsHovered) tokens.controlFill else Color.Transparent)
                            .hoverable(settingsInteraction)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable(onClick = onOpenSettings)
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = null,
                            tint = if (settingsHovered) tokens.ink else tokens.muted,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = uiString("device.configure"),
                            fontSize = 11.sp,
                            color = if (settingsHovered) tokens.ink else tokens.muted,
                            maxLines = 1
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = tokens.rule)

                // Zone 2: Clean, Flat Device Rows
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (state.devices.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp, horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = uiString("device.empty"),
                                fontSize = 12.sp,
                                color = tokens.muted,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        state.devices.forEach { entry ->
                            key(entry.device) {
                                val online = entry.state == IDevice.DeviceState.ONLINE
                                val isMirroring = online && !entry.detached && !entry.disconnecting &&
                                    entry.serial in mirroringSerials
                                DeviceDropdownRow(
                                    entry = entry,
                                    isSelected = entry.device === state.device,
                                    isMirroring = isMirroring,
                                    onSelect = { onSelectDevice(entry.device) },
                                    onDisconnect = { onDisconnect(entry) }
                                )
                            }
                        }
                    }
                }

                // Zone 3: Compact Dual-Action Footer
                HorizontalDivider(thickness = 1.dp, color = tokens.rule)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(tokens.chrome)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DevicePopoverFooterButton(
                        icon = Icons.Outlined.Wifi,
                        label = uiString("device.wireless"),
                        modifier = Modifier.weight(1f),
                        onClick = onOpenWireless
                    )
                    DevicePopoverFooterButton(
                        icon = Icons.Default.Refresh,
                        label = uiString("device.refresh"),
                        modifier = Modifier.weight(1f),
                        onClick = onRefresh
                    )
                }
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .border(1.dp, tokens.rule, popoverShape)
            )
        }
    }
}

@Composable
private fun DevicePopoverFooterButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val shape = RoundedCornerShape(tokens.controlRadius)

    Row(
        modifier = modifier
            .height(30.dp)
            .clip(shape)
            .background(if (hovered) tokens.controlFill else tokens.card)
            .border(1.dp, tokens.rule, shape)
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tokens.ink,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = tokens.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DeviceDropdownRow(
    entry: DeviceConnection,
    isSelected: Boolean,
    isMirroring: Boolean,
    onSelect: () -> Unit,
    onDisconnect: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val online = entry.state == IDevice.DeviceState.ONLINE
    val canSelect = online && !entry.disconnecting
    val isDimmed = !online || entry.detached || entry.disconnecting
    val rowInteraction = remember { MutableInteractionSource() }
    val rowHovered by rowInteraction.collectIsHoveredAsState()
    val selectInteraction = remember { MutableInteractionSource() }
    val disconnectInteraction = remember { MutableInteractionSource() }
    val disconnectHovered by disconnectInteraction.collectIsHoveredAsState()
    val restoreInteraction = remember { MutableInteractionSource() }
    val restoreHovered by restoreInteraction.collectIsHoveredAsState()
    val rowShape = RoundedCornerShape(tokens.controlRadius)
    val actionShape = RoundedCornerShape(5.dp)

    val rowBg = when {
        isSelected -> if (tokens.isDark) tokens.accent.copy(alpha = 0.13f) else tokens.accentSoft
        canSelect && rowHovered -> if (tokens.isDark) tokens.controlFill else tokens.chrome
        else -> Color.Transparent
    }
    val rowBorder = when {
        isSelected -> tokens.accent.copy(alpha = if (tokens.isDark) 0.34f else 0.44f)
        canSelect && rowHovered -> tokens.rule
        else -> Color.Transparent
    }
    val iconTint = when {
        isSelected -> tokens.accent
        isDimmed -> tokens.muted.copy(alpha = 0.5f)
        else -> tokens.muted
    }
    val (statusText, statusDotColor, statusTextColor) = when {
        entry.disconnecting -> Triple(uiString("device.disconnecting"), tokens.statusWarn, tokens.statusWarn)
        entry.detached && online -> Triple(uiString("device.status.detached"), tokens.statusWarn, tokens.statusWarn)
        isMirroring -> Triple(uiString("device.mirroring"), tokens.statusOnline, tokens.statusOnline)
        online -> Triple(uiString("device.connected"), tokens.statusOnline, tokens.muted)
        entry.state == IDevice.DeviceState.UNAUTHORIZED -> Triple(
            uiString("device.status.unauthorized"),
            tokens.statusWarn,
            tokens.statusWarn
        )
        else -> Triple(uiString("device.status.offline"), tokens.muted, tokens.muted)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(rowBg)
            .then(if (rowBorder != Color.Transparent) Modifier.border(1.dp, rowBorder, rowShape) else Modifier)
            .drawBehind {
                if (isSelected) {
                    val barWidth = 2.5.dp.toPx()
                    val leftInset = 3.dp.toPx()
                    val verticalInset = 7.dp.toPx()
                    val barHeight = (size.height - verticalInset * 2f).coerceAtLeast(0f)
                    drawRoundRect(
                        color = tokens.accent,
                        topLeft = Offset(leftInset, verticalInset),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                    )
                }
            }
            .then(if (canSelect) Modifier.hoverable(rowInteraction) else Modifier),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Clickable left + middle content area (sibling of right action slot)
        Row(
            modifier = Modifier
                .weight(1f)
                .then(
                    if (canSelect) {
                        Modifier
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable(
                                interactionSource = selectInteraction,
                                indication = null,
                                onClick = onSelect
                            )
                    } else {
                        Modifier
                    }
                )
                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier.width(18.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (entry.wireless) Icons.Outlined.Wifi else Icons.Outlined.Usb,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(15.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = entry.name.ifBlank { entry.serial },
                    fontSize = 12.5.sp,
                    lineHeight = 16.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isDimmed) tokens.muted else tokens.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(Modifier.size(5.5.dp).background(statusDotColor, CircleShape))
                        Text(
                            text = statusText,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            color = statusTextColor,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Text(
                        text = "·",
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                        color = tokens.muted.copy(alpha = 0.45f),
                        maxLines = 1
                    )
                    Text(
                        text = entry.serial,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                        color = tokens.muted.copy(alpha = if (isDimmed) 0.68f else 0.82f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Right action slot (sibling of clickable area so clicking it never triggers onSelect)
        when {
            entry.disconnecting -> {
                Box(
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .height(24.dp)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 1.8.dp,
                        color = tokens.muted
                    )
                }
            }

            entry.canDisconnect -> {
                val btnBg = when {
                    disconnectHovered -> tokens.statusDangerSoft
                    tokens.isDark -> if (isSelected) tokens.canvas.copy(alpha = 0.36f) else tokens.ink.copy(alpha = 0.04f)
                    else -> if (isSelected) tokens.card else tokens.controlFill
                }
                val btnBorder = when {
                    disconnectHovered -> tokens.statusDanger.copy(alpha = 0.5f)
                    tokens.isDark -> tokens.ink.copy(alpha = 0.15f)
                    else -> tokens.rule
                }
                val btnText = when {
                    disconnectHovered -> tokens.statusDanger
                    tokens.isDark -> tokens.ink.copy(alpha = 0.8f)
                    else -> tokens.ink.copy(alpha = 0.78f)
                }
                Box(
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .height(24.dp)
                        .clip(actionShape)
                        .background(btnBg)
                        .border(1.dp, btnBorder, actionShape)
                        .hoverable(disconnectInteraction)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(onClick = onDisconnect)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = uiString("device.disconnectShort"),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = btnText,
                        maxLines = 1
                    )
                }
            }

            entry.detached && online && !entry.wireless -> {
                val btnBg = when {
                    restoreHovered -> if (tokens.isDark) tokens.ink.copy(alpha = 0.12f) else tokens.card
                    tokens.isDark -> tokens.ink.copy(alpha = 0.04f)
                    else -> tokens.controlFill
                }
                val btnBorder = when {
                    restoreHovered -> if (tokens.isDark) tokens.ink.copy(alpha = 0.28f) else tokens.ink.copy(alpha = 0.26f)
                    tokens.isDark -> tokens.ink.copy(alpha = 0.15f)
                    else -> tokens.rule
                }
                Box(
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .height(24.dp)
                        .clip(actionShape)
                        .background(btnBg)
                        .border(1.dp, btnBorder, actionShape)
                        .hoverable(restoreInteraction)
                        .pointerHoverIcon(PointerIcon.Hand)
                        .clickable(onClick = onSelect)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = uiString("device.restoreShort"),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = tokens.ink,
                        maxLines = 1
                    )
                }
            }
        }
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
    onOpenFileLocation: (FilePathRequest) -> Unit,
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
                    UiHierarchyRoute -> UiHierarchyScreen(onOpenSettings = onOpenSettings)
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
