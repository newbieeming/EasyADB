package me.newbieeming.screen.tasks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import me.newbieeming.component.uiString
import me.newbieeming.theme.LocalDesktopTokens

@Composable
internal fun TaskDialog(
    tasks: List<AdbTask>,
    canInstall: Boolean,
    onInstall: () -> Unit,
    onDismiss: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(0.9f).heightIn(max = 620.dp),
            shape = RoundedCornerShape(tokens.surfaceRadius + 4.dp),
            color = tokens.panel,
            border = BorderStroke(1.dp, tokens.rule)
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
    val tokens = LocalDesktopTokens.current

    Surface(
        modifier = modifier,
        color = tokens.panel
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = uiString("tasks.title"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.ink,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Close, uiString("action.close"), tint = tokens.muted, modifier = Modifier.size(16.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(thickness = 1.dp, color = tokens.rule)

            if (tasks.isEmpty()) {
                Box(
                    Modifier.fillMaxWidth().then(if (pane) Modifier.weight(1f) else Modifier.heightIn(min = 112.dp)),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(uiString("tasks.empty"), style = MaterialTheme.typography.bodyMedium, color = tokens.muted)
                }
            } else {
                LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = pane)) {
                    if (running.isNotEmpty()) {
                        item { TaskSection(uiString("task.running"), running.size) }
                        items(running, key = { it.id }) { entry ->
                            TaskEntry(entry)
                            HorizontalDivider(thickness = 1.dp, color = tokens.rule.copy(alpha = 0.5f))
                        }
                    }
                    if (finished.isNotEmpty()) {
                        item { TaskSection(uiString("tasks.finished"), finished.size) }
                        items(finished, key = { it.id }) { entry ->
                            TaskEntry(entry)
                            HorizontalDivider(thickness = 1.dp, color = tokens.rule.copy(alpha = 0.5f))
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = tokens.rule)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (finished.isNotEmpty()) {
                    OutlinedButton(
                        onClick = AdbTasks::clearFinished,
                        shape = RoundedCornerShape(tokens.controlRadius),
                        border = BorderStroke(1.dp, tokens.rule),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = tokens.card,
                            contentColor = tokens.ink
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.height(32.dp).pointerHoverIcon(PointerIcon.Hand)
                    ) {
                        Text(uiString("tasks.clear"), fontSize = 12.sp)
                    }
                }
                Button(
                    onClick = onInstall,
                    enabled = canInstall,
                    shape = RoundedCornerShape(tokens.controlRadius),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.accent,
                        contentColor = tokens.onAccent,
                        disabledContainerColor = tokens.controlFill,
                        disabledContentColor = tokens.muted.copy(alpha = 0.5f)
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    modifier = Modifier.height(32.dp).then(if (canInstall) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
                ) {
                    Text(uiString("task.install"), fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun TaskSection(label: String, count: Int) {
    val tokens = LocalDesktopTokens.current
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = tokens.accent, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        Text(count.toString(), color = tokens.muted, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun TaskEntry(task: AdbTask) {
    val tokens = LocalDesktopTokens.current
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
    val statusColor = when (task.status) {
        TaskStatus.Completed -> tokens.statusOnline
        TaskStatus.Failed -> tokens.statusDanger
        TaskStatus.Running, TaskStatus.Cancelling -> tokens.accent
        TaskStatus.Cancelled -> tokens.muted
    }
    val subtitleColor = if (task.status == TaskStatus.Failed) tokens.statusDanger else tokens.muted
    val progress = task.progress

    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, contentDescription = null, tint = statusColor, modifier = Modifier.padding(top = 2.dp).size(18.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                progress?.filename ?: task.filename,
                style = MaterialTheme.typography.titleSmall,
                color = tokens.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${uiString(task.type.labelKey)} · ${uiString(task.status.labelKey)} · ${task.serial}",
                style = MaterialTheme.typography.bodySmall,
                color = subtitleColor
            )
            Text(
                task.target,
                style = MaterialTheme.typography.bodySmall,
                color = tokens.muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (task.status == TaskStatus.Running) {
                val bytes = progress?.bytesTransferred
                val total = progress?.totalBytes?.takeIf { it > 0 }
                val fraction = if (bytes != null && total != null) {
                    (bytes.toDouble() / total).toFloat().coerceIn(0f, 1f)
                } else null
                val bar = Modifier.fillMaxWidth().padding(top = 6.dp)
                if (fraction != null) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = bar,
                        color = tokens.accent,
                        trackColor = tokens.rule
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = bar,
                        color = tokens.accent,
                        trackColor = tokens.rule
                    )
                }
                val line = buildList {
                    if (task.itemCount > 1) add("${progress?.item ?: 1} / ${task.itemCount}")
                    if (bytes != null) add(if (total != null) "${fileSize(bytes)} / ${fileSize(total)}" else fileSize(bytes))
                    if (fraction != null) add("${(fraction * 100).toInt()}%")
                    progress?.bytesPerSecond?.let { add(uiString("units.speed", fileSize(it))) }
                }.joinToString(" · ")
                if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.labelMedium, color = tokens.muted)
                TextButton(
                    onClick = { AdbTasks.cancel(task.id) },
                    shape = RoundedCornerShape(tokens.controlRadius),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.height(28.dp)
                ) {
                    Text(uiString("button.cancel"), fontSize = 12.sp, color = tokens.statusDanger)
                }
            } else if (task.status == TaskStatus.Cancelling) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    color = tokens.accent,
                    trackColor = tokens.rule
                )
            } else if (task.status == TaskStatus.Cancelled && task.type == TaskType.Install) {
                Text(uiString("task.installCancelledHint"), style = MaterialTheme.typography.bodySmall, color = tokens.muted)
            } else if (!task.details.isNullOrBlank()) {
                TextButton(
                    onClick = { detailsVisible = !detailsVisible },
                    shape = RoundedCornerShape(tokens.controlRadius),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    modifier = Modifier.height(28.dp)
                ) {
                    Text(
                        uiString(if (detailsVisible) "task.hideDetails" else "task.details"),
                        fontSize = 12.sp,
                        color = tokens.accent
                    )
                }
                if (detailsVisible) {
                    Surface(
                        shape = RoundedCornerShape(tokens.controlRadius),
                        color = tokens.card,
                        border = BorderStroke(1.dp, tokens.rule),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SelectionContainer {
                            Text(
                                task.details,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = subtitleColor,
                                modifier = Modifier.padding(8.dp)
                            )
                        }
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
