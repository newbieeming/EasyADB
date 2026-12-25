package me.newbieeming.screen.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import com.android.ddmlib.IDevice
import kotlinx.coroutines.launch
import me.newbieeming.LocalSnackbarHostState
import me.newbieeming.LocalWindowActive
import me.newbieeming.component.APP_DEFAULT_SPLIT_RATIO
import me.newbieeming.component.DetailField
import me.newbieeming.component.DesktopTooltip
import me.newbieeming.component.PaneHeader
import me.newbieeming.component.ResizableHorizontalSplitPane
import me.newbieeming.component.TooltipIconButton
import me.newbieeming.component.WorkspaceEmpty
import me.newbieeming.component.WorkspaceSearch
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.ApkMetadata
import me.newbieeming.ddmlib.AppInfo
import me.newbieeming.ddmlib.AppPackageDetails
import me.newbieeming.ddmlib.AppPermissionInfo
import me.newbieeming.ddmlib.ClipboardUtil
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.ddmlib.ManifestMetaData
import me.newbieeming.ddmlib.ProcessInfo
import me.newbieeming.ddmlib.loadApkMetadata
import me.newbieeming.ddmlib.loadInfo
import me.newbieeming.screen.empty.EmptyScreen
import me.newbieeming.screen.file.FilePathRequest
import me.newbieeming.theme.LocalDesktopTokens
import me.newbieeming.theme.ui.ThemeBackdropLayer
import me.newbieeming.theme.ui.ThemeBackdropPlacement
import me.newbieeming.util.PreferencesUtil

private const val APP_LIST_BACKDROP_ALPHA = 0.42f
private const val APP_DETAIL_BACKDROP_ALPHA = 0.72f

@Composable
internal fun AppScreen(
    onOpenFileLocation: (FilePathRequest) -> Unit,
    taskPaneOpen: Boolean = false,
    onCloseTaskPane: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    viewModel: AppViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val activeDevice by DeviceManager.device.collectAsState()
    val snackbar = LocalSnackbarHostState.current
    val windowActive = LocalWindowActive.current
    DisposableEffect(viewModel, windowActive) {
        if (windowActive) {
            viewModel.onEvent(AppUiEvent.Lifecycle.Show)
        }
        onDispose {
            if (windowActive) {
                viewModel.onEvent(AppUiEvent.Lifecycle.Dispose)
            }
        }
    }
    LaunchedEffect(state.message) {
        if (state.message.isNotBlank()) {
            snackbar.showSnackbar(state.message)
            viewModel.clearMessage(state.message)
        }
    }

    val device = activeDevice
    if (device == null || state.device !== device) EmptyScreen(onOpenSettings = onOpenSettings)
    else BoxWithConstraints(Modifier.fillMaxSize()) {
        AppWorkspace(
            device = device,
            state = state,
            onEvent = viewModel::onEvent,
            inlineDetails = maxWidth >= 760.dp && !taskPaneOpen,
            taskPaneOpen = taskPaneOpen,
            onCloseTaskPane = onCloseTaskPane,
            onOpenFileLocation = onOpenFileLocation
        )
    }
}

