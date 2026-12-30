import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material3.MaterialTheme as Material3Theme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingWindow
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DefaultWindowExceptionHandlerFactory
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.LocalWindowExceptionHandlerFactory
import androidx.compose.ui.window.WindowDecoration
import androidx.compose.ui.window.WindowExceptionHandler
import androidx.compose.ui.window.WindowExceptionHandlerFactory
import androidx.compose.ui.window.application
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import me.newbieeming.Config
import me.newbieeming.LocalWindowActive
import me.newbieeming.component.AppUpdateOverlay
import me.newbieeming.component.CloseConfirmDialog
import me.newbieeming.component.LocalExitApplication
import me.newbieeming.component.SystemTrayEffect
import me.newbieeming.component.TrayDeviceDetails
import me.newbieeming.component.buildMultiResolutionWindowIcons
import me.newbieeming.component.launchAdbShellTerminal
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.AdbServerConnection
import me.newbieeming.ddmlib.AdbServerStatus
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.module.AppUpdateController
import me.newbieeming.module.AppUpdater
import me.newbieeming.module.InitModule
import me.newbieeming.module.InstallKind
import me.newbieeming.module.ManagedTool
import me.newbieeming.module.ManagedTools
import me.newbieeming.module.ScrcpySessionManager
import me.newbieeming.screen.file.FileKeyboard
import me.newbieeming.screen.file.preview.FilePreviewManager
import me.newbieeming.screen.file.preview.FilePreviewWindowsHost
import me.newbieeming.screen.home.DeviceOverviewCache
import me.newbieeming.screen.loading.LoadingScreen
import me.newbieeming.screen.navigation.NaviRoute
import me.newbieeming.screen.navigation.NaviScreen
import me.newbieeming.screen.navigation.SettingsRoute
import me.newbieeming.screen.navigation.WindowChromeActions
import me.newbieeming.screen.tasks.fileSize
import me.newbieeming.theme.AppearanceMode
import me.newbieeming.theme.LocalDesktopTokens
import me.newbieeming.theme.toMaterial3ColorScheme
import me.newbieeming.theme.toMaterial3Shapes
import me.newbieeming.util.ErrorLogger
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_LOADING_MIN_DURATION_MS
import me.newbieeming.util.ScreenshotHelper
import me.newbieeming.util.MacTitleBarUtil
import me.newbieeming.util.WindowsTitleBarUtil
import org.jetbrains.skiko.hostOs
import java.awt.Desktop
import java.awt.Dimension
import java.awt.Frame
import java.awt.Rectangle
import java.awt.SystemTray
import java.awt.Taskbar
import java.awt.Toolkit
import java.awt.Window
import java.awt.desktop.AppReopenedListener
import javax.imageio.ImageIO
import kotlin.concurrent.thread
import kotlin.math.roundToInt
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun FrameWindowScope.App(
    showCloseDialog: Boolean,
    requestedRoute: NaviRoute?,
    windowChrome: WindowChromeActions?,
    windowFileKeyboard: FileKeyboard,
    onRouteHandled: () -> Unit,
    onDismissCloseDialog: () -> Unit,
    onConfirmCloseDialog: (Config.CloseBehavior, Boolean) -> Unit
) {
    val activeTheme by Config.activeTheme.collectAsState()
    val appearanceMode by Config.appearanceMode.collectAsState()
    val isSystemDark = isSystemInDarkTheme()
    val isDark = when (appearanceMode) {
        AppearanceMode.System -> isSystemDark
        AppearanceMode.Light -> false
        AppearanceMode.Dark -> true
    }
    val tokens = activeTheme.tokensFor(isDark)
    val scheme = tokens.toMaterial3ColorScheme()
    val shapes = tokens.toMaterial3Shapes()

    val titleBarAlpha by Config.titleBarAlpha.collectAsState()
    val isMaximized = windowChrome?.isMaximized == true

    LaunchedEffect(tokens.canvas, tokens.chrome, tokens.ink, tokens.rule, tokens.isDark, titleBarAlpha, isMaximized) {
        WindowsTitleBarUtil.applyWindowBackground(window, tokens.canvas)
        if (hostOs.isMacOS) {
            window.rootPane.putClientProperty(
                "apple.awt.windowAppearance",
                if (tokens.isDark) "NSAppearanceNameDarkAqua" else "NSAppearanceNameAqua",
            )
            MacTitleBarUtil.applyUnifiedCompactToolbar(window)
        } else if (hostOs.isWindows) {
            WindowsTitleBarUtil.apply(window, tokens, titleBarAlpha, isMaximized = isMaximized)
        }
    }

    var isReady by remember { mutableStateOf(false) }
    val updateState by AppUpdateController.state.collectAsState()
    val exitApp = LocalExitApplication.current

    // init() 与最短等待时长并发，两者都完成才切换到主界面
    // 最短时长 = 应用本身启动耗时 + 用户在设置中配置的额外时长
    LaunchedEffect(Unit) {
        val minDurationMs = PreferencesUtil.get(PREFERENCES_LOADING_MIN_DURATION_MS, 500)
        coroutineScope {
            val initJob = async(Dispatchers.IO) {
                AppUpdater.cleanupStaleFiles(Config.buildVersion)
                InitModule.init()
            }
            val delayJob = async { delay(minDurationMs.toLong().milliseconds) }
            initJob.await()
            delayJob.await()
        }
        isReady = true
    }

    LaunchedEffect(isReady) {
        if (!isReady) return@LaunchedEffect
        AppUpdateController.startLifecycleChecks(
            autoCheckEnabled = { Config.autoCheckUpdates.value },
            currentVersion = Config.buildVersion
        )
    }

    CompositionLocalProvider(LocalDesktopTokens provides tokens) {
        Material3Theme(colorScheme = scheme, shapes = shapes) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(tokens.canvas)
            ) {
                Crossfade(targetState = isReady) { ready ->
                    if (ready) {
                        NaviScreen(
                            requestedRoute = requestedRoute,
                            onRouteHandled = onRouteHandled,
                            titleBarAlpha = titleBarAlpha,
                            windowChrome = windowChrome,
                            windowFileKeyboard = windowFileKeyboard,
                            draggableTopBar = { content ->
                                val doubleTapModifier = if (windowChrome != null) {
                                    Modifier.pointerInput(windowChrome) {
                                        detectTapGestures(onDoubleTap = { windowChrome.onToggleMaximize() })
                                    }
                                } else {
                                    Modifier
                                }
                                if (isMaximized) {
                                    Box(modifier = doubleTapModifier) {
                                        content()
                                    }
                                } else {
                                    WindowDraggableArea(modifier = doubleTapModifier) {
                                        content()
                                    }
                                }
                            }
                        )
                    } else {
                        LoadingScreen()
                    }
                }
                if (showCloseDialog) {
                    CloseConfirmDialog(
                        onDismiss = onDismissCloseDialog,
                        onConfirm = onConfirmCloseDialog
                    )
                }
                if (isReady && updateState.dialogVisible && updateState.availableUpdate != null) {
                    AppUpdateOverlay(
                        state = updateState,
                        onDismiss = { AppUpdateController.dismissDialog() },
                        onSkip = { AppUpdateController.skipCurrentVersion() },
                        onStartDownload = { forceRedownload ->
                            AppUpdateController.startDownload(
                                currentVersion = Config.buildVersion,
                                forceRedownload = forceRedownload,
                                formatFailed = { uiString("settings.update.dialog.downloadFailed", it) }
                            )
                        },
                        onCancelDownload = { AppUpdateController.cancelDownload() },
                        onInstall = {
                            AppUpdateController.installReadyUpdate(
                                formatFailed = { uiString("settings.update.dialog.installFailed", it) },
                                onExitApplication = exitApp
                            )
                        },
                        modifier = Modifier.fillMaxSize().padding(top = 51.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    if (hostOs.isMacOS && System.getProperty("apple.awt.application.appearance") == null) {
        System.setProperty("apple.awt.application.appearance", "system")
    } else if (hostOs.isWindows) {
        WindowsTitleBarUtil.enableSystemDarkModeSupport()
    }
    Thread.setDefaultUncaughtExceptionHandler { _, throwable ->
        ErrorLogger.log(throwable)
    }
    if (hostOs.isMacOS &&
        Taskbar.isTaskbarSupported() &&
        AppUpdater.detectInstallKind() == InstallKind.DevOrUnknown
    ) {
        runCatching {
            val taskbar = Taskbar.getTaskbar()
            if (taskbar.isSupported(Taskbar.Feature.ICON_IMAGE)) {
                Thread.currentThread().contextClassLoader
                    .getResourceAsStream("icon/logo_macos.png")
                    ?.use(ImageIO::read)
                    ?.let(taskbar::setIconImage)
            }
        }
    }
    application {
        val windowState by Config.windowState.collectAsState()
        val initialSystemDark = isSystemInDarkTheme()
        val viewModelStore = remember { ViewModelStore() }
        val viewModelStoreOwner = remember {
            object : ViewModelStoreOwner {
                override val viewModelStore: ViewModelStore = viewModelStore
            }
        }
        var isWindowVisible by remember { mutableStateOf(true) }
        var showCloseDialog by remember { mutableStateOf(false) }
        val windowFileKeyboard = remember { FileKeyboard() }
        var awtWindow by remember { mutableStateOf<Window?>(null) }
        var requestedRoute by remember { mutableStateOf<NaviRoute?>(null) }
        var isCustomMaximized by remember { mutableStateOf(false) }
        var savedNormalBounds by remember { mutableStateOf<Rectangle?>(null) }
        val closeBehavior by Config.closeBehavior.collectAsState()
        val trayBadgeEnabled by Config.trayBadgeEnabled.collectAsState()
        val trayMonochromeEnabled by Config.trayMonochromeEnabled.collectAsState()
        val adbStatus by DeviceManager.adbServerStatus.collectAsState(
            AdbServerStatus(AdbServerConnection.CONNECTING, 5037, 0)
        )
        val connections by DeviceManager.connections.collectAsState()
        val selectedDevice by DeviceManager.device.collectAsState()
        val mirroringSerials by ScrcpySessionManager.mirroringSerials.collectAsState()
        var trayDeviceDetails by remember { mutableStateOf<TrayDeviceDetails?>(null) }
        val trayScope = rememberCoroutineScope()
        val windowActive = isWindowVisible && !windowState.isMinimized

        LaunchedEffect(windowActive) {
            DeviceManager.setWindowActive(windowActive)
        }

        LaunchedEffect(selectedDevice) {
            val device = selectedDevice
            if (device == null) {
                DeviceOverviewCache.clear()
                trayDeviceDetails = null
                return@LaunchedEffect
            }
            val overview = DeviceOverviewCache.load(device)
            if (DeviceManager.device.value !== device) return@LaunchedEffect
            trayDeviceDetails = overview?.let { info ->
                val conn = DeviceManager.connections.value.firstOrNull { it.device === device }
                TrayDeviceDetails(
                    model = device.name,
                    serial = device.serialNumber,
                    androidVersion = info.androidVersion,
                    apiLevel = info.apiLevel,
                    battery = info.batteryLevel?.let { "$it%" },
                    screen = info.wmSize,
                    memory = info.memoryGb?.let { uiString("home.memory.capacity", it) },
                    ip = info.ipAddress.takeIf { it.isNotBlank() },
                    storageSummary = info.storage?.let { "${fileSize(it.used)} / ${fileSize(it.capacity)}" },
                    wireless = conn?.wireless == true
                )
            }
        }

        val restoreWindow: (NaviRoute?) -> Unit = { route ->
            if (route != null) requestedRoute = route
            isWindowVisible = true
            windowState.isMinimized = false
            awtWindow?.let { w ->
                if (w is Frame) {
                    w.extendedState = w.extendedState and Frame.ICONIFIED.inv()
                }
                w.isVisible = true
                w.toFront()
                w.requestFocus()
            }
        }

        val minimizeToTray = {
            if (SystemTray.isSupported()) {
                isWindowVisible = false
            } else {
                windowState.isMinimized = true
            }
        }

        val exitAppWithCleanup: () -> Unit = {
            FilePreviewManager.requestCloseAll {
                exitApplication()
            }
        }
        val activeTheme by Config.activeTheme.collectAsState()
        val appearanceMode by Config.appearanceMode.collectAsState()
        val isPreviewDark = when (appearanceMode) {
            AppearanceMode.System -> isSystemInDarkTheme()
            AppearanceMode.Light -> false
            AppearanceMode.Dark -> true
        }
        val previewTokens = activeTheme.tokensFor(isPreviewDark)

        DisposableEffect(Unit) {
            onDispose { FilePreviewManager.closeAll() }
        }

        val requestClose: () -> Unit = {
            when (closeBehavior) {
                Config.CloseBehavior.MinimizeToTray -> minimizeToTray()
                Config.CloseBehavior.Exit -> exitAppWithCleanup()
                Config.CloseBehavior.Ask -> showCloseDialog = true
            }
        }

        SystemTrayEffect(
            enabled = true,
            adbStatus = adbStatus,
            connections = connections,
            selectedDevice = selectedDevice,
            mirroringSerials = mirroringSerials,
            showBadge = trayBadgeEnabled,
            monochrome = trayMonochromeEnabled,
            deviceDetails = trayDeviceDetails,
            openLabel = uiString("tray.open"),
            exitLabel = uiString("tray.exit"),
            onRestore = restoreWindow,
            onSelectDevice = { DeviceManager.changeDevice(it) },
            onRefreshDevices = { DeviceManager.refreshDevices() },
            onOpenShell = { serial ->
                val adb = DeviceManager.adbExecutablePath.value
                if (adb != null) {
                    runCatching { launchAdbShellTerminal(adb, serial) }
                } else {
                    restoreWindow(SettingsRoute)
                }
            },
            onToggleScrcpy = { serial ->
                if (serial in mirroringSerials) {
                    ScrcpySessionManager.stop(serial)
                } else {
                    val scrcpy = ManagedTools.installedPath(ManagedTool.Scrcpy)
                    if (scrcpy != null) {
                        ScrcpySessionManager.start(serial, listOf(scrcpy, "-s", serial), DeviceManager.adbExecutablePath.value)
                    } else {
                        restoreWindow(SettingsRoute)
                    }
                }
            },
            onScreenshot = { device ->
                trayScope.launch(Dispatchers.IO) {
                    runCatching { ScreenshotHelper.capture(device) }
                }
            },
            onExit = exitAppWithCleanup
        )

        val windowExceptionHandlerFactory = remember {
            object : WindowExceptionHandlerFactory {
                override fun exceptionHandler(window: Window): WindowExceptionHandler {
                    val defaultHandler = DefaultWindowExceptionHandlerFactory.exceptionHandler(window)
                    return object : WindowExceptionHandler {
                        override fun onException(throwable: Throwable) {
                            // 先记录完整异常栈，避免默认弹窗只展示 getMessage() 或在重抛后被包装成 CoroutinesInternalError。
                            ErrorLogger.log(throwable)
                            defaultHandler.onException(throwable)
                        }
                    }
                }
            }
        }

        CompositionLocalProvider(
            LocalWindowExceptionHandlerFactory provides windowExceptionHandlerFactory
        ) {
            SwingWindow(
            title = "EasyADB",
            visible = isWindowVisible,
            onCloseRequest = requestClose,
            onPreviewKeyEvent = { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown &&
                    keyEvent.key == Key.Escape &&
                    AppUpdateController.state.value.dialogVisible
                ) {
                    AppUpdateController.dismissDialog()
                    return@SwingWindow true
                }
                val isCloseShortcut = keyEvent.type == KeyEventType.KeyDown &&
                        keyEvent.key == Key.W &&
                        !keyEvent.isAltPressed &&
                        !keyEvent.isShiftPressed &&
                        when {
                            hostOs.isMacOS -> keyEvent.isMetaPressed && !keyEvent.isCtrlPressed
                            hostOs.isWindows -> keyEvent.isCtrlPressed && !keyEvent.isMetaPressed
                            else -> false
                        }

                if (isCloseShortcut) {
                    if (hostOs.isMacOS) {
                        isWindowVisible = false
                    } else {
                        windowState.isMinimized = true
                    }
                    return@SwingWindow true
                }
                !showCloseDialog && windowFileKeyboard.preview?.invoke(keyEvent) == true
            },
            onKeyEvent = { keyEvent ->
                !showCloseDialog && windowFileKeyboard.unhandled?.invoke(keyEvent) == true
            },
            state = windowState,
            decoration = if (hostOs.isWindows) {
                WindowDecoration.Undecorated(
                    resizerThickness = if (isCustomMaximized) 0.dp else 6.dp
                )
            } else {
                WindowDecoration.SystemDefault
            },
            icon = painterResource(if (hostOs.isMacOS) "icon/logo_macos.png" else "icon/logo.png"),
            init = { window ->
                awtWindow = window
                window.minimumSize = Dimension(
                    Config.minWindowSizeDp.width.value.roundToInt(),
                    Config.minWindowSizeDp.height.value.roundToInt()
                )
                val initDark = when (Config.appearanceMode.value) {
                    AppearanceMode.System -> initialSystemDark
                    AppearanceMode.Light -> false
                    AppearanceMode.Dark -> true
                }
                val initTokens = Config.activeTheme.value.tokensFor(initDark)
                WindowsTitleBarUtil.applyWindowBackground(window, initTokens.canvas)
                if (hostOs.isMacOS) {
                    window.rootPane.putClientProperty("apple.awt.fullWindowContent", true)
                    window.rootPane.putClientProperty("apple.awt.transparentTitleBar", true)
                    window.rootPane.putClientProperty("apple.awt.windowTitleVisible", false)
                }
            },
        ) {
            if (!hostOs.isMacOS) {
                LaunchedEffect(window) {
                    runCatching {
                        Thread.currentThread().contextClassLoader
                            .getResourceAsStream("icon/logo.png")
                            ?.use(ImageIO::read)
                            ?.let(::buildMultiResolutionWindowIcons)
                            ?.takeIf { it.isNotEmpty() }
                            ?.let { window.iconImages = it }
                    }
                }
            }
            if (hostOs.isMacOS) {
                DisposableEffect(window) {
                    val desktop = Desktop.getDesktop()
                    val listener = AppReopenedListener {
                        isWindowVisible = true
                        windowState.isMinimized = false
                        window.isVisible = true
                        window.toFront()
                        window.requestFocus()
                    }
                    desktop.addAppEventListener(listener)
                    onDispose {
                        desktop.removeAppEventListener(listener)
                    }
                }
            }

            LaunchedEffect(Unit) {
                snapshotFlow { windowState.size }
                    .distinctUntilChanged()
                    .collect { sizeDp ->
                        println("width: ${sizeDp.width.value},height: ${sizeDp.height.value}")
                        if (!isCustomMaximized && Config.getWindowSizeMode() == Config.WindowSizeMode.Remember) {
                            Config.saveRememberWindowSizeDp(sizeDp)
                        }
                    }
            }

            val windowChrome = remember(window, isCustomMaximized, requestClose) {
                if (!hostOs.isWindows) {
                    null
                } else {
                    WindowChromeActions(
                        isMaximized = isCustomMaximized,
                        onMinimize = {
                            window.extendedState = window.extendedState or Frame.ICONIFIED
                        },
                        onToggleMaximize = {
                            if (isCustomMaximized) {
                                savedNormalBounds?.let { window.bounds = it }
                                isCustomMaximized = false
                            } else {
                                savedNormalBounds = Rectangle(window.bounds)
                                val gc = window.graphicsConfiguration
                                val bounds = gc.bounds
                                val insets = Toolkit.getDefaultToolkit().getScreenInsets(gc)
                                val minW = Config.minWindowSizeDp.width.value.roundToInt()
                                val minH = Config.minWindowSizeDp.height.value.roundToInt()
                                window.bounds = Rectangle(
                                    bounds.x + insets.left,
                                    bounds.y + insets.top,
                                    (bounds.width - insets.left - insets.right).coerceAtLeast(minW),
                                    (bounds.height - insets.top - insets.bottom).coerceAtLeast(minH)
                                )
                                isCustomMaximized = true
                            }
                        },
                        onClose = requestClose
                    )
                }
            }

            val exitForUpdate: () -> Unit = remember {
                {
                    FilePreviewManager.requestCloseAll {
                        runCatching { ScrcpySessionManager.stopAll() }
                        exitApplication()
                        thread(isDaemon = true, name = "update-exit-watchdog") {
                            runCatching { Thread.sleep(1500) }
                            exitProcess(0)
                        }
                    }
                }
            }

            CompositionLocalProvider(
                LocalViewModelStoreOwner provides viewModelStoreOwner,
                LocalExitApplication provides exitForUpdate,
                LocalWindowActive provides windowActive
            ) {
                App(
                    showCloseDialog = showCloseDialog,
                    requestedRoute = requestedRoute,
                    windowChrome = windowChrome,
                    windowFileKeyboard = windowFileKeyboard,
                    onRouteHandled = { requestedRoute = null },
                    onDismissCloseDialog = { showCloseDialog = false },
                    onConfirmCloseDialog = { chosenBehavior, rememberChoice ->
                        showCloseDialog = false
                        if (rememberChoice) {
                            Config.setCloseBehavior(chosenBehavior)
                        }
                        when (chosenBehavior) {
                            Config.CloseBehavior.MinimizeToTray -> minimizeToTray()
                            Config.CloseBehavior.Exit -> exitAppWithCleanup()
                            Config.CloseBehavior.Ask -> Unit
                        }
                    }
                )
            }
        }
        }
        // Independent preview windows live at application scope so hiding the main window keeps them open
        CompositionLocalProvider(LocalDesktopTokens provides previewTokens) {
            Material3Theme(
                colorScheme = previewTokens.toMaterial3ColorScheme(),
                shapes = previewTokens.toMaterial3Shapes()
            ) {
                FilePreviewWindowsHost()
            }
        }
    }
}
