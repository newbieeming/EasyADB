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
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import me.newbieeming.Config
import me.newbieeming.component.DesktopFilterChip
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.AdbTransfer
import me.newbieeming.model.Environment
import me.newbieeming.model.Theme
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
fun SettingsScreen(viewModel: SettingsViewModel = viewModel()) {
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
    val options = Config.envList
    val selected = when (state.adbPath) {
        Environment.System.path -> Environment.System
        Environment.Program.path -> Environment.Program
        else -> Environment.Custom
    }
    var checking by remember(state.adbExecutable) { mutableStateOf(false) }
    var result by remember(state.adbExecutable) { mutableStateOf<Pair<Boolean, String>?>(null) }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SingleChoiceSegmentedButtonRow {
            options.forEachIndexed { index, (label, option) ->
                SegmentedButton(
                    selected = option === selected,
                    enabled = !state.switchingAdb,
                    onClick = { onEvent(SettingsUiEvent.AdbSettings.UpdateAdbEnv(option)) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size)
                ) { Text(label) }
            }
        }
        SelectionContainer {
            SettingRow(uiString("settings.adb.executable"), subtitle = state.adbExecutable)
        }
        if (selected === Environment.Custom) {
            TextButton(
                onClick = { onEvent(SettingsUiEvent.AdbSettings.UpdateCustomerAdb) },
                enabled = !state.switchingAdb
            ) { Text(uiString("settings.adb.selectExecutable")) }
        }
        if (state.switchingAdb || checking) LinearProgressIndicator(Modifier.fillMaxWidth())
        OutlinedButton(
            enabled = !checking && !state.switchingAdb,
            onClick = {
                val executable = state.adbExecutable
                checking = true
                scope.launch {
                    try {
                        result = true to AdbTransfer.version(executable)
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (exception: Exception) {
                        result = false to (exception.message ?: exception.javaClass.simpleName)
                    } finally {
                        checking = false
                    }
                }
            }
        ) { Text(uiString("settings.adb.check")) }
        state.adbError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        result?.let { (ok, output) ->
            SelectionContainer {
                Text(
                    output.ifBlank { uiString(if (ok) "settings.adb.ready" else "settings.adb.checkFailed") },
                    fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                    color = if (ok) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                )
            }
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
