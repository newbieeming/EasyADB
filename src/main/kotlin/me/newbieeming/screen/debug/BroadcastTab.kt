package me.newbieeming.screen.debug

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import me.newbieeming.LocalSnackbarHostState
import me.newbieeming.component.DesktopTextInput
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.ClipboardUtil
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.screen.empty.EmptyScreen
import me.newbieeming.theme.DesktopTokens
import me.newbieeming.theme.LocalDesktopTokens
import me.newbieeming.theme.ui.ThemeBackdropLayer
import me.newbieeming.theme.ui.ThemeBackdropPlacement

private const val BROADCAST_BACKDROP_ALPHA = 0.65f

@Composable
internal fun BroadcastTab(
    onOpenSettings: () -> Unit,
    viewModel: BroadcastViewModel = viewModel()
) {
    val state by viewModel.uiState.collectAsState()
    val activeDevice by DeviceManager.device.collectAsState()
    val tokens = LocalDesktopTokens.current
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()

    if (activeDevice == null || state.device !== activeDevice) {
        EmptyScreen(onOpenSettings = onOpenSettings)
        return
    }

    val copy: (String, String) -> Unit = { text, label ->
        ClipboardUtil.setSysClipboardText(text)
        scope.launch {
            snackbar.showSnackbar(uiString("broadcast.copied", label))
        }
    }

    Box(Modifier.fillMaxSize().background(tokens.canvas)) {
        ThemeBackdropLayer(
            tokens = tokens,
            placement = ThemeBackdropPlacement.Full,
            modifier = Modifier.fillMaxSize(),
            alphaScale = BROADCAST_BACKDROP_ALPHA
        )
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            BroadcastSendCard(
                state = state,
                viewModel = viewModel,
                onCopy = copy,
                modifier = Modifier.weight(1f).fillMaxHeight()
            )
            BroadcastReceiveCard(
                state = state,
                viewModel = viewModel,
                onCopy = copy,
                modifier = Modifier.weight(1f).fillMaxHeight()
            )
        }
    }
}

@Composable
internal fun BroadcastIconBadge(
    icon: ImageVector,
    tint: Color,
    background: Color
) {
    val tokens = LocalDesktopTokens.current
    Box(
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(tokens.controlRadius))
            .background(background)
            .border(1.dp, tokens.rule, RoundedCornerShape(tokens.controlRadius)),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
    }
}

@Composable
internal fun SummaryPill(
    text: String,
    accent: Boolean = false
) {
    val tokens = LocalDesktopTokens.current
    Surface(
        shape = CircleShape,
        color = if (accent) tokens.accentSoft else tokens.controlFill,
        border = BorderStroke(1.dp, if (accent) tokens.accent.copy(alpha = 0.4f) else tokens.rule)
    ) {
        Text(
            text = text,
            fontSize = 11.5.sp,
            color = if (accent) tokens.accent else tokens.muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.5.dp)
        )
    }
}

@Composable
internal fun BroadcastInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier,
    monospace: Boolean = false
) {
    DesktopTextInput(
        value = value,
        onValueChange = onValueChange,
        placeholder = placeholder,
        modifier = modifier,
        monospace = monospace
    )
}

internal fun extraTypeColor(type: BroadcastExtraType, tokens: DesktopTokens): Color = when (type) {
    BroadcastExtraType.String -> tokens.accent
    BroadcastExtraType.Boolean -> tokens.statusOnline
    BroadcastExtraType.Int -> tokens.statusWarn
    BroadcastExtraType.Long -> tokens.fileIcons.code
    BroadcastExtraType.Float -> tokens.fileIcons.media
    BroadcastExtraType.StringArray -> tokens.fileIcons.document
    BroadcastExtraType.IntArray -> tokens.fileIcons.archive
    BroadcastExtraType.Null -> tokens.muted
}

internal fun BroadcastExtraType.displayLabel(): String = when (this) {
    BroadcastExtraType.StringArray -> "String[]"
    BroadcastExtraType.IntArray -> "Int[]"
    else -> name
}

@Composable
internal fun extraValuePlaceholder(type: BroadcastExtraType): String = when (type) {
    BroadcastExtraType.String -> uiString("broadcast.extra.value.string")
    BroadcastExtraType.Boolean -> "true / false"
    BroadcastExtraType.Int -> uiString("broadcast.extra.value.int")
    BroadcastExtraType.Long -> uiString("broadcast.extra.value.long")
    BroadcastExtraType.Float -> uiString("broadcast.extra.value.float")
    BroadcastExtraType.StringArray -> "a,b,c"
    BroadcastExtraType.IntArray -> "1,2,3"
    BroadcastExtraType.Null -> uiString("broadcast.extra.noValue")
}
