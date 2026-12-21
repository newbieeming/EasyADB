package me.newbieeming.screen.customer.widget

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.component.DesktopTextInput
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
        DesktopTextInput(
            value = savedValue,
            onValueChange = { onEvent(CustomerUiEvent.UI.UpdateInputValue(data.uuid, it)) },
            placeholder = data.hint.ifBlank { data.title },
            onClear = { onEvent(CustomerUiEvent.UI.UpdateInputValue(data.uuid, "")) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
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
