package me.newbieeming.screen.customer.widget

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import me.newbieeming.screen.customer.CustomerUiEvent
import me.newbieeming.screen.customer.entity.ShellSendData

@Composable
fun ShellSendWidget(data: ShellSendData, savedValue: String, onEvent: (CustomerUiEvent) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = savedValue,
            onValueChange = { onEvent(CustomerUiEvent.UI.UpdateInputValue(data.uuid, it)) },
            label = { Text(data.hintText.ifBlank { data.title }) },
            colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant),
            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier.fillMaxWidth().heightIn(min = data.minHeight.coerceIn(64, 360).dp),
            maxLines = 10
        )
        Button(
            modifier = Modifier.align(Alignment.End), enabled = savedValue.isNotBlank(),
            onClick = { onEvent(CustomerUiEvent.Command.Execute(savedValue)) }
        ) { Text(data.btnText) }
    }
}
