package me.newbieeming.screen.debug

internal enum class LogLevel(val code: Char, val priority: Int) {
    Verbose('V', 0),
    Debug('D', 1),
    Info('I', 2),
    Warn('W', 3),
    Error('E', 4);

    companion object {
        fun fromCode(ch: Char): LogLevel = when (ch.uppercaseChar()) {
            'D' -> Debug
            'I' -> Info
            'W' -> Warn
            'E', 'F', 'A' -> Error
            else -> Verbose
        }

        fun parse(token: String): LogLevel? = when (token.lowercase()) {
            "v", "verbose" -> Verbose
            "d", "debug" -> Debug
            "i", "info" -> Info
            "w", "warn", "warning" -> Warn
            "e", "error", "f", "fatal", "a", "assert" -> Error
            else -> null
        }
    }
}

internal data class LogcatEntry(
    val id: Long,
    val raw: String,
    val level: LogLevel,
    val pid: String = "",
    val tag: String = "",
    val message: String = raw
)

private val THREADTIME_DETAIL_REGEX =
    Regex("""^\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2}\.\d+\s+(\d+)\s+\d+\s+([VDIWEFA])\s+(.*?):\s?(.*)$""")

internal fun parseLogcatLine(id: Long, line: String): LogcatEntry {
    val match = THREADTIME_DETAIL_REGEX.matchEntire(line)
    if (match != null) {
        val pid = match.groupValues[1]
        val level = LogLevel.fromCode(match.groupValues[2].first())
        val tag = match.groupValues[3].trim()
        val message = match.groupValues[4]
        return LogcatEntry(id = id, raw = line, level = level, pid = pid, tag = tag, message = message)
    }
    return LogcatEntry(id = id, raw = line, level = LogLevel.Verbose)
}

private val CRASH_PATTERNS = listOf(
    "FATAL EXCEPTION",
    "AndroidRuntime",
    "Fatal signal",
    "SIGSEGV",
    "SIGABRT",
    "beginning of crash",
    "Force finishing activity",
    "Process: "
)

private val STACKTRACE_REGEX = Regex("""^\s*at\s+[\w.$]+\(.*\)|^\s*Caused by:\s+.*""")

internal fun isCrashEntry(entry: LogcatEntry): Boolean =
    (entry.level == LogLevel.Error && entry.tag.equals("AndroidRuntime", ignoreCase = true)) ||
        CRASH_PATTERNS.any { entry.raw.contains(it, ignoreCase = true) }

internal fun isStacktraceEntry(entry: LogcatEntry): Boolean =
    STACKTRACE_REGEX.containsMatchIn(entry.message) ||
        entry.message.contains("Exception:", ignoreCase = false) ||
        entry.message.contains("Error:", ignoreCase = false)

private fun interface FilterPredicate {
    fun matches(entry: LogcatEntry, pidToPackage: Map<String, String>): Boolean
}

private data class ParsedPredicate(val negated: Boolean, val predicate: FilterPredicate)

internal class LogcatFilter private constructor(private val predicates: List<ParsedPredicate>) {
    fun matches(entry: LogcatEntry, minLevel: LogLevel, pidToPackage: Map<String, String>): Boolean {
        if (entry.level.priority < minLevel.priority) return false
        for (item in predicates) {
            val hit = item.predicate.matches(entry, pidToPackage)
            if (if (item.negated) hit else !hit) return false
        }
        return true
    }

