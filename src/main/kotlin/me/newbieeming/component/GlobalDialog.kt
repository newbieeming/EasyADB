package me.newbieeming.component

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import me.newbieeming.LocalDialogState
import me.newbieeming.model.DialogState
import me.newbieeming.model.DialogType

@Composable
fun GlobalDialog() {
    val current = LocalDialogState.current
    val state = current.value
    if (!state.isVisible) return

    val icon = state.icon ?: when (state.type) {
        DialogType.INFO -> Icons.Default.Info
        DialogType.WARNING -> Icons.Default.Warning
        DialogType.ERROR -> Icons.Default.Error
        DialogType.SUCCESS -> Icons.Default.CheckCircle
        DialogType.CUSTOM -> null
    }
    AlertDialog(
        onDismissRequest = {
            current.value = DialogState()
            state.onDismiss?.invoke()
        },
        icon = icon?.let { { Icon(it, null) } },
        title = state.title.takeIf(String::isNotBlank)?.let { { Text(it) } },
        text = {
            if (state.customContent != null) state.customContent.invoke()
            else SelectionContainer { Text(state.message) }
        },
        confirmButton = {
            TextButton(onClick = {
                current.value = DialogState()
                state.onConfirm?.invoke()
            }) {
                Text(
                    state.confirmText,
                    color = if (state.type == DialogType.ERROR || state.type == DialogType.WARNING) {
                        MaterialTheme.colorScheme.error
                    } else MaterialTheme.colorScheme.primary
                )
            }
        },
        dismissButton = state.onCancel?.let { cancel ->
            {
                TextButton(onClick = {
                    current.value = DialogState()
                    cancel()
                }) { Text(state.cancelText) }
            }
        }
    )
}
