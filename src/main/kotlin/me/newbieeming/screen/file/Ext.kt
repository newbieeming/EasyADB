package me.newbieeming.screen.file

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.awtTransferable
import java.awt.datatransfer.DataFlavor
import java.io.File
import java.net.URI

@OptIn(ExperimentalComposeUiApi::class)
internal fun acceptsFileDrop(event: DragAndDropEvent): Boolean = runCatching {
    val transfer = event.awtTransferable
    transfer.isDataFlavorSupported(DataFlavor.javaFileListFlavor) || transfer.isDataFlavorSupported(DataFlavor.stringFlavor)
}.getOrDefault(false)

@OptIn(ExperimentalComposeUiApi::class)
internal fun extractFilesFromEvent(event: DragAndDropEvent): List<String> {
    return runCatching {
        val transferable = event.awtTransferable
        when {
            transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) -> {
                @Suppress("UNCHECKED_CAST")
                val fileList = transferable.getTransferData(DataFlavor.javaFileListFlavor) as List<File>
                fileList.map { it.absolutePath }
            }

            transferable.isDataFlavorSupported(DataFlavor.stringFlavor) -> {
                val uriString = transferable.getTransferData(DataFlavor.stringFlavor) as String
                uriString.lines()
                    .mapNotNull { line ->
                        runCatching {
                            val uri = URI(line.trim())
                            if (uri.scheme.equals("file", ignoreCase = true)) File(uri).absolutePath else null
                        }.getOrNull()
                    }
            }

            else -> emptyList()
        }
    }.getOrNull() ?: emptyList()
}
