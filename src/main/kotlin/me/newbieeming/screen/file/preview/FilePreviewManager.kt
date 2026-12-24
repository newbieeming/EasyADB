package me.newbieeming.screen.file.preview

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.android.ddmlib.IDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import me.newbieeming.ddmlib.DeviceFileEntry
import me.newbieeming.ddmlib.SuFlavor
import java.awt.Window
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

internal data class FilePreviewSession(
    val id: String,
    val request: FilePreviewRequest,
    val focusRequest: Long,
    val deviceGeneration: Long = 0L
)

internal sealed interface SelectSessionResult {
    data object Selected : SelectSessionResult
    data class AlreadyOpen(val existingSessionId: String) : SelectSessionResult
    data object Ignored : SelectSessionResult
}

internal interface FilePreviewSessionGuard {
    val fileName: String
    val hasUnsavedChanges: Boolean
    val isSaving: Boolean

    fun saveForExit(onResult: (Boolean) -> Unit)
    fun discardDraft()
}

internal data class PreviewExitPromptState(
    val dirtyCount: Int,
    val isSaving: Boolean,
    val errorMessage: String? = null
)

internal object FilePreviewManager {
    private val lock = Any()
    private val sessionList = mutableStateListOf<FilePreviewSession>()
    private val guards = ConcurrentHashMap<String, FilePreviewSessionGuard>()
    private val previewWindows = ConcurrentHashMap.newKeySet<Window>()
    private val activeIoJobs = ConcurrentHashMap.newKeySet<Job>()
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var focusSequence = 0L
    private var pendingExitAction: (() -> Unit)? = null

    var exitPromptState by mutableStateOf<PreviewExitPromptState?>(null)
        private set

    val sessions: List<FilePreviewSession>
        get() = sessionList

    /**
     * 打开或激活文件预览会话，设备重连时递增连接代际以触发冲突检查
     *
     * @param device 目标设备实例
     * @param entry 文件条目
     * @param siblingFiles 同目录的非目录条目
     * @param suFlavor 当前 su 调用方式
     * @return 新建或已存在会话的编号
     */
    fun open(
        device: IDevice,
        entry: DeviceFileEntry,
        siblingFiles: List<DeviceFileEntry>,
        suFlavor: SuFlavor?
    ): String? {
        if (entry.isDirectory) return null
        val siblings = siblingsWithCurrent(siblingFiles, entry)
        return synchronized(lock) {
            val existingIndex = sessionList.indexOfFirst {
                it.request.device.serialNumber == device.serialNumber &&
                    it.request.entry.absolutePath == entry.absolutePath
            }
            if (existingIndex >= 0) {
                val existing = sessionList[existingIndex]
                val reconnected = existing.request.device !== device
                val focused = existing.copy(
                    request = existing.request.copy(
                        device = device,
                        siblingFiles = siblings,
                        suFlavor = suFlavor
                    ),
                    focusRequest = ++focusSequence,
                    deviceGeneration = if (reconnected) existing.deviceGeneration + 1L else existing.deviceGeneration
                )
                sessionList[existingIndex] = focused
                return@synchronized focused.id
            }
            val id = UUID.randomUUID().toString()
            sessionList.add(
                FilePreviewSession(
                    id = id,
                    request = FilePreviewRequest(id, device, entry, siblings, suFlavor),
                    focusRequest = ++focusSequence
                )
            )
            id
        }
    }

    /**
     * 切换会话当前预览的文件，目标文件已在其他窗口打开时仅激活已有窗口
     *
     * @param sessionId 会话编号
     * @param entry 切换后的文件条目
     * @return 切换结果
     */
    fun select(sessionId: String, entry: DeviceFileEntry): SelectSessionResult {
        if (entry.isDirectory) return SelectSessionResult.Ignored
        return synchronized(lock) {
            val index = sessionList.indexOfFirst { it.id == sessionId }
            if (index < 0) return@synchronized SelectSessionResult.Ignored
            val session = sessionList[index]
            val duplicateIndex = sessionList.indexOfFirst {
                it.id != sessionId &&
                    it.request.device.serialNumber == session.request.device.serialNumber &&
                    it.request.entry.absolutePath == entry.absolutePath
            }
            if (duplicateIndex >= 0) {
                val duplicate = sessionList[duplicateIndex]
                sessionList[duplicateIndex] = duplicate.copy(focusRequest = ++focusSequence)
                return@synchronized SelectSessionResult.AlreadyOpen(duplicate.id)
            }
            sessionList[index] = session.copy(
                request = session.request.copy(
                    entry = entry,
                    siblingFiles = siblingsWithCurrent(session.request.siblingFiles, entry)
                )
            )
            SelectSessionResult.Selected
        }
    }