@Composable
private fun AppWorkspace(
    device: IDevice,
    state: AppUiState,
    onEvent: (AppUiEvent) -> Unit,
    inlineDetails: Boolean,
    taskPaneOpen: Boolean,
    onCloseTaskPane: () -> Unit,
    onOpenFileLocation: (FilePathRequest) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val processes = state.mode == AppShowMode.ProcessMode
    val icon = if (processes) Icons.Outlined.Memory else Icons.Outlined.Android
    var selectedKey by remember(device, state.mode) { mutableStateOf<String?>(null) }
    var detailsDismissed by remember(device, state.mode, state.filter) { mutableStateOf(false) }
    var confirmation by remember(device) { mutableStateOf<Pair<String, AppUiEvent.AppOperation>?>(null) }
    val query = remember(state.filter) { state.filter.trim() }
    val filter = remember(query) {
        if (query.isEmpty()) null
        else {
            val regex = runCatching { Regex(query, RegexOption.IGNORE_CASE) }.getOrNull()
            val matches: (String) -> Boolean = { regex?.containsMatchIn(it) ?: it.contains(query, ignoreCase = true) }
            matches
        }
    }
    val inspectedArchives = remember(device) { mutableStateMapOf<AppInfo, ApkMetadata>() }
    val archives by remember(state.appMetadata, inspectedArchives) {
        derivedStateOf {
            if (inspectedArchives.isEmpty()) state.appMetadata
            else state.appMetadata + inspectedArchives.toMap()
        }
    }
    val apps = remember(state.appList, filter, archives) {
        if (filter == null) state.appList
        else state.appList.filter { entry -> filter(entry.packageName) || archives[entry]?.label?.let(filter) == true }
    }
    val running = remember(state.processList, filter, query) {
        if (filter == null) state.processList
        else state.processList.filter { filter(it.name) || it.pid == query }
    }
    val app = if (processes || detailsDismissed) null else {
        apps.firstOrNull { it.packageName == selectedKey } ?: apps.firstOrNull().takeIf { inlineDetails }
    }
    val process = if (processes) running.firstOrNull { it.pid == selectedKey } else null
    val archive = app?.let(archives::get)
    val explicitlySelected = app != null && selectedKey == app.packageName
    var loadingManifest by remember(device, app) { mutableStateOf(archive?.manifestMetaData == null) }
    LaunchedEffect(device, app, explicitlySelected) {
        if (app != null && archive?.manifestMetaData == null) {
            loadingManifest = archive?.manifestMetaData == null
            try {
                app.loadApkMetadata(device, allowFullPull = explicitlySelected, includeManifestMetaData = true)
                    ?.let { inspectedArchives[app] = it }
            } finally {
                loadingManifest = false
            }
        }
    }

    val copyToClipboard: (String) -> Unit = { text ->
        ClipboardUtil.setSysClipboardText(text)
        scope.launch { snackbar.showSnackbar(uiString("home.copied")) }
    }
    val operate: (AppUiEvent.AppOperation) -> Unit = { operation ->
        if (DeviceManager.device.value === device) onEvent(operation)
    }
    val details: @Composable () -> Unit = {
        if (app != null) AppDetails(
            app, archive, device, state.appRevision, loadingManifest, onOpenFileLocation,
            onCopy = copyToClipboard,
            onClose = { selectedKey = null; detailsDismissed = true }, operate = operate,
            confirm = { message, event -> confirmation = message to event }
        )
        if (process != null) ProcessDetails(process, state.isRoot, { selectedKey = null }, operate)
    }

    val loadingNames = !processes && state.isLoadingLabels
    var splitFraction by remember {
        mutableStateOf(
            PreferencesUtil.get(
                PreferencesUtil.PREFERENCES_APP_SPLIT_RATIO,
                APP_DEFAULT_SPLIT_RATIO
            ).takeIf { it.isFinite() && it in 0.05f..0.95f } ?: APP_DEFAULT_SPLIT_RATIO
        )
    }
    val listState = rememberLazyListState()
    val listPane: @Composable () -> Unit = {
        val noResults = if (processes) running.isEmpty() else apps.isEmpty()
        Box(Modifier.fillMaxSize().background(tokens.canvas)) {
            ThemeBackdropLayer(
                tokens = tokens,
                placement = ThemeBackdropPlacement.Left,
                modifier = Modifier.fillMaxSize(),
                alphaScale = APP_LIST_BACKDROP_ALPHA
            )
            if (noResults) {
                if (!state.isLoading) WorkspaceEmpty(
                    icon, uiString(if (loadingNames) "app.loadingNames" else "app.noResults"), modifier = Modifier.fillMaxSize()
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    if (processes) {
                        items(running, key = { it.pid }) { entry ->
                            AppRow(
                                title = entry.name,
                                subtitle = uiString("app.processSummary", entry.pid, entry.user),
                                icon = icon,
                                selected = entry.pid == selectedKey,
                                onClick = {
                                    if (taskPaneOpen) onCloseTaskPane()
                                    selectedKey = entry.pid
                                },
                                trailing = uiString("app.processUsage", entry.cpu, entry.mem)
                            )
                            HorizontalDivider(thickness = 1.dp, color = tokens.rule.copy(alpha = 0.5f))
                        }
                    } else {
                        items(apps, key = { it.packageName }) { entry ->
                            val label = archives[entry]?.label
                            AppRow(
                                title = label ?: entry.packageName,
                                subtitle = if (label == null) entry.path.takeIf { it.isNotBlank() } else entry.packageName,
                                icon = icon,
                                selected = entry.packageName == app?.packageName,
                                onClick = {
                                    if (taskPaneOpen) onCloseTaskPane()
                                    selectedKey = entry.packageName
                                    detailsDismissed = false
                                }
                            )
                            HorizontalDivider(thickness = 1.dp, color = tokens.rule.copy(alpha = 0.5f))
                        }
                    }
                }
                VerticalScrollbar(
                    adapter = rememberScrollbarAdapter(listState),
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 6.dp, horizontal = 3.dp)
                )
            }
        }
    }

    Column(Modifier.fillMaxSize().background(tokens.canvas)) {
        AppToolbar(state, onEvent)
        Box(Modifier.fillMaxWidth().height(2.dp), contentAlignment = Alignment.BottomCenter) {
            if (state.isLoading || loadingNames) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().height(2.dp),
                    color = tokens.accent,
                    trackColor = tokens.rule
                )
            } else {
                HorizontalDivider(thickness = 1.dp, color = tokens.rule)
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (inlineDetails) {
                ResizableHorizontalSplitPane(
                    fraction = splitFraction,
                    defaultFraction = APP_DEFAULT_SPLIT_RATIO,
                    onFractionChange = { splitFraction = it },
                    onFractionChangeFinished = {
                        PreferencesUtil.set(PreferencesUtil.PREFERENCES_APP_SPLIT_RATIO, it)
                    },
                    minLeftWidth = 340.dp,
                    minRightWidth = 280.dp,
                    modifier = Modifier.fillMaxSize(),
                    leftContent = { listPane() },
                    rightContent = {
                        Surface(Modifier.fillMaxSize(), color = tokens.panel) {
                            Box(Modifier.fillMaxSize()) {
                                ThemeBackdropLayer(
                                    tokens = tokens,
                                    placement = ThemeBackdropPlacement.Right,
                                    modifier = Modifier.fillMaxSize(),
                                    alphaScale = APP_DETAIL_BACKDROP_ALPHA
                                )
                                if (app != null || process != null) details()
                                else WorkspaceEmpty(icon, uiString(if (processes) "app.selectProcess" else "app.selectPackage"))
                            }
                        }
                    }
                )
            } else {
                listPane()
            }
            if (!inlineDetails && !taskPaneOpen && (app != null || process != null)) {
                Dialog(onDismissRequest = { selectedKey = null }) {
                    Surface(
                        Modifier.widthIn(max = 480.dp).fillMaxWidth().heightIn(max = 580.dp),
                        shape = RoundedCornerShape(tokens.surfaceRadius + 4.dp),
                        color = tokens.panel,
                        border = BorderStroke(1.dp, tokens.rule)
                    ) { details() }
                }
            }
        }
    }

    confirmation?.let { (message, operation) ->
        AlertDialog(
            onDismissRequest = { confirmation = null },
            title = { Text(uiString(if (operation is AppUiEvent.AppOperation.Uninstall) "app.uninstall" else "settings.clearData")) },
            text = { Text(message) },
            dismissButton = { TextButton(onClick = { confirmation = null }) { Text(uiString("button.cancel")) } },
            confirmButton = {
                TextButton(onClick = { confirmation = null; operate(operation) }) {
                    Text(uiString("button.confirm"), color = tokens.statusDanger)
                }
            }
        )
    }
}

