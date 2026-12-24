package me.newbieeming.screen.file.preview

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.OffsetMapping

private const val WRAP_MIN_CONTENT_COLUMNS = 8
private const val WRAP_BREAK_SEARCH_RATIO = 0.5f
private const val WRAP_BREAK_CHARS = " \t,;:"
private const val WRAP_ESTIMATE_MULTIPLIER = 3
private const val WRAP_MIN_PROBE_CHARS = 32

internal data class WrapInsertion(
    val originalOffset: Int,
    val insertedText: String,
    val extraBefore: Int = 0,
    val transformedStart: Int = 0,
    val transformedEnd: Int = 0
)

internal data class WrapConfig(
    val spaceWidthPx: Float,
    val maxLineWidthPx: Float,
    val measureLineWidthPx: (String) -> Float
)

/**
 * 基于累计插入长度与二分查找的双向偏移映射，避免大文件逐次线性扫描
 *
 * @param originalLength 原文长度
 * @param transformedLength 转换后文本长度
 * @param insertions 按原始偏移递增且预计算累计偏移的插入列表
 */
internal class HangingIndentOffsetMapping(
    private val originalLength: Int,
    private val transformedLength: Int,
    private val insertions: List<WrapInsertion>
) : OffsetMapping {
    override fun originalToTransformed(offset: Int): Int {
        val clamped = offset.coerceIn(0, originalLength)
        if (insertions.isEmpty()) return clamped
        val countBeforeOrAt = upperBoundOriginalOffset(clamped)
        if (countBeforeOrAt == 0) return clamped
        val last = insertions[countBeforeOrAt - 1]
        val extra = last.extraBefore + last.insertedText.length
        return (clamped + extra).coerceIn(0, transformedLength)
    }

    override fun transformedToOriginal(offset: Int): Int {
        val clamped = offset.coerceIn(0, transformedLength)
        if (insertions.isEmpty()) return clamped
        val index = lastInsertionStartingAtOrBefore(clamped)
        if (index < 0) return clamped
        val item = insertions[index]
        if (clamped < item.transformedEnd) return item.originalOffset.coerceIn(0, originalLength)
        val extra = item.extraBefore + item.insertedText.length
        return (clamped - extra).coerceIn(0, originalLength)
    }

    private fun upperBoundOriginalOffset(offset: Int): Int {
        var low = 0
        var high = insertions.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (insertions[mid].originalOffset <= offset) {
                low = mid + 1
            } else {
                high = mid
            }
        }
        return low
    }

    private fun lastInsertionStartingAtOrBefore(transformedOffset: Int): Int {
        var low = 0
        var high = insertions.lastIndex
        var result = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (insertions[mid].transformedStart <= transformedOffset) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result
    }
}

/**
 * 为单个缩进超长行生成悬挂缩进虚拟换行，采用有界探测避免平方级测量
 *
 * @param insertions 输出插入列表
 * @param text 完整文本
 * @param lineStart 行起点
 * @param lineEnd 行终点
 * @param config 换行宽度与测量配置
 */
internal fun appendHangingIndentInsertions(
    insertions: MutableList<WrapInsertion>,
    text: String,
    lineStart: Int,
    lineEnd: Int,
    config: WrapConfig
) {
    val indentColumns = countLeadingIndentColumns(text, lineStart, lineEnd)
    if (indentColumns <= 0) return
    val maxColumns = (config.maxLineWidthPx / config.spaceWidthPx).toInt()
    val maxIndent = (maxColumns - WRAP_MIN_CONTENT_COLUMNS).coerceAtLeast(0)
    val effectiveIndent = indentColumns.coerceAtMost(maxIndent)
    if (effectiveIndent <= 0) return
    val insertedText = "\n" + " ".repeat(effectiveIndent)
    val continuationBudget = (config.maxLineWidthPx - effectiveIndent * config.spaceWidthPx)
        .coerceAtLeast(config.spaceWidthPx)
    var segmentStart = lineStart
    var isFirstSegment = true
    while (segmentStart < lineEnd) {
        val budget = if (isFirstSegment) config.maxLineWidthPx else continuationBudget
        val maxFitEnd = findMaxFittingOffset(text, segmentStart, lineEnd, budget, config)
        if (maxFitEnd >= lineEnd) break
        val breakOffset = adjustSurrogateBoundary(
            text = text,
            start = segmentStart,
            candidate = chooseWrapBreakOffset(text, segmentStart, maxFitEnd)
        )
        if (breakOffset <= segmentStart || breakOffset >= lineEnd) break
        insertions += WrapInsertion(breakOffset, insertedText)
        segmentStart = breakOffset
        isFirstSegment = false
    }
}

