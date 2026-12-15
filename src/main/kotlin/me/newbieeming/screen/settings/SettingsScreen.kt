package me.newbieeming.screen.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import me.newbieeming.Config
import me.newbieeming.LocalSnackbarHostState
import me.newbieeming.component.AppUpdateDialog
import me.newbieeming.component.uiString
import me.newbieeming.model.Environment
import me.newbieeming.module.ManagedTool
import me.newbieeming.module.ManagedTools
import me.newbieeming.module.ToolInstallProgress
import me.newbieeming.screen.theme.RuledSegmentedControl
import me.newbieeming.screen.theme.RuledSlider
import me.newbieeming.theme.LocalDesktopTokens
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_PLATFORM_TOOLS_LICENSE
import org.jetbrains.skiko.hostOs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsScreen(
    onOpenTheme: () -> Unit = {},
    viewModel: SettingsViewModel = viewModel()
) {
    val tokens = LocalDesktopTokens.current
    val state by viewModel.uiState.collectAsState()
    var confirmReset by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()
    Box(Modifier.fillMaxSize().background(tokens.canvas)) {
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
                    ThemeSettings(state, viewModel::onEvent, onOpenTheme)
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
                        SettingsDivider()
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
                            color = tokens.statusDanger,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    SettingsDivider()
                    ToggleSetting(
                        uiString("settings.update.autoCheck"),
                        checked = state.autoCheckUpdates,
                        onChange = { viewModel.onEvent(SettingsUiEvent.UpdateSettings.SetAutoCheck(it)) }
                    )
                    SettingsDivider()
                    Box(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        SettingRow(uiString("settings.resetPreferences"), subtitle = uiString("settings.resetDescription")) {
                            OutlinedButton(
                                onClick = { confirmReset = true },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = tokens.statusDanger),
                                border = BorderStroke(1.dp, tokens.statusDanger.copy(alpha = 0.5f))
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
    val tokens = LocalDesktopTokens.current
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
        val adbManagedPath = state.installedTools[ManagedTool.PlatformTools]
        val adbHint = when {
            state.adbExecutable != null -> "settings.adb.remembered"
            state.adbEnvironment == Environment.Custom -> "settings.adb.customMissing"
            state.adbEnvironment == Environment.Managed -> "settings.adb.managedMissing"
            else -> "settings.adb.systemMissing"
        }
        val adbDownloadProgress = state.toolDownload?.takeIf { it.first == ManagedTool.PlatformTools }?.second
        val adbDownloadError = state.toolError?.takeIf { it.first == ManagedTool.PlatformTools }?.second

        ToolEnvironmentCard(
            sectionTitle = uiString("settings.adb.section"),
            icon = Icons.Outlined.Terminal,
            headline = uiString("settings.adb.executable"),
            activePath = state.adbExecutable,
            missingText = uiString("settings.adb.notFound"),
            versionText = state.adbVersion?.let { uiString("settings.adb.version", it) },
            environment = state.adbEnvironment,
            managedInstalled = adbManagedPath != null,
            hint = uiString(adbHint),
            switching = state.switchingAdb,
            progress = adbDownloadProgress,
            error = state.adbError ?: adbDownloadError,
            busy = busy,
            customActionLabel = uiString("settings.adb.selectExecutable"),
            downloadActionLabel = uiString("settings.adb.downloadManaged"),
            downloadAvailable = ManagedTools.archive(ManagedTool.PlatformTools) != null,
            onSelectEnvironment = { onEvent(SettingsUiEvent.AdbSettings.UpdateAdbEnv(it)) },
            onSelectCustomPath = { onEvent(SettingsUiEvent.AdbSettings.UpdateCustomerAdb) },
            onDownload = {
                if (!PreferencesUtil.get(PREFERENCES_PLATFORM_TOOLS_LICENSE, false)) {
                    showLicense = true
                } else {
                    onEvent(SettingsUiEvent.DownloadTool(ManagedTool.PlatformTools))
                }
            },
            onCancelDownload = { onEvent(SettingsUiEvent.CancelToolDownload) },
            onHelp = { openLink("https://developer.android.com/tools/releases/platform-tools#downloads") },
            primaryAction = {
                OutlinedButton(
                    onClick = { onEvent(SettingsUiEvent.AdbSettings.Check) },
                    enabled = !busy,
                    shape = RoundedCornerShape(tokens.controlRadius),
                    border = BorderStroke(1.dp, tokens.rule),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.height(32.dp)
                ) { Text(uiString("settings.adb.check"), color = tokens.ink) }
            }
        )

        val scrcpyPath = state.installedTools[ManagedTool.Scrcpy]
        val scrcpyHint = when {
            scrcpyPath != null -> "settings.adb.remembered"
            state.scrcpyEnvironment == Environment.Custom -> "settings.tools.scrcpyCustomMissing"
            else -> "settings.tools.scrcpySystemMissing"
        }
        val scrcpyProgress = state.toolDownload?.takeIf { it.first == ManagedTool.Scrcpy }?.second
        val scrcpyError = state.toolError?.takeIf { it.first == ManagedTool.Scrcpy }?.second

        ToolEnvironmentCard(
            sectionTitle = uiString("settings.scrcpy.section"),
            icon = Icons.Outlined.PhoneAndroid,
            headline = uiString("settings.tools.scrcpyExecutable"),
            activePath = scrcpyPath,
            missingText = uiString("settings.tools.scrcpyNotFound"),
            environment = state.scrcpyEnvironment,
            managedInstalled = state.scrcpyManagedPath != null,
            hint = uiString(scrcpyHint),
            progress = scrcpyProgress,
            error = scrcpyError,
            busy = busy,
            customActionLabel = uiString("settings.tools.selectFolder"),
            downloadActionLabel = uiString("settings.tools.downloadScrcpy"),
            downloadAvailable = ManagedTools.archive(ManagedTool.Scrcpy) != null,
            onSelectEnvironment = { onEvent(SettingsUiEvent.UpdateScrcpyEnv(it)) },
            onSelectCustomPath = { onEvent(SettingsUiEvent.SelectToolFolder(ManagedTool.Scrcpy)) },
            onDownload = { onEvent(SettingsUiEvent.DownloadTool(ManagedTool.Scrcpy)) },
            onCancelDownload = { onEvent(SettingsUiEvent.CancelToolDownload) },
            onHelp = { openLink("https://github.com/Genymobile/scrcpy") }
        )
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
    val tokens = LocalDesktopTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EnvironmentHeading(title)
        Surface(
            shape = RoundedCornerShape(tokens.surfaceRadius),
            color = tokens.card,
            border = BorderStroke(1.dp, tokens.rule)
        ) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    }
}

@Composable
private fun SettingsDivider() {
    val tokens = LocalDesktopTokens.current
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 1.dp,
        color = tokens.rule
    )
}

@Composable
private fun EnvironmentHeading(label: String) {
    val tokens = LocalDesktopTokens.current
    Text(
        label, Modifier.padding(start = 4.dp),
        style = MaterialTheme.typography.titleSmall, color = tokens.accent
    )
}

/**
 * Shared Material 3 card layout for configurable CLI tool environments (ADB and scrcpy).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ToolEnvironmentCard(
    sectionTitle: String,
    icon: ImageVector,
    headline: String,
    activePath: String?,
    missingText: String,
    versionText: String? = null,
    environment: Environment,
    managedInstalled: Boolean,
    hint: String,
    switching: Boolean = false,
    progress: ToolInstallProgress? = null,
    error: String? = null,
    busy: Boolean,
    customActionLabel: String,
    downloadActionLabel: String,
    downloadAvailable: Boolean,
    onSelectEnvironment: (Environment) -> Unit,
    onSelectCustomPath: () -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onHelp: () -> Unit,
    primaryAction: (@Composable () -> Unit)? = null
) {
    val tokens = LocalDesktopTokens.current
    SettingsSection(sectionTitle) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tokens.muted, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(headline, style = MaterialTheme.typography.bodyLarge, color = tokens.ink)
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(activePath ?: missingText, style = MaterialTheme.typography.bodySmall, color = tokens.muted)
                        versionText?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = tokens.muted) }
                    }
                }
            }
            if (progress != null) {
                TextButton(
                    onClick = onCancelDownload,
                    shape = RoundedCornerShape(tokens.controlRadius),
                    modifier = Modifier.height(32.dp)
                ) { Text(uiString("button.cancel")) }
            } else {
                ToolStatusBadge(active = activePath != null, environment = environment)
            }
        }
        SettingsDivider()
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    uiString("settings.adb.source"),
                    style = MaterialTheme.typography.labelLarge,
                    color = tokens.ink
                )
                RuledSegmentedControl(
                    options = Environment.entries,
                    selected = environment,
                    labelFor = { uiString(it.labelKey) },
                    enabled = !busy,
                    enabledFor = { option -> option != Environment.Managed || managedInstalled },
                    onSelect = onSelectEnvironment
                )
            }
            Text(hint, style = MaterialTheme.typography.bodySmall, color = tokens.muted)
            if (switching) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (progress != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val progressKey = if (progress == ToolInstallProgress.Extracting) {
                        "settings.tools.extracting"
                    } else {
                        "settings.tools.downloading"
                    }
                    Text(
                        uiString(progressKey),
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.muted
                    )
                    val fraction = (progress as? ToolInstallProgress.Downloading)?.fraction
                    if (fraction == null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
            error?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = tokens.statusDanger)
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                primaryAction?.invoke()
                if (environment == Environment.Custom) {
                    OutlinedButton(
                        onClick = onSelectCustomPath,
                        enabled = !busy,
                        shape = RoundedCornerShape(tokens.controlRadius),
                        border = BorderStroke(1.dp, tokens.rule),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Icon(
                            Icons.Outlined.FolderOpen,
                            contentDescription = null,
                            tint = tokens.muted,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(customActionLabel, color = tokens.ink)
                    }
                }
                if (!managedInstalled && progress == null) {
                    if (downloadAvailable) {
                        ToolDownloadButton(
                            label = downloadActionLabel,
                            emphasized = activePath == null,
                            enabled = !busy,
                            onClick = onDownload
                        )
                    } else {
                        TextButton(
                            onClick = onHelp,
                            shape = RoundedCornerShape(tokens.controlRadius),
                            modifier = Modifier.height(32.dp)
                        ) { Text(uiString("settings.tools.help")) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolStatusBadge(active: Boolean, environment: Environment) {
    val tokens = LocalDesktopTokens.current
    val labelKey = when {
        !active -> "settings.tools.unavailable"
        environment == Environment.System -> "settings.tools.autoDetected"
        environment == Environment.Managed -> "settings.tools.installed"
        else -> "settings.tools.customBadge"
    }
    Surface(
        shape = RoundedCornerShape(tokens.controlRadius),
        color = if (active) tokens.statusOnlineSoft else tokens.statusDangerSoft,
        border = BorderStroke(
            1.dp,
            (if (active) tokens.statusOnline else tokens.statusDanger).copy(alpha = 0.35f)
        )
    ) {
        Text(
            uiString(labelKey),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = if (active) tokens.statusOnline else tokens.statusDanger
        )
    }
}

@Composable
private fun ToolDownloadButton(label: String, emphasized: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val tokens = LocalDesktopTokens.current
    val containerColor = if (emphasized) tokens.accent else tokens.controlFill
    val contentColor = if (emphasized) tokens.onAccent else tokens.ink
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(tokens.controlRadius),
        colors = ButtonDefaults.buttonColors(containerColor = containerColor, contentColor = contentColor),
        border = if (emphasized) null else BorderStroke(1.dp, tokens.rule),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
        modifier = Modifier.height(32.dp)
    ) {
        Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(label)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeSettings(
    state: SettingsUiState,
    onEvent: (SettingsUiEvent) -> Unit,
    onOpenTheme: () -> Unit
) {
    val tokens = LocalDesktopTokens.current

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(uiString("settings.nav.position"), style = MaterialTheme.typography.labelLarge, color = tokens.ink)
        Text(uiString("settings.nav.position.desc"), style = MaterialTheme.typography.bodySmall, color = tokens.muted)
        RuledSegmentedControl(
            options = Config.NavBarPosition.entries,
            selected = state.navBarPosition,
            labelFor = { uiString(it.titleKey) },
            onSelect = { onEvent(SettingsUiEvent.WindowSettings.UpdateNavBarPosition(it)) }
        )
    }
    SettingsDivider()
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(uiString("theme.setting"), style = MaterialTheme.typography.labelLarge, color = tokens.ink)
        RuledSegmentedControl(
            options = Config.AppearanceMode.entries,
            selected = state.appearanceMode,
            labelFor = { uiString(it.titleKey) },
            onSelect = { onEvent(SettingsUiEvent.ThemeSettings.UpdateAppearanceMode(it)) }
        )
    }
    SettingsDivider()
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(uiString("theme.section.presets"), style = MaterialTheme.typography.labelLarge, color = tokens.ink)
        RuledSegmentedControl(
            options = Config.ThemePreset.entries,
            selected = state.themePreset,
            labelFor = { uiString(it.titleKey) },
            onSelect = { onEvent(SettingsUiEvent.ThemeSettings.UpdateThemePreset(it)) }
        )
    }
    SettingsDivider()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(onClick = onOpenTheme)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = uiString("settings.appearance.openTheme"),
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.accent,
            modifier = Modifier.weight(1f).padding(end = 12.dp)
        )
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = tokens.accent,
            modifier = Modifier.size(18.dp)
        )
    }
    if (hostOs.isMacOS || hostOs.isWindows) {
        SettingsDivider()
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val sliderState = remember(state.titleBarAlpha) {
                SliderState(
                    value = state.titleBarAlpha.coerceIn(0.4f, 1f),
                    trackRange = 0.4f..1f
                )
            }
            Text(
                uiString("settings.titlebar.alphaValue", (sliderState.value * 100).roundToInt()),
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.ink
            )
            RuledSlider(
                state = sliderState,
                onValueChange = { sliderState.value = it },
                onValueChangeFinished = {
                    onEvent(SettingsUiEvent.TitleBarSettings.UpdateTitleBarAlpha(sliderState.value))
                },
                modifier = Modifier.width(260.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WindowSettings(state: SettingsUiState, onEvent: (SettingsUiEvent) -> Unit) {
    val tokens = LocalDesktopTokens.current
    val windowState by Config.windowState.collectAsState()
    var mode by remember { mutableStateOf(Config.getWindowSizeMode()) }
    val saved = remember { Config.getCustomWindowSizeDp() }
    var width by remember { mutableStateOf(saved.width.value.roundToInt().toString()) }
    var height by remember { mutableStateOf(saved.height.value.roundToInt().toString()) }

    val applySize = {
        val w = width.toIntOrNull()
        val h = height.toIntOrNull()
        if (w != null && w > 0 && h != null && h > 0) {
            val size = Config.clampWindowSize(DpSize(w.dp, h.dp))
            width = size.width.value.roundToInt().toString()
            height = size.height.value.roundToInt().toString()
            Config.saveCustomWindowSizeDp(size)
            Config.updateWindowSize(size)
        }
    }

    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(uiString("settings.window.size"), style = MaterialTheme.typography.labelLarge, color = tokens.ink)
        val choices = listOf(
            Config.WindowSizeMode.Follow to "settings.window.mode.follow",
            Config.WindowSizeMode.Remember to "settings.window.mode.remember",
            Config.WindowSizeMode.Custom to "settings.window.mode.custom"
        )
        RuledSegmentedControl(
            options = choices.map { it.first },
            selected = mode,
            labelFor = { choice -> uiString(choices.first { it.first == choice }.second) },
            onSelect = { choice ->
                mode = choice
                Config.setWindowSizeMode(choice)
                when (choice) {
                    Config.WindowSizeMode.Follow -> Config.updateWindowSize(Config.defaultWindowSizeDp)
                    Config.WindowSizeMode.Remember -> Config.saveRememberWindowSizeDp(windowState.size)
                    Config.WindowSizeMode.Custom -> applySize()
                }
            }
        )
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
    SettingsDivider()
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(uiString("settings.window.closeBehavior"), style = MaterialTheme.typography.labelLarge, color = tokens.ink)
        val closeOptions = listOf(
            Config.CloseBehavior.Ask to "settings.window.closeBehavior.ask",
            Config.CloseBehavior.MinimizeToTray to "settings.window.closeBehavior.tray",
            Config.CloseBehavior.Exit to "settings.window.closeBehavior.exit"
        )
        RuledSegmentedControl(
            options = closeOptions.map { it.first },
            selected = state.closeBehavior,
            labelFor = { option -> uiString(closeOptions.first { it.first == option }.second) },
            onSelect = { option -> onEvent(SettingsUiEvent.WindowSettings.UpdateCloseBehavior(option)) }
        )
    }
    SettingsDivider()
    ToggleSetting(
        uiString("settings.window.trayBadge"),
        checked = state.trayBadgeEnabled,
        onChange = { onEvent(SettingsUiEvent.WindowSettings.UpdateTrayBadge(it)) }
    )
    SettingsDivider()
    ToggleSetting(
        uiString("settings.window.trayMonochrome"),
        checked = state.trayMonochromeEnabled,
        onChange = { onEvent(SettingsUiEvent.WindowSettings.UpdateTrayMonochrome(it)) }
    )
    SettingsDivider()
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(uiString("settings.debug.defaultTab"), style = MaterialTheme.typography.labelLarge, color = tokens.ink)
        RuledSegmentedControl(
            options = Config.DebugDefaultTab.entries,
            selected = state.debugDefaultTab,
            labelFor = { uiString(it.titleKey) },
            onSelect = { tab -> onEvent(SettingsUiEvent.DebugSettings.UpdateDefaultTab(tab)) }
        )
    }
    SettingsDivider()
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val sliderState = remember(state.loadingMinDurationMs) {
            SliderState(
                value = state.loadingMinDurationMs.coerceIn(0, 2000).toFloat(),
                steps = 19,
                trackRange = 0f..2000f
            )
        }
        Text(
            uiString("settings.loading.minDuration.value", ((sliderState.value / 100f).roundToInt() * 100)),
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.ink
        )
        RuledSlider(
            state = sliderState,
            onValueChange = { sliderState.value = (it / 100f).roundToInt() * 100f },
            onValueChangeFinished = {
                onEvent(SettingsUiEvent.LoadingSettings.UpdateLoadingMinDuration((sliderState.value / 100f).roundToInt() * 100))
            },
            modifier = Modifier.width(260.dp)
        )
    }
}

@Composable
private fun ToggleSetting(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val tokens = LocalDesktopTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .pointerHoverIcon(PointerIcon.Hand)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            color = tokens.ink,
            modifier = Modifier.weight(1f).padding(end = 12.dp)
        )
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
private fun SettingRow(
    label: String,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val tokens = LocalDesktopTokens.current
    FlowRow(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(Modifier.weight(1f).widthIn(min = 150.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = tokens.ink)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = tokens.muted)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), content = actions)
    }
}