@Composable
private fun AppToolbar(state: AppUiState, onEvent: (AppUiEvent) -> Unit) {
    val tokens = LocalDesktopTokens.current
    val processes = state.mode == AppShowMode.ProcessMode
    val modes: @Composable () -> Unit = {
        Surface(
            shape = RoundedCornerShape(tokens.controlRadius),
            color = tokens.card,
            border = BorderStroke(1.dp, tokens.rule),
            modifier = Modifier.height(32.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ModeSegment(
                    label = uiString("app.appList"),
                    selected = !processes,
                    onClick = { onEvent(AppUiEvent.Settings.ChangeAppMode(AppShowMode.AppMode)) }
                )
                Box(Modifier.width(1.dp).fillMaxHeight().background(tokens.rule))
                ModeSegment(
                    label = uiString("app.processList"),
                    selected = processes,
                    onClick = { onEvent(AppUiEvent.Settings.ChangeAppMode(AppShowMode.ProcessMode)) }
                )
            }
        }
    }
    val search: @Composable (Modifier) -> Unit = { modifier ->
        WorkspaceSearch(
            state.filter, { onEvent(AppUiEvent.Settings.ChangeFilter(it)) },
            uiString(if (processes) "app.search" else "app.searchNameOrPackage"), modifier
        )
    }
    val filter: @Composable () -> Unit = {
        val selected = if (processes) state.auto else state.third
        Surface(
            onClick = { onEvent(if (processes) AppUiEvent.Settings.ChangeAuto else AppUiEvent.Settings.ChangeThird) },
            shape = RoundedCornerShape(tokens.controlRadius),
            color = if (selected) tokens.accentSoft else tokens.card,
            border = BorderStroke(1.dp, if (selected) tokens.accent.copy(alpha = 0.55f) else tokens.rule),
            modifier = Modifier.height(32.dp).pointerHoverIcon(PointerIcon.Hand)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (selected) {
                    Icon(Icons.Default.Check, null, tint = tokens.accent, modifier = Modifier.size(14.dp))
                }
                Text(
                    text = uiString(if (processes) "app.autoRefresh" else "app.thirdParty"),
                    fontSize = 12.sp,
                    color = if (selected) tokens.ink else tokens.muted,
                    maxLines = 1
                )
            }
        }
    }
    val refresh: @Composable () -> Unit = {
        DesktopTooltip(text = uiString("file.refresh")) {
            Surface(
                onClick = { onEvent(AppUiEvent.Settings.ChangeFilter(null)) },
                shape = RoundedCornerShape(tokens.controlRadius),
                color = tokens.card,
                border = BorderStroke(1.dp, tokens.rule),
                modifier = Modifier.size(32.dp).pointerHoverIcon(PointerIcon.Hand)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Refresh, uiString("file.refresh"), tint = tokens.muted, modifier = Modifier.size(16.dp))
                }
            }
        }
    }

    BoxWithConstraints(
        Modifier.fillMaxWidth().background(tokens.panel).padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        if (maxWidth >= 700.dp) {
            val searchWidth = (maxWidth - 440.dp).coerceIn(200.dp, 344.dp)
            Row(
                Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                modes()
                search(Modifier.width(searchWidth))
                filter()
                Spacer(Modifier.weight(1f))
                refresh()
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    modes()
                    Spacer(Modifier.weight(1f))
                    refresh()
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    search(Modifier.weight(1f))
                    filter()
                }
            }
        }
    }
}

