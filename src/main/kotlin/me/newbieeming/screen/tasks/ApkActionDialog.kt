package me.newbieeming.screen.tasks

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.android.ddmlib.IDevice
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.ApkInstallOptions
import java.io.File

internal class ApkActionRequest(
    val device: IDevice,
    val files: List<String>,
    val uploadDirectory: String? = null,
    val upload: ((List<String>) -> Unit)? = null,
    val returnToTasks: Boolean = false
) {
    val apkFiles = files.filter { it.endsWith(".apk", ignoreCase = true) && File(it).isFile }
    val otherFiles = files - apkFiles.toSet()
}

@Composable
internal fun ApkActionDialog(
    request: ApkActionRequest,
    onDismiss: () -> Unit,
    onUpload: () -> Unit,
    onInstall: (ApkInstallOptions) -> Unit
) {
    var options by remember(request) { mutableStateOf(ApkInstallOptions()) }
    val canUpload = request.upload != null
    var installSelected by remember(request) { mutableStateOf(false) }
    val uploading = canUpload && !installSelected
    val files = if (uploading) request.files else request.apkFiles
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.Android, contentDescription = null) },
        title = { Text(uiString(if (canUpload) "task.apkDrop.title" else "task.install")) },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (canUpload) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = uploading, onClick = { installSelected = false },
                            shape = SegmentedButtonDefaults.itemShape(0, 2)
                        ) { Text(uiString("task.upload")) }
                        SegmentedButton(
                            selected = !uploading, onClick = { installSelected = true },
                            shape = SegmentedButtonDefaults.itemShape(1, 2)
                        ) { Text(uiString("button.install")) }
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Row(
                        Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Outlined.Description, contentDescription = null, Modifier.size(20.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (path in files.take(3)) {
                                Text(
                                    File(path).name, style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (files.size > 3) {
                                Text(uiString("task.apkDrop.moreFiles", files.size - 3), style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val style = MaterialTheme.typography.bodySmall
                    Text(uiString("task.install.target", request.device.serialNumber), style = style)
                    if (uploading) {
                        Text(uiString("task.apkDrop.destination", request.uploadDirectory.orEmpty()), style = style)
                    } else if (canUpload && request.otherFiles.isNotEmpty()) {
                        Text(uiString("task.apkDrop.otherFiles", request.uploadDirectory.orEmpty()), style = style)
                    }
                }
                if (!uploading) {
                    HorizontalDivider()
                    Column {
                        InstallOption(
                            uiString("task.install.replace"), options.replaceExisting,
                            onChange = { replace ->
                                options = options.copy(
                                    replaceExisting = replace, allowDowngrade = replace && options.allowDowngrade
                                )
                            }
                        )
                        InstallOption(
                            uiString("task.install.downgrade"), options.allowDowngrade,
                            enabled = options.replaceExisting,
                            onChange = { options = options.copy(allowDowngrade = it) }
                        )
                        InstallOption(
                            uiString("task.install.allowTestApks"), options.allowTestApks,
                            onChange = { options = options.copy(allowTestApks = it) }
                        )
                        InstallOption(
                            uiString("task.install.grantRuntimePermissions"), options.grantRuntimePermissions,
                            onChange = { options = options.copy(grantRuntimePermissions = it) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { if (uploading) onUpload() else onInstall(options) }) {
                Text(uiString(if (uploading) "task.apkDrop.upload" else "button.install"))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(uiString("button.cancel")) } }
    )
}

@Composable
private fun InstallOption(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 40.dp)
            .toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Checkbox(checked, onCheckedChange = null, enabled = enabled)
        Text(label)
    }
}
