package me.newbieeming.ddmlib

import org.jetbrains.skiko.OS
import org.jetbrains.skiko.hostOs
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

internal object AdbPathResolver {
    fun resolveConfiguredAdb(
        configuredPath: String,
        cachedSystemPath: String?,
        getEnvironment: (String) -> String? = System::getenv,
        homeDirectory: File = File(System.getProperty("user.home")),
        os: OS = hostOs,
        extraSearchDirs: List<Path> = defaultSystemAdbDirs(getEnvironment, homeDirectory.toPath(), os)
    ): String? {
        val live = resolveAdbPath(configuredPath, getEnvironment, homeDirectory, os, extraSearchDirs)
        if (live != null) return live

        val trimmed = configuredPath.trim().removeSurrounding("\"")
        if (!isSystemAdbToken(trimmed, os)) return null

        val cached = cachedSystemPath?.trim()?.removeSurrounding("\"")?.takeIf(String::isNotEmpty) ?: return null
        val cachedPath = runCatching { Path.of(cached) }.getOrNull() ?: return null
        if (!cachedPath.isAbsolute) return null
        return resolveUsableAdb(cachedPath, os)
    }

    fun resolveAdbPath(
        configuredPath: String,
        getEnvironment: (String) -> String? = System::getenv,
        homeDirectory: File = File(System.getProperty("user.home")),
        os: OS = hostOs,
        extraSearchDirs: List<Path> = defaultSystemAdbDirs(getEnvironment, homeDirectory.toPath(), os)
    ): String? {
        val path = configuredPath.trim().removeSurrounding("\"")
        if (path.isBlank()) return null

        val executableName = executableName(os)
        if (!isSystemAdbToken(path, os)) {
            val explicit = runCatching { Path.of(path) }.getOrNull() ?: return null
            return resolveUsableAdb(explicit, os)
        }

        val fromPath = getEnvironment("PATH").orEmpty().splitToSequence(File.pathSeparatorChar)
            .map { it.trim().removeSurrounding("\"") }
            .filter(String::isNotEmpty)
            .mapNotNull { runCatching { Path.of(it, executableName) }.getOrNull() }
        val sdkRoots = sequenceOf(
            getEnvironment("ANDROID_HOME"),
            getEnvironment("ANDROID_SDK_ROOT")
        )
            .filterNotNull()
            .map { it.trim().removeSurrounding("\"") }
            .filter(String::isNotEmpty)
            .mapNotNull { runCatching { Path.of(it, "platform-tools", executableName) }.getOrNull() }
        val fromKnownDirs = extraSearchDirs.asSequence().map { it.resolve(executableName) }

        return (fromPath + sdkRoots + fromKnownDirs)
            .firstNotNullOfOrNull { resolveUsableAdb(it, os) }
    }

    internal fun defaultSystemAdbDirs(
        getEnvironment: (String) -> String? = System::getenv,
        homeDirectory: Path = Path.of(System.getProperty("user.home")),
        os: OS = hostOs
    ): List<Path> = when {
        os.isMacOS -> listOf(
            Path.of("/opt/homebrew/bin"),
            Path.of("/usr/local/bin"),
            Path.of("/opt/local/bin"),
            homeDirectory.resolve("bin"),
            homeDirectory.resolve(".local/bin"),
            homeDirectory.resolve("Library/Android/sdk/platform-tools")
        )
        os.isWindows -> {
            val localAppData = getEnvironment("LOCALAPPDATA")?.takeIf(String::isNotBlank)
                ?.let { runCatching { Path.of(it) }.getOrNull() }
                ?: homeDirectory.resolve("AppData/Local")
            val programData = getEnvironment("ProgramData")?.takeIf(String::isNotBlank)
                ?.let { runCatching { Path.of(it) }.getOrNull() }
                ?: Path.of("C:\\ProgramData")
            listOf(
                homeDirectory.resolve("scoop/shims"),
                homeDirectory.resolve("scoop/apps/adb/current"),
                localAppData.resolve("Microsoft/WinGet/Links"),
                programData.resolve("chocolatey/bin"),
                localAppData.resolve("Android/Sdk/platform-tools")
            )
        }
        os.isLinux -> listOf(
            Path.of("/usr/local/bin"),
            Path.of("/usr/bin"),
            Path.of("/snap/bin"),
            Path.of("/home/linuxbrew/.linuxbrew/bin"),
            homeDirectory.resolve(".local/bin"),
            homeDirectory.resolve("bin"),
            homeDirectory.resolve("Android/Sdk/platform-tools")
        )
        else -> emptyList()
    }

    private fun isSystemAdbToken(token: String, os: OS): Boolean =
        token.equals("adb", ignoreCase = true) || token.equals(executableName(os), ignoreCase = true)

    private fun executableName(os: OS): String = if (os.isWindows) "adb.exe" else "adb"

    private fun resolveUsableAdb(path: Path, os: OS): String? {
        val executableName = executableName(os)
        return runCatching {
            if (!Files.isRegularFile(path) || (!os.isWindows && !Files.isExecutable(path))) return null
            val real = runCatching { path.toRealPath() }.getOrElse { path.toAbsolutePath().normalize() }
            val expectedNameMatches = listOfNotNull(path.fileName?.toString(), real.fileName?.toString())
                .any { it.equals(executableName, ignoreCase = os.isWindows) }
            if (!expectedNameMatches) return null
            real.toString()
        }.getOrNull()
    }
}