    companion object {
        fun parse(query: String): LogcatFilter {
            val tokens = tokenizeQuery(query)
            val predicates = tokens.mapNotNull { rawToken ->
                if (rawToken.isEmpty()) return@mapNotNull null
                val negated = rawToken.startsWith("-") && rawToken.length > 1
                val token = if (negated) rawToken.substring(1) else rawToken
                val predicate = parseToken(token) ?: return@mapNotNull null
                ParsedPredicate(negated, predicate)
            }
            return LogcatFilter(predicates)
        }

        private fun parseToken(token: String): FilterPredicate? {
            val colon = token.indexOf(':')
            if (colon <= 0) {
                return object : FilterPredicate {
                    override fun matches(entry: LogcatEntry, pidToPackage: Map<String, String>): Boolean =
                        entry.raw.contains(token, ignoreCase = true)
                }
            }
            val rawKey = token.substring(0, colon)
            val isRegex = rawKey.endsWith("~")
            val key = (if (isRegex) rawKey.dropLast(1) else rawKey).lowercase()
            val value = token.substring(colon + 1)
            if (value.isEmpty()) return null

            val regex = if (isRegex) runCatching { Regex(value, RegexOption.IGNORE_CASE) }.getOrNull() else null

            return when (key) {
                "package", "pkg" -> object : FilterPredicate {
                    override fun matches(entry: LogcatEntry, pidToPackage: Map<String, String>): Boolean {
                        val pkg = pidToPackage[entry.pid].orEmpty()
                        return if (regex != null) {
                            regex.containsMatchIn(pkg) || (pkg.isEmpty() && regex.containsMatchIn(entry.raw))
                        } else {
                            pkg.contains(value, ignoreCase = true) ||
                                (pkg.isEmpty() && entry.raw.contains(value, ignoreCase = true))
                        }
                    }
                }
                "tag" -> object : FilterPredicate {
                    override fun matches(entry: LogcatEntry, pidToPackage: Map<String, String>): Boolean =
                        if (regex != null) regex.containsMatchIn(entry.tag)
                        else entry.tag.contains(value, ignoreCase = true)
                }
                "pid" -> object : FilterPredicate {
                    override fun matches(entry: LogcatEntry, pidToPackage: Map<String, String>): Boolean =
                        entry.pid == value
                }
                "level" -> {
                    val lvl = LogLevel.parse(value) ?: return null
                    object : FilterPredicate {
                        override fun matches(entry: LogcatEntry, pidToPackage: Map<String, String>): Boolean =
                            entry.level.priority >= lvl.priority
                    }
                }
                "message", "msg" -> object : FilterPredicate {
                    override fun matches(entry: LogcatEntry, pidToPackage: Map<String, String>): Boolean =
                        if (regex != null) regex.containsMatchIn(entry.message)
                        else entry.message.contains(value, ignoreCase = true)
                }
                "is" -> when (value.lowercase()) {
                    "crash" -> object : FilterPredicate {
                        override fun matches(entry: LogcatEntry, pidToPackage: Map<String, String>): Boolean =
                            isCrashEntry(entry)
                    }
                    "stacktrace" -> object : FilterPredicate {
                        override fun matches(entry: LogcatEntry, pidToPackage: Map<String, String>): Boolean =
                            isStacktraceEntry(entry)
                    }
                    else -> null
                }
                else -> object : FilterPredicate {
                    override fun matches(entry: LogcatEntry, pidToPackage: Map<String, String>): Boolean =
                        entry.raw.contains(token, ignoreCase = true)
                }
            }
        }

        private fun tokenizeQuery(query: String): List<String> {
            val result = mutableListOf<String>()
            val current = StringBuilder()
            var inQuotes = false
            for (ch in query) {
                when {
                    ch == '"' -> inQuotes = !inQuotes
                    ch.isWhitespace() && !inQuotes -> {
                        if (current.isNotEmpty()) {
                            result.add(current.toString())
                            current.clear()
                        }
                    }
                    else -> current.append(ch)
                }
            }
            if (current.isNotEmpty()) result.add(current.toString())
            return result
        }
    }
}

internal data class LogcatSuggestion(val token: String, val hintKey: String)

private val BASE_SUGGESTIONS = listOf(
    LogcatSuggestion("package:", "logcat.hint.package"),
    LogcatSuggestion("package~:", "logcat.hint.packageRegex"),
    LogcatSuggestion("tag:", "logcat.hint.tag"),
    LogcatSuggestion("tag~:", "logcat.hint.tagRegex"),
    LogcatSuggestion("pid:", "logcat.hint.pid"),
    LogcatSuggestion("level:", "logcat.hint.level"),
    LogcatSuggestion("message:", "logcat.hint.message"),
    LogcatSuggestion("is:crash", "logcat.hint.crash"),
    LogcatSuggestion("is:stacktrace", "logcat.hint.stacktrace"),
    LogcatSuggestion("-tag:", "logcat.hint.excludeTag"),
    LogcatSuggestion("-package:", "logcat.hint.excludePackage")
)

