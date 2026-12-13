package me.newbieeming.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import me.newbieeming.Config
import java.awt.Color as AwtColor
import java.awt.Cursor
import java.awt.Font
import java.awt.MouseInfo
import java.awt.SystemTray
import java.awt.Toolkit
import java.awt.TrayIcon
import java.awt.Window
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import javax.imageio.ImageIO
import javax.swing.BorderFactory
import javax.swing.JDialog
import javax.swing.JLabel
import javax.swing.JPopupMenu
import javax.swing.SwingUtilities
import javax.swing.event.PopupMenuEvent
import javax.swing.event.PopupMenuListener

@Composable
internal fun CloseConfirmDialog(
    onDismiss: () -> Unit,
    onConfirm: (behavior: Config.CloseBehavior, rememberChoice: Boolean) -> Unit
) {
    var selected by remember { mutableStateOf(Config.CloseBehavior.MinimizeToTray) }
    var rememberChoice by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val isExitSelected = selected == Config.CloseBehavior.Exit

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = colors.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = Modifier.widthIn(min = 380.dp, max = 460.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = if (isExitSelected) colors.errorContainer else colors.primaryContainer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.PowerSettingsNew,
                                contentDescription = null,
                                tint = if (isExitSelected) colors.onErrorContainer else colors.onPrimaryContainer
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = uiString("close.dialog.title"),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface
                        )
                        Text(
                            text = uiString("close.dialog.subtitle"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CloseOptionCard(
                        icon = Icons.Outlined.Remove,
                        title = uiString("close.dialog.minimize.title"),
                        description = uiString("close.dialog.minimize.desc"),
                        selected = !isExitSelected,
                        accentColor = colors.primary,
                        selectedContainer = colors.primaryContainer.copy(alpha = 0.45f),
                        onClick = { selected = Config.CloseBehavior.MinimizeToTray }
                    )
                    CloseOptionCard(
                        icon = Icons.AutoMirrored.Outlined.ExitToApp,
                        title = uiString("close.dialog.exit.title"),
                        description = uiString("close.dialog.exit.desc"),
                        selected = isExitSelected,
                        accentColor = colors.error,
                        selectedContainer = colors.errorContainer.copy(alpha = 0.45f),
                        onClick = { selected = Config.CloseBehavior.Exit }
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.small)
                        .clickable { rememberChoice = !rememberChoice }
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Checkbox(checked = rememberChoice, onCheckedChange = null)
                    Text(
                        text = uiString("close.dialog.remember"),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(uiString("button.cancel"))
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onConfirm(selected, rememberChoice) },
                        colors = if (isExitSelected) {
                            ButtonDefaults.buttonColors(
                                containerColor = colors.error,
                                contentColor = colors.onError
                            )
                        } else {
                            ButtonDefaults.buttonColors()
                        }
                    ) {
                        Text(
                            uiString(
                                if (isExitSelected) "close.dialog.exit.title" else "close.dialog.minimize.title"
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CloseOptionCard(
    icon: ImageVector,
    title: String,
    description: String,
    selected: Boolean,
    accentColor: Color,
    selectedContainer: Color,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) selectedContainer else colors.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) accentColor else colors.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) accentColor else colors.onSurfaceVariant
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurface
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            RadioButton(
                selected = selected,
                onClick = null,
                colors = RadioButtonDefaults.colors(selectedColor = accentColor)
            )
        }
    }
}

