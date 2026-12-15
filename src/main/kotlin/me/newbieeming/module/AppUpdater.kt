package me.newbieeming.module

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import me.newbieeming.appStorageAbsolutePath
import org.apache.commons.compress.archivers.zip.ZipFile
import org.jetbrains.skiko.OS
import org.jetbrains.skiko.hostOs
import java.awt.Desktop
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.TRUNCATE_EXISTING
import java.nio.file.StandardOpenOption.WRITE
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.HexFormat
import javax.net.ssl.HttpsURLConnection

internal data class GitHubRelease(
    @SerializedName("tag_name") val tagName: String = "",
    @SerializedName("name") val name: String = "",
    @SerializedName("body") val body: String = "",
    @SerializedName("html_url") val htmlUrl: String = "",
    @SerializedName("published_at") val publishedAt: String = "",
    @SerializedName("draft") val draft: Boolean = false,
    @SerializedName("prerelease") val prerelease: Boolean = false,
    @SerializedName("assets") val assets: List<GitHubAsset> = emptyList()
)

internal data class GitHubAsset(
    @SerializedName("name") val name: String = "",
    @SerializedName("browser_download_url") val browserDownloadUrl: String = "",
    @SerializedName("content_type") val contentType: String = "",
    @SerializedName("size") val size: Long = 0L,
    @SerializedName("digest") val digest: String? = null
)

internal data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: String? = null
) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        if (preRelease == other.preRelease) return 0
        if (preRelease == null) return 1
        if (other.preRelease == null) return -1
        val leftParts = preRelease.split('.')
        val rightParts = other.preRelease.split('.')
        val max = maxOf(leftParts.size, rightParts.size)
        for (i in 0 until max) {
            val l = leftParts.getOrNull(i) ?: return -1
            val r = rightParts.getOrNull(i) ?: return 1
            val lNum = l.toIntOrNull()
            val rNum = r.toIntOrNull()
            val cmp = when {
                lNum != null && rNum != null -> lNum.compareTo(rNum)
                lNum != null -> -1
                rNum != null -> 1
                else -> l.compareTo(r)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }

    companion object {
        fun parse(raw: String): SemVer? {
            val cleaned = raw.trim().removePrefix("v").removePrefix("V").substringBefore('+').trim()
            if (cleaned.isEmpty()) return null
            val dashIndex = cleaned.indexOf('-')
            val core = if (dashIndex >= 0) cleaned.substring(0, dashIndex) else cleaned
            val pre = if (dashIndex >= 0) cleaned.substring(dashIndex + 1).takeIf { it.isNotBlank() } else null
            val segments = core.split('.')
            if (segments.isEmpty() || segments.size > 4) return null
            val numbers = segments.map { it.toIntOrNull() ?: return null }
            if (numbers.any { it < 0 }) return null
            return SemVer(
                major = numbers.getOrElse(0) { 0 },
                minor = numbers.getOrElse(1) { 0 },
                patch = numbers.getOrElse(2) { 0 },
                preRelease = pre
            )
        }
    }
}

internal enum class InstallKind {
    WindowsPortable,
    WindowsMsi,
    MacOsDmg,
    MacOsPortable,
    LinuxDeb,
    LinuxPortable,
    DevOrUnknown
}

internal data class UpdateInfo(
    val version: String,
    val tagName: String,
    val title: String,
    val releaseNotes: String,
    val htmlUrl: String,
    val publishedAt: String,
    val prerelease: Boolean,
    val asset: GitHubAsset?,
    val sha256: String?,
    val installKind: InstallKind
)

internal sealed interface UpdateCheckResult {
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data class UpdateAvailable(val info: UpdateInfo) : UpdateCheckResult
    data object NoReleasesYet : UpdateCheckResult
    data class Error(val message: String) : UpdateCheckResult
}

internal data class UpdateDownloadProgress(
    val downloadedBytes: Long,
    val totalBytes: Long
) {
    val fraction: Float?
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
}

internal sealed interface InstallOutcome {
    data object Restarting : InstallOutcome
    data object ExitToInstall : InstallOutcome
    data class OpenedExternal(val file: Path) : InstallOutcome
}

internal enum class InstallAction {
    SelfUpdateAndRestart,
    LaunchInstallerAndExit,
    OpenExternalInstaller,
    OpenDownloadedFile
}

internal object AppUpdater {
    private const val OWNER = "newbieeming"
    private const val REPO = "EasyADB"
    private const val API_BASE = "https://api.github.com/repos/$OWNER/$REPO"
    private const val RELEASES_PAGE = "https://github.com/$OWNER/$REPO/releases"
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val MAX_REDIRECTS = 5

    private val gson = Gson()
    private val updatesDir: Path
        get() = Path.of(appStorageAbsolutePath, "updates").toAbsolutePath().normalize()

    fun releasesPageUrl(): String = RELEASES_PAGE

