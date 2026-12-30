package me.newbieeming.screen.file

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.isCtrlPressed as isPointerCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed as isPointerMetaPressed
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.component.uiString
import me.newbieeming.theme.LocalDesktopTokens
import org.jetbrains.skiko.hostOs

private val SHORTCUT_GUIDE_MAX_WIDTH = 380.dp
private val SHORTCUT_GUIDE_PADDING = 16.dp
private val SHORTCUT_GUIDE_ROW_GAP = 8.dp
private val SHORTCUT_GUIDE_COL_GAP = 20.dp
private val SHORTCUT_GUIDE_BORDER_WIDTH = 1.dp
private val SHORTCUT_GUIDE_SHADOW_ELEVATION = 4.dp

class FileKeyboard {
    var preview: ((KeyEvent) -> Boolean)? = null
    var unhandled: ((KeyEvent) -> Boolean)? = null
}

internal fun KeyEvent.hasFileShortcutModifier(): Boolean =
    if (hostOs.isMacOS) isMetaPressed else isCtrlPressed

internal fun PointerKeyboardModifiers.hasFileShortcutModifier(): Boolean =
    if (hostOs.isMacOS) isPointerMetaPressed else isPointerCtrlPressed

internal fun fileShortcut(key: String): String =
    if (hostOs.isMacOS) "⌘$key" else "Ctrl+$key"

internal fun fileShortcutCombo(label: String): String =
    if (hostOs.isMacOS) "⌘+$label" else "Ctrl+$label"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FileTooltip(
    label: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(modifier) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = { PlainTooltip { Text(label) } },
            state = rememberTooltipState(),
            content = content
        )
    }
}

@Composable
internal fun FileShortcutGuide(modifier: Modifier = Modifier) {
    val tokens = LocalDesktopTokens.current
    val clickLabel = uiString("file.shortcut.clickLabel")
    val arrowLabel = uiString("file.shortcut.arrowKeyLabel")
    val wheelLabel = uiString("file.shortcut.wheelLabel")
    val shortcuts = listOf(
        "file.editPath" to fileShortcut("L"),
        "file.search" to fileShortcut("F"),
        "file.refresh" to (fileShortcut("R") + " / F5"),
        "file.copyDirectoryPath" to fileShortcut("C"),
        "file.jumpToClipboard" to fileShortcut("V"),
        "file.selectAll" to fileShortcut("A"),
        "file.shortcut.toggleClick" to fileShortcutCombo(clickLabel),
        "file.shortcut.rangeSelect" to "Shift+$clickLabel / $arrowLabel",
        "file.shortcut.navigate" to arrowLabel,
        "file.shortcut.moveFocusOnly" to fileShortcutCombo(arrowLabel),
        "file.shortcut.open" to "Enter",
        "file.shortcut.preview" to "Space",
        "file.shortcut.toggleSpace" to fileShortcutCombo("Space"),
        "file.shortcut.gridZoom" to fileShortcutCombo(wheelLabel),
        "file.shortcut.gridZoomReset" to fileShortcutCombo("0"),
        "file.shortcut.escape" to "Esc",
        "file.shortcut.backspace" to "Backspace"
    )
    Surface(
        modifier = modifier.widthIn(max = SHORTCUT_GUIDE_MAX_WIDTH),
        shape = RoundedCornerShape(tokens.surfaceRadius),
        color = tokens.panel,
        border = BorderStroke(SHORTCUT_GUIDE_BORDER_WIDTH, tokens.rule),
        shadowElevation = SHORTCUT_GUIDE_SHADOW_ELEVATION
    ) {
        Column(
            modifier = Modifier
                .width(IntrinsicSize.Max)
                .verticalScroll(rememberScrollState())
                .padding(SHORTCUT_GUIDE_PADDING),
            verticalArrangement = Arrangement.spacedBy(SHORTCUT_GUIDE_ROW_GAP)
        ) {
            Text(
                text = uiString("file.shortcuts"),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = tokens.ink
            )
            HorizontalDivider(thickness = 1.dp, color = tokens.rule)
            for ((label, shortcut) in shortcuts) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SHORTCUT_GUIDE_COL_GAP)
                ) {
                    Text(
                        text = uiString(label),
                        modifier = Modifier.weight(1f),
                        fontSize = 12.sp,
                        color = tokens.ink
                    )
                    Text(
                        text = shortcut,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = tokens.muted
                    )
                }
            }
        }
    }
}
