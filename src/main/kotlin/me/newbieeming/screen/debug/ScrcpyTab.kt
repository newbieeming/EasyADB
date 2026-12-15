package me.newbieeming.screen.debug

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.screen.empty.EmptyScreen
import me.newbieeming.screen.theme.RuledSegmentedControl
import me.newbieeming.theme.LocalDesktopTokens

@Composable
internal fun ScrcpyTab(
    onOpenSettings: () -> Unit,
    viewModel: ScrcpyViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val activeDevice by DeviceManager.device.collectAsState()
    val tokens = LocalDesktopTokens.current

    LaunchedEffect(Unit) {
        viewModel.refreshToolPath()
    }

    if (state.device == null || state.device !== activeDevice) {
        EmptyScreen(onOpenSettings = onOpenSettings)
        return
    }

    if (state.scrcpyPath == null) {
        Box(Modifier.fillMaxSize().background(tokens.canvas), contentAlignment = Alignment.Center) {
            Surface(
                shape = RoundedCornerShape(tokens.surfaceRadius),
                color = tokens.card,
                border = BorderStroke(1.dp, tokens.rule),
                modifier = Modifier.widthIn(max = 420.dp).padding(24.dp)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(tokens.controlRadius))
                            .background(tokens.controlFill)
                            .border(1.dp, tokens.rule, RoundedCornerShape(tokens.controlRadius)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Cast, null, modifier = Modifier.size(22.dp), tint = tokens.accent)
                    }
                    Text(
                        uiString("scrcpy.notInstalled"),
                        fontSize = 13.sp,
                        color = tokens.ink
                    )
                    Button(
                        onClick = onOpenSettings,
                        shape = RoundedCornerShape(tokens.controlRadius),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.accent,
                            contentColor = tokens.onAccent
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(32.dp).pointerHoverIcon(PointerIcon.Hand)
                    ) {
                        Icon(Icons.Outlined.Settings, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(uiString("scrcpy.goSettings"), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        return
    }

    val scrollState = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxSize().background(tokens.canvas)) {
        val wide = maxWidth >= 820.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(tokens.surfaceRadius),
                color = tokens.card,
                border = BorderStroke(1.dp, tokens.rule),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(tokens.controlRadius))
                            .background(if (state.running) tokens.statusOnlineSoft else tokens.controlFill)
                            .border(1.dp, tokens.rule, RoundedCornerShape(tokens.controlRadius)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Outlined.Cast,
                            null,
                            tint = if (state.running) tokens.statusOnline else tokens.ink,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            uiString("scrcpy.title"),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = tokens.ink
                        )
                        Text(
                            if (state.running) uiString("scrcpy.running") else state.scrcpyPath.orEmpty(),
                            fontSize = 11.sp,
                            fontFamily = if (state.running) FontFamily.Default else FontFamily.Monospace,
                            color = if (state.running) tokens.statusOnline else tokens.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = viewModel::toggleMirror,
                        shape = RoundedCornerShape(tokens.controlRadius),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.running) tokens.statusDanger else tokens.accent,
                            contentColor = if (state.running) Color.White else tokens.onAccent
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(32.dp).pointerHoverIcon(PointerIcon.Hand)
                    ) {
                        Icon(
                            if (state.running) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
                            null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            uiString(if (state.running) "scrcpy.stop" else "scrcpy.start"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            QuickControlBar(viewModel)

            if (wide) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    VideoSettingsCard(state, viewModel, Modifier.weight(1f))
                    BehaviorSettingsCard(state, viewModel, Modifier.weight(1f))
                }
            } else {
                VideoSettingsCard(state, viewModel, Modifier.fillMaxWidth())
                BehaviorSettingsCard(state, viewModel, Modifier.fillMaxWidth())
            }

            Surface(
                shape = RoundedCornerShape(tokens.surfaceRadius),
                color = tokens.card,
                border = BorderStroke(1.dp, tokens.rule),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            uiString("scrcpy.console"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = tokens.ink
                        )
                        Text(
                            uiString("scrcpy.shortcutsHint"),
                            fontSize = 11.sp,
                            color = tokens.muted
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(tokens.controlRadius))
                            .background(tokens.panel)
                            .border(1.dp, tokens.rule, RoundedCornerShape(tokens.controlRadius))
                            .padding(10.dp)
                    ) {
                        if (state.consoleLogs.isEmpty()) {
                            Text(
                                uiString("scrcpy.consoleEmpty"),
                                fontSize = 12.sp,
                                color = tokens.muted
                            )
                        } else {
                            val consoleScroll = rememberScrollState()
                            Box(Modifier.fillMaxWidth().heightIn(max = 180.dp)) {
                                SelectionContainer {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .verticalScroll(consoleScroll)
                                            .padding(end = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        state.consoleLogs.forEach { line ->
                                            Text(
                                                line,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 11.5.sp,
                                                lineHeight = 16.sp,
                                                color = tokens.ink
                                            )
                                        }
                                    }
                                }
                                VerticalScrollbar(
                                    adapter = rememberScrollbarAdapter(consoleScroll),
                                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
                                )
                            }
                        }
                    }
                }
            }
        }
        VerticalScrollbar(
            adapter = rememberScrollbarAdapter(scrollState),
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 8.dp, horizontal = 3.dp)
        )
    }
}

