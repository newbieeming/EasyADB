package me.newbieeming.screen.file.preview

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardReturn
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import me.newbieeming.component.DesktopTooltip
import me.newbieeming.component.registerFocusInput
import me.newbieeming.component.uiString
import me.newbieeming.theme.LocalDesktopTokens
import java.util.concurrent.atomic.AtomicBoolean

private const val FIND_DEBOUNCE_MS = 120L
private const val FIND_INPUT_MAX_LINES = 4
private const val FIND_MATCH_CASE_LABEL = "Cc"
private const val FIND_WHOLE_WORD_LABEL = "W"
private const val FIND_REGEX_LABEL = ".*"

internal class PreviewFindController {
    var isOpen by mutableStateOf(false)
    var fieldValue by mutableStateOf(TextFieldValue())
    var options by mutableStateOf(PreviewFindOptions())
    var result by mutableStateOf(PreviewFindResult())
    var activeIndex by mutableIntStateOf(0)
    var hasJumped by mutableStateOf(false)
    var jumpRequest by mutableIntStateOf(0)
    var jumpDelta by mutableIntStateOf(1)
    var focusRequest by mutableIntStateOf(0)
    var inputFocused by mutableStateOf(false)

    fun open(editorValue: TextFieldValue) {
        if (!isOpen) {
            val selected = editorValue.selection.takeIf { it.start != it.end }?.let { selection ->
                val start = minOf(selection.start, selection.end).coerceIn(0, editorValue.text.length)
                val end = maxOf(selection.start, selection.end).coerceIn(start, editorValue.text.length)
                editorValue.text.substring(start, end)
            }
            if (!selected.isNullOrEmpty()) {
                fieldValue = TextFieldValue(selected, TextRange(selected.length))
                options = options.copy(query = selected)
                activeIndex = 0
                hasJumped = false
            }
        }
        isOpen = true
        focusRequest += 1
    }

    fun close() {
        isOpen = false
        inputFocused = false
    }

    fun updateValue(updated: TextFieldValue) {
        fieldValue = updated
        options = options.copy(query = updated.text)
        activeIndex = 0
        hasJumped = false
    }

    fun updateOptions(updated: PreviewFindOptions) {
        options = updated
        activeIndex = 0
        hasJumped = false
    }

    fun requestJump(delta: Int, matchCount: Int) {
        if (matchCount <= 0) return
        jumpDelta = delta
        jumpRequest += 1
    }

    fun commitJump(index: Int) {
        activeIndex = index
        hasJumped = true
    }

    fun resetIndex() {
        activeIndex = 0
        hasJumped = false
        result = PreviewFindResult()
    }

    fun coerceActiveIndex(matchCount: Int) {
        activeIndex = if (matchCount == 0) 0 else activeIndex.coerceIn(0, matchCount - 1)
        if (matchCount == 0) hasJumped = false
    }
}

/**
 * 在后台线程防抖执行预览搜索，避免大文本或复杂正则阻塞 UI 线程
 *
 * @param text 待搜索正文
 * @param controller 搜索控制器
 * @param active 是否处于文本预览模式
 */
@Composable
internal fun PreviewFindSearchEffect(
    text: String,
    controller: PreviewFindController,
    active: Boolean
) {
    val options = controller.options
    val isOpen = controller.isOpen
    LaunchedEffect(text, options, isOpen, active) {
        if (!active || !isOpen || options.query.isEmpty()) {
            controller.result = PreviewFindResult()
            controller.coerceActiveIndex(0)
            return@LaunchedEffect
        }
        delay(FIND_DEBOUNCE_MS)
        val cancelled = AtomicBoolean(false)
        try {
            val computed = withContext(Dispatchers.Default) {
                findPreviewMatches(text, options) { cancelled.get() }
            }
            controller.result = computed
            controller.coerceActiveIndex(computed.matches.size)
        } catch (exception: CancellationException) {
            cancelled.set(true)
            throw exception
        }
    }
}

