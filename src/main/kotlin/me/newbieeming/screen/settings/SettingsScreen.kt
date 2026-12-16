package me.newbieeming.screen.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import me.newbieeming.Config
import me.newbieeming.LocalSnackbarHostState
import me.newbieeming.component.LocalExitApplication
import me.newbieeming.component.uiString
import me.newbieeming.model.Environment
import me.newbieeming.module.AppUpdateController
import me.newbieeming.module.AppUpdateUiState
import me.newbieeming.module.ManagedTool
import me.newbieeming.module.ManagedTools
import me.newbieeming.module.ToolInstallProgress
import me.newbieeming.module.UpdateDownloadPhase
import me.newbieeming.theme.LocalDesktopTokens
import me.newbieeming.theme.ui.RuledSegmentedControl
import me.newbieeming.theme.ui.RuledSlider
import me.newbieeming.theme.ui.RuledSwitch
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_PLATFORM_TOOLS_LICENSE
import kotlin.math.roundToInt

private enum class SettingsCategory(
    val titleKey: String,
    val icon: ImageVector
) {
    Environment("settings.category.environment", Icons.Outlined.Terminal),
    Window("settings.category.window", Icons.Outlined.Tune),
    Paths("settings.category.paths", Icons.Outlined.FolderOpen),
    About("settings.category.about", Icons.Outlined.Info)
}

private enum class SettingsButtonVariant {
    Primary,
    Secondary,
    Danger
}

