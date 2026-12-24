package me.newbieeming.screen.file.preview

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import me.newbieeming.ddmlib.AdbTransfer
import me.newbieeming.ddmlib.AdbTransferProgress
import me.newbieeming.ddmlib.DeviceFileVersion
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.ddmlib.DeviceRootAccess
import me.newbieeming.ddmlib.RemoteFileKind
import me.newbieeming.ddmlib.RemoteFileStat
import me.newbieeming.ddmlib.readApkMetadata
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image as SkiaImage
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.imageio.ImageIO
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.roundToInt

internal object FilePreviewLoader {
    private const val TEMP_DIRECTORY_PREFIX = "easyadb-preview-"
    private const val FALLBACK_FILE_EXTENSION = "bin"
    private const val MAX_EXTENSION_LENGTH = 12
    private const val MIN_SUBSAMPLING = 1
    private const val MIN_IMAGE_DIMENSION = 1
    private const val ARG_PLACEHOLDER = 0
    private val tempDirectories = ConcurrentHashMap.newKeySet<File>()

    /**
     * 加载预览内容并统一传播取消异常
     *
     * @param request 预览请求
     * @return 加载结果
     */
    suspend fun load(request: FilePreviewRequest): FilePreviewContent = withContext(Dispatchers.IO) {
        try {
            loadContent(request)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: InterruptedException) {
            throw exception
        } catch (exception: Exception) {
            FilePreviewContent.Error(exception.message.orEmpty())
        }
    }

