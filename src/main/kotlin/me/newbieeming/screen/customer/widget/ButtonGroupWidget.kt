package me.newbieeming.screen.customer.widget

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.screen.customer.CustomerUiEvent
import me.newbieeming.screen.customer.entity.ButtonGroupData
import me.newbieeming.theme.LocalDesktopTokens

@Composable
fun ButtonGroupWidget(data: ButtonGroupData, onEvent: (CustomerUiEvent) -> Unit) {
    val tokens = LocalDesktopTokens.current
    val idleBorder = remember(tokens.rule, tokens.muted, tokens.isDark) {
        lerp(tokens.rule, tokens.muted, if (tokens.isDark) 0.22f else 0.18f)
    }
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        data.list.forEach { button ->
            val interactionSource = remember(button) { MutableInteractionSource() }
            val hovered by interactionSource.collectIsHoveredAsState()
            val containerColor by animateColorAsState(
                targetValue = if (hovered) tokens.accentSoft else tokens.controlFill,
                animationSpec = tween(durationMillis = 120),
                label = "quickButtonBg"
            )
            val borderColor by animateColorAsState(
                targetValue = if (hovered) tokens.accent.copy(alpha = 0.8f) else idleBorder,
                animationSpec = tween(durationMillis = 120),
                label = "quickButtonBorder"
            )
            Surface(
                onClick = {
                    button.cmd.split(';').map(String::trim).filter(String::isNotEmpty).forEach { command ->
                        onEvent(CustomerUiEvent.Command.Execute(command))
                    }
                },
                interactionSource = interactionSource,
                shape = RoundedCornerShape(tokens.controlRadius),
                color = containerColor,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier
                    .height(34.dp)
                    .defaultMinSize(minWidth = 64.dp)
                    .pointerHoverIcon(PointerIcon.Hand)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = button.btnText,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = tokens.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