@Composable
internal fun SettingsScreen(
    @Suppress("UNUSED_PARAMETER") onOpenTheme: () -> Unit = {},
    viewModel: SettingsViewModel = viewModel()
) {
    val tokens = LocalDesktopTokens.current
    val state by viewModel.uiState.collectAsState()
    val updateState by AppUpdateController.state.collectAsState()
    val exitApp = LocalExitApplication.current
    var selectedCategory by rememberSaveable { mutableStateOf(SettingsCategory.Environment) }
    var confirmReset by remember { mutableStateOf(false) }

    val hasUpdateIndicator = updateState.hasActiveUpdate

    BoxWithConstraints(Modifier.fillMaxSize().background(tokens.canvas)) {
        if (maxWidth >= 720.dp) {
            Row(Modifier.fillMaxSize()) {
                SettingsCategorySidebar(
                    selected = selectedCategory,
                    hasUpdateIndicator = hasUpdateIndicator,
                    onSelect = { selectedCategory = it }
                )
                VerticalDivider(thickness = 1.dp, color = tokens.rule)
                Box(Modifier.weight(1f).fillMaxHeight().background(tokens.canvas)) {
                    SettingsCategoryContent(
                        selectedCategory = selectedCategory,
                        state = state,
                        updateState = updateState,
                        onEvent = viewModel::onEvent,
                        onOpenUpdateOverlay = { AppUpdateController.openDialog(showSkipButton = true) },
                        onInstallReadyUpdate = {
                            AppUpdateController.installReadyUpdate(
                                formatFailed = { uiString("settings.update.dialog.installFailed", it) },
                                onExitApplication = exitApp
                            )
                        },
                        onRequestReset = { confirmReset = true }
                    )
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                Surface(color = tokens.panel, modifier = Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                        RuledSegmentedControl(
                            options = SettingsCategory.entries,
                            selected = selectedCategory,
                            labelFor = { uiString(it.titleKey) },
                            onSelect = { selectedCategory = it },
                            fillWidth = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = tokens.rule)
                Box(Modifier.weight(1f).fillMaxWidth().background(tokens.canvas)) {
                    SettingsCategoryContent(
                        selectedCategory = selectedCategory,
                        state = state,
                        updateState = updateState,
                        onEvent = viewModel::onEvent,
                        onOpenUpdateOverlay = { AppUpdateController.openDialog(showSkipButton = true) },
                        onInstallReadyUpdate = {
                            AppUpdateController.installReadyUpdate(
                                formatFailed = { uiString("settings.update.dialog.installFailed", it) },
                                onExitApplication = exitApp
                            )
                        },
                        onRequestReset = { confirmReset = true }
                    )
                }
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            containerColor = tokens.card,
            titleContentColor = tokens.ink,
            textContentColor = tokens.ink,
            shape = RoundedCornerShape(tokens.surfaceRadius + 2.dp),
            title = {
                Text(
                    uiString("settings.clearData.confirm.title"),
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.ink
                )
            },
            text = {
                Text(
                    uiString("settings.clearData.confirm.message"),
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = tokens.muted
                )
            },
            confirmButton = {
                SettingsActionButton(
                    label = uiString("settings.resetPreferences"),
                    variant = SettingsButtonVariant.Danger,
                    onClick = {
                        confirmReset = false
                        viewModel.onEvent(SettingsUiEvent.DataManagement.ClearData)
                    }
                )
            },
            dismissButton = {
                SettingsActionButton(
                    label = uiString("button.cancel"),
                    variant = SettingsButtonVariant.Secondary,
                    onClick = { confirmReset = false }
                )
            }
        )
    }
}

@Composable
private fun SettingsCategorySidebar(
    selected: SettingsCategory,
    hasUpdateIndicator: Boolean,
    onSelect: (SettingsCategory) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    Column(
        modifier = Modifier
            .width(196.dp)
            .fillMaxHeight()
            .background(tokens.panel)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            Text(
                text = uiString("nav.settings"),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = tokens.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        HorizontalDivider(thickness = 1.dp, color = tokens.rule)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SettingsCategory.entries.forEach { category ->
                CategoryNavItem(
                    category = category,
                    selected = category == selected,
                    showIndicator = category == SettingsCategory.About && hasUpdateIndicator,
                    onClick = { onSelect(category) }
                )
            }
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = "EasyADB ${Config.buildVersion}",
            style = TextStyle(
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = tokens.muted,
                fontFeatureSettings = "tnum"
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )
    }
}

@Composable
private fun CategoryNavItem(
    category: SettingsCategory,
    selected: Boolean,
    showIndicator: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(tokens.controlRadius)
    val background = when {
        selected -> tokens.accentSoft
        hovered -> tokens.controlFill.copy(alpha = 0.6f)
        else -> Color.Transparent
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(34.dp)
            .clip(shape)
            .background(background, shape)
            .let { if (focused) it.border(1.dp, tokens.accent.copy(alpha = 0.7f), shape) else it }
            .hoverable(interactionSource = interactionSource)
            .pointerHoverIcon(PointerIcon.Hand)
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick
            )
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 2.dp)
                    .width(2.5.dp)
                    .height(16.dp)
                    .clip(CircleShape)
                    .background(tokens.accent)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 11.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Icon(
                imageVector = category.icon,
                contentDescription = null,
                tint = if (selected) tokens.accent else tokens.muted,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = uiString(category.titleKey),
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) tokens.ink else tokens.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (showIndicator) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(tokens.accent)
                )
            }
        }
    }
}

@Composable
private fun SettingsCategoryContent(
    selectedCategory: SettingsCategory,
    state: SettingsUiState,
    updateState: AppUpdateUiState,
    onEvent: (SettingsUiEvent) -> Unit,
    onOpenUpdateOverlay: () -> Unit,
    onInstallReadyUpdate: () -> Unit,
    onRequestReset: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val scrollState = remember(selectedCategory) { ScrollState(0) }
    val scrollbarStyle = LocalScrollbarStyle.current.copy(
        minimalHeight = 28.dp,
        thickness = 4.dp,
        shape = CircleShape,
        unhoverColor = tokens.muted.copy(alpha = 0.28f),
        hoverColor = tokens.muted.copy(alpha = 0.58f)
    )

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().verticalScroll(scrollState)) {
            Column(
                modifier = Modifier
                    .widthIn(max = 860.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = uiString(selectedCategory.titleKey),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.ink
                    )
                    HorizontalDivider(thickness = 1.dp, color = tokens.rule)
                }

                when (selectedCategory) {
                    SettingsCategory.Environment -> EnvironmentSettings(state, onEvent)
                    SettingsCategory.Window -> WindowCategorySettings(state, onEvent)
                    SettingsCategory.Paths -> PathsCategorySettings(state, onEvent)
                    SettingsCategory.About -> AboutCategorySettings(
                        state = state,
                        updateState = updateState,
                        onEvent = onEvent,
                        onOpenUpdateOverlay = onOpenUpdateOverlay,
                        onInstallReadyUpdate = onInstallReadyUpdate,
                        onRequestReset = onRequestReset
                    )
                }
            }
        }

        VerticalScrollbar(
            adapter = rememberScrollbarAdapter(scrollState),
            style = scrollbarStyle,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .padding(vertical = 8.dp, horizontal = 4.dp)
        )
    }
}

