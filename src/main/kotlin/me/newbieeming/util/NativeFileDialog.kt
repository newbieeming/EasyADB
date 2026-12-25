package me.newbieeming.util

import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import io.github.vinceglb.filekit.dialogs.FileKitMode
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.openDirectoryPicker
import io.github.vinceglb.filekit.dialogs.openFilePicker
import io.github.vinceglb.filekit.dialogs.openFileSaver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skiko.hostOs
import java.io.File
import java.util.Locale

object NativeFileDialog {
    /**
     * 打开系统原生目录选择弹窗，始终跟随系统主题与系统语言
     *
     * @param title 弹窗提示标题
     * @param initialDirectory 初始目录，非有效目录时忽略
     * @return 选中的目录，取消时返回 null
     */
    suspend fun pickDirectory(
        title: String,
        initialDirectory: File? = null
    ): File? {
        prepareNativeDialog()
        val validDir = resolveValidDirectory(initialDirectory)
        // 不传 parentWindow，避免继承主窗口独立设置的深浅外观
        return FileKit.openDirectoryPicker(
            title = title.takeIf(String::isNotBlank),
            directory = validDir?.let(::PlatformFile),
            dialogSettings = FileKitDialogSettings.createDefault()
        )?.file
    }

    /**
     * 打开系统原生单文件选择弹窗，始终跟随系统主题与系统语言
     *
     * @param title 弹窗提示标题
     * @param extensions 允许的扩展名集合，空集合表示不限制
     * @param initialDirectory 初始目录，非有效目录时忽略
     * @return 选中的文件，取消时返回 null
     */
    suspend fun pickFile(
        title: String,
        extensions: Set<String> = emptySet(),
        initialDirectory: File? = null
    ): File? {
        prepareNativeDialog()
        val validDir = resolveValidDirectory(initialDirectory)
        val fileType = buildFileType(extensions)
        return FileKit.openFilePicker(
            type = fileType,
            mode = FileKitMode.Single,
            title = title.takeIf(String::isNotBlank),
            directory = validDir?.let(::PlatformFile),
            dialogSettings = FileKitDialogSettings.createDefault()
        )?.file
    }

    /**
     * 打开系统原生多文件选择弹窗，始终跟随系统主题与系统语言
     *
     * @param title 弹窗提示标题
     * @param extensions 允许的扩展名集合，空集合表示不限制
     * @param initialDirectory 初始目录，非有效目录时忽略
     * @return 选中的文件列表，取消或未选中时返回 null
     */
    suspend fun pickFiles(
        title: String,
        extensions: Set<String> = emptySet(),
        initialDirectory: File? = null
    ): List<File>? {
        prepareNativeDialog()
        val validDir = resolveValidDirectory(initialDirectory)
        val fileType = buildFileType(extensions)
        return FileKit.openFilePicker(
            type = fileType,
            mode = FileKitMode.Multiple(),
            title = title.takeIf(String::isNotBlank),
            directory = validDir?.let(::PlatformFile),
            dialogSettings = FileKitDialogSettings.createDefault()
        )?.map { it.file }?.ifEmpty { null }
    }

    /**
     * 打开系统原生文件保存弹窗，macOS 使用 NSSavePanel 以保留本地化标题与系统外观
     *
     * @param title 弹窗提示标题
     * @param suggestedName 建议文件名（可带或不带匹配扩展名）
     * @param extension 默认扩展名，为空时不附加
     * @param initialDirectory 初始目录，非有效目录时忽略
     * @return 用户确认的保存路径，取消时返回 null
     */
    suspend fun saveFile(
        title: String,
        suggestedName: String,
        extension: String? = null,
        initialDirectory: File? = null
    ): File? {
        prepareNativeDialog()
        val normalizedExtension = normalizeExtension(extension)
        val validInitialDir = resolveValidDirectory(initialDirectory)
        if (hostOs.isMacOS) {
            val fullSuggestedName = buildSuggestedFileName(suggestedName, normalizedExtension)
            return withContext(Dispatchers.IO) {
                MacNativeDialogUtil.openSavePanel(
                    title = title,
                    suggestedFileName = fullSuggestedName,
                    initialDirectory = validInitialDir
                )
            }
        }
        return FileKit.openFileSaver(
            suggestedName = stripMatchingExtension(suggestedName, normalizedExtension),
            extension = normalizedExtension,
            directory = validInitialDir?.let(::PlatformFile),
            dialogSettings = FileKitDialogSettings.createDefault()
        )?.file
    }

    internal fun normalizeExtensions(extensions: Set<String>): Set<String> =
        extensions
            .mapNotNull(::normalizeExtension)
            .toSet()

    internal fun buildSuggestedFileName(suggestedName: String, extension: String?): String {
        val trimmedName = suggestedName.trim()
        if (trimmedName.isEmpty()) return ""
        val normalizedExtension = normalizeExtension(extension) ?: return trimmedName
        val suffix = ".$normalizedExtension"
        return if (trimmedName.endsWith(suffix, ignoreCase = true)) {
            trimmedName
        } else {
            "$trimmedName$suffix"
        }
    }

    internal fun stripMatchingExtension(suggestedName: String, extension: String?): String {
        val trimmedName = suggestedName.trim()
        val normalizedExtension = normalizeExtension(extension) ?: return trimmedName
        val suffix = ".$normalizedExtension"
        return if (trimmedName.endsWith(suffix, ignoreCase = true)) {
            trimmedName.dropLast(suffix.length)
        } else {
            trimmedName
        }
    }

    internal fun resolveValidDirectory(directory: File?): File? =
        directory?.takeIf { it.isDirectory }

    private fun prepareNativeDialog() {
        when {
            hostOs.isMacOS -> MacNativeDialogUtil.ensureSystemApplicationAppearance()
            hostOs.isWindows -> WindowsTitleBarUtil.enableSystemDarkModeSupport()
        }
    }

    private fun buildFileType(extensions: Set<String>): FileKitType.File {
        val normalized = normalizeExtensions(extensions)
        return if (normalized.isEmpty()) {
            FileKitType.File()
        } else {
            FileKitType.File(normalized)
        }
    }

    private fun normalizeExtension(extension: String?): String? =
        extension
            ?.trim()
            ?.removePrefix(".")
            ?.lowercase(Locale.ROOT)
            ?.ifEmpty { null }
}