    fun registerGuard(sessionId: String, guard: FilePreviewSessionGuard) {
        guards[sessionId] = guard
    }

    fun unregisterGuard(sessionId: String, guard: FilePreviewSessionGuard) {
        guards.remove(sessionId, guard)
    }

    fun registerWindow(window: Window) {
        previewWindows.add(window)
    }

    fun unregisterWindow(window: Window) {
        previewWindows.remove(window)
    }

    fun isPreviewWindow(window: Window): Boolean = window in previewWindows

    fun trackIoJob(job: Job) {
        activeIoJobs.add(job)
        job.invokeOnCompletion { activeIoJobs.remove(job) }
    }

    /**
     * @param sessionId 需要关闭的会话编号
     */
    fun close(sessionId: String) {
        synchronized(lock) {
            val index = sessionList.indexOfFirst { it.id == sessionId }
            if (index >= 0) sessionList.removeAt(index)
        }
        guards.remove(sessionId)
    }

    /**
     * 请求退出应用前检查所有预览窗口的未保存状态与保存任务
     *
     * @param onProceed 允许退出时执行的回调
     */
    fun requestCloseAll(onProceed: () -> Unit) {
        val activeGuards = guards.values.toList()
        val dirtyGuards = activeGuards.filter { it.hasUnsavedChanges || it.isSaving }
        if (dirtyGuards.isEmpty()) {
            closeAll()
            onProceed()
            return
        }
        pendingExitAction = onProceed
        exitPromptState = PreviewExitPromptState(
            dirtyCount = dirtyGuards.size,
            isSaving = dirtyGuards.any { it.isSaving }
        )
    }

    fun dismissExitPrompt() {
        if (exitPromptState?.isSaving == true) return
        pendingExitAction = null
        exitPromptState = null
    }

    fun confirmExitDiscardAll() {
        if (exitPromptState?.isSaving == true) return
        val proceed = pendingExitAction
        pendingExitAction = null
        exitPromptState = null
        guards.values.forEach(FilePreviewSessionGuard::discardDraft)
        closeAll()
        proceed?.invoke()
    }

    fun confirmExitSaveAll(onFailureMessage: () -> String) {
        val current = exitPromptState ?: return
        if (current.isSaving) return
        val dirtyGuards = guards.values.filter { it.hasUnsavedChanges }
        if (dirtyGuards.isEmpty()) {
            val proceed = pendingExitAction
            pendingExitAction = null
            exitPromptState = null
            closeAll()
            proceed?.invoke()
            return
        }
        exitPromptState = current.copy(isSaving = true, errorMessage = null)
        val remaining = AtomicInteger(dirtyGuards.size)
        val anyFailed = AtomicInteger(0)
        dirtyGuards.forEach { guard ->
            guard.saveForExit { succeeded ->
                if (!succeeded) anyFailed.incrementAndGet()
                if (remaining.decrementAndGet() == 0) {
                    if (anyFailed.get() > 0) {
                        exitPromptState = PreviewExitPromptState(
                            dirtyCount = guards.values.count { it.hasUnsavedChanges },
                            isSaving = false,
                            errorMessage = onFailureMessage()
                        )
                    } else {
                        val proceed = pendingExitAction
                        pendingExitAction = null
                        exitPromptState = null
                        closeAll()
                        proceed?.invoke()
                    }
                }
            }
        }
    }

    fun closeAll() {
        val jobsToWait = activeIoJobs.toList()
        synchronized(lock) {
            sessionList.clear()
        }
        guards.clear()
        cleanupScope.launch {
            jobsToWait.forEach { it.cancel() }
            jobsToWait.forEach { runCatching { it.join() } }
            FilePreviewLoader.cleanupAllTempFiles()
        }
    }

    /**
     * @param siblingFiles 原始兄弟条目
     * @param entry 当前文件条目
     * @return 仅包含非目录且包含当前文件的兄弟列表
     */
    private fun siblingsWithCurrent(
        siblingFiles: List<DeviceFileEntry>,
        entry: DeviceFileEntry
    ): List<DeviceFileEntry> {
        val siblings = siblingFiles
            .filterNot { it.isDirectory }
            .distinctBy { it.absolutePath }
        if (siblings.any { it.absolutePath == entry.absolutePath }) return siblings
        return siblings + entry
    }
}
