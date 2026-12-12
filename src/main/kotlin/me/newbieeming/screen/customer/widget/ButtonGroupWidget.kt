package me.newbieeming.screen.customer.widget

import androidx.compose.foundation.layout.*
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import me.newbieeming.screen.customer.CustomerUiEvent
import me.newbieeming.screen.customer.entity.ButtonGroupData

@Composable
fun ButtonGroupWidget(data: ButtonGroupData, onEvent: (CustomerUiEvent) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        data.list.forEach { button ->
            FilledTonalButton(onClick = {
                button.cmd.split(';').map(String::trim).filter(String::isNotEmpty).forEach { command ->
                    onEvent(CustomerUiEvent.Command.Execute(command))
                }
            }) { Text(button.btnText) }
        }
    }
}
