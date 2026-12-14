package me.newbieeming.screen.settings

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import me.newbieeming.Config
import me.newbieeming.LocalSnackbarHostState
import me.newbieeming.component.AppUpdateDialog
import me.newbieeming.component.DesktopFilterChip
import me.newbieeming.component.uiString
import me.newbieeming.model.Environment
import me.newbieeming.model.Theme
import me.newbieeming.module.ManagedTool
import me.newbieeming.module.ManagedTools
import me.newbieeming.module.ToolInstallProgress
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_PLATFORM_TOOLS_LICENSE
import org.jetbrains.skiko.hostOs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreen(viewModel: SettingsViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    var confirmReset by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().verticalScroll(scrollState),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                AdbSettings(state, viewModel::onEvent)

                SettingsSection(uiString("settings.appearance")) {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        ThemeSettings(state, viewModel::onEvent)
                    }
                }

                SettingsSection(uiString("settings.window.section")) {
                    WindowSettings(state, viewModel::onEvent)
                }

                SettingsSection(uiString("settings.files")) {
                ToggleSetting(
                    uiString("settings.screenshot.save.enable"), checked = state.screenshotSaveEnabled,
                    onChange = { viewModel.onEvent(SettingsUiEvent.ScreenshotSettings.UpdateScreenshotSaveEnabled(it)) }
                )
                if (state.screenshotSaveEnabled) {
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        SettingRow(uiString("settings.screenshot.save.path"), subtitle = state.screenshotSavePath) {
                            TextButton(onClick = {
                                viewModel.onEvent(SettingsUiEvent.ScreenshotSettings.UpdateScreenshotSavePath)
                            }) { Text(uiString("settings.screenshot.save.select")) }
                        }
                    }
                }
            }

            SettingsSection(uiString("settings.about")) {
                Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    val subtitle = buildString {
                        append(Config.buildVersion)
                        state.updateStatusMessage?.let { append(" · ").append(it) }
                    }
                    SettingRow(uiString("settings.appVersion"), subtitle = subtitle) {
                        if (state.checkingUpdate) {
                            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        FilledTonalButton(
                            onClick = { viewModel.onEvent(SettingsUiEvent.UpdateSettings.CheckNow) },
                            enabled = !state.checkingUpdate
                        ) {
                            Text(
                                uiString(
                                    if (state.checkingUpdate) "settings.update.checking"
                                    else "settings.update.check"
                                )
                            )
                        }
                    }
                }
                state.updateError?.let { error ->
                    Text(
                        error,
                        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                ToggleSetting(
                    uiString("settings.update.autoCheck"),
                    checked = state.autoCheckUpdates,
                    onChange = { viewModel.onEvent(SettingsUiEvent.UpdateSettings.SetAutoCheck(it)) }
                )
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    SettingRow(uiString("settings.resetPreferences"), subtitle = uiString("settings.resetDescription")) {
                        OutlinedButton(
                            onClick = { confirmReset = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) { Text(uiString("settings.resetPreferences")) }
                    }
                }
            }
        }
        }
        VerticalScrollbar(
            adapter = rememberScrollbarAdapter(scrollState),
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 8.dp, horizontal = 4.dp)
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(uiString("settings.clearData.confirm.title")) },
            text = { Text(uiString("settings.clearData.confirm.message")) },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    viewModel.onEvent(SettingsUiEvent.DataManagement.ClearData)
                }) {
                    Text(uiString("settings.resetPreferences"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text(uiString("button.cancel")) } }
        )
    }

    state.availableUpdate?.let { update ->
        AppUpdateDialog(
            info = update,
            showSkipButton = false,
            onDismiss = { viewModel.onEvent(SettingsUiEvent.UpdateSettings.DismissDialog) }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AdbSettings(state: SettingsUiState, onEvent: (SettingsUiEvent) -> Unit) {
    var showLicense by remember { mutableStateOf(false) }
    val busy = state.switchingAdb || state.toolDownload != null
    val colors = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val linkError = uiString("settings.tools.linkFailed")

    fun openLink(url: String) {
        try {
            uriHandler.openUri(url)
        } catch (_: Exception) {
            scope.launch { snackbar.showSnackbar(linkError) }
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            EnvironmentHeading(uiString("settings.adb.section"))
            Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
                Column {
                    ListItem(
                        headlineContent = { Text(uiString("settings.adb.executable")) },
                        supportingContent = {
                            SelectionContainer {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(state.adbExecutable ?: uiString("settings.adb.notFound"))
                                    state.adbVersion?.let { Text(uiString("settings.adb.version", it)) }
                                }
                            }
                        },
                        leadingContent = { Icon(Icons.Outlined.Terminal, contentDescription = null) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                    )
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(uiString("settings.adb.source"), style = MaterialTheme.typography.labelLarge)
                        SingleChoiceSegmentedButtonRow {
                            Environment.entries.forEachIndexed { index, option ->
                                SegmentedButton(
                                    selected = option == state.adbEnvironment,
                                    enabled = !busy && (option != Environment.Managed ||
                                        state.installedTools[ManagedTool.PlatformTools] != null),
                                    onClick = { onEvent(SettingsUiEvent.AdbSettings.UpdateAdbEnv(option)) },
                                    shape = SegmentedButtonDefaults.itemShape(index, Environment.entries.size)
                                ) { Text(uiString(option.labelKey)) }
                            }
                        }
                        val hint = when {
                            state.adbExecutable != null -> "settings.adb.remembered"
                            state.adbEnvironment == Environment.Custom -> "settings.adb.customMissing"
                            state.adbEnvironment == Environment.Managed -> "settings.adb.managedMissing"
                            else -> "settings.adb.systemMissing"
                        }
                        Text(
                            uiString(hint), style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                        if (state.switchingAdb) LinearProgressIndicator(Modifier.fillMaxWidth())
                        state.adbError?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = colors.error)
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onEvent(SettingsUiEvent.AdbSettings.Check) }, enabled = !busy
                            ) { Text(uiString("settings.adb.check")) }
                            if (state.adbEnvironment == Environment.Custom) {
                                TextButton(
                                    onClick = { onEvent(SettingsUiEvent.AdbSettings.UpdateCustomerAdb) }, enabled = !busy
                                ) { Text(uiString("settings.adb.selectExecutable")) }
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            EnvironmentHeading(uiString("settings.tools.title"))
            Surface(shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
                Column {
                    ManagedTool.entries.forEachIndexed { index, tool ->
                        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                        ToolInstallRow(
                            tool, state,
                            onDownload = {
                                if (tool == ManagedTool.PlatformTools &&
                                    !PreferencesUtil.get(PREFERENCES_PLATFORM_TOOLS_LICENSE, false)
                                ) {
                                    showLicense = true
                                } else {
                                    onEvent(SettingsUiEvent.DownloadTool(tool))
                                }
                            },
                            onCancel = { onEvent(SettingsUiEvent.CancelToolDownload) },
                            onSelectFolder = { onEvent(SettingsUiEvent.SelectToolFolder(tool)) },
                            onHelp = {
                                openLink(
                                    if (tool == ManagedTool.Scrcpy) "https://github.com/Genymobile/scrcpy" else
                                        "https://developer.android.com/tools/releases/platform-tools#downloads"
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    if (showLicense) {
        AlertDialog(
            onDismissRequest = { showLicense = false },
            title = { Text(ManagedTool.PlatformTools.title) },
            text = {
                Column {
                    Text(uiString("settings.tools.licensePrompt"))
                    TextButton(onClick = { openLink("https://developer.android.com/studio/terms") }) {
                        Text(uiString("settings.tools.license"))
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    showLicense = false
                    onEvent(SettingsUiEvent.DownloadTool(ManagedTool.PlatformTools))
                }) { Text(uiString("settings.tools.acceptAndDownload")) }
            },
            dismissButton = { TextButton(onClick = { showLicense = false }) { Text(uiString("button.cancel")) } }
        )
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EnvironmentHeading(title)
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    }
}

@Composable
private fun EnvironmentHeading(label: String) {
    Text(
        label, Modifier.padding(start = 4.dp),
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary
    )
}

@Composable
private fun ToolInstallRow(
    tool: ManagedTool,
    state: SettingsUiState,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onSelectFolder: () -> Unit,
    onHelp: () -> Unit
) {
    val progress = state.toolDownload?.takeIf { it.first == tool }?.second
    val installed = state.installedTools[tool]
    val available = ManagedTools.archive(tool) != null
    val error = state.toolError?.takeIf { it.first == tool }?.second
    val details = when {
        progress is ToolInstallProgress.Downloading -> uiString("settings.tools.downloading")
        progress == ToolInstallProgress.Extracting -> uiString("settings.tools.extracting")
        installed != null -> installed
        !available -> uiString("settings.tools.unsupported")
        tool == ManagedTool.PlatformTools -> uiString("settings.tools.platformToolsHint")
        else -> uiString("settings.tools.scrcpyHint")
    }

    Column {
        ListItem(
            headlineContent = { Text(tool.title) },
            supportingContent = { SelectionContainer { Text(details) } },
            leadingContent = {
                Icon(
                    if (tool == ManagedTool.PlatformTools) Icons.Outlined.Build else Icons.Outlined.PhoneAndroid,
                    contentDescription = null
                )
            },
            trailingContent = {
                val busy = state.toolDownload != null || state.switchingAdb
                when {
                    progress != null -> TextButton(onClick = onCancel) { Text(uiString("button.cancel")) }
                    installed != null -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (tool == ManagedTool.Scrcpy) {
                            TextButton(onClick = onSelectFolder, enabled = !busy) {
                                Icon(Icons.Outlined.FolderOpen, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(uiString("settings.tools.selectFolder"))
                            }
                        }
                        Text(
                            uiString("settings.tools.installed"),
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    else -> Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (tool == ManagedTool.Scrcpy) {
                            TextButton(onClick = onSelectFolder, enabled = !busy) {
                                Icon(Icons.Outlined.FolderOpen, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(uiString("settings.tools.selectFolder"))
                            }
                        }
                        if (available) {
                            FilledTonalButton(onClick = onDownload, enabled = !busy) {
                                Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(uiString("settings.tools.download"))
                            }
                        } else {
                            TextButton(onClick = onHelp) { Text(uiString("settings.tools.help")) }
                        }
                    }
                }
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
        )
        if (progress != null) {
            val fraction = (progress as? ToolInstallProgress.Downloading)?.fraction
            val modifier = Modifier.fillMaxWidth().padding(start = 56.dp, end = 16.dp, bottom = 12.dp)
            if (fraction == null) LinearProgressIndicator(modifier) else LinearProgressIndicator({ fraction }, modifier)
        }
        error?.let {
            Text(
                it, Modifier.padding(start = 56.dp, end = 16.dp, bottom = 12.dp),
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun ThemeSettings(state: SettingsUiState, onEvent: (SettingsUiEvent) -> Unit) {
    Text(uiString("theme.setting"), style = MaterialTheme.typography.labelLarge)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for (theme in Config.themeList) {
            val selected = theme == state.theme
            DesktopFilterChip(
                selected = selected,
                onClick = { onEvent(SettingsUiEvent.ThemeSettings.UpdateTheme(theme)) },
                label = { Text(theme.label) },
                leadingIcon = when {
                    selected -> ({ Icon(Icons.Default.Check, null, Modifier.size(FilterChipDefaults.IconSize)) })
                    theme is Theme.Other -> ({ ThemeSwatch(theme.color.primary) })
                    else -> null
                },
                trailingIcon = if (selected && theme is Theme.Other) ({ ThemeSwatch(theme.color.primary) }) else null
            )
        }
    }
    if (hostOs.isMacOS || hostOs.isWindows) {
        var opacity by remember(state.titleBarAlpha) { mutableStateOf(state.titleBarAlpha) }
        Text(
            uiString("settings.titlebar.alphaValue", (opacity * 100).roundToInt()),
            style = MaterialTheme.typography.bodyMedium
        )
        Slider(
            value = opacity,
            onValueChange = { opacity = it },
            onValueChangeFinished = { onEvent(SettingsUiEvent.TitleBarSettings.UpdateTitleBarAlpha(opacity)) },
            modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth()
        )
    }
}

@Composable
private fun ThemeSwatch(color: Color) {
    Box(Modifier.size(16.dp).background(color, CircleShape))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WindowSettings(state: SettingsUiState, onEvent: (SettingsUiEvent) -> Unit) {
    val windowState by Config.windowState.collectAsState()
    var mode by remember { mutableStateOf(Config.getWindowSizeMode()) }
    val saved = remember { Config.getCustomWindowSizeDp() }
    var width by remember { mutableStateOf(saved.width.value.roundToInt().toString()) }
    var height by remember { mutableStateOf(saved.height.value.roundToInt().toString()) }

    val applySize = {
        val w = width.toIntOrNull()
        val h = height.toIntOrNull()
        if (w != null && w > 0 && h != null && h > 0) {
            val size = DpSize(w.dp, h.dp)
            Config.saveCustomWindowSizeDp(size)
            Config.updateWindowSize(size)
        }
    }

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(uiString("settings.window.size"), style = MaterialTheme.typography.labelLarge)
        val choices = listOf(
            Config.WindowSizeMode.Follow to "settings.window.mode.follow",
            Config.WindowSizeMode.Remember to "settings.window.mode.remember",
            Config.WindowSizeMode.Custom to "settings.window.mode.custom"
        )
        SingleChoiceSegmentedButtonRow {
            choices.forEachIndexed { index, (choice, key) ->
                SegmentedButton(
                    selected = mode == choice,
                    onClick = {
                        mode = choice
                        Config.setWindowSizeMode(choice)
                        when (choice) {
                            Config.WindowSizeMode.Follow -> Config.updateWindowSize(Config.defaultWindowSizeDp)
                            Config.WindowSizeMode.Remember -> Config.saveRememberWindowSizeDp(windowState.size)
                            Config.WindowSizeMode.Custom -> applySize()
                        }
                    },
                    shape = SegmentedButtonDefaults.itemShape(index, choices.size)
                ) { Text(uiString(key)) }
            }
        }
        if (mode == Config.WindowSizeMode.Custom) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = width, onValueChange = { width = it.filter(Char::isDigit) },
                    modifier = Modifier.width(108.dp), singleLine = true, label = { Text(uiString("settings.window.width")) }
                )
                OutlinedTextField(
                    value = height, onValueChange = { height = it.filter(Char::isDigit) },
                    modifier = Modifier.width(108.dp), singleLine = true, label = { Text(uiString("settings.window.height")) }
                )
                TextButton(
                    onClick = applySize,
                    enabled = (width.toIntOrNull() ?: 0) > 0 && (height.toIntOrNull() ?: 0) > 0
                ) { Text(uiString("settings.window.apply")) }
            }
        }
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(uiString("settings.window.closeBehavior"), style = MaterialTheme.typography.labelLarge)
        val closeOptions = listOf(
            Config.CloseBehavior.Ask to "settings.window.closeBehavior.ask",
            Config.CloseBehavior.MinimizeToTray to "settings.window.closeBehavior.tray",
            Config.CloseBehavior.Exit to "settings.window.closeBehavior.exit"
        )
        SingleChoiceSegmentedButtonRow {
            closeOptions.forEachIndexed { index, (option, key) ->
                SegmentedButton(
                    selected = state.closeBehavior == option,
                    onClick = { onEvent(SettingsUiEvent.WindowSettings.UpdateCloseBehavior(option)) },
                    shape = SegmentedButtonDefaults.itemShape(index, closeOptions.size)
                ) { Text(uiString(key)) }
            }
        }
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
    ToggleSetting(
        uiString("settings.window.trayBadge"),
        checked = state.trayBadgeEnabled,
        onChange = { onEvent(SettingsUiEvent.WindowSettings.UpdateTrayBadge(it)) }
    )
    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
    ToggleSetting(
        uiString("settings.window.trayMonochrome"),
        checked = state.trayMonochromeEnabled,
        onChange = { onEvent(SettingsUiEvent.WindowSettings.UpdateTrayMonochrome(it)) }
    )
    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(uiString("settings.debug.defaultTab"), style = MaterialTheme.typography.labelLarge)
        SingleChoiceSegmentedButtonRow {
            Config.DebugDefaultTab.entries.forEachIndexed { index, tab ->
                SegmentedButton(
                    selected = state.debugDefaultTab == tab,
                    onClick = { onEvent(SettingsUiEvent.DebugSettings.UpdateDefaultTab(tab)) },
                    shape = SegmentedButtonDefaults.itemShape(index, Config.DebugDefaultTab.entries.size)
                ) { Text(uiString(tab.titleKey), maxLines = 1) }
            }
        }
    }
    HorizontalDivider(Modifier.padding(horizontal = 16.dp))
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        var durationMs by remember(state.loadingMinDurationMs) {
            mutableStateOf(state.loadingMinDurationMs.coerceIn(0, 2000).toFloat())
        }
        Text(
            uiString("settings.loading.minDuration.value", durationMs.roundToInt()),
            style = MaterialTheme.typography.bodyMedium
        )
        Slider(
            value = durationMs,
            onValueChange = { durationMs = (it / 100f).roundToInt() * 100f },
            onValueChangeFinished = {
                onEvent(SettingsUiEvent.LoadingSettings.UpdateLoadingMinDuration(durationMs.roundToInt()))
            },
            valueRange = 0f..2000f,
            steps = 19,
            modifier = Modifier.widthIn(max = 400.dp).fillMaxWidth()
        )
    }
}

@Composable
private fun ToggleSetting(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        modifier = Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        headlineContent = { Text(label) },
        trailingContent = { Switch(checked, onCheckedChange = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent)
    )
}

@Composable
private fun SettingRow(
    label: String,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    FlowRow(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(Modifier.weight(1f).widthIn(min = 150.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), content = actions)
    }
}