@Composable
internal fun SystemTrayEffect(
    enabled: Boolean,
    openLabel: String,
    exitLabel: String,
    onRestore: () -> Unit,
    onExit: () -> Unit
) {
    val currentRestore by rememberUpdatedState(onRestore)
    val currentExit by rememberUpdatedState(onExit)

    DisposableEffect(enabled, openLabel, exitLabel) {
        if (!enabled || !SystemTray.isSupported()) {
            return@DisposableEffect onDispose {}
        }
        val image = Thread.currentThread().contextClassLoader
            .getResourceAsStream("icon/android.png")
            ?.use(ImageIO::read)
            ?: return@DisposableEffect onDispose {}

        val popupInvoker = JDialog().apply {
            isUndecorated = true
            isAlwaysOnTop = true
            type = Window.Type.UTILITY
            setSize(1, 1)
        }

        val popup = JPopupMenu().apply {
            background = AwtColor.WHITE
            border = BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(AwtColor(0xDC, 0xDF, 0xE6), 1),
                BorderFactory.createEmptyBorder(4, 0, 4, 0)
            )
            add(createTrayMenuItem(openLabel) {
                popupInvoker.isVisible = false
                currentRestore()
            })
            addSeparator()
            add(createTrayMenuItem(exitLabel) {
                popupInvoker.isVisible = false
                currentExit()
            })
            addPopupMenuListener(object : PopupMenuListener {
                override fun popupMenuWillBecomeVisible(e: PopupMenuEvent?) = Unit
                override fun popupMenuWillBecomeInvisible(e: PopupMenuEvent?) {
                    popupInvoker.isVisible = false
                }
                override fun popupMenuCanceled(e: PopupMenuEvent?) {
                    popupInvoker.isVisible = false
                }
            })
        }

        val trayIcon = TrayIcon(image, "EasyADB", null).apply {
            isImageAutoSize = true
            addActionListener { SwingUtilities.invokeLater { currentRestore() } }
            addMouseListener(object : MouseAdapter() {
                override fun mousePressed(e: MouseEvent) = handleMouse(e)
                override fun mouseReleased(e: MouseEvent) = handleMouse(e)
                override fun mouseClicked(e: MouseEvent) {
                    if (SwingUtilities.isLeftMouseButton(e) && e.clickCount == 1) {
                        SwingUtilities.invokeLater { currentRestore() }
                    }
                }

                private fun handleMouse(e: MouseEvent) {
                    if (e.isPopupTrigger) {
                        SwingUtilities.invokeLater {
                            val pointer = MouseInfo.getPointerInfo()?.location
                            val screenX = pointer?.x ?: e.xOnScreen
                            val screenY = pointer?.y ?: e.yOnScreen
                            val gc = popupInvoker.graphicsConfiguration
                            val bounds = gc.bounds
                            val insets = Toolkit.getDefaultToolkit().getScreenInsets(gc)
                            val pref = popup.preferredSize
                            val minX = bounds.x + insets.left
                            val maxX = (bounds.x + bounds.width - insets.right - pref.width).coerceAtLeast(minX)
                            val minY = bounds.y + insets.top
                            val maxY = bounds.y + bounds.height - insets.bottom
                            val x = screenX.coerceIn(minX, maxX)
                            val y = if (screenY + pref.height > maxY) {
                                (screenY - pref.height).coerceAtLeast(minY)
                            } else {
                                screenY.coerceAtLeast(minY)
                            }
                            popupInvoker.setLocation(x, y)
                            popupInvoker.isVisible = true
                            popup.show(popupInvoker, 0, 0)
                        }
                    }
                }
            })
        }

        val tray = SystemTray.getSystemTray()
        runCatching { tray.add(trayIcon) }

        onDispose {
            runCatching { tray.remove(trayIcon) }
            runCatching { popupInvoker.dispose() }
        }
    }
}

private fun createTrayMenuItem(text: String, onClick: () -> Unit): JLabel =
    JLabel(text).apply {
        isOpaque = true
        background = AwtColor.WHITE
        foreground = AwtColor(0x1F, 0x1F, 0x1F)
        font = Font(Font.DIALOG, Font.PLAIN, 13)
        border = BorderFactory.createEmptyBorder(7, 14, 7, 18)
        cursor = Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        addMouseListener(object : MouseAdapter() {
            override fun mouseEntered(e: MouseEvent) {
                background = AwtColor(0xEE, 0xF1, 0xF6)
            }

            override fun mouseExited(e: MouseEvent) {
                background = AwtColor.WHITE
            }

            override fun mouseReleased(e: MouseEvent) {
                if (SwingUtilities.isLeftMouseButton(e) && contains(e.point)) {
                    onClick()
                }
            }
        })
    }
