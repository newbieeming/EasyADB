package me.newbieeming.screen.file.preview

import me.newbieeming.ddmlib.DeviceFileVersion
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

internal const val UTF8_BOM_SIZE = 3
internal const val UTF16_BOM_SIZE = 2
private const val MIN_UTF8_TRIM = 1
private const val MAX_TRIMMED_UTF8_BYTES = 3

internal val UTF8_BOM = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
internal val UTF16_LE_BOM = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
internal val UTF16_BE_BOM = byteArrayOf(0xFE.toByte(), 0xFF.toByte())

internal enum class PreviewLineEnding {
    LF,
    CRLF,
    CR,
    Mixed
}

internal data class DecodedPreviewText(
    val text: String,
    val charsetName: String,
    val hasBom: Boolean,
    val lineEnding: PreviewLineEnding,
    val readOnlyReasonKey: String? = null
)

internal data class SavedPreviewText(
    val byteCount: Long,
    val charsetName: String,
    val hasBom: Boolean,
    val version: DeviceFileVersion? = null
)

internal data class EncodedPreviewText(
    val bytes: ByteArray,
    val charsetName: String,
    val hasBom: Boolean
)

/**
 * 按 BOM 与严格解码规则还原预览文本，完整文件遇到不可逆字节或混合换行时标记为只读
 *
 * @param bytes 原始文件字节
 * @param truncated 是否为大文件前缀
 * @return 解码结果、编码信息、换行风格与只读原因
 */
internal fun decodePreviewText(bytes: ByteArray, truncated: Boolean): DecodedPreviewText {
    val raw = when {
        bytes.hasPrefix(UTF8_BOM) -> decodeUtf8WithBom(bytes, truncated)
        bytes.hasPrefix(UTF16_LE_BOM) -> decodeUtf16Strict(bytes, Charsets.UTF_16LE, truncated)
        bytes.hasPrefix(UTF16_BE_BOM) -> decodeUtf16Strict(bytes, Charsets.UTF_16BE, truncated)
        else -> decodeUtf8OrLatin1(bytes, truncated)
    }
    val lineEnding = detectLineEnding(raw.text)
    val normalized = if (lineEnding == PreviewLineEnding.Mixed) {
        raw.text.replace("\r\n", "\n").replace('\r', '\n')
    } else {
        normalizeLineEndings(raw.text, lineEnding)
    }
    val readOnlyReason = raw.readOnlyReasonKey ?: if (lineEnding == PreviewLineEnding.Mixed) {
        "file.preview.mixedLineEndingsReadonly"
    } else null
    return raw.copy(text = normalized, lineEnding = lineEnding, readOnlyReasonKey = readOnlyReason)
}

/**
 * 按原文件字符集、BOM 与换行风格编码文本
 *
 * @param text 待编码文本（编辑器内统一使用 LF）
 * @param charsetName 原文件字符集名称
 * @param hasBom 原文件是否包含 BOM
 * @param lineEnding 原文件换行风格
 * @return 编码后的字节与实际编码属性
 */
internal fun encodePreviewText(
    text: String,
    charsetName: String,
    hasBom: Boolean,
    lineEnding: PreviewLineEnding = PreviewLineEnding.LF
): EncodedPreviewText {
    val restored = restoreLineEndings(text, lineEnding)
    return when (charsetName.uppercase()) {
        "UTF-8" -> encodedWithBom(restored.toByteArray(Charsets.UTF_8), UTF8_BOM, hasBom, "UTF-8")
        "UTF-16LE" -> encodedWithBom(restored.toByteArray(Charsets.UTF_16LE), UTF16_LE_BOM, hasBom, "UTF-16LE")
        "UTF-16BE" -> encodedWithBom(restored.toByteArray(Charsets.UTF_16BE), UTF16_BE_BOM, hasBom, "UTF-16BE")
        "ISO-8859-1" -> {
            val bytes = encodeIso88591Strict(restored)
            if (bytes != null) {
                EncodedPreviewText(bytes, "ISO-8859-1", false)
            } else {
                EncodedPreviewText(restored.toByteArray(Charsets.UTF_8), "UTF-8", false)
            }
        }
        else -> error("Unsupported preview charset: $charsetName")
    }
}

/**
 * 检测文本使用的换行符风格
 *
 * @param text 原始解码文本
 * @return 单一换行风格或 Mixed
 */
internal fun detectLineEnding(text: String): PreviewLineEnding {
    var hasLf = false
    var hasCrLf = false
    var hasCr = false
    var index = 0
    while (index < text.length) {
        when (text[index]) {
            '\r' -> {
                if (index + 1 < text.length && text[index + 1] == '\n') {
                    hasCrLf = true
                    index += 1
                } else {
                    hasCr = true
                }
            }
            '\n' -> hasLf = true
        }
        index += 1
    }
    val count = (if (hasLf) 1 else 0) + (if (hasCrLf) 1 else 0) + (if (hasCr) 1 else 0)
    return when {
        count > 1 -> PreviewLineEnding.Mixed
        hasCrLf -> PreviewLineEnding.CRLF
        hasCr -> PreviewLineEnding.CR
        else -> PreviewLineEnding.LF
    }
}

