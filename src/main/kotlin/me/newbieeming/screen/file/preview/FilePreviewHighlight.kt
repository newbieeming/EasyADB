package me.newbieeming.screen.file.preview

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping

private const val MINIMAP_MAX_SEGMENTS_PER_LINE = 32
private const val MINIMAP_PUNCTUATION_CHARS = "<>{}[],:;=()"
private val xmlExtensions = setOf("xml", "html")
private val keyValueExtensions = setOf("properties", "prop", "conf", "cfg", "ini", "yml", "yaml", "toml")

internal data class PreviewSyntaxColors(
    val key: Color,
    val string: Color,
    val number: Color,
    val comment: Color,
    val punctuation: Color
)

internal data class HighlightedPreviewText(
    val text: AnnotatedString,
    val highlightedLineCount: Int,
    val highlightedCharCount: Int,
    val offsetMapping: OffsetMapping = OffsetMapping.Identity,
    val sourceLength: Int = text.length
)

internal enum class PreviewMinimapTokenKind {
    Key,
    String,
    Number,
    Comment,
    Punctuation,
    Plain
}

internal data class PreviewMinimapSegment(
    val startColumn: Int,
    val endColumn: Int,
    val kind: PreviewMinimapTokenKind
)

internal data class PreviewMinimapLine(
    val originalLineIndex: Int,
    val indentColumns: Int,
    val columnCount: Int,
    val segments: List<PreviewMinimapSegment>
)

internal enum class HighlightLanguage {
    Xml,
    Json,
    KeyValue,
    Plain
}

private data class ScannedToken(
    val start: Int,
    val end: Int,
    val kind: PreviewMinimapTokenKind,
    val emphasize: Boolean = false,
    val italic: Boolean = false
)

/**
 * 仅计算语法高亮与悬挂缩进换行，与查找高亮解耦以便复用缓存
 *
 * @param text 完整预览文本
 * @param fileName 用于判定语法类别的文件名
 * @param colors 当前主题语法颜色
 * @param wrapSpaceWidthPx 空格像素宽度，为 null 时不换行
 * @param maxLineWidthPx 视口可用宽度，为 null 时不换行
 * @param measureLineWidthPx 测量文本宽度的回调
 * @return 高亮与偏移映射结果
 */
internal fun highlightPreviewSyntaxAndWrap(
    text: String,
    fileName: String,
    colors: PreviewSyntaxColors,
    wrapSpaceWidthPx: Float? = null,
    maxLineWidthPx: Float? = null,
    measureLineWidthPx: ((String) -> Float)? = null
): HighlightedPreviewText {
    val language = highlightLanguage(fileName)
    val builder = AnnotatedString.Builder(text)
    val limit = text.length.coerceAtMost(MAX_SYNTAX_HIGHLIGHT_CHARS)
    val wrapConfig = previewWrapConfig(language, wrapSpaceWidthPx, maxLineWidthPx, measureLineWidthPx)
    val insertions = if (wrapConfig != null) ArrayList<WrapInsertion>() else null
    var cursor = 0
    var lineCount = 0
    while (cursor < limit && lineCount < MAX_SYNTAX_HIGHLIGHT_LINES) {
        val newline = text.indexOf('\n', cursor)
        val lineEnd = if (newline < 0 || newline >= limit) limit else newline
        highlightLine(builder, text, cursor, lineEnd, language, colors)
        if (insertions != null && wrapConfig != null) {
            appendHangingIndentInsertions(insertions, text, cursor, lineEnd, wrapConfig)
        }
        cursor = (lineEnd + 1).coerceAtMost(limit)
        lineCount += 1
    }
    val syntax = builder.toAnnotatedString()
    if (insertions.isNullOrEmpty()) {
        return HighlightedPreviewText(syntax, lineCount, limit)
    }
    return applyWrapInsertions(syntax, insertions, lineCount, limit)
}

/**
 * 保留的组合入口，便于单元测试与单次调用同时应用语法、换行与查找高亮
 */
