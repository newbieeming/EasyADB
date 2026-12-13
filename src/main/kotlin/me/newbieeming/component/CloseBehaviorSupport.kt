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
import me.newbieeming.model.Theme
import me.newbieeming.screen.navigation.AppRoute
import me.newbieeming.screen.navigation.CustomerRoute
import me.newbieeming.screen.navigation.FileRoute
import me.newbieeming.screen.navigation.HomeRoute
import me.newbieeming.screen.navigation.NaviRoute
import me.newbieeming.screen.navigation.SettingsRoute
import me.newbieeming.theme.desktopColorScheme
import org.jetbrains.skiko.OS
import org.jetbrains.skiko.hostOs
import java.awt.BasicStroke
import java.awt.Color as AwtColor
import java.awt.Font
import java.awt.GraphicsEnvironment
import java.awt.MouseInfo
import java.awt.RenderingHints
import java.awt.SystemTray
import java.awt.Toolkit
import java.awt.TrayIcon
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.WindowEvent
import java.awt.event.WindowFocusListener
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import javax.swing.SwingUtilities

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

    var trayIconState by remember { mutableStateOf<TrayIcon?>(null) }
    var popupVisible by remember { mutableStateOf(false) }
    val popupWidthDp = 456
    val popupHeightDp = 216
    val popupState = rememberDialogState(width = popupWidthDp.dp, height = popupHeightDp.dp)

    LaunchedEffect(trayIconState, onlineCount, showBadge) {
        val icon = trayIconState ?: return@LaunchedEffect
        val base = baseImage ?: return@LaunchedEffect
        icon.image = renderTrayIconImage(base, onlineCount, showBadge)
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
                window.toFront()
                window.requestFocus()
                val focusListener = object : WindowFocusListener {
                    override fun windowGainedFocus(e: WindowEvent?) = Unit
                    override fun windowLostFocus(e: WindowEvent?) {
                        popupVisible = false
                    }
                }
                window.addWindowFocusListener(focusListener)
                onDispose {
                    window.removeWindowFocusListener(focusListener)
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
        val trayIcon = TrayIcon(renderTrayIconImage(image, initialCount, showBadge), "EasyADB", null).apply {
            isImageAutoSize = true
            addActionListener { SwingUtilities.invokeLater { snapshotState.value.onRestore(null) } }
            addMouseListener(object : MouseAdapter() {
                override fun mousePressed(e: MouseEvent) = handleMouse(e)
                override fun mouseReleased(e: MouseEvent) = handleMouse(e)
                override fun mouseClicked(e: MouseEvent) {
                    if (SwingUtilities.isLeftMouseButton(e) && e.clickCount == 1) {
                        SwingUtilities.invokeLater { snapshotState.value.onRestore(null) }
                    }
                }

                private fun handleMouse(e: MouseEvent) {
                    if (e.isPopupTrigger) {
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
                            popupVisible = true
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
    val dark = isSystemInDarkTheme()
    val baseColor = if (dark) Theme.Night.color else Theme.Light.color
    val scheme = baseColor.desktopColorScheme()
    var deviceMenuExpanded by remember { mutableStateOf(false) }

    MaterialTheme(colorScheme = scheme) {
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

internal fun renderTrayIconImage(
    baseImage: BufferedImage,
    count: Int,
    showBadge: Boolean
): BufferedImage {
    if (!showBadge || count <= 0) return baseImage
    val size = maxOf(baseImage.width, baseImage.height, 64)
    val out = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
    val g = out.createGraphics()
    try {
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        val iconSize = (size * 0.78f).toInt()
        val iconY = size - iconSize
        g.drawImage(baseImage, 0, iconY, iconSize, iconSize, null)

        val text = if (count > 99) "99+" else count.toString()
        val fontSize = (size * 0.45f).toInt().coerceAtLeast(14)
        g.font = Font(Font.SANS_SERIF, Font.BOLD, fontSize)
        val fm = g.fontMetrics
        val textW = fm.stringWidth(text)
        val badgeH = (size * 0.54f).toInt().coerceAtLeast(18)
        val badgeW = maxOf(badgeH, textW + (size * 0.18f).toInt())
        val x = size - badgeW
        val y = 0
        val arc = badgeH

        g.color = AwtColor(0xD9, 0x30, 0x25)
        g.fillRoundRect(x, y, badgeW, badgeH, arc, arc)
        g.color = AwtColor.WHITE
        g.stroke = BasicStroke((size * 0.045f).coerceAtLeast(1.5f))
        g.drawRoundRect(x, y, badgeW - 1, badgeH - 1, arc, arc)

        g.color = AwtColor.WHITE
        val textX = x + (badgeW - textW) / 2
        val textY = y + (badgeH - fm.height) / 2 + fm.ascent
        g.drawString(text, textX, textY)
    } finally {
        g.dispose()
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


