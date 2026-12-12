package me.newbieeming.screen.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.InstallDesktop
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import me.newbieeming.component.uiString

@Composable
internal fun TaskDialog(
    tasks: List<AdbTask>,
    canInstall: Boolean,
    onInstall: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(0.9f).heightIn(max = 620.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            TaskPanel(tasks, canInstall, onInstall, onDismiss, pane = false)
        }
    }
}

@Composable
internal fun TaskPanel(
    tasks: List<AdbTask>,
    canInstall: Boolean,
    onInstall: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    pane: Boolean = true
) {
    val running = tasks.filter { it.status.active }
    val finished = tasks.filterNot { it.status.active }
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        color = if (pane) colors.surfaceContainerLow else colors.surfaceContainerHigh
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(uiString("tasks.title"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, uiString("action.close")) }
            }
            HorizontalDivider(color = colors.outlineVariant)
            if (tasks.isEmpty()) {
                Box(
                    Modifier.fillMaxWidth().then(if (pane) Modifier.weight(1f) else Modifier.heightIn(min = 112.dp)),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(uiString("tasks.empty"), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            } else {
                LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = pane)) {
                    if (running.isNotEmpty()) {
                        item { TaskSection(uiString("task.running"), running.size) }
                        items(running, key = { it.id }) { TaskEntry(it) }
                    }
                    if (finished.isNotEmpty()) {
                        item { TaskSection(uiString("tasks.finished"), finished.size) }
                        items(finished, key = { it.id }) { TaskEntry(it) }
                    }
                }
            }
            HorizontalDivider(color = colors.outlineVariant)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                if (finished.isNotEmpty()) TextButton(onClick = AdbTasks::clearFinished) { Text(uiString("tasks.clear")) }
                FilledTonalButton(onClick = onInstall, enabled = canInstall) { Text(uiString("task.install")) }
            }
        }
    }
}

@Composable
private fun TaskSection(label: String, count: Int) {
    Row(
        Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        Text(count.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun TaskEntry(task: AdbTask) {
    val colors = MaterialTheme.colorScheme
    var detailsVisible by remember(task.id) { mutableStateOf(false) }
    val icon = when (task.status) {
        TaskStatus.Completed -> Icons.Default.CheckCircle
        TaskStatus.Failed -> Icons.Default.ErrorOutline
        TaskStatus.Cancelled -> Icons.Outlined.Block
        TaskStatus.Running, TaskStatus.Cancelling -> when (task.type) {
            TaskType.Upload -> Icons.Default.Upload
            TaskType.Download -> Icons.Default.Download
            TaskType.Install -> Icons.Default.InstallDesktop
        }
    }
    val statusColor = if (task.status == TaskStatus.Failed) colors.error else colors.onSurfaceVariant
    val progress = task.progress
    Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, contentDescription = null, tint = statusColor, modifier = Modifier.padding(top = 2.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                progress?.filename ?: task.filename,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${uiString(task.type.labelKey)} · ${uiString(task.status.labelKey)} · ${task.serial}",
                style = MaterialTheme.typography.bodySmall, color = statusColor
            )
            Text(
                task.target, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            if (task.status == TaskStatus.Running) {
                val bytes = progress?.bytesTransferred
                val total = progress?.totalBytes?.takeIf { it > 0 }
                val fraction = if (bytes != null && total != null) {
                    (bytes.toDouble() / total).toFloat().coerceIn(0f, 1f)
                } else null
                val bar = Modifier.fillMaxWidth().padding(top = 6.dp)
                if (fraction != null) LinearProgressIndicator(progress = { fraction }, modifier = bar)
                else LinearProgressIndicator(modifier = bar)
                val line = buildList {
                    if (task.itemCount > 1) add("${progress?.item ?: 1} / ${task.itemCount}")
                    if (bytes != null) add(if (total != null) "${fileSize(bytes)} / ${fileSize(total)}" else fileSize(bytes))
                    if (fraction != null) add("${(fraction * 100).toInt()}%")
                    progress?.bytesPerSecond?.let { add(uiString("units.speed", fileSize(it))) }
                }.joinToString(" · ")
                if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                TextButton(onClick = { AdbTasks.cancel(task.id) }) {
                    Text(uiString("button.cancel"))
                }
            } else if (task.status == TaskStatus.Cancelling) {
                LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 6.dp))
            } else if (task.status == TaskStatus.Cancelled && task.type == TaskType.Install) {
                Text(uiString("task.installCancelledHint"), style = MaterialTheme.typography.bodySmall)
            } else if (!task.details.isNullOrBlank()) {
                TextButton(onClick = { detailsVisible = !detailsVisible }) {
                    Text(uiString(if (detailsVisible) "task.hideDetails" else "task.details"))
                }
                if (detailsVisible) {
                    SelectionContainer {
                        Text(
                            task.details,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                            color = statusColor
                        )
                    }
                }
            }
        }
    }
}

internal fun fileSize(bytes: Long): String = when {
    bytes >= 1_073_741_824 -> uiString("units.gigabytes", bytes / 1_073_741_824.0)
    bytes >= 1_048_576 -> uiString("units.megabytes", bytes / 1_048_576.0)
    bytes >= 1024 -> uiString("units.kilobytes", bytes / 1024.0)
    else -> uiString("units.bytes", bytes)
}
