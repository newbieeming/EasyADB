package me.newbieeming.screen.app

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.viewmodel.compose.viewModel
import com.android.ddmlib.IDevice
import me.newbieeming.LocalSnackbarHostState
import me.newbieeming.component.DetailField
import me.newbieeming.component.DesktopFilterChip
import me.newbieeming.component.PaneHeader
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
import me.newbieeming.ddmlib.loadInfo
import me.newbieeming.ddmlib.loadApkMetadata
import me.newbieeming.screen.empty.EmptyScreen

@Composable
fun AppScreen(onOpenFileLocation: (IDevice, String) -> Unit, viewModel: AppViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsState()
    val activeDevice by DeviceManager.device.collectAsState()
    val snackbar = LocalSnackbarHostState.current
    DisposableEffect(viewModel) {
        viewModel.onEvent(AppUiEvent.Lifecycle.Show)
        onDispose { viewModel.onEvent(AppUiEvent.Lifecycle.Dispose) }
    }
    LaunchedEffect(state.message) {
        if (state.message.isNotBlank()) {
            snackbar.showSnackbar(state.message)
            viewModel.clearMessage(state.message)
        }
    }

    val device = activeDevice
    if (device == null || state.device !== device) EmptyScreen()
    else BoxWithConstraints(Modifier.fillMaxSize()) {
        AppWorkspace(
            device, state, viewModel::onEvent, inlineDetails = maxWidth >= 800.dp,
            onOpenFileLocation = { path -> onOpenFileLocation(device, path) }
        )
    }
}