internal fun highlightPreviewText(
    text: String,
    fileName: String,
    colors: PreviewSyntaxColors,
    wrapSpaceWidthPx: Float? = null,
    maxLineWidthPx: Float? = null,
    measureLineWidthPx: ((String) -> Float)? = null,
    findMatches: List<IntRange> = emptyList(),
    activeFindIndex: Int = -1,
    findMatchBackground: Color? = null,
    activeFindBackground: Color? = null
): HighlightedPreviewText {
    val withFind = if (findMatches.isNotEmpty() && findMatchBackground != null && activeFindBackground != null) {
        val base = highlightPreviewSyntaxAndWrap(text, fileName, colors)
        val overlay = applyFindHighlights(base.text, findMatches, activeFindIndex, findMatchBackground, activeFindBackground)
        val wrapConfig = previewWrapConfig(highlightLanguage(fileName), wrapSpaceWidthPx, maxLineWidthPx, measureLineWidthPx)
            ?: return base.copy(text = overlay)
        val insertions = collectInsertions(text, wrapConfig)
        if (insertions.isEmpty()) base.copy(text = overlay)
        else applyWrapInsertions(overlay, insertions, base.highlightedLineCount, base.highlightedCharCount)
    } else {
        highlightPreviewSyntaxAndWrap(
            text = text,
            fileName = fileName,
            colors = colors,
            wrapSpaceWidthPx = wrapSpaceWidthPx,
            maxLineWidthPx = maxLineWidthPx,
            measureLineWidthPx = measureLineWidthPx
        )
    }
    return withFind
}

/**
 * 将查找匹配背景色叠加到已完成换行转换的文本上，避免重跑语法与换行计算
 *
 * @param base 已包含语法高亮与换行插入的结果
 * @param matches 原文坐标系下的匹配范围
 * @param activeIndex 当前激活的匹配项索引
 * @param matchBackground 普通匹配背景色
 * @param activeBackground 当前匹配背景色
 * @return 叠加查找背景后的新文本
 */
internal fun applyFindHighlightsToTransformed(
    base: HighlightedPreviewText,
    matches: List<IntRange>,
    activeIndex: Int,
    matchBackground: Color,
    activeBackground: Color
): AnnotatedString {
    if (matches.isEmpty()) return base.text
    val builder = AnnotatedString.Builder(base.text)
    val mapping = base.offsetMapping
    matches.forEachIndexed { index, range ->
        val start = mapping.originalToTransformed(range.first)
        val end = mapping.originalToTransformed(range.last + 1)
        if (start < 0 || end > base.text.length || end <= start) return@forEachIndexed
        builder.addStyle(
            SpanStyle(background = if (index == activeIndex) activeBackground else matchBackground),
            start,
            end
        )
    }
    return builder.toAnnotatedString()
}

/**
 * 为原始文本叠加查找匹配背景色
 *
 * @param source 原始高亮文本
 * @param matches 匹配范围
 * @param activeIndex 当前匹配项索引
 * @param matchBackground 普通匹配背景色
 * @param activeBackground 当前匹配背景色
 * @return 叠加背景色后的文本
 */
internal fun applyFindHighlights(
    source: AnnotatedString,
    matches: List<IntRange>,
    activeIndex: Int,
    matchBackground: Color,
    activeBackground: Color
): AnnotatedString {
    if (matches.isEmpty()) return source
    val builder = AnnotatedString.Builder(source)
    matches.forEachIndexed { index, range ->
        val start = range.first
        val end = range.last + 1
        if (start < 0 || end > source.length || end <= start) return@forEachIndexed
        builder.addStyle(
            SpanStyle(background = if (index == activeIndex) activeBackground else matchBackground),
            start,
            end
        )
    }
    return builder.toAnnotatedString()
}

internal fun previewWrapConfig(
    language: HighlightLanguage,
    wrapSpaceWidthPx: Float?,
    maxLineWidthPx: Float?,
    measureLineWidthPx: ((String) -> Float)?
): WrapConfig? {
    if (language == HighlightLanguage.Plain) return null
    if (wrapSpaceWidthPx == null || maxLineWidthPx == null || measureLineWidthPx == null) return null
    if (wrapSpaceWidthPx <= 0f || maxLineWidthPx <= 0f) return null
    return WrapConfig(wrapSpaceWidthPx, maxLineWidthPx, measureLineWidthPx)
}

