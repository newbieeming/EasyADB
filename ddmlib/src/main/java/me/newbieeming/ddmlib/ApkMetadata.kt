package me.newbieeming.ddmlib

import com.android.ddmlib.IDevice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import net.dongliu.apk.parser.AbstractApkFile
import net.dongliu.apk.parser.ApkFile
import net.dongliu.apk.parser.ByteArrayApkFile
import net.dongliu.apk.parser.parser.BinaryXmlParser
import net.dongliu.apk.parser.parser.XmlTranslator
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.xml.stream.XMLInputFactory
import javax.xml.stream.XMLStreamConstants

data class ManifestMetaData(
    val element: String,
    val componentName: String?,
    val name: String,
    val value: String?,
    val resource: String?
)

data class ApkMetadata(
    val label: String?,
    val packageName: String,
    val versionName: String?,
    val versionCode: Long?,
    val minSdk: String?,
    val targetSdk: String?,
    val manifestMetaData: List<ManifestMetaData>? = null
)

suspend fun readApkMetadata(
    device: IDevice, path: String, allowFullPull: Boolean = false, includeManifestMetaData: Boolean = false
): ApkMetadata? =
    withContext(Dispatchers.IO) {
        if (!path.startsWith('/') || !path.endsWith(".apk", ignoreCase = true) || '\u0000' in path) return@withContext null
        val extracted = try {
            val files = DeviceOperate.readShellBytes(
                device,
                "unzip -p ${quoteShellArgument(path)} AndroidManifest.xml resources.arsc 2>/dev/null",
                maxBytes = 24 * 1024 * 1024
            )
            archiveApkResources(files)?.let { archive ->
                ByteArrayApkFile(archive).use { parseMetadata(it, includeManifestMetaData) }
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (_: Exception) {
            ensureActive()
            null
        }
        if (!allowFullPull || extracted != null && (!includeManifestMetaData || extracted.manifestMetaData != null)) {
            return@withContext extracted
        }

        try {
            val temporary = File.createTempFile("easyadb-apk-", ".apk")
            try {
                AdbTransfer.pullFile(device, path, temporary)
                ensureActive()
                ApkFile(temporary).use { parseMetadata(it, includeManifestMetaData) } ?: extracted
            } finally {
                if (!temporary.delete()) temporary.deleteOnExit()
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (_: Exception) {
            ensureActive()
            extracted
        }
    }

private fun parseMetadata(apk: AbstractApkFile, includeManifestMetaData: Boolean): ApkMetadata? {
    apk.preferredLocale = Locale.getDefault(Locale.Category.DISPLAY)
    val metadata = try {
        apk.apkMeta
    } catch (_: Exception) {
        // Older resource-table readers can fail even when the manifest itself is intact.
        null
    }
    val manifest = if (includeManifestMetaData || metadata == null) {
        try {
            apk.getFileData("AndroidManifest.xml")?.let { data ->
                val translator = XmlTranslator()
                // Decode the manifest without resolving resource references through the table.
                BinaryXmlParser(ByteBuffer.wrap(data), null).apply { xmlStreamer = translator }.parse()
                parseApkManifest(translator.xml)
            }
        } catch (_: Exception) {
            null
        }
    } else null
    val packageName = (metadata?.packageName ?: manifest?.packageName)?.takeIf(String::isNotBlank) ?: return null
    return ApkMetadata(
        label = (metadata?.label ?: manifest?.label)?.trim()?.takeIf {
            it.isNotEmpty() && !it.startsWith('@') && !it.startsWith("resourceId:")
        },
        packageName = packageName,
        versionName = metadata?.versionName ?: manifest?.versionName,
        versionCode = metadata?.versionCode ?: manifest?.versionCode,
        minSdk = metadata?.minSdkVersion ?: manifest?.minSdk,
        targetSdk = metadata?.targetSdkVersion ?: manifest?.targetSdk,
        manifestMetaData = if (includeManifestMetaData) manifest?.metaData else null
    )
}

private const val ANDROID_XML_NAMESPACE = "http://schemas.android.com/apk/res/android"

internal data class DecodedApkManifest(
    val packageName: String?,
    val label: String?,
    val versionName: String?,
    val versionCode: Long?,
    val minSdk: String?,
    val targetSdk: String?,
    val metaData: List<ManifestMetaData>
)

internal fun parseApkManifest(manifest: String): DecodedApkManifest {
    val factory = XMLInputFactory.newFactory().apply {
        setProperty(XMLInputFactory.SUPPORT_DTD, false)
        setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false)
    }
    val reader = factory.createXMLStreamReader(StringReader(manifest))
    val elements = ArrayDeque<Pair<String, String?>>()
    val metadata = mutableListOf<ManifestMetaData>()
    var packageName: String? = null
    var label: String? = null
    var versionName: String? = null
    var versionCode: Long? = null
    var minSdk: String? = null
    var targetSdk: String? = null

    fun androidAttribute(name: String): String? = reader.getAttributeValue(ANDROID_XML_NAMESPACE, name)

    try {
        while (reader.hasNext()) {
            when (reader.next()) {
                XMLStreamConstants.START_ELEMENT -> {
                    val element = reader.localName
                    val name = androidAttribute("name")
                    val owner = elements.lastOrNull()
                    when {
                        element == "manifest" && owner == null -> {
                            packageName = reader.getAttributeValue(null, "package")
                            versionName = androidAttribute("versionName")
                            versionCode = androidAttribute("versionCode")?.toLongOrNull()
                        }
                        element == "uses-sdk" && owner?.first == "manifest" -> {
                            minSdk = androidAttribute("minSdkVersion")
                            targetSdk = androidAttribute("targetSdkVersion")
                        }
                        element == "application" && owner?.first == "manifest" -> label = androidAttribute("label")
                        element == "meta-data" && !name.isNullOrBlank() && owner != null -> {
                            metadata += ManifestMetaData(
                                element = owner.first, componentName = owner.second, name = name,
                                value = androidAttribute("value"), resource = androidAttribute("resource")
                            )
                        }
                    }
                    elements.addLast(element to name)
                }
                XMLStreamConstants.END_ELEMENT -> elements.removeLast()
            }
        }
    } finally {
        reader.close()
    }
    return DecodedApkManifest(packageName, label, versionName, versionCode, minSdk, targetSdk, metadata)
}

/** The two Android resource chunks include their total sizes, regardless of their order in the APK. */
internal fun archiveApkResources(content: ByteArray): ByteArray? {
    val buffer = ByteBuffer.wrap(content).order(ByteOrder.LITTLE_ENDIAN)
    val entries = mutableMapOf<String, Pair<Int, Int>>()
    while (buffer.remaining() >= 8) {
        val start = buffer.position()
        val kind = buffer.getShort().toInt()
        val headerSize = buffer.getShort().toInt()
        val size = buffer.getInt()
        if (headerSize < 8 || size < headerSize || size > content.size - start) return null
        val name = when (kind) {
            0x0003 -> "AndroidManifest.xml"
            0x0002 -> "resources.arsc"
            else -> return null
        }
        if (entries.put(name, start to size) != null) return null
        buffer.position(start + size)
    }
    if (buffer.hasRemaining() || "AndroidManifest.xml" !in entries) return null
    val archive = ByteArrayOutputStream(content.size + 512)
    ZipOutputStream(archive).use { zip ->
        zip.setLevel(Deflater.NO_COMPRESSION)
        entries.forEach { (name, range) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(content, range.first, range.second)
            zip.closeEntry()
        }
    }
    return archive.toByteArray()
}
