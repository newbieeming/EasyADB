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

data class AppPermissionInfo(
    val name: String,
    val granted: Boolean,
    val runtime: Boolean
)

data class AppPackageDetails(
    val installed: PackageMetadata,
    val factory: PackageMetadata?,
    val paths: List<String>,
    val size: String,
    val permissions: List<AppPermissionInfo> = emptyList()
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
    val parsed = async {
        DeviceOperate.queryShell("dumpsys package ${quoteShellArgument(packageName)}", device)
            .let { parsePackageDetails(it, packageName) }
    }
    val paths = async { DeviceOperate.packagePaths(packageName, device) }
    val apkPaths = paths.awaitOr(emptyList()).ifEmpty { listOf(path).filter(String::isNotBlank) }
    val size = async { DeviceOperate.getFileSize(apkPaths, device) }
    val (installed, factory, permissions) = parsed.awaitOr(Triple(PackageMetadata(), null, emptyList()))
    AppPackageDetails(installed, factory, apkPaths, size.awaitOr(""), permissions)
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
    val (installed, factory, _) = parsePackageDetails(output, packageName)
    return installed to factory
}

internal fun parsePackageDetails(
    output: String,
    packageName: String
): Triple<PackageMetadata, PackageMetadata?, List<AppPermissionInfo>> {
    val installed = mutableMapOf<String, String>()
    val factory = mutableMapOf<String, String>()
    val requestedPerms = linkedSetOf<String>()
    val installPerms = linkedMapOf<String, Boolean>()
    val runtimePerms = linkedMapOf<String, Boolean>()

    val textFields = setOf("versionName", "firstInstallTime", "lastUpdateTime", "installerPackageName", "dataDir")
    val field = Regex("""^([a-zA-Z]+)=(.*)$""")
    val numberField = Regex("""\b(versionCode|minSdk|targetSdk)=(\d+)""")
    val permStateRegex = Regex("""^([A-Za-z0-9_.$]+):\s*granted=(true|false)\b.*$""")
    val permNameRegex = Regex("""^([A-Za-z0-9_.$]+)$""")

    var section: MutableMap<String, String>? = null
    var matching = false
    var permSection: String? = null
    var permIndent = -1

    for (line in output.lineSequence()) {
        val trimmed = line.trim()
        val indent = line.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) line.length else it }
        when {
            line.trimEnd() == "Packages:" -> { section = installed; matching = false; permSection = null }
            line.trimEnd() == "Hidden system packages:" -> { section = factory; matching = false; permSection = null }
            trimmed.startsWith("Package [") -> {
                matching = trimmed.startsWith("Package [$packageName]")
                permSection = null
            }
            line.isNotBlank() && indent == 0 -> {
                section = null
                matching = false
                permSection = null
            }
            matching -> {
                val values = section ?: continue
                if (section === installed) {
                    if (permSection != null && trimmed.isNotEmpty() && indent <= permIndent) {
                        permSection = null
                    }
                    when (trimmed) {
                        "requested permissions:" -> { permSection = "requested"; permIndent = indent; continue }
                        "install permissions:" -> { permSection = "install"; permIndent = indent; continue }
                        "runtime permissions:" -> { permSection = "runtime"; permIndent = indent; continue }
                    }
                    when (permSection) {
                        "requested" -> {
                            permNameRegex.matchEntire(trimmed)?.let { requestedPerms.add(it.groupValues[1]) }
                            continue
                        }
                        "install" -> {
                            permStateRegex.matchEntire(trimmed)?.let {
                                installPerms[it.groupValues[1]] = it.groupValues[2] == "true"
                            }
                            continue
                        }
                        "runtime" -> {
                            permStateRegex.matchEntire(trimmed)?.let {
                                runtimePerms[it.groupValues[1]] = it.groupValues[2] == "true"
                            }
                            continue
                        }
                    }
                }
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
    val allNames = linkedSetOf<String>().apply {
        addAll(runtimePerms.keys)
        addAll(installPerms.keys)
        addAll(requestedPerms)
    }
    val permissions = allNames.map { name ->
        when {
            name in runtimePerms -> AppPermissionInfo(name, granted = runtimePerms[name] == true, runtime = true)
            name in installPerms -> AppPermissionInfo(name, granted = installPerms[name] == true, runtime = false)
            else -> AppPermissionInfo(name, granted = false, runtime = false)
        }
    }.sortedWith(compareByDescending<AppPermissionInfo> { it.runtime }.thenByDescending { it.granted }.thenBy { it.name })

    return Triple(
        metadata(installed),
        factory.takeIf { it.isNotEmpty() }?.let(::metadata),
        permissions
    )
}
