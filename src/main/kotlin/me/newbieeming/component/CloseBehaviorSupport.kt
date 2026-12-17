package me.newbieeming.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Phonelink
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindow
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberDialogState
import com.android.ddmlib.IDevice
import me.newbieeming.Config
import me.newbieeming.ddmlib.AdbServerConnection
import me.newbieeming.ddmlib.AdbServerStatus
import me.newbieeming.ddmlib.DeviceConnection
import me.newbieeming.screen.navigation.AppRoute
import me.newbieeming.screen.navigation.CustomerRoute
import me.newbieeming.screen.navigation.FileRoute
import me.newbieeming.screen.navigation.HomeRoute
import me.newbieeming.screen.navigation.NaviRoute
import me.newbieeming.screen.navigation.SettingsRoute
import me.newbieeming.theme.AppearanceMode
import me.newbieeming.theme.LocalDesktopTokens
import me.newbieeming.theme.toMaterial3ColorScheme
import me.newbieeming.theme.toMaterial3Shapes
import me.newbieeming.util.WindowsTaskbarUtil
import org.jetbrains.skiko.OS
import org.jetbrains.skiko.hostOs
import java.awt.AlphaComposite
import java.awt.BasicStroke
import java.awt.Color as AwtColor
import java.awt.Desktop
import java.awt.Font
import java.awt.GraphicsEnvironment
import java.awt.MouseInfo
import java.awt.RenderingHints
import java.awt.SystemTray
import java.awt.Toolkit
import java.awt.TrayIcon
import java.awt.Window
import java.awt.desktop.AppForegroundEvent
import java.awt.desktop.AppForegroundListener
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.awt.event.WindowFocusListener
import java.awt.geom.AffineTransform
import java.awt.geom.RoundRectangle2D
import java.awt.image.BaseMultiResolutionImage
import java.awt.image.BufferedImage
import java.awt.Image as AwtImage
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import javax.swing.SwingUtilities
import kotlin.math.roundToInt

