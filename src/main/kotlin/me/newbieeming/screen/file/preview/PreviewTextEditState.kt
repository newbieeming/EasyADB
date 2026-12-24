package me.newbieeming.screen.file.preview

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.android.ddmlib.IDevice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.DeviceFileVersion
import me.newbieeming.ddmlib.FileConflictException

private const val MAX_UNDO_OPERATIONS = 100
private const val MAX_UNDO_TOTAL_DELTA_CHARS = 512_000
private const val UNDO_COALESCE_WINDOW_MS = 700L

internal sealed interface PreviewPendingAction {
    data object Close : PreviewPendingAction
    data class SwitchSibling(val delta: Int) : PreviewPendingAction
}

internal data class TextUndoEntry(
    val start: Int,
    val removed: String,
    val inserted: String,
    val selectionBefore: TextRange,
    val selectionAfter: TextRange,
    val timestampMs: Long
)

/**
 * 基于最小差异的增量撤销与重做栈，解决 Compose 默认 UndoManager 在 10 万字符以上丢历史的问题
 *
 * @param maxOperations 最大历史操作条数
 * @param maxTotalChars 所有历史差异累计字符上限
 */
internal class IncrementalTextUndoHistory(
    private val maxOperations: Int = MAX_UNDO_OPERATIONS,
    private val maxTotalChars: Int = MAX_UNDO_TOTAL_DELTA_CHARS
) {
    private val undoStack = ArrayDeque<TextUndoEntry>()
    private val redoStack = ArrayDeque<TextUndoEntry>()
    private var totalDeltaChars = 0

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    fun clear() {
        undoStack.clear()
        redoStack.clear()
        totalDeltaChars = 0
    }

    /**
     * 记录一次文本修改，短时间内的连续单字输入或退格会合并为一条撤销项
     *
     * @param before 修改前的值
     * @param after 修改后的值
     * @param nowMs 当前时间戳（毫秒）
     */
    fun record(before: TextFieldValue, after: TextFieldValue, nowMs: Long = System.currentTimeMillis()) {
        if (before.text == after.text) return
        val diff = computeMinimalDiff(before.text, after.text) ?: return
        val entry = TextUndoEntry(
            start = diff.start,
            removed = diff.removed,
            inserted = diff.inserted,
            selectionBefore = before.selection,
            selectionAfter = after.selection,
            timestampMs = nowMs
        )
        redoStack.clear()
        val last = undoStack.lastOrNull()
        val merged = last?.let { tryMerge(it, entry) }
        if (merged != null) {
            totalDeltaChars -= entryDeltaSize(last)
            undoStack.removeLast()
            undoStack.addLast(merged)
            totalDeltaChars += entryDeltaSize(merged)
        } else {
            undoStack.addLast(entry)
            totalDeltaChars += entryDeltaSize(entry)
        }
        trimBudget()
    }

    fun undo(current: TextFieldValue): TextFieldValue? {
        val entry = undoStack.removeLastOrNull() ?: return null
        val restored = applyRange(current.text, entry.start, entry.inserted.length, entry.removed) ?: return null
        redoStack.addLast(entry)
        val safeSelection = clampRange(entry.selectionBefore, restored.length)
        return TextFieldValue(restored, safeSelection)
    }

    fun redo(current: TextFieldValue): TextFieldValue? {
        val entry = redoStack.removeLastOrNull() ?: return null
        val restored = applyRange(current.text, entry.start, entry.removed.length, entry.inserted) ?: return null
        undoStack.addLast(entry)
        val safeSelection = clampRange(entry.selectionAfter, restored.length)
        return TextFieldValue(restored, safeSelection)
    }

    private fun trimBudget() {
        while (undoStack.size > maxOperations || (totalDeltaChars > maxTotalChars && undoStack.size > 1)) {
            val evicted = undoStack.removeFirst()
            totalDeltaChars = (totalDeltaChars - entryDeltaSize(evicted)).coerceAtLeast(0)
        }
    }

    private fun entryDeltaSize(entry: TextUndoEntry): Int = entry.removed.length + entry.inserted.length

    private fun tryMerge(previous: TextUndoEntry, next: TextUndoEntry): TextUndoEntry? {
        if (next.timestampMs - previous.timestampMs > UNDO_COALESCE_WINDOW_MS) return null
        val isPureInsert = previous.removed.isEmpty() && next.removed.isEmpty() &&
            next.inserted.length == 1 && next.inserted != "\n" &&
            next.start == previous.start + previous.inserted.length
        if (isPureInsert) {
            return previous.copy(
                inserted = previous.inserted + next.inserted,
                selectionAfter = next.selectionAfter,
                timestampMs = next.timestampMs
            )
        }
        val isPureBackspace = previous.inserted.isEmpty() && next.inserted.isEmpty() &&
            next.removed.length == 1 &&
            next.start + next.removed.length == previous.start
        if (isPureBackspace) {
            return previous.copy(
                start = next.start,
                removed = next.removed + previous.removed,
                selectionAfter = next.selectionAfter,
                timestampMs = next.timestampMs
            )
        }
        return null
    }

    private fun applyRange(text: String, start: Int, deleteLen: Int, insertText: String): String? {
        val end = start + deleteLen
        if (start < 0 || end > text.length || end < start) return null
        return text.replaceRange(start, end, insertText)
    }

    private fun clampRange(range: TextRange, maxLength: Int): TextRange =
        TextRange(range.start.coerceIn(0, maxLength), range.end.coerceIn(0, maxLength))

    private data class TextDiff(val start: Int, val removed: String, val inserted: String)

    private fun computeMinimalDiff(before: String, after: String): TextDiff? {
        val minLen = minOf(before.length, after.length)
        var prefix = 0
        while (prefix < minLen && before[prefix] == after[prefix]) prefix += 1
        var beforeEnd = before.length
        var afterEnd = after.length
        while (beforeEnd > prefix && afterEnd > prefix && before[beforeEnd - 1] == after[afterEnd - 1]) {
            beforeEnd -= 1
            afterEnd -= 1
        }
        if (prefix == beforeEnd && prefix == afterEnd) return null
        return TextDiff(
            start = prefix,
            removed = before.substring(prefix, beforeEnd),
            inserted = after.substring(prefix, afterEnd)
        )
    }
}

