package me.newbieeming.util

import androidx.compose.runtime.MutableState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.awtTransferable
import me.newbieeming.component.uiString
import me.newbieeming.model.DialogState
import me.newbieeming.screen.file.extractFilesFromEvent
import java.awt.datatransfer.DataFlavor
import java.io.File

object GlobalDragHandler {
    @OptIn(ExperimentalComposeUiApi::class)
    fun shouldStartDragAndDrop(event: DragAndDropEvent): Boolean {
        return try {
            val transferable = event.awtTransferable
            transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) ||
                    transferable.isDataFlavorSupported(DataFlavor.stringFlavor)
        } catch (_: Exception) {
            false
        }
    }

    fun handleDrop(
        event: DragAndDropEvent,
        dialogState: MutableState<DialogState>,
        onInstall: (String) -> Unit
    ): Boolean {
        val files = extractFilesFromEvent(event)
        if (files.isEmpty()) return false

        val apkFiles = files.filter { it.endsWith(".apk", ignoreCase = true) }
        if (apkFiles.isNotEmpty()) {
            showApkDialog(dialogState, apkFiles[0], onInstall)
            return true
        }
        return false
    }

    private fun showApkDialog(
        dialogState: MutableState<DialogState>,
        apkPath: String,
        onInstall: (String) -> Unit
    ) {
        DialogUtil.showConfirm(
            dialogState = dialogState,
            title = uiString("task.install"),
            message = uiString("task.install.confirm", File(apkPath).name),
            confirmText = DialogUtil.strings.get("button.install"),
            onConfirm = { onInstall(apkPath) },
            onCancel = {}
        )
    }
}
