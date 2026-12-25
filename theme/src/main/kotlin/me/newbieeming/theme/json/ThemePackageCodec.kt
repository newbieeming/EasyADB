package me.newbieeming.theme.json

import kotlinx.coroutines.CancellationException
import me.newbieeming.theme.ThemeAssetSource
import me.newbieeming.theme.ThemeAtmosphere
import me.newbieeming.theme.ThemeDefinition
import org.jetbrains.skia.Image as SkiaImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Paths
import java.security.MessageDigest
import java.util.Locale
import java.util.TreeMap
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

sealed interface ThemePackageParseResult {
    data class Success(val theme: ThemeDefinition, val assets: Map<String, ByteArray>) : ThemePackageParseResult
    data class Failure(val error: ThemeJsonError) : ThemePackageParseResult
}

object ThemePackageCodec {
    const val MAX_ZIP_ENTRIES = 16
    const val MAX_THEME_JSON_BYTES = 256 * 1024
    const val MAX_ASSET_BYTES = 5 * 1024 * 1024
    const val MAX_TOTAL_UNCOMPRESSED_BYTES = 16 * 1024 * 1024
    const val MAX_IMAGE_DIMENSION_PX = 2560
    val ALLOWED_ASSET_EXTENSIONS = setOf("png", "jpg", "jpeg", "webp")
    const val THEME_JSON_ENTRY = "theme.json"
    const val ASSETS_PREFIX = "assets/"

    private const val STREAM_BUFFER_SIZE = 8192
    private const val SHA256_ALGORITHM = "SHA-256"
    private const val MACOSX_DIR_NAME = "__MACOSX"
    private const val DETERMINISTIC_ZIP_TIME_MS = 0L
    private const val ZIP_MAGIC_LEN = 4
    private const val ZIP_MAGIC_0: Byte = 0x50
    private const val ZIP_MAGIC_1: Byte = 0x4B
    private const val ZIP_MAGIC_2: Byte = 0x03
    private const val ZIP_MAGIC_3: Byte = 0x04

    /**
     * 解析并严格校验 ZIP 主题包，防止路径穿越、非法目录结构、隐藏文件与解压炸弹
     *
     * @param zipBytes ZIP 主题包原始字节数组
     * @return 校验通过时返回主题定义与素材字节映射，否则返回具体 ThemeJsonError
     */
    fun parseZip(zipBytes: ByteArray): ThemePackageParseResult {
        if (!isZipHeader(zipBytes)) {
            return ThemePackageParseResult.Failure(ThemeJsonError.InvalidZipStructure("Not a valid ZIP archive"))
        }

        val state = ZipParseState()
        val readError = readZipEntries(zipBytes, state)
        if (readError != null) return ThemePackageParseResult.Failure(readError)

        val jsonBytes = state.themeJsonBytes
            ?: return ThemePackageParseResult.Failure(ThemeJsonError.MissingThemeJson)
        val jsonText = jsonBytes.toString(Charsets.UTF_8)

        val parsed = CustomThemeJsonCodec.parse(jsonText) { _, relativePath ->
            val assetBytes = state.assets[relativePath]
                ?: throw ThemeJsonParseAbort(ThemeJsonError.MissingAsset(relativePath))
            ThemeAssetSource.LocalFile(
                filePath = relativePath,
                exportAssetPath = relativePath,
                contentHash = sha256Hex(assetBytes)
            )
        }
        return when (parsed) {
            is ThemeParseResult.Failure -> ThemePackageParseResult.Failure(parsed.error)
            is ThemeParseResult.Success -> ThemePackageParseResult.Success(parsed.theme, state.assets)
        }
    }