internal fun normalizeLineEndings(text: String, lineEnding: PreviewLineEnding): String = when (lineEnding) {
    PreviewLineEnding.CRLF -> text.replace("\r\n", "\n")
    PreviewLineEnding.CR -> text.replace('\r', '\n')
    PreviewLineEnding.LF -> text
    PreviewLineEnding.Mixed -> text
}

internal fun restoreLineEndings(text: String, lineEnding: PreviewLineEnding): String = when (lineEnding) {
    PreviewLineEnding.CRLF -> text.replace("\n", "\r\n")
    PreviewLineEnding.CR -> text.replace('\n', '\r')
    PreviewLineEnding.LF, PreviewLineEnding.Mixed -> text
}

private fun decodeUtf8WithBom(bytes: ByteArray, truncated: Boolean): DecodedPreviewText {
    val payload = bytes.copyOfRange(UTF8_BOM_SIZE, bytes.size)
    decodeUtf8Strict(payload)?.let {
        return DecodedPreviewText(it, "UTF-8", hasBom = true, lineEnding = PreviewLineEnding.LF)
    }
    if (truncated) {
        trimAndDecodeUtf8(payload)?.let {
            return DecodedPreviewText(it, "UTF-8", hasBom = true, lineEnding = PreviewLineEnding.LF)
        }
    }
    // Preserve raw bytes losslessly and keep file read-only so BOM and invalid bytes are never silently rewritten
    return DecodedPreviewText(
        text = String(bytes, Charsets.ISO_8859_1),
        charsetName = "ISO-8859-1",
        hasBom = true,
        lineEnding = PreviewLineEnding.LF,
        readOnlyReasonKey = "file.preview.decodeReadonly"
    )
}

private fun decodeUtf8OrLatin1(bytes: ByteArray, truncated: Boolean): DecodedPreviewText {
    decodeUtf8Strict(bytes)?.let {
        return DecodedPreviewText(it, "UTF-8", hasBom = false, lineEnding = PreviewLineEnding.LF)
    }
    if (truncated) {
        trimAndDecodeUtf8(bytes)?.let {
            return DecodedPreviewText(it, "UTF-8", hasBom = false, lineEnding = PreviewLineEnding.LF)
        }
    }
    return DecodedPreviewText(String(bytes, Charsets.ISO_8859_1), "ISO-8859-1", false, PreviewLineEnding.LF)
}

private fun trimAndDecodeUtf8(bytes: ByteArray): String? {
    val maxTrim = MAX_TRIMMED_UTF8_BYTES.coerceAtMost(bytes.size)
    for (trim in MIN_UTF8_TRIM..maxTrim) {
        decodeUtf8Strict(bytes.copyOf(bytes.size - trim))?.let { return it }
    }
    return null
}

private fun decodeUtf16Strict(bytes: ByteArray, charset: Charset, truncated: Boolean): DecodedPreviewText {
    val payload = bytes.copyOfRange(UTF16_BOM_SIZE, bytes.size)
    val oddLength = payload.size % UTF16_BOM_SIZE != 0
    val candidate = if (oddLength && truncated) payload.copyOf(payload.size - 1) else payload
    if (!oddLength || truncated) {
        decodeStrict(candidate, charset)?.let {
            return DecodedPreviewText(it, charset.name(), hasBom = true, lineEnding = PreviewLineEnding.LF)
        }
    }
    val safeCandidate = if (oddLength) payload.copyOf(payload.size - 1) else payload
    return DecodedPreviewText(
        text = String(safeCandidate, charset),
        charsetName = charset.name(),
        hasBom = true,
        lineEnding = PreviewLineEnding.LF,
        readOnlyReasonKey = if (truncated) null else "file.preview.decodeReadonly"
    )
}

private fun decodeUtf8Strict(bytes: ByteArray): String? = decodeStrict(bytes, Charsets.UTF_8)

private fun decodeStrict(bytes: ByteArray, charset: Charset): String? {
    val decoder = charset.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    return try {
        decoder.decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: CharacterCodingException) {
        null
    }
}

private fun encodedWithBom(
    payload: ByteArray,
    bom: ByteArray,
    hasBom: Boolean,
    charsetName: String
): EncodedPreviewText = EncodedPreviewText(
    bytes = if (hasBom) bom + payload else payload,
    charsetName = charsetName,
    hasBom = hasBom
)

private fun encodeIso88591Strict(text: String): ByteArray? {
    val encoder = Charsets.ISO_8859_1.newEncoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    return try {
        val buffer = encoder.encode(CharBuffer.wrap(text))
        ByteArray(buffer.remaining()).also(buffer::get)
    } catch (_: CharacterCodingException) {
        null
    }
}

private fun ByteArray.hasPrefix(prefix: ByteArray): Boolean =
    size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }
