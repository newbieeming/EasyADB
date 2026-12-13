package me.newbieeming.screen.debug

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.RotateLeft
import androidx.compose.material.icons.automirrored.outlined.RotateRight
import androidx.compose.material.icons.automirrored.outlined.VolumeDown
import androidx.compose.material.icons.automirrored.outlined.VolumeMute
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.screen.empty.EmptyScreen

@Composable
internal fun ScrcpyTab(
    onOpenSettings: () -> Unit,
    viewModel: ScrcpyViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val activeDevice by DeviceManager.device.collectAsState()
    val colors = MaterialTheme.colorScheme

    LaunchedEffect(Unit) {
        viewModel.refreshToolPath()
    }

    if (state.device == null || state.device !== activeDevice) {
        EmptyScreen()
        return
    }

    if (state.scrcpyPath == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = colors.surfaceContainerLow,
                modifier = Modifier.widthIn(max = 420.dp).padding(24.dp)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Outlined.Cast, null, modifier = Modifier.size(40.dp), tint = colors.primary)
                    Text(uiString("scrcpy.notInstalled"), style = MaterialTheme.typography.bodyLarge)
                    FilledTonalButton(onClick = onOpenSettings) {
                        Icon(Icons.Outlined.Settings, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(uiString("scrcpy.goSettings"))
                    }
                }
            }
        }
        return
    }

    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val wide = maxWidth >= 820.dp
        Column(
            modifier = Modifier
                .widthIn(max = 1160.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = colors.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Outlined.Cast, null, tint = colors.primary)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(uiString("scrcpy.title"), style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (state.running) uiString("scrcpy.running") else state.scrcpyPath.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.running) colors.primary else colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (state.running) {
                        Button(
                            onClick = viewModel::toggleMirror,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.error,
                                contentColor = colors.onError
                            )
                        ) {
                            Icon(Icons.Outlined.Stop, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(uiString("scrcpy.stop"))
                        }
                    } else {
                        Button(onClick = viewModel::toggleMirror) {
                            Icon(Icons.Outlined.PlayArrow, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(uiString("scrcpy.start"))
                        }
                    }
                }
            }

            QuickControlBar(viewModel)

            if (wide) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    VideoSettingsCard(state, viewModel, Modifier.weight(1f))
                    BehaviorSettingsCard(state, viewModel, Modifier.weight(1f))
                }
            } else {
                VideoSettingsCard(state, viewModel, Modifier.fillMaxWidth())
                BehaviorSettingsCard(state, viewModel, Modifier.fillMaxWidth())
            }

            Surface(
                shape = MaterialTheme.shapes.large,
                color = colors.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(uiString("scrcpy.console"), style = MaterialTheme.typography.titleSmall, color = colors.primary)
                        Text(
                            uiString("scrcpy.shortcutsHint"),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                    if (state.consoleLogs.isEmpty()) {
                        Text(
                            uiString("scrcpy.consoleEmpty"),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    } else {
                        SelectionContainer {
                            Column(
                                modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp).verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                state.consoleLogs.forEach { line ->
                                    Text(line, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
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
private fun QuickControlBar(viewModel: ScrcpyViewModel) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(uiString("scrcpy.quickActions"), style = MaterialTheme.typography.titleSmall, color = colors.primary)
            QuickControlGroup(uiString("scrcpy.group.rotation")) {
                QuickChipButton(Icons.AutoMirrored.Outlined.RotateLeft, uiString("scrcpy.action.rotateLeft")) {
                    viewModel.rotateScreen(clockwise = false)
                }
                QuickChipButton(Icons.AutoMirrored.Outlined.RotateRight, uiString("scrcpy.action.rotateRight")) {
                    viewModel.rotateScreen(clockwise = true)
                }
                QuickChipButton(Icons.Outlined.ScreenRotation, uiString("scrcpy.action.autoRotate")) {
                    viewModel.setAutoRotate(true)
                }
            }
            HorizontalDivider()
            QuickControlGroup(uiString("scrcpy.group.navigation")) {
                QuickChipButton(Icons.Outlined.PowerSettingsNew, uiString("scrcpy.action.power")) {
                    viewModel.sendKey(26)
                }
                QuickChipButton(Icons.AutoMirrored.Outlined.ArrowBack, uiString("key.back")) {
                    viewModel.sendKey(4)
                }
                QuickChipButton(Icons.Outlined.Home, uiString("key.home")) {
                    viewModel.sendKey(3)
                }
                QuickChipButton(Icons.Outlined.ViewCarousel, uiString("key.taskList")) {
                    viewModel.sendKey(187)
                }
            }
            HorizontalDivider()
            QuickControlGroup(uiString("scrcpy.group.volumeStatus")) {
                QuickChipButton(Icons.AutoMirrored.Outlined.VolumeUp, uiString("key.volumeUp")) {
                    viewModel.sendKey(24)
                }
                QuickChipButton(Icons.AutoMirrored.Outlined.VolumeDown, uiString("key.volumeDown")) {
                    viewModel.sendKey(25)
                }
                QuickChipButton(Icons.AutoMirrored.Outlined.VolumeMute, uiString("scrcpy.action.mute")) {
                    viewModel.sendKey(164)
                }
                QuickChipButton(Icons.Outlined.Notifications, uiString("home.showStatusbar")) {
                    viewModel.controlStatusBar(true)
                }
                QuickChipButton(Icons.Outlined.VerticalAlignTop, uiString("home.hideStatusbar")) {
                    viewModel.controlStatusBar(false)
                }
            }
        }
    }
}

@Composable
private fun QuickControlGroup(label: String, content: @Composable FlowRowScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content
        )
    }
}

@Composable
private fun QuickChipButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        modifier = Modifier.height(34.dp)
    ) {
        Icon(icon, null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoSettingsCard(state: ScrcpyUiState, viewModel: ScrcpyViewModel, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier = modifier, shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(uiString("scrcpy.videoSettings"), style = MaterialTheme.typography.titleSmall, color = colors.primary)

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(uiString("scrcpy.maxSize"), style = MaterialTheme.typography.labelLarge)
                val sizes = listOf(null to uiString("scrcpy.maxSize.original"), 1920 to "1920", 1280 to "1280", 1024 to "1024", 800 to "800")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    sizes.forEachIndexed { index, (value, label) ->
                        SegmentedButton(
                            selected = state.maxSize == value,
                            onClick = { viewModel.setMaxSize(value) },
                            enabled = !state.running,
                            shape = SegmentedButtonDefaults.itemShape(index, sizes.size)
                        ) { Text(label, maxLines = 1) }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(uiString("scrcpy.bitRate"), style = MaterialTheme.typography.labelLarge)
                val rates = listOf("2M", "4M", "8M", "16M", "24M")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    rates.forEachIndexed { index, rate ->
                        SegmentedButton(
                            selected = state.bitRate == rate,
                            onClick = { viewModel.setBitRate(rate) },
                            enabled = !state.running,
                            shape = SegmentedButtonDefaults.itemShape(index, rates.size)
                        ) { Text(rate, maxLines = 1) }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(uiString("scrcpy.maxFps"), style = MaterialTheme.typography.labelLarge)
                val fpsOptions = listOf(null to uiString("scrcpy.maxFps.default"), 30 to "30", 60 to "60", 90 to "90", 120 to "120")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    fpsOptions.forEachIndexed { index, (fps, label) ->
                        SegmentedButton(
                            selected = state.maxFps == fps,
                            onClick = { viewModel.setMaxFps(fps) },
                            enabled = !state.running,
                            shape = SegmentedButtonDefaults.itemShape(index, fpsOptions.size)
                        ) { Text(label, maxLines = 1) }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(uiString("scrcpy.orientation"), style = MaterialTheme.typography.labelLarge)
                val orientations = listOf(
                    null to uiString("scrcpy.maxFps.default"),
                    "0" to "0°",
                    "90" to "90°",
                    "180" to "180°",
                    "270" to "270°"
                )
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    orientations.forEachIndexed { index, (value, label) ->
                        SegmentedButton(
                            selected = state.orientation == value,
                            onClick = { viewModel.setOrientation(value) },
                            enabled = !state.running,
                            shape = SegmentedButtonDefaults.itemShape(index, orientations.size)
                        ) { Text(label, maxLines = 1) }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(uiString("scrcpy.codec"), style = MaterialTheme.typography.labelLarge)
                val codecs = listOf("h264", "h265", "av1")
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    codecs.forEachIndexed { index, codec ->
                        SegmentedButton(
                            selected = state.codec == codec,
                            onClick = { viewModel.setCodec(codec) },
                            enabled = !state.running,
                            shape = SegmentedButtonDefaults.itemShape(index, codecs.size)
                        ) { Text(codec.uppercase(), maxLines = 1) }
                    }
                }
            }

            if (!state.noAudio) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(uiString("scrcpy.audioCodec"), style = MaterialTheme.typography.labelLarge)
                    val audioCodecs = listOf("opus", "aac", "flac")
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        audioCodecs.forEachIndexed { index, codec ->
                            SegmentedButton(
                                selected = state.audioCodec == codec,
                                onClick = { viewModel.setAudioCodec(codec) },
                                enabled = !state.running,
                                shape = SegmentedButtonDefaults.itemShape(index, audioCodecs.size)
                            ) { Text(codec.uppercase(), maxLines = 1) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BehaviorSettingsCard(state: ScrcpyUiState, viewModel: ScrcpyViewModel, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier = modifier, shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(uiString("scrcpy.behaviorSettings"), style = MaterialTheme.typography.titleSmall, color = colors.primary)
            ScrcpySwitchRow(uiString("scrcpy.turnScreenOff"), state.turnScreenOff, !state.running, viewModel::setTurnScreenOff)
            ScrcpySwitchRow(uiString("scrcpy.stayAwake"), state.stayAwake, !state.running, viewModel::setStayAwake)
            ScrcpySwitchRow(uiString("scrcpy.alwaysOnTop"), state.alwaysOnTop, !state.running, viewModel::setAlwaysOnTop)
            ScrcpySwitchRow(uiString("scrcpy.borderless"), state.borderless, !state.running, viewModel::setBorderless)
            ScrcpySwitchRow(uiString("scrcpy.fullscreen"), state.fullscreen, !state.running, viewModel::setFullscreen)
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            ScrcpySwitchRow(uiString("scrcpy.showTouches"), state.showTouches, !state.running, viewModel::setShowTouches)
            ScrcpySwitchRow(uiString("scrcpy.readOnly"), state.readOnly, !state.running, viewModel::setReadOnly)
            ScrcpySwitchRow(uiString("scrcpy.noAudio"), state.noAudio, !state.running, viewModel::setNoAudio)
            ScrcpySwitchRow(uiString("scrcpy.powerOffOnClose"), state.powerOffOnClose, !state.running, viewModel::setPowerOffOnClose)
            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = state.windowTitle,
                onValueChange = viewModel::setWindowTitle,
                label = { Text(uiString("scrcpy.windowTitle")) },
                singleLine = true,
                enabled = !state.running,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = state.extraArgs,
                onValueChange = viewModel::setExtraArgs,
                label = { Text(uiString("scrcpy.extraArgs")) },
                singleLine = true,
                enabled = !state.running,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun ScrcpySwitchRow(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        headlineContent = { Text(label, style = MaterialTheme.typography.bodyMedium) },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}
