package me.newbieeming.module

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import me.newbieeming.appStorageAbsolutePath
import me.newbieeming.util.PreferencesUtil
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.zip.ZipFile
import org.jetbrains.skiko.hostOs
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardOpenOption.CREATE_NEW
import java.security.MessageDigest
import java.util.HexFormat
import java.util.zip.GZIPInputStream
import javax.net.ssl.HttpsURLConnection

internal enum class ManagedTool(val folder: String, val title: String, val command: String) {
    PlatformTools("platform-tools", "Android SDK Platform-Tools", "adb"),
    Scrcpy("scrcpy", "scrcpy", "scrcpy");

    val executableName get() = if (hostOs.isWindows) "$command.exe" else command
    val preferenceKey get() = "settings.tools.$folder"
}

internal sealed interface ToolInstallProgress {
    data class Downloading(val fraction: Float?) : ToolInstallProgress
    data object Extracting : ToolInstallProgress
}

internal data class ToolArchive(val url: String, val isZip: Boolean, val sha256: String? = null)

internal object ManagedTools {
    private val root get() = Path.of(appStorageAbsolutePath, "tools").toAbsolutePath().normalize()

    fun installedPath(tool: ManagedTool): String? {
        val saved = PreferencesUtil.get(tool.preferenceKey, "")
        if (saved.isBlank()) return null
        return runCatching {
            val path = Path.of(saved)
            if (path.fileName.toString() != tool.executableName || !Files.isRegularFile(path, NOFOLLOW_LINKS) ||
                !hostOs.isWindows && !Files.isExecutable(path)
            ) return null
            path.toRealPath().toString()
        }.getOrNull()
    }

    fun selectLocalFolder(tool: ManagedTool, directory: Path): String {
        val dir = directory.toAbsolutePath().normalize()
        if (!Files.isDirectory(dir, NOFOLLOW_LINKS)) {
            throw IOException("Selected path is not a directory")
        }
        val executable = Files.walk(dir, 2).use { paths ->
            paths.filter { path ->
                path.fileName.toString() == tool.executableName &&
                    Files.isRegularFile(path, NOFOLLOW_LINKS) &&
                    (hostOs.isWindows || Files.isExecutable(path))
            }.findFirst().orElseThrow {
                IOException("${tool.executableName} was not found in the selected folder")
            }
        }
        return executable.toRealPath().toString().also { path ->
            PreferencesUtil.set(tool.preferenceKey, path)
        }
    }

    fun archive(tool: ManagedTool): ToolArchive? {
        val architecture = System.getProperty("os.arch").lowercase()
        val x64 = architecture in setOf("amd64", "x86_64")
        val arm64 = architecture in setOf("aarch64", "arm64")
        if (tool == ManagedTool.PlatformTools) {
            val platform = when {
                hostOs.isWindows -> "windows"
                hostOs.isMacOS -> "darwin"
                hostOs.isLinux && x64 -> "linux"
                else -> return null
            }
            return ToolArchive("https://dl.google.com/android/repository/platform-tools-latest-$platform.zip", isZip = true)
        }

        // Asset IDs and checksums from the official scrcpy v5.0.1 release.
        val (assetId, checksum) = when {
            hostOs.isWindows && x64 -> 620992965 to "b12a2c4ee8be317422451fc7dcf8ee20a71b5ea7ef9ad73ddd825a25316227a5"
            hostOs.isWindows && arm64 -> 620993016 to "16c3fc2068df64946f670e3504b4752073ebae47a416a45b46e79a5ab19c689b"
            hostOs.isWindows && architecture in setOf("x86", "i386") ->
                620992917 to "0cb65ebf1bce892fa4d1502d699af0c7a1a7f24d7febcb9ef72894e3f23fc2ad"
            hostOs.isMacOS && x64 -> 620992832 to "31a5467a9e907f162b093267cbbab1276b15c6e709c2ea8159566a8d165beb50"
            hostOs.isMacOS && arm64 -> 620992787 to "33611e51977a8289e2e124b220f727895181ef2eb9060e0987a4dc2db9cf0d6b"
            hostOs.isLinux && x64 -> 620992699 to "9f969d30cc574816077edecda65719c1c70b0aee1df1ba5fa00779ac07b8fd6e"
            else -> return null
        }
        return ToolArchive(
            "https://api.github.com/repos/Genymobile/scrcpy/releases/assets/$assetId",
            isZip = hostOs.isWindows,
            sha256 = checksum
        )
    }

    suspend fun install(tool: ManagedTool, onProgress: (ToolInstallProgress) -> Unit): String =
        runInterruptible(Dispatchers.IO) {
            val archive = archive(tool) ?: throw IOException("No archive for this system")
            val toolsRoot = Files.createDirectories(root).toRealPath()
            val staging = Files.createTempDirectory(toolsRoot, ".incoming-")
            try {
                val downloaded = staging.resolve("download")
                download(archive, downloaded, onProgress)
                onProgress(ToolInstallProgress.Extracting)
                val payload = Files.createDirectory(staging.resolve("contents"))
                extractToolArchive(downloaded, payload, archive.isZip)
                val executable = Files.walk(payload).use { paths ->
                    paths.filter { path ->
                        path.fileName.toString() == tool.executableName && Files.isRegularFile(path, NOFOLLOW_LINKS)
                    }.findFirst().orElseThrow { IOException("${tool.executableName} was not found in the archive") }
                }
                if (!hostOs.isWindows && !executable.toFile().setExecutable(true)) {
                    throw IOException("Unable to make ${tool.executableName} executable")
                }
                if (Thread.currentThread().isInterrupted) throw InterruptedException()
                installExtractedTool(payload, toolsRoot, tool.folder, executable, staging).toString().also { path ->
                    PreferencesUtil.set(tool.preferenceKey, path)
                }
            } finally {
                staging.toFile().deleteRecursively()
            }
        }

