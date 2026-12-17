package me.newbieeming.module

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import com.sun.jna.Memory
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import me.newbieeming.Config
import me.newbieeming.appStorageAbsolutePath
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.zip.ZipFile
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.jetbrains.skiko.OS
import org.jetbrains.skiko.hostOs
import java.awt.Desktop
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.TRUNCATE_EXISTING
import java.nio.file.StandardOpenOption.WRITE
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Comparator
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

internal enum class WindowsInstallScope {
    None,
    PerMachine,
    PerUser
}

internal enum class InstallKind {
    WindowsPortable,
    WindowsMsi,
    WindowsInno,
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

    private const val STAGING_RETENTION_MS = 24L * 3600L * 1000L
    private const val PART_RETENTION_MS = 3600L * 1000L
    private const val OLD_PACKAGE_RETENTION_MS = 7L * 24L * 3600L * 1000L
    private val ARCH_TOKEN_REGEX = Regex(
        "(?i)(?:^|(?<=[-_.]))(x86_64|amd64|x64|aarch64|arm64|x86|i386|i686|win32)(?:$|(?=[-_.]))"
    )
    private val DEB_PACKAGE_REGEX = Regex(
        "(?i)^easyadb_(.+)_(?:amd64|x64|x86_64|arm64|aarch64|all)\\.deb$"
    )
    private val DEB_NUMERIC_REVISION_REGEX = Regex("-[0-9]+$")
    private val STRICT_PORTABLE_ZIP_SUFFIX_REGEX = Regex(
        "(?i)-(?:(?:windows|macos|linux)-(?:x64|amd64|x86_64|arm64|aarch64)-)?portable\\.zip$"
    )
    private val STRICT_PORTABLE_TAR_GZ_SUFFIX_REGEX = Regex(
        "(?i)-(?:(?:windows|macos|linux)-(?:x64|amd64|x86_64|arm64|aarch64)-)?portable\\.tar\\.gz$"
    )
    private val STRICT_SETUP_EXE_SUFFIX_REGEX = Regex(
        "(?i)-(?:windows-(?:x64|amd64|x86_64|arm64|aarch64)-)?setup\\.exe$"
    )
    private val STRICT_MSI_SUFFIX_REGEX = Regex(
        "(?i)(?:-(?:windows-)?(?:x64|amd64|x86_64|arm64|aarch64))?\\.msi$"
    )
    private val STRICT_DMG_SUFFIX_REGEX = Regex(
        "(?i)(?:-(?:macos-)?(?:x64|amd64|x86_64|arm64|aarch64))?\\.dmg$"
    )
    private val STRICT_DASH_DEB_SUFFIX_REGEX = Regex(
        "(?i)(?:-(?:linux-)?(?:x64|amd64|x86_64|arm64|aarch64))?\\.deb$"
    )
    private val UTF8_BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())

    private val gson = Gson()
    private val updatesDir: Path
        get() = Path.of(appStorageAbsolutePath, "updates").toAbsolutePath().normalize()

    fun releasesPageUrl(): String = RELEASES_PAGE

    internal fun extractPackageVersion(fileName: String): SemVer? {
        val trimmed = fileName.trim()
        val lower = trimmed.lowercase()

        // JDK 21 jpackage DEB packages use underscore naming: easyadb_2.0.4-1_amd64.deb
        DEB_PACKAGE_REGEX.matchEntire(trimmed)?.let { match ->
            val rawVer = match.groupValues[1].replace(DEB_NUMERIC_REVISION_REGEX, "")
            return SemVer.parse(rawVer)
        }

        if (!lower.startsWith("easyadb-")) return null
        val body = trimmed.substring("easyadb-".length)
        val versionCandidate = when {
            lower.endsWith(".tar.gz") -> {
                if (!STRICT_PORTABLE_TAR_GZ_SUFFIX_REGEX.containsMatchIn(body)) return null
                body.replace(STRICT_PORTABLE_TAR_GZ_SUFFIX_REGEX, "")
            }
            lower.endsWith(".zip") -> {
                if (!STRICT_PORTABLE_ZIP_SUFFIX_REGEX.containsMatchIn(body)) return null
                body.replace(STRICT_PORTABLE_ZIP_SUFFIX_REGEX, "")
            }
            lower.endsWith(".exe") -> {
                if (!STRICT_SETUP_EXE_SUFFIX_REGEX.containsMatchIn(body)) return null
                body.replace(STRICT_SETUP_EXE_SUFFIX_REGEX, "")
            }
            lower.endsWith(".msi") -> {
                body.replace(STRICT_MSI_SUFFIX_REGEX, "")
            }
            lower.endsWith(".dmg") -> {
                body.replace(STRICT_DMG_SUFFIX_REGEX, "")
            }
            lower.endsWith(".deb") -> {
                body.replace(STRICT_DASH_DEB_SUFFIX_REGEX, "")
            }
            else -> return null
        }
        if (versionCandidate.isBlank()) return null
        return SemVer.parse(versionCandidate)
    }

    fun cleanupStaleFiles(
        currentVersion: String = Config.buildVersion,
        baseDir: Path = updatesDir,
        nowMs: Long = System.currentTimeMillis()
    ) {
        runCatching {
            if (!Files.isDirectory(baseDir)) return
            val stagingCutoffMs = nowMs - STAGING_RETENTION_MS
            val partCutoffMs = nowMs - PART_RETENTION_MS
            val oldPackageCutoffMs = nowMs - OLD_PACKAGE_RETENTION_MS
            val entries = Files.list(baseDir).use { it.toList() }

            val remainingRegularFiles = mutableListOf<Path>()
            for (path in entries) {
                val name = path.fileName?.toString().orEmpty()
                when {
                    name.endsWith(".part", ignoreCase = true) && Files.isRegularFile(path, NOFOLLOW_LINKS) -> {
                        val lastMod = runCatching { Files.getLastModifiedTime(path, NOFOLLOW_LINKS).toMillis() }.getOrDefault(0L)
                        if (lastMod in 1 until partCutoffMs) {
                            runCatching { Files.deleteIfExists(path) }
                        }
                    }
                    Files.isDirectory(path, NOFOLLOW_LINKS) && name.startsWith("staging-", ignoreCase = true) -> {
                        val lastMod = runCatching { Files.getLastModifiedTime(path, NOFOLLOW_LINKS).toMillis() }.getOrDefault(0L)
                        if (lastMod in 1 until stagingCutoffMs) {
                            deleteRecursivelySafely(path)
                        }
                    }
                    Files.isRegularFile(path, NOFOLLOW_LINKS) -> {
                        remainingRegularFiles.add(path)
                    }
                }
            }

            val currentSemVer = SemVer.parse(currentVersion) ?: return
            val oldPackages = remainingRegularFiles.mapNotNull { path ->
                val pkgVer = extractPackageVersion(path.fileName?.toString().orEmpty()) ?: return@mapNotNull null
                if (pkgVer < currentSemVer) {
                    val lastMod = runCatching { Files.getLastModifiedTime(path, NOFOLLOW_LINKS).toMillis() }.getOrDefault(0L)
                    path to lastMod
                } else {
                    null
                }
            }
            if (oldPackages.any { (_, lastMod) -> lastMod in 1 until oldPackageCutoffMs }) {
                oldPackages.forEach { (path, _) ->
                    runCatching { Files.deleteIfExists(path) }
                }
            }
        }
    }

    private fun deleteRecursivelySafely(root: Path) {
        runCatching {
            val normalizedRoot = root.toAbsolutePath().normalize()
            if (!Files.exists(normalizedRoot, NOFOLLOW_LINKS)) return
            Files.walk(normalizedRoot).use { stream ->
                stream.sorted(Comparator.reverseOrder()).forEach { path ->
                    val normalized = path.toAbsolutePath().normalize()
                    if (normalized.startsWith(normalizedRoot)) {
                        runCatching { Files.deleteIfExists(normalized) }
                    }
                }
            }
        }
    }

    fun currentExecutablePath(): Path? = runCatching {
        ProcessHandle.current().info().command().orElse(null)?.let { Path.of(it).toAbsolutePath().normalize() }
    }.getOrNull()

    internal const val PORTABLE_MARKER_FILE = ".portable"
    internal const val INNO_UNINSTALL_KEY = "{E4A59D8F-9B6E-4C12-8A7E-5D2B7F8C3E1A}_is1"

    internal fun hasPortableMarker(dir: Path?): Boolean {
        if (dir == null || !Files.isDirectory(dir)) return false
        return runCatching {
            Files.isRegularFile(dir.resolve(PORTABLE_MARKER_FILE), NOFOLLOW_LINKS)
        }.getOrDefault(false)
    }

    internal fun hasInnoUninstaller(dir: Path?): Boolean {
        if (dir == null || !Files.isDirectory(dir)) return false
        return runCatching {
            Files.list(dir).use { stream ->
                stream.anyMatch { path ->
                    if (!Files.isRegularFile(path, NOFOLLOW_LINKS)) return@anyMatch false
                    val name = path.fileName?.toString()?.lowercase().orEmpty()
                    name.startsWith("unins") && name.endsWith(".exe")
                }
            }
        }.getOrDefault(false)
    }

    internal fun hasWindowsMsiInstallAt(dir: Path?): Boolean =
        detectWindowsMsiScopeAt(dir) != WindowsInstallScope.None

    internal fun detectWindowsInnoScopeAt(dir: Path?): WindowsInstallScope {
        if (!hostOs.isWindows || dir == null) return WindowsInstallScope.None
        return runCatching {
            val targetPath = dir.toAbsolutePath().normalize().toString().trimEnd('\\', '/')
            if (targetPath.isEmpty()) return WindowsInstallScope.None
            val advapi32 = NativeLibrary.getInstance("advapi32")
            val regOpenKeyExW = advapi32.getFunction("RegOpenKeyExW")
            val regGetValueW = advapi32.getFunction("RegGetValueW")
            val regCloseKey = advapi32.getFunction("RegCloseKey")

            val hkeyLocalMachine = Pointer.createConstant(0x80000002.toInt().toLong())
            val hkeyCurrentUser = Pointer.createConstant(0x80000001.toInt().toLong())
            val subKey = WString("Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\$INNO_UNINSTALL_KEY")
            val keyRead = 0x20019
            val keyWow6464 = 0x0100
            val keyWow6432 = 0x0200
            val rrfRtRegSz = 0x00000002
            val errorSuccess = 0

            val roots = listOf(
                Triple(hkeyLocalMachine, keyRead or keyWow6464, WindowsInstallScope.PerMachine),
                Triple(hkeyLocalMachine, keyRead or keyWow6432, WindowsInstallScope.PerMachine),
                Triple(hkeyCurrentUser, keyRead or keyWow6464, WindowsInstallScope.PerUser),
                Triple(hkeyCurrentUser, keyRead or keyWow6432, WindowsInstallScope.PerUser)
            )
            val installLocationVal = WString("InstallLocation")
            val strBuf = Memory(2048L)

            for ((root, access, scope) in roots) {
                val hKeyRef = PointerByReference()
                val openStatus = regOpenKeyExW.invokeInt(arrayOf(root, subKey, 0, access, hKeyRef))
                if (openStatus != errorSuccess) continue
                val hKey = hKeyRef.value ?: continue
                try {
                    val locSize = IntByReference(strBuf.size().toInt())
                    val locStatus = regGetValueW.invokeInt(
                        arrayOf(hKey, null, installLocationVal, rrfRtRegSz, null, strBuf, locSize)
                    )
                    if (locStatus != errorSuccess) continue
                    val rawLoc = strBuf.getWideString(0).trim().trim('"')
                    if (rawLoc.isEmpty()) continue
                    val normalizedLoc = runCatching {
                        Path.of(rawLoc).toAbsolutePath().normalize().toString().trimEnd('\\', '/')
                    }.getOrNull() ?: continue
                    if (normalizedLoc.equals(targetPath, ignoreCase = true)) {
                        return scope
                    }
                } finally {
                    regCloseKey.invokeInt(arrayOf(hKey))
                }
            }
            WindowsInstallScope.None
        }.getOrDefault(WindowsInstallScope.None)
    }

    internal fun detectWindowsMsiScopeAt(dir: Path?): WindowsInstallScope {
        if (!hostOs.isWindows || dir == null) return WindowsInstallScope.None
        return runCatching {
            val targetPath = dir.toAbsolutePath().normalize().toString().trimEnd('\\', '/')
            if (targetPath.isEmpty()) return WindowsInstallScope.None
            val advapi32 = NativeLibrary.getInstance("advapi32")
            val regOpenKeyExW = advapi32.getFunction("RegOpenKeyExW")
            val regEnumKeyExW = advapi32.getFunction("RegEnumKeyExW")
            val regGetValueW = advapi32.getFunction("RegGetValueW")
            val regCloseKey = advapi32.getFunction("RegCloseKey")

            val hkeyLocalMachine = Pointer.createConstant(0x80000002.toInt().toLong())
            val hkeyCurrentUser = Pointer.createConstant(0x80000001.toInt().toLong())
            val uninstallSubKey = WString("Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall")
            val keyRead = 0x20019
            val keyWow6464 = 0x0100
            val keyWow6432 = 0x0200
            val rrfRtRegDword = 0x00000010
            val rrfRtRegSz = 0x00000002
            val errorSuccess = 0

            val roots = listOf(
                Triple(hkeyLocalMachine, keyRead or keyWow6464, WindowsInstallScope.PerMachine),
                Triple(hkeyLocalMachine, keyRead or keyWow6432, WindowsInstallScope.PerMachine),
                Triple(hkeyCurrentUser, keyRead or keyWow6464, WindowsInstallScope.PerUser),
                Triple(hkeyCurrentUser, keyRead or keyWow6432, WindowsInstallScope.PerUser)
            )
            val winInstallerVal = WString("WindowsInstaller")
            val displayNameVal = WString("DisplayName")
            val installLocationVal = WString("InstallLocation")
            val nameBuf = Memory(512L)
            val dwordBuf = Memory(4L)
            val strBuf = Memory(2048L)

            for ((root, access, scope) in roots) {
                val hKeyRef = PointerByReference()
                val openStatus = regOpenKeyExW.invokeInt(arrayOf(root, uninstallSubKey, 0, access, hKeyRef))
                if (openStatus != errorSuccess) continue
                val hKey = hKeyRef.value ?: continue
                try {
                    var index = 0
                    while (true) {
                        val nameLen = IntByReference(256)
                        val enumStatus = regEnumKeyExW.invokeInt(
                            arrayOf(hKey, index, nameBuf, nameLen, null, null, null, null)
                        )
                        if (enumStatus != errorSuccess) break
                        index++
                        val subName = nameBuf.getWideString(0)
                        if (subName.isEmpty()) continue
                        val subW = WString(subName)

                        val dwordSize = IntByReference(4)
                        val wiStatus = regGetValueW.invokeInt(
                            arrayOf(hKey, subW, winInstallerVal, rrfRtRegDword, null, dwordBuf, dwordSize)
                        )
                        if (wiStatus != errorSuccess || dwordBuf.getInt(0) != 1) continue

                        val dnSize = IntByReference(strBuf.size().toInt())
                        val dnStatus = regGetValueW.invokeInt(
                            arrayOf(hKey, subW, displayNameVal, rrfRtRegSz, null, strBuf, dnSize)
                        )
                        if (dnStatus != errorSuccess) continue
                        val displayName = strBuf.getWideString(0).trim()
                        if (!displayName.equals("EasyADB", ignoreCase = true)) continue

                        val locSize = IntByReference(strBuf.size().toInt())
                        val locStatus = regGetValueW.invokeInt(
                            arrayOf(hKey, subW, installLocationVal, rrfRtRegSz, null, strBuf, locSize)
                        )
                        if (locStatus != errorSuccess) continue
                        val rawLoc = strBuf.getWideString(0).trim().trim('"')
                        if (rawLoc.isEmpty()) continue
                        val normalizedLoc = runCatching {
                            Path.of(rawLoc).toAbsolutePath().normalize().toString().trimEnd('\\', '/')
                        }.getOrNull() ?: continue
                        if (normalizedLoc.equals(targetPath, ignoreCase = true)) {
                            return scope
                        }
                    }
                } finally {
                    regCloseKey.invokeInt(arrayOf(hKey))
                }
            }
            WindowsInstallScope.None
        }.getOrDefault(WindowsInstallScope.None)
    }

    internal fun requiresWindowsInnoElevation(
        installKind: InstallKind,
        executablePath: Path?,
        innoScope: WindowsInstallScope = detectWindowsInnoScopeAt(executablePath?.parent),
        msiScope: WindowsInstallScope = detectWindowsMsiScopeAt(executablePath?.parent),
        inProgramFilesCheck: (Path?) -> Boolean = ::isInWindowsProgramFiles,
        isWritableCheck: (Path) -> Boolean = { Files.isWritable(it) }
    ): Boolean {
        if (msiScope == WindowsInstallScope.PerMachine) return true
        if (innoScope == WindowsInstallScope.PerMachine) return true
        if (inProgramFilesCheck(executablePath)) return true
        val parentDir = executablePath?.parent ?: return true
        if (!isWritableCheck(parentDir)) return true
        // jpackage MSI installations are per-machine (HKLM) by default, so elevate unless explicitly PerUser.
        if (installKind == InstallKind.WindowsMsi && msiScope != WindowsInstallScope.PerUser) return true
        return false
    }

    private fun isInWindowsProgramFiles(executablePath: Path?): Boolean {
        if (executablePath == null) return false
        val normalizedExe = executablePath.toAbsolutePath().normalize()
        val programFiles = listOfNotNull(
            System.getenv("ProgramFiles"),
            System.getenv("ProgramFiles(x86)")
        ).map { Path.of(it).toAbsolutePath().normalize() }
        return programFiles.any { normalizedExe.startsWith(it) }
    }

    private fun resolveLinuxCandidateRoot(executablePath: Path?): Path? {
        val exe = executablePath?.toAbsolutePath()?.normalize() ?: return null
        val parent = exe.parent ?: return null
        return if (parent.fileName?.toString().equals("bin", ignoreCase = true)) {
            parent.parent
        } else {
            parent
        }
    }

    fun detectInstallKind(
        os: OS = hostOs,
        executablePath: Path? = currentExecutablePath(),
        portableMarkerCheck: (Path?) -> Boolean = ::hasPortableMarker,
        innoUninstallerCheck: (Path?) -> Boolean = ::hasInnoUninstaller,
        windowsMsiCheck: (Path?) -> Boolean = ::hasWindowsMsiInstallAt,
        isWritableCheck: (Path) -> Boolean = { Files.isWritable(it) }
    ): InstallKind {
        val exeName = executablePath?.fileName?.toString()?.lowercase().orEmpty()
        val full = executablePath?.toString()?.replace('\\', '/')?.lowercase().orEmpty()
        val isBundledApp = exeName.startsWith("easyadb")
        if (!isBundledApp) return InstallKind.DevOrUnknown
        return when {
            os.isWindows -> {
                val parentDir = executablePath?.parent
                when {
                    portableMarkerCheck(parentDir) -> InstallKind.WindowsPortable
                    innoUninstallerCheck(parentDir) -> InstallKind.WindowsInno
                    windowsMsiCheck(parentDir) -> InstallKind.WindowsMsi
                    else -> {
                        val inProgramFiles = isInWindowsProgramFiles(executablePath)
                        val parentWritable = parentDir?.let(isWritableCheck) ?: false
                        if (!inProgramFiles && parentWritable) InstallKind.WindowsPortable else InstallKind.WindowsMsi
                    }
                }
            }
            os.isMacOS -> {
                val appParent = resolveMacAppBundle(executablePath)?.parent
                when {
                    portableMarkerCheck(appParent) -> InstallKind.MacOsPortable
                    full.contains("/applications/") -> InstallKind.MacOsDmg
                    else -> InstallKind.MacOsPortable
                }
            }
            os.isLinux -> {
                val candidateRoot = resolveLinuxCandidateRoot(executablePath)
                when {
                    portableMarkerCheck(candidateRoot) -> InstallKind.LinuxPortable
                    full.startsWith("/opt/") -> InstallKind.LinuxDeb
                    else -> InstallKind.LinuxPortable
                }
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

    private fun normalizeArchToken(raw: String): String = when (raw.lowercase()) {
        "amd64", "x86_64", "x64" -> "x64"
        "aarch64", "arm64" -> "arm64"
        "x86", "i386", "i686", "win32" -> "x86"
        else -> raw.lowercase()
    }

    private fun extractExplicitArchTokens(fileNameLower: String): Set<String> =
        ARCH_TOKEN_REGEX.findAll(fileNameLower)
            .map { normalizeArchToken(it.groupValues[1]) }
            .toSet()

    private fun isArchCompatible(fileNameLower: String, targetArch: String, requireExplicitArch: Boolean = false): Boolean {
        val normalizedTarget = normalizeArchToken(targetArch)
        val tokens = extractExplicitArchTokens(fileNameLower)
        if (tokens.isNotEmpty()) {
            return tokens.contains(normalizedTarget) && tokens.size == 1
        }
        return !requireExplicitArch
    }

    fun selectBestAsset(
        assets: List<GitHubAsset>,
        os: OS = hostOs,
        arch: String = hostArchTag(),
        installKind: InstallKind = detectInstallKind(os)
    ): GitHubAsset? {
        val normalizedArch = normalizeArchToken(arch)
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

        val portable = if (os.isLinux) {
            candidates.firstOrNull {
                val n = it.name.lowercase()
                n.contains("-$osToken-") && n.endsWith("-portable.tar.gz") &&
                    isArchCompatible(n, normalizedArch, requireExplicitArch = true)
            } ?: candidates.firstOrNull {
                val n = it.name.lowercase()
                n.contains("-$osToken-") && n.endsWith("-portable.zip") &&
                    isArchCompatible(n, normalizedArch, requireExplicitArch = true)
            } ?: candidates.firstOrNull {
                val n = it.name.lowercase()
                n.contains("-$osToken-") && n.endsWith("-portable.tar.gz") &&
                    isArchCompatible(n, normalizedArch, requireExplicitArch = false)
            } ?: candidates.firstOrNull {
                val n = it.name.lowercase()
                n.contains("-$osToken-") && n.endsWith("-portable.zip") &&
                    isArchCompatible(n, normalizedArch, requireExplicitArch = false)
            }
        } else {
            candidates.firstOrNull {
                val n = it.name.lowercase()
                n.contains("-$osToken-") && n.endsWith("-portable.zip") &&
                    isArchCompatible(n, normalizedArch, requireExplicitArch = true)
            } ?: candidates.firstOrNull {
                val n = it.name.lowercase()
                n.contains("-$osToken-") && n.endsWith("-portable.zip") &&
                    isArchCompatible(n, normalizedArch, requireExplicitArch = false)
            }
        }

        val innoExe = if (os.isWindows) {
            candidates.firstOrNull {
                val n = it.name.lowercase()
                n.endsWith("-setup.exe") && isArchCompatible(n, normalizedArch, requireExplicitArch = true)
            } ?: candidates.firstOrNull {
                val n = it.name.lowercase()
                n.endsWith("-setup.exe") && isArchCompatible(n, normalizedArch, requireExplicitArch = false)
            }
        } else {
            null
        }

        val installerExt = when {
            os.isWindows -> ".msi"
            os.isMacOS -> ".dmg"
            os.isLinux -> ".deb"
            else -> ""
        }
        val installer = candidates.firstOrNull {
            val n = it.name.lowercase()
            n.endsWith(installerExt) && isArchCompatible(n, normalizedArch, requireExplicitArch = true)
        } ?: candidates.firstOrNull {
            val n = it.name.lowercase()
            n.endsWith(installerExt) && isArchCompatible(n, normalizedArch, requireExplicitArch = false)
        }

        // Migrate legacy Windows MSI installations to Inno Setup (.exe) cleanly (EasyADB.iss uninstalls prior MSI
        // before installing), while keeping Windows Portable and Linux DEB / Portable strictly isolated.
        return when (installKind) {
            InstallKind.WindowsInno -> innoExe
            InstallKind.WindowsMsi -> innoExe ?: installer
            InstallKind.WindowsPortable -> portable
            InstallKind.MacOsDmg -> installer ?: portable
            InstallKind.MacOsPortable -> portable ?: installer
            InstallKind.LinuxDeb -> installer
            InstallKind.LinuxPortable -> portable
            InstallKind.DevOrUnknown -> portable ?: innoExe ?: installer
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

    internal fun verifyPackageIntegrity(
        file: Path,
        expectedSize: Long = 0L,
        expectedSha256: String? = null
    ): String {
        val normalized = file.toAbsolutePath().normalize()
        if (!Files.isRegularFile(normalized, NOFOLLOW_LINKS)) {
            throw IOException("Downloaded file does not exist: $normalized")
        }
        val actualSize = Files.size(normalized)
        if (actualSize <= 0L) {
            throw IOException("Downloaded file is empty: $normalized")
        }
        if (expectedSize > 0L && actualSize != expectedSize) {
            throw IOException("File size mismatch: expected $expectedSize bytes, got $actualSize bytes")
        }
        val actualHash = computeSha256(normalized)
        if (!expectedSha256.isNullOrBlank() && !actualHash.equals(expectedSha256, ignoreCase = true)) {
            throw IOException("Checksum mismatch: expected $expectedSha256, got $actualHash")
        }
        return actualHash
    }

    internal fun findCachedDownload(info: UpdateInfo, baseDir: Path = updatesDir): Path? {
        val asset = info.asset ?: return null
        // Never blindly trust a cached file when neither checksum nor expected size is known (e.g. HTML fallback).
        if (info.sha256.isNullOrBlank() && asset.size <= 0L) return null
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

    internal fun isReadOnlyOrTranslocatedMacApp(
        appBundle: Path?,
        isReadOnlyFileStoreCheck: (Path) -> Boolean = { path ->
            runCatching {
                val target = when {
                    Files.exists(path, NOFOLLOW_LINKS) -> path
                    path.parent != null && Files.exists(path.parent, NOFOLLOW_LINKS) -> path.parent
                    else -> null
                }
                target != null && Files.getFileStore(target).isReadOnly
            }.getOrDefault(false)
        }
    ): Boolean {
        if (appBundle == null) return true
        val normalized = appBundle.toAbsolutePath().normalize()
        val unixPath = normalized.toString().replace('\\', '/')
        if (unixPath.contains("/AppTranslocation/", ignoreCase = true)) return true
        return isReadOnlyFileStoreCheck(normalized)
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

    private fun isSharedLinuxPrefix(dir: Path): Boolean {
        val unixPath = dir.toString().replace('\\', '/').trimEnd('/')
            .replace(Regex("^[A-Za-z]:"), "")
        if (unixPath.isEmpty()) return true
        val lower = unixPath.lowercase()
        if (lower in setOf("", "/", "/usr", "/usr/local", "/opt", "/bin", "/home", "/root", "/var", "/etc")) {
            return true
        }
        val leaf = dir.fileName?.toString()?.lowercase().orEmpty()
        if (leaf == ".local") return true
        val userHome = System.getProperty("user.home")?.replace('\\', '/')?.trimEnd('/')
            ?.replace(Regex("^[A-Za-z]:"), "")?.lowercase()
        if (!userHome.isNullOrBlank() && (lower == userHome || lower == "$userHome/.local")) {
            return true
        }
        // Reject paths like /home/<user> directly
        val segments = lower.split('/').filter { it.isNotEmpty() }
        if (segments.size == 2 && segments[0] == "home") return true
        return false
    }

    internal fun resolveLinuxAppRoot(
        executablePath: Path?,
        markerExistsCheck: (Path) -> Boolean = { Files.exists(it, NOFOLLOW_LINKS) }
    ): Path? {
        val exe = executablePath?.toAbsolutePath()?.normalize() ?: return null
        val parent = exe.parent ?: return null
        val candidate = if (parent.fileName?.toString().equals("bin", ignoreCase = true)) {
            parent.parent ?: return null
        } else {
            parent
        }
        if (isSharedLinuxPrefix(candidate)) return null
        val cfgMarker = candidate.resolve("lib").resolve("app").resolve("EasyADB.cfg")
        val runtimeMarker = candidate.resolve("lib").resolve("runtime")
        if (!markerExistsCheck(cfgMarker) || !markerExistsCheck(runtimeMarker)) return null
        return candidate
    }

    internal fun preferredInstallAction(
        info: UpdateInfo,
        os: OS = hostOs,
        executablePath: Path? = currentExecutablePath(),
        existsCheck: (Path) -> Boolean = { Files.exists(it, NOFOLLOW_LINKS) },
        isWritableCheck: (Path) -> Boolean = { Files.isWritable(it) },
        isReadOnlyMacCheck: (Path) -> Boolean = { isReadOnlyOrTranslocatedMacApp(it) }
    ): InstallAction {
        val nameLower = info.asset?.name?.lowercase().orEmpty()
        if (nameLower.isEmpty()) return InstallAction.OpenDownloadedFile
        return when {
            info.installKind == InstallKind.WindowsPortable && nameLower.endsWith(".zip") -> {
                val exeNormalized = executablePath?.toAbsolutePath()?.normalize()
                val appDir = exeNormalized?.parent
                val dirBlocked = appDir != null && existsCheck(appDir) && !isWritableCheck(appDir)
                val exeBlocked = exeNormalized != null && existsCheck(exeNormalized) && !isWritableCheck(exeNormalized)
                if (dirBlocked || exeBlocked) {
                    InstallAction.OpenDownloadedFile
                } else {
                    InstallAction.SelfUpdateAndRestart
                }
            }
            os.isWindows && info.installKind != InstallKind.DevOrUnknown &&
                (nameLower.endsWith(".msi") || nameLower.endsWith(".exe")) ->
                InstallAction.SelfUpdateAndRestart
            os.isMacOS && info.installKind != InstallKind.DevOrUnknown &&
                (nameLower.endsWith(".dmg") || nameLower.endsWith(".zip")) -> {
                val appBundle = resolveMacAppBundle(executablePath)
                when {
                    appBundle != null && !isReadOnlyMacCheck(appBundle) -> InstallAction.SelfUpdateAndRestart
                    nameLower.endsWith(".dmg") -> InstallAction.OpenExternalInstaller
                    else -> InstallAction.OpenDownloadedFile
                }
            }
            os.isLinux && info.installKind == InstallKind.LinuxPortable &&
                (nameLower.endsWith(".tar.gz") || nameLower.endsWith(".zip")) -> {
                val appRoot = resolveLinuxAppRoot(executablePath, markerExistsCheck = existsCheck)
                if (appRoot != null && existsCheck(appRoot) && isWritableCheck(appRoot)) {
                    InstallAction.SelfUpdateAndRestart
                } else {
                    InstallAction.OpenDownloadedFile
                }
            }
            os.isWindows && (nameLower.endsWith(".msi") || nameLower.endsWith(".exe")) ->
                InstallAction.OpenExternalInstaller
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
        val partFile = updatesDir.resolve(
            "${finalFile.fileName}.${ProcessHandle.current().pid()}.${System.nanoTime()}.part"
        ).normalize()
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

            try {
                Files.move(partFile, finalFile, ATOMIC_MOVE, REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(partFile, finalFile, REPLACE_EXISTING)
            }
            succeeded = true
            finalFile
        } finally {
            if (!succeeded) {
                runCatching { Files.deleteIfExists(partFile) }
            }
        }
    }

    fun installUpdate(
        downloadedFile: Path,
        installKind: InstallKind,
        expectedSha256: String? = null
    ): InstallOutcome {
        val file = downloadedFile.toAbsolutePath().normalize()
        val verifiedSha256 = verifyPackageIntegrity(file, expectedSha256 = expectedSha256)

        val nameLower = file.fileName.toString().lowercase()
        return when {
            installKind == InstallKind.WindowsPortable && nameLower.endsWith(".zip") -> {
                val exePath = currentExecutablePath()
                    ?: throw IOException("Cannot locate current executable path")
                val appDir = exePath.parent
                    ?: throw IOException("Cannot locate application directory")
                if (!Files.isWritable(appDir) || (Files.exists(exePath, NOFOLLOW_LINKS) && !Files.isWritable(exePath))) {
                    openInFileManager(file)
                    return InstallOutcome.OpenedExternal(file)
                }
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

            hostOs.isWindows && installKind != InstallKind.DevOrUnknown && nameLower.endsWith(".msi") -> {
                val exePath = currentExecutablePath()
                val requiresElevation = installKind == InstallKind.WindowsMsi ||
                    isInWindowsProgramFiles(exePath) ||
                    (exePath?.parent?.let { !Files.isWritable(it) } ?: true)
                launchWindowsMsiSelfUpdater(
                    pid = ProcessHandle.current().pid(),
                    msiFile = file,
                    appExePath = exePath,
                    requiresElevation = requiresElevation,
                    expectedSha256 = verifiedSha256
                )
                InstallOutcome.Restarting
            }

            hostOs.isWindows && installKind != InstallKind.DevOrUnknown && nameLower.endsWith(".exe") -> {
                val exePath = currentExecutablePath()
                val requiresElevation = requiresWindowsInnoElevation(
                    installKind = installKind,
                    executablePath = exePath
                )
                launchWindowsInnoSelfUpdater(
                    pid = ProcessHandle.current().pid(),
                    setupExe = file,
                    appExePath = exePath,
                    requiresElevation = requiresElevation,
                    expectedSha256 = verifiedSha256
                )
                InstallOutcome.Restarting
            }

            hostOs.isWindows && nameLower.endsWith(".msi") -> {
                ProcessBuilder(
                    "msiexec",
                    "/i", file.toString(),
                    "/norestart",
                    "REBOOT=ReallySuppress",
                    "MSIRESTARTMANAGERCONTROL=Disable",
                    "MSIFASTINSTALL=7"
                ).start()
                InstallOutcome.OpenedExternal(file)
            }

            hostOs.isWindows && nameLower.endsWith(".exe") -> {
                ProcessBuilder(file.toString(), "/NORESTART").start()
                InstallOutcome.OpenedExternal(file)
            }

            hostOs.isMacOS && installKind != InstallKind.DevOrUnknown &&
                (nameLower.endsWith(".dmg") || nameLower.endsWith(".zip")) -> {
                val appBundle = resolveMacAppBundle(currentExecutablePath())
                if (appBundle != null && !isReadOnlyOrTranslocatedMacApp(appBundle)) {
                    val stagingDir = updatesDir.resolve("staging-${System.currentTimeMillis()}").normalize()
                    launchMacSelfUpdater(
                        pid = ProcessHandle.current().pid(),
                        packageFile = file,
                        targetApp = appBundle,
                        stagingDir = stagingDir,
                        isDmg = nameLower.endsWith(".dmg"),
                        requiresAdmin = !canSelfReplaceMacApp(appBundle),
                        expectedSha256 = verifiedSha256
                    )
                    InstallOutcome.Restarting
                } else if (nameLower.endsWith(".dmg")) {
                    ProcessBuilder("open", file.toString()).start()
                    InstallOutcome.OpenedExternal(file)
                } else {
                    openInFileManager(file)
                    InstallOutcome.OpenedExternal(file)
                }
            }

            hostOs.isMacOS && nameLower.endsWith(".dmg") -> {
                ProcessBuilder("open", file.toString()).start()
                InstallOutcome.OpenedExternal(file)
            }

            hostOs.isLinux && installKind == InstallKind.LinuxPortable &&
                (nameLower.endsWith(".tar.gz") || nameLower.endsWith(".zip")) -> {
                val exePath = currentExecutablePath()
                    ?: throw IOException("Cannot locate current executable path")
                val appRoot = resolveLinuxAppRoot(exePath)
                if (appRoot == null || !Files.isWritable(appRoot)) {
                    openInFileManager(file)
                    return InstallOutcome.OpenedExternal(file)
                }
                val relExePath = appRoot.relativize(exePath).toString().replace('\\', '/')
                val stagingDir = updatesDir.resolve("staging-${System.currentTimeMillis()}").normalize()
                if (nameLower.endsWith(".tar.gz")) {
                    extractTarGzSafely(file, stagingDir)
                } else {
                    extractZipSafely(file, stagingDir)
                }
                val extractedExe = findExtractedExecutable(stagingDir, exePath.fileName.toString())
                    ?: throw IOException("Invalid portable archive: ${exePath.fileName} not found")
                val extractedRoot = resolveLinuxAppRoot(extractedExe)
                    ?: throw IOException("Cannot locate valid EasyADB application root inside archive")
                launchLinuxPortableSelfUpdater(
                    pid = ProcessHandle.current().pid(),
                    sourceDir = extractedRoot,
                    targetDir = appRoot,
                    relativeExePath = relExePath,
                    stagingDir = stagingDir
                )
                InstallOutcome.Restarting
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

    private fun ensureNoSymlinkAncestors(root: Path, target: Path) {
        val normalizedRoot = root.toAbsolutePath().normalize()
        val normalizedTarget = target.toAbsolutePath().normalize()
        if (!normalizedTarget.startsWith(normalizedRoot)) {
            throw IOException("Unsafe archive path outside target root: $target")
        }
        val rel = normalizedRoot.relativize(normalizedTarget)
        var current = normalizedRoot
        for (part in rel) {
            current = current.resolve(part)
            if (Files.exists(current, NOFOLLOW_LINKS) && Files.isSymbolicLink(current)) {
                throw IOException("Unsafe symlink traversal component: $current")
            }
        }
    }

    private fun extractZipSafely(zipPath: Path, targetDir: Path) {
        Files.createDirectories(targetDir)
        val normalizedTarget = targetDir.toAbsolutePath().normalize()
        ZipFile.builder().setPath(zipPath).get().use { zip ->
            val entries = zip.entries
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isUnixSymlink) {
                    throw IOException("Unsafe zip symlink entry rejected: ${entry.name}")
                }
                val dest = normalizedTarget.resolve(entry.name).normalize()
                if (!dest.startsWith(normalizedTarget)) {
                    throw IOException("Unsafe zip entry: ${entry.name}")
                }
                ensureNoSymlinkAncestors(normalizedTarget, dest)
                if (entry.isDirectory) {
                    Files.createDirectories(dest)
                } else {
                    Files.createDirectories(dest.parent)
                    if (Files.isSymbolicLink(dest)) {
                        throw IOException("Refusing to overwrite symlink in zip extraction: ${entry.name}")
                    }
                    zip.getInputStream(entry).use { input ->
                        Files.copy(input, dest, REPLACE_EXISTING)
                    }
                    if ((entry.unixMode and 0b001_000_000) != 0) {
                        dest.toFile().setExecutable(true, false)
                    }
                }
            }
        }
    }

    internal fun extractTarGzSafely(tarGzPath: Path, targetDir: Path) {
        Files.createDirectories(targetDir)
        val normalizedTarget = targetDir.toAbsolutePath().normalize()
        val realRoot = normalizedTarget.toRealPath()
        val createdSymlinks = mutableListOf<Path>()
        Files.newInputStream(tarGzPath).use { fileIn ->
            BufferedInputStream(fileIn).use { bufferedIn ->
                GzipCompressorInputStream(bufferedIn).use { gzipIn ->
                    TarArchiveInputStream(gzipIn).use { tarIn ->
                        while (true) {
                            val entry = tarIn.nextEntry ?: break
                            val dest = normalizedTarget.resolve(entry.name).normalize()
                            if (!dest.startsWith(normalizedTarget)) {
                                throw IOException("Unsafe tar entry: ${entry.name}")
                            }
                            if (entry.isLink) {
                                throw IOException("Unsafe tar hardlink rejected: ${entry.name}")
                            }
                            when {
                                entry.isDirectory -> {
                                    ensureNoSymlinkAncestors(normalizedTarget, dest)
                                    Files.createDirectories(dest)
                                }
                                entry.isSymbolicLink -> {
                                    ensureNoSymlinkAncestors(normalizedTarget, dest.parent)
                                    Files.createDirectories(dest.parent)
                                    val linkTarget = Path.of(entry.linkName)
                                    if (linkTarget.isAbsolute) {
                                        throw IOException("Unsafe absolute tar symlink: ${entry.name} -> ${entry.linkName}")
                                    }
                                    val resolved = dest.parent.resolve(linkTarget).normalize()
                                    if (!resolved.startsWith(normalizedTarget)) {
                                        throw IOException("Unsafe tar symlink: ${entry.name} -> ${entry.linkName}")
                                    }
                                    ensureNoSymlinkAncestors(normalizedTarget, resolved)
                                    if (Files.exists(dest, NOFOLLOW_LINKS)) {
                                        Files.deleteIfExists(dest)
                                    }
                                    Files.createSymbolicLink(dest, linkTarget)
                                    createdSymlinks.add(dest)
                                }
                                entry.isFile -> {
                                    ensureNoSymlinkAncestors(normalizedTarget, dest)
                                    Files.createDirectories(dest.parent)
                                    if (Files.isSymbolicLink(dest)) {
                                        throw IOException("Refusing to overwrite symlink in tar extraction: ${entry.name}")
                                    }
                                    Files.copy(tarIn, dest, REPLACE_EXISTING)
                                    if ((entry.mode and 0b001_000_000) != 0) {
                                        dest.toFile().setExecutable(true, false)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        // Post-validate every created symlink resolves inside realRoot (blocks chained symlink escapes).
        for (link in createdSymlinks) {
            if (Files.exists(link)) {
                val resolvedReal = link.toRealPath()
                if (!resolvedReal.startsWith(realRoot)) {
                    runCatching { Files.deleteIfExists(link) }
                    throw IOException("Chained tar symlink escapes target root: $link -> $resolvedReal")
                }
            }
        }
    }

    private fun findExtractedExecutable(stagingDir: Path, exeName: String): Path? {
        Files.walk(stagingDir, 4).use { stream ->
            return stream.filter { Files.isRegularFile(it) && it.fileName.toString().equals(exeName, ignoreCase = true) }
                .findFirst()
                .orElse(null)
        }
    }

    private fun findExtractedAppRoot(stagingDir: Path, exeName: String): Path? =
        findExtractedExecutable(stagingDir, exeName)?.parent

    private fun writePowerShellScript(scriptPath: Path, script: String) {
        val bytes = script.toByteArray(Charsets.UTF_8)
        Files.newOutputStream(scriptPath, CREATE, TRUNCATE_EXISTING, WRITE).use { out ->
            out.write(UTF8_BOM)
            out.write(bytes)
        }
    }

    private fun launchPowerShellScript(scriptPath: Path, args: List<String>) {
        val command = mutableListOf(
            "powershell.exe",
            "-NoProfile",
            "-ExecutionPolicy", "Bypass",
            "-WindowStyle", "Hidden",
            "-File", scriptPath.toAbsolutePath().normalize().toString()
        )
        command.addAll(args)
        ProcessBuilder(command).start()
    }

    internal fun buildWindowsPortableUpdateArgs(
        pid: Long,
        sourceDir: Path,
        targetDir: Path,
        exeName: String,
        stagingDir: Path,
        scriptPath: Path,
        logFile: Path
    ): List<String> = listOf(
        "-PidToWait", pid.toString(),
        "-SourceDir", sourceDir.toAbsolutePath().normalize().toString(),
        "-TargetDir", targetDir.toAbsolutePath().normalize().toString(),
        "-ExeName", exeName,
        "-StagingDir", stagingDir.toAbsolutePath().normalize().toString(),
        "-ScriptPath", scriptPath.toAbsolutePath().normalize().toString(),
        "-LogFile", logFile.toAbsolutePath().normalize().toString()
    )

    internal fun buildWindowsPortableUpdateScript(): String {
        val d = '$'
        return """
            param(
                [Parameter(Mandatory = ${d}true)][int]${d}PidToWait,
                [Parameter(Mandatory = ${d}true)][string]${d}SourceDir,
                [Parameter(Mandatory = ${d}true)][string]${d}TargetDir,
                [Parameter(Mandatory = ${d}true)][string]${d}ExeName,
                [Parameter(Mandatory = ${d}true)][string]${d}StagingDir,
                [Parameter(Mandatory = ${d}true)][string]${d}ScriptPath,
                [Parameter(Mandatory = ${d}true)][string]${d}LogFile
            )
            ${d}ErrorActionPreference = 'Stop'

            function Write-UpdateLog([string]${d}message) {
                try {
                    ${d}logDir = Split-Path -Path ${d}LogFile -Parent
                    if (${d}logDir -and -not (Test-Path -LiteralPath ${d}logDir)) {
                        New-Item -ItemType Directory -Path ${d}logDir -Force | Out-Null
                    }
                    ${d}ts = Get-Date -Format 'yyyy-MM-dd HH:mm:ss'
                    Add-Content -LiteralPath ${d}LogFile -Value "[${d}ts] ${d}message" -Encoding UTF8 -ErrorAction SilentlyContinue
                } catch {}
            }

            function Test-EasyAdbRunning([int]${d}targetPid, [string]${d}targetExeFull) {
                ${d}mainAlive = ${d}null -ne (Get-Process -Id ${d}targetPid -ErrorAction SilentlyContinue)
                ${d}siblingAlive = ${d}false
                if (${d}targetExeFull) {
                    try {
                        ${d}siblings = Get-Process -Name 'EasyADB' -ErrorAction SilentlyContinue | Where-Object {
                            if (${d}_.Id -eq ${d}targetPid -or -not ${d}_.Path) { return ${d}false }
                            try {
                                return [string]::Equals([System.IO.Path]::GetFullPath(${d}_.Path), ${d}targetExeFull, [System.StringComparison]::OrdinalIgnoreCase)
                            } catch { return ${d}false }
                        }
                        if (${d}siblings) { ${d}siblingAlive = ${d}true }
                    } catch {}
                }
                return (${d}mainAlive -or ${d}siblingAlive)
            }

            try {
                Write-UpdateLog "Starting Windows portable self-update into ${d}TargetDir (pid=${d}PidToWait)"
                ${d}targetExeFull = try { [System.IO.Path]::GetFullPath((Join-Path ${d}TargetDir ${d}ExeName)) } catch { '' }
                for (${d}i = 0; ${d}i -lt 60; ${d}i++) {
                    if (-not (Test-EasyAdbRunning ${d}PidToWait ${d}targetExeFull)) { break }
                    Start-Sleep -Milliseconds 500
                }
                if (Test-EasyAdbRunning ${d}PidToWait ${d}targetExeFull) {
                    Write-UpdateLog 'Timed out waiting for EasyADB processes to exit; aborting portable update without modifying target directory'
                    return
                }
                Start-Sleep -Milliseconds 500

                ${d}targetExe = Join-Path ${d}TargetDir ${d}ExeName
                ${d}unlocked = ${d}false
                for (${d}lockAttempt = 0; ${d}lockAttempt -lt 5; ${d}lockAttempt++) {
                    if (-not (Test-Path -LiteralPath ${d}targetExe)) {
                        ${d}unlocked = ${d}true
                        break
                    }
                    try {
                        ${d}stream = [System.IO.File]::Open(${d}targetExe, [System.IO.FileMode]::Open, [System.IO.FileAccess]::ReadWrite, [System.IO.FileShare]::None)
                        ${d}stream.Close()
                        ${d}unlocked = ${d}true
                        break
                    } catch {
                        Start-Sleep -Milliseconds 500
                    }
                }
                if (-not ${d}unlocked) {
                    Write-UpdateLog "Target executable ${d}targetExe is still locked or read-only; aborting portable update cleanly and recovering app"
                    if (Test-Path -LiteralPath ${d}targetExe) {
                        Start-Process -FilePath ${d}targetExe
                    }
                    return
                }

                for (${d}attempt = 0; ${d}attempt -lt 5; ${d}attempt++) {
                    try {
                        foreach (${d}sub in @('app', 'runtime')) {
                            ${d}srcSub = Join-Path ${d}SourceDir ${d}sub
                            ${d}dstSub = Join-Path ${d}TargetDir ${d}sub
                            if (Test-Path -LiteralPath ${d}srcSub) {
                                & robocopy ${d}srcSub ${d}dstSub /MIR /R:2 /W:1 /NFL /NDL /NJH /NJS /NP | Out-Null
                                if (${d}LASTEXITCODE -ge 8) {
                                    throw "robocopy failed for ${d}sub with exit code ${d}LASTEXITCODE"
                                }
                            }
                        }
                        Get-ChildItem -LiteralPath ${d}SourceDir -Force | Where-Object {
                            ${d}_.Name -notin @('app', 'runtime')
                        } | ForEach-Object {
                            Copy-Item -LiteralPath ${d}_.FullName -Destination ${d}TargetDir -Recurse -Force
                        }
                        break
                    } catch {
                        ${d}errMsg = ${d}_.Exception.Message
                        Write-UpdateLog "Portable sync attempt ${d}attempt failed: ${d}errMsg"
                        Start-Sleep -Milliseconds 800
                        if (${d}attempt -eq 4) { throw }
                    }
                }

                Write-UpdateLog "Relaunching ${d}targetExe"
                Start-Process -FilePath ${d}targetExe
            } catch {
                ${d}errMsg = ${d}_.Exception.Message
                Write-UpdateLog "Windows portable self-update failed: ${d}errMsg"
            } finally {
                Remove-Item -LiteralPath ${d}StagingDir -Recurse -Force -ErrorAction SilentlyContinue
                Remove-Item -LiteralPath ${d}ScriptPath -Force -ErrorAction SilentlyContinue
            }
        """.trimIndent() + "\n"
    }

    internal fun buildWindowsMsiUpdateArgs(
        pid: Long,
        msiFile: Path,
        appExePath: Path?,
        scriptPath: Path,
        logFile: Path,
        requiresElevation: Boolean,
        expectedSha256: String? = null
    ): List<String> {
        val args = mutableListOf(
            "-PidToWait", pid.toString(),
            "-MsiPath", msiFile.toAbsolutePath().normalize().toString(),
            "-AppExe", appExePath?.toAbsolutePath()?.normalize()?.toString().orEmpty(),
            "-InstallDir", appExePath?.toAbsolutePath()?.normalize()?.parent?.toString().orEmpty(),
            "-ScriptPath", scriptPath.toAbsolutePath().normalize().toString(),
            "-LogFile", logFile.toAbsolutePath().normalize().toString(),
            "-RequiresElevation", if (requiresElevation) "1" else "0"
        )
        if (!expectedSha256.isNullOrBlank()) {
            args.add("-ExpectedSha256")
            args.add(expectedSha256.lowercase())
        }
        return args
    }

    internal fun buildWindowsMsiUpdateScript(): String {
        val d = '$'
        return """
            param(
                [Parameter(Mandatory = ${d}true)][int]${d}PidToWait,
                [Parameter(Mandatory = ${d}true)][string]${d}MsiPath,
                [string]${d}AppExe = '',
                [string]${d}InstallDir = '',
                [Parameter(Mandatory = ${d}true)][string]${d}ScriptPath,
                [Parameter(Mandatory = ${d}true)][string]${d}LogFile,
                [int]${d}RequiresElevation = 1,
                [string]${d}ExpectedSha256 = ''
            )
            ${d}ErrorActionPreference = 'Stop'

            function Write-UpdateLog([string]${d}message) {
                try {
                    ${d}logDir = Split-Path -Path ${d}LogFile -Parent
                    if (${d}logDir -and -not (Test-Path -LiteralPath ${d}logDir)) {
                        New-Item -ItemType Directory -Path ${d}logDir -Force | Out-Null
                    }
                    ${d}ts = Get-Date -Format 'yyyy-MM-dd HH:mm:ss'
                    Add-Content -LiteralPath ${d}LogFile -Value "[${d}ts] ${d}message" -Encoding UTF8 -ErrorAction SilentlyContinue
                } catch {}
            }

            function Invoke-ComMethod(${d}target, [string]${d}methodName, [object[]]${d}methodArgs = @()) {
                if (${d}null -eq ${d}target) { return ${d}null }
                ${d}raw = if (${d}target -is [System.Management.Automation.PSObject]) { ${d}target.PSObject.BaseObject } else { ${d}target }
                return ${d}raw.GetType().InvokeMember(
                    ${d}methodName,
                    [System.Reflection.BindingFlags]::InvokeMethod,
                    ${d}null,
                    ${d}raw,
                    ${d}methodArgs
                )
            }

            function Test-EasyAdbRunning([int]${d}targetPid, [string]${d}targetExeFull) {
                ${d}mainAlive = ${d}null -ne (Get-Process -Id ${d}targetPid -ErrorAction SilentlyContinue)
                ${d}siblingAlive = ${d}false
                if (${d}targetExeFull) {
                    try {
                        ${d}siblings = Get-Process -Name 'EasyADB' -ErrorAction SilentlyContinue | Where-Object {
                            if (${d}_.Id -eq ${d}targetPid -or -not ${d}_.Path) { return ${d}false }
                            try {
                                return [string]::Equals([System.IO.Path]::GetFullPath(${d}_.Path), ${d}targetExeFull, [System.StringComparison]::OrdinalIgnoreCase)
                            } catch { return ${d}false }
                        }
                        if (${d}siblings) { ${d}siblingAlive = ${d}true }
                    } catch {}
                }
                return (${d}mainAlive -or ${d}siblingAlive)
            }

            function Start-EasyAdbIfPresent([string]${d}preferredExe, [string]${d}preferredDir) {
                ${d}exeToLaunch = ${d}null
                if (-not [string]::IsNullOrWhiteSpace(${d}preferredExe) -and (Test-Path -LiteralPath ${d}preferredExe)) {
                    ${d}exeToLaunch = ${d}preferredExe
                } elseif (-not [string]::IsNullOrWhiteSpace(${d}preferredDir)) {
                    ${d}dirExe = Join-Path ${d}preferredDir 'EasyADB.exe'
                    if (Test-Path -LiteralPath ${d}dirExe) { ${d}exeToLaunch = ${d}dirExe }
                }
                if (-not ${d}exeToLaunch) {
                    ${d}defaultExe = Join-Path ${d}env:ProgramFiles 'EasyADB\EasyADB.exe'
                    if (Test-Path -LiteralPath ${d}defaultExe) { ${d}exeToLaunch = ${d}defaultExe }
                }
                if (-not ${d}exeToLaunch -and -not [string]::IsNullOrWhiteSpace(${d}env:LOCALAPPDATA)) {
                    ${d}userExe = Join-Path ${d}env:LOCALAPPDATA 'Programs\EasyADB\EasyADB.exe'
                    if (Test-Path -LiteralPath ${d}userExe) { ${d}exeToLaunch = ${d}userExe }
                }
                if (${d}exeToLaunch) {
                    Write-UpdateLog "Relaunching ${d}exeToLaunch"
                    Start-Process -FilePath ${d}exeToLaunch
                } else {
                    Write-UpdateLog 'Relaunch skipped: EasyADB.exe not found'
                }
            }

            function Test-PendingRenameForDir([string]${d}dirPrefix) {
                if ([string]::IsNullOrWhiteSpace(${d}dirPrefix)) { return ${d}false }
                try {
                    ${d}ops = (Get-ItemProperty -Path 'HKLM:\SYSTEM\CurrentControlSet\Control\Session Manager' -Name 'PendingFileRenameOperations' -ErrorAction SilentlyContinue).PendingFileRenameOperations
                    if (${d}ops) {
                        foreach (${d}entry in ${d}ops) {
                            if (${d}entry -and ${d}entry.IndexOf(${d}dirPrefix, [System.StringComparison]::OrdinalIgnoreCase) -ge 0) {
                                return ${d}true
                            }
                        }
                    }
                } catch {}
                return ${d}false
            }

            try {
                Write-UpdateLog "Starting Windows MSI self-update from ${d}MsiPath (pid=${d}PidToWait, elevate=${d}RequiresElevation)"
                ${d}installDirPrefix = if (-not [string]::IsNullOrWhiteSpace(${d}InstallDir)) {
                    ${d}InstallDir.TrimEnd('\') + '\'
                } else { '' }
                ${d}targetExeFull = if (-not [string]::IsNullOrWhiteSpace(${d}AppExe)) {
                    try { [System.IO.Path]::GetFullPath(${d}AppExe) } catch { '' }
                } elseif (-not [string]::IsNullOrWhiteSpace(${d}InstallDir)) {
                    try { [System.IO.Path]::GetFullPath((Join-Path ${d}InstallDir 'EasyADB.exe')) } catch { '' }
                } else { '' }

                for (${d}i = 0; ${d}i -lt 60; ${d}i++) {
                    if (-not (Test-EasyAdbRunning ${d}PidToWait ${d}targetExeFull)) { break }
                    Start-Sleep -Milliseconds 500
                }
                if (Test-EasyAdbRunning ${d}PidToWait ${d}targetExeFull) {
                    Write-UpdateLog 'Timed out waiting for EasyADB processes to exit; aborting MSI update'
                    return
                }
                Start-Sleep -Milliseconds 500

                if (-not [string]::IsNullOrWhiteSpace(${d}ExpectedSha256)) {
                    ${d}actualHash = (Get-FileHash -LiteralPath ${d}MsiPath -Algorithm SHA256).Hash.ToLowerInvariant()
                    if (${d}actualHash -ne ${d}ExpectedSha256.ToLowerInvariant()) {
                        Write-UpdateLog "MSI checksum mismatch before install: expected=${d}ExpectedSha256 actual=${d}actualHash"
                        Start-EasyAdbIfPresent ${d}AppExe ${d}InstallDir
                        return
                    }
                }

                ${d}lcid = ${d}null
                ${d}cultureNames = @(
                    [System.Globalization.CultureInfo]::CurrentUICulture.Name,
                    [System.Globalization.CultureInfo]::InstalledUICulture.Name
                )
                foreach (${d}cultureName in ${d}cultureNames) {
                    if ([string]::IsNullOrWhiteSpace(${d}cultureName)) { continue }
                    if (${d}cultureName -match '^(?i)zh-(Hans|CN|SG)\b') {
                        ${d}lcid = '2052'
                        break
                    }
                    if (${d}cultureName -match '^(?i)zh-(Hant|TW|HK|MO)\b') {
                        ${d}lcid = '1028'
                        break
                    }
                }

                ${d}hasTransform = ${d}false
                if (${d}lcid) {
                    ${d}installer = ${d}null
                    ${d}db = ${d}null
                    ${d}view = ${d}null
                    ${d}record = ${d}null
                    try {
                        ${d}installer = New-Object -ComObject WindowsInstaller.Installer
                        ${d}db = Invoke-ComMethod ${d}installer 'OpenDatabase' @(${d}MsiPath, 0)
                        ${d}query = "SELECT Name FROM _Storages WHERE Name = '${d}lcid'"
                        ${d}view = Invoke-ComMethod ${d}db 'OpenView' @(${d}query)
                        [void](Invoke-ComMethod ${d}view 'Execute' @())
                        ${d}record = Invoke-ComMethod ${d}view 'Fetch' @()
                        if (${d}null -ne ${d}record) {
                            ${d}hasTransform = ${d}true
                        }
                        [void](Invoke-ComMethod ${d}view 'Close' @())
                    } catch {
                        ${d}errMsg = ${d}_.Exception.Message
                        Write-UpdateLog "MSI transform probe skipped: ${d}errMsg"
                    } finally {
                        if (${d}null -ne ${d}record) { [void][System.Runtime.InteropServices.Marshal]::FinalReleaseComObject(${d}record) }
                        if (${d}null -ne ${d}view) { [void][System.Runtime.InteropServices.Marshal]::FinalReleaseComObject(${d}view) }
                        if (${d}null -ne ${d}db) { [void][System.Runtime.InteropServices.Marshal]::FinalReleaseComObject(${d}db) }
                        if (${d}null -ne ${d}installer) { [void][System.Runtime.InteropServices.Marshal]::FinalReleaseComObject(${d}installer) }
                        [System.GC]::Collect()
                        [System.GC]::WaitForPendingFinalizers()
                    }
                }

                ${d}msiArgs = @(
                    '/i',
                    ('"{0}"' -f ${d}MsiPath),
                    '/passive',
                    '/norestart',
                    'REBOOT=ReallySuppress',
                    'MSIRESTARTMANAGERCONTROL=Disable',
                    'MSIFASTINSTALL=7'
                )
                if (-not [string]::IsNullOrWhiteSpace(${d}InstallDir)) {
                    ${d}cleanInstallDir = ${d}InstallDir.TrimEnd('\')
                    if (${d}cleanInstallDir) {
                        ${d}msiArgs += ('INSTALLDIR="{0}"' -f ${d}cleanInstallDir)
                    }
                }
                if (${d}hasTransform -and ${d}lcid) {
                    ${d}msiArgs += "TRANSFORMS=:${d}lcid"
                }

                ${d}isElevated = ([System.Security.Principal.WindowsPrincipal][System.Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole(
                    [System.Security.Principal.WindowsBuiltInRole]::Administrator
                )
                ${d}startParams = @{
                    FilePath     = 'msiexec.exe'
                    ArgumentList = ${d}msiArgs
                    Wait         = ${d}true
                    PassThru     = ${d}true
                }
                if ((${d}RequiresElevation -ne 0) -and -not ${d}isElevated) {
                    ${d}startParams['Verb'] = 'RunAs'
                }
                Write-UpdateLog ("Launching msiexec.exe " + (${d}msiArgs -join ' '))
                try {
                    ${d}proc = Start-Process @startParams
                } catch {
                    ${d}launchErr = ${d}_.Exception.Message
                    Write-UpdateLog "msiexec.exe launch cancelled or failed: ${d}launchErr"
                    Start-EasyAdbIfPresent ${d}AppExe ${d}InstallDir
                    return
                }
                ${d}exitCode = ${d}proc.ExitCode
                Write-UpdateLog "msiexec.exe exited with code ${d}exitCode"

                if (${d}exitCode -eq 0) {
                    Start-Sleep -Milliseconds 400
                    Start-EasyAdbIfPresent ${d}AppExe ${d}InstallDir
                } elseif (${d}exitCode -eq 3010) {
                    # 3010 means reboot was suppressed and some files may be pending replacement. Never trigger OS reboot.
                    if (Test-PendingRenameForDir ${d}installDirPrefix) {
                        Write-UpdateLog 'msiexec returned 3010 with pending file rename operations in EasyADB install directory; skipping immediate relaunch to avoid loading mismatched binaries'
                    } else {
                        Write-UpdateLog 'msiexec returned 3010 with no pending renames for EasyADB install directory; relaunching cleanly'
                        Start-Sleep -Milliseconds 400
                        Start-EasyAdbIfPresent ${d}AppExe ${d}InstallDir
                    }
                } else {
                    Write-UpdateLog "MSI install did not succeed (exitCode=${d}exitCode); recovering previous EasyADB instance"
                    Start-EasyAdbIfPresent ${d}AppExe ${d}InstallDir
                }
            } catch {
                ${d}errMsg = ${d}_.Exception.Message
                Write-UpdateLog "Windows MSI self-update failed: ${d}errMsg"
                Start-EasyAdbIfPresent ${d}AppExe ${d}InstallDir
            } finally {
                Remove-Item -LiteralPath ${d}ScriptPath -Force -ErrorAction SilentlyContinue
            }
        """.trimIndent() + "\n"
    }

    internal fun buildWindowsInnoUpdateArgs(
        pid: Long,
        setupExe: Path,
        appExePath: Path?,
        scriptPath: Path,
        logFile: Path,
        requiresElevation: Boolean,
        expectedSha256: String? = null
    ): List<String> {
        val args = mutableListOf(
            "-PidToWait", pid.toString(),
            "-SetupExe", setupExe.toAbsolutePath().normalize().toString(),
            "-AppExe", appExePath?.toAbsolutePath()?.normalize()?.toString().orEmpty(),
            "-InstallDir", appExePath?.toAbsolutePath()?.normalize()?.parent?.toString().orEmpty(),
            "-ScriptPath", scriptPath.toAbsolutePath().normalize().toString(),
            "-LogFile", logFile.toAbsolutePath().normalize().toString(),
            "-RequiresElevation", if (requiresElevation) "1" else "0"
        )
        if (!expectedSha256.isNullOrBlank()) {
            args.add("-ExpectedSha256")
            args.add(expectedSha256.lowercase())
        }
        return args
    }

    internal fun buildWindowsInnoUpdateScript(): String {
        val d = '$'
        return """
            param(
                [Parameter(Mandatory = ${d}true)][int]${d}PidToWait,
                [Parameter(Mandatory = ${d}true)][string]${d}SetupExe,
                [string]${d}AppExe = '',
                [string]${d}InstallDir = '',
                [Parameter(Mandatory = ${d}true)][string]${d}ScriptPath,
                [Parameter(Mandatory = ${d}true)][string]${d}LogFile,
                [int]${d}RequiresElevation = 0,
                [string]${d}ExpectedSha256 = ''
            )
            ${d}ErrorActionPreference = 'Stop'

            function Write-UpdateLog([string]${d}message) {
                try {
                    ${d}logDir = Split-Path -Path ${d}LogFile -Parent
                    if (${d}logDir -and -not (Test-Path -LiteralPath ${d}logDir)) {
                        New-Item -ItemType Directory -Path ${d}logDir -Force | Out-Null
                    }
                    ${d}ts = Get-Date -Format 'yyyy-MM-dd HH:mm:ss'
                    Add-Content -LiteralPath ${d}LogFile -Value "[${d}ts] ${d}message" -Encoding UTF8 -ErrorAction SilentlyContinue
                } catch {}
            }

            function Test-EasyAdbRunning([int]${d}targetPid, [string]${d}targetExeFull) {
                ${d}mainAlive = ${d}null -ne (Get-Process -Id ${d}targetPid -ErrorAction SilentlyContinue)
                ${d}siblingAlive = ${d}false
                if (${d}targetExeFull) {
                    try {
                        ${d}siblings = Get-Process -Name 'EasyADB' -ErrorAction SilentlyContinue | Where-Object {
                            if (${d}_.Id -eq ${d}targetPid -or -not ${d}_.Path) { return ${d}false }
                            try {
                                return [string]::Equals([System.IO.Path]::GetFullPath(${d}_.Path), ${d}targetExeFull, [System.StringComparison]::OrdinalIgnoreCase)
                            } catch { return ${d}false }
                        }
                        if (${d}siblings) { ${d}siblingAlive = ${d}true }
                    } catch {}
                }
                return (${d}mainAlive -or ${d}siblingAlive)
            }

            function Start-EasyAdbIfPresent([string]${d}preferredExe, [string]${d}preferredDir) {
                ${d}exeToLaunch = ${d}null
                if (-not [string]::IsNullOrWhiteSpace(${d}preferredExe) -and (Test-Path -LiteralPath ${d}preferredExe)) {
                    ${d}exeToLaunch = ${d}preferredExe
                } elseif (-not [string]::IsNullOrWhiteSpace(${d}preferredDir)) {
                    ${d}dirExe = Join-Path ${d}preferredDir 'EasyADB.exe'
                    if (Test-Path -LiteralPath ${d}dirExe) { ${d}exeToLaunch = ${d}dirExe }
                }
                if (-not ${d}exeToLaunch) {
                    ${d}defaultExe = Join-Path ${d}env:ProgramFiles 'EasyADB\EasyADB.exe'
                    if (Test-Path -LiteralPath ${d}defaultExe) { ${d}exeToLaunch = ${d}defaultExe }
                }
                if (-not ${d}exeToLaunch -and -not [string]::IsNullOrWhiteSpace(${d}env:LOCALAPPDATA)) {
                    ${d}userExe = Join-Path ${d}env:LOCALAPPDATA 'Programs\EasyADB\EasyADB.exe'
                    if (Test-Path -LiteralPath ${d}userExe) { ${d}exeToLaunch = ${d}userExe }
                }
                if (${d}exeToLaunch) {
                    Write-UpdateLog "Relaunching ${d}exeToLaunch"
                    Start-Process -FilePath ${d}exeToLaunch
                } else {
                    Write-UpdateLog 'Relaunch skipped: EasyADB.exe not found'
                }
            }

            try {
                Write-UpdateLog "Starting Windows Inno Setup self-update from ${d}SetupExe (pid=${d}PidToWait, elevate=${d}RequiresElevation)"
                ${d}targetExeFull = if (-not [string]::IsNullOrWhiteSpace(${d}AppExe)) {
                    try { [System.IO.Path]::GetFullPath(${d}AppExe) } catch { '' }
                } elseif (-not [string]::IsNullOrWhiteSpace(${d}InstallDir)) {
                    try { [System.IO.Path]::GetFullPath((Join-Path ${d}InstallDir 'EasyADB.exe')) } catch { '' }
                } else { '' }

                for (${d}i = 0; ${d}i -lt 60; ${d}i++) {
                    if (-not (Test-EasyAdbRunning ${d}PidToWait ${d}targetExeFull)) { break }
                    Start-Sleep -Milliseconds 500
                }
                if (Test-EasyAdbRunning ${d}PidToWait ${d}targetExeFull) {
                    Write-UpdateLog 'Timed out waiting for EasyADB processes to exit; aborting Inno Setup update'
                    return
                }
                Start-Sleep -Milliseconds 500

                if (-not [string]::IsNullOrWhiteSpace(${d}ExpectedSha256)) {
                    ${d}actualHash = (Get-FileHash -LiteralPath ${d}SetupExe -Algorithm SHA256).Hash.ToLowerInvariant()
                    if (${d}actualHash -ne ${d}ExpectedSha256.ToLowerInvariant()) {
                        Write-UpdateLog "Inno Setup checksum mismatch before install: expected=${d}ExpectedSha256 actual=${d}actualHash"
                        Start-EasyAdbIfPresent ${d}AppExe ${d}InstallDir
                        return
                    }
                }

                ${d}scopeArg = if (${d}RequiresElevation -ne 0) { '/ALLUSERS' } else { '/CURRENTUSER' }
                ${d}innoArgs = @(
                    '/SILENT',
                    '/NOCANCEL',
                    '/CLOSEAPPLICATIONS',
                    '/FORCECLOSEAPPLICATIONS',
                    '/NORESTART',
                    '/SUPPRESSMSGBOXES',
                    ${d}scopeArg
                )
                if (-not [string]::IsNullOrWhiteSpace(${d}InstallDir)) {
                    ${d}cleanInstallDir = ${d}InstallDir.TrimEnd('\')
                    if (${d}cleanInstallDir) {
                        ${d}innoArgs += ('/DIR="{0}"' -f ${d}cleanInstallDir)
                    }
                }

                ${d}isElevated = ([System.Security.Principal.WindowsPrincipal][System.Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole(
                    [System.Security.Principal.WindowsBuiltInRole]::Administrator
                )
                ${d}startParams = @{
                    FilePath     = ${d}SetupExe
                    ArgumentList = ${d}innoArgs
                    Wait         = ${d}true
                    PassThru     = ${d}true
                }
                if ((${d}RequiresElevation -ne 0) -and -not ${d}isElevated) {
                    ${d}startParams['Verb'] = 'RunAs'
                }
                Write-UpdateLog ("Launching Inno Setup " + (${d}innoArgs -join ' '))
                try {
                    ${d}proc = Start-Process @startParams
                } catch {
                    ${d}launchErr = ${d}_.Exception.Message
                    Write-UpdateLog "Inno Setup launch cancelled or failed: ${d}launchErr"
                    Start-EasyAdbIfPresent ${d}AppExe ${d}InstallDir
                    return
                }
                ${d}exitCode = ${d}proc.ExitCode
                Write-UpdateLog "Inno Setup exited with code ${d}exitCode"

                if (${d}exitCode -eq 0) {
                    Start-Sleep -Milliseconds 400
                    Start-EasyAdbIfPresent ${d}AppExe ${d}InstallDir
                } else {
                    Write-UpdateLog "Inno Setup did not succeed (exitCode=${d}exitCode); recovering previous EasyADB instance"
                    Start-EasyAdbIfPresent ${d}AppExe ${d}InstallDir
                }
            } catch {
                ${d}errMsg = ${d}_.Exception.Message
                Write-UpdateLog "Windows Inno Setup self-update failed: ${d}errMsg"
                Start-EasyAdbIfPresent ${d}AppExe ${d}InstallDir
            } finally {
                Remove-Item -LiteralPath ${d}ScriptPath -Force -ErrorAction SilentlyContinue
            }
        """.trimIndent() + "\n"
    }

    private fun launchWindowsSelfUpdater(
        pid: Long,
        sourceDir: Path,
        targetDir: Path,
        exeName: String,
        stagingDir: Path
    ) {
        Files.createDirectories(updatesDir)
        val scriptPath = Files.createTempFile("easyadb-update-", ".ps1")
        val logFile = updatesDir.resolve("last-update.log").normalize()
        writePowerShellScript(scriptPath, buildWindowsPortableUpdateScript())
        launchPowerShellScript(
            scriptPath = scriptPath,
            args = buildWindowsPortableUpdateArgs(
                pid = pid,
                sourceDir = sourceDir,
                targetDir = targetDir,
                exeName = exeName,
                stagingDir = stagingDir,
                scriptPath = scriptPath,
                logFile = logFile
            )
        )
    }

    private fun launchWindowsMsiSelfUpdater(
        pid: Long,
        msiFile: Path,
        appExePath: Path?,
        requiresElevation: Boolean,
        expectedSha256: String?
    ) {
        Files.createDirectories(updatesDir)
        val scriptPath = Files.createTempFile("easyadb-msi-update-", ".ps1")
        val logFile = updatesDir.resolve("last-update.log").normalize()
        writePowerShellScript(scriptPath, buildWindowsMsiUpdateScript())
        launchPowerShellScript(
            scriptPath = scriptPath,
            args = buildWindowsMsiUpdateArgs(
                pid = pid,
                msiFile = msiFile,
                appExePath = appExePath,
                scriptPath = scriptPath,
                logFile = logFile,
                requiresElevation = requiresElevation,
                expectedSha256 = expectedSha256
            )
        )
    }

    private fun launchWindowsInnoSelfUpdater(
        pid: Long,
        setupExe: Path,
        appExePath: Path?,
        requiresElevation: Boolean,
        expectedSha256: String?
    ) {
        Files.createDirectories(updatesDir)
        val scriptPath = Files.createTempFile("easyadb-inno-update-", ".ps1")
        val logFile = updatesDir.resolve("last-update.log").normalize()
        writePowerShellScript(scriptPath, buildWindowsInnoUpdateScript())
        launchPowerShellScript(
            scriptPath = scriptPath,
            args = buildWindowsInnoUpdateArgs(
                pid = pid,
                setupExe = setupExe,
                appExePath = appExePath,
                scriptPath = scriptPath,
                logFile = logFile,
                requiresElevation = requiresElevation,
                expectedSha256 = expectedSha256
            )
        )
    }

    internal fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    internal fun buildMacSelfUpdateScript(
        pid: Long,
        packageFile: Path,
        targetApp: Path,
        stagingDir: Path,
        scriptPath: Path,
        logFile: Path,
        isDmg: Boolean,
        requiresAdmin: Boolean = false,
        expectedSha256: String? = null
    ): String {
        val targetDir = targetApp.parent
            ?: throw IOException("Cannot locate parent directory for $targetApp")
        val appName = targetApp.fileName.toString()
        val isDmgFlag = if (isDmg) "1" else "0"
        val shaLiteral = expectedSha256?.lowercase().orEmpty()
        val replaceBlock = if (requiresAdmin) {
            // Avoid writing any mutable script file in user-writable staging storage before elevation.
            // Pass an inline immutable command directly to /bin/sh -c via osascript with strict target validation.
            """
            if ! /usr/bin/osascript \
              -e 'on run argv' \
              -e 'set cmd to "set -eu; SRC_APP=\"${'$'}1\"; TARGET_APP=\"${'$'}2\"; TARGET_DIR=\"${'$'}3\"; APP_NAME=\"${'$'}4\"; case \"${'$'}TARGET_APP\" in /*.app) ;; *) echo Invalid target app >&2; exit 1 ;; esac; case \"${'$'}TARGET_APP\" in *..*) echo Invalid target app >&2; exit 1 ;; esac; [ -f \"${'$'}SRC_APP/Contents/Info.plist\" ] || { echo Invalid app bundle >&2; exit 1; }; NEW_APP=\"${'$'}TARGET_DIR/.${'$'}{APP_NAME}.new.${'$'}${'$'}\"; BACKUP_APP=\"${'$'}TARGET_DIR/.${'$'}{APP_NAME}.old.${'$'}${'$'}\"; cleanup_swap() { [ -n \"${'$'}{NEW_APP:-}\" ] && rm -rf \"${'$'}NEW_APP\" 2>/dev/null || true; }; trap cleanup_swap EXIT; rm -rf \"${'$'}NEW_APP\" \"${'$'}BACKUP_APP\"; ditto \"${'$'}SRC_APP\" \"${'$'}NEW_APP\"; xattr -dr com.apple.quarantine \"${'$'}NEW_APP\" 2>/dev/null || true; if [ -e \"${'$'}TARGET_APP\" ]; then mv \"${'$'}TARGET_APP\" \"${'$'}BACKUP_APP\"; fi; if mv \"${'$'}NEW_APP\" \"${'$'}TARGET_APP\"; then NEW_APP=\"\"; rm -rf \"${'$'}BACKUP_APP\" || true; else echo Failed to move updated app into place, rolling back >&2; if [ -e \"${'$'}BACKUP_APP\" ] && [ ! -e \"${'$'}TARGET_APP\" ]; then mv \"${'$'}BACKUP_APP\" \"${'$'}TARGET_APP\" || true; fi; exit 1; fi"' \
              -e 'do shell script ("/bin/sh -c " & quoted form of cmd & " easyadb-swap " & quoted form of (item 1 of argv) & " " & quoted form of (item 2 of argv) & " " & quoted form of (item 3 of argv) & " " & quoted form of (item 4 of argv)) with administrator privileges' \
              -e 'end run' \
              -- "${'$'}SRC_APP" "${'$'}TARGET_APP" "${'$'}TARGET_DIR" "${'$'}APP_NAME"; then
              echo "Admin replacement cancelled or failed; relaunching previous app if present"
              if [ -d "${'$'}TARGET_APP" ]; then
                open -n "${'$'}TARGET_APP" || open "${'$'}TARGET_APP" || true
              fi
              exit 1
            fi
            """.trimIndent()
        } else {
            """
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
            """.trimIndent()
        }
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
            EXPECTED_SHA256=${shellQuote(shaLiteral)}

            mkdir -p "$(dirname "${'$'}LOG_FILE")"
            exec >>"${'$'}LOG_FILE" 2>&1
            echo "[$(date '+%Y-%m-%d %H:%M:%S')] Starting macOS self-update for ${'$'}TARGET_APP from ${'$'}PKG (admin=$requiresAdmin)"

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

            if [ -n "${'$'}EXPECTED_SHA256" ]; then
              ACTUAL_SHA256="$(shasum -a 256 "${'$'}PKG" | awk '{print tolower(${'$'}1)}')"
              if [ "${'$'}ACTUAL_SHA256" != "${'$'}EXPECTED_SHA256" ]; then
                echo "Package checksum mismatch before install: expected=${'$'}EXPECTED_SHA256 actual=${'$'}ACTUAL_SHA256"
                if [ -d "${'$'}TARGET_APP" ]; then
                  open -n "${'$'}TARGET_APP" || open "${'$'}TARGET_APP" || true
                fi
                exit 1
              fi
            fi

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

            if [ -z "${'$'}SRC_APP" ] || [ ! -d "${'$'}SRC_APP" ] || [ ! -f "${'$'}SRC_APP/Contents/Info.plist" ]; then
              echo "Could not locate valid .app bundle inside ${'$'}PKG"
              exit 1
            fi

            HOST_ARCH="$(uname -m)"
            SRC_BIN="$(find "${'$'}SRC_APP/Contents/MacOS" -maxdepth 1 -type f -perm -111 | head -n 1 || true)"
            if [ -n "${'$'}SRC_BIN" ] && command -v lipo >/dev/null 2>&1; then
              BIN_ARCHS="$(lipo -archs "${'$'}SRC_BIN" 2>/dev/null || true)"
              case " ${'$'}BIN_ARCHS " in
                *" ${'$'}HOST_ARCH "*) ;;
                *)
                  echo "Architecture mismatch: host=${'$'}HOST_ARCH binary=${'$'}BIN_ARCHS; aborting without replacing ${'$'}TARGET_APP"
                  if [ -d "${'$'}TARGET_APP" ]; then
                    open -n "${'$'}TARGET_APP" || open "${'$'}TARGET_APP" || true
                  fi
                  exit 1
                  ;;
              esac
            fi

            ${replaceBlock.replace("\n", "\n            ")}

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
        isDmg: Boolean,
        requiresAdmin: Boolean,
        expectedSha256: String?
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
            isDmg = isDmg,
            requiresAdmin = requiresAdmin,
            expectedSha256 = expectedSha256
        )
        Files.writeString(scriptPath, script)
        scriptPath.toFile().setExecutable(true, true)
        ProcessBuilder(
            "/bin/sh",
            "-c",
            "nohup /bin/sh ${shellQuote(scriptPath.toAbsolutePath().normalize().toString())} >/dev/null 2>&1 </dev/null &"
        ).start()
    }

    internal fun buildLinuxPortableUpdateScript(
        pid: Long,
        sourceDir: Path,
        targetDir: Path,
        relativeExePath: String,
        stagingDir: Path,
        scriptPath: Path,
        logFile: Path
    ): String {
        return """
            #!/bin/sh
            set -eu
            PID=${shellQuote(pid.toString())}
            SRC_DIR=${shellQuote(sourceDir.toAbsolutePath().normalize().toString())}
            TARGET_DIR=${shellQuote(targetDir.toAbsolutePath().normalize().toString())}
            REL_EXE=${shellQuote(relativeExePath)}
            STAGING_DIR=${shellQuote(stagingDir.toAbsolutePath().normalize().toString())}
            SCRIPT_PATH=${shellQuote(scriptPath.toAbsolutePath().normalize().toString())}
            LOG_FILE=${shellQuote(logFile.toAbsolutePath().normalize().toString())}

            mkdir -p "$(dirname "${'$'}LOG_FILE")"
            exec >>"${'$'}LOG_FILE" 2>&1
            echo "[$(date '+%Y-%m-%d %H:%M:%S')] Starting Linux portable self-update into ${'$'}TARGET_DIR"

            NEW_STAGE="${'$'}TARGET_DIR/.easyadb-update.new.${'$'}${'$'}"
            BACKUP_STAGE="${'$'}TARGET_DIR/.easyadb-update.old.${'$'}${'$'}"
            SWAPPED_ITEMS=""

            rollback() {
              echo "Rolling back Linux portable update"
              for rel in ${'$'}SWAPPED_ITEMS; do
                if [ -e "${'$'}BACKUP_STAGE/${'$'}rel" ]; then
                  rm -rf "${'$'}TARGET_DIR/${'$'}rel" || true
                  mkdir -p "$(dirname "${'$'}TARGET_DIR/${'$'}rel")" || true
                  mv "${'$'}BACKUP_STAGE/${'$'}rel" "${'$'}TARGET_DIR/${'$'}rel" || true
                fi
              done
            }

            cleanup() {
              rm -rf "${'$'}NEW_STAGE" || true
              rm -rf "${'$'}STAGING_DIR" || true
              rm -f "${'$'}SCRIPT_PATH" || true
            }
            trap cleanup EXIT

            if [ ! -f "${'$'}TARGET_DIR/lib/app/EasyADB.cfg" ] || [ ! -d "${'$'}TARGET_DIR/lib/runtime" ]; then
              echo "Refusing Linux portable update: target directory lacks EasyADB installation markers"
              exit 1
            fi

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

            # Stage full new payload on the same filesystem first so disk-full/IO errors leave TARGET_DIR untouched.
            rm -rf "${'$'}NEW_STAGE" "${'$'}BACKUP_STAGE"
            mkdir -p "${'$'}NEW_STAGE" "${'$'}BACKUP_STAGE"

            MANAGED_ITEMS=""
            if [ -e "${'$'}SRC_DIR/${'$'}REL_EXE" ]; then
              MANAGED_ITEMS="${'$'}MANAGED_ITEMS ${'$'}REL_EXE"
            fi
            if [ -d "${'$'}SRC_DIR/lib/app" ]; then
              MANAGED_ITEMS="${'$'}MANAGED_ITEMS lib/app"
            fi
            if [ -d "${'$'}SRC_DIR/lib/runtime" ]; then
              MANAGED_ITEMS="${'$'}MANAGED_ITEMS lib/runtime"
            fi
            if [ -f "${'$'}SRC_DIR/lib/libapplauncher.so" ]; then
              MANAGED_ITEMS="${'$'}MANAGED_ITEMS lib/libapplauncher.so"
            fi
            if [ -f "${'$'}SRC_DIR/lib/EasyADB.png" ]; then
              MANAGED_ITEMS="${'$'}MANAGED_ITEMS lib/EasyADB.png"
            fi
            if [ -f "${'$'}SRC_DIR/.portable" ]; then
              if [ -d "${'$'}TARGET_DIR/.portable" ]; then
                echo "Skipping .portable marker update: existing target .portable is a directory"
              else
                MANAGED_ITEMS="${'$'}MANAGED_ITEMS .portable"
              fi
            fi

            for rel in ${'$'}MANAGED_ITEMS; do
              mkdir -p "$(dirname "${'$'}NEW_STAGE/${'$'}rel")"
              cp -a "${'$'}SRC_DIR/${'$'}rel" "${'$'}NEW_STAGE/${'$'}rel"
            done

            for rel in ${'$'}MANAGED_ITEMS; do
              if [ -e "${'$'}TARGET_DIR/${'$'}rel" ]; then
                mkdir -p "$(dirname "${'$'}BACKUP_STAGE/${'$'}rel")"
                if ! mv "${'$'}TARGET_DIR/${'$'}rel" "${'$'}BACKUP_STAGE/${'$'}rel"; then
                  rollback
                  exit 1
                fi
                SWAPPED_ITEMS="${'$'}SWAPPED_ITEMS ${'$'}rel"
              fi
              mkdir -p "$(dirname "${'$'}TARGET_DIR/${'$'}rel")"
              if ! mv "${'$'}NEW_STAGE/${'$'}rel" "${'$'}TARGET_DIR/${'$'}rel"; then
                rollback
                exit 1
              fi
            done

            rm -rf "${'$'}BACKUP_STAGE" || true
            TARGET_EXE="${'$'}TARGET_DIR/${'$'}REL_EXE"
            chmod +x "${'$'}TARGET_EXE" || true
            nohup "${'$'}TARGET_EXE" >/dev/null 2>&1 </dev/null &
            echo "[$(date '+%Y-%m-%d %H:%M:%S')] Linux portable self-update completed"
        """.trimIndent() + "\n"
    }

    private fun launchLinuxPortableSelfUpdater(
        pid: Long,
        sourceDir: Path,
        targetDir: Path,
        relativeExePath: String,
        stagingDir: Path
    ) {
        Files.createDirectories(updatesDir)
        val scriptPath = Files.createTempFile("easyadb-linux-update-", ".sh")
        val logFile = updatesDir.resolve("last-update.log").normalize()
        val script = buildLinuxPortableUpdateScript(
            pid = pid,
            sourceDir = sourceDir,
            targetDir = targetDir,
            relativeExePath = relativeExePath,
            stagingDir = stagingDir,
            scriptPath = scriptPath,
            logFile = logFile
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