@Composable
private fun EnvironmentSettings(state: SettingsUiState, onEvent: (SettingsUiEvent) -> Unit) {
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

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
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
                SettingsActionButton(
                    label = uiString("settings.adb.check"),
                    icon = Icons.Outlined.Refresh,
                    variant = SettingsButtonVariant.Secondary,
                    enabled = !busy,
                    onClick = { onEvent(SettingsUiEvent.AdbSettings.Check) }
                )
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
            containerColor = tokens.card,
            titleContentColor = tokens.ink,
            textContentColor = tokens.ink,
            shape = RoundedCornerShape(tokens.surfaceRadius + 2.dp),
            title = {
                Text(
                    ManagedTool.PlatformTools.title,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.ink
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        uiString("settings.tools.licensePrompt"),
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = tokens.muted
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(tokens.controlRadius))
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { openLink("https://developer.android.com/studio/terms") }
                            .padding(vertical = 2.dp)
                    ) {
                        Text(
                            uiString("settings.tools.license"),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = tokens.accent
                        )
                        Icon(
                            Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = null,
                            tint = tokens.accent,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            },
            confirmButton = {
                SettingsActionButton(
                    label = uiString("settings.tools.acceptAndDownload"),
                    variant = SettingsButtonVariant.Primary,
                    onClick = {
                        showLicense = false
                        onEvent(SettingsUiEvent.DownloadTool(ManagedTool.PlatformTools))
                    }
                )
            },
            dismissButton = {
                SettingsActionButton(
                    label = uiString("button.cancel"),
                    variant = SettingsButtonVariant.Secondary,
                    onClick = { showLicense = false }
                )
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WindowCategorySettings(state: SettingsUiState, onEvent: (SettingsUiEvent) -> Unit) {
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

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        SettingsSection(uiString("settings.window.section")) {
            SettingControlRow(
                title = uiString("settings.nav.position"),
                subtitle = uiString("settings.nav.position.desc"),
                stackBreakpoint = 420.dp
            ) {
                RuledSegmentedControl(
                    options = Config.NavBarPosition.entries,
                    selected = state.navBarPosition,
                    labelFor = { uiString(it.titleKey) },
                    onSelect = { onEvent(SettingsUiEvent.WindowSettings.UpdateNavBarPosition(it)) }
                )
            }

            SettingsDivider()

            Column(Modifier.fillMaxWidth()) {
                val choices = listOf(
                    Config.WindowSizeMode.Follow to "settings.window.mode.follow",
                    Config.WindowSizeMode.Remember to "settings.window.mode.remember",
                    Config.WindowSizeMode.Custom to "settings.window.mode.custom"
                )
                SettingControlRow(
                    title = uiString("settings.window.size"),
                    stackBreakpoint = 520.dp
                ) {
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
                }

                if (mode == Config.WindowSizeMode.Custom) {
                    val textFieldColors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = tokens.accent,
                        unfocusedBorderColor = tokens.rule,
                        focusedContainerColor = tokens.panel,
                        unfocusedContainerColor = tokens.panel,
                        focusedLabelColor = tokens.accent,
                        unfocusedLabelColor = tokens.muted,
                        focusedTextColor = tokens.ink,
                        unfocusedTextColor = tokens.ink,
                        cursorColor = tokens.accent
                    )
                    val inputTextStyle = TextStyle(
                        fontSize = 12.5.sp,
                        fontFamily = FontFamily.Monospace,
                        color = tokens.ink,
                        fontFeatureSettings = "tnum"
                    )
                    val inputShape = RoundedCornerShape(tokens.controlRadius)

                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = width,
                            onValueChange = { width = it.filter(Char::isDigit) },
                            modifier = Modifier.width(108.dp),
                            singleLine = true,
                            textStyle = inputTextStyle,
                            shape = inputShape,
                            colors = textFieldColors,
                            label = { Text(uiString("settings.window.width"), fontSize = 11.sp) }
                        )
                        Text(
                            text = "×",
                            fontSize = 13.sp,
                            color = tokens.muted,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        OutlinedTextField(
                            value = height,
                            onValueChange = { height = it.filter(Char::isDigit) },
                            modifier = Modifier.width(108.dp),
                            singleLine = true,
                            textStyle = inputTextStyle,
                            shape = inputShape,
                            colors = textFieldColors,
                            label = { Text(uiString("settings.window.height"), fontSize = 11.sp) }
                        )
                        SettingsActionButton(
                            label = uiString("settings.window.apply"),
                            variant = SettingsButtonVariant.Secondary,
                            enabled = (width.toIntOrNull() ?: 0) > 0 && (height.toIntOrNull() ?: 0) > 0,
                            onClick = applySize,
                            height = 32.dp,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }

            SettingsDivider()

            val closeOptions = listOf(
                Config.CloseBehavior.Ask to "settings.window.closeBehavior.ask",
                Config.CloseBehavior.MinimizeToTray to "settings.window.closeBehavior.tray",
                Config.CloseBehavior.Exit to "settings.window.closeBehavior.exit"
            )
            SettingControlRow(
                title = uiString("settings.window.closeBehavior"),
                stackBreakpoint = 560.dp
            ) {
                RuledSegmentedControl(
                    options = closeOptions.map { it.first },
                    selected = state.closeBehavior,
                    labelFor = { option -> uiString(closeOptions.first { it.first == option }.second) },
                    onSelect = { option -> onEvent(SettingsUiEvent.WindowSettings.UpdateCloseBehavior(option)) }
                )
            }
        }

        SettingsSection(uiString("settings.tray.section")) {
            ToggleSetting(
                label = uiString("settings.window.trayBadge"),
                checked = state.trayBadgeEnabled,
                onChange = { onEvent(SettingsUiEvent.WindowSettings.UpdateTrayBadge(it)) }
            )
            SettingsDivider()
            ToggleSetting(
                label = uiString("settings.window.trayMonochrome"),
                checked = state.trayMonochromeEnabled,
                onChange = { onEvent(SettingsUiEvent.WindowSettings.UpdateTrayMonochrome(it)) }
            )
        }

        SettingsSection(uiString("settings.debug.section")) {
            SettingControlRow(
                title = uiString("settings.debug.defaultTab"),
                stackBreakpoint = 480.dp
            ) {
                RuledSegmentedControl(
                    options = Config.DebugDefaultTab.entries,
                    selected = state.debugDefaultTab,
                    labelFor = { uiString(it.titleKey) },
                    onSelect = { tab -> onEvent(SettingsUiEvent.DebugSettings.UpdateDefaultTab(tab)) }
                )
            }

            SettingsDivider()

            val sliderState = remember(state.loadingMinDurationMs) {
                SliderState(
                    value = state.loadingMinDurationMs.coerceIn(0, 2000).toFloat(),
                    steps = 19,
                    trackRange = 0f..2000f
                )
            }
            SettingControlRow(
                title = uiString(
                    "settings.loading.minDuration.value",
                    ((sliderState.value / 100f).roundToInt() * 100)
                ),
                titleTabularNumbers = true,
                stackBreakpoint = 480.dp
            ) {
                RuledSlider(
                    state = sliderState,
                    onValueChange = { sliderState.value = (it / 100f).roundToInt() * 100f },
                    onValueChangeFinished = {
                        onEvent(
                            SettingsUiEvent.LoadingSettings.UpdateLoadingMinDuration(
                                (sliderState.value / 100f).roundToInt() * 100
                            )
                        )
                    },
                    modifier = Modifier.width(240.dp)
                )
            }
        }
    }
}

@Composable
private fun PathsCategorySettings(state: SettingsUiState, onEvent: (SettingsUiEvent) -> Unit) {
    SettingsSection(uiString("settings.files")) {
        ToggleSetting(
            label = uiString("settings.screenshot.save.enable"),
            checked = state.screenshotSaveEnabled,
            onChange = { onEvent(SettingsUiEvent.ScreenshotSettings.UpdateScreenshotSaveEnabled(it)) }
        )
        if (state.screenshotSaveEnabled) {
            SettingsDivider()
            SettingControlRow(
                title = uiString("settings.screenshot.save.path"),
                subtitle = state.screenshotSavePath,
                monospaceSubtitle = true,
                selectableSubtitle = true,
                stackBreakpoint = 440.dp
            ) {
                SettingsActionButton(
                    label = uiString("settings.screenshot.save.select"),
                    icon = Icons.Outlined.FolderOpen,
                    variant = SettingsButtonVariant.Secondary,
                    onClick = { onEvent(SettingsUiEvent.ScreenshotSettings.UpdateScreenshotSavePath) }
                )
            }
        }
    }
}

@Composable
private fun AboutCategorySettings(
    state: SettingsUiState,
    updateState: AppUpdateUiState,
    onEvent: (SettingsUiEvent) -> Unit,
    onOpenUpdateOverlay: () -> Unit,
    onInstallReadyUpdate: () -> Unit,
    onRequestReset: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val availableInfo = updateState.availableUpdate
    val phase = updateState.phase
    val statusText = when {
        phase is UpdateDownloadPhase.Downloading && availableInfo != null -> {
            val fraction = phase.progress.fraction
            if (fraction != null) {
                uiString("nav.update.downloading", availableInfo.version, (fraction * 100f).roundToInt())
            } else {
                uiString("nav.update.downloadingIndeterminate", availableInfo.version)
            }
        }
        phase is UpdateDownloadPhase.Ready && availableInfo != null ->
            uiString("nav.update.installReady", availableInfo.version)
        phase is UpdateDownloadPhase.Installing ->
            uiString("nav.update.installing")
        availableInfo != null ->
            uiString("settings.update.available", availableInfo.version)
        else -> updateState.lastCheckMessage
    }
    val statusHighlight = availableInfo != null && (updateState.hasActiveUpdate || phase is UpdateDownloadPhase.Ready || phase is UpdateDownloadPhase.Downloading)
    val updateError = updateState.lastCheckError ?: (phase as? UpdateDownloadPhase.Error)?.message

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        SettingsSection(uiString("settings.about")) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                val versionBlock: @Composable () -> Unit = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = uiString("settings.appVersion"),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = tokens.ink
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SelectionContainer {
                                Text(
                                    text = Config.buildVersion,
                                    style = TextStyle(
                                        fontSize = 11.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        color = tokens.muted,
                                        fontFeatureSettings = "tnum"
                                    )
                                )
                            }
                            statusText?.let { status ->
                                Text("·", fontSize = 11.5.sp, color = tokens.muted)
                                Text(
                                    text = status,
                                    fontSize = 11.5.sp,
                                    color = if (statusHighlight) tokens.accent else tokens.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                            }
                        }
                    }
                }
                val actionBlock: @Composable () -> Unit = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (updateState.checkingUpdate || updateState.isInstalling) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 1.8.dp,
                                color = tokens.accent
                            )
                        }
                        if (updateState.isReadyToInstall) {
                            SettingsActionButton(
                                label = uiString("nav.update.installButton"),
                                variant = SettingsButtonVariant.Primary,
                                enabled = !updateState.isInstalling,
                                onClick = onInstallReadyUpdate
                            )
                        } else if (availableInfo != null) {
                            SettingsActionButton(
                                label = uiString("settings.update.viewUpdate"),
                                variant = SettingsButtonVariant.Primary,
                                enabled = !updateState.isInstalling,
                                onClick = onOpenUpdateOverlay
                            )
                        }
                        SettingsActionButton(
                            label = uiString(
                                if (updateState.checkingUpdate) "settings.update.checking"
                                else "settings.update.check"
                            ),
                            variant = SettingsButtonVariant.Secondary,
                            enabled = !updateState.checkingUpdate && !updateState.isInstalling,
                            onClick = { onEvent(SettingsUiEvent.UpdateSettings.CheckNow) }
                        )
                    }
                }

                if (maxWidth >= 420.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Box(Modifier.weight(1f)) { versionBlock() }
                        actionBlock()
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        versionBlock()
                        actionBlock()
                    }
                }
            }

            if (phase is UpdateDownloadPhase.Downloading) {
                Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                    RuledLinearProgress(fraction = phase.progress.fraction)
                }
            }

            updateError?.let { error ->
                Text(
                    text = error,
                    fontSize = 12.sp,
                    color = tokens.statusDanger,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                )
            }

            SettingsDivider()

            ToggleSetting(
                label = uiString("settings.update.autoCheck"),
                checked = state.autoCheckUpdates,
                onChange = { onEvent(SettingsUiEvent.UpdateSettings.SetAutoCheck(it)) }
            )
        }

        SettingsSection(
            title = uiString("settings.clearData"),
            accentColor = tokens.statusDanger
        ) {
            SettingControlRow(
                title = uiString("settings.resetPreferences"),
                subtitle = uiString("settings.resetDescription"),
                stackBreakpoint = 420.dp
            ) {
                SettingsActionButton(
                    label = uiString("settings.resetPreferences"),
                    variant = SettingsButtonVariant.Danger,
                    onClick = onRequestReset
                )
            }
            state.resetError?.let { error ->
                Text(
                    text = error,
                    fontSize = 12.sp,
                    color = tokens.statusDanger,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun SettingsSection(
    title: String,
    accentColor: Color = LocalDesktopTokens.current.accent,
    content: @Composable ColumnScope.() -> Unit
) {
    val tokens = LocalDesktopTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsSectionHeader(title = title, accentColor = accentColor)
        Surface(
            shape = RoundedCornerShape(tokens.surfaceRadius),
            color = tokens.card,
            border = BorderStroke(1.dp, tokens.rule),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(Modifier.fillMaxWidth(), content = content)
        }
    }
}

@Composable
private fun SettingsSectionHeader(
    title: String,
    accentColor: Color = LocalDesktopTokens.current.accent
) {
    val tokens = LocalDesktopTokens.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(start = 2.dp)
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(13.dp)
                .clip(CircleShape)
                .background(accentColor)
        )
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = tokens.ink
        )
    }
}

