package me.newbieeming.screen.uihierarchy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import me.newbieeming.LocalSnackbarHostState
import me.newbieeming.component.ResizableHorizontalSplitPane
import me.newbieeming.component.UI_HIERARCHY_DEFAULT_SPLIT_RATIO
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.screen.empty.EmptyScreen
import me.newbieeming.theme.LocalDesktopTokens
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_UI_HIERARCHY_SPLIT_RATIO

@Composable
internal fun UiHierarchyScreen(
    onOpenSettings: () -> Unit,
    viewModel: UiHierarchyViewModel = viewModel()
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

    var splitFraction by remember {
        mutableStateOf(
            PreferencesUtil.get(
                PREFERENCES_UI_HIERARCHY_SPLIT_RATIO,
                UI_HIERARCHY_DEFAULT_SPLIT_RATIO
            ).takeIf { it.isFinite() && it in 0.05f..0.95f } ?: UI_HIERARCHY_DEFAULT_SPLIT_RATIO
        )
    }
    val copyField: (String, String) -> Unit = { label, value ->
        viewModel.copyField(value)
        scope.launch {
            snackbar.showSnackbar(uiString("uihierarchy.copied", label))
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.canvas)
    ) {
        UiHierarchyToolbar(state, viewModel)
        val captureError = state.error
        if (captureError != null && state.tree != null) {
            Surface(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp),
                shape = RoundedCornerShape(tokens.controlRadius),
                color = tokens.statusDangerSoft,
                border = BorderStroke(1.dp, tokens.statusDanger.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Outlined.ErrorOutline, null,
                        tint = tokens.statusDanger, modifier = Modifier.size(16.dp)
                    )
                    Text(
                        captureError, fontSize = 12.5.sp, color = tokens.statusDanger,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                state.capturing && state.tree == null -> UiHierarchyEmptyState(capturing = true)
                state.error != null && state.tree == null -> UiHierarchyErrorState(state, viewModel)
                state.screenshot == null || state.tree == null -> UiHierarchyEmptyState(capturing = false)
                else -> ResizableHorizontalSplitPane(
                    fraction = splitFraction,
                    defaultFraction = UI_HIERARCHY_DEFAULT_SPLIT_RATIO,
                    onFractionChange = { splitFraction = it },
                    onFractionChangeFinished = {
                        PreferencesUtil.set(PREFERENCES_UI_HIERARCHY_SPLIT_RATIO, it)
                    },
                    minLeftWidth = 340.dp,
                    minRightWidth = 360.dp,
                    modifier = Modifier.fillMaxSize(),
                    leftContent = {
                        Column(
                            modifier = Modifier.fillMaxSize()
                                .padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            UiHierarchyScreenshotCard(
                                state, viewModel,
                                modifier = Modifier.weight(0.50f).fillMaxWidth()
                            )
                            UiHierarchyDetailsCard(
                                state, copyField,
                                modifier = Modifier.weight(0.50f).fillMaxWidth()
                            )
                        }
                    },
                    rightContent = {
                        Box(Modifier.fillMaxSize()
                            .padding(start = 12.dp, end = 16.dp, top = 14.dp, bottom = 14.dp)) {
                            UiHierarchyTreeCard(
                                state, viewModel,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun UiHierarchyToolbar(
    state: UiHierarchyUiState,
    viewModel: UiHierarchyViewModel
) {
    val tokens = LocalDesktopTokens.current
    Surface(Modifier.fillMaxWidth(), color = tokens.panel) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = viewModel::capture,
                    enabled = !state.capturing,
                    shape = RoundedCornerShape(tokens.controlRadius),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.accent,
                        contentColor = tokens.onAccent,
                        disabledContainerColor = tokens.accent.copy(alpha = 0.55f),
                        disabledContentColor = tokens.onAccent
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.height(36.dp).pointerHoverIcon(PointerIcon.Hand)
                ) {
                    if (state.capturing) {
                        CircularProgressIndicator(
                            Modifier.size(15.dp), strokeWidth = 2.dp, color = tokens.onAccent
                        )
                    } else {
                        Icon(
                            Icons.Outlined.PhotoCamera, null, modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        uiString(if (state.capturing) "uihierarchy.capturing" else "uihierarchy.capture"),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                if (state.capturedAt.isNotBlank()) {
                    val metadata = if (state.activity.isNotBlank()) {
                        uiString(
                            "uihierarchy.metadata.activity", state.capturedAt,
                            state.screenshotWidth, state.screenshotHeight, state.activity
                        )
                    } else {
                        uiString(
                            "uihierarchy.metadata", state.capturedAt,
                            state.screenshotWidth, state.screenshotHeight
                        )
                    }
                    Text(
                        text = metadata,
                        fontSize = 12.5.sp,
                        color = tokens.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
            }
            HorizontalDivider(thickness = 1.dp, color = tokens.rule)
        }
    }
}

@Composable
private fun UiHierarchyEmptyState(capturing: Boolean) {
    val tokens = LocalDesktopTokens.current
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = RoundedCornerShape(tokens.surfaceRadius),
            color = tokens.card,
            border = BorderStroke(1.dp, tokens.rule),
            modifier = Modifier.size(56.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (capturing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(24.dp),
                        strokeWidth = 2.5.dp,
                        color = tokens.accent
                    )
                } else {
                    Icon(
                        Icons.Outlined.AccountTree, null, tint = tokens.muted, modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = uiString(if (capturing) "uihierarchy.capturing" else "uihierarchy.empty.title"),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = tokens.ink
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = uiString(if (capturing) "uihierarchy.empty.capturingHint" else "uihierarchy.empty.description"),
            fontSize = 13.sp,
            color = tokens.muted,
            modifier = Modifier.widthIn(max = 460.dp)
        )
    }
}

@Composable
private fun UiHierarchyErrorState(
    state: UiHierarchyUiState,
    viewModel: UiHierarchyViewModel
) {
    val tokens = LocalDesktopTokens.current
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = RoundedCornerShape(tokens.surfaceRadius),
            color = tokens.statusDangerSoft,
            border = BorderStroke(1.dp, tokens.statusDanger.copy(alpha = 0.35f)),
            modifier = Modifier.size(56.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Outlined.ErrorOutline, null, tint = tokens.statusDanger, modifier = Modifier.size(26.dp)
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = uiString("uihierarchy.error.title"),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = tokens.ink
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = state.error.orEmpty(),
            fontSize = 13.sp,
            color = tokens.statusDanger,
            modifier = Modifier.widthIn(max = 520.dp)
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = uiString("uihierarchy.error.hint"),
            fontSize = 12.5.sp,
            color = tokens.muted,
            modifier = Modifier.widthIn(max = 520.dp)
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = viewModel::capture,
            shape = RoundedCornerShape(tokens.controlRadius),
            colors = ButtonDefaults.buttonColors(containerColor = tokens.accent, contentColor = tokens.onAccent),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
            modifier = Modifier.height(36.dp).pointerHoverIcon(PointerIcon.Hand)
        ) {
            Icon(Icons.Outlined.PhotoCamera, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(uiString("uihierarchy.retry"), fontSize = 13.sp)
        }
    }
}

@Composable
internal fun HierarchyPill(
    text: String,
    accent: Boolean = false
) {
    val tokens = LocalDesktopTokens.current
    Surface(shape = CircleShape,
        color = if (accent) tokens.accentSoft else tokens.controlFill,
        border = BorderStroke(1.dp, if (accent) tokens.accent.copy(alpha = 0.4f) else tokens.rule)) {
        Text(
            text, fontSize = 11.5.sp,
            fontWeight = if (accent) FontWeight.Medium else FontWeight.Normal,
            color = if (accent) tokens.accent else tokens.muted,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}