    fun cleanupStaleFiles() {
        runCatching {
            if (!Files.isDirectory(updatesDir)) return
            val cutoff = System.currentTimeMillis() - 7L * 24L * 3600L * 1000L
            Files.list(updatesDir).use { stream ->
                stream.forEach { path ->
                    val name = path.fileName.toString()
                    val lastMod = runCatching { Files.getLastModifiedTime(path).toMillis() }.getOrDefault(0L)
                    if (name.endsWith(".part") || (Files.isRegularFile(path) && lastMod in 1 until cutoff)) {
                        Files.deleteIfExists(path)
                    }
                }
            }
        }
    }

    fun currentExecutablePath(): Path? = runCatching {
        ProcessHandle.current().info().command().orElse(null)?.let { Path.of(it).toAbsolutePath().normalize() }
    }.getOrNull()

    fun detectInstallKind(
        os: OS = hostOs,
        executablePath: Path? = currentExecutablePath()
    ): InstallKind {
        val exeName = executablePath?.fileName?.toString()?.lowercase().orEmpty()
        val full = executablePath?.toString()?.lowercase().orEmpty()
        val isBundledApp = exeName.startsWith("easyadb")
        if (!isBundledApp) return InstallKind.DevOrUnknown
        return when {
            os.isWindows -> {
                val programFiles = listOfNotNull(
                    System.getenv("ProgramFiles"),
                    System.getenv("ProgramFiles(x86)")
                ).map { Path.of(it).toAbsolutePath().normalize() }
                val inProgramFiles = executablePath != null && programFiles.any { executablePath.startsWith(it) }
                val parentWritable = executablePath?.parent?.let { Files.isWritable(it) } ?: false
                if (!inProgramFiles && parentWritable) InstallKind.WindowsPortable else InstallKind.WindowsMsi
            }
            os.isMacOS -> {
                if (full.contains("/applications/")) InstallKind.MacOsDmg else InstallKind.MacOsPortable
            }
            os.isLinux -> {
                if (full.startsWith("/opt/")) InstallKind.LinuxDeb else InstallKind.LinuxPortable
            }
            else -> InstallKind.DevOrUnknown
        }
    }

    fun hostArchTag(archRaw: String = System.getProperty("os.arch")): String {
        return when (archRaw.lowercase()) {
            "amd64", "x86_64" -> "x64"
            "aarch64", "arm64" -> "arm64"
            else -> archRaw.lowercase()
        }
    }

    fun selectBestAsset(
        assets: List<GitHubAsset>,
        os: OS = hostOs,
        arch: String = hostArchTag(),
        installKind: InstallKind = detectInstallKind(os)
    ): GitHubAsset? {
        val candidates = assets.filter {
            val n = it.name.lowercase()
            !n.endsWith(".sha256") && n != "checksums.txt" && !n.endsWith(".sig") && !n.endsWith(".asc")
        }
        if (candidates.isEmpty()) return null

        val osToken = when {
            os.isWindows -> "windows"
            os.isMacOS -> "macos"
            os.isLinux -> "linux"
            else -> return null
        }

        val portable = candidates.firstOrNull {
            val n = it.name.lowercase()
            n.contains("-$osToken-$arch-portable.zip")
        } ?: candidates.firstOrNull {
            val n = it.name.lowercase()
            n.contains("-$osToken-") && n.endsWith("-portable.zip")
        }

        val installerExt = when {
            os.isWindows -> ".msi"
            os.isMacOS -> ".dmg"
            os.isLinux -> ".deb"
            else -> ""
        }
        val installer = candidates.firstOrNull { it.name.lowercase().endsWith(installerExt) }

        return when (installKind) {
            InstallKind.WindowsPortable, InstallKind.MacOsPortable, InstallKind.LinuxPortable -> portable ?: installer
            InstallKind.WindowsMsi, InstallKind.MacOsDmg, InstallKind.LinuxDeb -> installer ?: portable
            InstallKind.DevOrUnknown -> portable ?: installer
        }
    }