/**
 * 统一管理预览文本编辑值、基准内容、撤销栈、设备版本与保存并发状态
 */
internal class PreviewTextEditState {
    var editorValue by mutableStateOf(TextFieldValue())
    var savedText by mutableStateOf("")
    var isSaving by mutableStateOf(false)
    var pendingAction by mutableStateOf<PreviewPendingAction?>(null)
    var saveError by mutableStateOf<String?>(null)
    var conflictDetected by mutableStateOf(false)
    var loadedDevice by mutableStateOf<IDevice?>(null)
    var fileVersion by mutableStateOf<DeviceFileVersion?>(null)
    var saveRevision by mutableIntStateOf(0)
    val undoHistory = IncrementalTextUndoHistory()

    val draftText: String get() = editorValue.text

    fun onLoaded(content: FilePreviewContent) {
        if (content !is FilePreviewContent.Text) return
        savedText = content.text
        editorValue = TextFieldValue(content.text)
        loadedDevice = content.loadedDevice
        fileVersion = content.deviceVersion
        conflictDetected = false
        saveError = null
        undoHistory.clear()
    }

    fun updateEditorValue(updated: TextFieldValue, editable: Boolean) {
        if (!editable) {
            if (updated.text == editorValue.text) {
                editorValue = updated
            }
            return
        }
        val previous = editorValue
        if (updated.text != previous.text) {
            undoHistory.record(previous, updated)
        }
        editorValue = updated
    }

    fun undo(editable: Boolean): Boolean {
        if (!editable) return false
        val restored = undoHistory.undo(editorValue) ?: return false
        editorValue = restored
        return true
    }

    fun redo(editable: Boolean): Boolean {
        if (!editable) return false
        val restored = undoHistory.redo(editorValue) ?: return false
        editorValue = restored
        return true
    }

    fun hasUnsavedChanges(editable: Boolean): Boolean = editable && editorValue.text != savedText

    fun requestAction(
        action: PreviewPendingAction,
        hasUnsavedChanges: Boolean,
        execute: (PreviewPendingAction) -> Unit
    ) {
        if (isSaving || pendingAction != null) return
        if (hasUnsavedChanges) {
            pendingAction = action
            saveError = null
            return
        }
        execute(action)
    }

    fun cancelPendingAction() {
        if (isSaving) return
        pendingAction = null
        saveError = null
    }