@Composable
internal fun CloseConfirmDialog(
    onDismiss: () -> Unit,
    onConfirm: (behavior: Config.CloseBehavior, rememberChoice: Boolean) -> Unit
) {
    var selected by remember { mutableStateOf(Config.CloseBehavior.MinimizeToTray) }
    var rememberChoice by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val isExitSelected = selected == Config.CloseBehavior.Exit

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = colors.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = Modifier.widthIn(min = 380.dp, max = 460.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = if (isExitSelected) colors.errorContainer else colors.primaryContainer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.PowerSettingsNew,
                                contentDescription = null,
                                tint = if (isExitSelected) colors.onErrorContainer else colors.onPrimaryContainer
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = uiString("close.dialog.title"),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        Text(
                            text = uiString("close.dialog.subtitle"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CloseOptionCard(
                        icon = Icons.Outlined.Remove,
                        title = uiString("close.dialog.minimize.title"),
                        description = uiString("close.dialog.minimize.desc"),
                        selected = !isExitSelected,
                        accentColor = colors.primary,
                        selectedContainer = colors.primaryContainer.copy(alpha = 0.45f),
                        onClick = { selected = Config.CloseBehavior.MinimizeToTray }
                    )
                    CloseOptionCard(
                        icon = Icons.AutoMirrored.Outlined.ExitToApp,
                        title = uiString("close.dialog.exit.title"),
                        description = uiString("close.dialog.exit.desc"),
                        selected = isExitSelected,
                        accentColor = colors.error,
                        selectedContainer = colors.errorContainer.copy(alpha = 0.45f),
                        onClick = { selected = Config.CloseBehavior.Exit }
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .clickable { rememberChoice = !rememberChoice }
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Checkbox(checked = rememberChoice, onCheckedChange = null)
                    Text(
                        text = uiString("close.dialog.remember"),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(uiString("button.cancel"))
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onConfirm(selected, rememberChoice) },
                        colors = if (isExitSelected) {
                            ButtonDefaults.buttonColors(
                                containerColor = colors.error,
                                contentColor = colors.onError
                            )
                        } else {
                            ButtonDefaults.buttonColors()
                        }
                    ) {
                        Text(
                            uiString(
                                if (isExitSelected) "close.dialog.exit.title" else "close.dialog.minimize.title"
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CloseOptionCard(
    icon: ImageVector,
    title: String,
    description: String,
    selected: Boolean,
    accentColor: Color,
    selectedContainer: Color,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) selectedContainer else colors.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) accentColor else colors.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) accentColor else colors.onSurfaceVariant
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            RadioButton(
                selected = selected,
                onClick = null,
                colors = RadioButtonDefaults.colors(selectedColor = accentColor)
            )
        }
    }
}

internal data class TrayDeviceDetails(
    val model: String,
    val serial: String,
    val androidVersion: String?,
    val apiLevel: String?,
    val battery: String?,
    val screen: String?,
    val memory: String?,
    val ip: String?,
    val storageSummary: String?,
    val wireless: Boolean
)

private data class TrayMenuSnapshot(
    val adbStatus: AdbServerStatus,
    val connections: List<DeviceConnection>,
    val selectedDevice: IDevice?,
    val mirroringSerials: Set<String>,
    val deviceDetails: TrayDeviceDetails?,
    val openLabel: String,
    val exitLabel: String,
    val onRestore: (NaviRoute?) -> Unit,
    val onSelectDevice: (IDevice) -> Unit,
    val onRefreshDevices: () -> Unit,
    val onOpenShell: (String) -> Unit,
    val onToggleScrcpy: (String) -> Unit,
    val onScreenshot: (IDevice) -> Unit,
    val onExit: () -> Unit
)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SystemTrayEffect(
    enabled: Boolean,
    adbStatus: AdbServerStatus,
    connections: List<DeviceConnection>,
    selectedDevice: IDevice?,
    mirroringSerials: Set<String>,
    showBadge: Boolean,
    monochrome: Boolean,
    deviceDetails: TrayDeviceDetails?,
    openLabel: String,
    exitLabel: String,
    onRestore: (NaviRoute?) -> Unit,
    onSelectDevice: (IDevice) -> Unit,
    onRefreshDevices: () -> Unit,
    onOpenShell: (String) -> Unit,
    onToggleScrcpy: (String) -> Unit,
    onScreenshot: (IDevice) -> Unit,
    onExit: () -> Unit
) {
    val onlineCount = connections.count { it.state == IDevice.DeviceState.ONLINE && !it.detached }
    val snapshotState = remember {
        mutableStateOf(
            TrayMenuSnapshot(
                adbStatus = adbStatus,
                connections = connections,
                selectedDevice = selectedDevice,
                mirroringSerials = mirroringSerials,
                deviceDetails = deviceDetails,
                openLabel = openLabel,
                exitLabel = exitLabel,
                onRestore = onRestore,
                onSelectDevice = onSelectDevice,
                onRefreshDevices = onRefreshDevices,
                onOpenShell = onOpenShell,
                onToggleScrcpy = onToggleScrcpy,
                onScreenshot = onScreenshot,
                onExit = onExit
            )
        )
    }
    snapshotState.value = TrayMenuSnapshot(
        adbStatus = adbStatus,
        connections = connections,
        selectedDevice = selectedDevice,
        mirroringSerials = mirroringSerials,
        deviceDetails = deviceDetails,
        openLabel = openLabel,
        exitLabel = exitLabel,
        onRestore = onRestore,
        onSelectDevice = onSelectDevice,
        onRefreshDevices = onRefreshDevices,
        onOpenShell = onOpenShell,
        onToggleScrcpy = onToggleScrcpy,
        onScreenshot = onScreenshot,
        onExit = onExit
    )

    val baseImage = remember {
        Thread.currentThread().contextClassLoader
            .getResourceAsStream("icon/android.png")
            ?.use(ImageIO::read)
    }
    val coloredTrayIcon = remember {
        Thread.currentThread().contextClassLoader
            .getResourceAsStream("icon/logo.png")
            ?.use(ImageIO::read)
    }

    var trayIconState by remember { mutableStateOf<TrayIcon?>(null) }
    var popupVisible by remember { mutableStateOf(false) }
    var lastPopupLostFocusAtMs by remember { mutableStateOf(0L) }
    val popupWidthDp = 456
    val popupHeightDp = 216
    val popupState = rememberDialogState(width = popupWidthDp.dp, height = popupHeightDp.dp)
    val isSystemDark = isSystemInDarkTheme()
    val isTrayDark = WindowsTaskbarUtil.isTaskbarDark(isSystemDark)
    var lastAppliedTrayDark by remember { mutableStateOf(isTrayDark) }
    val currentShowBadge by rememberUpdatedState(showBadge)
    val currentMonochrome by rememberUpdatedState(monochrome)
    val currentSystemDark by rememberUpdatedState(isSystemDark)

    LaunchedEffect(trayIconState, onlineCount, showBadge, monochrome, isTrayDark) {
        val icon = trayIconState ?: return@LaunchedEffect
        val base = baseImage ?: return@LaunchedEffect
        lastAppliedTrayDark = isTrayDark
        icon.image = createPlatformTrayIconImage(
            baseImage = base,
            count = onlineCount,
            showBadge = showBadge,
            monochrome = monochrome,
            isDarkTheme = isTrayDark,
            coloredIconImage = coloredTrayIcon
        )
        icon.toolTip = if (onlineCount > 0) {
            uiString("tray.tooltip.connected", onlineCount)
        } else {
            "EasyADB"
        }
    }

    if (popupVisible) {
        DialogWindow(
            onCloseRequest = { popupVisible = false },
            state = popupState,
            title = "EasyADB",
            undecorated = true,
            transparent = true,
            resizable = false,
            alwaysOnTop = true,
            focusable = true,
            onPreviewKeyEvent = { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown && keyEvent.key == Key.Escape) {
                    popupVisible = false
                    true
                } else {
                    false
                }
            }
        ) {
            DisposableEffect(window) {
                val dismissPopup: (Window?) -> Unit = { opposite ->
                    if (opposite == null || opposite.owner !== window) {
                        lastPopupLostFocusAtMs = System.currentTimeMillis()
                        popupVisible = false
                    }
                }
                val focusListener = object : WindowFocusListener {
                    override fun windowGainedFocus(e: WindowEvent?) = Unit
                    override fun windowLostFocus(e: WindowEvent?) = dismissPopup(e?.oppositeWindow)
                }
                val windowListener = object : WindowAdapter() {
                    override fun windowDeactivated(e: WindowEvent?) = dismissPopup(e?.oppositeWindow)
                }
                val desktop = if (hostOs.isMacOS && Desktop.isDesktopSupported()) Desktop.getDesktop() else null
                val appForegroundListener = if (desktop != null && desktop.isSupported(Desktop.Action.APP_EVENT_FOREGROUND)) {
                    object : AppForegroundListener {
                        override fun appRaisedToForeground(e: AppForegroundEvent?) = Unit
                        override fun appMovedToBackground(e: AppForegroundEvent?) {
                            SwingUtilities.invokeLater {
                                lastPopupLostFocusAtMs = System.currentTimeMillis()
                                popupVisible = false
                            }
                        }
                    }.also { desktop.addAppEventListener(it) }
                } else {
                    null
                }
                window.addWindowFocusListener(focusListener)
                window.addWindowListener(windowListener)
                requestPopupActivation(window)
                SwingUtilities.invokeLater { requestPopupActivation(window) }
                onDispose {
                    window.removeWindowFocusListener(focusListener)
                    window.removeWindowListener(windowListener)
                    appForegroundListener?.let { desktop?.removeAppEventListener(it) }
                }
            }
            TrayPopupCard(
                snapshot = snapshotState.value,
                onDismiss = { popupVisible = false }
            )
        }
    }

    DisposableEffect(enabled) {
        if (!enabled || !SystemTray.isSupported()) {
            return@DisposableEffect onDispose {}
        }
        val image = baseImage ?: return@DisposableEffect onDispose {}

        val initialCount = snapshotState.value.connections.count { it.state == IDevice.DeviceState.ONLINE && !it.detached }
        val trayIcon = TrayIcon(
            createPlatformTrayIconImage(
                baseImage = image,
                count = initialCount,
                showBadge = showBadge,
                monochrome = monochrome,
                isDarkTheme = isTrayDark,
                coloredIconImage = coloredTrayIcon
            ),
            "EasyADB",
            null
        ).apply {
            isImageAutoSize = !hostOs.isMacOS
            var suppressNextPopupOpen = false
            addMouseListener(object : MouseAdapter() {
                override fun mousePressed(e: MouseEvent) {
                    if (hostOs.isWindows) {
                        val currentDark = WindowsTaskbarUtil.isTaskbarDark(currentSystemDark)
                        if (currentDark != lastAppliedTrayDark) {
                            lastAppliedTrayDark = currentDark
                            val currentCount = snapshotState.value.connections.count {
                                it.state == IDevice.DeviceState.ONLINE && !it.detached
                            }
                            trayIconState?.image = createPlatformTrayIconImage(
                                baseImage = image,
                                count = currentCount,
                                showBadge = currentShowBadge,
                                monochrome = currentMonochrome,
                                isDarkTheme = currentDark,
                                coloredIconImage = coloredTrayIcon
                            )
                        }
                    }
                    val isPopupButton = if (hostOs.isMacOS) {
                        SwingUtilities.isLeftMouseButton(e) && !e.isPopupTrigger
                    } else {
                        SwingUtilities.isRightMouseButton(e) || e.isPopupTrigger
                    }
                    if (isPopupButton) {
                        suppressNextPopupOpen = popupVisible
                    }
                }

                override fun mouseClicked(e: MouseEvent) {
                    val action = resolveTrayClickAction(
                        isLeftButton = SwingUtilities.isLeftMouseButton(e),
                        isRightButton = SwingUtilities.isRightMouseButton(e),
                        isPopupTrigger = e.isPopupTrigger,
                        clickCount = e.clickCount,
                        os = hostOs
                    ) ?: return

                    when (action) {
                        TrayClickAction.RestoreWindow -> {
                            suppressNextPopupOpen = false
                            SwingUtilities.invokeLater {
                                popupVisible = false
                                snapshotState.value.onRestore(null)
                            }
                        }

                        TrayClickAction.ShowPopup -> {
                            val shouldSuppress = suppressNextPopupOpen ||
                                (System.currentTimeMillis() - lastPopupLostFocusAtMs < 150L)
                            suppressNextPopupOpen = false
                            if (shouldSuppress || popupVisible) {
                                SwingUtilities.invokeLater { popupVisible = false }
                                return
                            }
                            SwingUtilities.invokeLater {
                                val pointerInfo = MouseInfo.getPointerInfo()
                                val pointer = pointerInfo?.location
                                val screenX = pointer?.x ?: e.xOnScreen
                                val screenY = pointer?.y ?: e.yOnScreen
                                val gc = pointerInfo?.device?.defaultConfiguration
                                    ?: GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration
                                val bounds = gc.bounds
                                val insets = Toolkit.getDefaultToolkit().getScreenInsets(gc)
                                val gap = 6
                                val minX = bounds.x + insets.left + gap
                                val maxX = (bounds.x + bounds.width - insets.right - popupWidthDp - gap).coerceAtLeast(minX)
                                val minY = bounds.y + insets.top + gap
                                val maxY = bounds.y + bounds.height - insets.bottom - gap
                                val x = (screenX - popupWidthDp / 2).coerceIn(minX, maxX)
                                val y = if (screenY + popupHeightDp + gap > maxY) {
                                    (maxY - popupHeightDp).coerceAtLeast(minY)
                                } else {
                                    (screenY + gap).coerceAtLeast(minY)
                                }
                                popupState.position = WindowPosition(x.dp, y.dp)
                                requestPopupActivation()
                                popupVisible = true
                            }
                        }
                    }
                }
            })
        }

        val tray = SystemTray.getSystemTray()
        runCatching { tray.add(trayIcon) }
        trayIconState = trayIcon

        onDispose {
            trayIconState = null
            popupVisible = false
            runCatching { tray.remove(trayIcon) }
        }
    }
}

@Composable
private fun TrayPopupCard(
    snapshot: TrayMenuSnapshot,
    onDismiss: () -> Unit
) {
    val activeTheme by Config.activeTheme.collectAsState()
    val appearanceMode by Config.appearanceMode.collectAsState()
    val systemDark = isSystemInDarkTheme()
    val dark = when (appearanceMode) {
        AppearanceMode.System -> systemDark
        AppearanceMode.Light -> false
        AppearanceMode.Dark -> true
    }
    val tokens = activeTheme.tokensFor(dark)
    val scheme = tokens.toMaterial3ColorScheme()
    val shapes = tokens.toMaterial3Shapes()
    var deviceMenuExpanded by remember { mutableStateOf(false) }

    CompositionLocalProvider(LocalDesktopTokens provides tokens) {
        MaterialTheme(colorScheme = scheme, shapes = shapes) {
        val colors = MaterialTheme.colorScheme
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.surfaceContainer,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Header: App Identity + ADB Status + Device Dropdown + Refresh / Open / Exit
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Image(
                        painter = painterResource("icon/android.png"),
                        contentDescription = "EasyADB",
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "EasyADB",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface
                    )
                    TrayAdbStatusChip(snapshot.adbStatus)
                    Spacer(Modifier.weight(1f))

                    // Device Dropdown Selector
                    Box {
                        val activeConn = snapshot.connections.firstOrNull { it.device === snapshot.selectedDevice }
                        val onlineCount = snapshot.connections.count { it.state == IDevice.DeviceState.ONLINE && !it.detached }
                        val deviceLabel = when {
                            activeConn != null -> activeConn.name
                            onlineCount > 0 -> uiString("tray.device.select")
                            else -> uiString("tray.devices.empty")
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colors.surfaceContainerHigh,
                            border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .widthIn(min = 96.dp, max = 148.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { deviceMenuExpanded = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (activeConn?.wireless == true) Icons.Outlined.Wifi else Icons.Outlined.Phonelink,
                                    contentDescription = null,
                                    tint = if (activeConn != null) colors.primary else colors.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = deviceLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Icon(
                                    imageVector = Icons.Default.ArrowDropDown,
                                    contentDescription = null,
                                    tint = colors.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = deviceMenuExpanded,
                            onDismissRequest = { deviceMenuExpanded = false },
                            properties = PopupProperties(focusable = false)
                        ) {
                            if (snapshot.connections.isEmpty()) {
                                DropdownMenuItem(
                                    text = { Text(uiString("tray.devices.empty"), style = MaterialTheme.typography.bodySmall) },
                                    onClick = { deviceMenuExpanded = false },
                                    enabled = false
                                )
                            } else {
                                snapshot.connections.forEach { conn ->
                                    val isSelected = snapshot.selectedDevice === conn.device
                                    val isMirroring = conn.serial in snapshot.mirroringSerials
                                    val statusText = when {
                                        isMirroring -> uiString("tray.device.status.mirroring")
                                        conn.state == IDevice.DeviceState.ONLINE -> uiString("tray.device.status.connected")
                                        conn.state == IDevice.DeviceState.OFFLINE -> uiString("tray.device.status.offline")
                                        conn.state == IDevice.DeviceState.UNAUTHORIZED -> uiString("tray.device.status.unauthorized")
                                        else -> uiString("tray.device.status.other")
                                    }
                                    val canSelect = conn.state == IDevice.DeviceState.ONLINE && !conn.disconnecting
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(conn.name, style = MaterialTheme.typography.bodySmall, maxLines = 1)
                                                Text(
                                                    "${conn.serial} · $statusText",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (isMirroring) colors.primary else colors.onSurfaceVariant,
                                                    maxLines = 1
                                                )
                                            }
                                        },
                                        leadingIcon = {
                                            if (isSelected) {
                                                Icon(Icons.Default.Check, null, tint = colors.primary, modifier = Modifier.size(16.dp))
                                            } else {
                                                Icon(
                                                    if (conn.wireless) Icons.Outlined.Wifi else Icons.Outlined.Phonelink,
                                                    null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        },
                                        enabled = canSelect,
                                        onClick = {
                                            deviceMenuExpanded = false
                                            snapshot.onSelectDevice(conn.device)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    TooltipIconButton(
                        tooltip = uiString("tray.action.refresh"),
                        onClick = { snapshot.onRefreshDevices() },
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Refresh,
                            contentDescription = uiString("tray.action.refresh"),
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    TooltipIconButton(
                        tooltip = snapshot.openLabel,
                        onClick = {
                            onDismiss()
                            snapshot.onRestore(null)
                        },
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = snapshot.openLabel,
                            tint = colors.primary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    TooltipIconButton(
                        tooltip = snapshot.exitLabel,
                        onClick = {
                            onDismiss()
                            snapshot.onExit()
                        },
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ExitToApp,
                            contentDescription = snapshot.exitLabel,
                            tint = colors.error,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.5f))

                // Horizontal 2-Pane Body
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Left Pane: Device Info + Quick Controls
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.surfaceContainerLow,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    ) {
                        val active = snapshot.selectedDevice
                        val details = snapshot.deviceDetails
                        if (active != null && active.state == IDevice.DeviceState.ONLINE) {
                            val serial = active.serialNumber
                            val isMirroring = serial in snapshot.mirroringSerials
                            Column(
                                modifier = Modifier.fillMaxSize().padding(8.dp),
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = details?.model ?: active.name,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isMirroring) {
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = colors.primaryContainer
                                            ) {
                                                Text(
                                                    uiString("tray.device.status.mirroring"),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = colors.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }

                                    // Compact Metadata Grid
                                    val androidText = listOfNotNull(
                                        details?.androidVersion,
                                        details?.apiLevel?.let { "API $it" }
                                    ).joinToString(" · ").ifBlank { "—" }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        TrayInfoField("Android", androidText, Modifier.weight(0.95f))
                                        TrayInfoField(uiString("device.battery"), details?.battery ?: "—", Modifier.weight(0.45f))
                                        TrayInfoField(uiString("device.screenInfo"), details?.screen ?: "—", Modifier.weight(1.5f))
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        TrayInfoField(uiString("device.ipAddress"), details?.ip ?: "—", Modifier.weight(0.95f))
                                        TrayInfoField(uiString("home.storage"), details?.storageSummary ?: "—", Modifier.weight(1.3f))
                                        TrayInfoField(uiString("device.memoryInfo"), details?.memory ?: "—", Modifier.weight(0.65f))
                                    }
                                }

                                // Quick Device Actions Row
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FilledTonalButton(
                                        onClick = {
                                            onDismiss()
                                            snapshot.onOpenShell(serial)
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                        modifier = Modifier.weight(1f).height(26.dp)
                                    ) {
                                        Icon(Icons.Outlined.Terminal, null, modifier = Modifier.size(13.dp))
                                        Spacer(Modifier.width(3.dp))
                                        Text(uiString("tray.action.shell"), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            onDismiss()
                                            snapshot.onToggleScrcpy(serial)
                                        },
                                        colors = if (isMirroring) {
                                            ButtonDefaults.filledTonalButtonColors(
                                                containerColor = colors.errorContainer,
                                                contentColor = colors.onErrorContainer
                                            )
                                        } else {
                                            ButtonDefaults.filledTonalButtonColors()
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                        modifier = Modifier.weight(1f).height(26.dp)
                                    ) {
                                        Icon(
                                            if (isMirroring) Icons.Outlined.Stop else Icons.Outlined.Cast,
                                            null,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Spacer(Modifier.width(3.dp))
                                        Text(
                                            uiString(if (isMirroring) "tray.action.scrcpy.stop" else "tray.action.scrcpy.start"),
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = {
                                            onDismiss()
                                            snapshot.onScreenshot(active)
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                        modifier = Modifier.weight(1f).height(26.dp)
                                    ) {
                                        Icon(Icons.Outlined.Screenshot, null, modifier = Modifier.size(13.dp))
                                        Spacer(Modifier.width(3.dp))
                                        Text(uiString("tray.action.screenshot"), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                    }
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier.fillMaxSize().padding(10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Phonelink,
                                        null,
                                        tint = colors.onSurfaceVariant,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Text(
                                        uiString("tray.devices.empty"),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = colors.onSurface
                                    )
                                    Text(
                                        uiString("tray.device.emptyHint"),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    // Right Pane: Quick Navigation Destinations
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.surfaceContainerLow,
                        modifier = Modifier.width(114.dp).fillMaxHeight()
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(6.dp),
                            verticalArrangement = Arrangement.SpaceEvenly
                        ) {
                            TrayNavTile(Icons.Outlined.Home, uiString("tray.action.home")) {
                                onDismiss()
                                snapshot.onRestore(HomeRoute)
                            }
                            TrayNavTile(Icons.Outlined.GridView, uiString("tray.action.apps")) {
                                onDismiss()
                                snapshot.onRestore(AppRoute)
                            }
                            TrayNavTile(Icons.Outlined.FolderOpen, uiString("tray.action.files")) {
                                onDismiss()
                                snapshot.onRestore(FileRoute)
                            }
                            TrayNavTile(Icons.Outlined.BugReport, uiString("tray.action.debug")) {
                                onDismiss()
                                snapshot.onRestore(CustomerRoute)
                            }
                            TrayNavTile(Icons.Outlined.Settings, uiString("tray.action.settings")) {
                                onDismiss()
                                snapshot.onRestore(SettingsRoute)
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun TrayAdbStatusChip(status: AdbServerStatus) {
    val colors = MaterialTheme.colorScheme
    val dotColor = when (status.connection) {
        AdbServerConnection.READY -> Color(0xFF2E7D32)
        AdbServerConnection.CONNECTING -> colors.tertiary
        AdbServerConnection.DISCONNECTED -> colors.error
    }
    val text = when (status.connection) {
        AdbServerConnection.READY -> "ADB :${status.port} · ${status.onlineDeviceCount}"
        AdbServerConnection.CONNECTING -> "ADB..."
        AdbServerConnection.DISCONNECTED -> "ADB Off"
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = colors.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(Modifier.size(7.dp).background(dotColor, CircleShape))
            Text(text, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun TrayInfoField(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TrayNavTile(icon: ImageVector, label: String, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

internal enum class TrayClickAction {
    ShowPopup,
    RestoreWindow
}

internal fun resolveTrayClickAction(
    isLeftButton: Boolean,
    isRightButton: Boolean,
    isPopupTrigger: Boolean,
    clickCount: Int,
    os: OS = hostOs
): TrayClickAction? = if (os.isMacOS) {
    when {
        isRightButton || isPopupTrigger -> TrayClickAction.RestoreWindow
        isLeftButton && clickCount == 1 -> TrayClickAction.ShowPopup
        else -> null
    }
} else {
    when {
        isRightButton || isPopupTrigger -> TrayClickAction.ShowPopup
        isLeftButton && clickCount >= 1 -> TrayClickAction.RestoreWindow
        else -> null
    }
}

internal val WINDOWS_TRAY_ICON_SIZES = listOf(16, 20, 24, 28, 32, 36, 40, 48, 64)
internal val WINDOWS_WINDOW_ICON_SIZES = listOf(16, 20, 24, 28, 32, 36, 40, 48, 56, 64, 72, 80, 96, 128, 256)

internal fun buildMultiResolutionWindowIcons(source: BufferedImage): List<BufferedImage> =
    WINDOWS_WINDOW_ICON_SIZES.map { size -> scaleImageProgressive(source, size, size) }

internal fun createPlatformTrayIconImage(
    baseImage: BufferedImage,
    count: Int,
    showBadge: Boolean,
    monochrome: Boolean = false,
    isDarkTheme: Boolean = true,
    os: OS = hostOs,
    coloredIconImage: BufferedImage? = null
): AwtImage {
    if (os.isMacOS) {
        val img1x = renderTrayIconImage(baseImage, count, showBadge, monochrome, isDarkTheme, os, targetHeight = 21)
        val img2x = renderTrayIconImage(baseImage, count, showBadge, monochrome, isDarkTheme, os, targetHeight = 42)
        return BaseMultiResolutionImage(img1x, img2x)
    }
    if (os.isWindows) {
        // Provide exact 1:1 resolution variants matching WTrayIconPeer's 16dp*scale target sizes (100%..300% DPI)
        // so Windows never falls back to jagged nearest-neighbor downscaling.
        val variants = WINDOWS_TRAY_ICON_SIZES.map { size ->
            renderTrayIconImage(
                baseImage = baseImage,
                count = count,
                showBadge = showBadge,
                monochrome = monochrome,
                isDarkTheme = isDarkTheme,
                os = os,
                targetHeight = size,
                coloredIconImage = coloredIconImage
            )
        }
        return BaseMultiResolutionImage(*variants.toTypedArray())
    }
    return renderTrayIconImage(
        baseImage = baseImage,
        count = count,
        showBadge = showBadge,
        monochrome = monochrome,
        isDarkTheme = isDarkTheme,
        os = os,
        coloredIconImage = coloredIconImage
    )
}

internal fun renderTrayIconImage(
    baseImage: BufferedImage,
    count: Int,
    showBadge: Boolean,
    monochrome: Boolean = false,
    isDarkTheme: Boolean = true,
    os: OS = hostOs,
    targetHeight: Int? = null,
    coloredIconImage: BufferedImage? = null
): BufferedImage {
    val foreground = if (isDarkTheme || os.isMacOS) AwtColor.WHITE else AwtColor(0x1C, 0x1B, 0x1F)

    if (os.isMacOS) {
        val sourceImage = if (monochrome) renderMonochromeSilhouette(baseImage, foreground) else baseImage
        val bounds = measureOpaqueBounds(sourceImage)
        val contentW = (bounds.maxX - bounds.minX + 1).coerceAtLeast(1)
        val contentH = (bounds.maxY - bounds.minY + 1).coerceAtLeast(1)
        val height = (targetHeight ?: maxOf(sourceImage.height, 42)).coerceAtLeast(18)
        val scale = (height * 0.58) / contentH
        val drawW = (contentW * scale).roundToInt().coerceAtLeast(1)
        val drawH = (contentH * scale).roundToInt().coerceAtLeast(1)
        val padX = (height * 0.05).roundToInt().coerceAtLeast(1)
        val drawY = (height - drawH) / 2

        if (!showBadge || count <= 0) {
            val totalWidth = drawW + padX * 2
            val out = BufferedImage(totalWidth, height, BufferedImage.TYPE_INT_ARGB)
            val g = out.createGraphics()
            try {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
                g.drawImage(
                    sourceImage,
                    padX, drawY, padX + drawW, drawY + drawH,
                    bounds.minX, bounds.minY, bounds.maxX + 1, bounds.maxY + 1,
                    null
                )
            } finally {
                g.dispose()
            }
            return out
        }

        val text = if (count > 99) "99+" else count.toString()
        val fontSize = (height * 0.62f).roundToInt().coerceAtLeast(11)
        val font = Font(Font.SANS_SERIF, Font.BOLD, fontSize)
        val measure = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB).createGraphics()
        val (gv, vb) = try {
            measure.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            val vector = font.createGlyphVector(measure.fontRenderContext, text)
            vector to vector.visualBounds
        } finally {
            measure.dispose()
        }

        val gap = (height * 0.14f).roundToInt().coerceAtLeast(3)
        val rightPad = padX
        val textW = kotlin.math.ceil(vb.width).toInt().coerceAtLeast(1)
        val totalWidth = padX + drawW + gap + textW + rightPad
        val out = BufferedImage(totalWidth, height, BufferedImage.TYPE_INT_ARGB)
        val g = out.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.drawImage(
                sourceImage,
                padX, drawY, padX + drawW, drawY + drawH,
                bounds.minX, bounds.minY, bounds.maxX + 1, bounds.maxY + 1,
                null
            )
            g.font = font
            g.color = foreground
            val textX = (padX + drawW + gap - vb.x).toFloat()
            val opticalCenterY = drawY + drawH * 0.54
            val textY = (opticalCenterY - vb.height / 2.0 - vb.y).toFloat()
            g.fill(gv.getOutline(textX, textY))
        } finally {
            g.dispose()
        }
        return out
    }

    val size = (targetHeight ?: maxOf(baseImage.width, baseImage.height, 64)).coerceAtLeast(16)
    return renderSquarePlatformTrayIcon(
        baseImage = baseImage,
        coloredIconImage = coloredIconImage,
        size = size,
        count = count,
        showBadge = showBadge,
        monochrome = monochrome,
        isDarkTheme = isDarkTheme,
        foreground = foreground
    )
}

private fun renderSquarePlatformTrayIcon(
    baseImage: BufferedImage,
    coloredIconImage: BufferedImage?,
    size: Int,
    count: Int,
    showBadge: Boolean,
    monochrome: Boolean,
    isDarkTheme: Boolean,
    foreground: AwtColor
): BufferedImage {
    // Supersample by an exact power-of-two factor so rounded corners, silhouette cutouts,
    // and corner badges stay razor-sharp after progressive 2x downscaling.
    val supersample = if (size <= 20) 8 else 4
    val hi = size * supersample
    val padPx = when {
        size >= 48 -> 2
        size >= 24 -> 1
        else -> 0
    }
    val hiPad = padPx * supersample
    val drawSize = (hi - hiPad * 2).coerceAtLeast(1)
    val arc = drawSize * 0.42f

    val canvas = BufferedImage(hi, hi, BufferedImage.TYPE_INT_ARGB)
    val g = canvas.createGraphics()
    try {
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)

        if (monochrome) {
            g.color = foreground
            g.fill(
                RoundRectangle2D.Float(
                    hiPad.toFloat(),
                    hiPad.toFloat(),
                    drawSize.toFloat(),
                    drawSize.toFloat(),
                    arc,
                    arc
                )
            )
            val cutoutMask = buildMonochromeCutoutMask(baseImage)
            if (cutoutMask != null) {
                val maskBounds = measureOpaqueBounds(cutoutMask)
                val maskW = (maskBounds.maxX - maskBounds.minX + 1).coerceAtLeast(1)
                val maskH = (maskBounds.maxY - maskBounds.minY + 1).coerceAtLeast(1)
                val maskScale = minOf((drawSize * 0.84) / maskW, (drawSize * 0.62) / maskH)
                val dw = (maskW * maskScale).roundToInt().coerceIn(1, drawSize)
                val dh = (maskH * maskScale).roundToInt().coerceIn(1, drawSize)
                val dx = hiPad + (drawSize - dw) / 2
                val dy = hiPad + (drawSize - dh) / 2
                val croppedMask = cropImage(cutoutMask, maskBounds)
                val scaledMask = scaleImageProgressive(croppedMask, dw, dh)
                g.composite = AlphaComposite.DstOut
                g.drawImage(scaledMask, dx, dy, null)
                g.composite = AlphaComposite.SrcOver
            }
        } else {
            if (coloredIconImage != null && hasOpaquePixels(coloredIconImage)) {
                val scaledTile = scaleImageProgressive(coloredIconImage, drawSize, drawSize)
                g.drawImage(scaledTile, hiPad, hiPad, null)
            } else {
                g.color = AwtColor.WHITE
                g.fill(
                    RoundRectangle2D.Float(
                        hiPad.toFloat(),
                        hiPad.toFloat(),
                        drawSize.toFloat(),
                        drawSize.toFloat(),
                        arc,
                        arc
                    )
                )
                val normalized = normalizeColoredTrayArtwork(baseImage)
                if (hasOpaquePixels(normalized)) {
                    val artBounds = measureOpaqueBounds(normalized)
                    val artW = (artBounds.maxX - artBounds.minX + 1).coerceAtLeast(1)
                    val artH = (artBounds.maxY - artBounds.minY + 1).coerceAtLeast(1)
                    val artScale = minOf((drawSize * 0.84) / artW, (drawSize * 0.62) / artH)
                    val dw = (artW * artScale).roundToInt().coerceIn(1, drawSize)
                    val dh = (artH * artScale).roundToInt().coerceIn(1, drawSize)
                    val dx = hiPad + (drawSize - dw) / 2
                    val dy = hiPad + (drawSize - dh) / 2
                    val croppedArt = cropImage(normalized, artBounds)
                    val scaledArt = scaleImageProgressive(croppedArt, dw, dh)
                    g.drawImage(scaledArt, dx, dy, null)
                }
            }
            if (!isDarkTheme) {
                val strokeWidth = supersample * (if (size >= 32) 1.25f else 1f)
                val inset = strokeWidth / 2f
                g.color = AwtColor(0x64, 0x74, 0x8B, 210)
                g.stroke = BasicStroke(strokeWidth)
                g.draw(
                    RoundRectangle2D.Float(
                        hiPad + inset,
                        hiPad + inset,
                        (drawSize - strokeWidth).coerceAtLeast(1f),
                        (drawSize - strokeWidth).coerceAtLeast(1f),
                        arc,
                        arc
                    )
                )
            }
        }

        if (showBadge && count > 0) {
            drawCornerCountBadge(
                g = g,
                canvasSize = hi,
                count = count,
                monochrome = monochrome,
                foreground = foreground
            )
        }
    } finally {
        g.dispose()
    }
    return scaleImageProgressive(canvas, size, size)
}

private fun drawCornerCountBadge(
    g: java.awt.Graphics2D,
    canvasSize: Int,
    count: Int,
    monochrome: Boolean,
    foreground: AwtColor
) {
    val text = if (count > 99) "99+" else count.toString()
    val pillH = canvasSize * 0.54f
    val fontSize = (pillH * when {
        text.length >= 3 -> 0.58f
        text.length == 2 -> 0.70f
        else -> 0.82f
    }).roundToInt().coerceAtLeast(10)
    val font = Font(Font.SANS_SERIF, Font.BOLD, fontSize)
    val gv = font.createGlyphVector(g.fontRenderContext, text)
    val vb = gv.visualBounds
    val padX = pillH * 0.24f
    val pillW = maxOf(pillH, vb.width.toFloat() + padX * 2f).coerceAtMost(canvasSize * 0.94f)
    val px = canvasSize - pillW
    val py = canvasSize - pillH

    // Punch a fully transparent separation halo around the badge so it reads cleanly over the full-size tile.
    // Explicitly reset to an opaque color because DstOut multiplies destination alpha by (1 - srcAlpha)
    // and prior light-taskbar border strokes use a translucent color.
    val ring = maxOf(2f, canvasSize * 0.065f)
    val haloArc = pillH + ring * 2f
    g.composite = AlphaComposite.DstOut
    g.color = AwtColor.WHITE
    g.fill(
        RoundRectangle2D.Float(
            px - ring,
            py - ring,
            pillW + ring * 2f,
            pillH + ring * 2f,
            haloArc,
            haloArc
        )
    )

    g.composite = AlphaComposite.SrcOver
    g.color = if (monochrome) foreground else AwtColor(0x15, 0x80, 0x3D)
    g.fill(RoundRectangle2D.Float(px, py, pillW, pillH, pillH, pillH))

    val maxTextW = (pillW - padX * 1.35f).coerceAtLeast(1f)
    val maxTextH = (pillH * 0.72f).coerceAtLeast(1f)
    val scaleX = if (vb.width > maxTextW && vb.width > 0.0) maxTextW / vb.width else 1.0
    val scaleY = if (vb.height > maxTextH && vb.height > 0.0) maxTextH / vb.height else 1.0
    val textScale = minOf(1.0, scaleX, scaleY)
    val tx = px + (pillW - vb.width * textScale) / 2.0 - vb.x * textScale
    val ty = py + (pillH - vb.height * textScale) / 2.0 - vb.y * textScale
    val transform = AffineTransform().apply {
        translate(tx, ty)
        if (textScale < 1.0) {
            scale(textScale, textScale)
        }
    }
    val glyphShape = transform.createTransformedShape(gv.getOutline(0f, 0f))

    if (monochrome) {
        g.composite = AlphaComposite.DstOut
        g.color = AwtColor.WHITE
        g.fill(glyphShape)
        g.composite = AlphaComposite.SrcOver
    } else {
        g.color = AwtColor.WHITE
        g.fill(glyphShape)
    }
}

private fun hasOpaquePixels(image: BufferedImage): Boolean {
    for (y in 0 until image.height) {
        for (x in 0 until image.width) {
            if (((image.getRGB(x, y) ushr 24) and 0xFF) > 10) return true
        }
    }
    return false
}

private fun buildMonochromeCutoutMask(baseImage: BufferedImage): BufferedImage? {
    val silhouette = renderMonochromeSilhouette(baseImage, AwtColor.WHITE)
    if (hasOpaquePixels(silhouette)) {
        return silhouette
    }
    if (!hasOpaquePixels(baseImage)) {
        return null
    }
    val w = baseImage.width
    val h = baseImage.height
    val alphaMask = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
    for (y in 0 until h) {
        for (x in 0 until w) {
            val alpha = (baseImage.getRGB(x, y) ushr 24) and 0xFF
            if (alpha > 0) {
                alphaMask.setRGB(x, y, (alpha shl 24) or 0x00FFFFFF)
            }
        }
    }
    return alphaMask
}

private fun cropImage(source: BufferedImage, bounds: OpaqueBounds): BufferedImage {
    val w = (bounds.maxX - bounds.minX + 1).coerceAtLeast(1)
    val h = (bounds.maxY - bounds.minY + 1).coerceAtLeast(1)
    if (bounds.minX == 0 && bounds.minY == 0 && w == source.width && h == source.height) {
        return source
    }
    return source.getSubimage(bounds.minX, bounds.minY, w, h)
}

private fun scaleImageProgressive(source: BufferedImage, targetW: Int, targetH: Int): BufferedImage {
    val dstW = targetW.coerceAtLeast(1)
    val dstH = targetH.coerceAtLeast(1)
    var current = source
    while (current.width > dstW * 2 || current.height > dstH * 2) {
        val nextW = (current.width / 2).coerceAtLeast(dstW)
        val nextH = (current.height / 2).coerceAtLeast(dstH)
        if (nextW == current.width && nextH == current.height) break
        val step = BufferedImage(nextW, nextH, BufferedImage.TYPE_INT_ARGB)
        val g = step.createGraphics()
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
            g.drawImage(current, 0, 0, nextW, nextH, null)
        } finally {
            g.dispose()
        }
        current = step
    }
    if (current.width == dstW && current.height == dstH) {
        return current
    }
    val out = BufferedImage(dstW, dstH, BufferedImage.TYPE_INT_ARGB)
    val g = out.createGraphics()
    try {
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY)
        g.drawImage(current, 0, 0, dstW, dstH, null)
    } finally {
        g.dispose()
    }
    return out
}

internal fun normalizeColoredTrayArtwork(baseImage: BufferedImage): BufferedImage {
    val w = baseImage.width
    val h = baseImage.height
    var maxGreenAlpha = 0
    for (y in 0 until h) {
        for (x in 0 until w) {
            val argb = baseImage.getRGB(x, y)
            val a = (argb ushr 24) and 0xFF
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            if (g - maxOf(r, b) > 12 && a > maxGreenAlpha) {
                maxGreenAlpha = a
            }
        }
    }
    // Only boost alpha when artwork body is genuinely semi-transparent (like android.png's ~137/255 alpha).
    if (maxGreenAlpha == 0 || maxGreenAlpha >= 240) return baseImage
    val boost = 255.0 / maxGreenAlpha.toDouble()
    val out = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
    for (y in 0 until h) {
        for (x in 0 until w) {
            val argb = baseImage.getRGB(x, y)
            val a = (argb ushr 24) and 0xFF
            if (a == 0) continue
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            val outAlpha = if (g - maxOf(r, b) > 4) {
                (a * boost).roundToInt().coerceIn(0, 255)
            } else {
                a
            }
            out.setRGB(x, y, (outAlpha shl 24) or (argb and 0x00FFFFFF))
        }
    }
    return out
}

private fun requestPopupActivation(window: Window? = null) {
    if (hostOs.isMacOS && Desktop.isDesktopSupported()) {
        val desktop = Desktop.getDesktop()
        if (desktop.isSupported(Desktop.Action.APP_REQUEST_FOREGROUND)) {
            runCatching { desktop.requestForeground(false) }
        }
    }
    window?.let { target ->
        target.toFront()
        target.requestFocus()
        target.requestFocusInWindow()
    }
}

private data class OpaqueBounds(val minX: Int, val minY: Int, val maxX: Int, val maxY: Int)

private fun measureOpaqueBounds(image: BufferedImage): OpaqueBounds {
    var minX = image.width
    var minY = image.height
    var maxX = -1
    var maxY = -1
    for (y in 0 until image.height) {
        for (x in 0 until image.width) {
            val alpha = (image.getRGB(x, y) ushr 24) and 0xFF
            if (alpha > 10) {
                if (x < minX) minX = x
                if (y < minY) minY = y
                if (x > maxX) maxX = x
                if (y > maxY) maxY = y
            }
        }
    }
    return if (maxX >= minX && maxY >= minY) {
        OpaqueBounds(minX, minY, maxX, maxY)
    } else {
        OpaqueBounds(0, 0, (image.width - 1).coerceAtLeast(0), (image.height - 1).coerceAtLeast(0))
    }
}

private fun renderMonochromeSilhouette(baseImage: BufferedImage, foreground: AwtColor): BufferedImage {
    val w = baseImage.width
    val h = baseImage.height
    val out = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
    val fgRgb = foreground.rgb and 0x00FFFFFF
    for (y in 0 until h) {
        for (x in 0 until w) {
            val argb = baseImage.getRGB(x, y)
            val alpha = (argb ushr 24) and 0xFF
            if (alpha == 0) continue
            val r = (argb ushr 16) and 0xFF
            val g = (argb ushr 8) and 0xFF
            val b = argb and 0xFF
            val greenDominance = g - maxOf(r, b)
            if (greenDominance <= 0) continue
            val bodyFactor = (greenDominance / 24.0).coerceIn(0.0, 1.0)
            val normalizedAlpha = (alpha * (255.0 / 136.0)).coerceAtMost(255.0)
            val outAlpha = (normalizedAlpha * bodyFactor).roundToInt().coerceIn(0, 255)
            if (outAlpha > 0) {
                out.setRGB(x, y, (outAlpha shl 24) or fgRgb)
            }
        }
    }
    return out
}

internal fun buildAdbShellTerminalCommand(
    adbExecutable: String,
    serial: String,
    os: OS = hostOs,
    hasWindowsTerminal: Boolean = hasExecutableOnSystem("wt.exe"),
    linuxTerminal: String? = findLinuxTerminal()
): List<String> {
    return when {
        os.isWindows -> {
            if (hasWindowsTerminal) {
                listOf("wt.exe", "new-tab", "--title", "ADB Shell ($serial)", adbExecutable, "-s", serial, "shell")
            } else {
                listOf(
                    "cmd.exe", "/c", "start",
                    "ADB Shell ($serial)",
                    "cmd.exe", "/k",
                    "\"$adbExecutable\" -s $serial shell"
                )
            }
        }
        os.isMacOS -> {
            val escapedAdb = adbExecutable.replace("\\", "\\\\").replace("\"", "\\\"")
            val escapedSerial = serial.replace("\\", "\\\\").replace("\"", "\\\"")
            val script = "tell application \"Terminal\" to do script \"\\\"$escapedAdb\\\" -s \\\"$escapedSerial\\\" shell\""
            listOf("osascript", "-e", script, "-e", "tell application \"Terminal\" to activate")
        }
        else -> {
            when (linuxTerminal) {
                "gnome-terminal" -> listOf("gnome-terminal", "--", adbExecutable, "-s", serial, "shell")
                "konsole" -> listOf("konsole", "-e", adbExecutable, "-s", serial, "shell")
                "xfce4-terminal" -> listOf("xfce4-terminal", "-x", adbExecutable, "-s", serial, "shell")
                "xterm" -> listOf("xterm", "-e", adbExecutable, "-s", serial, "shell")
                else -> listOf(linuxTerminal ?: "x-terminal-emulator", "-e", adbExecutable, "-s", serial, "shell")
            }
        }
    }
}

internal fun launchAdbShellTerminal(adbExecutable: String, serial: String) {
    val cmd = buildAdbShellTerminalCommand(adbExecutable, serial)
    ProcessBuilder(cmd).start()
}

private fun hasExecutableOnSystem(name: String): Boolean {
    val pathDirs = System.getenv("PATH")?.split(File.pathSeparator).orEmpty()
    if (pathDirs.any { dir ->
            dir.isNotBlank() && runCatching {
                val candidate = Path.of(dir, name)
                Files.isRegularFile(candidate) && (hostOs.isWindows || Files.isExecutable(candidate))
            }.getOrDefault(false)
        }) {
        return true
    }
    if (hostOs.isWindows && name.equals("wt.exe", ignoreCase = true)) {
        val localAppData = System.getenv("LocalAppData")
        if (!localAppData.isNullOrBlank()) {
            return runCatching { Files.isRegularFile(Path.of(localAppData, "Microsoft", "WindowsApps", "wt.exe")) }
                .getOrDefault(false)
        }
    }
    return false
}

private fun findLinuxTerminal(): String? {
    if (!hostOs.isLinux) return null
    val candidates = listOf("x-terminal-emulator", "gnome-terminal", "konsole", "xfce4-terminal", "xterm")
    return candidates.firstOrNull(::hasExecutableOnSystem)
}


