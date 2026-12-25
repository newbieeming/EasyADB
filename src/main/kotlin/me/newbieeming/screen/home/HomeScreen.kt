package me.newbieeming.screen.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Wifi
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import com.android.ddmlib.IDevice
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import me.newbieeming.Config
import me.newbieeming.LocalSnackbarHostState
import me.newbieeming.component.DesktopTextInput
import me.newbieeming.component.DesktopTooltip
import me.newbieeming.component.HOME_DEFAULT_SPLIT_RATIO
import me.newbieeming.component.ProvideFocusDismissRoot
import me.newbieeming.component.ResizableHorizontalSplitPane
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.ClipboardUtil
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.ddmlib.TcpIpPortStatus
import me.newbieeming.screen.empty.EmptyScreen
import me.newbieeming.screen.tasks.fileSize
import me.newbieeming.theme.DesktopTokens
import me.newbieeming.theme.LocalDesktopTokens
import me.newbieeming.theme.ui.RuledSwitch
import me.newbieeming.theme.ui.ThemeAccentDivider
import me.newbieeming.theme.ui.ThemeBackdropLayer
import me.newbieeming.theme.ui.ThemeBackdropPlacement
import me.newbieeming.theme.ui.ThemeOkButtonHalo
import me.newbieeming.theme.ui.ThemeStorageProgressBar
import me.newbieeming.util.PreferencesUtil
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
    val snackbar = LocalSnackbarHostState.current
    LaunchedEffect(viewModel, snackbar) {
        viewModel.toastEvents.collectLatest { message ->
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message)
        }
    }
    val device = state.device
    if (device == null || device !== activeDevice) {
        EmptyScreen(onOpenSettings = onOpenSettings)
        return
    }

    val tokens = LocalDesktopTokens.current
    val scope = rememberCoroutineScope()
    val copiedMessage = uiString("home.copied")
    val copyToClipboard: (String) -> Unit = { value ->
        ClipboardUtil.setSysClipboardText(value)
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(copiedMessage)
        }
    }

    var splitFraction by remember {
        mutableStateOf(
            PreferencesUtil.get(
                PreferencesUtil.PREFERENCES_HOME_SPLIT_RATIO,
                HOME_DEFAULT_SPLIT_RATIO
            ).takeIf { it.isFinite() && it in 0.05f..0.95f } ?: HOME_DEFAULT_SPLIT_RATIO
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(tokens.canvas)) {
        val wide = maxWidth >= 740.dp
        if (wide) {
            ResizableHorizontalSplitPane(
                fraction = splitFraction,
                defaultFraction = HOME_DEFAULT_SPLIT_RATIO,
                onFractionChange = { splitFraction = it },
                onFractionChangeFinished = {
                    PreferencesUtil.set(PreferencesUtil.PREFERENCES_HOME_SPLIT_RATIO, it)
                },
                minLeftWidth = 420.dp,
                minRightWidth = 250.dp,
                modifier = Modifier.fillMaxSize(),
                leftContent = {
                    Box(Modifier.fillMaxSize().background(tokens.canvas)) {
                        ThemeBackdropLayer(
                            tokens = tokens,
                            placement = ThemeBackdropPlacement.Left,
                            modifier = Modifier.fillMaxSize()
                        )
                        LeftWorkbenchPane(
                            state = state,
                            tokens = tokens,
                            onOpenFiles = onOpenFiles,
                            onCopy = copyToClipboard,
                            onEvent = viewModel::onEvent,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 28.dp)
                        )
                    }
                },
                rightContent = {
                    Box(Modifier.fillMaxSize().background(tokens.panel)) {
                        ThemeBackdropLayer(
                            tokens = tokens,
                            placement = ThemeBackdropPlacement.Right,
                            modifier = Modifier.fillMaxSize()
                        )
                        RightControlsPane(
                            state = state,
                            tokens = tokens,
                            onEvent = viewModel::onEvent,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                        )
                    }
                }
            )
        } else {
            Column(Modifier.fillMaxSize().background(tokens.canvas).verticalScroll(rememberScrollState())) {
                Box(Modifier.fillMaxWidth().background(tokens.canvas)) {
                    ThemeBackdropLayer(
                        tokens = tokens,
                        placement = ThemeBackdropPlacement.Left,
                        modifier = Modifier.matchParentSize()
                    )
                    LeftWorkbenchPane(
                        state = state,
                        tokens = tokens,
                        onOpenFiles = onOpenFiles,
                        onCopy = copyToClipboard,
                        onEvent = viewModel::onEvent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 18.dp)
                    )
                }
                HorizontalDivider(thickness = 1.dp, color = tokens.rule)
                Box(Modifier.fillMaxWidth().background(tokens.panel)) {
                    ThemeBackdropLayer(
                        tokens = tokens,
                        placement = ThemeBackdropPlacement.Right,
                        modifier = Modifier.matchParentSize()
                    )
                    RightControlsPane(
                        state = state,
                        tokens = tokens,
                        onEvent = viewModel::onEvent,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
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
        ThemeAccentDivider(tokens = tokens)
        TabularMetricsStrip(state = state, tokens = tokens)
        ThemeAccentDivider(tokens = tokens)
        HardwareSpecRows(state = state, tokens = tokens, onCopy = onCopy)
        ThemeAccentDivider(tokens = tokens)
        StorageSection(storage = state.storage, tokens = tokens, onOpenFiles = onOpenFiles)
        ThemeAccentDivider(tokens = tokens)
        QuickActionsSection(state = state, tokens = tokens, onCopy = onCopy, onEvent = onEvent)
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
            ThemeStorageProgressBar(
                ratio = ratio,
                isHighUsage = isHighUsage,
                tokens = tokens
            )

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
    onCopy: (String) -> Unit,
    onEvent: (HomeUiEvent) -> Unit
) {
    var pendingAction by remember { mutableStateOf<Pair<HomeActionItem, IDevice>?>(null) }
    var wirelessPortDialogDevice by remember { mutableStateOf<IDevice?>(null) }
    LaunchedEffect(state.device) {
        if (wirelessPortDialogDevice !== state.device) {
            wirelessPortDialogDevice = null
        }
    }
    val execute: (HomeActionItem) -> Unit = { item ->
        state.device?.let { device ->
            if (item.action == HomeAction.WIFI_ADB) {
                if (DeviceManager.device.value === device) {
                    wirelessPortDialogDevice = device
                    onEvent(HomeUiEvent.SystemFeature.RefreshWirelessPort(device))
                }
            } else if (item.needsConfirmation) {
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
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = if (maxWidth >= 460.dp) 4 else 2
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                actions.chunked(columns).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { item ->
                            val isReboot = item.action == HomeAction.REBOOT
                            val isWifiPort = item.action == HomeAction.WIFI_ADB
                            val activeTcpPort = if (isWifiPort) state.tcpIpPort else null
                            val isWifiPortEnabled = activeTcpPort != null
                            val label = when {
                                isWifiPort && activeTcpPort != null -> uiString("home.wirelessPort.buttonActive", activeTcpPort)
                                isWifiPort -> uiString("home.wirelessPort.button")
                                else -> uiString(item.titleKey)
                            }
                            val tooltip = if (isWifiPort) {
                                when (val status = state.tcpIpStatus) {
                                    is TcpIpPortStatus.Enabled -> uiString("home.wirelessPort.tooltipActive", status.port)
                                    TcpIpPortStatus.Disabled -> uiString("home.wirelessPort.tooltip")
                                    TcpIpPortStatus.Unknown -> uiString("home.wirelessPort.tooltipUnknown")
                                }
                            } else {
                                null
                            }
                            val buttonSurfaceColor = when {
                                isReboot -> tokens.statusDangerSoft
                                isWifiPortEnabled -> tokens.statusOnlineSoft
                                else -> tokens.card
                            }
                            val buttonBorderColor = when {
                                isReboot -> tokens.statusDanger.copy(alpha = 0.55f)
                                isWifiPortEnabled -> tokens.statusOnline.copy(alpha = 0.55f)
                                else -> tokens.rule
                            }
                            val buttonIconTint = when {
                                isReboot -> tokens.statusDanger
                                isWifiPortEnabled -> tokens.statusOnline
                                else -> tokens.muted
                            }
                            val buttonTextColor = when {
                                isReboot -> tokens.statusDanger
                                isWifiPortEnabled -> tokens.statusOnline
                                else -> tokens.ink
                            }

                            val buttonContent: @Composable (Modifier) -> Unit = { buttonModifier ->
                                Surface(
                                    onClick = { execute(item) },
                                    modifier = buttonModifier
                                        .height(34.dp)
                                        .pointerHoverIcon(PointerIcon.Hand),
                                    shape = RoundedCornerShape(tokens.controlRadius),
                                    color = buttonSurfaceColor,
                                    border = BorderStroke(width = 1.dp, color = buttonBorderColor)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (isWifiPort && state.tcpIpBusy) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(13.dp),
                                                strokeWidth = 1.6.dp,
                                                color = if (isWifiPortEnabled) tokens.statusOnline else tokens.accent
                                            )
                                        } else {
                                            Icon(
                                                imageVector = item.icon,
                                                contentDescription = null,
                                                tint = buttonIconTint,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        }
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = label,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = buttonTextColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            if (tooltip != null) {
                                Box(modifier = Modifier.weight(1f)) {
                                    DesktopTooltip(text = tooltip) {
                                        buttonContent(Modifier.fillMaxWidth())
                                    }
                                }
                            } else {
                                buttonContent(Modifier.weight(1f))
                            }
                        }
                        repeat(columns - rowItems.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    wirelessPortDialogDevice?.takeIf { it === state.device }?.let { dialogDevice ->
        WirelessPortDialog(
            targetDevice = dialogDevice,
            state = state,
            tokens = tokens,
            onCopy = onCopy,
            onEnable = { port -> onEvent(HomeUiEvent.SystemFeature.EnableWirelessPort(dialogDevice, port)) },
            onDisable = { onEvent(HomeUiEvent.SystemFeature.DisableWirelessPort(dialogDevice)) },
            onConnect = { address -> onEvent(HomeUiEvent.SystemFeature.ConnectWirelessAddress(dialogDevice, address)) },
            onDismiss = { wirelessPortDialogDevice = null }
        )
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
private fun WirelessPortDialog(
    targetDevice: IDevice,
    state: HomeUiState,
    tokens: DesktopTokens,
    onCopy: (String) -> Unit,
    onEnable: (Int) -> Unit,
    onDisable: () -> Unit,
    onConnect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val serial = targetDevice.serialNumber
    val modelName = state.details?.name?.removeSuffix("-$serial").orEmpty().ifBlank { serial }
    val status = state.tcpIpStatus
    val activePort = state.tcpIpPort
    var portText by remember(targetDevice) {
        mutableStateOf((activePort ?: state.rememberedWirelessPort).toString())
    }
    var userEdited by remember(targetDevice) { mutableStateOf(false) }
    LaunchedEffect(activePort) {
        if (!userEdited && activePort != null) {
            portText = activePort.toString()
        }
    }

    val parsedPort = parseValidPortInput(portText)
    val validPort = parsedPort != null
    val previewPort = parsedPort ?: state.rememberedWirelessPort
    val ip = state.ipAddress?.takeIf { it.isNotBlank() }
    val activeAddress = if (activePort != null && ip != null) "$ip:$activePort" else null
    val submitEnable = {
        if (!state.tcpIpBusy && parsedPort != null) {
            onEnable(parsedPort)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        ProvideFocusDismissRoot { Surface(
            shape = RoundedCornerShape(tokens.surfaceRadius),
            color = tokens.card,
            border = BorderStroke(1.dp, tokens.rule),
            shadowElevation = if (tokens.isDark) 12.dp else 8.dp,
            modifier = Modifier.widthIn(min = 390.dp, max = 450.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Wifi,
                        contentDescription = null,
                        tint = if (activePort != null) tokens.statusOnline else tokens.ink,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = uiString("home.wirelessPort.dialogTitle"),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.ink,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (activePort != null) tokens.statusOnlineSoft else tokens.controlFill
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (activePort != null) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(tokens.statusOnline)
                                )
                            }
                            Text(
                                text = when (status) {
                                    is TcpIpPortStatus.Enabled -> uiString("home.wirelessPort.statusOn", status.port)
                                    TcpIpPortStatus.Disabled -> uiString("home.wirelessPort.statusOff")
                                    TcpIpPortStatus.Unknown -> uiString("home.wirelessPort.statusUnknown")
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (activePort != null) tokens.statusOnline else tokens.muted,
                                maxLines = 1
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = uiString("home.wirelessPort.description"),
                        fontSize = 12.sp,
                        color = tokens.muted
                    )
                    if (serial.isNotBlank()) {
                        Text(
                            text = if (modelName != serial) "$modelName · $serial" else serial,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                            color = tokens.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DesktopTextInput(
                        value = portText,
                        onValueChange = { input ->
                            userEdited = true
                            portText = input.replace("\n", "").replace("\r", "").take(16)
                        },
                        placeholder = uiString("home.wirelessPort.portLabel"),
                        enabled = !state.tcpIpBusy,
                        isError = portText.isNotEmpty() && !validPort,
                        trailingIcon = if (portText != HomeViewModel.DEFAULT_WIRELESS_PORT.toString()) {
                            {
                                Text(
                                    text = HomeViewModel.DEFAULT_WIRELESS_PORT.toString(),
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (state.tcpIpBusy) tokens.muted else tokens.accent,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(tokens.controlRadius))
                                        .clickable(enabled = !state.tcpIpBusy) {
                                            userEdited = true
                                            portText = HomeViewModel.DEFAULT_WIRELESS_PORT.toString()
                                        }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }
                        } else {
                            null
                        },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { submitEnable() }),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (portText.isNotEmpty() && !validPort) {
                        Text(
                            text = uiString("home.wirelessPort.invalidPort"),
                            fontSize = 11.sp,
                            color = tokens.statusDanger
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(tokens.controlRadius),
                        color = tokens.controlFill,
                        border = BorderStroke(1.dp, tokens.rule),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SelectionContainer {
                            Text(
                                text = "adb -s $serial tcpip $previewPort",
                                fontSize = 11.5.sp,
                                fontFamily = FontFamily.Monospace,
                                color = tokens.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                if (activeAddress != null) {
                    Surface(
                        shape = RoundedCornerShape(tokens.controlRadius),
                        color = tokens.panel,
                        border = BorderStroke(1.dp, tokens.rule),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = uiString("home.wirelessPort.connectAddress"),
                                    fontSize = 11.sp,
                                    color = tokens.muted
                                )
                                SelectionContainer {
                                    Text(
                                        text = activeAddress,
                                        fontSize = 12.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Medium,
                                        color = tokens.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            CopyIconButton(
                                tooltip = uiString("home.wirelessPort.copyAddress"),
                                tokens = tokens,
                                onClick = { onCopy(activeAddress) }
                            )
                            if (!state.isWireless) {
                                Surface(
                                    onClick = { if (!state.tcpIpBusy) onConnect(activeAddress) },
                                    enabled = !state.tcpIpBusy,
                                    shape = RoundedCornerShape(tokens.controlRadius),
                                    color = tokens.accentSoft,
                                    border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.4f)),
                                    modifier = Modifier.pointerHoverIcon(PointerIcon.Hand)
                                ) {
                                    Text(
                                        text = uiString("home.wirelessPort.connectNow"),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = tokens.accent,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (status == TcpIpPortStatus.Unknown) {
                    Surface(
                        shape = RoundedCornerShape(tokens.controlRadius),
                        color = tokens.controlFill,
                        border = BorderStroke(1.dp, tokens.rule),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = uiString("home.wirelessPort.statusUnknownHint"),
                            fontSize = 11.5.sp,
                            color = tokens.muted,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }

                if (state.isWireless && status != TcpIpPortStatus.Disabled) {
                    Surface(
                        shape = RoundedCornerShape(tokens.controlRadius),
                        color = tokens.statusDangerSoft,
                        border = BorderStroke(1.dp, tokens.statusDanger.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = uiString("home.wirelessPort.wirelessDisableHint"),
                            fontSize = 11.5.sp,
                            color = tokens.statusDanger,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (status != TcpIpPortStatus.Disabled) {
                        Surface(
                            onClick = { if (!state.tcpIpBusy) onDisable() },
                            enabled = !state.tcpIpBusy,
                            shape = RoundedCornerShape(tokens.controlRadius),
                            color = tokens.statusDangerSoft,
                            border = BorderStroke(1.dp, tokens.statusDanger.copy(alpha = 0.55f)),
                            modifier = Modifier.height(34.dp).pointerHoverIcon(PointerIcon.Hand)
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = uiString("home.wirelessPort.disable"),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = tokens.statusDanger
                                )
                            }
                        }
                    }

                    Spacer(Modifier.weight(1f))

                    TextButton(
                        onClick = onDismiss,
                        enabled = !state.tcpIpBusy
                    ) {
                        Text(uiString("action.close"), fontSize = 12.sp)
                    }

                    val primaryLabel = when {
                        activePort == null -> uiString("home.wirelessPort.enable")
                        parsedPort != null && parsedPort != activePort -> uiString("home.wirelessPort.switchPort")
                        else -> uiString("home.wirelessPort.restartPort")
                    }
                    Button(
                        onClick = submitEnable,
                        enabled = !state.tcpIpBusy && validPort,
                        shape = RoundedCornerShape(tokens.controlRadius),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.accent,
                            contentColor = tokens.onAccent
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(34.dp).pointerHoverIcon(PointerIcon.Hand)
                    ) {
                        if (state.tcpIpBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 1.8.dp,
                                color = tokens.onAccent
                            )
                        } else {
                            Text(
                                text = primaryLabel,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        } }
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

    BoxWithConstraints(modifier = modifier) {
        val narrowPane = maxWidth < 300.dp
        val horizontalPadding = if (narrowPane) 16.dp else 20.dp
        val dPadSize = if (narrowPane) 138.dp else 150.dp
        val keyButtonPadding = if (narrowPane) 6.dp else 10.dp
        val keyButtonGap = if (narrowPane) 4.dp else 6.dp

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding, vertical = 18.dp)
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
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = uiString("home.deviceControls"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = tokens.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = uiString("home.keyboardHint"),
                    fontSize = 11.sp,
                    color = if (hasFocus) tokens.accent else tokens.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                DirectionPad(
                    tokens = tokens,
                    focused = hasFocus,
                    size = dPadSize,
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
                                    modifier = Modifier.fillMaxSize().padding(horizontal = keyButtonPadding),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = tokens.muted,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(keyButtonGap))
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = uiString("home.statusBar"),
                        fontSize = 12.sp,
                        color = tokens.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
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
}

@Composable
private fun DirectionPad(
    tokens: DesktopTokens,
    focused: Boolean,
    size: Dp = 150.dp,
    onPress: (Int) -> Unit,
    onFocus: () -> Unit
) {
    val compact = size < 144.dp
    val innerPadding = if (compact) 5.dp else 6.dp
    val okSize = if (compact) 44.dp else 48.dp
    val arrowSize = if (compact) 38.dp else 40.dp
    val arrowIconSize = if (compact) 20.dp else 22.dp
    val padInteraction = remember { MutableInteractionSource() }
    Surface(
        shape = CircleShape,
        color = tokens.card,
        border = BorderStroke(1.dp, if (focused) tokens.accent.copy(alpha = 0.7f) else tokens.rule),
        modifier = Modifier
            .size(size)
            .clickable(interactionSource = padInteraction, indication = null, onClick = onFocus)
    ) {
        Box(Modifier.fillMaxSize().padding(innerPadding)) {
            DirectionArrowButton(
                icon = Icons.Rounded.KeyboardArrowUp,
                label = uiString("home.direction.up"),
                tokens = tokens,
                buttonSize = arrowSize,
                iconSize = arrowIconSize,
                modifier = Modifier.align(Alignment.TopCenter),
                onClick = { onPress(19) }
            )
            DirectionArrowButton(
                icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                label = uiString("home.direction.left"),
                tokens = tokens,
                buttonSize = arrowSize,
                iconSize = arrowIconSize,
                modifier = Modifier.align(Alignment.CenterStart),
                onClick = { onPress(21) }
            )
            ThemeOkButtonHalo(
                tokens = tokens,
                buttonSize = okSize,
                modifier = Modifier.align(Alignment.Center)
            )
            Surface(
                onClick = { onPress(23) },
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(okSize)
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
                buttonSize = arrowSize,
                iconSize = arrowIconSize,
                modifier = Modifier.align(Alignment.CenterEnd),
                onClick = { onPress(22) }
            )
            DirectionArrowButton(
                icon = Icons.Rounded.KeyboardArrowDown,
                label = uiString("home.direction.down"),
                tokens = tokens,
                buttonSize = arrowSize,
                iconSize = arrowIconSize,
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
    buttonSize: Dp = 40.dp,
    iconSize: Dp = 22.dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .size(buttonSize)
            .clip(CircleShape)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tokens.ink,
            modifier = Modifier.size(iconSize)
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
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = tokens.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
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
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val rowShape = RoundedCornerShape(tokens.controlRadius)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(if (hovered || focused) tokens.controlFill.copy(alpha = 0.35f) else Color.Transparent)
            .let { if (focused) it.border(1.dp, tokens.accent.copy(alpha = 0.6f), rowShape) else it }
            .hoverable(interactionSource = interactionSource)
            .toggleable(
                value = checked,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .pointerHoverIcon(PointerIcon.Hand)
            .padding(horizontal = 4.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = tokens.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        RuledSwitch(
            checked = checked,
            onCheckedChange = null
        )
    }
}
