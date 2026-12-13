package me.newbieeming.ddmlib

import com.android.ddmlib.AndroidDebugBridge
import com.android.ddmlib.IDevice
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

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
    private val _adbPath = MutableStateFlow("adb")
    val adbPath = _adbPath.asStateFlow()
    private val _adbExecutablePath = MutableStateFlow<String?>(null)
    val adbExecutablePath = _adbExecutablePath.asStateFlow()
    private val coroutineScope =
        CoroutineScope(Dispatchers.IO + SupervisorJob() + CoroutineName(TAG))

    @Volatile
    private var initializingAdb = false
    private val connectingStatus
        get() = AdbServerStatus(AdbServerConnection.CONNECTING, configuredAdbPort(), onlineDeviceCount = 0)

    val adbServerStatus = flow {
        // DDMLib's device listeners may stay quiet when the service connects with no devices.
        while (true) {
            if (initializingAdb) {
                emit(connectingStatus)
                delay(SERVER_STATUS_INTERVAL_MS)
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
            delay(SERVER_STATUS_INTERVAL_MS)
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
    fun initialize(path: String, cachedSystemPath: String? = null): Boolean {
        val safePath = path.trim().removeSurrounding("\"")
        val executablePath = AdbPathResolver.resolveConfiguredAdb(safePath, cachedSystemPath)
        _adbPath.value = safePath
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

    private fun publishSelection() {
        _device.value = selection.current
        _connections.value = selection.connections
        _devices.value = selection.available
    }
}

private fun configuredAdbPort(): Int {
    val key = "ANDROID_ADB_SERVER_PORT"
    val property = runCatching { Integer.getInteger(key) }.getOrNull()
    val environment = runCatching { System.getenv(key)?.let(Integer::decode) }.getOrNull()
    return listOfNotNull(property, environment).firstOrNull { it in 1..65535 }
        ?: AndroidDebugBridge.DEFAULT_ADB_PORT
}
