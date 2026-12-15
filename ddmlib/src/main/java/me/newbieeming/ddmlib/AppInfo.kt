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
    val runtime: Boolean,
    val appOp: String? = null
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
    val appOps = async {
        DeviceOperate.queryShell("appops get ${quoteShellArgument(packageName)}", device)
    }
    val parsed = async {
        val packageDump = DeviceOperate.queryShell("dumpsys package ${quoteShellArgument(packageName)}", device)
        parsePackageDetails(packageDump, packageName, appOps.awaitOr(""))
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

private val PERMISSION_TO_APP_OP = mapOf(
    "android.permission.SYSTEM_ALERT_WINDOW" to "SYSTEM_ALERT_WINDOW",
    "android.permission.MANAGE_EXTERNAL_STORAGE" to "MANAGE_EXTERNAL_STORAGE",
    "android.permission.WRITE_SETTINGS" to "WRITE_SETTINGS",
    "android.permission.REQUEST_INSTALL_PACKAGES" to "REQUEST_INSTALL_PACKAGES",
    "android.permission.PACKAGE_USAGE_STATS" to "GET_USAGE_STATS",
    "android.permission.SCHEDULE_EXACT_ALARM" to "SCHEDULE_EXACT_ALARM",
    "android.permission.MANAGE_MEDIA" to "MANAGE_MEDIA",
    "android.permission.LOADER_USAGE_STATS" to "LOADER_USAGE_STATS",
    "android.permission.USE_FULL_SCREEN_INTENT" to "USE_FULL_SCREEN_INTENT"
)

internal fun appOpForPermission(permission: String): String? = PERMISSION_TO_APP_OP[permission]

internal fun parseAppOps(output: String): Map<String, String> {
    val opLineRegex = Regex("""^([A-Z0-9_]+):\s*(allow|foreground|ignore|deny|default|errored)\b.*$""")
    val uidModes = mutableMapOf<String, String>()
    val packageModes = mutableMapOf<String, String>()
    for (rawLine in output.lineSequence()) {
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty() || trimmed.equals("No operations.", ignoreCase = true)) continue
        val isUidMode = trimmed.startsWith("Uid mode:", ignoreCase = true)
        val body = if (isUidMode) trimmed.substringAfter(':').trim() else trimmed
        val match = opLineRegex.matchEntire(body) ?: continue
        val op = match.groupValues[1]
        val mode = match.groupValues[2].lowercase()
        if (isUidMode) {
            uidModes[op] = mode
        } else {
            packageModes[op] = mode
        }
    }
    val merged = LinkedHashMap<String, String>(uidModes)
    for ((op, mode) in packageModes) {
        if (mode != "default" || op !in merged) {
            merged[op] = mode
        }
    }
    return merged
}

internal fun parsePackageDetails(
    output: String,
    packageName: String,
    appOpsOutput: String = ""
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
    val appOps = if (appOpsOutput.isBlank()) emptyMap() else parseAppOps(appOpsOutput)
    val permissions = allNames.map { name ->
        val appOp = appOpForPermission(name)
        val opMode = appOp?.let(appOps::get)
        val appOpGranted = when (opMode) {
            "allow", "foreground" -> true
            "ignore", "deny", "errored" -> false
            else -> null
        }
        when {
            name in runtimePerms -> AppPermissionInfo(name, granted = runtimePerms[name] == true, runtime = true)
            name in installPerms -> AppPermissionInfo(
                name,
                granted = appOpGranted ?: (installPerms[name] == true),
                runtime = false,
                appOp = appOp
            )
            else -> AppPermissionInfo(name, granted = appOpGranted ?: false, runtime = false, appOp = appOp)
        }
    }.sortedWith(
        compareByDescending<AppPermissionInfo> { it.runtime || it.appOp != null }
            .thenByDescending { it.granted }
            .thenBy { it.name }
    )

    return Triple(
        metadata(installed),
        factory.takeIf { it.isNotEmpty() }?.let(::metadata),
        permissions
    )
}
