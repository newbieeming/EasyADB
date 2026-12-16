package me.newbieeming.screen.debug

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LogcatFilterTest {
    private val pidMap = mapOf(
        "1234" to "com.example.app",
        "5678" to "com.android.systemui",
        "9012" to "com.android.settings"
    )

    private val appError = parseLogcatLine(1L, "12-13 17:20:01.123  1234  1234 E AndroidRuntime: FATAL EXCEPTION: main")
    private val appTrace = parseLogcatLine(2L, "12-13 17:20:01.124  1234  1234 E AndroidRuntime: \tat com.example.app.MainActivity.onCreate(MainActivity.kt:12)")
    private val sysWarn = parseLogcatLine(3L, "12-13 17:20:02.000  5678  5680 W StatusBar: Low memory warning")
    private val settingsInfo = parseLogcatLine(5L, "12-13 17:20:02.500  9012  9012 I SettingsApp: Opened wireless settings")
    private val appDebug = parseLogcatLine(4L, "12-13 17:20:03.000  1234  1235 D NetworkClient: Request completed")

    @Test
    fun supportsPackageRegexAlternationAndTagRegex() {
        val multiPkg = LogcatFilter.parse("package~:com.android.systemui|com.android.settings")
        assertTrue(multiPkg.matches(sysWarn, LogLevel.Verbose, pidMap))
        assertTrue(multiPkg.matches(settingsInfo, LogLevel.Verbose, pidMap))
        assertFalse(multiPkg.matches(appDebug, LogLevel.Verbose, pidMap))

        val multiTag = LogcatFilter.parse("tag~:StatusBar|NetworkClient")
        assertTrue(multiTag.matches(sysWarn, LogLevel.Verbose, pidMap))
        assertTrue(multiTag.matches(appDebug, LogLevel.Verbose, pidMap))
        assertFalse(multiTag.matches(settingsInfo, LogLevel.Verbose, pidMap))
    }

    @Test
    fun supportsInLogFindWithCaseRegexAndWholeWord() {
        val list = listOf(appError, sysWarn, settingsInfo, appDebug)

        val caseSensitive = buildFindRegex(LogcatFindOptions(query = "Request", matchCase = true))
        assertEquals(listOf(3), findMatchingEntryIndices(list, caseSensitive))

        val wrongCase = buildFindRegex(LogcatFindOptions(query = "request", matchCase = true))
        assertEquals(emptyList(), findMatchingEntryIndices(list, wrongCase))

        val wholeWord = buildFindRegex(LogcatFindOptions(query = "set", wholeWord = true))
        assertEquals(emptyList(), findMatchingEntryIndices(list, wholeWord))

        val regex = buildFindRegex(LogcatFindOptions(query = "warning|completed", regex = true))
        assertEquals(listOf(1, 3), findMatchingEntryIndices(list, regex))
    }

    @Test
    fun supportsPackageRegexNegationPidAndLevelQueries() {
        val pkgFilter = LogcatFilter.parse("package:com.example.app -tag:NetworkClient")
        assertTrue(pkgFilter.matches(appError, LogLevel.Verbose, pidMap))
        assertFalse(pkgFilter.matches(sysWarn, LogLevel.Verbose, pidMap))
        assertFalse(pkgFilter.matches(appDebug, LogLevel.Verbose, pidMap))

        val regexPkg = LogcatFilter.parse("package~:systemui$ level:warn")
        assertTrue(regexPkg.matches(sysWarn, LogLevel.Verbose, pidMap))
        assertFalse(regexPkg.matches(appError, LogLevel.Verbose, pidMap))

        val pidFilter = LogcatFilter.parse("pid:1234 -level:error")
        assertTrue(pidFilter.matches(appDebug, LogLevel.Verbose, pidMap))
        assertFalse(pidFilter.matches(appError, LogLevel.Verbose, pidMap))
    }

    @Test
    fun supportsIsCrashAndIsStacktrace() {
        val crashFilter = LogcatFilter.parse("is:crash")
        assertTrue(crashFilter.matches(appError, LogLevel.Verbose, pidMap))
        assertFalse(crashFilter.matches(sysWarn, LogLevel.Verbose, pidMap))

        val traceFilter = LogcatFilter.parse("is:stacktrace")
        assertTrue(traceFilter.matches(appTrace, LogLevel.Verbose, pidMap))
        assertFalse(traceFilter.matches(appDebug, LogLevel.Verbose, pidMap))
    }

    @Test
    fun providesSuggestionsAndAppliesCleanly() {
        val pkgSuggestions = logcatSuggestions("package:ex", listOf("com.example.app", "com.android.systemui"), emptyList())
        assertEquals(listOf("package:com.example.app"), pkgSuggestions.map { it.token })
        assertEquals("package:com.example.app ", applyLogcatSuggestion("package:ex", "package:com.example.app"))

        val base = logcatSuggestions("", emptyList(), emptyList())
        assertTrue(base.any { it.token == "is:crash" })
        assertEquals("package:", applyLogcatSuggestion("pack", "package:"))
    }

    @Test
    fun ringBufferCapsCapacityAndOnlySnapshotsWhenDirty() {
        val buffer = LogcatRingBuffer(capacity = 3)
        var nextId = 10L
        val parse: (String) -> LogcatEntry = { line -> parseLogcatLine(nextId++, line) }
        assertEquals(null, buffer.snapshotIfDirty(parse))

        buffer.append(appError)
        buffer.append(appTrace)
        assertEquals(appTrace.raw, buffer.lastRaw())
        assertEquals(listOf(1L, 2L), buffer.snapshotIfDirty(parse)?.map { it.id })
        assertEquals(null, buffer.snapshotIfDirty(parse))

        buffer.appendDeferredRaw(sysWarn.raw)
        buffer.appendDeferredRaw(appDebug.raw)
        assertEquals(appDebug.raw, buffer.lastRaw())
        val merged = buffer.snapshotIfDirty(parse)
        assertEquals(listOf(appTrace.raw, sysWarn.raw, appDebug.raw), merged?.map { it.raw })
        assertEquals(null, buffer.snapshotIfDirty(parse))

        buffer.clear()
        assertEquals(null, buffer.lastRaw())
        assertEquals(null, buffer.snapshotIfDirty(parse))
        buffer.append(settingsInfo)
        assertEquals(listOf(5L), buffer.snapshotIfDirty(parse)?.map { it.id })
    }
}
