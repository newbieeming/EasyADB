package me.newbieeming.ddmlib

import com.android.ddmlib.AndroidDebugBridge
import com.android.ddmlib.IDevice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.io.DataInputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds

enum class AdbServerConnection {
    CONNECTING, READY, DISCONNECTED
}

data class AdbServerStatus(
    val connection: AdbServerConnection,
    val port: Int,
    val onlineDeviceCount: Int
)

object DeviceManager {
    private const val TAG = "DeviceManager"
    private const val SERVER_STATUS_INTERVAL_MS = 1_000L
    private const val BACKGROUND_SERVER_STATUS_INTERVAL_MS = 5_000L
    private val _windowActive = MutableStateFlow(true)
    private val _adbExecutablePath = MutableStateFlow<String?>(null)
    val adbExecutablePath = _adbExecutablePath.asStateFlow()
    private val coroutineScope =
        CoroutineScope(Dispatchers.IO + SupervisorJob() + CoroutineName(TAG))

    fun setWindowActive(active: Boolean) {
        _windowActive.value = active
    }

    @Volatile
    private var initializingAdb = false
    private val connectingStatus
        get() = AdbServerStatus(AdbServerConnection.CONNECTING, configuredAdbPort(), onlineDeviceCount = 0)

    val adbServerStatus = flow {
        // DDMLib's device listeners may stay quiet when the service connects with no devices.
        while (true) {
            val active = _windowActive.value
            val intervalMs = if (active) SERVER_STATUS_INTERVAL_MS else BACKGROUND_SERVER_STATUS_INTERVAL_MS
            if (initializingAdb) {
                emit(connectingStatus)
                withTimeoutOrNull(intervalMs) { _windowActive.first { it != active } }
                continue
            }
            val bridge = AndroidDebugBridge.getBridge()
            val connected = bridge?.isConnected == true
            val onlineCount = if (connected) {
                bridge?.devices?.count { it.state == IDevice.DeviceState.ONLINE } ?: 0
            } else 0
            val port = if (connected) AndroidDebugBridge.getSocketAddress().port else configuredAdbPort()
            if (!initializingAdb && AndroidDebugBridge.getBridge() === bridge) {
                val connection = if (connected) AdbServerConnection.READY else AdbServerConnection.DISCONNECTED
                emit(AdbServerStatus(connection, port, onlineCount))
            }
            withTimeoutOrNull(intervalMs) { _windowActive.first { it != active } }
        }
    }.stateIn(
        coroutineScope,
        SharingStarted.WhileSubscribed(replayExpirationMillis = 0),
        connectingStatus
    )

    private var refreshDevicesJob: Job? = null
    private val selectionLock = Any()
    private val selection = DeviceSelection()
    private val _devices = MutableStateFlow<Set<IDevice>>(emptySet())
    private val _connections = MutableStateFlow<List<DeviceConnection>>(emptyList())
    val connections = _connections.asStateFlow()

    private val _device = MutableStateFlow<IDevice?>(null)
    val device = _device.asStateFlow()

    /**
     * 当前链接的设备列表
     */
    val devices = _devices.asStateFlow()

    private val listener = object :
        AndroidDebugBridge.IDeviceChangeListener {
        override fun deviceConnected(device: IDevice?) {
            Log.d(TAG, "deviceConnected device.name: ${device?.name}")
            refreshDevices()
        }

        override fun deviceDisconnected(device: IDevice?) {
            Log.d(TAG, "deviceDisconnected device.name: ${device?.name}")
            refreshDevices()
        }

        override fun deviceChanged(
            device: IDevice?,
            changeMask: Int
        ) {
            Log.d(TAG, "deviceChanged device.name: ${device?.name},changeMask: $changeMask")
            refreshDevices()
        }
    }