@Composable
private fun AppWorkspace(
    device: IDevice, state: AppUiState, onEvent: (AppUiEvent) -> Unit, inlineDetails: Boolean,
    onOpenFileLocation: (String) -> Unit
) {
    val processes = state.mode == AppShowMode.ProcessMode
    val icon = if (processes) Icons.Outlined.Memory else Icons.Outlined.Android
    var selectedKey by remember(device, state.mode) { mutableStateOf<String?>(null) }
    var detailsDismissed by remember(device, state.mode, state.filter) { mutableStateOf(false) }
    var confirmation by remember(device) { mutableStateOf<Pair<String, AppUiEvent.AppOperation>?>(null) }
    val filter = remember(state.filter) {
        val query = state.filter.trim()
        val regex = runCatching { Regex(query, RegexOption.IGNORE_CASE) }.getOrNull()
        val matches: (String) -> Boolean = { regex?.containsMatchIn(it) ?: it.contains(query, ignoreCase = true) }
        matches
    }
    val inspectedArchives = remember(device) { mutableStateMapOf<AppInfo, ApkMetadata>() }
    val archives = state.appMetadata + inspectedArchives.toMap()
    val apps = remember(state.appList, filter, archives) {
        state.appList.filter { entry -> filter(entry.packageName) || archives[entry]?.label?.let(filter) == true }
    }
    val running = remember(state.processList, filter) {
        state.processList.filter { filter(it.name) || state.filter.isNotBlank() && it.pid == state.filter.trim() }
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

    val operate: (AppUiEvent.AppOperation) -> Unit = { operation ->
        if (DeviceManager.device.value === device) onEvent(operation)
    }
    val details: @Composable () -> Unit = {
        if (app != null) AppDetails(
            app, archive, device, state.appRevision, loadingManifest, onOpenFileLocation,
            onClose = { selectedKey = null; detailsDismissed = true }, operate = operate,
            confirm = { message, event -> confirmation = message to event }
        )
        if (process != null) ProcessDetails(process, state.isRoot, { selectedKey = null }, operate)
    }

    Column(Modifier.fillMaxSize()) {
        AppToolbar(state, onEvent)
        val loadingNames = !processes && state.isLoadingLabels
        Box(Modifier.fillMaxWidth().height(4.dp), contentAlignment = Alignment.BottomCenter) {
            if (state.isLoading || loadingNames) LinearProgressIndicator(Modifier.fillMaxWidth()) else HorizontalDivider()
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            Row(Modifier.fillMaxSize()) {
                val listModifier = Modifier.weight(1f).fillMaxHeight()
                val noResults = if (processes) running.isEmpty() else apps.isEmpty()
                if (noResults) {
                    if (!state.isLoading) WorkspaceEmpty(
                        icon, uiString(if (loadingNames) "app.loadingNames" else "app.noResults"), modifier = listModifier
                    )
                    else Spacer(listModifier)
                } else {
                    val listState = rememberLazyListState()
                    Box(listModifier) {
                        LazyColumn(Modifier.fillMaxSize().padding(end = 10.dp), listState, contentPadding = PaddingValues(vertical = 8.dp)) {
                            if (processes) {
                                items(running, key = { it.pid }) { entry ->
                                    AppRow(
                                        entry.name, uiString("app.processSummary", entry.pid, entry.user), icon,
                                        selected = entry.pid == selectedKey, onClick = { selectedKey = entry.pid },
                                        trailing = uiString("app.processUsage", entry.cpu, entry.mem)
                                    )
                                }
                            } else {
                                items(apps, key = { it.packageName }) { entry ->
                                    val label = archives[entry]?.label
                                    AppRow(
                                        label ?: entry.packageName,
                                        if (label == null) entry.path.takeIf { it.isNotBlank() } else entry.packageName,
                                        icon,
                                        selected = entry.packageName == app?.packageName,
                                        onClick = { selectedKey = entry.packageName; detailsDismissed = false }
                                    )
                                }
                            }
                        }
                        VerticalScrollbar(
                            adapter = rememberScrollbarAdapter(listState),
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 6.dp, horizontal = 3.dp)
                        )
                    }
                }
                if (inlineDetails) {
                    VerticalDivider()
                    Surface(Modifier.width(328.dp).fillMaxHeight(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        if (app != null || process != null) details()
                        else WorkspaceEmpty(icon, uiString(if (processes) "app.selectProcess" else "app.selectPackage"))
                    }
                }
            }
            if (!inlineDetails && (app != null || process != null)) {
                Dialog(onDismissRequest = { selectedKey = null }) {
                    Surface(
                        Modifier.widthIn(max = 480.dp).fillMaxWidth().heightIn(max = 580.dp),
                        shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh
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
                    Text(uiString("button.confirm"), color = MaterialTheme.colorScheme.error)
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppToolbar(state: AppUiState, onEvent: (AppUiEvent) -> Unit) {
    val processes = state.mode == AppShowMode.ProcessMode
    val modes: @Composable () -> Unit = {
        SingleChoiceSegmentedButtonRow {
            SegmentedButton(
                selected = !processes, onClick = { onEvent(AppUiEvent.Settings.ChangeAppMode(AppShowMode.AppMode)) },
                shape = SegmentedButtonDefaults.itemShape(0, 2)
            ) { Text(uiString("app.appList"), maxLines = 1) }
            SegmentedButton(
                selected = processes, onClick = { onEvent(AppUiEvent.Settings.ChangeAppMode(AppShowMode.ProcessMode)) },
                shape = SegmentedButtonDefaults.itemShape(1, 2)
            ) { Text(uiString("app.processList"), maxLines = 1) }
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
        DesktopFilterChip(
            selected = selected,
            onClick = { onEvent(if (processes) AppUiEvent.Settings.ChangeAuto else AppUiEvent.Settings.ChangeThird) },
            label = { Text(uiString(if (processes) "app.autoRefresh" else "app.thirdParty"), maxLines = 1) },
            leadingIcon = if (selected) ({ Icon(Icons.Default.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }) else null
        )
    }
    val refresh: @Composable () -> Unit = {
        TooltipIconButton(
            tooltip = uiString("file.refresh"),
            onClick = { onEvent(AppUiEvent.Settings.ChangeFilter(null)) }
        ) {
            Icon(Icons.Outlined.Refresh, uiString("file.refresh"))
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        if (maxWidth >= 700.dp) {
            val searchWidth = (maxWidth - 460.dp).coerceIn(216.dp, 344.dp)
            Row(
                Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                modes()
                search(Modifier.width(searchWidth))
                filter()
                Spacer(Modifier.weight(1f))
                refresh()
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun AppRow(
    title: String, subtitle: String?, icon: ImageVector, selected: Boolean, onClick: () -> Unit,
    trailing: String? = null
) {
    val colors = MaterialTheme.colorScheme
    ListItem(
        onClick = onClick, modifier = Modifier.heightIn(min = 60.dp),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
        colors = ListItemDefaults.colors(containerColor = if (selected) colors.secondaryContainer else colors.surface),
        leadingContent = { Icon(icon, null, tint = colors.onSurfaceVariant) },
        supportingContent = subtitle?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        trailingContent = trailing?.let { { Text(it, style = MaterialTheme.typography.labelMedium) } }
    ) {
        Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AppDetails(
    app: AppInfo, archive: ApkMetadata?, device: IDevice, revision: Long,
    loadingManifest: Boolean, onOpenFileLocation: (String) -> Unit,
    onClose: () -> Unit, operate: (AppUiEvent.AppOperation) -> Unit,
    confirm: (String, AppUiEvent.AppOperation) -> Unit
) {
    val detail = key(device, app.packageName) {
        val details by produceState<AppPackageDetails?>(null, app.path, revision) { value = app.loadInfo(device) }
        details
    }
    val clearMessage = uiString("app.clearData.confirm", app.packageName)
    val uninstallMessage = uiString("app.uninstall.confirm", app.packageName)
    val colors = MaterialTheme.colorScheme
    val actionPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
    DetailsLayout(
        title = archive?.label ?: app.packageName,
        onClose = onClose,
        actions = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = { operate(AppUiEvent.AppOperation.StartApp(app.packageName)) },
                    modifier = Modifier.weight(1f), contentPadding = actionPadding
                ) {
                    Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(uiString("app.startApp"))
                }
                Button(
                    onClick = { operate(AppUiEvent.AppOperation.ForceStop(app.packageName)) },
                    modifier = Modifier.weight(1f), contentPadding = actionPadding,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.errorContainer, contentColor = colors.onErrorContainer
                    )
                ) {
                    Icon(Icons.Outlined.Stop, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(uiString("app.forceStop"))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                TextButton(
                    onClick = {
                        val exportPaths = detail?.paths ?: listOf(app.path).filter(String::isNotBlank)
                        operate(AppUiEvent.AppOperation.ExtractApk(app.packageName, exportPaths))
                    },
                    enabled = (detail?.paths ?: listOf(app.path).filter(String::isNotBlank)).isNotEmpty(),
                    modifier = Modifier.weight(1f), contentPadding = actionPadding
                ) { Text(uiString("app.extractApk"), textAlign = TextAlign.Center, maxLines = 1) }
                TextButton(
                    onClick = { ClipboardUtil.setSysClipboardText(app.packageName) },
                    modifier = Modifier.weight(1f), contentPadding = actionPadding
                ) { Text(uiString("app.copyPackage"), textAlign = TextAlign.Center, maxLines = 1) }
                TextButton(
                    onClick = { confirm(clearMessage, AppUiEvent.AppOperation.ClearData(app.packageName)) },
                    modifier = Modifier.weight(1f), contentPadding = actionPadding
                ) { Text(uiString("settings.clearData"), textAlign = TextAlign.Center, maxLines = 1) }
                TextButton(
                    onClick = { confirm(uninstallMessage, AppUiEvent.AppOperation.Uninstall(app.packageName)) },
                    modifier = Modifier.weight(1f), contentPadding = actionPadding
                ) { Text(uiString("app.uninstall"), color = colors.error, textAlign = TextAlign.Center, maxLines = 1) }
            }
        }
    ) {
        if (detail == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(uiString("file.apkMetadata"), style = MaterialTheme.typography.titleSmall)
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
        HorizontalDivider()
        Text(uiString("app.apkPath"), style = MaterialTheme.typography.titleSmall)
        paths.forEach { path ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                DetailField(path.substringAfterLast('/'), path, Modifier.weight(1f))
                IconButton(onClick = { onOpenFileLocation(path) }) {
                    Icon(Icons.Outlined.FolderOpen, uiString("app.openApkLocation"), modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = { ClipboardUtil.setSysClipboardText(path) }) {
                    Icon(Icons.Outlined.ContentCopy, uiString("file.copyPath"), modifier = Modifier.size(18.dp))
                }
            }
        }
        HorizontalDivider()
        AppManifestMetaData(archive?.manifestMetaData, loadingManifest)
        HorizontalDivider()
        AppPermissionsSection(
            permissions = detail?.permissions.orEmpty(),
            loading = detail == null,
            packageName = app.packageName,
            operate = operate
        )
        if (detail != null && metadata != null) {
            HorizontalDivider()
            if (metadata.installedAt.isNotBlank()) DetailField(uiString("app.installedAt"), metadata.installedAt)
            DetailField(uiString("file.column.size"), detail.size)
            if (metadata.installer.isNotBlank()) DetailField(uiString("app.installer"), metadata.installer)
            if (metadata.dataDir.isNotBlank()) DetailField(uiString("app.dataDir"), metadata.dataDir)
        }
    }
}

@Composable
private fun AppManifestMetaData(entries: List<ManifestMetaData>?, loading: Boolean) {
    Text(uiString("app.manifestMetaData"), style = MaterialTheme.typography.titleSmall)
    val visibleEntries = remember(entries) {
        entries?.mapNotNull { entry ->
            val isStartupInitializer = entry.element == "provider" &&
                entry.componentName == "androidx.startup.InitializationProvider" &&
                entry.value == "androidx.startup"
            val value = entry.value ?: entry.resource
            if (isStartupInitializer || value == null) null else entry.name to value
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
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            visibleEntries.forEach { (name, value) ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(uiString("app.manifestMetaData.key", name), style = MaterialTheme.typography.labelLarge)
                    Text(uiString("app.manifestMetaData.value", value), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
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
    val colors = MaterialTheme.colorScheme
    var filter by remember(packageName) { mutableStateOf(PermissionFilter.All) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(uiString("app.permissions"), style = MaterialTheme.typography.titleSmall)
        TooltipIconButton(
            tooltip = uiString("app.permissions.refresh"),
            onClick = { operate(AppUiEvent.AppOperation.RefreshDetails) },
            modifier = Modifier.size(28.dp)
        ) {
            Icon(Icons.Outlined.Refresh, uiString("app.permissions.refresh"), modifier = Modifier.size(16.dp))
        }
    }
    if (loading && permissions.isEmpty()) {
        Text(
            uiString("app.manifestMetaData.loading"),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
        )
        return
    }
    if (permissions.isEmpty()) {
        Text(
            uiString("app.permissions.empty"),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
        )
        return
    }

    val runtimePerms = remember(permissions) { permissions.filter { it.runtime } }
    val grantedCount = remember(permissions) { permissions.count { it.granted } }
    Text(
        uiString("app.permissions.summary", permissions.size, grantedCount, runtimePerms.size),
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PermissionFilter.entries.forEach { option ->
            DesktopFilterChip(
                selected = filter == option,
                onClick = { filter = option },
                label = { Text(uiString(option.labelKey), style = MaterialTheme.typography.labelSmall) },
                leadingIcon = if (filter == option) {
                    { Icon(Icons.Default.Check, null, Modifier.size(14.dp)) }
                } else null
            )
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
                    FilledTonalButton(
                        onClick = { operate(AppUiEvent.AppOperation.GrantPermissions(packageName, ungrantedRuntime)) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(30.dp)
                    ) { Text(uiString("app.permissions.grantAll"), style = MaterialTheme.typography.labelSmall) }
                }
                if (grantedRuntime.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { operate(AppUiEvent.AppOperation.RevokePermissions(packageName, grantedRuntime)) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Text(
                            uiString("app.permissions.revokeAll"),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.error
                        )
                    }
                }
            }
        }
    }

    val visible = remember(permissions, filter) {
        when (filter) {
            PermissionFilter.All -> permissions
            PermissionFilter.Runtime -> permissions.filter { it.runtime }
            PermissionFilter.Granted -> permissions.filter { it.granted }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        visible.forEach { perm ->
            val shortName = perm.name.substringAfterLast('.')
            Surface(
                shape = MaterialTheme.shapes.small,
                color = colors.surfaceContainerLow,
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
                            color = colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            perm.name,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val statusText = when {
                        perm.runtime && perm.granted -> uiString("app.permissions.granted")
                        perm.runtime -> uiString("app.permissions.denied")
                        perm.granted -> uiString("app.permissions.installTime")
                        else -> uiString("app.permissions.denied")
                    }
                    Text(
                        statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (perm.granted) colors.primary else colors.onSurfaceVariant
                    )
                    if (perm.runtime) {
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
                OutlinedButton(onClick = { operate(AppUiEvent.AppOperation.ForceStop(packageName)) }) {
                    Text(uiString("app.forceStop"))
                }
            }
            if (root) OutlinedButton(onClick = { operate(AppUiEvent.AppOperation.Kill(listOf(process.pid))) }) {
                Text(uiString("app.kill"))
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
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        PaneHeader(title, onClose)
        actions()
        HorizontalDivider(Modifier.padding(vertical = 4.dp))
        val scrollState = rememberScrollState()
        Box(Modifier.weight(1f, fill = false).fillMaxWidth()) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(scrollState).padding(top = 8.dp, bottom = 8.dp, end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                content = details
            )
            VerticalScrollbar(
                adapter = rememberScrollbarAdapter(scrollState),
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 8.dp)
            )
        }
    }
}
