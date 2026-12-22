package me.newbieeming.screen.uihierarchy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import me.newbieeming.component.uiString
import me.newbieeming.theme.LocalDesktopTokens
import me.newbieeming.theme.ui.RuledSegmentedControl

internal var skipEnhancedPrompt = false

@Composable
internal fun UiHierarchyToolbar(
    state: UiHierarchyUiState,
    viewModel: UiHierarchyViewModel,
    onEnhancedRequest: () -> Unit,
    onCopyActivity: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    Surface(Modifier.fillMaxWidth(), color = tokens.panel) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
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
                        Icon(Icons.Outlined.PhotoCamera, null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        uiString(if (state.capturing) "uihierarchy.capturing" else "uihierarchy.capture"),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
                RuledSegmentedControl(
                    options = listOf(false, true),
                    selected = state.enhanced,
                    labelFor = { enhanced ->
                        uiString(if (enhanced) "uihierarchy.mode.enhanced" else "uihierarchy.mode.default")
                    },
                    onSelect = modeSelect@{ enhanced ->
                        if (enhanced == state.enhanced) return@modeSelect
                        if (enhanced && !skipEnhancedPrompt) {
                            onEnhancedRequest()
                            return@modeSelect
                        }
                        viewModel.setEnhanced(enhanced)
                    },
                    enabled = !state.capturing
                )
                // 元数据只保留抓取时间与 Activity，来源徽章独立显示在右侧。
                if (state.capturedAt.isNotBlank()) {
                    val metadata = if (state.activity.isNotBlank()) {
                        uiString("uihierarchy.metadata.activity", state.capturedAt, state.activity)
                    } else {
                        uiString("uihierarchy.metadata", state.capturedAt)
                    }
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = metadata,
                            fontSize = 12.sp,
                            color = tokens.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (state.activity.isNotBlank()) {
                            UiHierarchyCompactCopyButton(
                                tooltip = uiString(
                                    "uihierarchy.copyField",
                                    uiString("uihierarchy.field.activity")
                                ),
                                onClick = onCopyActivity
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }
                state.tree?.let { tree ->
                    UiHierarchySourceBadge(tree)
                }
            }
            HorizontalDivider(thickness = 1.dp, color = tokens.rule)
        }
    }
}

@Composable
internal fun UiHierarchyEnhancedModeDialog(
    onDismiss: () -> Unit,
    onConfirm: (skipPrompt: Boolean) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    var skipPrompt by remember { mutableStateOf(false) }
    val skipInteraction = remember { MutableInteractionSource() }
    val skipHovered by skipInteraction.collectIsHoveredAsState()

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
            shape = RoundedCornerShape(tokens.surfaceRadius + 4.dp),
            color = tokens.card,
            border = BorderStroke(1.dp, tokens.rule)
        ) {
            Column(Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(RoundedCornerShape(tokens.controlRadius))
                                .background(tokens.statusWarnSoft)
                                .border(
                                    1.dp,
                                    tokens.statusWarn.copy(alpha = 0.35f),
                                    RoundedCornerShape(tokens.controlRadius)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = tokens.statusWarn,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Text(
                            text = uiString("uihierarchy.enhanced.dialog.title"),
                            fontSize = 16.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = tokens.ink
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ConnectionNotice(
                            icon = Icons.Outlined.AccessibilityNew,
                            iconTint = tokens.statusWarn,
                            title = uiString("uihierarchy.enhanced.dialog.accessibility"),
                            description = uiString("uihierarchy.enhanced.dialog.accessibilityHint")
                        )
                        ConnectionNotice(
                            icon = Icons.Outlined.BugReport,
                            iconTint = tokens.accent,
                            title = uiString("uihierarchy.enhanced.dialog.debugger"),
                            description = uiString("uihierarchy.enhanced.dialog.debuggerHint")
                        )
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = tokens.rule)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(tokens.panel.copy(alpha = 0.55f))
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // 仅在悬停时展示柔和圆角底色，移除默认紧贴文字的焦点矩形。
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(tokens.controlRadius))
                            .background(
                                if (skipHovered) tokens.controlFill.copy(alpha = 0.72f) else Color.Transparent
                            )
                            .hoverable(skipInteraction)
                            .toggleable(
                                value = skipPrompt,
                                interactionSource = skipInteraction,
                                indication = null,
                                role = Role.Checkbox,
                                onValueChange = { skipPrompt = it }
                            )
                            .pointerHoverIcon(PointerIcon.Hand)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(16.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(if (skipPrompt) tokens.accent else Color.Transparent)
                                .border(
                                    width = 1.5.dp,
                                    color = if (skipPrompt) tokens.accent else tokens.muted,
                                    shape = RoundedCornerShape(4.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (skipPrompt) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = tokens.onAccent,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                        Text(
                            text = uiString("uihierarchy.enhanced.dialog.skip"),
                            fontSize = 12.5.sp,
                            color = if (skipPrompt) tokens.ink else tokens.muted
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.height(34.dp).pointerHoverIcon(PointerIcon.Hand),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        shape = RoundedCornerShape(tokens.controlRadius),
                        border = BorderStroke(1.dp, tokens.rule),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = tokens.ink
                        )
                    ) {
                        Text(
                            text = uiString("button.cancel"),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Button(
                        onClick = { onConfirm(skipPrompt) },
                        modifier = Modifier.height(34.dp).pointerHoverIcon(PointerIcon.Hand),
                        contentPadding = PaddingValues(horizontal = 18.dp),
                        shape = RoundedCornerShape(tokens.controlRadius),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = tokens.accent,
                            contentColor = tokens.onAccent
                        )
                    ) {
                        Text(
                            text = uiString("uihierarchy.enhanced.dialog.enable"),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConnectionNotice(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    description: String
) {
    val tokens = LocalDesktopTokens.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(tokens.controlRadius + 2.dp),
        color = tokens.panel.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, tokens.rule.copy(alpha = 0.75f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.padding(top = 1.dp).size(17.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    color = tokens.ink,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = description,
                    color = tokens.muted,
                    fontSize = 12.5.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.Normal,
                    letterSpacing = 0.sp
                )
            }
        }
    }
}
