package me.newbieeming.screen.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.android.ddmlib.IDevice
import kotlinx.coroutines.launch
import me.newbieeming.Config
import me.newbieeming.LocalSnackbarHostState
import me.newbieeming.component.DesktopTooltip
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.ClipboardUtil
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.screen.empty.EmptyScreen
import me.newbieeming.screen.tasks.fileSize
import me.newbieeming.theme.DesktopTokens
import me.newbieeming.theme.LocalDesktopTokens
import java.text.NumberFormat
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    onOpenFiles: () -> Unit,
    @Suppress("UNUSED_PARAMETER") onOpenTasks: () -> Unit,
    onOpenSettings: () -> Unit = {},
    viewModel: HomeViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val activeDevice by DeviceManager.device.collectAsState()
    val device = state.device
    if (device == null || device !== activeDevice) {
        EmptyScreen(onOpenSettings = onOpenSettings)
        return
    }

    val tokens = LocalDesktopTokens.current
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val copiedMessage = uiString("home.copied")
    val copyToClipboard: (String) -> Unit = { value ->
        ClipboardUtil.setSysClipboardText(value)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(copiedMessage)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(tokens.canvas)) {
        val wide = maxWidth >= 780.dp
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                LeftWorkbenchPane(
                    state = state,
                    tokens = tokens,
                    onOpenFiles = onOpenFiles,
                    onCopy = copyToClipboard,
                    onEvent = viewModel::onEvent,
                    modifier = Modifier
                        .weight(0.61f)
                        .fillMaxHeight()
                        .background(tokens.canvas)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 28.dp)
                )
                VerticalDivider(thickness = 1.dp, color = tokens.rule)
                RightControlsPane(
                    state = state,
                    tokens = tokens,
                    onEvent = viewModel::onEvent,
                    modifier = Modifier
                        .weight(0.39f)
                        .fillMaxHeight()
                        .background(tokens.panel)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                )
            }
        } else {
            Column(Modifier.fillMaxSize().background(tokens.canvas).verticalScroll(rememberScrollState())) {
                LeftWorkbenchPane(
                    state = state,
                    tokens = tokens,
                    onOpenFiles = onOpenFiles,
                    onCopy = copyToClipboard,
                    onEvent = viewModel::onEvent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(tokens.canvas)
                        .padding(horizontal = 24.dp, vertical = 18.dp)
                )
                HorizontalDivider(thickness = 1.dp, color = tokens.rule)
                RightControlsPane(
                    state = state,
                    tokens = tokens,
                    onEvent = viewModel::onEvent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(tokens.panel)
                        .padding(horizontal = 20.dp, vertical = 18.dp)
                )
            }
        }
    }

    state.currentActivity?.let { activity ->
        val dismiss = { viewModel.onEvent(HomeUiEvent.AppOperation.ClearCurrentActivity) }
        AlertDialog(
            onDismissRequest = dismiss,
            containerColor = tokens.card,
            titleContentColor = tokens.ink,
            textContentColor = tokens.ink,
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
private fun LeftWorkbenchPane(
    state: HomeUiState,
    tokens: DesktopTokens,
    onOpenFiles: () -> Unit,
    onCopy: (String) -> Unit,
    onEvent: (HomeUiEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        DeviceHeaderSection(state = state, tokens = tokens, onCopy = onCopy)
        HorizontalDivider(thickness = 1.dp, color = tokens.rule)
        TabularMetricsStrip(state = state, tokens = tokens)
        HorizontalDivider(thickness = 1.dp, color = tokens.rule)
        HardwareSpecRows(state = state, tokens = tokens, onCopy = onCopy)
        HorizontalDivider(thickness = 1.dp, color = tokens.rule)
        StorageSection(storage = state.storage, tokens = tokens, onOpenFiles = onOpenFiles)
        HorizontalDivider(thickness = 1.dp, color = tokens.rule)
        QuickActionsSection(state = state, tokens = tokens, onEvent = onEvent)
    }
}

@Composable
private fun DeviceHeaderSection(
    state: HomeUiState,
    tokens: DesktopTokens,
    onCopy: (String) -> Unit
) {
    val serial = state.device?.serialNumber.orEmpty()
    val modelName = state.details?.name?.removeSuffix("-$serial").orEmpty().ifBlank { serial }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = modelName.ifBlank { uiString("device.unknown") },
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = tokens.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = tokens.statusOnlineSoft
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(tokens.statusOnline)
                    )
                    Text(
                        text = uiString(if (state.isWireless) "home.wifiOnline" else "home.usbOnline"),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = tokens.statusOnline,
                        maxLines = 1
                    )
                }
            }
        }

        if (serial.isNotBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SelectionContainer {
                    Text(
                        text = serial,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = tokens.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                CopyIconButton(
                    tooltip = uiString("home.copySerial"),
                    tokens = tokens,
                    onClick = { onCopy(serial) }
                )
            }
        }
    }
}

