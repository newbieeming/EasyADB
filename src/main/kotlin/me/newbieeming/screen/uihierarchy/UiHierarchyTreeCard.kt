package me.newbieeming.screen.uihierarchy

import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.UnfoldLess
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.component.TooltipIconButton
import me.newbieeming.component.uiString
import me.newbieeming.theme.LocalDesktopTokens

@Composable
internal fun UiHierarchyTreeCard(
    state: UiHierarchyUiState,
    viewModel: UiHierarchyViewModel,
    modifier: Modifier
) {
    val tokens = LocalDesktopTokens.current
    val tree = state.tree ?: return
    val listState = rememberLazyListState()
    val horizontalScrollState = rememberScrollState()
    var activityExpanded by remember(tree) { mutableStateOf(true) }
    val rows = remember(
        tree,
        state.activity,
        state.expandedNodeIds,
        state.expandedWindowIds,
        activityExpanded
    ) {
        buildHierarchyRows(state, tree, activityExpanded)
    }
    val matchSet = remember(state.matchIds) { state.matchIds.toSet() }
    val currentMatchNumber = if (state.matchIds.isEmpty()) 0 else state.currentMatchIndex + 1
    val windowCount = tree.windows.size.takeIf { it > 0 } ?: tree.roots.size.coerceAtLeast(1)
    val summaryText = if (state.searchQuery.isBlank()) {
        uiString("uihierarchy.tree.summary", windowCount, tree.allNodes.size)
    } else {
        uiString("uihierarchy.tree.match", currentMatchNumber, state.matchIds.size)
    }

    LaunchedEffect(state.scrollToNodeId, rows) {
        val nodeId = state.scrollToNodeId ?: return@LaunchedEffect
        if (state.activity.isNotBlank() && tree.windows.size <= 1 && !activityExpanded) {
            activityExpanded = true
        }
        val index = rows.indexOfFirst { it is HierarchyNodeRow && it.node.id == nodeId }
        if (index >= 0) {
            listState.animateScrollToItem(index)
            viewModel.consumeScrollRequest(nodeId)
        }
    }

    val estimatedContentWidth = remember(rows, state.searchQuery) {
        val maxWidth = rows.maxOfOrNull { row ->
            when (row) {
                is HierarchyActivityRow -> headerWidth(activityHeaderLabel(row.fullActivity))
                is HierarchyWindowRow -> headerWidth(windowHeaderLabel(row.window, row.rootPackage))
                is HierarchyNodeRow -> {
                    val lineText = buildNodeLineText(row.node, state.searchQuery)
                    row.visualDepth * 16 + 56 + treeTextWidth(lineText) +
                        if (row.node.clickable) 24 else 0
                }
            }
        } ?: 0
        maxWidth.dp
    }

    Box(modifier = modifier.background(tokens.card)) {
        Column(Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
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
                        text = uiString("uihierarchy.tree.title"),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.ink,
                        modifier = Modifier.weight(1f)
                    )
                    HierarchyPill(
                        text = summaryText,
                        accent = state.searchQuery.isNotBlank()
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CohesiveSearchBar(
                        value = state.searchQuery,
                        onValueChange = viewModel::updateSearchQuery,
                        onClear = viewModel::clearSearch,
                        placeholder = uiString("uihierarchy.search.placeholder"),
                        modifier = Modifier.weight(1f)
                    )
                    TooltipIconButton(
                        tooltip = uiString("uihierarchy.search.previous"),
                        onClick = { viewModel.jumpMatch(-1) },
                        enabled = state.matchIds.isNotEmpty(),
                        modifier = Modifier.size(34.dp),
                        icon = {
                            Icon(
                                Icons.Outlined.KeyboardArrowUp,
                                contentDescription = null,
                                tint = if (state.matchIds.isNotEmpty()) tokens.ink else tokens.muted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                    TooltipIconButton(
                        tooltip = uiString("uihierarchy.search.next"),
                        onClick = { viewModel.jumpMatch(1) },
                        enabled = state.matchIds.isNotEmpty(),
                        modifier = Modifier.size(34.dp),
                        icon = {
                            Icon(
                                Icons.Outlined.KeyboardArrowDown,
                                contentDescription = null,
                                tint = if (state.matchIds.isNotEmpty()) tokens.ink else tokens.muted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = tokens.rule)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val viewportWidth = (maxWidth - 10.dp).coerceAtLeast(240.dp)
                val treeWidth = maxOf(viewportWidth, estimatedContentWidth)
                if (rows.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            uiString("uihierarchy.tree.empty"),
                            fontSize = 13.sp,
                            color = tokens.muted
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(end = 10.dp, bottom = 10.dp)
                            .horizontalScroll(horizontalScrollState)
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.width(treeWidth).fillMaxHeight(),
                            contentPadding = PaddingValues(vertical = 6.dp)
                        ) {
                            items(rows, key = { it.key }) { row ->
                                when (row) {
                                    is HierarchyActivityRow -> HierarchyHeaderRow(
                                        label = activityHeaderLabel(row.fullActivity),
                                        expanded = row.expanded,
                                        onToggle = { activityExpanded = !activityExpanded }
                                    )
                                    is HierarchyWindowRow -> HierarchyHeaderRow(
                                        label = windowHeaderLabel(row.window, row.rootPackage),
                                        expanded = row.expanded,
                                        onToggle = { viewModel.toggleWindowExpand(row.window.id) }
                                    )
                                    is HierarchyNodeRow -> UiHierarchyTreeRow(
                                        node = row.node,
                                        visualDepth = row.visualDepth,
                                        selected = row.node.id == state.selectedNodeId,
                                        matched = row.node.id in matchSet,
                                        expanded = row.node.id in state.expandedNodeIds,
                                        query = state.searchQuery,
                                        onSelect = { viewModel.selectNode(row.node.id) },
                                        onToggle = { viewModel.toggleExpand(row.node.id) }
                                    )
                                }
                            }
                        }
                    }
                    VerticalScrollbar(
                        adapter = rememberScrollbarAdapter(listState),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .padding(top = 4.dp, bottom = 14.dp)
                    )
                    HorizontalScrollbar(
                        adapter = rememberScrollbarAdapter(horizontalScrollState),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(start = 6.dp, end = 14.dp, bottom = 2.dp)
                    )
                }
            }
            HorizontalDivider(thickness = 1.dp, color = tokens.rule)
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                UiHierarchyHoverIconButton(
                    tooltip = uiString("uihierarchy.tree.expandAll"),
                    onClick = {
                        activityExpanded = true
                        viewModel.expandAll()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.UnfoldMore,
                        contentDescription = null,
                        tint = tokens.muted,
                        modifier = Modifier.size(17.dp)
                    )
                }
                UiHierarchyHoverIconButton(
                    tooltip = uiString("uihierarchy.tree.collapseAll"),
                    onClick = {
                        activityExpanded = false
                        viewModel.collapseAll()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.UnfoldLess,
                        contentDescription = null,
                        tint = tokens.muted,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Box(Modifier.width(1.dp).height(14.dp).background(tokens.rule))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(start = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MyLocation,
                        contentDescription = null,
                        tint = tokens.statusOnline,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = uiString("uihierarchy.tree.clickable"),
                        fontSize = 11.5.sp,
                        color = tokens.muted
                    )
                }
                val selected = state.selectedNode
                val selectedLabel = when {
                    selected == null -> uiString("uihierarchy.tree.noSelection")
                    selected.hasValidBounds -> uiString(
                        "uihierarchy.tree.selectedSize",
                        selected.displayTitle,
                        selected.bounds.width,
                        selected.bounds.height
                    )
                    else -> uiString("uihierarchy.tree.selected", selected.displayTitle)
                }
                Text(
                    text = selectedLabel,
                    fontSize = 11.5.sp,
                    color = tokens.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private fun activityHeaderLabel(fullActivity: String): String {
    val component = fullActivity.substringAfterLast('/')
    if (!component.startsWith(".")) return component.ifBlank { fullActivity }
    val packageName = fullActivity.substringBefore('/')
        .takeUnless { it == fullActivity }
        .orEmpty()
    return packageName + component
}

private fun windowHeaderLabel(window: UiHierarchyWindow, rootPackage: String): String {
    val title = window.title.ifBlank { rootPackage }.ifBlank { "#${window.id}" }
    return uiString("uihierarchy.tree.window", "$title ${window.bounds.formatRaw()} · ${window.source}")
}

private fun headerWidth(label: String): Int = treeTextWidth(label) + 40

private fun treeTextWidth(text: String): Int =
    text.sumOf { if (it.code > 127) 14 else 9 }
