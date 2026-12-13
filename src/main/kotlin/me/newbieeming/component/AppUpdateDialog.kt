package me.newbieeming.component

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import me.newbieeming.Config
import me.newbieeming.module.AppUpdater
import me.newbieeming.module.InstallKind
import me.newbieeming.module.InstallOutcome
import me.newbieeming.module.UpdateDownloadProgress
import me.newbieeming.module.UpdateInfo
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SKIPPED_UPDATE_VERSION
import java.nio.file.Path
import kotlin.math.roundToInt
import kotlin.system.exitProcess

@Composable
internal fun AppUpdateDialog(
    info: UpdateInfo,
    showSkipButton: Boolean = true,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    var downloadJob by remember(info.tagName) { mutableStateOf<Job?>(null) }
    var progress by remember(info.tagName) { mutableStateOf<UpdateDownloadProgress?>(null) }
    var downloadedFile by remember(info.tagName) { mutableStateOf<Path?>(null) }
    var errorMessage by remember(info.tagName) { mutableStateOf<String?>(null) }
    var openedExternal by remember(info.tagName) { mutableStateOf(false) }

    val isDownloading = downloadJob?.isActive == true

    fun cancelAndDismiss() {
        downloadJob?.cancel()
        onDismiss()
    }

    fun startDownload() {
        if (isDownloading) return
        errorMessage = null
        downloadedFile = null
        openedExternal = false
        downloadJob = scope.launch {
            try {
                val file = AppUpdater.downloadUpdate(info, Config.buildVersion) { p ->
                    progress = p
                }
                downloadedFile = file
                progress = null
            } catch (e: CancellationException) {
                progress = null
                throw e
            } catch (e: Exception) {
                progress = null
                errorMessage = uiString("settings.update.dialog.downloadFailed", e.message.orEmpty())
            } finally {
                downloadJob = null
            }
        }
    }

    fun triggerInstall() {
        val file = downloadedFile ?: return
        errorMessage = null
        try {
            when (AppUpdater.installUpdate(file, info.installKind)) {
                InstallOutcome.Restarting -> exitProcess(0)
                is InstallOutcome.OpenedExternal -> openedExternal = true
            }
        } catch (e: Exception) {
            errorMessage = uiString("settings.update.dialog.installFailed", e.message.orEmpty())
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isDownloading) cancelAndDismiss() },
        icon = { Icon(Icons.Outlined.SystemUpdate, contentDescription = null) },
        title = { Text(uiString("settings.update.dialog.title", info.version)) },
        text = {
            Column(
                modifier = Modifier.widthIn(min = 420.dp, max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        uiString("settings.update.dialog.current", Config.buildVersion),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (info.publishedAt.isNotBlank()) {
                        Text(
                            uiString("settings.update.dialog.published", info.publishedAt),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    uiString("settings.update.dialog.notes"),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium
                )
                val notesScroll = rememberScrollState()
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp, max = 220.dp)
                ) {
                    Box(Modifier.fillMaxSize()) {
                        Text(
                            text = info.releaseNotes.ifBlank { uiString("settings.update.dialog.noNotes") },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(notesScroll)
                                .padding(12.dp)
                        )
                        VerticalScrollbar(
                            adapter = rememberScrollbarAdapter(notesScroll),
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(4.dp)
                        )
                    }
                }

                val asset = info.asset
                if (asset != null) {
                    val sizeText = if (asset.size > 0L) formatBytes(asset.size) else "GitHub Release"
                    Text(
                        uiString("settings.update.dialog.asset", asset.name, sizeText),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        uiString("settings.update.dialog.noAsset"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                progress?.let { p ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val fraction = p.fraction
                        val pct = ((fraction ?: 0f) * 100f).roundToInt()
                        Text(
                            uiString(
                                "settings.update.dialog.downloading",
                                formatBytes(p.downloadedBytes),
                                if (p.totalBytes > 0L) formatBytes(p.totalBytes) else "?",
                                pct
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (fraction == null) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        } else {
                            LinearProgressIndicator({ fraction }, Modifier.fillMaxWidth())
                        }
                    }
                }

                downloadedFile?.let { file ->
                    Text(
                        uiString("settings.update.dialog.downloaded", file.fileName.toString()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                errorMessage?.let { err ->
                    Text(
                        err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    isDownloading -> {
                        TextButton(onClick = { downloadJob?.cancel() }) {
                            Text(uiString("button.cancel"))
                        }
                    }
                    downloadedFile != null -> {
                        val isDirectInstall = info.installKind != InstallKind.DevOrUnknown && !openedExternal
                        Button(onClick = { triggerInstall() }) {
                            Icon(
                                if (isDirectInstall) Icons.Outlined.SystemUpdate else Icons.Outlined.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                uiString(
                                    if (isDirectInstall) "settings.update.dialog.installNow"
                                    else "settings.update.dialog.openFolder"
                                )
                            )
                        }
                    }
                    info.asset != null -> {
                        Button(onClick = { startDownload() }) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(uiString("settings.update.dialog.downloadNow"))
                        }
                    }
                    else -> {
                        Button(onClick = { runCatching { uriHandler.openUri(info.htmlUrl) } }) {
                            Icon(Icons.Outlined.OpenInBrowser, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(uiString("settings.update.dialog.openRelease"))
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (!isDownloading) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (showSkipButton) {
                        TextButton(onClick = {
                            PreferencesUtil.set(PREFERENCES_SKIPPED_UPDATE_VERSION, info.version)
                            onDismiss()
                        }) {
                            Text(uiString("settings.update.dialog.skip"))
                        }
                    }
                    TextButton(onClick = { runCatching { uriHandler.openUri(info.htmlUrl) } }) {
                        Text(uiString("settings.update.dialog.openRelease"))
                    }
                    TextButton(onClick = { cancelAndDismiss() }) {
                        Text(uiString("settings.update.dialog.later"))
                    }
                }
            }
        }
    )
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> String.format("%.1f MB", mb)
        kb >= 1.0 -> String.format("%.0f KB", kb)
        else -> "$bytes B"
    }
}