    fun discardPendingAction(execute: (PreviewPendingAction) -> Unit) {
        if (isSaving) return
        val action = pendingAction
        pendingAction = null
        saveError = null
        conflictDetected = false
        action?.let(execute)
    }

    fun saveFromShortcut(
        editable: Boolean,
        request: FilePreviewRequest,
        contentState: MutableState<FilePreviewContent>,
        scope: CoroutineScope,
        announce: (String) -> Unit,
        execute: (PreviewPendingAction) -> Unit
    ) {
        if (!editable || isSaving) return
        save(
            inDialog = pendingAction != null,
            forceOverwrite = false,
            request = request,
            contentState = contentState,
            scope = scope,
            announce = announce,
            execute = execute
        )
    }

    fun saveFromDialog(
        forceOverwrite: Boolean,
        request: FilePreviewRequest,
        contentState: MutableState<FilePreviewContent>,
        scope: CoroutineScope,
        announce: (String) -> Unit,
        execute: (PreviewPendingAction) -> Unit,
        onComplete: ((Boolean) -> Unit)? = null
    ) {
        save(
            inDialog = true,
            forceOverwrite = forceOverwrite,
            request = request,
            contentState = contentState,
            scope = scope,
            announce = announce,
            execute = execute,
            onComplete = onComplete
        )
    }

    private fun save(
        inDialog: Boolean,
        forceOverwrite: Boolean,
        request: FilePreviewRequest,
        contentState: MutableState<FilePreviewContent>,
        scope: CoroutineScope,
        announce: (String) -> Unit,
        execute: (PreviewPendingAction) -> Unit,
        onComplete: ((Boolean) -> Unit)? = null
    ) {
        val source = contentState.value as? FilePreviewContent.Text
        if (source == null || source.truncated || source.readOnlyReasonKey != null) {
            onComplete?.invoke(false)
            return
        }
        val pending = if (inDialog) pendingAction else null
        if (pending == null && editorValue.text == savedText) {
            announce(uiString("file.preview.saved"))
            onComplete?.invoke(true)
            return
        }
        val textToSave = editorValue.text
        isSaving = true
        saveError = null
        conflictDetected = false
        val job = scope.launch {
            var succeeded = false
            try {
                val result = FilePreviewLoader.saveText(
                    request = request,
                    text = textToSave,
                    charsetName = source.charsetName,
                    hasBom = source.hasBom,
                    lineEnding = source.lineEnding,
                    expectedVersion = if (forceOverwrite) null else fileVersion
                )
                result.onSuccess { saved ->
                    succeeded = true
                    completeSave(textToSave, saved, request.device, contentState, pending, announce, execute)
                }.onFailure { error ->
                    completeFailure(inDialog, error, announce)
                }
            } catch (exception: CancellationException) {
                throw exception
            } finally {
                isSaving = false
                onComplete?.invoke(succeeded)
            }
        }
        FilePreviewManager.trackIoJob(job)
    }

    private fun completeSave(
        textToSave: String,
        saved: SavedPreviewText,
        device: IDevice,
        contentState: MutableState<FilePreviewContent>,
        pending: PreviewPendingAction?,
        announce: (String) -> Unit,
        execute: (PreviewPendingAction) -> Unit
    ) {
        savedText = textToSave
        fileVersion = saved.version
        loadedDevice = device
        conflictDetected = false
        saveRevision += 1
        val currentContent = contentState.value
        if (currentContent is FilePreviewContent.Text) {
            contentState.value = currentContent.copy(
                text = textToSave,
                lineCount = previewLineCount(textToSave),
                charsetName = saved.charsetName,
                hasBom = saved.hasBom,
                byteCount = saved.byteCount,
                deviceVersion = saved.version,
                loadedDevice = device
            )
        }
        saveError = null
        if (pending != null) {
            pendingAction = null
            execute(pending)
        } else {
            announce(uiString("file.preview.saved"))
        }
    }

    private fun completeFailure(inDialog: Boolean, error: Throwable, announce: (String) -> Unit) {
        if (error is FileConflictException) {
            conflictDetected = true
            val message = uiString("file.preview.conflict")
            saveError = message
            if (!inDialog) announce(message)
            return
        }
        val detail = error.message?.takeIf(String::isNotBlank) ?: error.javaClass.simpleName
        val message = uiString("file.preview.saveFailed", detail)
        if (inDialog) saveError = message else announce(message)
    }
}