    /**
     * 按原文件字符集、BOM 与换行风格编码并原子保存文本
     *
     * @param request 当前预览请求
     * @param text 待保存文本
     * @param charsetName 原文件字符集名称
     * @param hasBom 原文件是否包含 BOM
     * @param lineEnding 原文件换行风格
     * @param expectedVersion 保存前期望的远端文件版本
     * @return 保存结果，成功时包含最新字节数、字符集、BOM 与版本快照
     */
    suspend fun saveText(
        request: FilePreviewRequest,
        text: String,
        charsetName: String,
        hasBom: Boolean,
        lineEnding: PreviewLineEnding = PreviewLineEnding.LF,
        expectedVersion: DeviceFileVersion? = null
    ): Result<SavedPreviewText> = withContext(Dispatchers.IO) {
        var directory: File? = null
        try {
            directory = createTempDirectory()
            val encoded = encodePreviewText(text, charsetName, hasBom, lineEnding)
            val localFile = File(directory, localPreviewName(request.entry.name))
            localFile.writeBytes(encoded.bytes)
            val executable = checkNotNull(DeviceManager.adbExecutablePath.value) { "ADB is not configured" }
            DeviceRootAccess.writeFileInPlace(
                device = request.device,
                executable = executable,
                localFile = localFile,
                remotePath = request.entry.absolutePath,
                suFlavor = request.suFlavor,
                expectedVersion = expectedVersion
            )
            coroutineContext.ensureActive()
            val updatedVersion = DeviceRootAccess.readRemoteFileStat(
                device = request.device,
                path = request.entry.absolutePath,
                suFlavor = request.suFlavor
            )?.version
            Result.success(
                SavedPreviewText(
                    byteCount = encoded.bytes.size.toLong(),
                    charsetName = encoded.charsetName,
                    hasBom = encoded.hasBom,
                    version = updatedVersion
                )
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: InterruptedException) {
            throw exception
        } catch (exception: Exception) {
            Result.failure(exception)
        } finally {
            directory?.let(::deleteTempDirectory)
        }
    }

    /**
     * 删除当前进程创建的全部预览临时目录
     */
    fun cleanupAllTempFiles() {
        tempDirectories.toList().forEach(::deleteTempDirectory)
    }

    private suspend fun loadContent(request: FilePreviewRequest): FilePreviewContent {
        coroutineContext.ensureActive()
        val kind = classifyPreviewKind(request.entry)
        if (kind == FilePreviewKind.Unsupported) {
            return FilePreviewContent.Unsupported("file.preview.unsupported", request.entry.size.toLongOrNull())
        }
        val stat = DeviceRootAccess.readRemoteFileStat(
            device = request.device,
            path = request.entry.absolutePath,
            suFlavor = request.suFlavor
        )
        if (stat != null && stat.kind != RemoteFileKind.RegularFile) {
            return when (stat.kind) {
                RemoteFileKind.Missing -> FilePreviewContent.Error("File not found")
                RemoteFileKind.Directory, RemoteFileKind.Special ->
                    FilePreviewContent.Unsupported("file.preview.specialFile", stat.size)
                RemoteFileKind.RegularFile -> error("Unreachable")
            }
        }
        return when (kind) {
            FilePreviewKind.Apk -> loadApk(request, stat)
            FilePreviewKind.Image -> loadImagePreview(request, stat)
            FilePreviewKind.Text -> loadTextPreview(request, stat)
            FilePreviewKind.Unsupported -> error("Unreachable")
        }
    }

    private suspend fun loadApk(request: FilePreviewRequest, stat: RemoteFileStat?): FilePreviewContent.Apk {
        val metadata = readApkMetadata(
            device = request.device,
            path = request.entry.absolutePath,
            allowFullPull = true
        )
        coroutineContext.ensureActive()
        return FilePreviewContent.Apk(metadata, stat?.size ?: request.entry.size.toLongOrNull())
    }

    private suspend fun loadImagePreview(
        request: FilePreviewRequest,
        stat: RemoteFileStat?
    ): FilePreviewContent {
        val knownSize = stat?.size ?: request.entry.size.toLongOrNull()
        if (knownSize == null || knownSize > MAX_IMAGE_PREVIEW_BYTES) {
            return FilePreviewContent.Unsupported("file.preview.tooLarge", knownSize)
        }
        var directory: File? = null
        try {
            directory = createTempDirectory()
            val localName = localPreviewName(request.entry.name)
            downloadFull(request, localName, directory)
            coroutineContext.ensureActive()
            val downloaded = File(directory, localName)
            if (!downloaded.isFile) throw IOException("ADB did not create the preview file")
            return loadImage(downloaded, downloaded.length())
        } finally {
            directory?.let(::deleteTempDirectory)
        }
    }

    private suspend fun loadTextPreview(
        request: FilePreviewRequest,
        stat: RemoteFileStat?
    ): FilePreviewContent {
        val knownSize = stat?.size ?: request.entry.size.toLongOrNull()
        val needsPrefix = knownSize == null || knownSize > MAX_TEXT_PREVIEW_BYTES
        var directory: File? = null
        try {
            directory = createTempDirectory()
            val localName = localPreviewName(request.entry.name)
            if (needsPrefix) {
                val executable = checkNotNull(DeviceManager.adbExecutablePath.value) { "ADB is not configured" }
                DeviceRootAccess.downloadFilePrefix(
                    device = request.device,
                    executable = executable,
                    entry = request.entry,
                    localName = localName,
                    localDirectory = directory.path,
                    maxBytes = MAX_TEXT_PREVIEW_BYTES + 1L,
                    suFlavor = request.suFlavor
                )
            } else {
                downloadFull(request, localName, directory)
            }
            coroutineContext.ensureActive()
            val downloaded = File(directory, localName)
            if (!downloaded.isFile) throw IOException("ADB did not create the preview file")
            val reportedSize = knownSize ?: downloaded.length()
            val actualLength = downloaded.length()
            val truncated = reportedSize > MAX_TEXT_PREVIEW_BYTES || actualLength > MAX_TEXT_PREVIEW_BYTES
            return loadText(
                file = downloaded,
                reportedByteCount = if (truncated && knownSize == null) actualLength else reportedSize,
                truncated = truncated,
                version = stat?.version,
                device = request.device
            )
        } finally {
            directory?.let(::deleteTempDirectory)
        }
    }

    private suspend fun downloadFull(
        request: FilePreviewRequest,
        localName: String,
        directory: File
    ) {
        val executable = checkNotNull(DeviceManager.adbExecutablePath.value) { "ADB is not configured" }
        val entry = request.entry.copy(name = localName)
        val progress: (AdbTransferProgress) -> Unit = {}
        if (request.suFlavor != null) {
            DeviceRootAccess.downloadWithSu(
                device = request.device,
                executable = executable,
                files = listOf(entry),
                localDirectory = directory.path,
                suFlavor = request.suFlavor,
                onProgress = progress
            )
            return
        }
        AdbTransfer.download(
            device = request.device,
            executable = executable,
            files = listOf(entry),
            localDirectory = directory.path,
            onProgress = progress
        )
    }

    private fun createTempDirectory(): File {
        val tempRoot = checkNotNull(System.getProperty("java.io.tmpdir")) { "Temporary directory is unavailable" }
        val directory = File(tempRoot, "$TEMP_DIRECTORY_PREFIX${UUID.randomUUID()}")
        if (!directory.mkdirs()) throw IOException("Unable to create the preview directory")
        tempDirectories.add(directory)
        return directory
    }

    private fun deleteTempDirectory(directory: File) {
        directory.deleteRecursively()
        if (!directory.exists()) tempDirectories.remove(directory)
    }

    private fun localPreviewName(remoteName: String): String {
        val extension = remoteName.substringAfterLast('.', missingDelimiterValue = "")
            .filter(Char::isLetterOrDigit)
            .take(MAX_EXTENSION_LENGTH)
            .ifEmpty { FALLBACK_FILE_EXTENSION }
        return "preview-${UUID.randomUUID()}.$extension"
    }

    private fun loadText(
        file: File,
        reportedByteCount: Long,
        truncated: Boolean,
        version: DeviceFileVersion?,
        device: com.android.ddmlib.IDevice
    ): FilePreviewContent.Text {
        val bytes = file.inputStream().use { it.readNBytes(MAX_TEXT_PREVIEW_BYTES.toInt()) }
        val decoded = decodePreviewText(bytes, truncated)
        return FilePreviewContent.Text(
            text = decoded.text,
            lineCount = previewLineCount(decoded.text),
            charsetName = decoded.charsetName,
            truncated = truncated,
            byteCount = reportedByteCount,
            hasBom = decoded.hasBom,
            lineEnding = decoded.lineEnding,
            readOnlyReasonKey = decoded.readOnlyReasonKey,
            deviceVersion = version,
            loadedDevice = device
        )
    }

    private fun loadImage(file: File, byteCount: Long): FilePreviewContent {
        if (byteCount > MAX_IMAGE_PREVIEW_BYTES) {
            return FilePreviewContent.Unsupported("file.preview.tooLarge", byteCount)
        }
        val decoded = decodeWithImageIO(file) ?: decodeWithSkia(file)
        return FilePreviewContent.Image(
            bitmap = decoded.bitmap,
            width = decoded.width,
            height = decoded.height,
            byteCount = byteCount
        )
    }

    private fun decodeWithImageIO(file: File): DecodedImage? {
        val stream = try {
            ImageIO.createImageInputStream(file)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: InterruptedException) {
            throw exception
        } catch (_: Exception) {
            return null
        } ?: return null
        return try {
            stream.use { input ->
                val readers = ImageIO.getImageReaders(input)
                if (!readers.hasNext()) return@use null
                val reader = readers.next()
                try {
                    reader.setInput(input, true, true)
                    val width = reader.getWidth(0)
                    val height = reader.getHeight(0)
                    val parameter = reader.defaultReadParam
                    val largest = max(width, height).toLong()
                    val subsampling = ((largest + MAX_IMAGE_DIMENSION_PX - 1) / MAX_IMAGE_DIMENSION_PX)
                        .toInt()
                        .coerceAtLeast(MIN_SUBSAMPLING)
                    parameter.setSourceSubsampling(subsampling, subsampling, ARG_PLACEHOLDER, ARG_PLACEHOLDER)
                    val image = reader.read(0, parameter) ?: throw IOException("Unable to decode the preview image")
                    val bitmap = image.toComposeImageBitmap()
                    image.flush()
                    DecodedImage(bitmap, width, height)
                } finally {
                    reader.dispose()
                }
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: InterruptedException) {
            throw exception
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeWithSkia(file: File): DecodedImage {
        val bytes = file.readBytes()
        val data = Data.makeFromBytes(bytes)
        try {
            val codec = Codec.makeFromData(data)
            try {
                val originalWidth = codec.size.x
                val originalHeight = codec.size.y
                val target = fittedDimensions(originalWidth, originalHeight)
                val bitmap = Bitmap()
                val info = codec.imageInfo.withWidthHeight(target.width, target.height)
                if (!bitmap.allocPixels(info)) {
                    bitmap.close()
                    throw IOException("Unable to allocate the preview image")
                }
                try {
                    codec.readPixels(bitmap)
                    val image = SkiaImage.makeFromBitmap(bitmap)
                    try {
                        return DecodedImage(image.toComposeImageBitmap(), originalWidth, originalHeight)
                    } finally {
                        image.close()
                    }
                } finally {
                    bitmap.close()
                }
            } finally {
                codec.close()
            }
        } finally {
            data.close()
        }
    }

    private fun fittedDimensions(width: Int, height: Int): ScaledDimensions {
        val largest = max(width, height)
        if (largest <= MAX_IMAGE_DIMENSION_PX) return ScaledDimensions(width, height)
        val scale = MAX_IMAGE_DIMENSION_PX.toFloat() / largest
        return ScaledDimensions(
            (width * scale).roundToInt().coerceAtLeast(MIN_IMAGE_DIMENSION),
            (height * scale).roundToInt().coerceAtLeast(MIN_IMAGE_DIMENSION)
        )
    }

    private data class DecodedImage(
        val bitmap: ImageBitmap,
        val width: Int,
        val height: Int
    )

    private data class ScaledDimensions(
        val width: Int,
        val height: Int
    )
}
