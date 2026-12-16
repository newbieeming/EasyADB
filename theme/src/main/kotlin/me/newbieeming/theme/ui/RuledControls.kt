package me.newbieeming.theme.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.theme.LocalDesktopTokens

@Composable
fun <T> RuledSegmentedControl(
    options: List<T>,
    selected: T,
    labelFor: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    enabledFor: (T) -> Boolean = { true },
    fillWidth: Boolean = false
) {
    val tokens = LocalDesktopTokens.current
    val shape = RoundedCornerShape(tokens.controlRadius)
    Surface(
        modifier = modifier,
        shape = shape,
        color = if (enabled) tokens.card else tokens.panel,
        border = BorderStroke(1.dp, if (enabled) tokens.rule else tokens.rule.copy(alpha = 0.65f))
    ) {
        Row(
            modifier = Modifier.height(30.dp).let { if (fillWidth) it.fillMaxWidth() else it },
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { index, option ->
                if (index > 0) {
                    Box(
                        Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(if (enabled) tokens.rule else tokens.rule.copy(alpha = 0.65f))
                    )
                }
                val isSelected = option == selected
                val itemEnabled = enabled && enabledFor(option)
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .let { if (fillWidth) it.weight(1f) else it }
                        .background(
                            when {
                                !isSelected -> Color.Transparent
                                itemEnabled -> tokens.accentSoft
                                else -> tokens.accentSoft.copy(alpha = 0.5f)
                            }
                        )
                        .let { if (itemEnabled) it.pointerHoverIcon(PointerIcon.Hand) else it }
                        .clickable(enabled = itemEnabled) { onSelect(option) }
                        .padding(horizontal = if (fillWidth) 6.dp else 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = labelFor(option),
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = when {
                            isSelected && itemEnabled -> tokens.accent
                            isSelected -> tokens.accent.copy(alpha = 0.55f)
                            itemEnabled -> tokens.muted
                            else -> tokens.muted.copy(alpha = 0.42f)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RuledSlider(
    state: SliderState,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val tokens = LocalDesktopTokens.current
    Slider(
        state = state,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        enabled = enabled,
        modifier = modifier.height(24.dp).pointerHoverIcon(PointerIcon.Hand),
        thumb = {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(tokens.accent)
                    .border(2.dp, tokens.card, CircleShape)
            )
        },
        track = { sliderState ->
            val range = sliderState.trackRange
            val span = (range.endInclusive - range.start).takeIf { it > 0f } ?: 1f
            val fraction = ((sliderState.value - range.start) / span).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(tokens.rule)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(tokens.accent)
                )
            }
        }
    )
}