    /**
     * 初始化/切换 adb执行环境
     * @param path adb 路径
     */
    @Synchronized
    fun initialize(path: String?, cachedSystemPath: String? = null): Boolean {
        val safePath = path.orEmpty().trim().removeSurrounding("\"")
        val executablePath = AdbPathResolver.resolveConfiguredAdb(safePath, cachedSystemPath)
        if (executablePath != null && executablePath == _adbExecutablePath.value && AndroidDebugBridge.getBridge() != null) {
            return true
        }
        initializingAdb = true
        try {
            AndroidDebugBridge.terminate()
            synchronized(selectionLock) {
                refreshDevicesJob?.cancel()
                selection.update(emptyList())
                publishSelection()
            }
            _adbExecutablePath.value = executablePath
            if (executablePath == null) return false

            AndroidDebugBridge.addDeviceChangeListener(listener)
            AndroidDebugBridge.init(false)
            val bridge = AndroidDebugBridge.createBridge(
                executablePath,
                true,
                5000L,
                TimeUnit.MILLISECONDS
            )
            refreshDevices()
            return bridge != null
        } catch (e: IllegalArgumentException) {
            Log.e(
                TAG,
                "Failed to initialize adb bridge. configuredPath=$safePath, executablePath=$executablePath",
                e
            )
            synchronized(selectionLock) {
                selection.update(emptyList())
                publishSelection()
            }
            return false
        } finally {
            initializingAdb = false
        }
    }

    /**
     * 刷新设备
     */
    fun refreshDevices(): Unit = synchronized(selectionLock) {
        refreshDevicesJob?.cancel()
        refreshDevicesJob = coroutineScope.launch {
            val bridge = AndroidDebugBridge.getBridge()
            Log.d(TAG, "isConnected = ${bridge?.isConnected},size = ${bridge?.devices?.size}")
            val connections = if (bridge?.isConnected == true) {
                bridge.devices.map {
                    DeviceConnection(it, it.name.removeSuffix("-${it.serialNumber}"), it.state)
                }
            } else emptyList()
            synchronized(selectionLock) {
                ensureActive()
                if (AndroidDebugBridge.getBridge() === bridge) {
                    selection.update(connections)
                    publishSelection()
                }
            }
        }
    }

    /**
     * 更新选中设备，即需要执行对应命令的设备
     * @param iDevice 设备
     */
    fun changeDevice(iDevice: IDevice) = synchronized(selectionLock) {
        selection.select(iDevice)
        publishSelection()
    }

    suspend fun disconnectDevice(iDevice: IDevice) {
        val executable = adbExecutablePath.value ?: return
        val connection = synchronized(selectionLock) {
            val disconnected = selection.detach(iDevice) ?: return
            publishSelection()
            disconnected
        }
        if (connection.wireless) {
            var disconnected = false
            try {
                AdbTransfer.disconnect(executable, connection.serial)
                disconnected = true
            } finally {
                synchronized(selectionLock) {
                    selection.finishWirelessDisconnect(connection.serial, disconnected)
                    publishSelection()
                    refreshDevices()
                }
            }
        }
    }

    suspend fun connectWireless(address: String): String {
        val executable = adbExecutablePath.value ?: throw java.io.IOException("ADB is not initialized")
        val response = AdbTransfer.connect(executable, address)
        refreshDevices()
        return response
    }

    suspend fun pairWireless(address: String, code: String): Pair<String, String?> {
        val executable = adbExecutablePath.value ?: throw java.io.IOException("ADB is not initialized")
        val pairResponse = AdbTransfer.pair(executable, address, code)
        val host = address.trim().substringBeforeLast(':')
        val connectService = AdbTransfer.mdnsServices(executable)
            .firstOrNull { it.serviceType.contains("_adb-tls-connect") && it.address.substringBeforeLast(':') == host }
        val connected = if (connectService != null) {
            runCatching {
                AdbTransfer.connect(executable, connectService.address)
                refreshDevices()
                connectService.address
            }.getOrNull()
        } else {
            null
        }
        return pairResponse to connected
    }

    suspend fun mdnsServices(): List<AdbMdnsService> {
        val executable = adbExecutablePath.value ?: return emptyList()
        return AdbTransfer.mdnsServices(executable)
    }

    suspend fun scanWirelessCandidates(): List<WirelessCandidate> = coroutineScope {
        val executable = adbExecutablePath.value
        val mdnsDeferred = async(Dispatchers.IO) {
            if (executable == null) emptyList()
            else AdbTransfer.mdnsServices(executable)
                .filter { it.serviceType.contains("_adb-tls-connect") || it.serviceType.contains("_adb._tcp") }
                .map { WirelessCandidate(it.address, it.instance, viaMdns = true) }
        }
        val tcpDeferred = async(Dispatchers.IO) { scanLanPort5555() }
        (mdnsDeferred.await() + tcpDeferred.await()).distinctBy { it.address }
    }

