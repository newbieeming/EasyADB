package me.newbieeming.screen.uihierarchy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.component.TooltipIconButton
import me.newbieeming.component.uiString
import me.newbieeming.theme.LocalDesktopTokens

@Composable
internal fun UiHierarchyDetailsCard(
    state: UiHierarchyUiState,
    onCopy: (String, String) -> Unit,
    modifier: Modifier
) {
    val tokens = LocalDesktopTokens.current
    val selectedNode = state.selectedNode
    val tree = state.tree
    val scrollState = rememberScrollState()

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(tokens.surfaceRadius),
        color = tokens.card,
        border = BorderStroke(1.dp, tokens.rule)
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Outlined.AccountTree,
                    contentDescription = null,
                    tint = tokens.accent,
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = uiString("uihierarchy.details.title"),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.ink,
                    modifier = Modifier.weight(1f)
                )
                if (selectedNode != null) {
                    HierarchyPill(text = selectedNode.displayTitle, accent = true)
                }
            }
            HorizontalDivider(thickness = 1.dp, color = tokens.rule)
            if (selectedNode == null || tree == null) {
                Box(
                    modifier = Modifier.fillMaxSize().padding(18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = uiString("uihierarchy.details.empty"),
                        fontSize = 13.sp,
                        color = tokens.muted
                    )
                }
            } else {
                val boundsValue = selectedNode.rawBounds.ifBlank {
                    selectedNode.bounds.formatRaw()
                }
                val routeValue = remember(tree, selectedNode.id) {
                    nodeRoute(tree, selectedNode.id)
                }
                val routeSegments = remember(routeValue) {
                    routeValue.split('/')
                        .filter(String::isNotEmpty)
                        .map { "/$it" }
                }
                val rows = listOf(
                    DetailPropertyRow(uiString("uihierarchy.field.index"), selectedNode.index.toString(), true),
                    DetailPropertyRow(uiString("uihierarchy.field.text"), selectedNode.text, false),
                    DetailPropertyRow(uiString("uihierarchy.field.resourceId"), selectedNode.resourceId, true),
                    DetailPropertyRow(uiString("uihierarchy.field.class"), selectedNode.className, true),
                    DetailPropertyRow(uiString("uihierarchy.field.package"), selectedNode.packageName, true),
                    DetailPropertyRow(uiString("uihierarchy.field.contentDesc"), selectedNode.contentDesc, false),
                    DetailPropertyRow(uiString("uihierarchy.flag.checkable"), selectedNode.checkable.toString(), true),
                    DetailPropertyRow(uiString("uihierarchy.flag.checked"), selectedNode.checked.toString(), true),
                    DetailPropertyRow(uiString("uihierarchy.flag.clickable"), selectedNode.clickable.toString(), true),
                    DetailPropertyRow(uiString("uihierarchy.flag.enabled"), selectedNode.enabled.toString(), true),
                    DetailPropertyRow(uiString("uihierarchy.field.focusable"), selectedNode.focusable.toString(), true),
                    DetailPropertyRow(uiString("uihierarchy.flag.focused"), selectedNode.focused.toString(), true),
                    DetailPropertyRow(uiString("uihierarchy.flag.scrollable"), selectedNode.scrollable.toString(), true),
                    DetailPropertyRow(uiString("uihierarchy.flag.longClickable"), selectedNode.longClickable.toString(), true),
                    DetailPropertyRow(uiString("uihierarchy.flag.password"), selectedNode.password.toString(), true),
                    DetailPropertyRow(uiString("uihierarchy.flag.selected"), selectedNode.selected.toString(), true),
                    DetailPropertyRow(uiString("uihierarchy.field.bounds"), boundsValue, true),
                    DetailPropertyRow(
                        label = uiString("uihierarchy.field.route"),
                        value = routeValue,
                        monospace = true,
                        multiLine = true,
                        copyValue = routeValue,
                        routeSegments = routeSegments
                    )
                )
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .padding(end = 10.dp)
                    ) {
                        rows.forEachIndexed { index, row ->
                            if (index > 0) {
                                HorizontalDivider(thickness = 1.dp, color = tokens.rule.copy(alpha = 0.65f))
                            }
                            UiHierarchyDetailRow(
                                label = row.label,
                                value = row.value,
                                copyValue = row.copyValue,
                                routeSegments = row.routeSegments,
                                onCopy = onCopy,
                                monospace = row.monospace,
                                multiLine = row.multiLine
                            )
                        }
                    }
                    VerticalScrollbar(
                        adapter = rememberScrollbarAdapter(scrollState),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .padding(vertical = 4.dp)
                    )
                }
            }
        }
    }
}

private data class DetailPropertyRow(
    val label: String,
    val value: String,
    val monospace: Boolean,
    val multiLine: Boolean = false,
    val copyValue: String = value,
    val routeSegments: List<String> = emptyList()
)

@Composable
private fun UiHierarchyDetailRow(
    label: String,
    value: String,
    copyValue: String = value,
    routeSegments: List<String> = emptyList(),
    onCopy: (String, String) -> Unit,
    monospace: Boolean = false,
    multiLine: Boolean = false
) {
    val tokens = LocalDesktopTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = if (multiLine) Alignment.Top else Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "$label:",
            fontSize = 13.sp,
            color = tokens.ink.copy(alpha = 0.82f),
            maxLines = 1,
            modifier = Modifier.width(122.dp)
        )
        TooltipIconButton(
            tooltip = uiString("uihierarchy.copyField", label),
            onClick = { onCopy(label, copyValue) },
            enabled = copyValue.isNotEmpty(),
            modifier = Modifier.size(26.dp),
            icon = {
                Icon(
                    Icons.Outlined.ContentCopy,
                    contentDescription = null,
                    tint = if (copyValue.isNotEmpty()) tokens.muted else tokens.rule,
                    modifier = Modifier.size(15.dp)
                )
            }
        )
        SelectionContainer(modifier = Modifier.weight(1f)) {
            if (routeSegments.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    routeSegments.forEach { segment ->
                        Text(
                            text = segment,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            fontFamily = FontFamily.Monospace,
                            color = tokens.ink
                        )
                    }
                }
            } else {
                Text(
                    text = value,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
                    color = tokens.ink,
                    maxLines = if (multiLine) Int.MAX_VALUE else 2,
                    overflow = if (multiLine) TextOverflow.Visible else TextOverflow.Ellipsis
                )
            }
        }
    }
}
