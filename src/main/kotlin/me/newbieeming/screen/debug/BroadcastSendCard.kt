package me.newbieeming.screen.debug

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.component.TooltipIconButton
import me.newbieeming.component.DesktopTextInput
import me.newbieeming.component.uiString
import me.newbieeming.theme.LocalDesktopTokens

@Composable
internal fun BroadcastSendCard(
    state: BroadcastUiState,
    viewModel: BroadcastViewModel,
    onCopy: (String, String) -> Unit,
    modifier: Modifier
) {
    val tokens = LocalDesktopTokens.current
    val scrollState = rememberScrollState()
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(tokens.surfaceRadius),
        color = tokens.card,
        border = BorderStroke(1.dp, tokens.rule),
        shadowElevation = 1.dp
    ) {
        Column(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.weight(1f).verticalScroll(scrollState).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BroadcastSectionHeader()
                BroadcastPresetTray(state, viewModel)
                BroadcastActionField(state, viewModel)
                BroadcastExtrasEditor(state, viewModel)
                BroadcastAdvancedEditor(state, viewModel)
                BroadcastCommandPreview(state, onCopy)
            }
            HorizontalDivider(thickness = 1.dp, color = tokens.rule)
            BroadcastSendFooter(state, viewModel)
        }
    }
}

@Composable
private fun BroadcastSectionHeader() {
    val tokens = LocalDesktopTokens.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        BroadcastIconBadge(Icons.Outlined.Send, tokens.accent, tokens.accentSoft)
        Text(
            text = uiString("broadcast.send.title"),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = tokens.ink,
            modifier = Modifier.weight(1f)
        )
        SummaryPill(uiString("broadcast.send.memoryBadge"), accent = true)
    }
}

@Composable
private fun BroadcastPresetTray(state: BroadcastUiState, viewModel: BroadcastViewModel) {
    val tokens = LocalDesktopTokens.current
    val shape = RoundedCornerShape(tokens.controlRadius)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = tokens.panel,
        border = BorderStroke(1.dp, tokens.rule)
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(uiString("broadcast.presets"), fontSize = 12.sp, fontWeight = FontWeight.Medium, color = tokens.muted)
            if (state.profiles.isEmpty()) {
                Text(uiString("broadcast.presets.empty"), fontSize = 12.5.sp, color = tokens.muted)
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    state.profiles.forEach { profile ->
                        val active = profile.action.equals(state.action.trim(), ignoreCase = false)
                        Surface(
                            modifier = Modifier
                                .height(32.dp)
                                .clip(shape)
                                .clickable { viewModel.selectPreset(profile.action) }
                                .pointerHoverIcon(PointerIcon.Hand),
                            shape = shape,
                            color = if (active) tokens.accentSoft else tokens.controlFill,
                            border = BorderStroke(1.dp, if (active) tokens.accent else tokens.rule)
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 9.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (profile.favorite) {
                                    Icon(Icons.Filled.Star, null, tint = tokens.accent, modifier = Modifier.size(14.dp))
                                }
                                Text(
                                    text = profile.action,
                                    fontSize = 12.5.sp,
                                    color = if (active) tokens.ink else tokens.ink.copy(alpha = 0.88f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 180.dp)
                                )
                                SummaryPill(profile.extras.size.toString())
                                IconButton(
                                    onClick = { viewModel.deletePreset(profile.action) },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Close,
                                        uiString("broadcast.presets.delete"),
                                        tint = tokens.muted,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BroadcastActionField(
    state: BroadcastUiState,
    viewModel: BroadcastViewModel
) {
    val tokens = LocalDesktopTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(uiString("broadcast.action"), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = tokens.ink)
            Text(" *", fontSize = 13.sp, color = tokens.accent, fontWeight = FontWeight.SemiBold)
        }
        DesktopTextInput(
            value = state.action,
            onValueChange = viewModel::updateAction,
            placeholder = uiString("broadcast.action.placeholder"),
            monospace = true,
            modifier = Modifier.fillMaxWidth(),
            trailingIcon = {
                IconButton(
                    onClick = viewModel::toggleFavorite,
                    enabled = state.action.isNotBlank(),
                    modifier = Modifier.size(30.dp)
                ) {
                    Icon(
                        if (state.favorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        uiString("broadcast.favorite"),
                        tint = if (state.favorite) tokens.accent else tokens.muted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        )
    }
}

@Composable
private fun BroadcastCommandPreview(
    state: BroadcastUiState,
    onCopy: (String, String) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val shape = RoundedCornerShape(tokens.controlRadius)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = if (tokens.isDark) tokens.canvas else tokens.panel,
        border = BorderStroke(1.dp, tokens.rule)
    ) {
        Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    uiString("broadcast.preview"),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.muted,
                    modifier = Modifier.weight(1f)
                )
                TooltipIconButton(
                    tooltip = uiString("broadcast.copyCommand"),
                    onClick = { state.commandPreview?.let { onCopy(it, uiString("broadcast.command")) } },
                    enabled = state.commandPreview != null,
                    modifier = Modifier.size(28.dp),
                    icon = {
                        Icon(
                            Icons.Outlined.ContentCopy,
                            null,
                            tint = if (state.commandPreview != null) tokens.ink else tokens.muted.copy(alpha = 0.5f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                )
            }
            SelectionContainer {
                Text(
                    text = state.commandPreview?.let { "\$ $it" } ?: uiString("broadcast.preview.incomplete"),
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    fontFamily = FontFamily.Monospace,
                    color = if (state.commandPreview != null) tokens.ink else tokens.muted,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun BroadcastSendFooter(state: BroadcastUiState, viewModel: BroadcastViewModel) {
    val tokens = LocalDesktopTokens.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val result = state.sendResult
            if (result != null) {
                Icon(
                    if (state.sendSucceeded == true) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                    null,
                    tint = if (state.sendSucceeded == true) tokens.statusOnline else tokens.statusDanger,
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    result,
                    fontSize = 12.5.sp,
                    color = if (state.sendSucceeded == true) tokens.statusOnline else tokens.statusDanger,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Text(uiString("broadcast.send.ready"), fontSize = 12.5.sp, color = tokens.muted)
            }
        }
        Button(
            onClick = viewModel::sendBroadcast,
            enabled = !state.sending && state.action.isNotBlank(),
            shape = RoundedCornerShape(tokens.controlRadius),
            colors = ButtonDefaults.buttonColors(
                containerColor = tokens.accent,
                contentColor = tokens.onAccent,
                disabledContainerColor = tokens.controlFill,
                disabledContentColor = tokens.muted
            ),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
            modifier = Modifier.height(36.dp).pointerHoverIcon(PointerIcon.Hand)
        ) {
            if (state.sending) {
                CircularProgressIndicator(Modifier.size(15.dp), strokeWidth = 2.dp, color = tokens.onAccent)
            } else {
                Icon(Icons.Outlined.Send, null, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(6.dp))
            Text(
                uiString(if (state.sending) "broadcast.send.sending" else "broadcast.send.action"),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