internal fun highlightLanguage(fileName: String): HighlightLanguage {
    val extension = fileName.substringAfterLast('.', missingDelimiterValue = "").lowercase()
    return when {
        extension in xmlExtensions -> HighlightLanguage.Xml
        extension == "json" -> HighlightLanguage.Json
        extension in keyValueExtensions -> HighlightLanguage.KeyValue
        else -> HighlightLanguage.Plain
    }
}

/**
 * 构建代码缩略图数据，超过上限时对全文均匀采样并保留原始行号
 *
 * @param text 完整预览文本
 * @param fileName 用于判断语法类别的文件名
 * @param lineIndex 可复用的行起点索引
 * @return 均匀采样的缩略图行列表
 */
internal fun buildPreviewMinimapLines(
    text: String,
    fileName: String,
    lineIndex: PreviewLineIndex = buildPreviewLineIndex(text)
): List<PreviewMinimapLine> {
    val totalLines = lineIndex.lineCount
    if (text.isEmpty() || totalLines <= 0) return emptyList()
    val language = highlightLanguage(fileName)
    val sampleCount = totalLines.coerceAtMost(MINIMAP_MAX_LINES)
    val result = ArrayList<PreviewMinimapLine>(sampleCount)
    for (sample in 0 until sampleCount) {
        val lineNo = if (sampleCount == totalLines) {
            sample
        } else {
            ((sample.toLong() * (totalLines - 1)) / (sampleCount - 1)).toInt()
        }
        val bounds = lineIndex.lineBounds(lineNo, text.length)
        result += buildPreviewMinimapLine(text, lineNo, bounds.first, bounds.last, language)
    }
    return result
}

internal fun resolveSelectedLineRange(
    text: String,
    selection: TextRange,
    lineIndex: PreviewLineIndex = buildPreviewLineIndex(text)
): IntRange? {
    if (text.isEmpty()) return null
    val startOffset = minOf(selection.start, selection.end).coerceIn(0, text.length)
    val endOffset = maxOf(selection.start, selection.end).coerceIn(0, text.length)
    val startLine = lineIndex.lineIndexAt(startOffset)
    if (startOffset == endOffset) return startLine..startLine
    val endLine = lineIndex.lineIndexAt((endOffset - 1).coerceAtLeast(startOffset))
    return startLine..endLine
}

internal fun minimapContentHeight(
    totalLines: Int,
    viewportHeightPx: Float,
    naturalPitchPx: Float
): Float {
    if (totalLines <= 0) return 0f
    return (totalLines * naturalPitchPx).coerceIn(0f, viewportHeightPx.coerceAtLeast(0f))
}

private fun collectInsertions(text: String, wrapConfig: WrapConfig): List<WrapInsertion> {
    val insertions = ArrayList<WrapInsertion>()
    val limit = text.length.coerceAtMost(MAX_SYNTAX_HIGHLIGHT_CHARS)
    var cursor = 0
    var lineCount = 0
    while (cursor < limit && lineCount < MAX_SYNTAX_HIGHLIGHT_LINES) {
        val newline = text.indexOf('\n', cursor)
        val lineEnd = if (newline < 0 || newline >= limit) limit else newline
        appendHangingIndentInsertions(insertions, text, cursor, lineEnd, wrapConfig)
        cursor = (lineEnd + 1).coerceAtMost(limit)
        lineCount += 1
    }
    return insertions
}

private fun highlightLine(
    builder: AnnotatedString.Builder,
    text: String,
    start: Int,
    end: Int,
    language: HighlightLanguage,
    colors: PreviewSyntaxColors
) {
    if (language == HighlightLanguage.Plain || end <= start) return
    val boundedEnd = minOf(end, start + MAX_SYNTAX_HIGHLIGHT_CHARS_PER_LINE)
    val line = text.substring(start, boundedEnd)
    val tokens = scanTokens(line, 0, line.length, language)
    for (token in tokens) {
        val color = when (token.kind) {
            PreviewMinimapTokenKind.Key -> colors.key
            PreviewMinimapTokenKind.String -> colors.string
            PreviewMinimapTokenKind.Number -> colors.number
            PreviewMinimapTokenKind.Comment -> colors.comment
            PreviewMinimapTokenKind.Punctuation -> colors.punctuation
            PreviewMinimapTokenKind.Plain -> continue
        }
        val style = SpanStyle(
            color = color,
            fontWeight = if (token.emphasize) FontWeight.Medium else null,
            fontStyle = if (token.italic) FontStyle.Italic else null
        )
        builder.addStyle(style, start + token.start, start + token.end)
    }
}

