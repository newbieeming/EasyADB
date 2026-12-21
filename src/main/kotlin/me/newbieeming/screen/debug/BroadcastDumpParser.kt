package me.newbieeming.screen.debug

import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val RECORD_ACTION_PATTERN = Regex("""\bu\d+\s+([A-Za-z][A-Za-z0-9_.]+)""")
private val RECORD_EPOCH_PATTERN =
    Regex("""\b(?:time|enqueueTime|startTime|dispatchTime)=(-?\d{10,13})\b""")
private val RECORD_CLOCK_PATTERN = Regex("""\b(?:[01]\d|2[0-3]):[0-5]\d:[0-5]\d\b""")
private val RECORD_ISO_TIME_PATTERN =
    Regex("""\b\d{4}-\d{2}-\d{2}[ T]((?:[01]\d|2[0-3]):[0-5]\d:[0-5]\d)\b""")
private val RECORD_ACTION_FIELD_PATTERN = Regex("""(?:^|[\s{,])act=([^\s,}]+)""")
private val RECORD_FLAGS_PATTERN =
    Regex("""\b(?:flags|mFlags|flg)=(-?(?:0[xX][0-9a-fA-F]+|\d+))""")
private val RECORD_BUNDLE_SQUARE_PATTERN = Regex("""extras\s*[:=]\s*(Bundle\[[^\n]*)""")
private val RECORD_BUNDLE_BRACE_PATTERN = Regex("""extras\s*[:=]\s*(Bundle\{[^\n]*)""")
private val PROCESS_COMPONENT_PATTERN = Regex("""(?:^|[\s:{])(?:\d+:)?([A-Za-z][\w.]*)/(?:u\d+a\d+|\d+)""")
private val INTENT_PACKAGE_PATTERN = Regex("""(?:^|[\s{,])pkg=([^\s,}]+)""")
private val INTENT_COMPONENT_PATTERN = Regex("""(?:^|[\s{,])cmp=([^\s,}]+)""")
private val RECORD_INDEX_PREFIX_PATTERN = Regex("""^(?:Historical(?:\s+Broadcast(?:\s+\w+)?)?|Broadcast)?\s*#\d+:\s*""")
private val RECORD_IDENTITY_PATTERN = Regex("""BroadcastRecord\{([0-9a-fA-F]+\s+u-?\d+\s+[^}]+)\}""")
private val COMPONENT_PATTERN = Regex("""([A-Za-z0-9_.]+)/([A-Za-z0-9_.$]+)""")
private val WHITESPACE_PATTERN = Regex("""\s+""")
private val TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss")

/** 解析 dumpsys activity broadcasts，并生成去掉历史序号与时间文本的稳定指纹。 */
fun parseDumpsysBroadcasts(output: String, fallbackTime: String): List<ReceivedBroadcastItem> {
    val lines = output.replace("\r\n", "\n").lines()
    val records = mutableListOf<ReceivedBroadcastItem>()
    var lineIndex = 0
    while (lineIndex < lines.size) {
        val line = lines[lineIndex]
        if (!isBroadcastRecordStart(line)) {
            lineIndex++
            continue
        }
        val indent = line.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) 0 else it }
        val block = mutableListOf(line)
        var nextIndex = lineIndex + 1
        while (nextIndex < lines.size) {
            val nextLine = lines[nextIndex]
            val continuationHeader = block.size == 1 &&
                isIndexedBroadcastHeader(block.first()) &&
                !block.first().contains("BroadcastRecord{") &&
                nextLine.trim().startsWith("BroadcastRecord{")
            if (isBroadcastRecordStart(nextLine) && !continuationHeader) break
            if (nextLine.isNotBlank() && (leadingWhitespace(nextLine) < indent || isSectionBoundary(nextLine))) break
            block += nextLine
            nextIndex++
        }
        records += parseBroadcastRecord(block, fallbackTime)
        lineIndex = nextIndex
    }
    return records
}

private fun isIndexedBroadcastHeader(line: String): Boolean {
    val trimmed = line.trim()
    return trimmed.startsWith("Historical #") ||
        trimmed.startsWith("Historical Broadcast") && trimmed.contains("#") ||
        trimmed.startsWith("Broadcast #") ||
        (trimmed.startsWith("#") && trimmed.contains(":"))
}

private fun isBroadcastRecordStart(line: String): Boolean {
    val trimmed = line.trim()
    return trimmed.startsWith("Historical #") ||
        (trimmed.startsWith("Historical Broadcast") && trimmed.contains("#")) ||
        trimmed.startsWith("Broadcast #") ||
        trimmed.startsWith("BroadcastRecord{") ||
        (trimmed.startsWith("#") && trimmed.contains("BroadcastRecord{"))
}

private fun isSectionBoundary(line: String): Boolean {
    val trimmed = line.trim()
    return trimmed.startsWith("Active ordered broadcasts") ||
        trimmed.startsWith("Registered receivers") ||
        trimmed.startsWith("Pending broadcasts") ||
        trimmed.startsWith("Receiver Resolver Table") ||
        trimmed.startsWith("BroadcastQueue") ||
        trimmed.startsWith("mReceiverResolver")
}

private fun leadingWhitespace(line: String): Int =
    line.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) line.length else it }