@Composable
private fun TabularMetricsStrip(state: HomeUiState, tokens: DesktopTokens) {
    val info = state.details
    val android = listOfNotNull(
        info?.androidVersion,
        info?.apiLevel?.let { uiString("device.apiValue", it) }
    ).joinToString(" · ").ifBlank { "—" }
    val battery = state.batteryLevel?.toIntOrNull()?.let {
        NumberFormat.getPercentInstance(Config.locale).format(it / 100.0)
    } ?: "—"
    val screen = state.wmSize.orEmpty().ifBlank { "—" }
    val memory = state.memory.orEmpty().ifBlank { "—" }

    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        MetricColumn(
            label = "Android",
            value = android,
            tokens = tokens,
            modifier = Modifier.weight(1f).padding(end = 12.dp)
        )
        VerticalDivider(
            thickness = 1.dp,
            color = tokens.rule,
            modifier = Modifier.padding(vertical = 2.dp)
        )
        MetricColumn(
            label = uiString("device.battery"),
            value = battery,
            tokens = tokens,
            modifier = Modifier.weight(0.7f).padding(horizontal = 12.dp)
        )
        VerticalDivider(
            thickness = 1.dp,
            color = tokens.rule,
            modifier = Modifier.padding(vertical = 2.dp)
        )
        MetricColumn(
            label = uiString("device.screenInfo"),
            value = screen,
            tokens = tokens,
            modifier = Modifier.weight(1.3f).padding(horizontal = 12.dp)
        )
        VerticalDivider(
            thickness = 1.dp,
            color = tokens.rule,
            modifier = Modifier.padding(vertical = 2.dp)
        )
        MetricColumn(
            label = uiString("device.memoryInfo"),
            value = memory,
            tokens = tokens,
            modifier = Modifier.weight(0.7f).padding(start = 12.dp)
        )
    }
}

@Composable
private fun MetricColumn(
    label: String,
    value: String,
    tokens: DesktopTokens,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = tokens.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = tokens.ink,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun HardwareSpecRows(
    state: HomeUiState,
    tokens: DesktopTokens,
    onCopy: (String) -> Unit
) {
    val unknown = uiString("device.unknown")
    val cpu = state.details?.cpu?.takeIf { it.isNotBlank() } ?: unknown
    val ip = state.ipAddress.orEmpty()
    val build = state.details?.build?.takeIf { it.isNotBlank() } ?: unknown

    Column(Modifier.fillMaxWidth()) {
        SpecRow(label = uiString("device.cpuInfo"), tokens = tokens) {
            SelectionContainer {
                Text(
                    text = cpu,
                    fontSize = 12.sp,
                    color = tokens.ink,
                    textAlign = TextAlign.End,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = tokens.rule.copy(alpha = 0.6f))
        SpecRow(label = uiString("device.ipAddress"), tokens = tokens) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SelectionContainer {
                    Text(
                        text = ip.ifBlank { unknown },
                        fontSize = 12.sp,
                        fontFamily = if (ip.isNotBlank()) FontFamily.Monospace else FontFamily.Default,
                        color = tokens.ink,
                        textAlign = TextAlign.End,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                    )
                }
                if (ip.isNotBlank()) {
                    CopyIconButton(
                        tooltip = uiString("device.copyIp"),
                        tokens = tokens,
                        onClick = { onCopy(ip) }
                    )
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = tokens.rule.copy(alpha = 0.6f))
        SpecRow(label = uiString("device.buildInfo"), tokens = tokens) {
            SelectionContainer {
                Text(
                    text = build,
                    fontSize = 12.sp,
                    color = tokens.ink,
                    textAlign = TextAlign.End,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                )
            }
        }
    }
}

@Composable
private fun SpecRow(
    label: String,
    tokens: DesktopTokens,
    valueContent: @Composable () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = tokens.muted,
            modifier = Modifier.padding(end = 16.dp)
        )
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterEnd
        ) {
            valueContent()
        }
    }
}