private fun buildPreviewMinimapLine(
    text: String,
    originalLineIndex: Int,
    lineStart: Int,
    lineEnd: Int,
    language: HighlightLanguage
): PreviewMinimapLine {
    val visibleEnd = minOf(lineEnd, lineStart + MINIMAP_MAX_LINE_CHARS)
    val line = text.substring(lineStart, visibleEnd)
    val columns = buildMinimapColumns(line)
    var contentStart = 0
    while (contentStart < line.length && (line[contentStart] == ' ' || line[contentStart] == '\t')) {
        contentStart += 1
    }
    var contentEnd = line.length
    while (contentEnd > contentStart && line[contentEnd - 1].isWhitespace()) {
        contentEnd -= 1
    }
    val indentColumns = columns[contentStart]
    val columnCount = columns[contentEnd]
    if (contentStart >= contentEnd) {
        return PreviewMinimapLine(originalLineIndex, indentColumns, columnCount, emptyList())
    }
    val segments = buildMinimapSegments(line, contentStart, contentEnd, columns, language)
    return PreviewMinimapLine(originalLineIndex, indentColumns, columnCount, segments)
}

private fun buildMinimapSegments(
    line: String,
    contentStart: Int,
    contentEnd: Int,
    columns: IntArray,
    language: HighlightLanguage
): List<PreviewMinimapSegment> {
    val segments = ArrayList<PreviewMinimapSegment>()
    if (language == HighlightLanguage.Plain) {
        appendMinimapSegment(segments, columns, contentStart, contentEnd, PreviewMinimapTokenKind.Plain)
        return segments
    }
    val tokens = scanTokens(line, contentStart, contentEnd, language)
    var cursor = contentStart
    for (token in tokens) {
        if (segments.size >= MINIMAP_MAX_SEGMENTS_PER_LINE) break
        if (token.start < cursor || token.start >= contentEnd) continue
        val tokenEnd = token.end.coerceAtMost(contentEnd)
        if (tokenEnd <= token.start) continue
        appendMinimapGap(segments, line, cursor, token.start, columns)
        appendMinimapSegment(segments, columns, token.start, tokenEnd, token.kind)
        cursor = tokenEnd
    }
    appendMinimapGap(segments, line, cursor, contentEnd, columns)
    return segments
}

private fun scanTokens(
    line: String,
    contentStart: Int,
    contentEnd: Int,
    language: HighlightLanguage
): List<ScannedToken> = when (language) {
    HighlightLanguage.Xml -> scanXmlTokens(line, contentStart, contentEnd)
    HighlightLanguage.Json -> scanJsonTokens(line, contentStart, contentEnd)
    HighlightLanguage.KeyValue -> scanKeyValueTokens(line, contentStart, contentEnd)
    HighlightLanguage.Plain -> emptyList()
}

private fun scanXmlTokens(line: String, start: Int, end: Int): List<ScannedToken> {
    val tokens = ArrayList<ScannedToken>()
    var i = start
    while (i < end) {
        val next = scanXmlTokenAt(line, i, end, tokens)
        i = next.coerceAtLeast(i + 1)
    }
    return tokens
}

private fun scanXmlTokenAt(line: String, i: Int, end: Int, tokens: MutableList<ScannedToken>): Int {
    if (line.startsWith("<!--", i)) {
        val close = line.indexOf("-->", i + 4)
        val tokenEnd = if (close in 0 until end) close + 3 else end
        tokens += ScannedToken(i, tokenEnd, PreviewMinimapTokenKind.Comment, italic = true)
        return tokenEnd
    }
    if (line[i] == '"' || line[i] == '\'') {
        val close = line.indexOf(line[i], i + 1)
        if (close !in 0 until end) return i + 1
        tokens += ScannedToken(i, close + 1, PreviewMinimapTokenKind.String)
        return close + 1
    }
    if (line[i] == '<') return scanXmlTagToken(line, i, end, tokens)
    if (!isXmlNameStart(line[i])) return i + 1
    val nameEnd = scanXmlNameEnd(line, i, end)
    val next = skipSpaces(line, nameEnd, end)
    if (next < end && line[next] == '=') {
        tokens += ScannedToken(i, nameEnd, PreviewMinimapTokenKind.Key)
    }
    return nameEnd
}

