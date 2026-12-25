package me.newbieeming.screen.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.newbieeming.Config
import me.newbieeming.LocalSnackbarHostState
import me.newbieeming.component.uiString
import me.newbieeming.theme.ThemeExportPayload
import me.newbieeming.theme.ui.ThemeScreen as ModuleThemeScreen
import me.newbieeming.theme.ui.ThemeStringResolver
import me.newbieeming.util.NativeFileDialog

private const val THEME_EXT_JSON = "json"
private const val THEME_EXT_ZIP = "zip"
private const val EXPORT_TEMP_PREFIX = ".easyadb-export-"
private const val EXPORT_TEMP_SUFFIX = ".tmp"
private val SUPPORTED_THEME_EXTENSIONS = setOf(THEME_EXT_JSON, THEME_EXT_ZIP)

@Composable
internal fun ThemeScreen() {
    val titleBarAlpha by Config.titleBarAlpha.collectAsState()
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val strings = remember {
        ThemeStringResolver { key, args ->
            if (args.isEmpty()) uiString(key) else uiString(key, *args)
        }
    }

    ModuleThemeScreen(
        themeStore = Config.themeStore,
        titleBarAlpha = titleBarAlpha,
        onTitleBarAlphaChange = Config::setTitleBarAlpha,
        strings = strings,
        onPickThemeFile = {
            NativeFileDialog.pickFile(
                title = uiString("theme.custom.importFile"),
                extensions = SUPPORTED_THEME_EXTENSIONS
            )
        },
        onSaveThemeExport = { payload ->
            when (payload) {
                is ThemeExportPayload.JsonContent -> {
                    val file = NativeFileDialog.saveFile(
                        title = uiString("theme.custom.exportJson"),
                        suggestedName = payload.suggestedName,
                        extension = THEME_EXT_JSON
                    ) ?: return@ModuleThemeScreen false
                    withContext(Dispatchers.IO) {
                        writeExportAtomically(file, payload.content.toByteArray(Charsets.UTF_8))
                    }
                    true
                }
                is ThemeExportPayload.ZipArchive -> {
                    val file = NativeFileDialog.saveFile(
                        title = uiString("theme.custom.exportJson"),
                        suggestedName = payload.suggestedName,
                        extension = THEME_EXT_ZIP
                    ) ?: return@ModuleThemeScreen false
                    withContext(Dispatchers.IO) {
                        writeExportAtomically(file, payload.bytes)
                    }
                    true
                }
            }
        },
        onNotify = { message ->
            scope.launch {
                snackbar.currentSnackbarData?.dismiss()
                snackbar.showSnackbar(message)
            }
        }
    )
}

/**
 * 通过同目录临时文件原子替换写入导出内容，避免直接截断目标文件或覆盖符号链接
 *
 * @param targetFile 目标导出文件路径
 * @param bytes 待写入的字节内容
 */
private fun writeExportAtomically(targetFile: File, bytes: ByteArray) {
    val targetPath = targetFile.toPath().toAbsolutePath().normalize()
    if (Files.isSymbolicLink(targetPath)) {
        throw IOException("Refusing to overwrite symlink: $targetPath")
    }
    val parent = targetPath.parent
        ?: throw IOException("Missing parent directory for export target: $targetPath")
    Files.createDirectories(parent)
    val tempFile = Files.createTempFile(parent, EXPORT_TEMP_PREFIX, EXPORT_TEMP_SUFFIX)
    try {
        Files.write(tempFile, bytes)
        try {
            Files.move(
                tempFile,
                targetPath,
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                tempFile,
                targetPath,
                StandardCopyOption.REPLACE_EXISTING
            )
        }
    } finally {
        try {
            Files.deleteIfExists(tempFile)
        } catch (_: IOException) {
            // 避免清理临时文件失败覆盖原始写入异常
        }
    }
}