    fun parseChecksums(content: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        content.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
            val parts = trimmed.split(Regex("\\s+"), limit = 2)
            if (parts.size == 2) {
                val hash = parts[0].lowercase()
                if (hash.length == 64 && hash.all { it in '0'..'9' || it in 'a'..'f' }) {
                    val fileName = parts[1].removePrefix("*").substringAfterLast('/').substringAfterLast('\\').trim()
                    if (fileName.isNotEmpty()) {
                        map[fileName.lowercase()] = hash
                    }
                }
            }
        }
        return map
    }

    suspend fun checkForUpdates(
        currentVersion: String,
        includePrerelease: Boolean = false
    ): UpdateCheckResult = runInterruptible(Dispatchers.IO) {
        try {
            val release = fetchLatestRelease(currentVersion, includePrerelease)
                ?: return@runInterruptible UpdateCheckResult.NoReleasesYet

            val remoteVer = SemVer.parse(release.tagName)
                ?: return@runInterruptible UpdateCheckResult.Error("Invalid release tag: ${release.tagName}")
            val localVer = SemVer.parse(currentVersion) ?: SemVer(0, 0, 0)

            if (remoteVer <= localVer) {
                return@runInterruptible UpdateCheckResult.UpToDate(currentVersion)
            }

            val installKind = detectInstallKind()
            val asset = selectBestAsset(release.assets, installKind = installKind)
            val sha256 = resolveSha256(release.assets, asset, currentVersion)
            val formattedDate = formatPublishedDate(release.publishedAt)

            UpdateCheckResult.UpdateAvailable(
                UpdateInfo(
                    version = "${remoteVer.major}.${remoteVer.minor}.${remoteVer.patch}" +
                        (remoteVer.preRelease?.let { "-$it" } ?: ""),
                    tagName = release.tagName,
                    title = release.name.ifBlank { release.tagName },
                    releaseNotes = release.body.trim(),
                    htmlUrl = release.htmlUrl.ifBlank { RELEASES_PAGE },
                    publishedAt = formattedDate,
                    prerelease = release.prerelease,
                    asset = asset,
                    sha256 = sha256,
                    installKind = installKind
                )
            )
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            UpdateCheckResult.Error(e.message ?: e.javaClass.simpleName)
        }
    }

    internal fun resolveDownloadPath(asset: GitHubAsset, baseDir: Path = updatesDir): Path {
        val safeName = Path.of(asset.name).fileName.toString()
        return baseDir.resolve(safeName).normalize()
    }

    internal fun computeSha256(file: Path): String {
        val digest = MessageDigest.getInstance("SHA-256")
        Files.newInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return HexFormat.of().formatHex(digest.digest()).lowercase()
    }

    internal fun findCachedDownload(info: UpdateInfo, baseDir: Path = updatesDir): Path? {
        val asset = info.asset ?: return null
        val candidate = resolveDownloadPath(asset, baseDir)
        if (!Files.isRegularFile(candidate, NOFOLLOW_LINKS)) return null

        val actualSize = runCatching { Files.size(candidate) }.getOrDefault(-1L)
        if (actualSize <= 0L) {
            runCatching { Files.deleteIfExists(candidate) }
            return null
        }
        if (asset.size > 0L && actualSize != asset.size) {
            runCatching { Files.deleteIfExists(candidate) }
            return null
        }
        val expectedHash = info.sha256
        if (!expectedHash.isNullOrBlank()) {
            val actualHash = runCatching { computeSha256(candidate) }.getOrNull()
            if (actualHash == null || !actualHash.equals(expectedHash, ignoreCase = true)) {
                runCatching { Files.deleteIfExists(candidate) }
                return null
            }
        }
        return candidate
    }

    suspend fun findVerifiedCachedDownload(info: UpdateInfo): Path? = runInterruptible(Dispatchers.IO) {
        findCachedDownload(info)
    }

    internal fun resolveMacAppBundle(executablePath: Path?): Path? {
        var current = executablePath?.toAbsolutePath()?.normalize() ?: return null
        while (true) {
            val name = current.fileName?.toString()
            if (name != null && name.endsWith(".app", ignoreCase = true)) {
                return current
            }
            current = current.parent ?: return null
        }
    }

    internal fun canSelfReplaceMacApp(
        appBundle: Path?,
        existsCheck: (Path) -> Boolean = { Files.exists(it, NOFOLLOW_LINKS) },
        isWritableCheck: (Path) -> Boolean = { Files.isWritable(it) }
    ): Boolean {
        if (appBundle == null) return false
        val parent = appBundle.parent ?: return false
        if (!existsCheck(appBundle)) return false
        return isWritableCheck(parent) && isWritableCheck(appBundle)
    }

    internal fun preferredInstallAction(
        info: UpdateInfo,
        os: OS = hostOs,
        executablePath: Path? = currentExecutablePath(),
        existsCheck: (Path) -> Boolean = { Files.exists(it, NOFOLLOW_LINKS) },
        isWritableCheck: (Path) -> Boolean = { Files.isWritable(it) }
    ): InstallAction {
        val nameLower = info.asset?.name?.lowercase().orEmpty()
        if (nameLower.isEmpty()) return InstallAction.OpenDownloadedFile
        return when {
            info.installKind == InstallKind.WindowsPortable && nameLower.endsWith(".zip") ->
                InstallAction.SelfUpdateAndRestart
            os.isWindows && nameLower.endsWith(".msi") ->
                InstallAction.LaunchInstallerAndExit
            os.isMacOS && info.installKind != InstallKind.DevOrUnknown &&
                (nameLower.endsWith(".dmg") || nameLower.endsWith(".zip")) -> {
                val appBundle = resolveMacAppBundle(executablePath)
                when {
                    canSelfReplaceMacApp(appBundle, existsCheck, isWritableCheck) ->
                        InstallAction.SelfUpdateAndRestart
                    nameLower.endsWith(".dmg") ->
                        InstallAction.LaunchInstallerAndExit
                    else ->
                        InstallAction.OpenDownloadedFile
                }
            }
            os.isMacOS && nameLower.endsWith(".dmg") ->
                InstallAction.OpenExternalInstaller
            os.isLinux && nameLower.endsWith(".deb") ->
                InstallAction.OpenExternalInstaller
            else ->
                InstallAction.OpenDownloadedFile
        }
    }

    fun openDownloadedFileLocation(file: Path) {
        openInFileManager(file.toAbsolutePath().normalize())
    }

    suspend fun downloadUpdate(
        info: UpdateInfo,
        currentVersion: String,
        forceRedownload: Boolean = false,
        onProgress: (UpdateDownloadProgress) -> Unit
    ): Path = runInterruptible(Dispatchers.IO) {
        val asset = info.asset ?: throw IOException("No compatible release asset found for this platform")
        if (!forceRedownload) {
            findCachedDownload(info)?.let { cached ->
                val size = runCatching { Files.size(cached) }.getOrDefault(asset.size)
                onProgress(UpdateDownloadProgress(size, size))
                return@runInterruptible cached
            }
        }
        Files.createDirectories(updatesDir)
        val finalFile = resolveDownloadPath(asset)
        val partFile = updatesDir.resolve("${finalFile.fileName}.part").normalize()
        Files.deleteIfExists(partFile)

        var succeeded = false
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            openWithRedirects(asset.browserDownloadUrl, currentVersion, accept = "application/octet-stream").use { stream, totalFromHeader ->
                val expectedTotal = if (asset.size > 0L) asset.size else totalFromHeader
                onProgress(UpdateDownloadProgress(0L, expectedTotal))
                var lastReportNs = System.nanoTime()
                Files.newOutputStream(partFile, CREATE, TRUNCATE_EXISTING, WRITE).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (Thread.currentThread().isInterrupted) throw InterruptedException("Download cancelled")
                        val read = stream.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        downloaded += read
                        val now = System.nanoTime()
                        if (now - lastReportNs >= 50_000_000L || (expectedTotal > 0L && downloaded >= expectedTotal)) {
                            lastReportNs = now
                            onProgress(UpdateDownloadProgress(downloaded, expectedTotal))
                        }
                    }
                }
                onProgress(UpdateDownloadProgress(downloaded, expectedTotal))
                if (asset.size > 0L && downloaded != asset.size) {
                    throw IOException("Incomplete download: expected ${asset.size} bytes, got $downloaded bytes")
                }
            }

            info.sha256?.let { expectedHash ->
                val actualHash = HexFormat.of().formatHex(digest.digest()).lowercase()
                if (!actualHash.equals(expectedHash, ignoreCase = true)) {
                    throw IOException("Checksum mismatch: expected $expectedHash, got $actualHash")
                }
            }

            Files.move(partFile, finalFile, REPLACE_EXISTING)
            succeeded = true
            finalFile
        } finally {
            if (!succeeded) {
                runCatching { Files.deleteIfExists(partFile) }
            }
        }
    }

    fun installUpdate(downloadedFile: Path, installKind: InstallKind): InstallOutcome {
        val file = downloadedFile.toAbsolutePath().normalize()
        if (!Files.isRegularFile(file, NOFOLLOW_LINKS)) {
            throw IOException("Downloaded file does not exist: $file")
        }

        val nameLower = file.fileName.toString().lowercase()
        return when {
            installKind == InstallKind.WindowsPortable && nameLower.endsWith(".zip") -> {
                val exePath = currentExecutablePath()
                    ?: throw IOException("Cannot locate current executable path")
                val appDir = exePath.parent
                    ?: throw IOException("Cannot locate application directory")
                val stagingDir = updatesDir.resolve("staging-${System.currentTimeMillis()}").normalize()
                extractZipSafely(file, stagingDir)
                val extractedRoot = findExtractedAppRoot(stagingDir, exePath.fileName.toString())
                    ?: throw IOException("Invalid portable archive: ${exePath.fileName} not found")
                launchWindowsSelfUpdater(
                    pid = ProcessHandle.current().pid(),
                    sourceDir = extractedRoot,
                    targetDir = appDir,
                    exeName = exePath.fileName.toString(),
                    stagingDir = stagingDir
                )
                InstallOutcome.Restarting
            }

            hostOs.isWindows && nameLower.endsWith(".msi") -> {
                ProcessBuilder("msiexec", "/i", file.toString()).start()
                InstallOutcome.ExitToInstall
            }

            hostOs.isMacOS && installKind != InstallKind.DevOrUnknown &&
                (nameLower.endsWith(".dmg") || nameLower.endsWith(".zip")) -> {
                val appBundle = resolveMacAppBundle(currentExecutablePath())
                if (canSelfReplaceMacApp(appBundle)) {
                    val targetApp = appBundle!!
                    val stagingDir = updatesDir.resolve("staging-${System.currentTimeMillis()}").normalize()
                    launchMacSelfUpdater(
                        pid = ProcessHandle.current().pid(),
                        packageFile = file,
                        targetApp = targetApp,
                        stagingDir = stagingDir,
                        isDmg = nameLower.endsWith(".dmg")
                    )
                    InstallOutcome.Restarting
                } else if (nameLower.endsWith(".dmg")) {
                    val proc = ProcessBuilder("open", file.toString()).start()
                    runCatching { proc.waitFor(5, java.util.concurrent.TimeUnit.SECONDS) }
                    InstallOutcome.ExitToInstall
                } else {
                    openInFileManager(file)
                    InstallOutcome.OpenedExternal(file)
                }
            }

            hostOs.isMacOS && nameLower.endsWith(".dmg") -> {
                ProcessBuilder("open", file.toString()).start()
                InstallOutcome.OpenedExternal(file)
            }

            hostOs.isLinux && nameLower.endsWith(".deb") -> {
                ProcessBuilder("xdg-open", file.toString()).start()
                InstallOutcome.OpenedExternal(file)
            }

            else -> {
                openInFileManager(file)
                InstallOutcome.OpenedExternal(file)
            }
        }
    }

    private fun openInFileManager(file: Path) {
        val dir = file.parent?.toFile() ?: file.toFile()
        if (Desktop.isDesktopSupported()) {
            val desktop = Desktop.getDesktop()
            if (desktop.isSupported(Desktop.Action.BROWSE_FILE_DIR)) {
                runCatching { desktop.browseFileDirectory(file.toFile()); return }
            }
            if (desktop.isSupported(Desktop.Action.OPEN)) {
                runCatching { desktop.open(dir); return }
            }
        }
        when {
            hostOs.isWindows -> ProcessBuilder("explorer.exe", "/select,${file}").start()
            hostOs.isMacOS -> ProcessBuilder("open", "-R", file.toString()).start()
            hostOs.isLinux -> ProcessBuilder("xdg-open", dir.toString()).start()
        }
    }

    private fun extractZipSafely(zipPath: Path, targetDir: Path) {
        Files.createDirectories(targetDir)
        ZipFile.builder().setPath(zipPath).get().use { zip ->
            val entries = zip.entries
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                val dest = targetDir.resolve(entry.name).normalize()
                if (!dest.startsWith(targetDir)) {
                    throw IOException("Unsafe zip entry: ${entry.name}")
                }
                if (entry.isDirectory) {
                    Files.createDirectories(dest)
                } else {
                    Files.createDirectories(dest.parent)
                    zip.getInputStream(entry).use { input ->
                        Files.copy(input, dest, REPLACE_EXISTING)
                    }
                }
            }
        }
    }

    private fun findExtractedAppRoot(stagingDir: Path, exeName: String): Path? {
        Files.walk(stagingDir, 3).use { stream ->
            return stream.filter { Files.isRegularFile(it) && it.fileName.toString().equals(exeName, ignoreCase = true) }
                .findFirst()
                .map { it.parent }
                .orElse(null)
        }
    }

    private fun launchWindowsSelfUpdater(
        pid: Long,
        sourceDir: Path,
        targetDir: Path,
        exeName: String,
        stagingDir: Path
    ) {
        val scriptPath = Files.createTempFile("easyadb-update-", ".ps1")
        val script = """
            param()
            ${'$'}ErrorActionPreference = 'Stop'
            ${'$'}pidToWait = $pid
            for (${'$'}i = 0; ${'$'}i -lt 60; ${'$'}i++) {
                if (-not (Get-Process -Id ${'$'}pidToWait -ErrorAction SilentlyContinue)) { break }
                Start-Sleep -Milliseconds 500
            }
            Start-Sleep -Milliseconds 400
            ${'$'}src = '${sourceDir.toString().replace("'", "''")}'
            ${'$'}dst = '${targetDir.toString().replace("'", "''")}'
            ${'$'}stg = '${stagingDir.toString().replace("'", "''")}'
            for (${'$'}attempt = 0; ${'$'}attempt -lt 5; ${'$'}attempt++) {
                try {
                    Copy-Item -Path (Join-Path ${'$'}src '*') -Destination ${'$'}dst -Recurse -Force
                    break
                } catch {
                    Start-Sleep -Milliseconds 800
                    if (${'$'}attempt -eq 4) { throw }
                }
            }
            Start-Process -FilePath (Join-Path ${'$'}dst '$exeName')
            Remove-Item -Path ${'$'}stg -Recurse -Force -ErrorAction SilentlyContinue
            Remove-Item -Path '${scriptPath.toString().replace("'", "''")}' -Force -ErrorAction SilentlyContinue
        """.trimIndent()
        Files.writeString(scriptPath, script)
        ProcessBuilder(
            "powershell.exe",
            "-NoProfile",
            "-ExecutionPolicy", "Bypass",
            "-WindowStyle", "Hidden",
            "-File", scriptPath.toString()
        ).start()
    }

    internal fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    internal fun buildMacSelfUpdateScript(
        pid: Long,
        packageFile: Path,
        targetApp: Path,
        stagingDir: Path,
        scriptPath: Path,
        logFile: Path,
        isDmg: Boolean
    ): String {
        val targetDir = targetApp.parent
            ?: throw IOException("Cannot locate parent directory for $targetApp")
        val appName = targetApp.fileName.toString()
        val isDmgFlag = if (isDmg) "1" else "0"
        return """
            #!/bin/sh
            set -eu
            PID=${shellQuote(pid.toString())}
            PKG=${shellQuote(packageFile.toAbsolutePath().normalize().toString())}
            TARGET_APP=${shellQuote(targetApp.toAbsolutePath().normalize().toString())}
            TARGET_DIR=${shellQuote(targetDir.toAbsolutePath().normalize().toString())}
            APP_NAME=${shellQuote(appName)}
            STAGING_DIR=${shellQuote(stagingDir.toAbsolutePath().normalize().toString())}
            SCRIPT_PATH=${shellQuote(scriptPath.toAbsolutePath().normalize().toString())}
            LOG_FILE=${shellQuote(logFile.toAbsolutePath().normalize().toString())}

            mkdir -p "$(dirname "${'$'}LOG_FILE")"
            exec >>"${'$'}LOG_FILE" 2>&1
            echo "[$(date '+%Y-%m-%d %H:%M:%S')] Starting macOS self-update for ${'$'}TARGET_APP from ${'$'}PKG"

            MOUNT_DIR=""
            NEW_APP=""
            BACKUP_APP=""

            cleanup() {
              if [ -n "${'$'}MOUNT_DIR" ]; then
                hdiutil detach "${'$'}MOUNT_DIR" -quiet || hdiutil detach "${'$'}MOUNT_DIR" -force -quiet || true
              fi
              if [ -n "${'$'}NEW_APP" ]; then
                rm -rf "${'$'}NEW_APP" || true
              fi
              rm -rf "${'$'}STAGING_DIR" || true
              rm -f "${'$'}SCRIPT_PATH" || true
            }
            trap cleanup EXIT

            i=0
            while [ "${'$'}i" -lt 60 ]; do
              if ! kill -0 "${'$'}PID" 2>/dev/null; then
                break
              fi
              sleep 0.5
              i=$((i + 1))
            done
            if kill -0 "${'$'}PID" 2>/dev/null; then
              echo "Timed out waiting for PID ${'$'}PID to exit"
              exit 1
            fi
            sleep 0.4

            mkdir -p "${'$'}STAGING_DIR"
            SRC_APP=""
            if [ "$isDmgFlag" = "1" ]; then
              MOUNT_DIR="${'$'}STAGING_DIR/mount"
              mkdir -p "${'$'}MOUNT_DIR"
              hdiutil attach -nobrowse -readonly -mountpoint "${'$'}MOUNT_DIR" "${'$'}PKG" >/dev/null
              if [ -d "${'$'}MOUNT_DIR/${'$'}APP_NAME" ]; then
                SRC_APP="${'$'}MOUNT_DIR/${'$'}APP_NAME"
              else
                SRC_APP="$(find "${'$'}MOUNT_DIR" -maxdepth 2 -type d -name '*.app' | head -n 1)"
              fi
            else
              EXTRACT_DIR="${'$'}STAGING_DIR/extract"
              mkdir -p "${'$'}EXTRACT_DIR"
              ditto -x -k "${'$'}PKG" "${'$'}EXTRACT_DIR"
              if [ -d "${'$'}EXTRACT_DIR/${'$'}APP_NAME" ]; then
                SRC_APP="${'$'}EXTRACT_DIR/${'$'}APP_NAME"
              else
                SRC_APP="$(find "${'$'}EXTRACT_DIR" -maxdepth 3 -type d -name '*.app' | head -n 1)"
              fi
            fi

            if [ -z "${'$'}SRC_APP" ] || [ ! -d "${'$'}SRC_APP" ]; then
              echo "Could not locate .app bundle inside ${'$'}PKG"
              exit 1
            fi

            NEW_APP="${'$'}TARGET_DIR/.${'$'}{APP_NAME}.new.${'$'}${'$'}"
            BACKUP_APP="${'$'}TARGET_DIR/.${'$'}{APP_NAME}.old.${'$'}${'$'}"
            rm -rf "${'$'}NEW_APP" "${'$'}BACKUP_APP"

            ditto "${'$'}SRC_APP" "${'$'}NEW_APP"
            xattr -dr com.apple.quarantine "${'$'}NEW_APP" 2>/dev/null || true

            if [ -e "${'$'}TARGET_APP" ]; then
              mv "${'$'}TARGET_APP" "${'$'}BACKUP_APP"
            fi

            if mv "${'$'}NEW_APP" "${'$'}TARGET_APP"; then
              NEW_APP=""
              rm -rf "${'$'}BACKUP_APP" || true
            else
              echo "Failed to move updated app into place, rolling back"
              if [ -e "${'$'}BACKUP_APP" ] && [ ! -e "${'$'}TARGET_APP" ]; then
                mv "${'$'}BACKUP_APP" "${'$'}TARGET_APP" || true
              fi
              rm -rf "${'$'}NEW_APP" || true
              exit 1
            fi

            if [ -n "${'$'}MOUNT_DIR" ]; then
              hdiutil detach "${'$'}MOUNT_DIR" -quiet || hdiutil detach "${'$'}MOUNT_DIR" -force -quiet || true
              MOUNT_DIR=""
            fi

            open -n "${'$'}TARGET_APP" || open "${'$'}TARGET_APP"
            echo "[$(date '+%Y-%m-%d %H:%M:%S')] macOS self-update completed"
        """.trimIndent() + "\n"
    }

    private fun launchMacSelfUpdater(
        pid: Long,
        packageFile: Path,
        targetApp: Path,
        stagingDir: Path,
        isDmg: Boolean
    ) {
        Files.createDirectories(updatesDir)
        val scriptPath = Files.createTempFile("easyadb-update-", ".sh")
        val logFile = updatesDir.resolve("last-update.log").normalize()
        val script = buildMacSelfUpdateScript(
            pid = pid,
            packageFile = packageFile,
            targetApp = targetApp,
            stagingDir = stagingDir,
            scriptPath = scriptPath,
            logFile = logFile,
            isDmg = isDmg
        )
        Files.writeString(scriptPath, script)
        scriptPath.toFile().setExecutable(true, true)
        ProcessBuilder(
            "/bin/sh",
            "-c",
            "nohup /bin/sh ${shellQuote(scriptPath.toAbsolutePath().normalize().toString())} >/dev/null 2>&1 </dev/null &"
        ).start()
    }

    private fun fetchLatestRelease(currentVersion: String, includePrerelease: Boolean): GitHubRelease? {
        return try {
            if (!includePrerelease) {
                val latest = fetchJsonOrNull("$API_BASE/releases/latest", currentVersion)
                if (latest != null) {
                    return gson.fromJson(latest, GitHubRelease::class.java)
                }
            }
            val listJson = fetchJsonOrNull("$API_BASE/releases?per_page=10", currentVersion) ?: return null
            val releases = gson.fromJson(listJson, Array<GitHubRelease>::class.java)?.toList().orEmpty()
            releases.firstOrNull { !it.draft && (includePrerelease || !it.prerelease) }
        } catch (apiError: IOException) {
            fetchLatestReleaseFromWeb(currentVersion) ?: throw apiError
        }
    }

    private fun fetchLatestReleaseFromWeb(currentVersion: String): GitHubRelease? {
        val latestUrl = "$RELEASES_PAGE/latest"
        val conn = openConnection(latestUrl, currentVersion, "text/html")
        val tagName = try {
            val code = conn.responseCode
            when {
                code in 300..399 -> {
                    val location = conn.getHeaderField("Location").orEmpty()
                    val marker = "/releases/tag/"
                    if (marker !in location) return null
                    location.substringAfter(marker).substringBefore('?').substringBefore('#').trim()
                }
                code == 404 -> return null
                else -> return null
            }
        } finally {
            conn.disconnect()
        }
        if (tagName.isBlank()) return null

        val expandedUrl = "$RELEASES_PAGE/expanded_assets/$tagName"
        val assetsHtml = runCatching {
            openWithRedirects(expandedUrl, currentVersion, "text/html").use { stream, _ ->
                stream.readAllBytes().toString(Charsets.UTF_8)
            }
        }.getOrNull().orEmpty()
        val assets = parseExpandedAssetsHtml(assetsHtml, tagName)

        val changelogUrl = "https://raw.githubusercontent.com/$OWNER/$REPO/$tagName/CHANGELOG.md"
        val notes = runCatching {
            openWithRedirects(changelogUrl, currentVersion, "text/plain").use { stream, _ ->
                extractChangelogNotes(stream.readAllBytes().toString(Charsets.UTF_8), tagName)
            }
        }.getOrDefault("")

        return GitHubRelease(
            tagName = tagName,
            name = tagName,
            body = notes,
            htmlUrl = "$RELEASES_PAGE/tag/$tagName",
            publishedAt = "",
            draft = false,
            prerelease = tagName.contains('-'),
            assets = assets
        )
    }

    internal fun parseExpandedAssetsHtml(html: String, tagName: String): List<GitHubAsset> {
        if (html.isBlank()) return emptyList()
        val prefix = "/$OWNER/$REPO/releases/download/$tagName/"
        val regex = Regex("""href="${Regex.escape(prefix)}([^"?#]+)"""")
        return regex.findAll(html)
            .map { it.groupValues[1] }
            .distinct()
            .map { encodedName ->
                val decoded = java.net.URLDecoder.decode(encodedName, Charsets.UTF_8)
                GitHubAsset(
                    name = decoded,
                    browserDownloadUrl = "https://github.com$prefix$encodedName"
                )
            }
            .toList()
    }

    internal fun extractChangelogNotes(markdown: String, tagName: String): String {
        if (markdown.isBlank()) return ""
        val ver = tagName.trim().removePrefix("v").removePrefix("V")
        val pattern = Regex("""^##\s+\[?v?${Regex.escape(ver)}\]?(?:\s|$)""")
        val notes = mutableListOf<String>()
        var capture = false
        for (line in markdown.lineSequence()) {
            if (line.startsWith("## ")) {
                if (capture) break
                if (pattern.containsMatchIn(line)) {
                    capture = true
                    continue
                }
            } else if (capture) {
                notes.add(line)
            }
        }
        while (notes.isNotEmpty() && notes.last().trim() in setOf("", "---")) notes.removeAt(notes.lastIndex)
        while (notes.isNotEmpty() && notes.first().isBlank()) notes.removeAt(0)
        return notes.joinToString("\n")
    }

    private fun resolveSha256(
        assets: List<GitHubAsset>,
        targetAsset: GitHubAsset?,
        currentVersion: String
    ): String? {
        if (targetAsset == null) return null
        targetAsset.digest?.let { raw ->
            if (raw.startsWith("sha256:", ignoreCase = true)) {
                val hash = raw.substringAfter(':').trim().lowercase()
                if (hash.length == 64) return hash
            }
        }
        val checksumsAsset = assets.firstOrNull { it.name.equals("checksums.txt", ignoreCase = true) } ?: return null
        return runCatching {
            val text = openWithRedirects(checksumsAsset.browserDownloadUrl, currentVersion, "text/plain").use { stream, _ ->
                stream.readAllBytes().toString(Charsets.UTF_8)
            }
            parseChecksums(text)[targetAsset.name.lowercase()]
        }.getOrNull()
    }

    private fun fetchJsonOrNull(url: String, currentVersion: String): String? {
        var lastError: Exception? = null
        repeat(2) { attempt ->
            try {
                val conn = openConnection(url, currentVersion, "application/vnd.github+json")
                try {
                    val code = conn.responseCode
                    when {
                        code == 200 -> return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                        code == 404 -> return null
                        code == 403 || code == 429 -> {
                            val reset = conn.getHeaderField("X-RateLimit-Reset")?.toLongOrNull()
                            val resetMsg = reset?.let {
                                val t = Instant.ofEpochSecond(it).atZone(ZoneId.systemDefault())
                                    .format(DateTimeFormatter.ofPattern("HH:mm:ss"))
                                " (reset at $t)"
                            }.orEmpty()
                            throw IOException("GitHub API rate limit exceeded$resetMsg")
                        }
                        code in 500..599 && attempt == 0 -> {
                            Thread.sleep(600)
                        }
                        else -> throw IOException("GitHub API HTTP $code")
                    }
                } finally {
                    conn.disconnect()
                }
            } catch (e: IOException) {
                lastError = e
                if (attempt == 0) Thread.sleep(400)
            }
        }
        throw lastError ?: IOException("Failed to query GitHub releases")
    }

    private data class RedirectStream(
        val stream: InputStream,
        val contentLength: Long,
        private val connection: HttpsURLConnection
    ) {
        inline fun <T> use(block: (InputStream, Long) -> T): T {
            return try {
                stream.use { block(it, contentLength) }
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun openWithRedirects(url: String, currentVersion: String, accept: String): RedirectStream {
        var currentUrl = url
        repeat(MAX_REDIRECTS) {
            val conn = openConnection(currentUrl, currentVersion, accept)
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) throw IOException("Redirect without Location header")
                currentUrl = URI(currentUrl).resolve(location).toString()
            } else if (code == 200) {
                return RedirectStream(conn.inputStream, conn.contentLengthLong, conn)
            } else {
                conn.disconnect()
                throw IOException("Download failed with HTTP $code")
            }
        }
        throw IOException("Too many redirects while downloading")
    }

    private fun openConnection(url: String, currentVersion: String, accept: String): HttpsURLConnection {
        val conn = URI(url).toURL().openConnection() as? HttpsURLConnection
            ?: throw IOException("HTTPS required for $url")
        conn.instanceFollowRedirects = false
        conn.connectTimeout = CONNECT_TIMEOUT_MS
        conn.readTimeout = READ_TIMEOUT_MS
        conn.setRequestProperty("Accept", accept)
        conn.setRequestProperty("User-Agent", "EasyADB/$currentVersion")
        return conn
    }

    private fun formatPublishedDate(raw: String): String {
        if (raw.isBlank()) return ""
        return runCatching {
            Instant.parse(raw).atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
        }.getOrDefault(raw)
    }
}