private fun parseBroadcastRecord(blockLines: List<String>, fallbackTime: String): ReceivedBroadcastItem {
    val raw = blockLines.joinToString("\n").trim()
    val block = raw
    val action = extractBroadcastAction(block)
    val flags = RECORD_FLAGS_PATTERN.find(block)?.groupValues?.get(1).orEmpty()
    val bundle = RECORD_BUNDLE_SQUARE_PATTERN.find(block)?.groupValues?.get(1)
        ?: RECORD_BUNDLE_BRACE_PATTERN.find(block)?.groupValues?.get(1)
    val hasExtras = bundle != null ||
        block.contains("(has extras)", ignoreCase = true) ||
        Regex("""\bhasExtras\s*=\s*true\b""", RegexOption.IGNORE_CASE).containsMatchIn(block)
    val extrasSummary = bundle?.take(220) ?: if (hasExtras) "(has extras)" else ""
    val rawSnippet = if (raw.length > 6000) raw.take(6000) + "\n…" else raw
    val identity = RECORD_IDENTITY_PATTERN.find(block)?.groupValues?.get(1)?.trim()
    val normalizedBody = blockLines
        .map { it.trim().replace(RECORD_INDEX_PREFIX_PATTERN, "") }
        .filter(String::isNotEmpty)
        .joinToString(" ")
        .replace(WHITESPACE_PATTERN, " ")
        .trim()
    // 指纹由 BroadcastRecord 标识、时间、flags 与 extras 摘要组成，
    // 历史记录整体下移时不会重复推送。
    val signatureSource = if (identity != null) {
        val timeToken = RECORD_ISO_TIME_PATTERN.find(block)?.value
            ?: RECORD_EPOCH_PATTERN.find(block)?.value
            ?: RECORD_CLOCK_PATTERN.find(block)?.value
            ?: ""
        "$identity|$timeToken|$flags|$extrasSummary"
    } else {
        normalizedBody
    }
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(signatureSource.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    return ReceivedBroadcastItem(
        signature = digest,
        timestamp = extractBroadcastTime(block, fallbackTime),
        action = action,
        sender = extractBroadcastSender(block),
        target = extractBroadcastTarget(block),
        flags = flags,
        extrasSummary = extrasSummary,
        hasExtras = hasExtras,
        raw = rawSnippet
    )
}

private fun extractBroadcastAction(block: String): String {
    RECORD_ACTION_FIELD_PATTERN.find(block)?.groupValues?.get(1)?.let {
        return it.trim('\'', '"', ';', ',')
    }
    RECORD_ACTION_PATTERN.find(block)?.groupValues?.get(1)?.let {
        return it.trim('\'', '"', ';', ',')
    }
    return ""
}

private fun extractBroadcastTime(block: String, fallbackTime: String): String {
    RECORD_EPOCH_PATTERN.find(block)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it >= 0L }?.let {
        val millis = if (it < 10_000_000_000L) it * 1000L else it
        return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(TIME_FORMATTER)
    }
    RECORD_ISO_TIME_PATTERN.find(block)?.groupValues?.get(1)?.let { return it }
    RECORD_CLOCK_PATTERN.find(block)?.value?.let { return it }
    return fallbackTime
}

private fun extractBroadcastSender(block: String): String {
    for (field in listOf("callerPackage", "callingPackage", "callerApp", "caller", "origCaller", "sender")) {
        val value = Regex("""(?m)^\s*${Regex.escape(field)}=(.*)$""").find(block)
            ?.groupValues?.get(1)?.trim()
            ?: continue
        if (value.isBlank() || value.equals("null", ignoreCase = true)) continue
        PROCESS_COMPONENT_PATTERN.find(value)?.groupValues?.get(1)?.let { return it }
        return value.take(100)
    }
    return ""
}

private fun extractBroadcastTarget(block: String): String {
    INTENT_COMPONENT_PATTERN.find(block)?.groupValues?.get(1)?.trim()?.takeIf(String::isNotEmpty)?.let {
        return it
    }
    for (field in listOf("target", "receiver", "receivers", "registeredReceivers")) {
        val value = Regex("""(?m)^\s*${Regex.escape(field)}=(.*)$""").find(block)
            ?.groupValues?.get(1)?.trim()
            ?: continue
        if (value.isBlank() || value == "[]" || value.equals("null", ignoreCase = true)) continue
        val components = COMPONENT_PATTERN.findAll(value)
            .map { "${it.groupValues[1]}/${it.groupValues[2]}" }
            .distinct()
            .toList()
        if (components.isNotEmpty()) {
            val visible = components.take(3).joinToString(", ")
            return if (components.size > 3) "$visible +${components.size - 3}" else visible
        }
        return value.take(100)
    }
    INTENT_PACKAGE_PATTERN.find(block)?.groupValues?.get(1)?.trim()?.takeIf(String::isNotEmpty)?.let {
        return it
    }
    return ""
}

fun filterReceivedBroadcasts(
    items: List<ReceivedBroadcastItem>,
    query: String
): List<ReceivedBroadcastItem> = if (query.isBlank()) {
    items
} else {
    items.filter { it.action.contains(query, ignoreCase = true) }
}