@Composable
private fun CopyIconButton(
    tooltip: String,
    tokens: DesktopTokens,
    onClick: () -> Unit
) {
    DesktopTooltip(text = tooltip) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(tokens.controlRadius))
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.ContentCopy,
                contentDescription = tooltip,
                tint = tokens.muted,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
private fun StorageSection(
    storage: HomeStorage?,
    tokens: DesktopTokens,
    onOpenFiles: () -> Unit
) {
    val ratio = storage?.let { (it.used.toFloat() / it.capacity.toFloat()).coerceIn(0f, 1f) }
    val isHighUsage = ratio != null && ratio >= 0.85f

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Storage,
                    contentDescription = null,
                    tint = tokens.muted,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = uiString("home.storage"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = tokens.ink
                )
                if (ratio != null) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (isHighUsage) tokens.statusDangerSoft else tokens.accentSoft
                    ) {
                        Text(
                            text = "${(ratio * 100).roundToInt()}%",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isHighUsage) tokens.statusDanger else tokens.accent,
                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Surface(
                onClick = onOpenFiles,
                shape = RoundedCornerShape(tokens.controlRadius),
                color = tokens.card,
                border = BorderStroke(1.dp, tokens.rule),
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
            ) {
                Text(
                    text = "${uiString("home.openFiles")} →",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = tokens.ink,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        if (storage != null && ratio != null) {
            val fillColor = if (isHighUsage) tokens.statusDanger else tokens.accent
            Row(
                modifier = Modifier.fillMaxWidth().height(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (ratio > 0f) {
                    Box(
                        modifier = Modifier
                            .weight(ratio.coerceIn(0.01f, 1f))
                            .fillMaxHeight()
                            .background(fillColor, RoundedCornerShape(3.dp))
                    )
                }
                if (ratio in 0.01f..0.99f) {
                    Spacer(Modifier.width(2.dp))
                }
                if (ratio < 0.999f) {
                    Box(
                        modifier = Modifier
                            .weight((1f - ratio).coerceAtLeast(0.001f))
                            .fillMaxHeight()
                            .background(tokens.controlFill, RoundedCornerShape(3.dp))
                            .border(1.dp, tokens.rule, RoundedCornerShape(3.dp))
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = uiString("home.storage.used", fileSize(storage.used)),
                    fontSize = 11.sp,
                    color = tokens.muted,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                )
                Text(
                    text = uiString(
                        "home.storage.availableOfTotal",
                        fileSize(storage.available),
                        fileSize(storage.capacity)
                    ),
                    fontSize = 11.sp,
                    color = tokens.muted,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                )
            }
        } else {
            Text(
                text = uiString("home.storage.unavailable"),
                fontSize = 12.sp,
                color = tokens.muted
            )
        }
    }
}

private val shortcutActions = listOf(
    HomeAction.SCREENSHOT,
    HomeAction.CURRENT_ACTIVITY,
    HomeAction.NATIVE_SETTINGS,
    HomeAction.WIFI_ADB,
    HomeAction.NOTIFICATION_ACCESS,
    HomeAction.ACCESSIBILITY_SETTINGS,
    HomeAction.CLEAR_LOGCAT,
    HomeAction.REBOOT
)

@Composable
private fun QuickActionsSection(
    state: HomeUiState,
    tokens: DesktopTokens,
    onEvent: (HomeUiEvent) -> Unit
) {
    var pendingAction by remember { mutableStateOf<Pair<HomeActionItem, IDevice>?>(null) }
    val execute: (HomeActionItem) -> Unit = { item ->
        state.device?.let { device ->
            if (item.needsConfirmation) {
                pendingAction = item to device
            } else if (DeviceManager.device.value === device) {
                onEvent(HomeUiEvent.Action.ExecuteAction(item.action))
            }
        }
    }

    val actions = shortcutActions.mapNotNull { key ->
        state.actionList.firstOrNull { it.action == key }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = uiString("home.quickActions"),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = tokens.ink
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            actions.chunked(4).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEach { item ->
                        val isReboot = item.action == HomeAction.REBOOT
                        Surface(
                            onClick = { execute(item) },
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .pointerHoverIcon(PointerIcon.Hand),
                            shape = RoundedCornerShape(tokens.controlRadius),
                            color = if (isReboot) tokens.statusDangerSoft else tokens.card,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isReboot) tokens.statusDanger.copy(alpha = 0.55f) else tokens.rule
                            )
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = null,
                                    tint = if (isReboot) tokens.statusDanger else tokens.muted,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = uiString(item.titleKey),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isReboot) tokens.statusDanger else tokens.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    repeat(4 - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }

    pendingAction?.let { (item, device) ->
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            containerColor = tokens.card,
            titleContentColor = tokens.ink,
            textContentColor = tokens.ink,
            title = { Text(uiString(item.titleKey)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(uiString(item.confirmationMessageKey ?: item.titleKey))
                    Text(
                        text = device.serialNumber,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = tokens.muted
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingAction = null
                    if (DeviceManager.device.value === device) {
                        onEvent(HomeUiEvent.Action.ExecuteAction(item.action))
                    }
                }) { Text(uiString("button.confirm")) }
            },
            dismissButton = {
                TextButton(onClick = { pendingAction = null }) { Text(uiString("button.cancel")) }
            }
        )
    }
}

@Composable
private fun RightControlsPane(
    state: HomeUiState,
    tokens: DesktopTokens,
    onEvent: (HomeUiEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val focusRequester = remember { FocusRequester() }
    var hasFocus by remember { mutableStateOf(false) }

    val press: (Int) -> Unit = { key ->
        if (DeviceManager.device.value === state.device) {
            onEvent(HomeUiEvent.DeviceControl.InputKey(key))
        }
    }
    val executeAction: (HomeAction) -> Unit = { action ->
        if (DeviceManager.device.value === state.device) {
            onEvent(HomeUiEvent.Action.ExecuteAction(action))
        }
    }

    Column(
        modifier = modifier
            .focusRequester(focusRequester)
            .onFocusChanged { hasFocus = it.hasFocus }
            .focusable()
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    val keyCode = when (event.key) {
                        Key.DirectionUp -> 19
                        Key.DirectionDown -> 20
                        Key.DirectionLeft -> 21
                        Key.DirectionRight -> 22
                        Key.Enter, Key.NumPadEnter -> 23
                        else -> null
                    }
                    if (keyCode != null) {
                        press(keyCode)
                        true
                    } else {
                        false
                    }
                } else {
                    false
                }
            },
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = uiString("home.deviceControls"),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = tokens.ink
            )
            Text(
                text = uiString("home.keyboardHint"),
                fontSize = 11.sp,
                color = if (hasFocus) tokens.accent else tokens.muted
            )
        }

        Box(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            DirectionPad(
                tokens = tokens,
                focused = hasFocus,
                onPress = { key ->
                    focusRequester.requestFocus()
                    press(key)
                },
                onFocus = { focusRequester.requestFocus() }
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            state.keyEventList.take(4).chunked(2).forEach { rowKeys ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowKeys.forEach { (label, icon, key) ->
                        Surface(
                            onClick = { press(key) },
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .pointerHoverIcon(PointerIcon.Hand),
                            shape = RoundedCornerShape(tokens.controlRadius),
                            color = tokens.card,
                            border = BorderStroke(1.dp, tokens.rule)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = tokens.muted,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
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
                    }
                    repeat(2 - rowKeys.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = tokens.rule)

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            StepperRow(
                label = uiString("home.volume"),
                decreaseLabel = uiString("key.volumeDown"),
                increaseLabel = uiString("key.volumeUp"),
                tokens = tokens,
                onDecrease = { press(25) },
                onIncrease = { press(24) }
            )
            StepperRow(
                label = uiString("home.brightness"),
                decreaseLabel = uiString("key.brightnessDown"),
                increaseLabel = uiString("key.brightnessUp"),
                tokens = tokens,
                onDecrease = { press(220) },
                onIncrease = { press(221) }
            )
        }

        HorizontalDivider(thickness = 1.dp, color = tokens.rule)

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = uiString("home.statusBar"),
                    fontSize = 12.sp,
                    color = tokens.ink
                )
                StatusBarSegmentedControl(
                    tokens = tokens,
                    onExpand = { executeAction(HomeAction.SHOW_STATUSBAR) },
                    onCollapse = { executeAction(HomeAction.HIDE_STATUSBAR) }
                )
            }

            ToggleControlRow(
                label = uiString("home.pointerLocation"),
                checked = state.pointerLocation,
                tokens = tokens,
                onCheckedChange = { checked ->
                    executeAction(if (checked) HomeAction.POINTER_LOCATION_ON else HomeAction.POINTER_LOCATION_OFF)
                }
            )

            ToggleControlRow(
                label = uiString("home.showTouches"),
                checked = state.showTouches,
                tokens = tokens,
                onCheckedChange = { checked ->
                    executeAction(if (checked) HomeAction.SHOW_TOUCHES_ON else HomeAction.SHOW_TOUCHES_OFF)
                }
            )
        }
    }
}

