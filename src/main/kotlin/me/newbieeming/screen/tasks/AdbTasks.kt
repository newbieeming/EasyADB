package me.newbieeming.screen.tasks

import com.android.ddmlib.IDevice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import me.newbieeming.ddmlib.AdbTransfer
import me.newbieeming.ddmlib.AdbTransferProgress
import me.newbieeming.ddmlib.ApkInstallOptions
import me.newbieeming.ddmlib.DeviceFileEntry
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.ddmlib.DeviceRootAccess
import me.newbieeming.ddmlib.SuFlavor
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

internal enum class TaskType(val labelKey: String) {
    Upload("task.upload"),
    Download("task.download"),
    Install("task.install")
}

internal enum class TaskStatus(val labelKey: String) {
    Running("task.running"),
    Cancelling("task.cancelling"),
    Cancelled("task.cancelled"),
    Completed("task.completed"),
    Failed("task.failed");

    val active: Boolean get() = this == Running || this == Cancelling
}

internal data class AdbTask(
    val id: Long,
    val type: TaskType,
    val filename: String,
    val serial: String,
    val target: String,
    val itemCount: Int,
    val status: TaskStatus = TaskStatus.Running,
    val progress: AdbTransferProgress? = null,
    val details: String? = null
)

internal object AdbTasks {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val ids = AtomicLong()
    private val operations = ConcurrentHashMap<Long, Deferred<Unit>>()
    private val _tasks = MutableStateFlow<List<AdbTask>>(emptyList())
    val tasks = _tasks.asStateFlow()

    fun upload(
        device: IDevice,
        files: List<String>,
        directory: String,
        suFlavor: SuFlavor? = null
    ): Deferred<Unit> =
        submit(TaskType.Upload, device, File(files.first()).name, directory, files.size) { executable, report ->
            if (suFlavor != null) {
                DeviceRootAccess.uploadWithSu(device, executable, files, directory, suFlavor, report)
            } else {
                AdbTransfer.upload(device, executable, files, directory, report)
            }
            null
        }

    fun download(
        device: IDevice,
        files: List<DeviceFileEntry>,
        directory: String,
        suFlavor: SuFlavor? = null
    ): Deferred<Unit> =
        submit(TaskType.Download, device, files.first().name, directory, files.size) { executable, report ->
            if (suFlavor != null) {
                DeviceRootAccess.downloadWithSu(device, executable, files, directory, suFlavor, report)
            } else {
                AdbTransfer.download(device, executable, files, directory, report)
            }
            null
        }

    fun install(device: IDevice, file: String, options: ApkInstallOptions): Deferred<Unit> =
        submit(TaskType.Install, device, File(file).name, file, 1) { executable, _ ->
            AdbTransfer.install(device, executable, file, options)
        }

    fun clearFinished() {
        _tasks.update { tasks -> tasks.filter { it.status.active } }
    }

    fun cancel(id: Long) {
        val operation = operations[id] ?: return
        update(id) { if (it.status == TaskStatus.Running) it.copy(status = TaskStatus.Cancelling) else it }
        operation.cancel()
    }

    private fun submit(
        type: TaskType,
        device: IDevice,
        filename: String,
        target: String,
        itemCount: Int,
        work: suspend (String, (AdbTransferProgress) -> Unit) -> String?
    ): Deferred<Unit> {
        val task = AdbTask(ids.incrementAndGet(), type, filename, device.serialNumber, target, itemCount)
        val executable = checkNotNull(DeviceManager.adbExecutablePath.value) { "ADB is not configured" }
        val operation = scope.async(start = CoroutineStart.LAZY) {
            try {
                val details = work(executable) { progress -> update(task.id) { it.copy(progress = progress) } }
                update(task.id) { it.copy(status = TaskStatus.Completed, details = details) }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                val details = exception.message ?: exception.javaClass.simpleName
                update(task.id) { it.copy(status = TaskStatus.Failed, details = details) }
            }
        }
        operations[task.id] = operation
        _tasks.update { existing ->
            val retained = existing.filter { it.status.active }
            val recent = existing.filterNot { it.status.active }.take(39)
            (retained + recent + task).sortedByDescending { it.id }
        }
        operation.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                update(task.id) { if (it.status.active) it.copy(status = TaskStatus.Cancelled) else it }
            }
            operations.remove(task.id)
        }
        operation.start()
        return operation
    }

    private fun update(id: Long, change: (AdbTask) -> AdbTask) {
        _tasks.update { tasks -> tasks.map { if (it.id == id) change(it) else it } }
    }
}
