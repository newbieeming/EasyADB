package me.newbieeming.screen.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import me.newbieeming.Config
import me.newbieeming.LocalSnackbarHostState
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

private enum class SettingsGroup(val label: String, val icon: ImageVector) {
    Adb("adb.config", Icons.Outlined.Terminal),
    Appearance("settings.appearance", Icons.Outlined.Palette),
    Files("settings.files", Icons.Outlined.Folder),
    About("settings.about", Icons.Outlined.Info)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreen(viewModel: SettingsViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    var confirmReset by remember { mutableStateOf(false) }
    var group by remember { mutableStateOf(SettingsGroup.Adb) }

    val content: @Composable () -> Unit = {
        key(group) { SettingsContent(group, state, viewModel::onEvent) { confirmReset = true } }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 740.dp) {
            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier.width(152.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SettingsGroup.entries.forEach { item ->
                        NavigationDrawerItem(
                            selected = group == item, onClick = { group = item },
                            icon = { Icon(item.icon, null) }, label = { Text(uiString(item.label)) }
                        )
                    }
                }
                VerticalDivider()
                Box(Modifier.weight(1f).fillMaxHeight()) { content() }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                PrimaryScrollableTabRow(
                    selectedTabIndex = group.ordinal, edgePadding = 12.dp,
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    SettingsGroup.entries.forEach { item ->
                        Tab(selected = group == item, onClick = { group = item }, text = { Text(uiString(item.label)) })
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) { content() }
            }
        }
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
}

@Composable
private fun SettingsContent(
    group: SettingsGroup, state: SettingsUiState, onEvent: (SettingsUiEvent) -> Unit, onReset: () -> Unit
) {
    Column(
        Modifier.widthIn(max = 760.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(uiString(group.label), style = MaterialTheme.typography.headlineSmall)
        when (group) {
            SettingsGroup.Adb -> AdbSettings(state, onEvent)
            SettingsGroup.Appearance -> {
                ThemeSettings(state, onEvent)
                WindowSettings(state, onEvent)
            }
            SettingsGroup.Files -> {
                ToggleSetting(
                    uiString("settings.screenshot.save.enable"), checked = state.screenshotSaveEnabled,
                    onChange = { onEvent(SettingsUiEvent.ScreenshotSettings.UpdateScreenshotSaveEnabled(it)) }
                )
                if (state.screenshotSaveEnabled) {
                    SettingRow(uiString("settings.screenshot.save.path"), subtitle = state.screenshotSavePath) {
                        TextButton(onClick = {
                            onEvent(SettingsUiEvent.ScreenshotSettings.UpdateScreenshotSavePath)
                        }) { Text(uiString("settings.screenshot.save.select")) }
                    }
                }
            }
            SettingsGroup.About -> {
                SettingRow(uiString("settings.appVersion"), subtitle = Config.buildVersion)
                HorizontalDivider()
                SettingRow(uiString("settings.resetPreferences"), subtitle = uiString("settings.resetDescription")) {
                    OutlinedButton(
                        onClick = onReset,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) { Text(uiString("settings.resetPreferences")) }
                }
            }
        }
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
                when {
                    progress != null -> TextButton(onClick = onCancel) { Text(uiString("button.cancel")) }
                    installed != null -> Text(
                        uiString("settings.tools.installed"),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    available -> FilledTonalButton(
                        onClick = onDownload, enabled = state.toolDownload == null && !state.switchingAdb
                    ) {
                        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(uiString("settings.tools.download"))
                    }
                    else -> TextButton(onClick = onHelp) { Text(uiString("settings.tools.help")) }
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

    HorizontalDivider()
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
    ToggleSetting(
        uiString("settings.window.keepRunningOnClose"),
        checked = state.keepRunningOnClose,
        onChange = { onEvent(SettingsUiEvent.WindowSettings.UpdateKeepRunningOnClose(it)) }
    )
    var duration by remember(state.loadingMinDurationMs) { mutableStateOf(state.loadingMinDurationMs.toString()) }
    SettingRow(uiString("settings.loading.minDuration.hint")) {
        OutlinedTextField(
            value = duration,
            onValueChange = { duration = it.filter(Char::isDigit) },
            singleLine = true,
            modifier = Modifier.width(96.dp)
        )
        TextButton(
            onClick = { duration.toIntOrNull()?.let { onEvent(SettingsUiEvent.LoadingSettings.UpdateLoadingMinDuration(it)) } },
            enabled = duration.toIntOrNull()?.let { it != state.loadingMinDurationMs } == true
        ) { Text(uiString("settings.window.apply")) }
    }
}

@Composable
private fun ToggleSetting(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        modifier = Modifier.toggleable(value = checked, role = Role.Switch, onValueChange = onChange),
        headlineContent = { Text(label) },
        trailingContent = { Switch(checked, onCheckedChange = null) }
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