@Composable
private fun DirectionPad(
    tokens: DesktopTokens,
    focused: Boolean,
    onPress: (Int) -> Unit,
    onFocus: () -> Unit
) {
    val padInteraction = remember { MutableInteractionSource() }
    Surface(
        shape = CircleShape,
        color = tokens.card,
        border = BorderStroke(1.dp, if (focused) tokens.accent.copy(alpha = 0.7f) else tokens.rule),
        modifier = Modifier
            .size(156.dp)
            .clickable(interactionSource = padInteraction, indication = null, onClick = onFocus)
    ) {
        Box(Modifier.fillMaxSize().padding(6.dp)) {
            DirectionArrowButton(
                icon = Icons.Rounded.KeyboardArrowUp,
                label = uiString("home.direction.up"),
                tokens = tokens,
                modifier = Modifier.align(Alignment.TopCenter),
                onClick = { onPress(19) }
            )
            DirectionArrowButton(
                icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                label = uiString("home.direction.left"),
                tokens = tokens,
                modifier = Modifier.align(Alignment.CenterStart),
                onClick = { onPress(21) }
            )
            Surface(
                onClick = { onPress(23) },
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(50.dp)
                    .pointerHoverIcon(PointerIcon.Hand),
                shape = CircleShape,
                color = tokens.accent
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "OK",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = tokens.onAccent
                    )
                }
            }
            DirectionArrowButton(
                icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                label = uiString("home.direction.right"),
                tokens = tokens,
                modifier = Modifier.align(Alignment.CenterEnd),
                onClick = { onPress(22) }
            )
            DirectionArrowButton(
                icon = Icons.Rounded.KeyboardArrowDown,
                label = uiString("home.direction.down"),
                tokens = tokens,
                modifier = Modifier.align(Alignment.BottomCenter),
                onClick = { onPress(20) }
            )
        }
    }
}

