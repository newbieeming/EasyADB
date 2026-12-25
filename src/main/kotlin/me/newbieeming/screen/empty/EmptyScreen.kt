package me.newbieeming.screen.empty

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhonelinkOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.ddmlib.IDevice
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.theme.LocalDesktopTokens
import me.newbieeming.theme.ui.ThemeBackdropLayer
import me.newbieeming.theme.ui.ThemeBackdropPlacement

@Composable
fun EmptyScreen(onOpenSettings: (() -> Unit)? = null) {
    val tokens = LocalDesktopTokens.current
    val connections by DeviceManager.connections.collectAsState()
    val executable by DeviceManager.adbExecutablePath.collectAsState()
    val onlineConnections = connections.filter { it.state == IDevice.DeviceState.ONLINE && !it.disconnecting }
    val selectable = onlineConnections.isNotEmpty()
    val unauthorized = connections.any { it.state == IDevice.DeviceState.UNAUTHORIZED }
    val title = when {
        executable == null -> "settings.adb.notFound"
        selectable -> "device.select"
        unauthorized -> "device.unauthorized"
        else -> "empty.device.title"
    }
    val message = when {
        executable == null -> "empty.adb.description"
        selectable -> "device.detachedHint"
        unauthorized -> "device.authorizeHint"
        else -> "empty.device.description"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.canvas)
    ) {
        ThemeBackdropLayer(
            tokens = tokens,
            placement = ThemeBackdropPlacement.Full,
            modifier = Modifier.fillMaxSize()
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                shape = RoundedCornerShape(tokens.surfaceRadius + 2.dp),
                color = tokens.panel,
                border = BorderStroke(1.dp, tokens.rule),
                modifier = Modifier.size(56.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.PhonelinkOff,
                        contentDescription = null,
                        modifier = Modifier.size(26.dp),
                        tint = tokens.muted
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = uiString(title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = tokens.ink,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = uiString(message),
                modifier = Modifier.widthIn(max = 440.dp),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.muted
            )

            if (executable == null && onOpenSettings != null) {
                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = onOpenSettings,
                    shape = RoundedCornerShape(tokens.controlRadius),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = tokens.accent,
                        contentColor = tokens.onAccent
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier.height(34.dp).pointerHoverIcon(PointerIcon.Hand)
                ) {
                    Icon(Icons.Outlined.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(uiString("empty.openSettings"), fontSize = 13.sp)
                }
            } else if (selectable) {
                Spacer(Modifier.height(18.dp))
                FlowRow(
                    modifier = Modifier.widthIn(max = 520.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    onlineConnections.forEach { conn ->
                        val label = conn.name.ifBlank { conn.serial }
                        val showSerial = conn.name.isNotBlank() && conn.name != conn.serial
                        Surface(
                            onClick = { DeviceManager.changeDevice(conn.device) },
                            shape = RoundedCornerShape(tokens.controlRadius),
                            color = tokens.card,
                            border = BorderStroke(1.dp, tokens.rule),
                            modifier = Modifier.height(32.dp).pointerHoverIcon(PointerIcon.Hand)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(Modifier.size(7.dp).background(tokens.statusOnline, CircleShape))
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = tokens.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (showSerial) {
                                    Text(
                                        text = conn.serial,
                                        fontSize = 11.sp,
                                        color = tokens.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (executable != null) {
                Spacer(Modifier.height(18.dp))
                OutlinedButton(
                    onClick = DeviceManager::refreshDevices,
                    shape = RoundedCornerShape(tokens.controlRadius),
                    border = BorderStroke(1.dp, tokens.rule),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = tokens.card,
                        contentColor = tokens.ink
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    modifier = Modifier.height(34.dp).pointerHoverIcon(PointerIcon.Hand)
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = tokens.muted)
                    Spacer(Modifier.width(8.dp))
                    Text(uiString("empty.device.refresh"), fontSize = 13.sp)
                }
            }
        }
    }
}