    private suspend fun scanLanPort5555(): List<WirelessCandidate> = coroutineScope {
        val localIps = runCatching {
            NetworkInterface.getNetworkInterfaces().asSequence()
                .filter { it.isUp && !it.isLoopback && !it.isPointToPoint }
                .flatMap { it.inetAddresses.asSequence() }
                .filterIsInstance<Inet4Address>()
                .filter { it.isSiteLocalAddress && !it.isLoopbackAddress }
                .map { it.hostAddress }
                .distinct()
                .take(3)
                .toList()
        }.getOrDefault(emptyList())

        val targets = localIps.flatMap { localIp ->
            val prefix = localIp.substringBeforeLast('.')
            val selfLast = localIp.substringAfterLast('.').toIntOrNull()
            (1..254).filter { it != selfLast }.map { "$prefix.$it" }
        }.distinct()

        val semaphore = Semaphore(48)
        targets.map { ip ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    runCatching {
                        runInterruptible(Dispatchers.IO) {
                            probeAdbPort(ip, 5555)
                        }
                    }.onFailure { if (it is CancellationException) throw it }.getOrNull()
                }
            }
        }.awaitAll().filterNotNull()
    }

    private fun publishSelection() {
        _device.value = selection.current
        _connections.value = selection.connections
        _devices.value = selection.available
    }
}

data class WirelessCandidate(
    val address: String,
    val label: String,
    val viaMdns: Boolean
)

private const val ADB_CMD_CNXN = 0x4e584e43
private const val ADB_CMD_AUTH = 0x48545541
private const val ADB_VERSION = 0x01000000
private const val ADB_MAX_DATA = 4096

internal fun buildAdbCnxnPacket(): ByteArray {
    val payload = "host::\u0000".toByteArray(Charsets.UTF_8)
    val crc = payload.sumOf { it.toInt() and 0xFF }
    return ByteBuffer.allocate(24 + payload.size).order(ByteOrder.LITTLE_ENDIAN).apply {
        putInt(ADB_CMD_CNXN)
        putInt(ADB_VERSION)
        putInt(ADB_MAX_DATA)
        putInt(payload.size)
        putInt(crc)
        putInt(ADB_CMD_CNXN xor -1)
        put(payload)
    }.array()
}

internal fun parseAdbModelFromCnxnPayload(payload: String): String? =
    payload.substringAfter("ro.product.model=", "")
        .substringBefore(';')
        .trim()
        .takeIf { it.isNotEmpty() }

private fun probeAdbPort(ip: String, port: Int): WirelessCandidate? {
    Socket().use { socket ->
        socket.connect(InetSocketAddress(ip, port), 250)
        socket.soTimeout = 350
        socket.getOutputStream().write(buildAdbCnxnPacket())
        socket.getOutputStream().flush()
        val header = ByteArray(24)
        DataInputStream(socket.getInputStream()).readFully(header)
        val buf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val cmd = buf.getInt()
        buf.getInt() // arg0
        buf.getInt() // arg1
        val dataLen = buf.getInt()
        buf.getInt() // crc
        val magic = buf.getInt()
        if ((cmd != ADB_CMD_CNXN && cmd != ADB_CMD_AUTH) || magic != (cmd xor -1)) {
            return null
        }
        val model = if (cmd == ADB_CMD_CNXN && dataLen in 1..4096) {
            val data = ByteArray(dataLen)
            DataInputStream(socket.getInputStream()).readFully(data)
            parseAdbModelFromCnxnPayload(String(data, Charsets.UTF_8))
        } else {
            null
        }
        return WirelessCandidate("$ip:$port", model ?: ip, viaMdns = false)
    }
}

private fun configuredAdbPort(): Int {
    val key = "ANDROID_ADB_SERVER_PORT"
    val property = runCatching { Integer.getInteger(key) }.getOrNull()
    val environment = runCatching { System.getenv(key)?.let(Integer::decode) }.getOrNull()
    return listOfNotNull(property, environment).firstOrNull { it in 1..65535 }
        ?: AndroidDebugBridge.DEFAULT_ADB_PORT
}
