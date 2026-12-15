package me.newbieeming.screen.customer.widget

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.component.uiString
import me.newbieeming.screen.customer.CustomerUiEvent
import me.newbieeming.screen.customer.entity.InputSendData
import me.newbieeming.theme.LocalDesktopTokens

@Composable
fun InputSendWidget(data: InputSendData, savedValue: String, onEvent: (CustomerUiEvent) -> Unit) {
    val tokens = LocalDesktopTokens.current
    val submit = {
        if (savedValue.isNotBlank()) onEvent(CustomerUiEvent.Command.Execute(data.cmd.replace(data.template, savedValue).trim()))
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedTextField(
            value = savedValue,
            onValueChange = { onEvent(CustomerUiEvent.UI.UpdateInputValue(data.uuid, it)) },
            trailingIcon = if (savedValue.isNotEmpty()) ({
                IconButton(onClick = { onEvent(CustomerUiEvent.UI.UpdateInputValue(data.uuid, "")) }) {
                    Icon(Icons.Default.Close, uiString("file.clearSearch"), tint = tokens.muted, modifier = Modifier.size(16.dp))
                }
            }) else null,
            label = { Text(data.hint.ifBlank { data.title }, fontSize = 12.sp) },
            singleLine = true,
            shape = RoundedCornerShape(tokens.controlRadius),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = tokens.ink,
                unfocusedTextColor = tokens.ink,
                focusedContainerColor = tokens.panel,
                unfocusedContainerColor = tokens.panel,
                focusedBorderColor = tokens.accent,
                unfocusedBorderColor = tokens.rule,
                focusedLabelColor = tokens.accent,
                unfocusedLabelColor = tokens.muted,
                cursorColor = tokens.accent
            ),
            textStyle = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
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
            shape = RoundedCornerShape(tokens.controlRadius),
            colors = ButtonDefaults.buttonColors(
                containerColor = tokens.accent,
                contentColor = tokens.onAccent,
                disabledContainerColor = tokens.controlFill,
                disabledContentColor = tokens.muted
            ),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
            modifier = Modifier.widthIn(min = 92.dp).height(36.dp).pointerHoverIcon(PointerIcon.Hand)
        ) { Text(data.btnText, fontSize = 12.sp, fontWeight = FontWeight.Medium) }
    }
}
