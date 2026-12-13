package me.newbieeming.screen.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.android.ddmlib.IDevice
import me.newbieeming.Config
import me.newbieeming.component.DetailField
import me.newbieeming.component.TooltipIconButton
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.ClipboardUtil
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.screen.empty.EmptyScreen
import me.newbieeming.screen.tasks.fileSize
import java.text.NumberFormat

@Composable
fun HomeScreen(onOpenFiles: () -> Unit, onOpenTasks: () -> Unit, viewModel: HomeViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    val activeDevice by DeviceManager.device.collectAsState()
    val device = state.device
    if (device == null || device !== activeDevice) {
        EmptyScreen()
        return
    }

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val wide = maxWidth >= 780.dp
        Column(
            Modifier.widthIn(max = 1240.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (wide) {
                Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                        DeviceOverview(state)
                        StorageSummary(state.storage, onOpenFiles, onOpenTasks)
                        DeviceActions(state, viewModel::onEvent, Modifier.fillMaxWidth())
                    }
                    DeviceControls(state, viewModel::onEvent, Modifier.width(332.dp).fillMaxHeight())
                }
            } else {
                DeviceOverview(state)
                StorageSummary(state.storage, onOpenFiles, onOpenTasks)
                DeviceActions(state, viewModel::onEvent, Modifier.fillMaxWidth())
                DeviceControls(state, viewModel::onEvent, Modifier.fillMaxWidth())
            }
        }
    }
    state.currentActivity?.let { activity ->
        val dismiss = { viewModel.onEvent(HomeUiEvent.AppOperation.ClearCurrentActivity) }
        AlertDialog(
            onDismissRequest = dismiss,
            title = { Text(uiString("home.currentActivity")) },
            text = {
                SelectionContainer {
                    Text(activity.ifBlank { uiString("device.unknown") })
                }
            },
            confirmButton = { TextButton(onClick = dismiss) { Text(uiString("action.close")) } }
        )
    }
}