internal fun logcatSuggestions(
    query: String,
    knownPackages: Collection<String>,
    knownTags: Collection<String>
): List<LogcatSuggestion> {
    val trailingSpace = query.isEmpty() || query.last().isWhitespace()
    val currentToken = if (trailingSpace) "" else query.substringAfterLast(' ')
    val negated = currentToken.startsWith("-")
    val body = if (negated) currentToken.substring(1) else currentToken
    val prefixSign = if (negated) "-" else ""

    if (body.startsWith("level:", ignoreCase = true)) {
        val typed = body.substringAfter(':')
        return listOf("verbose", "debug", "info", "warn", "error")
            .filter { it.startsWith(typed, ignoreCase = true) }
            .map { LogcatSuggestion("${prefixSign}level:$it", "logcat.hint.level") }
    }
    if (body.startsWith("is:", ignoreCase = true)) {
        val typed = body.substringAfter(':')
        return listOf("crash", "stacktrace")
            .filter { it.startsWith(typed, ignoreCase = true) }
            .map { LogcatSuggestion("${prefixSign}is:$it", if (it == "crash") "logcat.hint.crash" else "logcat.hint.stacktrace") }
    }
    if (body.startsWith("package:", ignoreCase = true) ||
        body.startsWith("package~:", ignoreCase = true) ||
        body.startsWith("pkg:", ignoreCase = true) ||
        body.startsWith("pkg~:", ignoreCase = true)
    ) {
        val typed = body.substringAfter(':')
        val key = body.substringBefore(':')
        return knownPackages.asSequence()
            .filter { it.contains(typed, ignoreCase = true) }
            .take(8)
            .map { LogcatSuggestion("$prefixSign$key:$it", "logcat.hint.package") }
            .toList()
    }
    if (body.startsWith("tag:", ignoreCase = true) || body.startsWith("tag~:", ignoreCase = true)) {
        val typed = body.substringAfter(':')
        val key = body.substringBefore(':')
        return knownTags.asSequence()
            .filter { it.contains(typed, ignoreCase = true) }
            .take(8)
            .map { LogcatSuggestion("$prefixSign$key:$it", "logcat.hint.tag") }
            .toList()
    }
    if (currentToken.isEmpty()) return BASE_SUGGESTIONS
    return BASE_SUGGESTIONS.filter { it.token.contains(currentToken, ignoreCase = true) }
}

internal fun applyLogcatSuggestion(query: String, suggestionToken: String): String {
    val suffix = if (suggestionToken.endsWith(":")) "" else " "
    if (query.isEmpty() || query.last().isWhitespace()) {
        return "$query$suggestionToken$suffix"
    }
    val lastSpace = query.lastIndexOf(' ')
    val prefix = if (lastSpace >= 0) query.substring(0, lastSpace + 1) else ""
    return "$prefix$suggestionToken$suffix"
}

internal data class LogcatFindOptions(
    val query: String = "",
    val matchCase: Boolean = false,
    val regex: Boolean = false,
    val wholeWord: Boolean = false
)

internal fun buildFindRegex(options: LogcatFindOptions): Regex? {
    val q = options.query
    if (q.isEmpty()) return null
    val core = if (options.regex) q else Regex.escape(q)
    val pattern = if (options.wholeWord) "\\b(?:$core)\\b" else core
    val regexOptions = if (options.matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE)
    return runCatching { Regex(pattern, regexOptions) }.getOrNull()
}

internal val LOGCAT_TIMESTAMP_REGEX = Regex("""^(\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2}\.\d+)""")

internal fun extractLogcatTimestamp(entry: LogcatEntry): String =
    if (entry.pid.isEmpty()) "" else LOGCAT_TIMESTAMP_REGEX.find(entry.raw)?.groupValues?.getOrNull(1).orEmpty()

internal fun findMatchingEntryIndices(entries: List<LogcatEntry>, findRegex: Regex?): List<Int> {
    if (findRegex == null) return emptyList()
    val indices = ArrayList<Int>()
    entries.forEachIndexed { index, entry ->
        val matched = findRegex.containsMatchIn(entry.message) ||
            findRegex.containsMatchIn(entry.tag) ||
            findRegex.containsMatchIn(entry.pid) ||
            findRegex.containsMatchIn(extractLogcatTimestamp(entry))
        if (matched) indices.add(index)
    }
    return indices
}