private fun scanXmlTagToken(line: String, i: Int, end: Int, tokens: MutableList<ScannedToken>): Int {
    val nameStart = if (i + 1 < end && line[i + 1] == '/') i + 2 else i + 1
    if (nameStart >= end || !isXmlNameStart(line[nameStart])) return i + 1
    val nameEnd = scanXmlNameEnd(line, nameStart, end)
    tokens += ScannedToken(i, nameEnd, PreviewMinimapTokenKind.Key, emphasize = true)
    return nameEnd
}

private fun scanJsonTokens(line: String, start: Int, end: Int): List<ScannedToken> {
    val tokens = ArrayList<ScannedToken>()
    var i = start
    while (i < end) {
        i = scanJsonTokenAt(line, i, end, tokens).coerceAtLeast(i + 1)
    }
    return tokens
}

private fun scanJsonTokenAt(line: String, i: Int, end: Int, tokens: MutableList<ScannedToken>): Int {
    val ch = line[i]
    if (ch == '"') {
        val strEnd = scanJsonStringEnd(line, i, end)
        if (strEnd <= i) return i + 1
        val next = skipSpaces(line, strEnd, end)
        val kind = if (next < end && line[next] == ':') PreviewMinimapTokenKind.Key else PreviewMinimapTokenKind.String
        tokens += ScannedToken(i, strEnd, kind)
        return strEnd
    }
    if (ch == '-' || ch.isDigit()) {
        val numEnd = scanJsonNumberEnd(line, i, end)
        if (numEnd <= i) return i + 1
        tokens += ScannedToken(i, numEnd, PreviewMinimapTokenKind.Number)
        return numEnd
    }
    if (!ch.isLetter()) return i + 1
    val wordEnd = scanWordEnd(line, i, end)
    val word = line.substring(i, wordEnd)
    if (word == "true" || word == "false" || word == "null") {
        tokens += ScannedToken(i, wordEnd, PreviewMinimapTokenKind.Number)
    }
    return wordEnd
}

private fun scanKeyValueTokens(line: String, start: Int, end: Int): List<ScannedToken> {
    val contentStart = skipSpaces(line, start, end)
    if (contentStart >= end) return emptyList()
    if (line.startsWith("#", contentStart) ||
        line.startsWith(";", contentStart) ||
        line.startsWith("//", contentStart)
    ) {
        return listOf(ScannedToken(contentStart, end, PreviewMinimapTokenKind.Comment, italic = true))
    }
    val tokens = ArrayList<ScannedToken>()
    val separator = findKeyValueSeparator(line, contentStart, end)
    val valueStart = if (separator > contentStart) {
        var keyEnd = separator
        while (keyEnd > contentStart && line[keyEnd - 1].isWhitespace()) keyEnd -= 1
        if (keyEnd > contentStart) {
            tokens += ScannedToken(contentStart, keyEnd, PreviewMinimapTokenKind.Key, emphasize = true)
        }
        tokens += ScannedToken(separator, separator + 1, PreviewMinimapTokenKind.Punctuation)
        separator + 1
    } else {
        contentStart
    }
    val commentIndex = findKeyValueComment(line, valueStart, end)
    if (commentIndex >= valueStart) {
        tokens += ScannedToken(commentIndex, end, PreviewMinimapTokenKind.Comment, italic = true)
    }
    return tokens
}

private fun scanJsonStringEnd(line: String, start: Int, end: Int): Int {
    var i = start + 1
    while (i < end) {
        when (line[i]) {
            '\\' -> i += 2
            '"' -> return i + 1
            else -> i += 1
        }
    }
    return -1
}