@Composable
private fun SettingsDivider() {
    val tokens = LocalDesktopTokens.current
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 1.dp,
        color = tokens.rule.copy(alpha = 0.7f)
    )
}

@Composable
private fun SettingsActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: SettingsButtonVariant = SettingsButtonVariant.Secondary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = 30.dp
) {
    val tokens = LocalDesktopTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()

    val bg = when (variant) {
        SettingsButtonVariant.Primary -> when {
            !enabled -> tokens.accent.copy(alpha = 0.4f)
            hovered -> tokens.accent.copy(alpha = 0.88f)
            else -> tokens.accent
        }
        SettingsButtonVariant.Secondary -> when {
            !enabled -> tokens.panel
            hovered -> tokens.controlFill
            else -> tokens.card
        }
        SettingsButtonVariant.Danger -> when {
            !enabled -> tokens.statusDangerSoft.copy(alpha = 0.45f)
            hovered -> tokens.statusDanger.copy(alpha = 0.22f)
            else -> tokens.statusDangerSoft
        }
    }
    val border = when (variant) {
        SettingsButtonVariant.Primary -> if (enabled) tokens.accent else tokens.accent.copy(alpha = 0.35f)
        SettingsButtonVariant.Secondary -> if (enabled) tokens.rule else tokens.rule.copy(alpha = 0.65f)
        SettingsButtonVariant.Danger -> tokens.statusDanger.copy(alpha = if (enabled) 0.5f else 0.25f)
    }
    val contentColor = when (variant) {
        SettingsButtonVariant.Primary -> if (enabled) tokens.onAccent else tokens.onAccent.copy(alpha = 0.7f)
        SettingsButtonVariant.Secondary -> if (enabled) tokens.ink else tokens.muted.copy(alpha = 0.55f)
        SettingsButtonVariant.Danger -> if (enabled) tokens.statusDanger else tokens.statusDanger.copy(alpha = 0.45f)
    }
    val iconColor = when (variant) {
        SettingsButtonVariant.Primary -> contentColor
        SettingsButtonVariant.Secondary -> if (enabled) tokens.muted else tokens.muted.copy(alpha = 0.45f)
        SettingsButtonVariant.Danger -> contentColor
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(tokens.controlRadius),
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = modifier
            .height(height)
            .hoverable(interactionSource = interactionSource, enabled = enabled)
            .let { if (enabled) it.pointerHoverIcon(PointerIcon.Hand) else it }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun RuledLinearProgress(
    fraction: Float? = null,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDesktopTokens.current
    val barModifier = modifier.fillMaxWidth().height(3.dp).clip(CircleShape)
    if (fraction == null) {
        LinearProgressIndicator(
            modifier = barModifier,
            color = tokens.accent,
            trackColor = tokens.controlFill,
            gapSize = 0.dp
        )
    } else {
        LinearProgressIndicator(
            progress = { fraction.coerceIn(0f, 1f) },
            modifier = barModifier,
            color = tokens.accent,
            trackColor = tokens.controlFill,
            drawStopIndicator = {},
            gapSize = 0.dp
        )
    }
}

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
            Surface(
                shape = RoundedCornerShape(tokens.controlRadius),
                color = tokens.panel,
                border = BorderStroke(1.dp, tokens.rule),
                modifier = Modifier.size(32.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (activePath != null) tokens.ink else tokens.muted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = headline,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = tokens.ink
                )
                SelectionContainer {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = activePath ?: missingText,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            fontFamily = if (activePath != null) FontFamily.Monospace else FontFamily.Default,
                            color = tokens.muted
                        )
                        versionText?.let { version ->
                            Text(
                                text = version,
                                style = TextStyle(
                                    fontSize = 11.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = tokens.muted,
                                    fontFeatureSettings = "tnum"
                                )
                            )
                        }
                    }
                }
            }
            if (progress != null) {
                SettingsActionButton(
                    label = uiString("button.cancel"),
                    variant = SettingsButtonVariant.Secondary,
                    onClick = onCancelDownload
                )
            } else {
                ToolStatusBadge(active = activePath != null, environment = environment)
            }
        }

        SettingsDivider()

        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val label: @Composable () -> Unit = {
                    Text(
                        text = uiString("settings.adb.source"),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = tokens.ink
                    )
                }
                val selector: @Composable () -> Unit = {
                    RuledSegmentedControl(
                        options = Environment.entries,
                        selected = environment,
                        labelFor = { uiString(it.labelKey) },
                        enabled = !busy,
                        enabledFor = { option -> option != Environment.Managed || managedInstalled },
                        onSelect = onSelectEnvironment
                    )
                }
                if (maxWidth >= 460.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        label()
                        selector()
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        label()
                        selector()
                    }
                }
            }

            Text(
                text = hint,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = tokens.muted
            )

            if (switching) {
                RuledLinearProgress()
            }

            if (progress != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val progressKey = if (progress == ToolInstallProgress.Extracting) {
                        "settings.tools.extracting"
                    } else {
                        "settings.tools.downloading"
                    }
                    val fraction = (progress as? ToolInstallProgress.Downloading)?.fraction
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = uiString(progressKey),
                            fontSize = 11.5.sp,
                            color = tokens.muted
                        )
                        if (fraction != null) {
                            Text(
                                text = "${(fraction * 100f).roundToInt()}%",
                                style = TextStyle(
                                    fontSize = 11.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = tokens.muted,
                                    fontFeatureSettings = "tnum"
                                )
                            )
                        }
                    }
                    RuledLinearProgress(fraction = fraction)
                }
            }

            error?.let {
                Text(
                    text = it,
                    fontSize = 12.sp,
                    color = tokens.statusDanger
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                primaryAction?.invoke()
                if (environment == Environment.Custom) {
                    SettingsActionButton(
                        label = customActionLabel,
                        icon = Icons.Outlined.FolderOpen,
                        variant = SettingsButtonVariant.Secondary,
                        enabled = !busy,
                        onClick = onSelectCustomPath
                    )
                }
                if (!managedInstalled && progress == null) {
                    if (downloadAvailable) {
                        SettingsActionButton(
                            label = downloadActionLabel,
                            icon = Icons.Outlined.Download,
                            variant = if (activePath == null) {
                                SettingsButtonVariant.Primary
                            } else {
                                SettingsButtonVariant.Secondary
                            },
                            enabled = !busy,
                            onClick = onDownload
                        )
                    } else {
                        SettingsActionButton(
                            label = uiString("settings.tools.help"),
                            icon = Icons.AutoMirrored.Outlined.OpenInNew,
                            variant = SettingsButtonVariant.Secondary,
                            onClick = onHelp
                        )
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
    val fg = if (active) tokens.statusOnline else tokens.statusDanger
    val bg = if (active) tokens.statusOnlineSoft else tokens.statusDangerSoft
    Surface(
        shape = RoundedCornerShape(tokens.controlRadius),
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(Modifier.size(5.dp).clip(CircleShape).background(fg))
            Text(
                text = uiString(labelKey),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = fg,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ToggleSetting(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    subtitle: String? = null,
    enabled: Boolean = true
) {
    val tokens = LocalDesktopTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if ((hovered || focused) && enabled) tokens.controlFill.copy(alpha = 0.35f) else Color.Transparent)
            .let { if (focused && enabled) it.border(1.dp, tokens.accent.copy(alpha = 0.6f), RoundedCornerShape(tokens.controlRadius)) else it }
            .hoverable(interactionSource = interactionSource, enabled = enabled)
            .toggleable(
                value = checked,
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onChange
            )
            .let { if (enabled) it.pointerHoverIcon(PointerIcon.Hand) else it }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f).padding(end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = if (enabled) tokens.ink else tokens.muted
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = tokens.muted
                )
            }
        }
        RuledSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun SettingControlRow(
    title: String,
    subtitle: String? = null,
    monospaceSubtitle: Boolean = false,
    selectableSubtitle: Boolean = false,
    titleTabularNumbers: Boolean = false,
    stackBreakpoint: Dp = 520.dp,
    control: @Composable () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    BoxWithConstraints(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        val titleStyle = TextStyle(
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = tokens.ink,
            fontFeatureSettings = if (titleTabularNumbers) "tnum" else null
        )
        val subtitleBlock: (@Composable () -> Unit)? = subtitle?.let { text ->
            {
                val subText: @Composable () -> Unit = {
                    Text(
                        text = text,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        fontFamily = if (monospaceSubtitle) FontFamily.Monospace else FontFamily.Default,
                        color = tokens.muted
                    )
                }
                if (selectableSubtitle) SelectionContainer { subText() } else subText()
            }
        }

        if (maxWidth >= stackBreakpoint) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(title, style = titleStyle)
                    subtitleBlock?.invoke()
                }
                control()
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, style = titleStyle)
                    subtitleBlock?.invoke()
                }
                control()
            }
        }
    }
}
