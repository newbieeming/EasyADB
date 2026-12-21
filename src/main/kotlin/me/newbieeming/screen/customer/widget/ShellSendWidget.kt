package me.newbieeming.screen.customer.widget

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.component.DesktopTextInput
import me.newbieeming.screen.customer.CustomerUiEvent
import me.newbieeming.screen.customer.entity.ShellSendData
import me.newbieeming.theme.LocalDesktopTokens

@Composable
fun ShellSendWidget(data: ShellSendData, savedValue: String, onEvent: (CustomerUiEvent) -> Unit) {
    val tokens = LocalDesktopTokens.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DesktopTextInput(
            value = savedValue,
            onValueChange = { onEvent(CustomerUiEvent.UI.UpdateInputValue(data.uuid, it)) },
            placeholder = data.hintText.ifBlank { data.title },
            onClear = { onEvent(CustomerUiEvent.UI.UpdateInputValue(data.uuid, "")) },
            monospace = true,
            singleLine = false,
            minHeight = data.minHeight.coerceIn(64, 360).dp,
            maxLines = 10,
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            modifier = Modifier.align(Alignment.End).height(32.dp).pointerHoverIcon(PointerIcon.Hand),
            enabled = savedValue.isNotBlank(),
            shape = RoundedCornerShape(tokens.controlRadius),
            colors = ButtonDefaults.buttonColors(
                containerColor = tokens.accent,
                contentColor = tokens.onAccent,
                disabledContainerColor = tokens.controlFill,
                disabledContentColor = tokens.muted
            ),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
            onClick = { onEvent(CustomerUiEvent.Command.Execute(savedValue)) }
        ) { Text(data.btnText, fontSize = 12.sp, fontWeight = FontWeight.Medium) }
    }
}
