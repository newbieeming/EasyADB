package me.newbieeming.screen.file.preview

import java.util.concurrent.atomic.AtomicLong
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

private const val MAX_REGEX_STEP_CHECKS = 500_000L
private const val REGEX_DEADLINE_NANOS = 1_500_000_000L
private const val STEP_CHECK_MASK = 0x3FFL

internal data class PreviewFindOptions(
    val query: String = "",
    val matchCase: Boolean = false,
    val wholeWord: Boolean = false,
    val regex: Boolean = false
)

internal data class PreviewFindResult(
    val matches: List<IntRange> = emptyList(),
    val invalidRegex: Boolean = false,
    val capped: Boolean = false,
    val timedOut: Boolean = false
)

internal data class PreviewMatchBounds(
    val top: Float,
    val bottom: Float
)

private class SearchAbortedException : RuntimeException(null, null, false, false)

/**
 * 在正则引擎每次读取字符时检查步骤预算与取消信号，阻止回溯死锁 UI 或后台线程
 */
private class BoundedCharSequence(
    private val delegate: CharSequence,
    private val shouldCancel: () -> Boolean,
    private val deadlineNanos: Long,
    private val checks: AtomicLong = AtomicLong(0L)
) : CharSequence {
    override val length: Int get() = delegate.length

    override fun get(index: Int): Char {
        val count = checks.incrementAndGet()
        if (count > MAX_REGEX_STEP_CHECKS || (count and STEP_CHECK_MASK) == 0L) {
            if (count > MAX_REGEX_STEP_CHECKS || System.nanoTime() > deadlineNanos || shouldCancel()) {
                throw SearchAbortedException()
            }
        }
        return delegate[index]
    }

    override fun subSequence(startIndex: Int, endIndex: Int): CharSequence =
        BoundedCharSequence(delegate.subSequence(startIndex, endIndex), shouldCancel, deadlineNanos, checks)

    override fun toString(): String = delegate.toString()
}

/**
 * 在预览文本中查找匹配范围，普通搜索走线性查找，正则搜索受步数、时长与取消保护
 *
 * @param text 待查找文本
 * @param options 查找条件
 * @param shouldCancel 外部取消信号
 * @return 匹配范围、正则错误、截断上限与超时状态
 */
internal fun findPreviewMatches(
    text: String,
    options: PreviewFindOptions,
    shouldCancel: () -> Boolean = { false }
): PreviewFindResult {
    if (options.query.isEmpty()) return PreviewFindResult()
    return if (options.regex) {
        findRegexMatches(text, options, shouldCancel)
    } else {
        findLiteralMatches(text, options, shouldCancel)
    }
}

private fun findLiteralMatches(
    text: String,
    options: PreviewFindOptions,
    shouldCancel: () -> Boolean
): PreviewFindResult {
    val query = options.query
    val ignoreCase = !options.matchCase
    val matches = ArrayList<IntRange>()
    var cursor = 0
    while (cursor <= text.length - query.length) {
        if (shouldCancel()) return PreviewFindResult(matches, timedOut = true)
        val found = text.indexOf(query, startIndex = cursor, ignoreCase = ignoreCase)
        if (found < 0) break
        val end = found + query.length
        val validWord = !options.wholeWord || isWholeWordMatch(text, found, end)
        if (validWord) {
            if (matches.size >= MAX_PREVIEW_FIND_MATCHES) {
                return PreviewFindResult(matches, capped = true)
            }
            matches += found until end
        }
        cursor = if (validWord) end.coerceAtLeast(found + 1) else found + 1
    }
    return PreviewFindResult(matches)
}

private fun findRegexMatches(
    text: String,
    options: PreviewFindOptions,
    shouldCancel: () -> Boolean
): PreviewFindResult {
    val core = options.query
    val patternText = if (options.wholeWord) "\\b(?:$core)\\b" else core
    val flags = if (options.matchCase) 0 else Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
    val pattern = try {
        Pattern.compile(patternText, flags)
    } catch (_: PatternSyntaxException) {
        return PreviewFindResult(invalidRegex = true)
    }
    val bounded = BoundedCharSequence(text, shouldCancel, System.nanoTime() + REGEX_DEADLINE_NANOS)
    val matcher = pattern.matcher(bounded)
    val matches = ArrayList<IntRange>()
    return try {
        while (matcher.find()) {
            if (shouldCancel()) return PreviewFindResult(matches, timedOut = true)
            val start = matcher.start()
            val end = matcher.end()
            if (end <= start) continue
            if (matches.size >= MAX_PREVIEW_FIND_MATCHES) {
                return PreviewFindResult(matches, capped = true)
            }
            matches += start until end
        }
        PreviewFindResult(matches)
    } catch (_: SearchAbortedException) {
        PreviewFindResult(matches, timedOut = true)
    } catch (_: StackOverflowError) {
        PreviewFindResult(matches, timedOut = true)
    }
}

private fun isWholeWordMatch(text: String, start: Int, end: Int): Boolean {
    val beforeIsWord = start > 0 && isWordChar(text[start - 1])
    val afterIsWord = end < text.length && isWordChar(text[end])
    return !beforeIsWord && !afterIsWord
}

private fun isWordChar(ch: Char): Boolean = ch.isLetterOrDigit() || ch == '_'

/**
 * 循环切换当前匹配项
 *
 * @param current 当前匹配项索引
 * @param matchCount 匹配项数量
 * @param delta 索引变化量
 * @return 循环计算后的索引，无匹配时返回 0
 */
internal fun stepPreviewMatchIndex(current: Int, matchCount: Int, delta: Int): Int {
    if (matchCount <= 0) return 0
    return Math.floorMod(Math.floorMod(current, matchCount) + delta, matchCount)
}

/**
 * 根据当前可视区域决定查找跳转的目标匹配索引
 *
 * @param matchBounds 每个匹配项在内容坐标系中的纵向范围
 * @param activeIndex 当前激活的匹配项索引
 * @param viewportTop 当前可视区域顶部位置
 * @param viewportBottom 当前可视区域底部位置
 * @param delta 跳转方向，正数表示下一个，负数表示上一个
 * @param hasJumped 是否已执行过跳转
 * @return 目标匹配项索引，无匹配时返回 -1
 */
internal fun resolvePreviewMatchJumpIndex(
    matchBounds: List<PreviewMatchBounds>,
    activeIndex: Int,
    viewportTop: Float,
    viewportBottom: Float,
    delta: Int,
    hasJumped: Boolean
): Int {
    if (matchBounds.isEmpty()) return -1
    if (matchBounds.size == 1) return 0
    val activeVisible = activeIndex in matchBounds.indices &&
        matchBounds[activeIndex].bottom > viewportTop &&
        matchBounds[activeIndex].top < viewportBottom
    if (hasJumped && activeVisible) {
        return stepPreviewMatchIndex(activeIndex, matchBounds.size, delta)
    }
    return if (delta >= 0) {
        val next = matchBounds.indexOfFirst { it.top >= viewportTop }
        if (next >= 0) next else 0
    } else {
        val prev = matchBounds.indexOfLast { it.bottom <= viewportBottom }
        if (prev >= 0) prev else matchBounds.lastIndex
    }
}
