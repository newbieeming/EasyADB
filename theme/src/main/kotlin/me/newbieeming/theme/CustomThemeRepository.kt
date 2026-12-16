package me.newbieeming.theme

import me.newbieeming.theme.json.CustomThemeJsonCodec
import me.newbieeming.theme.json.ThemeParseResult
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption

sealed interface ThemeDeleteResult {
    data object Deleted : ThemeDeleteResult
    data object NotFound : ThemeDeleteResult
    data class Failed(val detail: String) : ThemeDeleteResult
}

class CustomThemeRepository(private val storageDir: File) {

    fun loadAll(): List<ThemeDefinition> {
        if (!storageDir.isDirectory) return emptyList()
        val files = listJsonFilesOrNull() ?: return emptyList()
        val loaded = linkedMapOf<String, ThemeDefinition>()
        for (file in files) {
            val parsed = (readThemeFile(file) as? FileInspectResult.Parsed)?.theme ?: continue
            loaded[parsed.id] = parsed
        }
        return loaded.values.toList()
    }

    fun save(theme: ThemeDefinition): File {
        require(!theme.isBuiltIn) { "Cannot save built-in theme to custom repository: ${theme.id}" }
        if (!storageDir.exists() && !storageDir.mkdirs()) {
            throw IOException("Failed to create theme directory: ${storageDir.absolutePath}")
        }
        if (!storageDir.isDirectory) {
            throw IOException("Theme storage path is not a directory: ${storageDir.absolutePath}")
        }

        val existingFiles = listJsonFilesOrNull()
            ?: throw IOException("Unable to list theme directory: ${storageDir.absolutePath}")

        val ownedPaths = mutableListOf<Path>()
        val otherOwnedPaths = hashSetOf<Path>()
        for (file in existingFiles) {
            val normalized = file.toPath().toAbsolutePath().normalize()
            when (val inspected = readThemeFile(file)) {
                is FileInspectResult.Parsed -> {
                    if (inspected.theme.id == theme.id) {
                        ownedPaths.add(normalized)
                    } else {
                        otherOwnedPaths.add(normalized)
                    }
                }
                is FileInspectResult.ReadError -> {
                    // Never clobber an unreadable file that may belong to another theme
                    otherOwnedPaths.add(normalized)
                }
                FileInspectResult.InvalidJson -> Unit
            }
        }

        val preferred = resolveSafePath(theme.id)
        val targetPath = when {
            preferred !in otherOwnedPaths && !Files.isSymbolicLink(preferred) -> preferred
            ownedPaths.isNotEmpty() -> ownedPaths.first()
            else -> resolveCollisionFreePath(theme.id, otherOwnedPaths)
        }

        val json = CustomThemeJsonCodec.encode(theme)
        val tmpPath = Files.createTempFile(storageDir.toPath(), ".easyadb-theme-", ".tmp")
        try {
            Files.writeString(tmpPath, json, Charsets.UTF_8)
            try {
                Files.move(tmpPath, targetPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmpPath, targetPath, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            runCatching { Files.deleteIfExists(tmpPath) }
        }

        // Remove any duplicate regular files inside storageDir that previously held the same theme ID
        for (dup in ownedPaths) {
            if (dup != targetPath && Files.isRegularFile(dup, LinkOption.NOFOLLOW_LINKS)) {
                Files.deleteIfExists(dup)
            }
        }
        return targetPath.toFile()
    }

    fun delete(themeId: String): ThemeDeleteResult {
        if (!storageDir.exists()) return ThemeDeleteResult.NotFound
        if (!storageDir.isDirectory) {
            return ThemeDeleteResult.Failed("Theme storage path is not a directory: ${storageDir.absolutePath}")
        }

        val files = listJsonFilesOrNull()
            ?: return ThemeDeleteResult.Failed("Unable to list theme directory: ${storageDir.absolutePath}")

        val matchingFiles = mutableListOf<File>()
        for (file in files) {
            when (val inspected = readThemeFile(file)) {
                is FileInspectResult.Parsed -> {
                    if (inspected.theme.id == themeId) matchingFiles.add(file)
                }
                is FileInspectResult.ReadError -> {
                    // Abort before mutating disk so partial deletes never desync memory and storage
                    return ThemeDeleteResult.Failed("${file.name}: ${inspected.detail}")
                }
                FileInspectResult.InvalidJson -> Unit
            }
        }

        if (matchingFiles.isEmpty()) return ThemeDeleteResult.NotFound

        for (file in matchingFiles) {
            try {
                Files.deleteIfExists(file.toPath())
            } catch (e: Exception) {
                return ThemeDeleteResult.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
        return ThemeDeleteResult.Deleted
    }

    fun clearAll(): Boolean {
        if (!storageDir.exists()) return true
        if (!storageDir.isDirectory) return false
        val files = listJsonFilesOrNull() ?: return false
        var allDeleted = true
        for (file in files) {
            val deleted = runCatching { Files.deleteIfExists(file.toPath()) }.getOrDefault(false)
            if (!deleted && file.exists()) {
                allDeleted = false
            }
        }
        return allDeleted
    }

    private sealed interface FileInspectResult {
        data class Parsed(val theme: ThemeDefinition) : FileInspectResult
        data object InvalidJson : FileInspectResult
        data class ReadError(val detail: String) : FileInspectResult
    }

    private fun listJsonFilesOrNull(): List<File>? {
        val raw = storageDir.listFiles { file ->
            file.extension.equals("json", ignoreCase = true) &&
                Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)
        } ?: return null
        return raw.sortedBy { it.name.lowercase() }
    }

    private fun readThemeFile(file: File): FileInspectResult {
        val text = try {
            file.readText(Charsets.UTF_8)
        } catch (e: Exception) {
            return FileInspectResult.ReadError(e.message ?: e.javaClass.simpleName)
        }
        return when (val parsed = CustomThemeJsonCodec.parse(text)) {
            is ThemeParseResult.Success -> FileInspectResult.Parsed(parsed.theme)
            is ThemeParseResult.Failure -> FileInspectResult.InvalidJson
        }
    }

    private fun resolveSafePath(themeId: String, suffix: String = ""): Path {
        val base = storageDir.toPath().toAbsolutePath().normalize()
        val fileKey = CustomThemeJsonCodec.safeFileKey(themeId)
        val path = base.resolve("$fileKey$suffix.json").normalize()
        check(path.parent == base) { "Invalid theme storage path for id: $themeId" }
        return path
    }

    private fun resolveCollisionFreePath(themeId: String, occupied: Set<Path>): Path {
        var index = 2
        while (true) {
            val candidate = resolveSafePath(themeId, "-$index")
            if (candidate !in occupied && !Files.isSymbolicLink(candidate)) return candidate
            index++
        }
    }
}