@Composable
private fun StorageSummary(storage: HomeStorage?, onOpenFiles: () -> Unit, onOpenTasks: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.medium, color = colors.surfaceContainerLow) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Row(Modifier.weight(1f).widthIn(min = 148.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Storage, null, modifier = Modifier.size(20.dp), tint = colors.onSurfaceVariant)
                    Spacer(Modifier.width(8.dp))
                    Text(uiString("home.storage"), style = MaterialTheme.typography.titleSmall)
                }
                TextButton(onClick = onOpenFiles) { ActionLabel(Icons.Outlined.FolderOpen, uiString("home.openFiles")) }
                TextButton(onClick = onOpenTasks) { ActionLabel(Icons.AutoMirrored.Outlined.Assignment, uiString("tasks.title")) }
            }
            if (storage != null) {
                val ratio = storage.used.toDouble() / storage.capacity
                LinearProgressIndicator(progress = { ratio.toFloat() }, modifier = Modifier.fillMaxWidth())
                Text(
                    uiString("home.storage.usedAndAvailable", fileSize(storage.used), fileSize(storage.capacity), fileSize(storage.available)),
                    modifier = Modifier.padding(top = 6.dp, bottom = 6.dp),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
                )
            } else {
                Text(
                    uiString("home.storage.unavailable"), modifier = Modifier.padding(bottom = 6.dp),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun DeviceOverview(state: HomeUiState) {
    val info = state.details
    val unknown = uiString("device.unknown")
    val serial = state.device?.serialNumber.orEmpty()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val name = info?.name?.removeSuffix("-$serial").orEmpty()
            Text(name.ifBlank { serial }, style = MaterialTheme.typography.headlineSmall)
            if (name.isNotBlank() && name != serial) {
                SelectionContainer {
                    Text(serial, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val android = listOfNotNull(info?.androidVersion, info?.apiLevel?.let { uiString("device.apiValue", it) }).joinToString(" · ")
            DeviceMetric("Android", android.ifBlank { "—" })
            val battery = state.batteryLevel?.toIntOrNull()?.let { NumberFormat.getPercentInstance(Config.locale).format(it / 100.0) }
            DeviceMetric(uiString("device.battery"), battery ?: "—")
            DeviceMetric(uiString("device.screenInfo"), state.wmSize.orEmpty().ifBlank { "—" })
            DeviceMetric(uiString("device.memoryInfo"), state.memory.orEmpty().ifBlank { "—" })
        }
        HorizontalDivider()
        FlowRow(
            Modifier.fillMaxWidth(), maxItemsInEachRow = 2,
            horizontalArrangement = Arrangement.spacedBy(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DetailField(uiString("device.cpuInfo"), info?.cpu ?: unknown, Modifier.weight(1f).widthIn(min = 180.dp))
            val ip = state.ipAddress.orEmpty()
            Column(Modifier.weight(1f).widthIn(min = 170.dp)) {
                Text(
                    uiString("device.ipAddress"), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SelectionContainer { Text(ip.ifBlank { unknown }, style = MaterialTheme.typography.bodyMedium) }
                    if (ip.isNotBlank()) {
                        TooltipIconButton(
                            tooltip = uiString("device.copyIp"),
                            onClick = { ClipboardUtil.setSysClipboardText(ip) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Outlined.ContentCopy, uiString("device.copyIp"), modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            DetailField(uiString("device.buildInfo"), info?.build ?: unknown, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun DeviceMetric(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun DeviceActions(state: HomeUiState, onEvent: (HomeUiEvent) -> Unit, modifier: Modifier) {
    var pendingAction by remember { mutableStateOf<Pair<HomeActionItem, IDevice>?>(null) }
    val execute: (HomeActionItem) -> Unit = { item ->
        state.device?.let { device ->
            if (item.needsConfirmation) pendingAction = item to device
            else if (DeviceManager.device.value === device) onEvent(HomeUiEvent.Action.ExecuteAction(item.action))
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(uiString("home.quickActions"), style = MaterialTheme.typography.titleMedium)
        FlowRow(
            Modifier.fillMaxWidth(), maxItemsInEachRow = 2,
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            for (action in shortcutActions.mapNotNull { key -> state.actionList.firstOrNull { it.action == key } }) {
                Column(Modifier.weight(1f).widthIn(min = 208.dp)) {
                    ListItem(
                        onClick = { execute(action) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 38.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        leadingContent = { Icon(action.icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    ) { Text(uiString(action.titleKey)) }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                }
            }
        }
    }
    pendingAction?.let { (item, device) ->
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            title = { Text(uiString(item.titleKey)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(uiString(item.confirmationMessageKey ?: item.titleKey))
                    Text(device.serialNumber, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingAction = null
                    if (DeviceManager.device.value === device) onEvent(HomeUiEvent.Action.ExecuteAction(item.action))
                }) { Text(uiString("button.confirm")) }
            },
            dismissButton = { TextButton(onClick = { pendingAction = null }) { Text(uiString("button.cancel")) } }
        )
    }
}

private val shortcutActions = listOf(
    HomeAction.SCREENSHOT, HomeAction.CURRENT_ACTIVITY, HomeAction.NATIVE_SETTINGS,
    HomeAction.WIFI_ADB, HomeAction.REBOOT, HomeAction.CLEAR_LOGCAT,
    HomeAction.NOTIFICATION_ACCESS, HomeAction.ACCESSIBILITY_SETTINGS
)

private val statusBarActions = setOf(HomeAction.SHOW_STATUSBAR, HomeAction.HIDE_STATUSBAR)

private val displayActions = setOf(
    HomeAction.POINTER_LOCATION_ON, HomeAction.POINTER_LOCATION_OFF,
    HomeAction.SHOW_TOUCHES_ON, HomeAction.SHOW_TOUCHES_OFF
)

@Composable
private fun DeviceControls(
    state: HomeUiState, onEvent: (HomeUiEvent) -> Unit, modifier: Modifier
) {
    val press: (Int) -> Unit = { key ->
        if (DeviceManager.device.value === state.device) onEvent(HomeUiEvent.DeviceControl.InputKey(key))
    }
    Surface(modifier, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(
            Modifier.fillMaxHeight().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(uiString("home.deviceControls"), style = MaterialTheme.typography.titleMedium)
            Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) { DirectionPad(press) }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                HorizontalDivider()
                ControlButtons(state.keyEventList.take(4), press)
                HorizontalDivider()
                ControlButtons(state.keyEventList.drop(4), press)
                HorizontalDivider()
                ActionButtonGrid(
                    items = state.actionList.filter { it.action in statusBarActions },
                    onClick = { item ->
                        if (DeviceManager.device.value === state.device) onEvent(HomeUiEvent.Action.ExecuteAction(item.action))
                    }
                )
                HorizontalDivider()
                ActionButtonGrid(
                    items = state.actionList.filter { it.action in displayActions },
                    onClick = { item ->
                        if (DeviceManager.device.value === state.device) onEvent(HomeUiEvent.Action.ExecuteAction(item.action))
                    }
                )
            }
        }
    }
}

@Composable
private fun DirectionPad(press: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = CircleShape,
        color = colors.surfaceContainerHighest,
        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.5f)),
        tonalElevation = 1.dp
    ) {
        Box(Modifier.size(172.dp).padding(6.dp)) {
            DirectionButton(Icons.Rounded.KeyboardArrowUp, "home.direction.up", Modifier.align(Alignment.TopCenter)) { press(19) }
            DirectionButton(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "home.direction.left", Modifier.align(Alignment.CenterStart)) { press(21) }
            FilledIconButton(
                onClick = { press(23) },
                modifier = Modifier.align(Alignment.Center).size(56.dp),
                shape = CircleShape,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary
                )
            ) {
                Text(
                    text = "OK",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
            DirectionButton(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "home.direction.right", Modifier.align(Alignment.CenterEnd)) { press(22) }
            DirectionButton(Icons.Rounded.KeyboardArrowDown, "home.direction.down", Modifier.align(Alignment.BottomCenter)) { press(20) }
        }
    }
}

@Composable
private fun ActionButtonGrid(items: List<HomeActionItem>, onClick: (HomeActionItem) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(), maxItemsInEachRow = 2,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (item in items) {
            TextButton(
                onClick = { onClick(item) },
                modifier = Modifier.weight(1f).widthIn(min = 126.dp).height(36.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    ActionLabel(item.icon, uiString(item.titleKey))
                }
            }
        }
    }
}

@Composable
private fun ControlButtons(keys: List<Triple<String, ImageVector, Int>>, press: (Int) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(), maxItemsInEachRow = 2,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for ((label, icon, key) in keys) {
            TextButton(
                onClick = { press(key) },
                modifier = Modifier.weight(1f).widthIn(min = 126.dp).height(36.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    ActionLabel(icon, label)
                }
            }
        }
    }
}

@Composable
private fun DirectionButton(icon: ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = modifier.size(46.dp)) {
        Icon(icon, uiString(label), modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun RowScope.ActionLabel(icon: ImageVector, label: String) {
    Icon(icon, null, modifier = Modifier.size(18.dp))
    Spacer(Modifier.width(6.dp))
    Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