@Composable
private fun QuickControlBar(viewModel: ScrcpyViewModel) {
    val tokens = LocalDesktopTokens.current
    Surface(
        shape = RoundedCornerShape(tokens.surfaceRadius),
        color = tokens.card,
        border = BorderStroke(1.dp, tokens.rule),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                uiString("scrcpy.quickActions"),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = tokens.ink
            )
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
            HorizontalDivider(thickness = 1.dp, color = tokens.rule)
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
            HorizontalDivider(thickness = 1.dp, color = tokens.rule)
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
    val tokens = LocalDesktopTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = tokens.muted)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content
        )
    }
}

@Composable
private fun QuickChipButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val tokens = LocalDesktopTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(tokens.controlRadius),
        color = if (hovered) tokens.panel else tokens.controlFill,
        border = BorderStroke(1.dp, if (hovered) tokens.muted.copy(alpha = 0.6f) else tokens.rule),
        modifier = Modifier
            .height(30.dp)
            .hoverable(interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, null, tint = tokens.muted, modifier = Modifier.size(14.dp))
            Text(label, fontSize = 12.sp, color = tokens.ink, maxLines = 1)
        }
    }
}

@Composable
private fun VideoSettingsCard(state: ScrcpyUiState, viewModel: ScrcpyViewModel, modifier: Modifier) {
    val tokens = LocalDesktopTokens.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(tokens.surfaceRadius),
        color = tokens.card,
        border = BorderStroke(1.dp, tokens.rule)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                uiString("scrcpy.videoSettings"),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = tokens.ink
            )

            val sizes = listOf(null to uiString("scrcpy.maxSize.original"), 1920 to "1920", 1280 to "1280", 1024 to "1024", 800 to "800")
            ScrcpySegmentField(
                label = uiString("scrcpy.maxSize"),
                options = sizes,
                selected = sizes.firstOrNull { it.first == state.maxSize } ?: sizes.first(),
                labelFor = { it.second },
                enabled = !state.running,
                onSelect = { viewModel.setMaxSize(it.first) }
            )

            val rates = listOf("2M", "4M", "8M", "16M", "24M")
            ScrcpySegmentField(
                label = uiString("scrcpy.bitRate"),
                options = rates,
                selected = state.bitRate,
                labelFor = { it },
                enabled = !state.running,
                onSelect = viewModel::setBitRate
            )

            val fpsOptions = listOf(null to uiString("scrcpy.maxFps.default"), 30 to "30", 60 to "60", 90 to "90", 120 to "120")
            ScrcpySegmentField(
                label = uiString("scrcpy.maxFps"),
                options = fpsOptions,
                selected = fpsOptions.firstOrNull { it.first == state.maxFps } ?: fpsOptions.first(),
                labelFor = { it.second },
                enabled = !state.running,
                onSelect = { viewModel.setMaxFps(it.first) }
            )

            val orientations = listOf(
                null to uiString("scrcpy.maxFps.default"),
                "0" to "0°",
                "90" to "90°",
                "180" to "180°",
                "270" to "270°"
            )
            ScrcpySegmentField(
                label = uiString("scrcpy.orientation"),
                options = orientations,
                selected = orientations.firstOrNull { it.first == state.orientation } ?: orientations.first(),
                labelFor = { it.second },
                enabled = !state.running,
                onSelect = { viewModel.setOrientation(it.first) }
            )

            val codecs = listOf("h264", "h265", "av1")
            ScrcpySegmentField(
                label = uiString("scrcpy.codec"),
                options = codecs,
                selected = state.codec,
                labelFor = { it.uppercase() },
                enabled = !state.running,
                onSelect = viewModel::setCodec
            )

            if (!state.noAudio) {
                val audioCodecs = listOf("opus", "aac", "flac")
                ScrcpySegmentField(
                    label = uiString("scrcpy.audioCodec"),
                    options = audioCodecs,
                    selected = state.audioCodec,
                    labelFor = { it.uppercase() },
                    enabled = !state.running,
                    onSelect = viewModel::setAudioCodec
                )
            }
        }
    }
}

