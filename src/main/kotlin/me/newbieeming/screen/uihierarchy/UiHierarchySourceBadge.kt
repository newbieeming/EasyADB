package me.newbieeming.screen.uihierarchy

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.component.DesktopTooltip
import me.newbieeming.component.uiString
import me.newbieeming.theme.LocalDesktopTokens

internal enum class UiHierarchySourceKind {
    DumpsysOnly,
    Mixed,
    Enhanced,
    Regular
}

// 来源按窗口与节点实际记录的 source 汇总，dumpsys 补偿存在时优先标识为混合采集。
internal fun detectUiHierarchySourceKind(tree: UiHierarchyTree): UiHierarchySourceKind {
    val sources = uiHierarchySources(tree)
    val hasDumpsys = sources.any(::isDumpsysSource)
    val hasEnhanced = sources.any(::isEnhancedSource)
    return when {
        sources.isNotEmpty() && sources.all(::isDumpsysSource) -> UiHierarchySourceKind.DumpsysOnly
        hasDumpsys -> UiHierarchySourceKind.Mixed
        hasEnhanced -> UiHierarchySourceKind.Enhanced
        else -> UiHierarchySourceKind.Regular
    }
}

private fun uiHierarchySources(tree: UiHierarchyTree): List<String> =
    (tree.windows.map(UiHierarchyWindow::source) + tree.allNodes.map(UiHierarchyNode::source))
        .map(String::trim)
        .filter(String::isNotEmpty)
        .distinct()

private fun isDumpsysSource(source: String): Boolean = source.contains("dumpsys", ignoreCase = true)

private fun isEnhancedSource(source: String): Boolean =
    source.equals("ViewDebug", ignoreCase = true) ||
        source.equals("WindowManager", ignoreCase = true)

@Composable
internal fun UiHierarchySourceBadge(
    tree: UiHierarchyTree,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDesktopTokens.current
    val kind = detectUiHierarchySourceKind(tree)
    val sources = uiHierarchySources(tree)
    val presentation = when (kind) {
        UiHierarchySourceKind.DumpsysOnly -> SourcePresentation(
            label = uiString("uihierarchy.source.dumpsys"),
            tooltip = uiString("uihierarchy.source.dumpsys.tooltip"),
            background = tokens.statusWarnSoft,
            foreground = tokens.statusWarn,
            border = tokens.statusWarn.copy(alpha = 0.45f),
            icon = Icons.Outlined.Info
        )
        UiHierarchySourceKind.Mixed -> SourcePresentation(
            label = uiString("uihierarchy.source.mixed"),
            tooltip = uiString("uihierarchy.source.mixed.tooltip"),
            background = tokens.statusWarnSoft,
            foreground = tokens.statusWarn,
            border = tokens.statusWarn.copy(alpha = 0.55f),
            icon = Icons.Outlined.Info
        )
        UiHierarchySourceKind.Enhanced -> SourcePresentation(
            label = uiString("uihierarchy.source.enhanced"),
            tooltip = uiString("uihierarchy.source.enhanced.tooltip"),
            background = tokens.accentSoft,
            foreground = tokens.accent,
            border = tokens.accent.copy(alpha = 0.45f),
            icon = Icons.Outlined.Tune
        )
        UiHierarchySourceKind.Regular -> {
            val label = sources.joinToString(" / ").ifBlank { "UiAutomation" }
            SourcePresentation(
                label = label,
                tooltip = label,
                background = tokens.controlFill,
                foreground = tokens.muted,
                border = tokens.rule,
                icon = null
            )
        }
    }

    DesktopTooltip(text = presentation.tooltip, modifier = modifier) {
        Surface(
            shape = RoundedCornerShape(tokens.controlRadius),
            color = presentation.background,
            border = BorderStroke(1.dp, presentation.border)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                presentation.icon?.let { icon ->
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = presentation.foreground,
                        modifier = Modifier.size(13.dp)
                    )
                }
                Text(
                    text = presentation.label,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = presentation.foreground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private data class SourcePresentation(
    val label: String,
    val tooltip: String,
    val background: Color,
    val foreground: Color,
    val border: Color,
    val icon: ImageVector?
)
