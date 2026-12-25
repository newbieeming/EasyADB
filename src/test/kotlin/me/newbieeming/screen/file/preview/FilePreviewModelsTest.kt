package me.newbieeming.screen.file.preview

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.android.ddmlib.FileListingService
import me.newbieeming.ddmlib.DeviceFileEntry
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FilePreviewModelsTest {
    private val colors = PreviewSyntaxColors(
        key = Color.Red,
        string = Color.Green,
        number = Color.Blue,
        comment = Color.Gray,
        punctuation = Color.Black
    )

    @Test
    fun classifiesFilesByExtensionAndRejectsDirectories() {
        assertEquals(FilePreviewKind.Image, classifyPreviewKind(file("screenshot.PNG")))
        assertEquals(FilePreviewKind.Image, classifyPreviewKind(file("photo.webp")))
        assertEquals(FilePreviewKind.Text, classifyPreviewKind(file("build.gradle")))
        assertEquals(FilePreviewKind.Text, classifyPreviewKind(file("config.yaml")))
        assertEquals(FilePreviewKind.Apk, classifyPreviewKind(file("settings.apk")))
        assertEquals(FilePreviewKind.Unsupported, classifyPreviewKind(file("archive.zip")))
        assertEquals(FilePreviewKind.Unsupported, classifyPreviewKind(directory("notes.txt")))
        assertEquals(FilePreviewKind.Unsupported, classifyPreviewKind(directory("picture.png")))
    }

    @Test
    fun resolvesSiblingIndexAndNavigatesWithWrapAround() {
        val siblings = listOf(file("a.txt"), file("b.txt"), file("c.txt"))

        assertEquals(1, resolveSiblingIndex(siblings, "/sdcard/b.txt"))
        assertEquals(-1, resolveSiblingIndex(siblings, "/sdcard/missing.txt"))
        assertEquals(siblings[1], nextSibling(siblings, "/sdcard/b.txt", 0))
        assertEquals(siblings[2], nextSibling(siblings, "/sdcard/b.txt", 1))
        assertEquals(siblings[2], nextSibling(siblings, "/sdcard/a.txt", -1))
        assertEquals(siblings[0], nextSibling(siblings, "/sdcard/missing.txt", 1))
        assertNull(nextSibling(emptyList(), "/sdcard/a.txt", 1))
    }

    @Test
    fun footerSummaryContainsOnlyCharsetAndLineCount() {
        val summary = formatTextFooterSummary("UTF-8", 14)

        assertTrue(summary.startsWith("UTF-8"))
        assertTrue(summary.contains("14"))
        assertFalse(summary.contains("XML", ignoreCase = true))
        assertFalse(summary.contains("JSON", ignoreCase = true))
    }

    @Test
    fun sanitizesPreviewFontSizeAndScalesLineHeight() {
        assertEquals(DEFAULT_PREVIEW_FONT_SIZE_SP, sanitizePreviewFontSize(12))
        assertEquals(10, sanitizePreviewFontSize(9))
        assertEquals(20, sanitizePreviewFontSize(99))
        assertEquals(10, sanitizePreviewFontSize(Int.MIN_VALUE))
        assertEquals(20, sanitizePreviewFontSize(Int.MAX_VALUE))
        assertTrue(PREVIEW_FONT_SIZE_OPTIONS.all { sanitizePreviewFontSize(it) == it })

        assertEquals(20, previewLineHeightSp(12))
        assertEquals(17, previewLineHeightSp(10))
        assertEquals(33, previewLineHeightSp(20))
        assertTrue(PREVIEW_FONT_SIZE_OPTIONS.all { previewLineHeightSp(it) >= it + 4 })
    }

    @Test
    fun encodesTextWithSupportedCharsetsAndBoms() {
        val utf8 = encodePreviewText("中文", "UTF-8", false)
        assertEquals("UTF-8", utf8.charsetName)
        assertFalse(utf8.hasBom)
        assertContentEquals("中文".toByteArray(Charsets.UTF_8), utf8.bytes)

        val utf8Bom = encodePreviewText("中文", "UTF-8", true)
        assertEquals("UTF-8", utf8Bom.charsetName)
        assertTrue(utf8Bom.hasBom)
        assertContentEquals(
            byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "中文".toByteArray(Charsets.UTF_8),
            utf8Bom.bytes
        )

        val utf16Le = encodePreviewText("A中", "UTF-16LE", true)
        assertEquals("UTF-16LE", utf16Le.charsetName)
        assertTrue(utf16Le.hasBom)
        assertContentEquals(byteArrayOf(0xFF.toByte(), 0xFE.toByte()), utf16Le.bytes.copyOfRange(0, 2))
        assertEquals("A中", String(utf16Le.bytes.copyOfRange(2, utf16Le.bytes.size), Charsets.UTF_16LE))

        val utf16Be = encodePreviewText("A中", "UTF-16BE", true)
        assertEquals("UTF-16BE", utf16Be.charsetName)
        assertTrue(utf16Be.hasBom)
        assertContentEquals(byteArrayOf(0xFE.toByte(), 0xFF.toByte()), utf16Be.bytes.copyOfRange(0, 2))
        assertEquals("A中", String(utf16Be.bytes.copyOfRange(2, utf16Be.bytes.size), Charsets.UTF_16BE))

        val latin = encodePreviewText("café", "ISO-8859-1", true)
        assertEquals("ISO-8859-1", latin.charsetName)
        assertFalse(latin.hasBom)
        assertContentEquals("café".toByteArray(Charsets.ISO_8859_1), latin.bytes)
    }

    @Test
    fun fallsBackToUtf8WhenIso88591CannotEncodeText() {
        val encoded = encodePreviewText("中文", "ISO-8859-1", true)

        assertEquals("UTF-8", encoded.charsetName)
        assertFalse(encoded.hasBom)
        assertContentEquals("中文".toByteArray(Charsets.UTF_8), encoded.bytes)
    }

    @Test
    fun countsPreviewLinesIncludingEmptyTextEdgeCase() {
        assertEquals(0, previewLineCount(""))
        assertEquals(1, previewLineCount("single line"))
        assertEquals(3, previewLineCount("first\nsecond\n"))
    }

    @Test
    fun supportsWrapHangingIndentForStructuredFiles() {
        val measure: (String) -> Float = { it.length * 10f }
        assertNotNull(previewWrapConfig(highlightLanguage("layout.xml"), 10f, 200f, measure))
        assertNotNull(previewWrapConfig(highlightLanguage("config.yaml"), 10f, 200f, measure))
        assertNotNull(previewWrapConfig(highlightLanguage("settings.json"), 10f, 200f, measure))
        assertNull(previewWrapConfig(highlightLanguage("notes.txt"), 10f, 200f, measure))
        assertNull(previewWrapConfig(highlightLanguage("app.log"), 10f, 200f, measure))
        assertNull(previewWrapConfig(highlightLanguage("README.md"), 10f, 200f, measure))
    }

    @Test
    fun wrapHangingIndentUsesSingleParagraphWithoutExtraBlankLines() {
        val xml = "  <root>\n    <string name=\"push_data\">${"x".repeat(30)}</string>\n  </root>"
        val highlighted = highlightPreviewText(
            text = xml,
            fileName = "layout.xml",
            colors = colors,
            wrapSpaceWidthPx = 10f,
            maxLineWidthPx = 200f,
            measureLineWidthPx = { line -> line.length * 10f }
        )

        assertTrue(highlighted.text.paragraphStyles.isEmpty())
        val wrappedLines = highlighted.text.text.split('\n')
        assertEquals("  <root>", wrappedLines.first())
        assertEquals("  </root>", wrappedLines.last())
        assertTrue(wrappedLines.size > xml.split('\n').size)
        val continuationLines = wrappedLines.subList(2, wrappedLines.lastIndex)
        assertTrue(continuationLines.isNotEmpty())
        assertTrue(continuationLines.all { it.startsWith("    ") && it.length <= 20 })
        assertEquals(0, highlighted.offsetMapping.originalToTransformed(0))
        assertEquals(
            highlighted.text.text.length,
            highlighted.offsetMapping.originalToTransformed(xml.length)
        )
        assertEquals(0, highlighted.offsetMapping.transformedToOriginal(0))
        assertEquals(
            xml.length,
            highlighted.offsetMapping.transformedToOriginal(highlighted.text.text.length)
        )
    }

    @Test
    fun wrapHangingIndentRoundTripsOffsetMappingMonotonically() {
        val yaml = "  status: ok\n    nested: ${"abcdefghij".repeat(4)}\n  done: true"
        val highlighted = highlightPreviewText(
            text = yaml,
            fileName = "config.yaml",
            colors = colors,
            wrapSpaceWidthPx = 8f,
            maxLineWidthPx = 160f,
            measureLineWidthPx = { line -> line.length * 8f }
        )
        val mapping = highlighted.offsetMapping
        val origMapped = (0..yaml.length).map(mapping::originalToTransformed)
        val transMapped = (0..highlighted.text.text.length).map(mapping::transformedToOriginal)

        assertTrue(origMapped.zipWithNext().all { (first, second) -> second >= first })
        assertTrue(transMapped.zipWithNext().all { (first, second) -> second >= first })
        for (index in yaml.indices) {
            assertEquals(index, mapping.transformedToOriginal(mapping.originalToTransformed(index)))
        }
        assertTrue(highlighted.text.paragraphStyles.isEmpty())
    }

    @Test
    fun wrapHangingIndentSkipsLinesWithinViewportWidth() {
        val text = "  short\n    very long line that wraps nicely"
        val measuredLines = mutableListOf<String>()
        val highlighted = highlightPreviewText(
            text = text,
            fileName = "layout.xml",
            colors = colors,
            wrapSpaceWidthPx = 10f,
            maxLineWidthPx = 120f,
            measureLineWidthPx = { line ->
                measuredLines += line
                line.length * 10f
            }
        )

        assertEquals("  short", measuredLines.first())
        assertTrue(highlighted.text.paragraphStyles.isEmpty())
        val wrappedLines = highlighted.text.text.split('\n')
        assertEquals("  short", wrappedLines.first())
        assertTrue(wrappedLines.size > 2)
        assertTrue(wrappedLines[2].startsWith("    "))
    }

    @Test
    fun minimapPreservesIndentationAndTokenCategories() {
        val xmlLine = buildPreviewMinimapLines("    <root name=\"status\">", "layout.xml").single()
        val jsonLine = buildPreviewMinimapLines("  {\"key\": 42}", "settings.json").single()

        assertEquals(4, xmlLine.indentColumns)
        assertTrue(xmlLine.segments.any { it.kind == PreviewMinimapTokenKind.Key && it.startColumn == 4 })
        assertTrue(xmlLine.segments.any { it.kind == PreviewMinimapTokenKind.String && it.startColumn == 15 })
        assertTrue(xmlLine.segments.any { it.kind == PreviewMinimapTokenKind.Punctuation && it.startColumn == 14 })

        assertEquals(2, jsonLine.indentColumns)
        assertTrue(jsonLine.segments.any { it.kind == PreviewMinimapTokenKind.Key && it.startColumn == 3 })
        assertTrue(jsonLine.segments.any { it.kind == PreviewMinimapTokenKind.Number && it.startColumn == 10 })
    }

    @Test
    fun minimapCapsLineCountAndColumnWidth() {
        val input = (0 until MINIMAP_MAX_LINES + 50)
            .joinToString("\n") { index -> "  line$index" }

        val lines = buildPreviewMinimapLines(input, "sample.txt")

        assertEquals(MINIMAP_MAX_LINES, lines.size)
        val longLine = buildPreviewMinimapLines(" ".repeat(2) + "x".repeat(MINIMAP_MAX_LINE_CHARS * 2), "sample.txt")
            .single()
        assertTrue(longLine.segments.all { it.endColumn <= MINIMAP_MAX_LINE_CHARS })
    }

    @Test
    fun minimapContentHeightScalesShortFilesAndCapsLongFiles() {
        val naturalPitch = 3f
        val shortHeight = minimapContentHeight(
            totalLines = 8,
            viewportHeightPx = 600f,
            naturalPitchPx = naturalPitch
        )
        val longHeight = minimapContentHeight(
            totalLines = 1_000,
            viewportHeightPx = 600f,
            naturalPitchPx = naturalPitch
        )

        assertEquals(24f, shortHeight)
        assertEquals(600f, longHeight)
        assertEquals(0f, minimapContentHeight(0, 600f, naturalPitch))
    }

    @Test
    fun resolvesSelectedLineRangeForCursorAndSelection() {
        val text = "one\ntwo\nthree"

        assertNull(resolveSelectedLineRange("", TextRange.Zero))
        assertEquals(1..1, resolveSelectedLineRange(text, TextRange(5, 5)))
        assertEquals(0..2, resolveSelectedLineRange(text, TextRange(2, 9)))
    }

    @Test
    fun syntaxHighlightingCapsLineCountWithoutChangingText() {
        val input = (1..MAX_SYNTAX_HIGHLIGHT_LINES + 500)
            .joinToString("\n") { index -> """{"key$index": $index}""" }

        val highlighted = highlightPreviewText(input, "sample.json", colors)

        assertEquals(input, highlighted.text.text)
        assertEquals(MAX_SYNTAX_HIGHLIGHT_LINES, highlighted.highlightedLineCount)
        assertTrue(highlighted.highlightedCharCount <= MAX_SYNTAX_HIGHLIGHT_CHARS)
        assertTrue(highlighted.text.spanStyles.isNotEmpty())
        assertTrue(highlighted.text.spanStyles.maxOf { it.end } <= highlighted.highlightedCharCount)
    }

    @Test
    fun syntaxHighlightingCapsCharacterCountForLongLines() {
        val input = "key=" + "value".repeat(MAX_SYNTAX_HIGHLIGHT_CHARS)

        val highlighted = highlightPreviewText(input, "sample.properties", colors)

        assertEquals(input, highlighted.text.text)
        assertEquals(1, highlighted.highlightedLineCount)
        assertEquals(MAX_SYNTAX_HIGHLIGHT_CHARS, highlighted.highlightedCharCount)
        assertTrue(highlighted.text.spanStyles.maxOf { it.end } <= highlighted.highlightedCharCount)
    }

    @Test
    fun findsLiteralAndMultilineMatches() {
        val literal = findPreviewMatches("foo\nfoo", PreviewFindOptions(query = "foo"))
        val multiline = findPreviewMatches("before\nnext line", PreviewFindOptions(query = "before\nnext"))
        val empty = findPreviewMatches("ignored", PreviewFindOptions())

        assertEquals(listOf(0..2, 4..6), literal.matches)
        assertEquals(listOf(0..10), multiline.matches)
        assertTrue(empty.matches.isEmpty())
        assertFalse(empty.invalidRegex)
    }

    @Test
    fun appliesCaseWholeWordAndRegexOptions() {
        val caseSensitive = findPreviewMatches(
            "Foo foo",
            PreviewFindOptions(query = "foo", matchCase = true)
        )
        val wholeWord = findPreviewMatches(
            "cat scatter cat_ cat",
            PreviewFindOptions(query = "cat", wholeWord = true)
        )
        val regex = findPreviewMatches(
            "a12 b3",
            PreviewFindOptions(query = """\d+""", regex = true)
        )

        assertEquals(listOf(4..6), caseSensitive.matches)
        assertEquals(listOf(0..2, 17..19), wholeWord.matches)
        assertEquals(listOf(1..2, 5..5), regex.matches)
    }

    @Test
    fun reportsInvalidRegexWithoutThrowing() {
        val result = findPreviewMatches("[", PreviewFindOptions(query = "[", regex = true))

        assertTrue(result.matches.isEmpty())
        assertTrue(result.invalidRegex)
    }

    @Test
    fun capsPreviewFindMatches() {
        val text = "a".repeat(MAX_PREVIEW_FIND_MATCHES + 5)

        val result = findPreviewMatches(text, PreviewFindOptions(query = "a"))

        assertEquals(MAX_PREVIEW_FIND_MATCHES, result.matches.size)
        assertTrue(result.capped)
        assertEquals(
            (MAX_PREVIEW_FIND_MATCHES - 1)..(MAX_PREVIEW_FIND_MATCHES - 1),
            result.matches.last()
        )
    }

    @Test
    fun preservesCrlfAndFlagsMixedOrInvalidEncodingsReadOnly() {
        val crlf = decodePreviewText("a\r\nb\r\n".toByteArray(Charsets.UTF_8), truncated = false)
        assertEquals(PreviewLineEnding.CRLF, crlf.lineEnding)
        assertEquals("a\nb\n", crlf.text)
        assertNull(crlf.readOnlyReasonKey)
        assertContentEquals(
            "a\r\nb\r\n".toByteArray(Charsets.UTF_8),
            encodePreviewText(crlf.text, crlf.charsetName, crlf.hasBom, crlf.lineEnding).bytes
        )

        val mixed = decodePreviewText("a\r\nb\nc".toByteArray(Charsets.UTF_8), truncated = false)
        assertEquals(PreviewLineEnding.Mixed, mixed.lineEnding)
        assertEquals("file.preview.mixedLineEndingsReadonly", mixed.readOnlyReasonKey)

        val invalidUtf8Bom = decodePreviewText(UTF8_BOM + byteArrayOf(0xFF.toByte(), 0xFE.toByte()), truncated = false)
        assertTrue(invalidUtf8Bom.hasBom)
        assertEquals("file.preview.decodeReadonly", invalidUtf8Bom.readOnlyReasonKey)

        val oddUtf16 = decodePreviewText(UTF16_LE_BOM + byteArrayOf(0x41, 0x00, 0x42), truncated = false)
        assertEquals("file.preview.decodeReadonly", oddUtf16.readOnlyReasonKey)
    }

    @Test
    fun spanStartingAtWrapBoundaryEndingAtEofDoesNotDoubleCountIndent() {
        val text = "  1234567890abc"
        val highlighted = highlightPreviewText(
            text = text,
            fileName = "sample.yaml",
            colors = colors,
            wrapSpaceWidthPx = 1f,
            maxLineWidthPx = 12f,
            measureLineWidthPx = { it.length.toFloat() },
            findMatches = listOf(12..14),
            activeFindIndex = 0,
            findMatchBackground = Color.Yellow,
            activeFindBackground = Color.Cyan
        )
        assertTrue(highlighted.text.spanStyles.all { it.end <= highlighted.text.text.length })
        val activeSpan = highlighted.text.spanStyles.first { it.item.background == Color.Cyan }
        assertEquals("abc", highlighted.text.text.substring(activeSpan.start, activeSpan.end))
    }

    @Test
    fun wrapHangingIndentNeverSplitsSurrogatePairs() {
        val text = "  " + "a".repeat(9) + "😀" + "b".repeat(8)
        val highlighted = highlightPreviewText(
            text = text,
            fileName = "sample.yaml",
            colors = colors,
            wrapSpaceWidthPx = 1f,
            maxLineWidthPx = 12f,
            measureLineWidthPx = { it.length.toFloat() }
        )
        val wrapped = highlighted.text.text
        for (index in wrapped.indices) {
            if (wrapped[index].isHighSurrogate()) {
                assertTrue(index + 1 < wrapped.length && wrapped[index + 1].isLowSurrogate())
            }
        }
    }

    @Test
    fun minimapSamplesUniformlyAndKeepsOriginalLineIndices() {
        val total = MINIMAP_MAX_LINES + 500
        val input = (0 until total).joinToString("\n") { "line $it" }
        val lines = buildPreviewMinimapLines(input, "sample.txt")

        assertEquals(MINIMAP_MAX_LINES, lines.size)
        assertEquals(0, lines.first().originalLineIndex)
        assertEquals(total - 1, lines.last().originalLineIndex)
        assertTrue(lines.zipWithNext().all { (a, b) -> b.originalLineIndex > a.originalLineIndex })
    }

    @Test
    fun regexSearchAbortsCatastrophicBacktracking() {
        val evilInput = "a".repeat(35) + "bc"
        val result = findPreviewMatches(
            text = evilInput,
            options = PreviewFindOptions(query = "((a+)+)+b$", regex = true)
        )
        assertTrue(result.timedOut)
    }

    @Test
    fun incrementalUndoHistorySupportsFilesLargerThan100kChars() {
        val base = "x".repeat(120_000)
        val edited = base + "!"
        val history = IncrementalTextUndoHistory()
        val before = TextFieldValue(base, TextRange(base.length))
        val after = TextFieldValue(edited, TextRange(edited.length))
        history.record(before, after, nowMs = 1_000L)

        val undone = history.undo(after)
        assertNotNull(undone)
        assertEquals(base, undone.text)

        val redone = history.redo(undone)
        assertNotNull(redone)
        assertEquals(edited, redone.text)
    }

    @Test
    fun minimapViewportMatchesDragFormulaWhenClampedToMinHeight() {
        val contentHeight = 600f
        val minHeight = 8f
        val viewportSize = 100
        val maxValue = 59_900
        val vpBottom = calculateMinimapViewport(contentHeight, viewportSize, maxValue, maxValue, minHeight)
        assertNotNull(vpBottom)
        assertEquals(contentHeight - vpBottom.height, vpBottom.top, 0.01f)

        val vpMid = calculateMinimapViewport(contentHeight, viewportSize, maxValue, maxValue / 2, minHeight)
        assertNotNull(vpMid)
        assertEquals((contentHeight - vpMid.height) / 2f, vpMid.top, 0.01f)

        val interactiveHeight = resolveInteractiveMinimapHeight(1, 600f, 3f, 500, 8f)
        assertTrue(interactiveHeight >= 16f)
    }

    @Test
    fun lineIndexAndLayoutBudgetMatchExpectations() {
        val text = "first\nsecond\nthird"
        val index = buildPreviewLineIndex(text)
        assertEquals(3, index.lineCount)
        assertEquals(0, index.lineIndexAt(0))
        assertEquals(1, index.lineIndexAt(6))
        assertEquals(2, index.lineIndexAt(13))
        assertTrue(exceedsEditableLayoutBudget(MAX_EDITABLE_LAYOUT_LINES + 1, 100, 12, 1f))
        assertFalse(exceedsEditableLayoutBudget(100, 1000, 12, 1f))
    }

    @Test
    fun stepsPreviewMatchIndexWithWrapAround() {
        assertEquals(1, stepPreviewMatchIndex(0, 3, 1))
        assertEquals(0, stepPreviewMatchIndex(2, 3, 1))
        assertEquals(2, stepPreviewMatchIndex(0, 3, -1))
        assertEquals(2, stepPreviewMatchIndex(7, 3, 1))
        assertEquals(0, stepPreviewMatchIndex(2, 0, 1))
    }

    @Test
    fun resolvesPreviewMatchJumpIndexFromCurrentViewport() {
        val bounds = listOf(
            PreviewMatchBounds(100f, 120f),
            PreviewMatchBounds(500f, 520f),
            PreviewMatchBounds(900f, 920f)
        )

        assertEquals(0, resolvePreviewMatchJumpIndex(bounds, 0, 0f, 300f, 1, hasJumped = false))
        assertEquals(1, resolvePreviewMatchJumpIndex(bounds, 0, 0f, 300f, 1, hasJumped = true))
        assertEquals(1, resolvePreviewMatchJumpIndex(bounds, 0, 200f, 450f, 1, hasJumped = true))
        assertEquals(0, resolvePreviewMatchJumpIndex(bounds, 2, 200f, 450f, -1, hasJumped = true))
        assertEquals(1, resolvePreviewMatchJumpIndex(bounds, 0, 200f, 450f, 1, hasJumped = false))
        assertEquals(0, resolvePreviewMatchJumpIndex(bounds, 2, 950f, 1200f, 1, hasJumped = true))
        assertEquals(2, resolvePreviewMatchJumpIndex(bounds, 0, 0f, 80f, -1, hasJumped = true))
        assertEquals(0, resolvePreviewMatchJumpIndex(listOf(bounds.first()), 0, 0f, 50f, 1, hasJumped = true))
        assertEquals(-1, resolvePreviewMatchJumpIndex(emptyList(), 0, 0f, 300f, 1, hasJumped = false))
    }

    @Test
    fun findHighlightsPreserveWrapMappingAndSkipInsertedCharacters() {
        val text = "  <root>${"a".repeat(24)}needle${"b".repeat(20)}</root>"
        val measureLineWidthPx: (String) -> Float = { line -> line.length * 10f }
        val baseline = highlightPreviewText(
            text = text,
            fileName = "layout.xml",
            colors = colors,
            wrapSpaceWidthPx = 10f,
            maxLineWidthPx = 120f,
            measureLineWidthPx = measureLineWidthPx
        )
        val needleStart = text.indexOf("needle")
        val highlighted = highlightPreviewText(
            text = text,
            fileName = "layout.xml",
            colors = colors,
            wrapSpaceWidthPx = 10f,
            maxLineWidthPx = 120f,
            measureLineWidthPx = measureLineWidthPx,
            findMatches = listOf(0..text.lastIndex, needleStart..(needleStart + 5)),
            activeFindIndex = 1,
            findMatchBackground = Color.Yellow,
            activeFindBackground = Color.Cyan
        )

        assertEquals(baseline.text.text, highlighted.text.text)
        assertEquals(text.length, highlighted.sourceLength)
        for (offset in 0..text.length) {
            assertEquals(
                baseline.offsetMapping.originalToTransformed(offset),
                highlighted.offsetMapping.originalToTransformed(offset)
            )
        }
        for (offset in 0..baseline.text.text.length) {
            assertEquals(
                baseline.offsetMapping.transformedToOriginal(offset),
                highlighted.offsetMapping.transformedToOriginal(offset)
            )
        }
        val backgroundSpans = highlighted.text.spanStyles.filter { it.item.background != Color.Unspecified }
        assertTrue(backgroundSpans.any { it.item.background == Color.Yellow })
        assertTrue(backgroundSpans.any { it.item.background == Color.Cyan })
        val insertedOffsets = highlighted.text.text.indices.filter { offset ->
            val original = highlighted.offsetMapping.transformedToOriginal(offset)
            highlighted.offsetMapping.originalToTransformed(original) != offset
        }
        assertTrue(insertedOffsets.isNotEmpty())
        assertTrue(
            insertedOffsets.none { offset ->
                backgroundSpans.any { span -> offset in span.start until span.end }
            }
        )
    }

    @Test
    fun twoAxisScrollStateRoutesDeltasAndChecksBounds() {
        val vertical = ScrollState(initial = 0)
        val horizontal = ScrollState(initial = 0)
        val ltr = PreviewTwoAxisScrollState(verticalState = vertical, horizontalState = horizontal)

        assertFalse(ltr.canScroll(Offset(12f, 10f)))
        assertTrue(ltr.canScroll(Offset(-12f, 0f)))
        assertTrue(ltr.canScroll(Offset(0f, -10f)))
        assertEquals(Offset(-15f, -25f), ltr.dispatchRawDelta(Offset(-15f, -25f)))
        assertEquals(15, horizontal.value)
        assertEquals(25, vertical.value)

        // Swiping back past zero clamps to 0 and reports only the consumed delta
        assertEquals(Offset(15f, 0f), ltr.dispatchRawDelta(Offset(40f, 0f)))
        assertEquals(0, horizontal.value)
        assertEquals(25, vertical.value)
    }

    @Test
    fun twoAxisScrollStateSupportsRtlHorizontalSign() {
        val vertical = ScrollState(initial = 0)
        val horizontal = ScrollState(initial = 0)
        val rtl = PreviewTwoAxisScrollState(
            verticalState = vertical,
            horizontalState = horizontal,
            horizontalSign = 1f
        )

        assertFalse(rtl.canScroll(Offset(-10f, 0f)))
        assertTrue(rtl.canScroll(Offset(10f, 0f)))
        assertEquals(Offset(20f, 0f), rtl.dispatchRawDelta(Offset(20f, 0f)))
        assertEquals(20, horizontal.value)
        assertEquals(0, vertical.value)
    }

    private fun file(name: String) = DeviceFileEntry(
        name = name,
        absolutePath = "/sdcard/$name",
        permissions = "-rw-r--r--",
        size = "128",
        date = "2026-12-24",
        time = "09:30",
        type = FileListingService.TYPE_FILE
    )

    private fun directory(name: String) = DeviceFileEntry(
        name = name,
        absolutePath = "/sdcard/$name",
        permissions = "drwxr-xr-x",
        size = "4096",
        date = "2026-12-24",
        time = "09:30",
        type = FileListingService.TYPE_DIRECTORY
    )
}
