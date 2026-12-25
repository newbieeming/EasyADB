package me.newbieeming.theme

import kotlinx.coroutines.CancellationException
import me.newbieeming.theme.json.CustomThemeJsonCodec
import me.newbieeming.theme.json.ThemeJsonError
import me.newbieeming.theme.json.ThemeJsonParseAbort
import me.newbieeming.theme.json.ThemePackageCodec
import me.newbieeming.theme.json.ThemeParseResult
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileVisitOption
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.BasicFileAttributes
import java.util.EnumSet
import java.util.Locale

sealed interface ThemeDeleteResult {
    data object Deleted : ThemeDeleteResult
    data object NotFound : ThemeDeleteResult
    data class Failed(val detail: String) : ThemeDeleteResult
}

internal class ThemeManifestTooLargeException(message: String) : IOException(message)

class CustomThemeRepository(private val storageDir: File) {

    private companion object {
        const val TEMP_JSON_PREFIX = ".easyadb-theme-"
        const val TEMP_JSON_SUFFIX = ".tmp"
        const val TEMP_PKG_PREFIX = ".easyadb-theme-pkg-"
        const val BACKUP_PKG_PREFIX = ".easyadb-theme-bak-"
        const val JSON_EXTENSION = "json"
        const val COLLISION_START_INDEX = 2
    }

    /**
     * 读取存储目录下所有合法的自定义主题（兼容单文件 JSON 与目录主题包）
     *
     * @return 去重后的自定义主题列表，损坏、不完整或软链接根目录下的条目会被安全跳过
     */
    fun loadAll(): List<ThemeDefinition> {
        val rootReal = resolveVerifiedStorageRootOrNull() ?: return emptyList()
        val entries = listStorageEntriesOrNull(rootReal) ?: return emptyList()
        val loaded = linkedMapOf<String, ThemeDefinition>()
        for (entry in entries) {
            val parsed = (inspectEntry(entry, rootReal, requireAssetsExist = true) as? EntryInspectResult.Parsed)?.theme
                ?: continue
            loaded[parsed.id] = parsed
        }
        return loaded.values.toList()
    }

    /**
     * 保存纯配置自定义主题为单文件 JSON，并在写入成功后清理同 ID 的旧文件或目录包
     *
     * @param theme 待保存的自定义主题定义
     * @return 写入的目标 JSON 文件
     */
    fun save(theme: ThemeDefinition): File {
        require(!theme.isBuiltIn) { "Cannot save built-in theme to custom repository: ${theme.id}" }
        require(!theme.hasAssets) { "Theme with image assets must be saved via savePackage: ${theme.id}" }
        val json = CustomThemeJsonCodec.encode(theme)
        val jsonBytes = json.toByteArray(Charsets.UTF_8)
        ensureManifestWithinLimit(jsonBytes.size)
        val rootReal = ensureStorageDirectory()

        val scan = scanOwnership(theme.id, rootReal)
        val preferred = resolveSafeJsonPath(rootReal, theme.id)
        val targetPath = chooseTargetPath(
            preferred = preferred,
            ownedEntries = scan.ownedEntries.filterIsInstance<StorageEntry.JsonFile>(),
            otherOwnedPaths = scan.otherOwnedPaths,
            fallback = { resolveCollisionFreeJsonPath(rootReal, theme.id, scan.otherOwnedPaths) }
        )

        val tmpPath = Files.createTempFile(rootReal, TEMP_JSON_PREFIX, TEMP_JSON_SUFFIX)
        try {
            Files.write(tmpPath, jsonBytes)
            moveReplacing(tmpPath, targetPath)
        } finally {
            runBestEffort { Files.deleteIfExists(tmpPath) }
        }

        // 写入已提交，旧条目清理采用尽力而为策略以避免状态回退
        removeOtherOwnedEntries(scan.ownedEntries, targetPath, rootReal)
        return targetPath.toFile()
    }