/**
 * 将虚拟换行与缩进插入已着色的原文，同时保持单段落和正确的高亮范围映射
 *
 * @param source 已着色的原始文本
 * @param rawInsertions 按原始偏移递增的插入列表
 * @param highlightedLineCount 已处理行数
 * @param highlightedCharCount 已处理字符数
 * @return 带偏移映射的新文本结果
 */
internal fun applyWrapInsertions(
    source: AnnotatedString,
    rawInsertions: List<WrapInsertion>,
    highlightedLineCount: Int,
    highlightedCharCount: Int
): HighlightedPreviewText {
    val insertions = indexInsertions(rawInsertions)
    val rawText = source.text
    val extraTotal = insertions.lastOrNull()?.let { it.extraBefore + it.insertedText.length } ?: 0
    val transformedText = StringBuilder(rawText.length + extraTotal)
    var cursor = 0
    for (insertion in insertions) {
        transformedText.append(rawText, cursor, insertion.originalOffset)
        transformedText.append(insertion.insertedText)
        cursor = insertion.originalOffset
    }
    transformedText.append(rawText, cursor, rawText.length)
    val offsetMapping = HangingIndentOffsetMapping(rawText.length, transformedText.length, insertions)
    val builder = AnnotatedString.Builder(transformedText.toString())
    val sortedSpans = source.spanStyles.sortedBy { it.start }
    var searchStartIndex = 0
    for (span in sortedSpans) {
        searchStartIndex = appendTransformedSpan(
            builder = builder,
            span = span,
            offsetMapping = offsetMapping,
            insertions = insertions,
            originalLength = rawText.length,
            startInsertionHint = searchStartIndex
        )
    }
    return HighlightedPreviewText(
        text = builder.toAnnotatedString(),
        highlightedLineCount = highlightedLineCount,
        highlightedCharCount = highlightedCharCount,
        offsetMapping = offsetMapping,
        sourceLength = rawText.length
    )
}

internal fun mapSpanRangeToTransformed(
    start: Int,
    end: Int,
    offsetMapping: HangingIndentOffsetMapping,
    insertions: List<WrapInsertion>,
    originalLength: Int
): List<IntRange> {
    val safeStart = start.coerceIn(0, originalLength)
    val safeEnd = end.coerceIn(0, originalLength)
    if (safeEnd <= safeStart) return emptyList()
    val result = ArrayList<IntRange>()
    var originalCursor = safeStart
    var transformedCursor = offsetMapping.originalToTransformed(safeStart)
    for (insertion in insertions) {
        if (insertion.originalOffset <= safeStart) continue
        if (insertion.originalOffset >= safeEnd) break
        val segmentEnd = transformedCursor + (insertion.originalOffset - originalCursor)
        if (segmentEnd > transformedCursor) result += transformedCursor until segmentEnd
        transformedCursor = segmentEnd + insertion.insertedText.length
        originalCursor = insertion.originalOffset
    }
    val transformedEnd = transformedCursor + (safeEnd - originalCursor)
    if (transformedEnd > transformedCursor) result += transformedCursor until transformedEnd
    return result
}

private fun indexInsertions(rawInsertions: List<WrapInsertion>): List<WrapInsertion> {
    var extra = 0
    return rawInsertions.map { item ->
        val start = item.originalOffset + extra
        val end = start + item.insertedText.length
        val indexed = item.copy(extraBefore = extra, transformedStart = start, transformedEnd = end)
        extra += item.insertedText.length
        indexed
    }
}