@Composable
private fun ModeSegment(label: String, selected: Boolean, onClick: () -> Unit) {
    val tokens = LocalDesktopTokens.current
    Box(
        modifier = Modifier
            .fillMaxHeight()
            .background(if (selected) tokens.accentSoft else Color.Transparent)
            .clickable(onClick = onClick)
            .pointerHoverIcon(PointerIcon.Hand)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) tokens.ink else tokens.muted,
            maxLines = 1
        )
    }
}

@Composable
private fun AppRow(
    title: String, subtitle: String?, icon: ImageVector, selected: Boolean, onClick: () -> Unit,
    trailing: String? = null
) {
    val tokens = LocalDesktopTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .background(if (selected) tokens.accentSoft else Color.Transparent)
            .clickable(onClick = onClick)
            .pointerHoverIcon(PointerIcon.Hand)
            .padding(start = 16.dp, end = 22.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) tokens.accent else tokens.muted,
            modifier = Modifier.size(18.dp)
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                color = tokens.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = tokens.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            Text(
                text = trailing,
                fontSize = 11.sp,
                color = tokens.muted,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun AppDetails(
    app: AppInfo, archive: ApkMetadata?, device: IDevice, revision: Long,
    loadingManifest: Boolean, onOpenFileLocation: (FilePathRequest) -> Unit,
    onCopy: (String) -> Unit,
    onClose: () -> Unit, operate: (AppUiEvent.AppOperation) -> Unit,
    confirm: (String, AppUiEvent.AppOperation) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val detail = key(device, app.packageName) {
        val details by produceState<AppPackageDetails?>(null, app.path, revision) { value = app.loadInfo(device) }
        details
    }
    val clearMessage = uiString("app.clearData.confirm", app.packageName)
    val uninstallMessage = uiString("app.uninstall.confirm", app.packageName)
    val exportPaths = detail?.paths ?: listOf(app.path).filter(String::isNotBlank)
    val primaryPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)

    DetailsLayout(
        title = archive?.label ?: app.packageName,
        onClose = onClose,
        actions = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { operate(AppUiEvent.AppOperation.StartApp(app.packageName)) },
                        shape = RoundedCornerShape(tokens.controlRadius),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.accent,
                            contentColor = tokens.onAccent
                        ),
                        contentPadding = primaryPadding,
                        modifier = Modifier.weight(1f).height(32.dp).pointerHoverIcon(PointerIcon.Hand)
                    ) {
                        Icon(Icons.Outlined.PlayArrow, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(uiString("app.startApp"), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { operate(AppUiEvent.AppOperation.ForceStop(app.packageName)) },
                        shape = RoundedCornerShape(tokens.controlRadius),
                        border = BorderStroke(1.dp, tokens.statusDanger.copy(alpha = 0.45f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = tokens.statusDangerSoft,
                            contentColor = tokens.statusDanger
                        ),
                        contentPadding = primaryPadding,
                        modifier = Modifier.weight(1f).height(32.dp).pointerHoverIcon(PointerIcon.Hand)
                    ) {
                        Icon(Icons.Outlined.Stop, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(uiString("app.forceStop"), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                // 2x2 clean grid prevents squeezing 4 buttons onto a single narrow row
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompactOutlineAction(
                            label = uiString("app.extractApk"),
                            enabled = exportPaths.isNotEmpty(),
                            onClick = { operate(AppUiEvent.AppOperation.ExtractApk(app.packageName, exportPaths)) },
                            modifier = Modifier.weight(1f)
                        )
                        CompactOutlineAction(
                            label = uiString("app.copyPackage"),
                            onClick = { onCopy(app.packageName) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompactOutlineAction(
                            label = uiString("settings.clearData"),
                            onClick = { confirm(clearMessage, AppUiEvent.AppOperation.ClearData(app.packageName)) },
                            modifier = Modifier.weight(1f)
                        )
                        CompactOutlineAction(
                            label = uiString("app.uninstall"),
                            danger = true,
                            onClick = { confirm(uninstallMessage, AppUiEvent.AppOperation.Uninstall(app.packageName)) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    ) {
        if (detail == null) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = tokens.accent,
                trackColor = tokens.rule
            )
        }
        Text(uiString("file.apkMetadata"), style = MaterialTheme.typography.titleSmall, color = tokens.ink)
        archive?.label?.let { DetailField(uiString("file.apkLabel"), it) }
        DetailField(uiString("app.packageName"), app.packageName)
        val metadata = detail?.installed
        val versionName = archive?.versionName ?: metadata?.versionName.orEmpty()
        val versionCode = archive?.versionCode?.toString() ?: metadata?.versionCode.orEmpty()
        val minSdk = archive?.minSdk ?: metadata?.minSdk.orEmpty()
        val targetSdk = archive?.targetSdk ?: metadata?.targetSdk.orEmpty()
        if (archive != null || metadata != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                DetailField(uiString("file.apkVersion"), versionLabel(versionName, versionCode), Modifier.weight(1f))
                DetailField(uiString("app.sdkRange"), "${minSdk.ifBlank { "—" }} / ${targetSdk.ifBlank { "—" }}", Modifier.weight(1f))
            }
        }
        if (metadata != null) {
            detail.factory?.let { version ->
                DetailField(uiString("app.factoryVersion"), versionLabel(version.versionName, version.versionCode))
            }
            if (metadata.updatedAt.isNotBlank()) DetailField(uiString("app.updatedAt"), metadata.updatedAt)
        }
        val paths = detail?.paths ?: listOf(app.path).filter(String::isNotBlank)
        HorizontalDivider(thickness = 1.dp, color = tokens.rule)
        Text(uiString("app.apkPath"), style = MaterialTheme.typography.titleSmall, color = tokens.ink)
        paths.forEach { path ->
            PathDetailField(
                label = path.substringAfterLast('/'),
                path = path,
                openLabel = uiString("app.openApkLocation"),
                onOpen = { onOpenFileLocation(FilePathRequest(device, path)) },
                onCopy = onCopy
            )
        }
        if (detail != null && metadata != null) {
            if (metadata.installedAt.isNotBlank()) DetailField(uiString("app.installedAt"), metadata.installedAt)
            DetailField(uiString("file.column.size"), detail.size)
            val dataDir = metadata.dataDir
            if (dataDir.isNotBlank()) {
                PathDetailField(
                    label = uiString("app.dataDir"),
                    path = dataDir,
                    openLabel = uiString("app.openDataDir"),
                    onOpen = { onOpenFileLocation(FilePathRequest(device, dataDir, isDirectory = true)) },
                    onCopy = onCopy
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = tokens.rule)
        AppManifestMetaData(archive?.manifestMetaData, loadingManifest, onCopy)
        HorizontalDivider(thickness = 1.dp, color = tokens.rule)
        AppPermissionsSection(
            permissions = detail?.permissions.orEmpty(),
            loading = detail == null,
            packageName = app.packageName,
            operate = operate
        )
        if (metadata != null && metadata.installer.isNotBlank()) {
            HorizontalDivider(thickness = 1.dp, color = tokens.rule)
            DetailField(uiString("app.installer"), metadata.installer)
        }
    }
}

@Composable
private fun PathDetailField(
    label: String,
    path: String,
    openLabel: String,
    onOpen: () -> Unit,
    onCopy: (String) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val copyLabel = uiString("file.copyPath")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        DetailField(label, path, Modifier.weight(1f))
        TooltipIconButton(tooltip = openLabel, onClick = onOpen) {
            Icon(Icons.Outlined.FolderOpen, openLabel, modifier = Modifier.size(18.dp), tint = tokens.muted)
        }
        TooltipIconButton(tooltip = copyLabel, onClick = { onCopy(path) }) {
            Icon(Icons.Outlined.ContentCopy, copyLabel, modifier = Modifier.size(16.dp), tint = tokens.muted)
        }
    }
}

@Composable
private fun CompactOutlineAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false
) {
    val tokens = LocalDesktopTokens.current
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(tokens.controlRadius),
        border = BorderStroke(
            1.dp,
            when {
                !enabled -> tokens.rule.copy(alpha = 0.5f)
                danger -> tokens.statusDanger.copy(alpha = 0.45f)
                else -> tokens.rule
            }
        ),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = tokens.card,
            contentColor = if (danger) tokens.statusDanger else tokens.ink,
            disabledContentColor = tokens.muted.copy(alpha = 0.5f)
        ),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        modifier = modifier.height(32.dp).then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
    ) {
        Text(label, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AppManifestMetaData(
    entries: List<ManifestMetaData>?,
    loading: Boolean,
    onCopy: (String) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val visibleEntries = remember(entries) { entries?.let(::formatDeveloperMetaData) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(uiString("app.manifestMetaData"), style = MaterialTheme.typography.titleSmall, color = tokens.ink)
        if (!visibleEntries.isNullOrEmpty()) {
            Text(
                visibleEntries.size.toString(),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = tokens.muted
            )
        }
    }
    if (visibleEntries.isNullOrEmpty()) {
        val status = when {
            visibleEntries != null -> "app.manifestMetaData.empty"
            loading -> "app.manifestMetaData.loading"
            else -> "app.manifestMetaData.unavailable"
        }
        Text(
            uiString(status), style = MaterialTheme.typography.bodySmall,
            color = tokens.muted
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        visibleEntries.forEach { item ->
            Surface(
                shape = RoundedCornerShape(tokens.controlRadius),
                color = tokens.card,
                border = BorderStroke(1.dp, tokens.rule),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            itemVerticalAlignment = Alignment.CenterVertically
                        ) {
                            SelectionContainer {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = tokens.ink
                                )
                            }
                            if (item.isResource) {
                                MetaDataBadge(uiString("app.manifestMetaData.resource"))
                            }
                            item.scopeLabel?.let { scope ->
                                MetaDataBadge(scope)
                            }
                        }
                        SelectionContainer {
                            Text(
                                text = item.content.ifBlank { "—" },
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = tokens.muted
                            )
                        }
                    }
                    if (item.content.isNotBlank()) {
                        TooltipIconButton(
                            tooltip = uiString("app.manifestMetaData.copy"),
                            onClick = { onCopy(item.content) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                Icons.Outlined.ContentCopy,
                                uiString("app.manifestMetaData.copy"),
                                modifier = Modifier.size(15.dp),
                                tint = tokens.muted
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetaDataBadge(text: String) {
    val tokens = LocalDesktopTokens.current
    Surface(
        shape = RoundedCornerShape(tokens.controlRadius),
        color = tokens.controlFill,
        border = BorderStroke(1.dp, tokens.rule)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
            fontSize = 10.sp,
            color = tokens.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private enum class PermissionFilter(val labelKey: String) {
    All("app.permissions.filter.all"),
    Runtime("app.permissions.filter.runtime"),
    Granted("app.permissions.filter.granted")
}

@Composable
private fun AppPermissionsSection(
    permissions: List<AppPermissionInfo>,
    loading: Boolean,
    packageName: String,
    operate: (AppUiEvent.AppOperation) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    var filter by remember(packageName) { mutableStateOf(PermissionFilter.All) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(uiString("app.permissions"), style = MaterialTheme.typography.titleSmall, color = tokens.ink)
        TooltipIconButton(
            tooltip = uiString("app.permissions.refresh"),
            onClick = { operate(AppUiEvent.AppOperation.RefreshDetails) },
            modifier = Modifier.size(28.dp)
        ) {
            Icon(Icons.Outlined.Refresh, uiString("app.permissions.refresh"), modifier = Modifier.size(16.dp), tint = tokens.muted)
        }
    }
    if (loading && permissions.isEmpty()) {
        Text(
            uiString("app.manifestMetaData.loading"),
            style = MaterialTheme.typography.bodySmall,
            color = tokens.muted
        )
        return
    }
    val relevantPermissions = remember(permissions) { filterDeveloperPermissions(permissions) }
    if (permissions.isEmpty()) {
        Text(
            uiString("app.permissions.empty"),
            style = MaterialTheme.typography.bodySmall,
            color = tokens.muted
        )
        return
    }
    if (relevantPermissions.isEmpty()) {
        Text(
            uiString("app.permissions.noneRelevant"),
            style = MaterialTheme.typography.bodySmall,
            color = tokens.muted
        )
        return
    }

    val runtimePerms = remember(relevantPermissions) { relevantPermissions.filter { it.runtime } }
    val grantedCount = remember(relevantPermissions) { relevantPermissions.count { it.granted } }
    Text(
        uiString("app.permissions.summary", relevantPermissions.size, grantedCount, runtimePerms.size),
        style = MaterialTheme.typography.bodySmall,
        color = tokens.muted
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PermissionFilter.entries.forEach { option ->
            val selected = filter == option
            Surface(
                onClick = { filter = option },
                shape = RoundedCornerShape(tokens.controlRadius),
                color = if (selected) tokens.accentSoft else tokens.card,
                border = BorderStroke(1.dp, if (selected) tokens.accent.copy(alpha = 0.55f) else tokens.rule),
                modifier = Modifier.height(26.dp).pointerHoverIcon(PointerIcon.Hand)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (selected) {
                        Icon(Icons.Default.Check, null, tint = tokens.accent, modifier = Modifier.size(12.dp))
                    }
                    Text(
                        text = uiString(option.labelKey),
                        fontSize = 11.sp,
                        color = if (selected) tokens.ink else tokens.muted,
                        maxLines = 1
                    )
                }
            }
        }
    }
    if (runtimePerms.isNotEmpty()) {
        val ungrantedRuntime = runtimePerms.filterNot { it.granted }.map { it.name }
        val grantedRuntime = runtimePerms.filter { it.granted }.map { it.name }
        if (ungrantedRuntime.isNotEmpty() || grantedRuntime.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (ungrantedRuntime.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { operate(AppUiEvent.AppOperation.GrantPermissions(packageName, ungrantedRuntime)) },
                        shape = RoundedCornerShape(tokens.controlRadius),
                        border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.5f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = tokens.accentSoft,
                            contentColor = tokens.ink
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(28.dp).pointerHoverIcon(PointerIcon.Hand)
                    ) { Text(uiString("app.permissions.grantAll"), fontSize = 11.sp) }
                }
                if (grantedRuntime.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { operate(AppUiEvent.AppOperation.RevokePermissions(packageName, grantedRuntime)) },
                        shape = RoundedCornerShape(tokens.controlRadius),
                        border = BorderStroke(1.dp, tokens.statusDanger.copy(alpha = 0.45f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = tokens.card,
                            contentColor = tokens.statusDanger
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(28.dp).pointerHoverIcon(PointerIcon.Hand)
                    ) {
                        Text(uiString("app.permissions.revokeAll"), fontSize = 11.sp)
                    }
                }
            }
        }
    }

    val visible = remember(relevantPermissions, filter) {
        when (filter) {
            PermissionFilter.All -> relevantPermissions
            PermissionFilter.Runtime -> relevantPermissions.filter { it.runtime }
            PermissionFilter.Granted -> relevantPermissions.filter { it.granted }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        visible.forEach { perm ->
            val shortName = perm.name.substringAfterLast('.')
            Surface(
                shape = RoundedCornerShape(tokens.controlRadius),
                color = tokens.card,
                border = BorderStroke(1.dp, tokens.rule),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            shortName,
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            perm.name,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val statusText = when {
                        (perm.runtime || perm.appOp != null) && perm.granted -> uiString("app.permissions.granted")
                        perm.runtime || perm.appOp != null -> uiString("app.permissions.denied")
                        perm.granted -> uiString("app.permissions.installTime")
                        else -> uiString("app.permissions.denied")
                    }
                    Text(
                        statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (perm.granted) tokens.statusOnline else tokens.muted
                    )
                    if (perm.runtime || perm.appOp != null) {
                        Switch(
                            checked = perm.granted,
                            onCheckedChange = { checked ->
                                val op = if (checked) {
                                    AppUiEvent.AppOperation.GrantPermission(packageName, perm.name)
                                } else {
                                    AppUiEvent.AppOperation.RevokePermission(packageName, perm.name)
                                }
                                operate(op)
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun versionLabel(name: String, code: String): String =
    if (name.isNotBlank() && code.isNotBlank()) "$name ($code)" else name.ifBlank { code }

@Composable
private fun ProcessDetails(
    process: ProcessInfo, root: Boolean, onClose: () -> Unit, operate: (AppUiEvent.AppOperation) -> Unit
) {
    DetailsLayout(process.name, onClose, actions = {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val packageName = process.name.substringBefore(':')
            if (packageName.matches(Regex("[a-zA-Z_][a-zA-Z0-9_]*(\\.[a-zA-Z_][a-zA-Z0-9_]*)+"))) {
                CompactOutlineAction(
                    label = uiString("app.forceStop"),
                    danger = true,
                    onClick = { operate(AppUiEvent.AppOperation.ForceStop(packageName)) }
                )
            }
            if (root) {
                CompactOutlineAction(
                    label = uiString("app.kill"),
                    danger = true,
                    onClick = { operate(AppUiEvent.AppOperation.Kill(listOf(process.pid))) }
                )
            }
        }
    }) {
        DetailField(uiString("app.processPid"), process.pid)
        DetailField(uiString("app.processUser"), process.user)
        DetailField(uiString("app.processCpu"), process.cpu)
        DetailField(uiString("app.processMemory"), process.mem)
        DetailField(uiString("app.processCpuTime"), process.time)
        DetailField(uiString("app.processMemoryBreakdown"), "${process.virt} / ${process.res} / ${process.shr}")
        DetailField(uiString("app.processArgs"), process.args)
    }
}

@Composable
private fun DetailsLayout(
    title: String,
    onClose: () -> Unit,
    actions: @Composable () -> Unit,
    details: @Composable ColumnScope.() -> Unit
) {
    val tokens = LocalDesktopTokens.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp)) {
        PaneHeader(title, onClose)
        actions()
        HorizontalDivider(Modifier.padding(top = 10.dp, bottom = 4.dp), thickness = 1.dp, color = tokens.rule)
        val scrollState = rememberScrollState()
        Box(Modifier.weight(1f, fill = false).fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(scrollState).padding(top = 8.dp, bottom = 8.dp, end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                content = details
            )
            VerticalScrollbar(
                adapter = rememberScrollbarAdapter(scrollState),
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 8.dp)
            )
        }
    }
}