    private fun download(archive: ToolArchive, destination: Path, onProgress: (ToolInstallProgress) -> Unit) {
        val connection = URI(archive.url).toURL().openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("User-Agent", "EasyADB")
            connection.setRequestProperty("Accept", "application/octet-stream")
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
            val total = connection.contentLengthLong
            if (total > MAX_DOWNLOAD_BYTES) throw IOException("Download is too large")
            val digest = archive.sha256?.let { MessageDigest.getInstance("SHA-256") }
            connection.inputStream.use { input ->
                val stream = if (digest == null) input else java.security.DigestInputStream(input, digest)
                Files.newOutputStream(destination, CREATE_NEW).use { output ->
                    val copied = copyLimited(stream, output, MAX_DOWNLOAD_BYTES) { bytes ->
                        onProgress(ToolInstallProgress.Downloading(
                            if (total > 0) ((bytes * 100 / total).coerceAtMost(100L) / 100f) else null
                        ))
                    }
                    if (total >= 0 && copied != total) throw IOException("The download was incomplete")
                }
            }
            if (digest != null && HexFormat.of().formatHex(digest.digest()) != archive.sha256) {
                throw IOException("The downloaded file did not match the published checksum")
            }
        } finally {
            connection.disconnect()
        }
    }
}

private const val MAX_DOWNLOAD_BYTES = 128L * 1024 * 1024
private const val MAX_EXTRACTED_BYTES = 512L * 1024 * 1024

internal fun installExtractedTool(
    payload: Path,
    toolsRoot: Path,
    fallbackFolder: String,
    executable: Path,
    staging: Path
): Path {
    val topEntries = Files.list(payload).use { it.toList() }
    val singleTopDir = topEntries.singleOrNull()?.takeIf { Files.isDirectory(it, NOFOLLOW_LINKS) }
    val sourceDir = singleTopDir ?: payload
    val targetName = singleTopDir?.fileName?.toString()
        ?.takeIf { it.isNotBlank() && it != "." && it != ".." }
        ?: fallbackFolder
    val install = toolsRoot.resolve(targetName)
    val relativeExecutable = sourceDir.relativize(executable)

    val backup = if (Files.exists(install, NOFOLLOW_LINKS)) {
        staging.resolve("backup").also { movePath(install, it) }
    } else {
        null
    }
    try {
        movePath(sourceDir, install)
    } catch (throwable: Throwable) {
        if (backup != null && !Files.exists(install, NOFOLLOW_LINKS)) {
            runCatching { movePath(backup, install) }
        }
        throw throwable
    }
    return install.resolve(relativeExecutable)
}

private fun movePath(source: Path, target: Path) {
    try {
        Files.move(source, target, ATOMIC_MOVE)
    } catch (_: AtomicMoveNotSupportedException) {
        Files.move(source, target)
    }
}

internal fun extractToolArchive(archive: Path, directory: Path, isZip: Boolean) {
    val root = directory.toAbsolutePath().normalize()
    var remaining = MAX_EXTRACTED_BYTES
    var entries = 0

    fun extract(name: String, isDirectory: Boolean, mode: Int, input: () -> InputStream) {
        if (++entries > 4096) throw IOException("Archive has too many entries")
        if (name.isEmpty() || name.startsWith('/') || '\\' in name || ':' in name || ".." in name.split('/')) {
            throw IOException("Unsafe archive entry")
        }
        val target = root.resolve(name).normalize()
        if (!target.startsWith(root) || target == root && !isDirectory) throw IOException("Unsafe archive entry")
        if (isDirectory) {
            Files.createDirectories(target)
        } else {
            Files.createDirectories(target.parent)
            Files.newOutputStream(target, CREATE_NEW).use { output ->
                val source = input()
                remaining -= if (isZip) source.use { copyLimited(it, output, remaining) } else copyLimited(source, output, remaining)
            }
            if (!hostOs.isWindows && mode and 0b001_001_001 != 0) target.toFile().setExecutable(true)
        }
    }

    if (isZip) {
        ZipFile.builder().setPath(archive).get().use { zip ->
            for (entry in zip.entries.asSequence()) {
                if (entry.isUnixSymlink || entry.isDirectory && entry.size != 0L) {
                    throw IOException("Archive contains an unsupported file type")
                }
                extract(entry.name, entry.isDirectory, entry.unixMode) { zip.getInputStream(entry) }
            }
        }
    } else {
        Files.newInputStream(archive).use { compressed ->
            TarArchiveInputStream(GZIPInputStream(compressed)).use { tar ->
                while (true) {
                    val entry = tar.nextEntry ?: break
                    if (entry.isLink || entry.isSymbolicLink || !entry.isFile && !entry.isDirectory ||
                        entry.isDirectory && entry.size != 0L
                    ) {
                        throw IOException("Archive contains an unsupported file type")
                    }
                    extract(entry.name, entry.isDirectory, entry.mode) { tar }
                }
            }
        }
    }
}

private fun copyLimited(input: InputStream, output: OutputStream, limit: Long, onBytes: (Long) -> Unit = {}): Long {
    val buffer = ByteArray(64 * 1024)
    var copied = 0L
    while (true) {
        if (Thread.currentThread().isInterrupted) throw InterruptedException()
        val count = input.read(buffer)
        if (count < 0) return copied
        copied += count
        if (copied > limit) throw IOException("Archive size limit exceeded")
        output.write(buffer, 0, count)
        onBytes(copied)
    }
}