    /**
     * 保存包含图片素材的主题为目录包（theme-<id>/theme.json 与 assets/），并返回更新后的绝对路径定义
     *
     * @param theme 待保存的自定义主题定义
     * @param assets 相对路径到图片字节数组的映射
     * @return 素材引用已绑定到最终目录绝对路径与 SHA-256 哈希的主题定义
     */
    fun savePackage(theme: ThemeDefinition, assets: Map<String, ByteArray>): ThemeDefinition {
        require(!theme.isBuiltIn) { "Cannot save built-in theme to custom repository: ${theme.id}" }
        val hashes = validatePackageAssets(theme, assets)
        val rootReal = ensureStorageDirectory()

        val scan = scanOwnership(theme.id, rootReal)
        val preferred = resolveSafePackageDir(rootReal, theme.id)
        val targetDir = chooseTargetPath(
            preferred = preferred,
            ownedEntries = scan.ownedEntries.filterIsInstance<StorageEntry.PackageDir>(),
            otherOwnedPaths = scan.otherOwnedPaths,
            fallback = { resolveCollisionFreePackageDir(rootReal, theme.id, scan.otherOwnedPaths) }
        )

        val finalized = rebindThemeAssets(theme, targetDir, hashes)
        val manifestBytes = CustomThemeJsonCodec.encode(finalized).toByteArray(Charsets.UTF_8)
        ensureManifestWithinLimit(manifestBytes.size)

        val stagingDir = Files.createTempDirectory(rootReal, TEMP_PKG_PREFIX)
        val backupDir = try {
            writePackageContents(stagingDir, manifestBytes, assets)
            swapDirectoryAtomically(stagingDir, targetDir, rootReal)
        } finally {
            if (Files.exists(stagingDir, LinkOption.NOFOLLOW_LINKS)) {
                runBestEffort { deleteDirectorySafely(stagingDir, rootReal) }
            }
        }

        // 目标目录已提交，备份与重复旧条目清理按尽力而为处理，避免误报失败造成内存与磁盘不一致
        backupDir?.let { runBestEffort { deleteDirectorySafely(it, rootReal) } }
        removeOtherOwnedEntries(scan.ownedEntries, targetDir, rootReal)
        return finalized
    }