@Composable
private fun DirectionArrowButton(
    icon: ImageVector,
    label: String,
    tokens: DesktopTokens,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .size(42.dp)
            .clip(CircleShape)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tokens.ink,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun StepperRow(
    label: String,
    decreaseLabel: String,
    increaseLabel: String,
    tokens: DesktopTokens,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = tokens.ink
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StepperButton(
                icon = Icons.Outlined.Remove,
                contentDescription = decreaseLabel,
                tokens = tokens,
                onClick = onDecrease
            )
            StepperButton(
                icon = Icons.Outlined.Add,
                contentDescription = increaseLabel,
                tokens = tokens,
                onClick = onIncrease
            )
        }
    }
}

@Composable
private fun StepperButton(
    icon: ImageVector,
    contentDescription: String,
    tokens: DesktopTokens,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .size(28.dp)
            .pointerHoverIcon(PointerIcon.Hand),
        shape = RoundedCornerShape(tokens.controlRadius),
        color = tokens.card,
        border = BorderStroke(1.dp, tokens.rule)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tokens.ink,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun StatusBarSegmentedControl(
    tokens: DesktopTokens,
    onExpand: () -> Unit,
    onCollapse: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(tokens.controlRadius),
        color = tokens.card,
        border = BorderStroke(1.dp, tokens.rule)
    ) {
        Row(
            modifier = Modifier.height(28.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(onClick = onExpand)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = uiString("home.statusBar.expand"),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = tokens.ink,
                    maxLines = 1
                )
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(tokens.rule))
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .pointerHoverIcon(PointerIcon.Hand)
                    .clickable(onClick = onCollapse)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = uiString("home.statusBar.collapse"),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = tokens.ink,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ToggleControlRow(
    label: String,
    checked: Boolean,
    tokens: DesktopTokens,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = tokens.ink
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
            colors = SwitchDefaults.colors(
                checkedThumbColor = tokens.onAccent,
                checkedTrackColor = tokens.accent,
                checkedBorderColor = tokens.accent,
                uncheckedThumbColor = tokens.muted,
                uncheckedTrackColor = tokens.controlFill,
                uncheckedBorderColor = tokens.rule
            )
        )
    }
}
