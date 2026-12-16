package me.newbieeming.screen.home

import androidx.compose.ui.graphics.vector.ImageVector
import com.android.ddmlib.IDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import me.newbieeming.ddmlib.DeviceOperate
import me.newbieeming.ddmlib.TcpIpPortStatus
import me.newbieeming.ddmlib.androidVersion
import me.newbieeming.ddmlib.batteryLevel
import me.newbieeming.ddmlib.cpuCoreSize
import me.newbieeming.ddmlib.ipAddress
import me.newbieeming.ddmlib.memorySize
import me.newbieeming.ddmlib.wmSize
import kotlin.math.ceil

private val WHITESPACE_REGEX = Regex("\\s+")

data class HomeUiState(
    val device: IDevice? = null,
    val details: HomeDeviceDetails? = null,
    val wmSize: String? = null,
    val ipAddress: String? = null,
    val memory: String? = null,
    val batteryLevel: String? = null,
    val storage: HomeStorage? = null,
    val currentActivity: String? = null,
    val isWireless: Boolean = false,
    val tcpIpStatus: TcpIpPortStatus = TcpIpPortStatus.Unknown,
    val tcpIpBusy: Boolean = false,
    val rememberedWirelessPort: Int = 5555,
    val pointerLocation: Boolean = false,
    val showTouches: Boolean = false,
    val keyEventList: List<Triple<String, ImageVector, Int>> = emptyList(),
    val actionList: List<HomeActionItem> = emptyList()
) {
    val tcpIpPort: Int?
        get() = (tcpIpStatus as? TcpIpPortStatus.Enabled)?.port
}

internal fun parseValidPortInput(raw: String): Int? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || !trimmed.all(Char::isDigit)) return null
    return trimmed.toIntOrNull()?.takeIf { it in 1..65535 }
}

data class HomeStorage(val capacity: Long, val used: Long, val available: Long)

internal fun parseHomeStorage(output: String): HomeStorage? =
    output.lineSequence().mapNotNull { line ->
        val columns = line.trim().split(WHITESPACE_REGEX)
        if (columns.size < 6 || !columns[4].endsWith('%')) return@mapNotNull null
        val sizes = columns.subList(1, 4).map { it.toLongOrNull()?.takeIf { size -> size in 0..Long.MAX_VALUE / 1024 } }
        val capacity = sizes[0]?.takeIf { it > 0 } ?: return@mapNotNull null
        val used = sizes[1]?.takeIf { it <= capacity } ?: return@mapNotNull null
        val available = sizes[2]?.takeIf { it <= capacity } ?: return@mapNotNull null
        HomeStorage(capacity * 1024, used * 1024, available * 1024)
    }.lastOrNull()

internal data class DeviceOverviewSnapshot(
    val device: IDevice,
    val androidVersion: String?,
    val apiLevel: String?,
    val cpuCores: Int?,
    val wmSize: String?,
    val ipAddress: String,
    val memoryGb: Int?,
    val batteryLevel: String?,
    val storage: HomeStorage?
)

internal object DeviceOverviewCache {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private var cachedDevice: IDevice? = null
    private var cachedDeferred: Deferred<DeviceOverviewSnapshot?>? = null

    suspend fun load(device: IDevice): DeviceOverviewSnapshot? {
        val deferred = synchronized(lock) {
            if (cachedDevice === device) {
                cachedDeferred
            } else {
                cachedDeferred?.cancel()
                cachedDevice = device
                scope.async { fetchOverview(device) }.also { cachedDeferred = it }
            }
        }
        return deferred?.await()
    }

    fun clear() {
        val toCancel = synchronized(lock) {
            cachedDevice = null
            cachedDeferred.also { cachedDeferred = null }
        }
        toCancel?.cancel()
    }

    private suspend fun fetchOverview(device: IDevice): DeviceOverviewSnapshot? {
        val gate = Semaphore(3)
        suspend fun <T> queryOrNull(block: suspend () -> T): T? = try {
            gate.withPermit { block() }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        return coroutineScope {
            val coresDeferred = async { queryOrNull { cpuCoreSize(device).trim().toIntOrNull()?.takeIf { it > 0 } } }
            val wmDeferred = async { queryOrNull { wmSize(device) }.orEmpty() }
            val ipDeferred = async { queryOrNull { ipAddress(device) }.orEmpty() }
            val memDeferred = async {
                queryOrNull {
                    memorySize(device).trim().toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
                        ?.let { ceil(it / 1024.0).toInt() }
                }
            }
            val batteryDeferred = async {
                queryOrNull {
                    batteryLevel(device).lineSequence().map(String::trim)
                        .firstOrNull { it.toIntOrNull()?.let { level -> level in 0..100 } == true }
                }
            }
            val storageDeferred = async {
                queryOrNull { parseHomeStorage(DeviceOperate.queryShell("df -k /data", device)) }
            }
            val screen = listOf(wmDeferred.await(), "${device.density} dpi")
                .filter(String::isNotBlank).joinToString(" · ").ifBlank { null }
            DeviceOverviewSnapshot(
                device = device,
                androidVersion = device.androidVersion?.takeIf { it.isNotBlank() },
                apiLevel = device.getProperty("ro.build.version.sdk")?.takeIf { it.isNotBlank() },
                cpuCores = coresDeferred.await(),
                wmSize = screen,
                ipAddress = ipDeferred.await(),
                memoryGb = memDeferred.await(),
                batteryLevel = batteryDeferred.await(),
                storage = storageDeferred.await()
            )
        }
    }
}

data class HomeDeviceDetails(
    val name: String?,
    val androidVersion: String?,
    val apiLevel: String?,
    val build: String?,
    val cpu: String?
)

data class HomeActionItem(
    val titleKey: String,
    val icon: ImageVector,
    val action: HomeAction,
    val needsConfirmation: Boolean = false,
    val confirmationMessageKey: String? = null
)
