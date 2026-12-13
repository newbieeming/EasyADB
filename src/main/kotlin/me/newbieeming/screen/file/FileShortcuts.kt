package me.newbieeming.screen.file

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.unit.dp
import me.newbieeming.component.uiString
import org.jetbrains.skiko.hostOs

internal class FileKeyboard {
    var preview: ((KeyEvent) -> Boolean)? = null
    var unhandled: ((KeyEvent) -> Boolean)? = null
}

internal fun KeyEvent.hasFileShortcutModifier(): Boolean = if (hostOs.isMacOS) isMetaPressed else isCtrlPressed

internal fun fileShortcut(key: String): String = if (hostOs.isMacOS) "⌘$key" else "Ctrl+$key"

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
    val shortcuts = listOf(
        "file.editPath" to fileShortcut("L"),
        "file.search" to fileShortcut("F"),
        "file.refresh" to (fileShortcut("R") + " / F5"),
        "file.copyDirectoryPath" to fileShortcut("C"),
        "file.jumpToClipboard" to fileShortcut("V"),
        "file.selectAll" to fileShortcut("A"),
        "file.shortcut.escape" to "Esc",
        "file.shortcut.backspace" to "Backspace"
    )
    Surface(
        modifier.widthIn(max = 360.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 4.dp
    ) {
        Column(
            Modifier.width(IntrinsicSize.Max).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(uiString("file.shortcuts"), style = MaterialTheme.typography.titleSmall)
            HorizontalDivider()
            for ((label, shortcut) in shortcuts) {
                Row(
                    Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Text(uiString(label), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text(shortcut, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