    /**
     * 按主题 ID 删除对应的单文件 JSON 或目录包，删除前校验归属权且不跟随外部软链接
     *
     * @param themeId 目标自定义主题 ID
     * @return 删除结果
     */
    fun delete(themeId: String): ThemeDeleteResult {
        val rawRoot = storageDir.toPath()
        if (Files.isSymbolicLink(rawRoot)) {
            return ThemeDeleteResult.Failed("Theme storage path cannot be a symlink: ${storageDir.absolutePath}")
        }
        if (!Files.exists(rawRoot, LinkOption.NOFOLLOW_LINKS)) return ThemeDeleteResult.NotFound
        val rootReal = resolveVerifiedStorageRootOrNull()
            ?: return ThemeDeleteResult.Failed("Theme storage path is not a directory: ${storageDir.absolutePath}")

        val entries = listStorageEntriesOrNull(rootReal)
            ?: return ThemeDeleteResult.Failed("Unable to list theme directory: ${storageDir.absolutePath}")

        val matchingEntries = mutableListOf<StorageEntry>()
        for (entry in entries) {
            when (val inspected = inspectEntry(entry, rootReal, requireAssetsExist = false)) {
                is EntryInspectResult.Parsed -> {
                    if (inspected.theme.id == themeId) matchingEntries.add(entry)
                }
                is EntryInspectResult.ReadError -> {
                    // 在修改磁盘前中止，防止部分删除导致内存与磁盘状态不一致
                    return ThemeDeleteResult.Failed("${entry.displayName}: ${inspected.detail}")
                }
                EntryInspectResult.Invalid -> Unit
            }
        }

        if (matchingEntries.isEmpty()) return ThemeDeleteResult.NotFound

        for (entry in matchingEntries) {
            try {
                deleteStorageEntry(entry, rootReal)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return ThemeDeleteResult.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
        return ThemeDeleteResult.Deleted
    }

    /**
     * 清空存储目录下所有非软链接的自定义主题文件与目录包
     *
     * @return 是否全部删除成功
     */
    fun clearAll(): Boolean {
        val rawRoot = storageDir.toPath()
        if (Files.isSymbolicLink(rawRoot)) return false
        if (!Files.exists(rawRoot, LinkOption.NOFOLLOW_LINKS)) return true
        val rootReal = resolveVerifiedStorageRootOrNull() ?: return false
        val entries = listStorageEntriesOrNull(rootReal) ?: return false
        var allDeleted = true
        for (entry in entries) {
            val failed = try {
                deleteStorageEntry(entry, rootReal)
                false
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                true
            }
            if (failed && Files.exists(entry.path, LinkOption.NOFOLLOW_LINKS)) {
                allDeleted = false
            }
        }
        return allDeleted
    }

    private sealed interface StorageEntry {
        val path: Path
        val displayName: String

        data class JsonFile(override val path: Path) : StorageEntry {
            override val displayName: String get() = path.fileName.toString()
        }

        data class PackageDir(override val path: Path) : StorageEntry {
            override val displayName: String get() = path.fileName.toString()
        }
    }

    private sealed interface EntryInspectResult {
        data class Parsed(val theme: ThemeDefinition) : EntryInspectResult
        data object Invalid : EntryInspectResult
        data class ReadError(val detail: String) : EntryInspectResult
    }

    private data class OwnershipScan(
        val ownedEntries: List<StorageEntry>,
        val otherOwnedPaths: Set<Path>
    )

    private fun ensureManifestWithinLimit(byteSize: Int) {
        if (byteSize > ThemePackageCodec.MAX_THEME_JSON_BYTES) {
            throw ThemeManifestTooLargeException(
                "Serialized theme.json exceeds ${ThemePackageCodec.MAX_THEME_JSON_BYTES} bytes"
            )
        }
    }

    private fun resolveVerifiedStorageRootOrNull(): Path? {
        val raw = storageDir.toPath()
        if (Files.isSymbolicLink(raw)) return null
        if (!Files.isDirectory(raw, LinkOption.NOFOLLOW_LINKS)) return null
        return try {
            raw.toRealPath(LinkOption.NOFOLLOW_LINKS)
        } catch (_: IOException) {
            null
        }
    }

    private fun ensureStorageDirectory(): Path {
        val raw = storageDir.toPath()
        if (Files.isSymbolicLink(raw)) {
            throw IOException("Theme storage path cannot be a symlink: ${storageDir.absolutePath}")
        }
        if (!Files.exists(raw, LinkOption.NOFOLLOW_LINKS)) {
            Files.createDirectories(raw)
        }
        return resolveVerifiedStorageRootOrNull()
            ?: throw IOException("Theme storage path is not a directory: ${storageDir.absolutePath}")
    }

    private fun isInternalTempName(name: String): Boolean =
        name.startsWith(TEMP_PKG_PREFIX) ||
            name.startsWith(BACKUP_PKG_PREFIX) ||
            (name.startsWith(TEMP_JSON_PREFIX) && name.endsWith(TEMP_JSON_SUFFIX))

    private fun listStorageEntriesOrNull(rootReal: Path): List<StorageEntry>? {
        val children = rootReal.toFile().listFiles() ?: return null
        val entries = mutableListOf<StorageEntry>()
        for (child in children) {
            val name = child.name
            if (isInternalTempName(name)) continue
            val path = child.toPath()
            if (Files.isSymbolicLink(path)) continue
            val childReal = resolveContainedChildOrNull(path, rootReal) ?: continue
            if (child.extension.equals(JSON_EXTENSION, ignoreCase = true) &&
                Files.isRegularFile(childReal, LinkOption.NOFOLLOW_LINKS)
            ) {
                entries.add(StorageEntry.JsonFile(childReal))
                continue
            }
            if (Files.isDirectory(childReal, LinkOption.NOFOLLOW_LINKS)) {
                val manifest = childReal.resolve(ThemePackageCodec.THEME_JSON_ENTRY)
                if (Files.isRegularFile(manifest, LinkOption.NOFOLLOW_LINKS) &&
                    resolveContainedChildOrNull(manifest, childReal) != null
                ) {
                    entries.add(StorageEntry.PackageDir(childReal))
                }
            }
        }
        return entries.sortedBy { it.displayName.lowercase(Locale.ROOT) }
    }

    private fun resolveContainedChildOrNull(child: Path, expectedParentReal: Path): Path? {
        if (Files.isSymbolicLink(child)) return null
        val childReal = try {
            child.toRealPath(LinkOption.NOFOLLOW_LINKS)
        } catch (_: IOException) {
            return null
        }
        return childReal.takeIf { it.parent == expectedParentReal }
    }

    private fun scanOwnership(themeId: String, rootReal: Path): OwnershipScan {
        val entries = listStorageEntriesOrNull(rootReal)
            ?: throw IOException("Unable to list theme directory: ${storageDir.absolutePath}")
        val owned = mutableListOf<StorageEntry>()
        val others = hashSetOf<Path>()
        for (entry in entries) {
            val normalized = entry.path.toAbsolutePath().normalize()
            when (val inspected = inspectEntry(entry, rootReal, requireAssetsExist = false)) {
                is EntryInspectResult.Parsed -> {
                    if (inspected.theme.id == themeId) owned.add(entry) else others.add(normalized)
                }
                is EntryInspectResult.ReadError -> {
                    // 不可读条目视为可能属于其他主题，避免误覆盖
                    others.add(normalized)
                }
                EntryInspectResult.Invalid -> {
                    // 无法确认归属的条目同样保护起来，避免误覆盖或删除用户目录
                    others.add(normalized)
                }
            }
        }
        return OwnershipScan(ownedEntries = owned, otherOwnedPaths = others)
    }

    private fun inspectEntry(entry: StorageEntry, rootReal: Path, requireAssetsExist: Boolean): EntryInspectResult {
        if (resolveContainedChildOrNull(entry.path, rootReal) == null) {
            return EntryInspectResult.Invalid
        }
        return when (entry) {
            is StorageEntry.JsonFile -> inspectJsonFile(entry.path)
            is StorageEntry.PackageDir -> inspectPackageDir(entry.path, requireAssetsExist)
        }
    }

    private fun inspectJsonFile(filePath: Path): EntryInspectResult {
        val text = try {
            Files.newInputStream(filePath, LinkOption.NOFOLLOW_LINKS).use { stream ->
                ThemePackageCodec.readBoundedStream(stream, ThemePackageCodec.MAX_THEME_JSON_BYTES)
                    ?.toString(Charsets.UTF_8)
                    ?: return EntryInspectResult.Invalid
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return EntryInspectResult.ReadError(e.message ?: e.javaClass.simpleName)
        }
        return when (val parsed = CustomThemeJsonCodec.parse(text)) {
            is ThemeParseResult.Success -> EntryInspectResult.Parsed(parsed.theme)
            is ThemeParseResult.Failure -> EntryInspectResult.Invalid
        }
    }

    private fun inspectPackageDir(packageDir: Path, requireAssetsExist: Boolean): EntryInspectResult {
        val manifestPath = packageDir.resolve(ThemePackageCodec.THEME_JSON_ENTRY)
        val manifestReal = resolveContainedChildOrNull(manifestPath, packageDir)
            ?: return EntryInspectResult.Invalid
        val text = try {
            Files.newInputStream(manifestReal, LinkOption.NOFOLLOW_LINKS).use { stream ->
                ThemePackageCodec.readBoundedStream(stream, ThemePackageCodec.MAX_THEME_JSON_BYTES)
                    ?.toString(Charsets.UTF_8)
                    ?: return EntryInspectResult.Invalid
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return EntryInspectResult.ReadError(e.message ?: e.javaClass.simpleName)
        }

        val parsed = CustomThemeJsonCodec.parse(text) { _, relativePath ->
            if (!requireAssetsExist) {
                ThemeAssetSource.LocalFile(
                    filePath = relativePath,
                    exportAssetPath = relativePath,
                    contentHash = ""
                )
            } else {
                resolvePackageAsset(packageDir, relativePath)
            }
        }
        return when (parsed) {
            is ThemeParseResult.Success -> EntryInspectResult.Parsed(parsed.theme)
            is ThemeParseResult.Failure -> EntryInspectResult.Invalid
        }
    }

    private fun resolvePackageAsset(packageDirReal: Path, relativePath: String): ThemeAssetSource.LocalFile {
        if (!CustomThemeJsonCodec.isSafeAssetRelativePath(relativePath)) {
            throw ThemeJsonParseAbort(ThemeJsonError.MissingAsset(relativePath))
        }
        val assetsDir = packageDirReal.resolve(ThemePackageCodec.ASSETS_PREFIX).normalize()
        val assetsDirReal = resolveContainedChildOrNull(assetsDir, packageDirReal)
            ?.takeIf { Files.isDirectory(it, LinkOption.NOFOLLOW_LINKS) }
            ?: throw ThemeJsonParseAbort(ThemeJsonError.MissingAsset(relativePath))
        val assetPath = packageDirReal.resolve(relativePath).normalize()
        val assetReal = resolveContainedChildOrNull(assetPath, assetsDirReal)
            ?.takeIf { Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }
            ?: throw ThemeJsonParseAbort(ThemeJsonError.MissingAsset(relativePath))
        val bytes = try {
            Files.newInputStream(assetReal, LinkOption.NOFOLLOW_LINKS).use { stream ->
                ThemePackageCodec.readBoundedStream(stream, ThemePackageCodec.MAX_ASSET_BYTES)
            }
        } catch (_: IOException) {
            null
        } ?: throw ThemeJsonParseAbort(ThemeJsonError.InvalidAsset(relativePath, "unreadable or oversized asset"))
        if (bytes.isEmpty()) {
            throw ThemeJsonParseAbort(ThemeJsonError.InvalidAsset(relativePath, "empty asset file"))
        }
        return ThemeAssetSource.LocalFile(
            filePath = assetReal.toString(),
            exportAssetPath = relativePath,
            contentHash = ThemePackageCodec.sha256Hex(bytes)
        )
    }

    private fun validatePackageAssets(
        theme: ThemeDefinition,
        assets: Map<String, ByteArray>
    ): Map<String, String> {
        val seenLower = hashSetOf<String>()
        val hashes = linkedMapOf<String, String>()
        var totalBytes = 0L
        for ((relativePath, bytes) in assets) {
            require(CustomThemeJsonCodec.isSafeAssetRelativePath(relativePath)) {
                "Unsafe asset path: $relativePath"
            }
            require(seenLower.add(relativePath.lowercase(Locale.ROOT))) {
                "Duplicate asset path: $relativePath"
            }
            require(bytes.isNotEmpty() && bytes.size <= ThemePackageCodec.MAX_ASSET_BYTES) {
                "Asset size out of bounds for $relativePath: ${bytes.size}"
            }
            totalBytes += bytes.size
            require(totalBytes <= ThemePackageCodec.MAX_TOTAL_UNCOMPRESSED_BYTES) {
                "Total package asset size exceeds ${ThemePackageCodec.MAX_TOTAL_UNCOMPRESSED_BYTES} bytes"
            }
            hashes[relativePath] = ThemePackageCodec.sha256Hex(bytes)
        }

        val referenced = ThemePackageCodec.collectAssetSources(theme.light.atmosphere) +
            ThemePackageCodec.collectAssetSources(theme.dark.atmosphere)
        for (source in referenced) {
            require(source.exportAssetPath in hashes) {
                "Referenced asset missing from package map: ${source.exportAssetPath}"
            }
        }
        return hashes
    }

    private fun rebindThemeAssets(
        theme: ThemeDefinition,
        targetDir: Path,
        hashes: Map<String, String>
    ): ThemeDefinition {
        val normalizedDir = targetDir.toAbsolutePath().normalize()
        fun rebindSource(source: ThemeAssetSource): ThemeAssetSource {
            val exportPath = source.exportAssetPath
            val hash = hashes[exportPath] ?: error("Missing hash for asset: $exportPath")
            val finalPath = normalizedDir.resolve(exportPath).normalize()
            check(finalPath.startsWith(normalizedDir)) { "Invalid target asset path: $exportPath" }
            return ThemeAssetSource.LocalFile(
                filePath = finalPath.toString(),
                exportAssetPath = exportPath,
                contentHash = hash
            )
        }

        fun rebindAtmosphere(atmosphere: ThemeAtmosphere?): ThemeAtmosphere? {
            if (atmosphere == null) return null
            val backdrop = atmosphere.backdrop?.let { it.copy(source = rebindSource(it.source)) }
            val tabBadge = atmosphere.tabBadge?.let { badge ->
                badge.copy(image = badge.image?.let(::rebindSource))
            }
            return atmosphere.copy(backdrop = backdrop, tabBadge = tabBadge)
        }

        return theme.copy(
            light = theme.light.copy(atmosphere = rebindAtmosphere(theme.light.atmosphere)),
            dark = theme.dark.copy(atmosphere = rebindAtmosphere(theme.dark.atmosphere))
        )
    }

    private fun writePackageContents(
        stagingDir: Path,
        manifestBytes: ByteArray,
        assets: Map<String, ByteArray>
    ) {
        if (assets.isNotEmpty()) {
            val assetsDir = stagingDir.resolve(ThemePackageCodec.ASSETS_PREFIX)
            Files.createDirectories(assetsDir)
            for ((relativePath, bytes) in assets) {
                val dest = stagingDir.resolve(relativePath).normalize()
                check(dest.parent == assetsDir) { "Invalid staging asset path: $relativePath" }
                Files.write(dest, bytes)
            }
        }
        Files.write(stagingDir.resolve(ThemePackageCodec.THEME_JSON_ENTRY), manifestBytes)
    }

    private fun swapDirectoryAtomically(stagingDir: Path, targetDir: Path, rootReal: Path): Path? {
        if (!Files.exists(targetDir, LinkOption.NOFOLLOW_LINKS)) {
            moveReplacing(stagingDir, targetDir)
            return null
        }
        if (resolveContainedChildOrNull(targetDir, rootReal) == null ||
            !Files.isDirectory(targetDir, LinkOption.NOFOLLOW_LINKS)
        ) {
            throw IOException("Refusing to overwrite non-directory or symlink path: $targetDir")
        }
        val backupPath = rootReal.resolve("$BACKUP_PKG_PREFIX${System.nanoTime()}")
        moveReplacing(targetDir, backupPath)
        try {
            moveReplacing(stagingDir, targetDir)
        } catch (e: CancellationException) {
            runBestEffort { moveReplacing(backupPath, targetDir) }
            throw e
        } catch (e: Exception) {
            runBestEffort { moveReplacing(backupPath, targetDir) }
            throw e
        }
        return backupPath
    }

    private fun moveReplacing(source: Path, target: Path) {
        try {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source, target, StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private fun removeOtherOwnedEntries(ownedEntries: List<StorageEntry>, keepPath: Path, rootReal: Path) {
        val normalizedKeep = keepPath.toAbsolutePath().normalize()
        for (entry in ownedEntries) {
            if (entry.path.toAbsolutePath().normalize() == normalizedKeep) continue
            runBestEffort { deleteStorageEntry(entry, rootReal) }
        }
    }

    private fun deleteStorageEntry(entry: StorageEntry, rootReal: Path) {
        val targetReal = resolveContainedChildOrNull(entry.path, rootReal) ?: return
        when (entry) {
            is StorageEntry.JsonFile -> {
                if (Files.isRegularFile(targetReal, LinkOption.NOFOLLOW_LINKS)) {
                    Files.deleteIfExists(targetReal)
                }
            }
            is StorageEntry.PackageDir -> deleteDirectorySafely(targetReal, rootReal)
        }
    }

    private fun deleteDirectorySafely(dir: Path, rootReal: Path) {
        val targetReal = resolveContainedChildOrNull(dir, rootReal) ?: return
        if (!Files.exists(targetReal, LinkOption.NOFOLLOW_LINKS)) return
        Files.walkFileTree(
            targetReal,
            EnumSet.noneOf(FileVisitOption::class.java),
            Int.MAX_VALUE,
            object : SimpleFileVisitor<Path>() {
                override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                    Files.deleteIfExists(file)
                    return FileVisitResult.CONTINUE
                }

                override fun postVisitDirectory(subDir: Path, exc: IOException?): FileVisitResult {
                    if (exc != null) throw exc
                    Files.deleteIfExists(subDir)
                    return FileVisitResult.CONTINUE
                }
            }
        )
    }

    private fun chooseTargetPath(
        preferred: Path,
        ownedEntries: List<StorageEntry>,
        otherOwnedPaths: Set<Path>,
        fallback: () -> Path
    ): Path {
        val normalizedPreferred = preferred.toAbsolutePath().normalize()
        val ownedNormalized = ownedEntries.mapTo(hashSetOf()) { it.path.toAbsolutePath().normalize() }
        val preferredExists = Files.exists(preferred, LinkOption.NOFOLLOW_LINKS)
        val canUsePreferred = normalizedPreferred !in otherOwnedPaths &&
            !Files.isSymbolicLink(preferred) &&
            (!preferredExists || normalizedPreferred in ownedNormalized)
        return when {
            canUsePreferred -> preferred
            ownedEntries.isNotEmpty() -> ownedEntries.first().path
            else -> fallback()
        }
    }

    private fun resolveSafeJsonPath(rootReal: Path, themeId: String, suffix: String = ""): Path {
        val fileKey = CustomThemeJsonCodec.safeFileKey(themeId)
        val path = rootReal.resolve("$fileKey$suffix.$JSON_EXTENSION").normalize()
        check(path.parent == rootReal) { "Invalid theme storage path for id: $themeId" }
        return path
    }

    private fun resolveSafePackageDir(rootReal: Path, themeId: String, suffix: String = ""): Path {
        val fileKey = CustomThemeJsonCodec.safeFileKey(themeId)
        val path = rootReal.resolve("$fileKey$suffix").normalize()
        check(path.parent == rootReal) { "Invalid theme package path for id: $themeId" }
        return path
    }

    private fun resolveCollisionFreeJsonPath(rootReal: Path, themeId: String, occupied: Set<Path>): Path {
        var index = COLLISION_START_INDEX
        while (true) {
            val candidate = resolveSafeJsonPath(rootReal, themeId, "-$index")
            if (candidate !in occupied &&
                !Files.exists(candidate, LinkOption.NOFOLLOW_LINKS) &&
                !Files.isSymbolicLink(candidate)
            ) {
                return candidate
            }
            index++
        }
    }

    private fun resolveCollisionFreePackageDir(rootReal: Path, themeId: String, occupied: Set<Path>): Path {
        var index = COLLISION_START_INDEX
        while (true) {
            val candidate = resolveSafePackageDir(rootReal, themeId, "-$index")
            if (candidate !in occupied &&
                !Files.exists(candidate, LinkOption.NOFOLLOW_LINKS) &&
                !Files.isSymbolicLink(candidate)
            ) {
                return candidate
            }
            index++
        }
    }

    private inline fun runBestEffort(block: () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 清理阶段忽略非取消异常，避免覆盖主流程结果
        }
    }
}
