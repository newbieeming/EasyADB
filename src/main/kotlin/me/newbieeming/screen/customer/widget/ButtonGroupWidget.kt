package me.newbieeming.screen.customer.widget

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.screen.customer.CustomerUiEvent
import me.newbieeming.screen.customer.entity.ButtonGroupData
import me.newbieeming.theme.LocalDesktopTokens

@Composable
fun ButtonGroupWidget(data: ButtonGroupData, onEvent: (CustomerUiEvent) -> Unit) {
    val tokens = LocalDesktopTokens.current
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        data.list.forEach { button ->
            val interactionSource = remember { MutableInteractionSource() }
            val hovered by interactionSource.collectIsHoveredAsState()
            Surface(
                onClick = {
                    button.cmd.split(';').map(String::trim).filter(String::isNotEmpty).forEach { command ->
                        onEvent(CustomerUiEvent.Command.Execute(command))
                    }
                },
                shape = RoundedCornerShape(tokens.controlRadius),
                color = if (hovered) tokens.panel else tokens.controlFill,
                border = BorderStroke(1.dp, if (hovered) tokens.muted.copy(alpha = 0.6f) else tokens.rule),
                modifier = Modifier
                    .height(30.dp)
                    .hoverable(interactionSource)
                    .pointerHoverIcon(PointerIcon.Hand)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(button.btnText, fontSize = 12.sp, color = tokens.ink, maxLines = 1)
                }
            }
        }
    }
}
