package me.newbieeming.screen.uihierarchy

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.theme.LocalDesktopTokens

internal sealed interface HierarchyRow {
    val key: String
}

internal data class HierarchyActivityRow(
    val fullActivity: String,
    val expanded: Boolean
) : HierarchyRow {
    override val key: String = "__activity_header__"
}

internal data class HierarchyWindowRow(
    val window: UiHierarchyWindow,
    val rootPackage: String,
    val expanded: Boolean,
    override val key: String
) : HierarchyRow

internal data class HierarchyNodeRow(
    val node: UiHierarchyNode,
    val visualDepth: Int
) : HierarchyRow {
    override val key: String get() = node.id
}

internal fun buildHierarchyRows(
    state: UiHierarchyUiState,
    tree: UiHierarchyTree,
    activityExpanded: Boolean
): List<HierarchyRow> = buildList {
    if (tree.windows.size <= 1) {
        val hasActivity = state.activity.isNotBlank()
        val depthOffset = if (hasActivity) 1 else 0
        if (hasActivity) {
            add(HierarchyActivityRow(state.activity, activityExpanded))
        }
        if (!hasActivity || activityExpanded) {
            flattenVisibleNodes(tree, state.expandedNodeIds).forEach { node ->
                add(HierarchyNodeRow(node, node.depth + depthOffset))
            }
        }
        return@buildList
    }

    tree.windows.zip(tree.roots)
        .sortedByDescending { it.first.layer }
        .forEachIndexed { index, (window, root) ->
            val expanded = window.id in state.expandedWindowIds
            add(
                HierarchyWindowRow(
                    window = window,
                    rootPackage = root.packageName,
                    expanded = expanded,
                    key = "__window_${window.id}_$index"
                )
            )
            if (expanded) {
                flattenVisibleNodes(tree, state.expandedNodeIds, listOf(root)).forEach { node ->
                    add(HierarchyNodeRow(node, node.depth + 1))
                }
            }
        }
}

@Composable
internal fun HierarchyHeaderRow(
    label: String,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .pointerHoverIcon(PointerIcon.Hand)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = if (expanded) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = tokens.muted,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.Monospace,
            color = tokens.ink,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
internal fun UiHierarchyTreeRow(
    node: UiHierarchyNode,
    visualDepth: Int,
    selected: Boolean,
    matched: Boolean,
    expanded: Boolean,
    query: String,
    onSelect: () -> Unit,
    onToggle: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val indentDp = 10.dp + 16.dp * visualDepth
    val lineText = remember(node, query) { buildNodeLineText(node, query) }
    val pillShape = RoundedCornerShape(4.dp)
    val pillBg = when {
        selected -> tokens.accent
        matched -> tokens.accentSoft
        else -> Color.Transparent
    }
    val textColor = if (selected) tokens.onAccent else tokens.ink
    val arrowTint = if (selected) tokens.onAccent else tokens.muted

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .pointerHoverIcon(PointerIcon.Hand)
            .padding(start = indentDp, end = 12.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .clip(pillShape)
                .background(pillBg)
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (node.children.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .clickable(onClick = onToggle),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (expanded) {
                            Icons.Outlined.KeyboardArrowDown
                        } else {
                            Icons.Outlined.KeyboardArrowRight
                        },
                        contentDescription = null,
                        tint = arrowTint,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                Spacer(Modifier.width(18.dp))
            }
            Text(
                text = if (selected) AnnotatedString(lineText) else highlightText(lineText, query, tokens),
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                color = textColor,
                maxLines = 1,
                softWrap = false
            )
            if (node.clickable) {
                Icon(
                    imageVector = Icons.Outlined.MyLocation,
                    contentDescription = null,
                    tint = if (selected) tokens.onAccent else tokens.statusOnline,
                    modifier = Modifier.padding(start = 2.dp).size(13.dp)
                )
            }
        }
    }
}

internal fun buildNodeLineText(node: UiHierarchyNode, query: String): String = buildString {
    append('(').append(node.index).append(") ").append(node.shortClassName)
    if (node.text.isNotBlank()) {
        append(':').append(node.text.replace('\n', ' '))
    }
    if (node.contentDesc.isNotBlank()) {
        append(" {").append(node.contentDesc.replace('\n', ' ')).append('}')
    }
    if (query.isNotBlank() &&
        node.resourceId.contains(query, ignoreCase = true) &&
        node.shortResourceId.isNotBlank()
    ) {
        append(" #").append(node.shortResourceId)
    }
    val boundsText = node.rawBounds.ifBlank { node.bounds.formatRaw() }
    append(' ').append(boundsText)
}
