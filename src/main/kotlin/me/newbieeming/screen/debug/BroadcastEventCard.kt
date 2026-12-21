package me.newbieeming.screen.debug

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.component.TooltipIconButton
import me.newbieeming.component.uiString
import me.newbieeming.theme.LocalDesktopTokens

@Composable
internal fun BroadcastEventCard(
    item: ReceivedBroadcastItem,
    highlighted: Boolean,
    onCopy: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    var expanded by remember(item.signature) { mutableStateOf(false) }
    val shape = RoundedCornerShape(tokens.controlRadius)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                if (highlighted) {
                    drawRect(color = tokens.accent, size = Size(3.dp.toPx(), size.height))
                }
            },
        shape = shape,
        color = if (highlighted) tokens.accentSoft.copy(alpha = 0.55f) else tokens.panel,
        border = BorderStroke(1.dp, if (highlighted) tokens.accent.copy(alpha = 0.45f) else tokens.rule)
    ) {
        Column(
            modifier = Modifier.padding(
                start = if (highlighted) 12.dp else 9.dp,
                end = 7.dp,
                top = 7.dp,
                bottom = 7.dp
            ),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    item.timestamp,
                    fontSize = 11.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = tokens.muted
                )
                Text(
                    text = item.action.ifBlank { uiString("broadcast.unknownAction") },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace,
                    color = tokens.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).clickable { expanded = !expanded }
                )
                TooltipIconButton(
                    tooltip = uiString("broadcast.copyRaw"),
                    onClick = onCopy,
                    modifier = Modifier.size(24.dp),
                    icon = {
                        Icon(
                            Icons.Outlined.ContentCopy,
                            null,
                            tint = tokens.muted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                )
                IconButton(onClick = { expanded = !expanded }, modifier = Modifier.size(24.dp)) {
                    Icon(
                        if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                        uiString(if (expanded) "broadcast.collapse" else "broadcast.expand"),
                        tint = tokens.muted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            val hasMetadata = item.sender.isNotBlank() ||
                item.target.isNotBlank() ||
                item.flags.isNotBlank() ||
                item.hasExtras
            if (hasMetadata) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (item.sender.isNotBlank()) {
                        SummaryPill(uiString("broadcast.senderValue", item.sender))
                    }
                    if (item.target.isNotBlank()) {
                        SummaryPill(uiString("broadcast.targetValue", item.target))
                    }
                    if (item.flags.isNotBlank()) {
                        SummaryPill(uiString("broadcast.flagsValue", item.flags))
                    }
                    if (item.hasExtras) {
                        SummaryPill(
                            item.extrasSummary.ifBlank { uiString("broadcast.extras.present") },
                            accent = true
                        )
                    }
                }
            }
            if (expanded) {
                HorizontalDivider(thickness = 1.dp, color = tokens.rule)
                SelectionContainer {
                    Text(
                        item.raw,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        fontFamily = FontFamily.Monospace,
                        color = tokens.muted
                    )
                }
            }
        }
    }
}