private fun appendTransformedSpan(
    builder: AnnotatedString.Builder,
    span: AnnotatedString.Range<SpanStyle>,
    offsetMapping: HangingIndentOffsetMapping,
    insertions: List<WrapInsertion>,
    originalLength: Int,
    startInsertionHint: Int
): Int {
    val start = span.start.coerceIn(0, originalLength)
    val end = span.end.coerceIn(0, originalLength)
    if (end <= start) return startInsertionHint
    var idx = startInsertionHint.coerceIn(0, insertions.size)
    // Skip insertions strictly before or at start because originalToTransformed(start) already includes them
    while (idx < insertions.size && insertions[idx].originalOffset <= start) idx += 1
    val nextHint = idx
    var originalCursor = start
    var transformedCursor = offsetMapping.originalToTransformed(start)
    while (idx < insertions.size && insertions[idx].originalOffset < end) {
        val insertion = insertions[idx]
        val segmentEnd = transformedCursor + (insertion.originalOffset - originalCursor)
        if (segmentEnd > transformedCursor) builder.addStyle(span.item, transformedCursor, segmentEnd)
        transformedCursor = segmentEnd + insertion.insertedText.length
        originalCursor = insertion.originalOffset
        idx += 1
    }
    val transformedEnd = transformedCursor + (end - originalCursor)
    if (transformedEnd > transformedCursor) builder.addStyle(span.item, transformedCursor, transformedEnd)
    return nextHint
}

private fun countLeadingIndentColumns(text: String, lineStart: Int, lineEnd: Int): Int {
    var cursor = lineStart
    var indentColumns = 0
    while (cursor < lineEnd && (text[cursor] == ' ' || text[cursor] == '\t')) {
        indentColumns += if (text[cursor] == '\t') TAB_WIDTH_COLUMNS else 1
        cursor += 1
    }
    return if (cursor >= lineEnd) 0 else indentColumns
}

private fun findMaxFittingOffset(
    text: String,
    start: Int,
    lineEnd: Int,
    budgetPx: Float,
    config: WrapConfig
): Int {
    val remaining = lineEnd - start
    val estimatedChars = (budgetPx / config.spaceWidthPx).toInt().coerceAtLeast(WRAP_MIN_CONTENT_COLUMNS)
    val initialProbeCap = (estimatedChars * WRAP_ESTIMATE_MULTIPLIER)
        .coerceAtLeast(WRAP_MIN_PROBE_CHARS)
        .coerceAtMost(remaining)
    var probeEnd = start + initialProbeCap
    if (probeEnd == lineEnd && config.measureLineWidthPx(text.substring(start, lineEnd)) <= budgetPx) {
        return lineEnd
    }
    // Expand probe window geometrically only when narrow glyphs exceed the initial estimate
    var high = probeEnd
    while (high < lineEnd && config.measureLineWidthPx(text.substring(start, high)) <= budgetPx) {
        val next = start + (high - start) * 2
        high = next.coerceAtMost(lineEnd)
        if (high == lineEnd && config.measureLineWidthPx(text.substring(start, lineEnd)) <= budgetPx) {
            return lineEnd
        }
    }
    var low = start + 1
    var best = low
    var searchHigh = (high - 1).coerceAtLeast(low)
    while (low <= searchHigh) {
        val mid = (low + searchHigh) ushr 1
        if (config.measureLineWidthPx(text.substring(start, mid)) <= budgetPx) {
            best = mid
            low = mid + 1
        } else {
            searchHigh = mid - 1
        }
    }
    return best
}

private fun chooseWrapBreakOffset(text: String, start: Int, maxFitEnd: Int): Int {
    val minBreak = start + ((maxFitEnd - start) * WRAP_BREAK_SEARCH_RATIO).toInt().coerceAtLeast(1)
    for (index in maxFitEnd downTo minBreak + 1) {
        if (text[index - 1] in WRAP_BREAK_CHARS) return index
    }
    return maxFitEnd
}

private fun adjustSurrogateBoundary(text: String, start: Int, candidate: Int): Int {
    if (candidate <= start + 1 || candidate >= text.length) return candidate
    val prev = text[candidate - 1]
    val next = text[candidate]
    if (prev.isHighSurrogate() && next.isLowSurrogate()) {
        return candidate - 1
    }
    return candidate
}