@Composable
private fun <T> ScrcpySegmentField(
    label: String,
    options: List<T>,
    selected: T,
    labelFor: @Composable (T) -> String,
    enabled: Boolean,
    onSelect: (T) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = tokens.muted)
        RuledSegmentedControl(
            options = options,
            selected = selected,
            labelFor = labelFor,
            onSelect = onSelect,
            enabled = enabled,
            fillWidth = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun BehaviorSettingsCard(state: ScrcpyUiState, viewModel: ScrcpyViewModel, modifier: Modifier) {
    val tokens = LocalDesktopTokens.current
    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = tokens.ink,
        unfocusedTextColor = tokens.ink,
        disabledTextColor = tokens.muted,
        focusedContainerColor = tokens.panel,
        unfocusedContainerColor = tokens.panel,
        disabledContainerColor = tokens.panel.copy(alpha = 0.6f),
        focusedBorderColor = tokens.accent,
        unfocusedBorderColor = tokens.rule,
        disabledBorderColor = tokens.rule.copy(alpha = 0.6f),
        focusedLabelColor = tokens.accent,
        unfocusedLabelColor = tokens.muted,
        disabledLabelColor = tokens.muted.copy(alpha = 0.7f),
        cursorColor = tokens.accent
    )

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(tokens.surfaceRadius),
        color = tokens.card,
        border = BorderStroke(1.dp, tokens.rule)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                uiString("scrcpy.behaviorSettings"),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = tokens.ink,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            ScrcpySwitchRow(uiString("scrcpy.turnScreenOff"), state.turnScreenOff, !state.running, viewModel::setTurnScreenOff)
            ScrcpySwitchRow(uiString("scrcpy.stayAwake"), state.stayAwake, !state.running, viewModel::setStayAwake)
            ScrcpySwitchRow(uiString("scrcpy.alwaysOnTop"), state.alwaysOnTop, !state.running, viewModel::setAlwaysOnTop)
            ScrcpySwitchRow(uiString("scrcpy.borderless"), state.borderless, !state.running, viewModel::setBorderless)
            ScrcpySwitchRow(uiString("scrcpy.fullscreen"), state.fullscreen, !state.running, viewModel::setFullscreen)
            HorizontalDivider(Modifier.padding(vertical = 6.dp), thickness = 1.dp, color = tokens.rule)
            ScrcpySwitchRow(uiString("scrcpy.showTouches"), state.showTouches, !state.running, viewModel::setShowTouches)
            ScrcpySwitchRow(uiString("scrcpy.readOnly"), state.readOnly, !state.running, viewModel::setReadOnly)
            ScrcpySwitchRow(uiString("scrcpy.noAudio"), state.noAudio, !state.running, viewModel::setNoAudio)
            ScrcpySwitchRow(uiString("scrcpy.powerOffOnClose"), state.powerOffOnClose, !state.running, viewModel::setPowerOffOnClose)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = state.windowTitle,
                onValueChange = viewModel::setWindowTitle,
                label = { Text(uiString("scrcpy.windowTitle"), fontSize = 12.sp) },
                singleLine = true,
                enabled = !state.running,
                shape = RoundedCornerShape(tokens.controlRadius),
                colors = fieldColors,
                textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = state.extraArgs,
                onValueChange = viewModel::setExtraArgs,
                label = { Text(uiString("scrcpy.extraArgs"), fontSize = 12.sp) },
                singleLine = true,
                enabled = !state.running,
                shape = RoundedCornerShape(tokens.controlRadius),
                colors = fieldColors,
                textStyle = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun ScrcpySwitchRow(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val tokens = LocalDesktopTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(RoundedCornerShape(tokens.controlRadius))
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .let { if (enabled) it.pointerHoverIcon(PointerIcon.Hand) else it }
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            label,
            fontSize = 12.5.sp,
            color = if (enabled) tokens.ink else tokens.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 12.dp)
        )
        Switch(
            checked = checked,
            onCheckedChange = null,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = tokens.onAccent,
                checkedTrackColor = tokens.accent,
                uncheckedThumbColor = tokens.muted,
                uncheckedTrackColor = tokens.controlFill,
                uncheckedBorderColor = tokens.rule
            )
        )
    }
}
