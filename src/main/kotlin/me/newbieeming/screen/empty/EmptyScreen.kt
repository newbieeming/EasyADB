package me.newbieeming.screen.empty

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhonelinkOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.android.ddmlib.IDevice
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.DeviceManager

@Composable
fun EmptyScreen() {
    val connections by DeviceManager.connections.collectAsState()
    val executable by DeviceManager.adbExecutablePath.collectAsState()
    val selectable = connections.any { it.state == IDevice.DeviceState.ONLINE }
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
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Outlined.PhonelinkOff, null, modifier = Modifier.size(40.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(16.dp))
        Text(
            uiString(title),
            style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            uiString(message),
            modifier = Modifier.widthIn(max = 420.dp), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (executable != null && !selectable) {
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(onClick = DeviceManager::refreshDevices) {
                Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(uiString("empty.device.refresh"))
            }
        }
    }
}
