package me.newbieeming.screen.debug

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.ClearAll
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VerticalAlignBottom
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.component.DesktopTextInput
import me.newbieeming.component.TooltipIconButton
import me.newbieeming.component.uiString
import me.newbieeming.theme.LocalDesktopTokens

@Composable
internal fun BroadcastReceiveCard(
    state: BroadcastUiState,
    viewModel: BroadcastViewModel,
    onCopy: (String, String) -> Unit,
    modifier: Modifier
) {
    val tokens = LocalDesktopTokens.current
    val listState = rememberLazyListState()
    var autoScroll by remember { mutableStateOf(true) }
    val visibleItems = remember(state.received, state.filterQuery) {
        filterReceivedBroadcasts(state.received, state.filterQuery)
    }
    val currentAction = state.action.trim()
    LaunchedEffect(visibleItems.size, autoScroll) {
        if (autoScroll && visibleItems.isNotEmpty()) {
            listState.animateScrollToItem(visibleItems.lastIndex)
        }
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(tokens.surfaceRadius),
        color = tokens.card,
        border = BorderStroke(1.dp, tokens.rule),
        shadowElevation = 1.dp
    ) {
        Column(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    BroadcastIconBadge(
                        Icons.Outlined.Campaign,
                        if (state.listening) tokens.statusOnline else tokens.ink,
                        if (state.listening) tokens.statusOnlineSoft else tokens.controlFill
                    )
                    Text(
                        uiString("broadcast.receive.title"),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.ink,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryPill(
                        uiString(if (state.listening) "broadcast.receive.listening" else "broadcast.receive.idle"),
                        accent = state.listening
                    )
                    Switch(
                        checked = state.listening,
                        onCheckedChange = { viewModel.toggleListening() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = tokens.onAccent,
                            checkedTrackColor = tokens.accent,
                            uncheckedThumbColor = tokens.muted,
                            uncheckedTrackColor = tokens.controlFill,
                            uncheckedBorderColor = tokens.rule
                        )
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    DesktopTextInput(
                        value = state.filterQuery,
                        onValueChange = viewModel::updateFilterQuery,
                        placeholder = uiString("broadcast.receive.filterPlaceholder"),
                        leadingIcon = {
                            Icon(
                                Icons.Outlined.Search,
                                null,
                                tint = tokens.muted,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        onClear = { viewModel.updateFilterQuery("") },
                        modifier = Modifier.weight(1f)
                    )
                    TooltipIconButton(
                        tooltip = uiString("broadcast.receive.clear"),
                        onClick = viewModel::clearReceived,
                        enabled = state.received.isNotEmpty(),
                        modifier = Modifier.size(34.dp),
                        icon = {
                            Icon(
                                Icons.Outlined.ClearAll,
                                null,
                                tint = if (state.received.isNotEmpty()) tokens.ink else tokens.muted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                    TooltipIconButton(
                        tooltip = uiString(
                            if (autoScroll) "broadcast.receive.autoScrollOn" else "broadcast.receive.autoScrollOff"
                        ),
                        onClick = { autoScroll = !autoScroll },
                        modifier = Modifier.size(34.dp),
                        icon = {
                            Icon(
                                Icons.Outlined.VerticalAlignBottom,
                                null,
                                tint = if (autoScroll) tokens.accent else tokens.muted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                }
                BroadcastReceiveNotice()
                state.receiveError?.let { BroadcastReceiveError(it) }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) {
                if (visibleItems.isEmpty()) {
                    BroadcastReceiveEmpty(state)
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().padding(start = 12.dp, end = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                        contentPadding = PaddingValues(bottom = 8.dp)
                    ) {
                        items(visibleItems, key = ReceivedBroadcastItem::signature) { item ->
                            BroadcastEventCard(
                                item = item,
                                highlighted = currentAction.isNotEmpty() &&
                                    item.action.equals(currentAction, ignoreCase = true),
                                onCopy = { onCopy(item.raw, uiString("broadcast.raw")) }
                            )
                        }
                    }
                    VerticalScrollbar(
                        adapter = rememberScrollbarAdapter(listState),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .padding(vertical = 4.dp)
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = tokens.rule)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    uiString("broadcast.receive.total", state.received.size),
                    fontSize = 12.sp,
                    color = tokens.muted
                )
                if (state.filterQuery.isNotBlank()) {
                    Text(
                        uiString("broadcast.receive.visible", visibleItems.size),
                        fontSize = 12.sp,
                        color = tokens.muted
                    )
                }
            }
        }
    }
}

@Composable
private fun BroadcastReceiveNotice() {
    val tokens = LocalDesktopTokens.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(tokens.controlRadius),
        color = tokens.controlFill,
        border = BorderStroke(1.dp, tokens.rule)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(Icons.Outlined.Info, null, tint = tokens.muted, modifier = Modifier.size(16.dp))
            Text(
                uiString("broadcast.receive.notice"),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = tokens.muted
            )
        }
    }
}

@Composable
private fun BroadcastReceiveError(message: String) {
    val tokens = LocalDesktopTokens.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(tokens.controlRadius),
        color = tokens.statusDangerSoft,
        border = BorderStroke(1.dp, tokens.statusDanger.copy(alpha = 0.35f))
    ) {
        Text(
            message,
            fontSize = 12.sp,
            color = tokens.statusDanger,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun BroadcastReceiveEmpty(state: BroadcastUiState) {
    val tokens = LocalDesktopTokens.current
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Outlined.Campaign,
            null,
            tint = tokens.muted.copy(alpha = 0.65f),
            modifier = Modifier.size(30.dp)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            uiString(
                when {
                    state.received.isNotEmpty() -> "broadcast.receive.noMatches"
                    state.listening -> "broadcast.receive.waiting"
                    else -> "broadcast.receive.empty"
                }
            ),
            fontSize = 13.sp,
            color = tokens.muted
        )
    }
}