    /**
     * 将包含图片素材的主题打包为确定性 ZIP 字节数组
     *
     * @param theme 待导出的主题定义
     * @param resolvedName 写入 theme.json 的展示名称
     * @param resolvedDescription 写入 theme.json 的描述文案
     * @param exportId 可选导出 ID
     * @return 包含 theme.json 与去重后 assets/ 图片的 ZIP 字节数组
     */
    fun encodeZip(
        theme: ThemeDefinition,
        resolvedName: String = theme.name,
        resolvedDescription: String = theme.description,
        exportId: String? = null
    ): ByteArray {
        val jsonText = CustomThemeJsonCodec.encode(
            theme = theme,
            resolvedName = resolvedName,
            resolvedDescription = resolvedDescription,
            exportId = exportId,
            stripImageAssets = false
        )
        val jsonBytes = jsonText.toByteArray(Charsets.UTF_8)
        require(jsonBytes.size <= MAX_THEME_JSON_BYTES) {
            "theme.json exceeds $MAX_THEME_JSON_BYTES bytes"
        }
        val assetEntries = collectAssetBytes(theme, jsonBytes.size.toLong())

        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zos ->
            writeZipEntry(zos, THEME_JSON_ENTRY, jsonBytes)
            for ((assetPath, bytes) in assetEntries) {
                writeZipEntry(zos, assetPath, bytes)
            }
        }
        return output.toByteArray()
    }

    internal fun isZipHeader(bytes: ByteArray): Boolean =
        bytes.size >= ZIP_MAGIC_LEN &&
            bytes[0] == ZIP_MAGIC_0 &&
            bytes[1] == ZIP_MAGIC_1 &&
            bytes[2] == ZIP_MAGIC_2 &&
            bytes[3] == ZIP_MAGIC_3

    internal fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance(SHA256_ALGORITHM).digest(bytes)
        val chars = CharArray(digest.size * 2)
        val hexDigits = "0123456789abcdef"
        for (i in digest.indices) {
            val value = digest[i].toInt() and 0xFF
            chars[i * 2] = hexDigits[value ushr 4]
            chars[i * 2 + 1] = hexDigits[value and 0x0F]
        }
        return String(chars)
    }

    /**
     * 按硬字节上限读取输入流，防止恶意大文件耗尽内存
     *
     * @param input 待读取的输入流
     * @param maxBytes 允许读取的最大字节数
     * @return 读取到的字节数组，超出上限时返回 null
     */
    internal fun readBoundedStream(input: InputStream, maxBytes: Int): ByteArray? {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > maxBytes) return null
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    internal fun collectAssetSources(atmosphere: ThemeAtmosphere?): List<ThemeAssetSource> {
        if (atmosphere == null) return emptyList()
        val sources = mutableListOf<ThemeAssetSource>()
        atmosphere.backdrop?.source?.let(sources::add)
        atmosphere.tabBadge?.image?.let(sources::add)
        return sources
    }

    private fun readZipEntries(zipBytes: ByteArray, state: ZipParseState): ThemeJsonError? {
        return try {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val error = processZipEntry(zis, entry, state)
                    // 出错时跳过 closeEntry，避免 JDK ZipInputStream 排空剩余解压数据放大解压炸弹
                    if (error != null) return error
                    zis.closeEntry()
                }
            }
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: ZipException) {
            ThemeJsonError.InvalidZipStructure(e.message ?: "Corrupted ZIP archive")
        } catch (e: Exception) {
            ThemeJsonError.InvalidZipStructure(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun processZipEntry(
        zis: ZipInputStream,
        entry: ZipEntry,
        state: ZipParseState
    ): ThemeJsonError? {
        state.entryCount++
        if (state.entryCount > MAX_ZIP_ENTRIES) {
            return ThemeJsonError.PackageTooLarge("ZIP entry count exceeds $MAX_ZIP_ENTRIES")
        }

        val name = entry.name
        val nameError = validateRawEntryName(name, state.seenEntriesLower)
        if (nameError != null) return nameError

        if (entry.isDirectory) {
            if (name != ASSETS_PREFIX) {
                return ThemeJsonError.InvalidZipStructure("Unexpected directory entry: $name")
            }
            return if (zis.read() != -1) {
                ThemeJsonError.InvalidZipStructure("Directory entry must not contain data: $name")
            } else {
                null
            }
        }

        return when {
            name == THEME_JSON_ENTRY -> readThemeJsonEntry(zis, state)
            isValidAssetEntryName(name) -> readAssetEntry(zis, name, state)
            else -> ThemeJsonError.InvalidZipStructure("Disallowed entry: $name")
        }
    }

    private fun validateRawEntryName(name: String, seenLower: MutableSet<String>): ThemeJsonError? {
        if (name.isEmpty()) return ThemeJsonError.InvalidZipStructure("Empty entry name")
        if (name.startsWith("/") || name.contains('\\') || name.contains('\u0000')) {
            return ThemeJsonError.InvalidZipStructure("Unsafe entry path: $name")
        }
        val segments = name.split('/').filter { it.isNotEmpty() }
        if (segments.any { it == ".." || it.startsWith(".") || it == MACOSX_DIR_NAME }) {
            return ThemeJsonError.InvalidZipStructure("Disallowed entry path: $name")
        }
        if (!seenLower.add(name.lowercase(Locale.ROOT))) {
            return ThemeJsonError.InvalidZipStructure("Duplicate entry: $name")
        }
        return null
    }

    private fun isValidAssetEntryName(name: String): Boolean {
        if (!name.startsWith(ASSETS_PREFIX)) return false
        val fileName = name.removePrefix(ASSETS_PREFIX)
        if (fileName.isEmpty() || fileName.contains('/')) return false
        val ext = fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase(Locale.ROOT)
        return ext in ALLOWED_ASSET_EXTENSIONS && CustomThemeJsonCodec.isSafeAssetRelativePath(name)
    }

    private fun readThemeJsonEntry(zis: ZipInputStream, state: ZipParseState): ThemeJsonError? {
        val bytes = readBoundedWithTotal(zis, MAX_THEME_JSON_BYTES, state, THEME_JSON_ENTRY)
            ?: return state.lastError
        if (bytes.isEmpty()) return ThemeJsonError.EmptyInput
        state.themeJsonBytes = bytes
        return null
    }

    private fun readAssetEntry(
        zis: ZipInputStream,
        entryName: String,
        state: ZipParseState
    ): ThemeJsonError? {
        val bytes = readBoundedWithTotal(zis, MAX_ASSET_BYTES, state, entryName)
            ?: return state.lastError
        val imageError = validateEncodedImage(entryName, bytes)
        if (imageError != null) return imageError
        state.assets[entryName] = bytes
        return null
    }

    // 永远不要信任 ZipEntry.size，必须基于真实解压字节流执行硬上限截断
    private fun readBoundedWithTotal(
        zis: ZipInputStream,
        entryLimit: Int,
        state: ZipParseState,
        entryName: String
    ): ByteArray? {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(STREAM_BUFFER_SIZE)
        var entryBytes = 0
        while (true) {
            val count = zis.read(buffer)
            if (count < 0) break
            entryBytes += count
            state.totalUncompressedBytes += count
            if (entryBytes > entryLimit) {
                state.lastError = ThemeJsonError.PackageTooLarge("$entryName exceeds $entryLimit bytes")
                return null
            }
            if (state.totalUncompressedBytes > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                state.lastError = ThemeJsonError.PackageTooLarge(
                    "Total uncompressed size exceeds $MAX_TOTAL_UNCOMPRESSED_BYTES bytes"
                )
                return null
            }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun validateEncodedImage(path: String, bytes: ByteArray): ThemeJsonError? {
        if (bytes.isEmpty()) return ThemeJsonError.InvalidAsset(path, "empty image file")
        return try {
            SkiaImage.makeFromEncoded(bytes).use { image ->
                if (image.width !in 1..MAX_IMAGE_DIMENSION_PX || image.height !in 1..MAX_IMAGE_DIMENSION_PX) {
                    ThemeJsonError.InvalidAsset(
                        path,
                        "image dimensions ${image.width}x${image.height} exceed ${MAX_IMAGE_DIMENSION_PX}px"
                    )
                } else {
                    null
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ThemeJsonError.InvalidAsset(path, e.message ?: "corrupted or unsupported image")
        }
    }

    private fun collectAssetBytes(theme: ThemeDefinition, manifestByteSize: Long): Map<String, ByteArray> {
        val collected = TreeMap<String, ByteArray>()
        val sourceEntriesLower = hashMapOf<String, Pair<String, String>>()
        var totalBytes = manifestByteSize

        val allSources = collectAssetSources(theme.light.atmosphere) + collectAssetSources(theme.dark.atmosphere)
        for (source in allSources) {
            val exportPath = source.exportAssetPath
            require(CustomThemeJsonCodec.isSafeAssetRelativePath(exportPath)) {
                "Unsafe export asset path: $exportPath"
            }
            val lowerPath = exportPath.lowercase(Locale.ROOT)
            val existing = sourceEntriesLower[lowerPath]
            if (existing != null) {
                if (existing.first == exportPath && existing.second == source.cacheKey) continue
                throw IllegalArgumentException("Conflicting assets mapped to the same export path: $exportPath")
            }

            val bytes = readSourceBytes(source)
                ?: error("Missing, tampered, or oversized asset for export: $exportPath")
            totalBytes += bytes.size
            require(totalBytes <= MAX_TOTAL_UNCOMPRESSED_BYTES) {
                "Total exported package size exceeds $MAX_TOTAL_UNCOMPRESSED_BYTES bytes"
            }
            sourceEntriesLower[lowerPath] = exportPath to source.cacheKey
            collected[exportPath] = bytes
        }
        return collected
    }

    private fun readSourceBytes(source: ThemeAssetSource): ByteArray? = when (source) {
        is ThemeAssetSource.Classpath -> {
            val stream = ThemePackageCodec::class.java.classLoader.getResourceAsStream(source.resourcePath)
                ?: return null
            val bytes = stream.use { readBoundedStream(it, MAX_ASSET_BYTES) } ?: return null
            bytes.takeIf { it.isNotEmpty() }
        }
        is ThemeAssetSource.LocalFile -> readVerifiedLocalAssetBytes(source)
    }

    private fun readVerifiedLocalAssetBytes(source: ThemeAssetSource.LocalFile): ByteArray? {
        if (source.contentHash.isEmpty()) return null
        val path = Paths.get(source.filePath)
        val parent = path.parent ?: return null
        if (Files.isSymbolicLink(parent) || !Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS)) return null
        val grandParent = parent.parent
        if (grandParent != null && Files.isSymbolicLink(grandParent)) return null
        if (Files.isSymbolicLink(path) || !Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return null

        val parentReal = runCatching { parent.toRealPath(LinkOption.NOFOLLOW_LINKS) }.getOrNull() ?: return null
        val fileReal = runCatching { path.toRealPath(LinkOption.NOFOLLOW_LINKS) }.getOrNull() ?: return null
        if (fileReal.parent != parentReal) return null

        val bytes = Files.newInputStream(fileReal, LinkOption.NOFOLLOW_LINKS).use {
            readBoundedStream(it, MAX_ASSET_BYTES)
        } ?: return null
        if (bytes.isEmpty()) return null
        return bytes.takeIf { sha256Hex(it).equals(source.contentHash, ignoreCase = true) }
    }

    private fun writeZipEntry(zos: ZipOutputStream, name: String, bytes: ByteArray) {
        val entry = ZipEntry(name).apply {
            time = DETERMINISTIC_ZIP_TIME_MS
        }
        zos.putNextEntry(entry)
        zos.write(bytes)
        zos.closeEntry()
    }

    private class ZipParseState {
        var entryCount: Int = 0
        var totalUncompressedBytes: Long = 0L
        val seenEntriesLower: MutableSet<String> = hashSetOf()
        var themeJsonBytes: ByteArray? = null
        val assets: LinkedHashMap<String, ByteArray> = linkedMapOf()
        var lastError: ThemeJsonError? = null
    }
}
