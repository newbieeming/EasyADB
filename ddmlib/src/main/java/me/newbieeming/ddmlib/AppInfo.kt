package me.newbieeming.ddmlib

import com.android.ddmlib.IDevice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope

data class AppInfo(val path: String = "", val packageName: String)

suspend fun AppInfo.loadApkMetadata(
    device: IDevice, allowFullPull: Boolean = false, includeManifestMetaData: Boolean = false
): ApkMetadata? =
    readApkMetadata(device, path, allowFullPull, includeManifestMetaData)?.takeIf { it.packageName == packageName }

data class AppPackageDetails(
    val installed: PackageMetadata,
    val factory: PackageMetadata?,
    val paths: List<String>,
    val size: String
)

data class PackageMetadata(
    val versionName: String = "",
    val versionCode: String = "",
    val minSdk: String = "",
    val targetSdk: String = "",
    val installedAt: String = "",
    val updatedAt: String = "",
    val installer: String = "",
    val dataDir: String = ""
)

suspend fun AppInfo.loadInfo(device: IDevice): AppPackageDetails = supervisorScope {
    val metadata = async {
        DeviceOperate.queryShell("dumpsys package ${quoteShellArgument(packageName)}", device)
            .let { parsePackageMetadata(it, packageName) }
    }
    val paths = async { DeviceOperate.packagePaths(packageName, device) }
    val apkPaths = paths.awaitOr(emptyList()).ifEmpty { listOf(path).filter(String::isNotBlank) }
    val size = async { DeviceOperate.getFileSize(apkPaths, device) }
    val (installed, factory) = metadata.awaitOr(PackageMetadata() to null)
    AppPackageDetails(installed, factory, apkPaths, size.awaitOr(""))
}

private suspend fun <T> kotlinx.coroutines.Deferred<T>.awaitOr(fallback: T): T =
    try {
        await()
    } catch (exception: CancellationException) {
        throw exception
    } catch (_: Exception) {
        fallback
    }

internal fun parsePackageMetadata(output: String, packageName: String): Pair<PackageMetadata, PackageMetadata?> {
    val installed = mutableMapOf<String, String>()
    val factory = mutableMapOf<String, String>()
    val textFields = setOf("versionName", "firstInstallTime", "lastUpdateTime", "installerPackageName", "dataDir")
    val field = Regex("""^([a-zA-Z]+)=(.*)$""")
    val numberField = Regex("""\b(versionCode|minSdk|targetSdk)=(\d+)""")
    var section: MutableMap<String, String>? = null
    var matching = false

    for (line in output.lineSequence()) {
        val trimmed = line.trim()
        when {
            line.trimEnd() == "Packages:" -> { section = installed; matching = false }
            line.trimEnd() == "Hidden system packages:" -> { section = factory; matching = false }
            trimmed.startsWith("Package [") -> matching = trimmed.startsWith("Package [$packageName]")
            line.isNotBlank() && line.firstOrNull()?.isWhitespace() == false -> { section = null; matching = false }
            matching -> {
                val values = section ?: continue
                field.matchEntire(trimmed)?.destructured?.let { (key, value) ->
                    if (key in textFields && value != "null") {
                        values.putIfAbsent(key, value)
                    }
                }
                if (trimmed.startsWith("versionCode=")) {
                    for (token in numberField.findAll(trimmed)) {
                        values.putIfAbsent(token.groupValues[1], token.groupValues[2])
                    }
                }
            }
        }
    }
    fun metadata(values: Map<String, String>) = PackageMetadata(
        versionName = values["versionName"].orEmpty(),
        versionCode = values["versionCode"].orEmpty(),
        minSdk = values["minSdk"].orEmpty(),
        targetSdk = values["targetSdk"].orEmpty(),
        installedAt = values["firstInstallTime"].orEmpty(),
        updatedAt = values["lastUpdateTime"].orEmpty(),
        installer = values["installerPackageName"].orEmpty(),
        dataDir = values["dataDir"].orEmpty()
    )
    return metadata(installed) to factory.takeIf { it.isNotEmpty() }?.let(::metadata)
}