@Composable
internal fun PreviewFindBar(
    value: TextFieldValue,
    options: PreviewFindOptions,
    result: PreviewFindResult,
    activeIndex: Int,
    focusRequester: FocusRequester,
    onValueChange: (TextFieldValue) -> Unit,
    onOptionsChange: (PreviewFindOptions) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    onFocusChanged: (Boolean) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    Column(Modifier.fillMaxWidth().background(tokens.panel)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PREVIEW_CONTENT_PADDING_DP.dp, vertical = PREVIEW_COMPACT_GAP_DP.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PREVIEW_COMPACT_GAP_DP.dp)
        ) {
            PreviewFindInput(
                value = value,
                options = options,
                invalidRegex = result.invalidRegex || result.timedOut,
                focusRequester = focusRequester,
                onValueChange = onValueChange,
                onOptionsChange = onOptionsChange,
                onNext = onNext,
                onFocusChanged = onFocusChanged,
                modifier = Modifier.weight(1f)
            )
            PreviewFindResultLabel(result, activeIndex)
            PreviewFindNavigation(
                enabled = result.matches.isNotEmpty(),
                onPrevious = onPrevious,
                onNext = onNext,
                onClose = onClose
            )
        }
        HorizontalDivider(thickness = PREVIEW_HAIRLINE_DP.dp, color = tokens.rule)
    }
}

@Composable
private fun PreviewFindInput(
    value: TextFieldValue,
    options: PreviewFindOptions,
    invalidRegex: Boolean,
    focusRequester: FocusRequester,
    onValueChange: (TextFieldValue) -> Unit,
    onOptionsChange: (PreviewFindOptions) -> Unit,
    onNext: () -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    modifier: Modifier
) {
    val tokens = LocalDesktopTokens.current
    var focused by remember { mutableStateOf(false) }
    val borderColor = when {
        invalidRegex -> tokens.statusDanger
        focused -> tokens.accent
        else -> tokens.rule
    }
    Surface(
        shape = RoundedCornerShape(tokens.controlRadius),
        color = tokens.card,
        border = BorderStroke(PREVIEW_HAIRLINE_DP.dp, borderColor),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PREVIEW_STANDARD_GAP_DP.dp, vertical = PREVIEW_TIGHT_GAP_DP.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PREVIEW_COMPACT_GAP_DP.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = if (focused) tokens.accent else tokens.muted,
                modifier = Modifier.size(PREVIEW_SMALL_ICON_SIZE_DP.dp)
            )
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.text.isEmpty()) {
                    Text(
                        text = uiString("file.preview.find.placeholder"),
                        color = tokens.muted,
                        fontSize = PREVIEW_BODY_FONT_SIZE_SP.sp
                    )
                }
                PreviewFindTextField(
                    value = value,
                    focusRequester = focusRequester,
                    onValueChange = onValueChange,
                    onNext = onNext,
                    onFocusChanged = { focused = it; onFocusChanged(it) }
                )
            }
            PreviewIconButton(
                icon = Icons.AutoMirrored.Outlined.KeyboardReturn,
                tooltip = uiString("file.preview.find.newline"),
                onClick = { onValueChange(insertPreviewFindNewline(value)) }
            )
            PreviewFindOptionButtons(options, onOptionsChange)
        }
    }
}

@Composable
private fun PreviewFindTextField(
    value: TextFieldValue,
    focusRequester: FocusRequester,
    onValueChange: (TextFieldValue) -> Unit,
    onNext: () -> Unit,
    onFocusChanged: (Boolean) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .registerFocusInput()
            .onFocusChanged { onFocusChanged(it.isFocused) }
            .onPreviewKeyEvent { event ->
                when {
                    event.type != KeyEventType.KeyDown || event.key != Key.Enter -> false
                    event.isShiftPressed -> {
                        onValueChange(insertPreviewFindNewline(value))
                        true
                    }
                    else -> {
                        onNext()
                        true
                    }
                }
            },
        textStyle = TextStyle(color = tokens.ink, fontSize = PREVIEW_BODY_FONT_SIZE_SP.sp),
        cursorBrush = SolidColor(tokens.accent),
        singleLine = false,
        maxLines = FIND_INPUT_MAX_LINES
    )
}

