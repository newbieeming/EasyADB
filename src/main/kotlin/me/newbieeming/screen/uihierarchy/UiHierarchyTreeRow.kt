package me.newbieeming.screen.uihierarchy

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.component.DesktopTooltip
import me.newbieeming.component.uiString
import me.newbieeming.theme.DesktopTokens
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
    Column(Modifier.fillMaxWidth().background(tokens.controlFill.copy(alpha = 0.32f))) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .pointerHoverIcon(PointerIcon.Hand)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = if (expanded) {
                    Icons.Outlined.KeyboardArrowDown
                } else {
                    Icons.AutoMirrored.Outlined.KeyboardArrowRight
                },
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
        HorizontalDivider(thickness = 1.dp, color = tokens.rule.copy(alpha = 0.55f))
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
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val rowBackground = when {
        selected -> tokens.accentSoft.copy(alpha = 0.72f)
        matched -> tokens.accentSoft.copy(alpha = 0.28f)
        hovered -> tokens.controlFill.copy(alpha = 0.55f)
        else -> Color.Transparent
    }
    val indentDp = 10.dp + 16.dp * visualDepth
    val lineText = remember(node, query, tokens) {
        buildNodeAnnotatedString(node, query, tokens)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBackground)
            .hoverable(interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onSelect
            )
            .pointerHoverIcon(PointerIcon.Hand)
            .drawBehind {
                if (selected) {
                    drawRect(
                        color = tokens.accent,
                        size = Size(2.dp.toPx(), size.height)
                    )
                }
                val step = 16.dp.toPx()
                val base = 10.dp.toPx() + 8.dp.toPx()
                for (level in 0 until visualDepth) {
                    val x = base + step * level
                    drawLine(
                        color = tokens.rule.copy(alpha = 0.75f),
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 1.dp.toPx()
                    )
                }
            }
            .padding(start = indentDp, end = 12.dp, top = 2.dp, bottom = 2.dp),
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
                        Icons.AutoMirrored.Outlined.KeyboardArrowRight
                    },
                    contentDescription = null,
                    tint = tokens.muted,
                    modifier = Modifier.size(16.dp)
                )
            }
        } else {
            Spacer(Modifier.width(18.dp))
        }
        Text(
            text = lineText,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            softWrap = false
        )
        if (node.clickable) {
            DesktopTooltip(text = uiString("uihierarchy.tree.clickable")) {
                Icon(
                    imageVector = Icons.Outlined.MyLocation,
                    contentDescription = null,
                    tint = tokens.statusOnline,
                    modifier = Modifier.padding(start = 2.dp).size(13.dp)
                )
            }
        }
    }
}

private fun buildNodeAnnotatedString(
    node: UiHierarchyNode,
    query: String,
    tokens: DesktopTokens
): AnnotatedString {
    // 先写语法颜色，再追加搜索命中样式，命中背景始终覆盖底部分段颜色。
    val plain = buildNodeLineText(node, query)
    return buildAnnotatedString {
        fun styled(text: String, style: SpanStyle) {
            val start = length
            append(text)
            addStyle(style, start, length)
        }

        styled("(${node.index})", SpanStyle(color = tokens.muted))
        append(' ')
        styled(node.shortClassName, SpanStyle(color = tokens.ink))
        if (node.text.isNotBlank()) {
            styled(
                ":${node.text.replace('\n', ' ')}",
                SpanStyle(color = tokens.statusWarn)
            )
        }
        if (node.contentDesc.isNotBlank()) {
            styled(
                " {${node.contentDesc.replace('\n', ' ')}}",
                SpanStyle(color = tokens.statusOnline)
            )
        }
        if (query.isNotBlank() &&
            node.resourceId.contains(query, ignoreCase = true) &&
            node.shortResourceId.isNotBlank()
        ) {
            styled(" #${node.shortResourceId}", SpanStyle(color = tokens.accent))
        }
        append(' ')
        val boundsText = node.rawBounds.ifBlank { node.bounds.formatRaw() }
        styled(boundsText, SpanStyle(color = tokens.muted.copy(alpha = 0.8f)))

        if (query.isNotBlank()) {
            var searchFrom = 0
            while (searchFrom < plain.length) {
                val matchAt = plain.indexOf(query, searchFrom, ignoreCase = true)
                if (matchAt < 0) break
                addStyle(
                    style = SpanStyle(
                        color = tokens.accent,
                        background = tokens.accentSoft,
                        fontWeight = FontWeight.SemiBold
                    ),
                    start = matchAt,
                    end = matchAt + query.length
                )
                searchFrom = matchAt + query.length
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
