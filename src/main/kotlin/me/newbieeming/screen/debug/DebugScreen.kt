package me.newbieeming.screen.debug

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.Config
import me.newbieeming.component.uiString
import me.newbieeming.screen.customer.CustomerScreen
import me.newbieeming.theme.LocalDesktopTokens

@Composable
internal fun DebugScreen(onOpenSettings: () -> Unit) {
    var selectedTab by remember { mutableStateOf(Config.debugDefaultTab.value) }
    val tokens = LocalDesktopTokens.current

    Column(Modifier.fillMaxSize().background(tokens.canvas)) {
        Column(Modifier.fillMaxWidth().background(tokens.panel)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Config.DebugDefaultTab.entries.forEach { tab ->
                    val selected = selectedTab == tab
                    val interactionSource = remember { MutableInteractionSource() }
                    val hovered by interactionSource.collectIsHoveredAsState()
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .hoverable(interactionSource)
                            .pointerHoverIcon(PointerIcon.Hand)
                            .clickable { selectedTab = tab }
                            .drawBehind {
                                if (selected) {
                                    val stroke = 2.dp.toPx()
                                    val inset = 6.dp.toPx()
                                    drawRect(
                                        color = tokens.accent,
                                        topLeft = Offset(inset, size.height - stroke),
                                        size = Size((size.width - inset * 2).coerceAtLeast(0f), stroke)
                                    )
                                }
                            }
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = uiString(tab.titleKey),
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = when {
                                selected -> tokens.ink
                                hovered -> tokens.ink.copy(alpha = 0.85f)
                                else -> tokens.muted
                            },
                            maxLines = 1
                        )
                    }
                }
            }
            HorizontalDivider(thickness = 1.dp, color = tokens.rule)
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (selectedTab) {
                Config.DebugDefaultTab.Shortcuts -> CustomerScreen(onOpenSettings = onOpenSettings)
                Config.DebugDefaultTab.Logcat -> LogcatTab(onOpenSettings = onOpenSettings)
                Config.DebugDefaultTab.Scrcpy -> ScrcpyTab(onOpenSettings = onOpenSettings)
                Config.DebugDefaultTab.Broadcast -> BroadcastTab(onOpenSettings = onOpenSettings)
            }
        }
    }
}
