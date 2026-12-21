package me.newbieeming.screen.debug

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.component.TooltipIconButton
import me.newbieeming.component.uiString
import me.newbieeming.theme.LocalDesktopTokens

@Composable
internal fun BroadcastExtrasEditor(
    state: BroadcastUiState,
    viewModel: BroadcastViewModel
) {
    val tokens = LocalDesktopTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(uiString("broadcast.extras"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = tokens.ink)
            SummaryPill(state.extras.size.toString())
            Spacer(Modifier.weight(1f))
            TextButton(
                onClick = viewModel::addExtra,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(30.dp).pointerHoverIcon(PointerIcon.Hand)
            ) {
                Icon(Icons.Outlined.Add, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(3.dp))
                Text(uiString("broadcast.extras.add"), fontSize = 12.5.sp)
            }
        }
        if (state.extras.isEmpty()) {
            Text(uiString("broadcast.extras.empty"), fontSize = 12.5.sp, color = tokens.muted)
        }
        state.extras.forEachIndexed { index, extra ->
            BroadcastExtraRow(index, extra, viewModel)
        }
    }
}

@Composable
private fun BroadcastExtraRow(
    index: Int,
    extra: BroadcastExtra,
    viewModel: BroadcastViewModel
) {
    val tokens = LocalDesktopTokens.current
    val shape = RoundedCornerShape(tokens.controlRadius)
    var menuExpanded by remember { mutableStateOf(false) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = tokens.panel,
        border = BorderStroke(1.dp, tokens.rule)
    ) {
        Row(
            modifier = Modifier.padding(7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(Modifier.width(104.dp)) {
                Surface(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.fillMaxWidth().height(34.dp),
                    shape = shape,
                    color = tokens.controlFill,
                    border = BorderStroke(1.dp, tokens.rule)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(Modifier.size(7.dp).background(extraTypeColor(extra.type, tokens), CircleShape))
                        Text(
                            extra.type.displayLabel(),
                            fontSize = 12.sp,
                            color = tokens.ink,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(Icons.Outlined.ExpandMore, null, tint = tokens.muted, modifier = Modifier.size(15.dp))
                    }
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    BroadcastExtraType.entries.forEach { type ->
                        DropdownMenuItem(
                            text = { Text(type.displayLabel(), fontSize = 13.sp) },
                            onClick = {
                                menuExpanded = false
                                val adjustedValue = when (type) {
                                    BroadcastExtraType.Boolean -> {
                                        if (extra.value.equals("true", true) || extra.value.equals("false", true)) {
                                            extra.value.lowercase()
                                        } else {
                                            "true"
                                        }
                                    }
                                    BroadcastExtraType.Null -> ""
                                    else -> extra.value
                                }
                                viewModel.updateExtra(index, extra.copy(type = type, value = adjustedValue))
                            }
                        )
                    }
                }
            }
            BroadcastInput(
                value = extra.key,
                onValueChange = { viewModel.updateExtra(index, extra.copy(key = it)) },
                placeholder = uiString("broadcast.extra.key"),
                modifier = Modifier.weight(0.42f),
                monospace = true
            )
            when (extra.type) {
                BroadcastExtraType.Boolean -> BooleanExtraToggle(
                    value = extra.value,
                    onChange = { viewModel.updateExtra(index, extra.copy(value = it)) }
                )
                BroadcastExtraType.Null -> Box(
                    modifier = Modifier
                        .weight(0.58f)
                        .height(34.dp)
                        .clip(shape)
                        .background(tokens.controlFill.copy(alpha = 0.55f))
                        .border(1.dp, tokens.rule.copy(alpha = 0.55f), shape)
                        .padding(horizontal = 9.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(uiString("broadcast.extra.noValue"), fontSize = 12.sp, color = tokens.muted)
                }
                else -> BroadcastInput(
                    value = extra.value,
                    onValueChange = { viewModel.updateExtra(index, extra.copy(value = it)) },
                    placeholder = extraValuePlaceholder(extra.type),
                    modifier = Modifier.weight(0.58f),
                    monospace = true
                )
            }
            TooltipIconButton(
                tooltip = uiString("broadcast.extras.remove"),
                onClick = { viewModel.removeExtra(index) },
                modifier = Modifier.size(30.dp),
                icon = {
                    Icon(
                        Icons.Outlined.Delete,
                        null,
                        tint = tokens.statusDanger,
                        modifier = Modifier.size(16.dp)
                    )
                }
            )
        }
    }
}

@Composable
private fun RowScope.BooleanExtraToggle(value: String, onChange: (String) -> Unit) {
    val tokens = LocalDesktopTokens.current
    val shape = RoundedCornerShape(tokens.controlRadius)
    Row(
        modifier = Modifier
            .weight(0.58f)
            .height(34.dp)
            .clip(shape)
            .background(tokens.controlFill)
            .border(1.dp, tokens.rule, shape)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        listOf("true", "false").forEach { option ->
            val selected = value.equals(option, ignoreCase = true)
            Surface(
                onClick = { onChange(option) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
                shape = RoundedCornerShape(tokens.controlRadius),
                color = if (selected) tokens.accentSoft else Color.Transparent
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        option,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) tokens.accent else tokens.muted
                    )
                }
            }
        }
    }
}

@Composable
internal fun BroadcastAdvancedEditor(
    state: BroadcastUiState,
    viewModel: BroadcastViewModel
) {
    val tokens = LocalDesktopTokens.current
    val shape = RoundedCornerShape(tokens.controlRadius)
    var expanded by remember { mutableStateOf(false) }
    val summary = summaryLines(state.advanced)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = tokens.panel,
        border = BorderStroke(1.dp, tokens.rule)
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .clickable { expanded = !expanded }
                    .pointerHoverIcon(PointerIcon.Hand),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    null,
                    tint = tokens.muted,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    uiString("broadcast.advanced"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.ink,
                    modifier = Modifier.weight(1f)
                )
                if (summary.isNotEmpty()) {
                    SummaryPill(summary.size.toString(), accent = true)
                }
            }
            if (expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        AdvancedInput(
                            state.advanced.packageName,
                            { viewModel.updateAdvanced(state.advanced.copy(packageName = it)) },
                            "-p package"
                        )
                        AdvancedInput(
                            state.advanced.component,
                            { viewModel.updateAdvanced(state.advanced.copy(component = it)) },
                            "-n component"
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        AdvancedInput(
                            state.advanced.flags,
                            { viewModel.updateAdvanced(state.advanced.copy(flags = it)) },
                            "-f flags"
                        )
                        AdvancedInput(
                            state.advanced.user,
                            { viewModel.updateAdvanced(state.advanced.copy(user = it)) },
                            "--user current/all/0"
                        )
                    }
                }
            } else if (summary.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    summary.forEach { SummaryPill(it) }
                }
            }
        }
    }
}

@Composable
private fun RowScope.AdvancedInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String
) {
    BroadcastInput(
        value = value,
        onValueChange = onValueChange,
        placeholder = placeholder,
        modifier = Modifier.weight(1f),
        monospace = true
    )
}

private fun summaryLines(options: BroadcastAdvancedOptions): List<String> = buildList {
    options.packageName.trim().takeIf(String::isNotEmpty)?.let { add("-p $it") }
    options.component.trim().takeIf(String::isNotEmpty)?.let { add("-n $it") }
    options.flags.trim().takeIf(String::isNotEmpty)?.let { add("-f $it") }
    options.user.trim().takeIf(String::isNotEmpty)?.let { add("--user $it") }
}