private fun scanJsonNumberEnd(line: String, start: Int, end: Int): Int {
    var i = if (line[start] == '-') start + 1 else start
    if (i >= end || !line[i].isDigit()) return -1
    i = scanDigitsEnd(line, i, end, allowLeadingZeroOnly = true)
    i = scanJsonFractionEnd(line, i, end)
    return scanJsonExponentEnd(line, i, end)
}

private fun scanDigitsEnd(line: String, start: Int, end: Int, allowLeadingZeroOnly: Boolean): Int {
    if (allowLeadingZeroOnly && line[start] == '0') return start + 1
    var i = start
    while (i < end && line[i].isDigit()) i += 1
    return i
}

private fun scanJsonFractionEnd(line: String, start: Int, end: Int): Int {
    if (start + 1 >= end || line[start] != '.' || !line[start + 1].isDigit()) return start
    return scanDigitsEnd(line, start + 1, end, allowLeadingZeroOnly = false)
}

private fun scanJsonExponentEnd(line: String, start: Int, end: Int): Int {
    if (start >= end || (line[start] != 'e' && line[start] != 'E')) return start
    var exp = start + 1
    if (exp < end && (line[exp] == '+' || line[exp] == '-')) exp += 1
    if (exp >= end || !line[exp].isDigit()) return start
    return scanDigitsEnd(line, exp, end, allowLeadingZeroOnly = false)
}

private fun isXmlNameStart(ch: Char): Boolean = ch.isLetter() || ch == '_'

private fun scanXmlNameEnd(line: String, start: Int, end: Int): Int {
    var i = start + 1
    while (i < end && (line[i].isLetterOrDigit() || line[i] in "_:.-")) i += 1
    return i
}

private fun scanWordEnd(line: String, start: Int, end: Int): Int {
    var i = start + 1
    while (i < end && (line[i].isLetterOrDigit() || line[i] == '_')) i += 1
    return i
}

private fun skipSpaces(line: String, start: Int, end: Int): Int {
    var i = start
    while (i < end && line[i].isWhitespace()) i += 1
    return i
}

private fun findKeyValueSeparator(line: String, start: Int, end: Int): Int {
    for (index in start until end) {
        if (line[index] == '=' || line[index] == ':') return index
    }
    return -1
}

private fun findKeyValueComment(line: String, start: Int, end: Int): Int {
    for (index in start + 1 until end) {
        if ((line[index] == '#' || line[index] == ';') && line[index - 1].isWhitespace()) {
            return index
        }
    }
    return -1
}

private fun buildMinimapColumns(line: String): IntArray {
    val columns = IntArray(line.length + 1)
    var column = 0
    for (index in line.indices) {
        val width = if (line[index] == '\t') TAB_WIDTH_COLUMNS else 1
        column = (column + width).coerceAtMost(MINIMAP_MAX_LINE_CHARS)
        columns[index + 1] = column
    }
    return columns
}

private fun appendMinimapGap(
    segments: MutableList<PreviewMinimapSegment>,
    line: String,
    start: Int,
    end: Int,
    columns: IntArray
) {
    var cursor = start
    while (cursor < end && segments.size < MINIMAP_MAX_SEGMENTS_PER_LINE) {
        if (line[cursor].isWhitespace()) {
            cursor += 1
            continue
        }
        val punctuation = line[cursor] in MINIMAP_PUNCTUATION_CHARS
        var runEnd = cursor + 1
        while (runEnd < end &&
            !line[runEnd].isWhitespace() &&
            (line[runEnd] in MINIMAP_PUNCTUATION_CHARS) == punctuation
        ) {
            runEnd += 1
        }
        val kind = if (punctuation) PreviewMinimapTokenKind.Punctuation else PreviewMinimapTokenKind.Plain
        appendMinimapSegment(segments, columns, cursor, runEnd, kind)
        cursor = runEnd
    }
}

private fun appendMinimapSegment(
    segments: MutableList<PreviewMinimapSegment>,
    columns: IntArray,
    start: Int,
    end: Int,
    kind: PreviewMinimapTokenKind
) {
    if (segments.size >= MINIMAP_MAX_SEGMENTS_PER_LINE) return
    val startColumn = columns[start]
    val endColumn = columns[end]
    if (endColumn <= startColumn) return
    segments += PreviewMinimapSegment(startColumn, endColumn, kind)
}