@Composable
private fun PreviewFindOptionButtons(
    options: PreviewFindOptions,
    onOptionsChange: (PreviewFindOptions) -> Unit
) {
    PreviewFindToggle(
        label = FIND_MATCH_CASE_LABEL,
        tooltip = uiString("file.preview.find.matchCase"),
        selected = options.matchCase,
        onClick = { onOptionsChange(options.copy(matchCase = !options.matchCase)) }
    )
    PreviewFindToggle(
        label = FIND_WHOLE_WORD_LABEL,
        tooltip = uiString("file.preview.find.wholeWord"),
        selected = options.wholeWord,
        onClick = { onOptionsChange(options.copy(wholeWord = !options.wholeWord)) }
    )
    PreviewFindToggle(
        label = FIND_REGEX_LABEL,
        tooltip = uiString("file.preview.find.regex"),
        selected = options.regex,
        onClick = { onOptionsChange(options.copy(regex = !options.regex)) }
    )
}

@Composable
private fun PreviewFindResultLabel(result: PreviewFindResult, activeIndex: Int) {
    val tokens = LocalDesktopTokens.current
    val text = when {
        result.invalidRegex -> uiString("file.preview.find.invalidRegex")
        result.timedOut -> uiString("file.preview.find.timedOut")
        result.matches.isEmpty() -> uiString("file.preview.find.noResults")
        result.capped -> uiString(
            "file.preview.find.countCapped",
            activeIndex.coerceIn(0, result.matches.lastIndex) + 1,
            result.matches.size
        )
        else -> uiString(
            "file.preview.find.count",
            activeIndex.coerceIn(0, result.matches.lastIndex) + 1,
            result.matches.size
        )
    }
    Text(
        text = text,
        color = if (result.invalidRegex || result.timedOut) tokens.statusDanger else tokens.muted,
        fontFamily = FontFamily.Monospace,
        fontSize = PREVIEW_SMALL_FONT_SIZE_SP.sp,
        maxLines = 1
    )
}

@Composable
private fun PreviewFindNavigation(
    enabled: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    PreviewIconButton(
        icon = Icons.Outlined.KeyboardArrowUp,
        tooltip = uiString("file.preview.find.prev"),
        onClick = onPrevious,
        enabled = enabled
    )
    PreviewIconButton(
        icon = Icons.Outlined.KeyboardArrowDown,
        tooltip = uiString("file.preview.find.next"),
        onClick = onNext,
        enabled = enabled
    )
    PreviewIconButton(
        icon = Icons.Outlined.Close,
        tooltip = uiString("action.close"),
        onClick = onClose
    )
}

@Composable
private fun PreviewFindToggle(
    label: String,
    tooltip: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    DesktopTooltip(tooltip) {
        Box(
            modifier = Modifier
                .size(PREVIEW_ICON_BUTTON_SIZE_DP.dp)
                .clip(RoundedCornerShape(tokens.controlRadius))
                .background(if (selected) tokens.accentSoft else Color.Transparent)
                .clickable(onClick = onClick)
                .pointerHoverIcon(PointerIcon.Hand),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (selected) tokens.accent else tokens.muted,
                fontFamily = FontFamily.Monospace,
                fontSize = PREVIEW_SMALL_FONT_SIZE_SP.sp,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1
            )
        }
    }
}

private fun insertPreviewFindNewline(value: TextFieldValue): TextFieldValue {
    val start = minOf(value.selection.start, value.selection.end).coerceIn(0, value.text.length)
    val end = maxOf(value.selection.start, value.selection.end).coerceIn(start, value.text.length)
    val text = value.text.replaceRange(start, end, "\n")
    return TextFieldValue(text, TextRange(start + 1))
}
