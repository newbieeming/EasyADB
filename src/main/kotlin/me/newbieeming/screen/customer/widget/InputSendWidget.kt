package me.newbieeming.screen.customer.widget

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import me.newbieeming.component.uiString
import me.newbieeming.screen.customer.CustomerUiEvent
import me.newbieeming.screen.customer.entity.InputSendData

@Composable
fun InputSendWidget(data: InputSendData, savedValue: String, onEvent: (CustomerUiEvent) -> Unit) {
    val submit = {
        if (savedValue.isNotBlank()) onEvent(CustomerUiEvent.Command.Execute(data.cmd.replace(data.template, savedValue).trim()))
    }
    Row(
        modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedTextField(
            value = savedValue,
            onValueChange = { onEvent(CustomerUiEvent.UI.UpdateInputValue(data.uuid, it)) },
            trailingIcon = if (savedValue.isNotEmpty()) ({
                IconButton(onClick = { onEvent(CustomerUiEvent.UI.UpdateInputValue(data.uuid, "")) }) {
                    Icon(Icons.Default.Close, uiString("file.clearSearch"))
                }
            }) else null,
            label = { Text(data.hint.ifBlank { data.title }) }, singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.weight(1f).onPreviewKeyEvent {
                if (it.key == Key.Enter && it.type == KeyEventType.KeyDown) {
                    submit()
                    true
                } else false
            }
        )
        Button(
            onClick = submit,
            enabled = savedValue.isNotBlank(),
            modifier = Modifier.widthIn(min = 108.dp).heightIn(min = 52.dp)
        ) { Text(data.btnText) }
    }
}
