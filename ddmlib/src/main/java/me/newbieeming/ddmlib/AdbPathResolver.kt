package me.newbieeming.ddmlib

import org.jetbrains.skiko.hostOs
import java.io.File

internal object AdbPathResolver {
    fun resolveConfiguredAdb(
        configuredPath: String,
        cachedSystemPath: String?,
        getEnvironment: (String) -> String? = System::getenv,
        homeDirectory: File = File(System.getProperty("user.home"))
    ): String? {
        val cached = cachedSystemPath?.let(::File)
        if (configuredPath == "adb" && cached != null && cached.isAbsolute && isUsableExecutable(cached)) {
            return cached.absolutePath
        }
        return resolveAdbPath(configuredPath, getEnvironment, homeDirectory)
    }

    fun resolveAdbPath(
        configuredPath: String,
        getEnvironment: (String) -> String? = System::getenv,
        homeDirectory: File = File(System.getProperty("user.home"))
    ): String? {
        val path = configuredPath.trim().removeSurrounding("\"")
        val executableName = if (hostOs.isWindows) "adb.exe" else "adb"
        if (!path.equals("adb", ignoreCase = true) && !path.equals(executableName, ignoreCase = true)) {
            return File(path).takeIf(::isUsableExecutable)?.absolutePath
        }

        val fromPath = getEnvironment("PATH").orEmpty().splitToSequence(File.pathSeparatorChar)
            .map { it.trim().removeSurrounding("\"") }
            .filter(String::isNotEmpty)
            .map { File(it, executableName) }
        val sdkRoots = sequenceOf(
            getEnvironment("ANDROID_HOME"),
            getEnvironment("ANDROID_SDK_ROOT"),
            defaultSdkDirectory(getEnvironment, homeDirectory)?.path
        )
            .filterNotNull()
            .map { it.trim().removeSurrounding("\"") }
            .filter(String::isNotEmpty)
            .map(::File)
        val fromSdk = sdkRoots.map { File(File(it, "platform-tools"), executableName) }
        return (fromPath + fromSdk).firstOrNull(::isUsableExecutable)?.absolutePath
    }

    private fun defaultSdkDirectory(getEnvironment: (String) -> String?, homeDirectory: File): File? = when {
        hostOs.isWindows -> {
            val localAppData = getEnvironment("LOCALAPPDATA")?.takeIf(String::isNotBlank)?.let(::File)
                ?: File(homeDirectory, "AppData/Local")
            File(localAppData, "Android/Sdk")
        }
        hostOs.isMacOS -> File(homeDirectory, "Library/Android/sdk")
        hostOs.isLinux -> File(homeDirectory, "Android/Sdk")
        else -> null
    }

    private fun isUsableExecutable(file: File): Boolean =
        file.isFile && (hostOs.isWindows || file.canExecute())
}
