package me.newbieeming.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Phonelink
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.ddmlib.WirelessCandidate
import java.security.SecureRandom

private enum class WirelessTab(val titleKey: String) {
    QrCode("wireless.tab.qr"),
    PairingCode("wireless.tab.pair"),
    DirectIp("wireless.tab.connect")
}

private val qrRandom = SecureRandom()
private const val QR_ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"

private fun randomQrToken(length: Int): String =
    buildString(length) { repeat(length) { append(QR_ALPHABET[qrRandom.nextInt(QR_ALPHABET.length)]) } }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WirelessAdbDialog(onDismiss: () -> Unit) {
    var selectedTab by remember { mutableStateOf(WirelessTab.DirectIp) }
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme

    Dialog(onDismissRequest = onDismiss) {
        ProvideFocusDismissRoot {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = colors.surfaceContainerHigh,
                tonalElevation = 6.dp,
                modifier = Modifier.widthIn(min = 420.dp, max = 500.dp)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Wifi,
                            contentDescription = null,
                            tint = colors.onSurface
                        )
                        Text(
                            text = uiString("wireless.dialog.title"),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    PrimaryTabRow(
                        selectedTabIndex = selectedTab.ordinal,
                        containerColor = Color.Transparent
                    ) {
                        WirelessTab.entries.forEach { tab ->
                            Tab(
                                selected = selectedTab == tab,
                                onClick = {
                                    selectedTab = tab
                                    feedback = null
                                },
                                text = { Text(uiString(tab.titleKey), maxLines = 1) }
                            )
                        }
                    }

                    when (selectedTab) {
                        WirelessTab.QrCode -> QrPairingTab(
                            onFeedback = { isError, message -> feedback = isError to message }
                        )
                        WirelessTab.PairingCode -> PairingCodeTab(
                            busy = busy,
                            onPair = { address, code ->
                                scope.launch {
                                    busy = true
                                    feedback = null
                                    try {
                                        val (pairOut, connected) = DeviceManager.pairWireless(address, code)
                                        feedback = false to if (connected != null) {
                                            uiString("wireless.pair.successConnected", connected)
                                        } else {
                                            uiString("wireless.pair.success", pairOut)
                                        }
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        feedback = true to (e.message ?: e.javaClass.simpleName)
                                    } finally {
                                        busy = false
                                    }
                                }
                            }
                        )
                        WirelessTab.DirectIp -> DirectConnectTab(
                            busy = busy,
                            onConnect = { address ->
                                scope.launch {
                                    busy = true
                                    feedback = null
                                    try {
                                        val output = DeviceManager.connectWireless(address)
                                        feedback = false to uiString("wireless.connect.success", output)
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        feedback = true to (e.message ?: e.javaClass.simpleName)
                                    } finally {
                                        busy = false
                                    }
                                }
                            }
                        )
                    }

                    feedback?.let { (isError, message) ->
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = if (isError) colors.errorContainer else colors.primaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isError) colors.onErrorContainer else colors.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text(uiString("action.close"))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QrPairingTab(onFeedback: (Boolean, String) -> Unit) {
    var seed by remember { mutableStateOf(0) }
    val serviceName = remember(seed) { "ADB_WIFI_${randomQrToken(10)}" }
    val password = remember(seed) { randomQrToken(8) }
    val payload = remember(serviceName, password) { "WIFI:T:ADB;S:$serviceName;P:$password;;" }
    var statusText by remember(seed) { mutableStateOf(uiString("wireless.qr.waiting")) }

    LaunchedEffect(seed) {
        val attempted = mutableSetOf<String>()
        while (true) {
            delay(1500)
            val pairing = DeviceManager.mdnsServices()
                .firstOrNull { it.serviceType.contains("_adb-tls-pairing") && it.address !in attempted }
            if (pairing != null) {
                attempted.add(pairing.address)
                statusText = uiString("wireless.qr.pairing", pairing.address)
                try {
                    val (pairOut, connected) = DeviceManager.pairWireless(pairing.address, password)
                    if (connected != null) {
                        onFeedback(false, uiString("wireless.pair.successConnected", connected))
                    } else {
                        statusText = uiString("wireless.qr.paired")
                        onFeedback(false, uiString("wireless.pair.success", pairOut))
                    }
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    onFeedback(true, e.message ?: e.javaClass.simpleName)
                }
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = uiString("wireless.qr.hint"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth()
        )
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = Color.White,
            tonalElevation = 1.dp
        ) {
            QrCodeMatrix(payload, Modifier.size(168.dp).padding(12.dp))
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { seed++ }) {
                Icon(Icons.Outlined.Refresh, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(uiString("wireless.qr.refresh"))
            }
        }
    }
}

@Composable
private fun QrCodeMatrix(content: String, modifier: Modifier) {
    val matrix = remember(content) {
        QRCodeWriter().encode(
            content,
            BarcodeFormat.QR_CODE,
            0,
            0,
            mapOf(
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 0
            )
        )
    }
    Canvas(modifier) {
        val cellWidth = size.width / matrix.width
        val cellHeight = size.height / matrix.height
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (matrix[x, y]) {
                    drawRect(
                        color = Color.Black,
                        topLeft = Offset(x * cellWidth, y * cellHeight),
                        size = Size(cellWidth + 0.5f, cellHeight + 0.5f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PairingCodeTab(busy: Boolean, onPair: (String, String) -> Unit) {
    var address by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    val canSubmit = !busy && address.isNotBlank() && code.isNotBlank()

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = uiString("wireless.pair.hint"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        DesktopTextInput(
            value = address,
            onValueChange = { address = it },
            placeholder = uiString("wireless.pair.address"),
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next)
        )
        DesktopTextInput(
            value = code,
            onValueChange = { code = it },
            placeholder = uiString("wireless.pair.code"),
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (canSubmit) onPair(address, code) })
        )
        Button(
            onClick = { onPair(address, code) },
            enabled = canSubmit,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().height(44.dp)
        ) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Text(uiString("wireless.pair.action"))
            }
        }
    }
}

@Composable
private fun DirectConnectTab(busy: Boolean, onConnect: (String) -> Unit) {
    var address by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    var hasScanned by remember { mutableStateOf(false) }
    var candidates by remember { mutableStateOf<List<WirelessCandidate>>(emptyList()) }
    var scanTrigger by remember { mutableStateOf(0) }
    val canSubmit = !busy && address.isNotBlank()
    val colors = MaterialTheme.colorScheme

    LaunchedEffect(scanTrigger) {
        scanning = true
        try {
            candidates = DeviceManager.scanWirelessCandidates()
            hasScanned = true
        } finally {
            scanning = false
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = uiString("wireless.connect.hint"),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = { scanTrigger++ },
                enabled = !scanning && !busy
            ) {
                if (scanning) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Outlined.Search, null, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(4.dp))
                Text(uiString("wireless.connect.scan"))
            }
        }

        if (scanning && candidates.isEmpty()) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = colors.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(
                        text = uiString("wireless.connect.scanning"),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        } else if (candidates.isNotEmpty()) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = colors.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.heightIn(max = 156.dp).verticalScroll(rememberScrollState())
                ) {
                    candidates.forEachIndexed { index, candidate ->
                        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 12.dp))
                        val tag = if (candidate.viaMdns) "mDNS" else "TCP 5555"
                        val desc = if (candidate.label != candidate.address && candidate.label.isNotBlank()) {
                            "${candidate.label} · $tag"
                        } else {
                            tag
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Outlined.Phonelink, null, tint = colors.onSurfaceVariant, modifier = Modifier.size(20.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(candidate.address, style = MaterialTheme.typography.bodyMedium)
                                Text(desc, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                            FilledTonalButton(
                                onClick = {
                                    address = candidate.address
                                    onConnect(candidate.address)
                                },
                                enabled = !busy,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Text(uiString("wireless.connect.use"))
                            }
                        }
                    }
                }
            }
        } else if (hasScanned) {
            Text(
                text = uiString("wireless.connect.scanEmpty"),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }

        DesktopTextInput(
            value = address,
            onValueChange = { address = it },
            placeholder = uiString("wireless.connect.address"),
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { if (canSubmit) onConnect(address) })
        )
        Button(
            onClick = { onConnect(address) },
            enabled = canSubmit,
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth().height(44.dp)
        ) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                Text(uiString("wireless.connect.action"))
            }
        }
    }
}
