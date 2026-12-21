package me.newbieeming.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.theme.LocalDesktopTokens

@Composable
internal fun WorkspaceSearch(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null
) {
    var input by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    val value = input.takeIf { it.text == query } ?: TextFieldValue(query, TextRange(query.length))
    WorkspaceSearch(
        value = value,
        onValueChange = {
            input = it
            if (it.text != query) onQueryChange(it.text)
        },
        placeholder = placeholder,
        modifier = modifier,
        focusRequester = focusRequester,
        onFocusChanged = onFocusChanged
    )
}

@Composable
internal fun WorkspaceSearch(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null
) {
    val tokens = LocalDesktopTokens.current
    var focused by remember { mutableStateOf(false) }
    val textState = rememberTextFieldState(initialText = value.text, initialSelection = value.selection)
    var lastEmittedText by remember { mutableStateOf(value.text) }
    val latestValue by rememberUpdatedState(value)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnFocusChanged by rememberUpdatedState(onFocusChanged)

    LaunchedEffect(value.text) {
        if (value.text != lastEmittedText && textState.text.toString() != value.text) {
            lastEmittedText = value.text
            textState.edit {
                replace(0, length, value.text)
                selection = TextRange(
                    value.selection.start.coerceIn(0, length),
                    value.selection.end.coerceIn(0, length)
                )
            }
        }
    }

    LaunchedEffect(textState) {
        snapshotFlow { textState.text.toString() to textState.selection }
            .collect { (text, selection) ->
                if (text != latestValue.text || selection != latestValue.selection) {
                    lastEmittedText = text
                    latestOnValueChange(TextFieldValue(text, selection))
                }
            }
    }

    Surface(
        modifier = modifier
            .height(32.dp)
            .registerFocusInput()
            .semantics { contentDescription = placeholder },
        shape = RoundedCornerShape(tokens.controlRadius),
        color = tokens.card,
        border = BorderStroke(1.dp, if (focused) tokens.accent else tokens.rule)
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = if (focused) tokens.accent else tokens.muted,
                modifier = Modifier.size(15.dp)
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (textState.text.isEmpty()) {
                    Text(
                        text = placeholder,
                        fontSize = 12.sp,
                        color = tokens.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    state = textState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        color = tokens.ink,
                        fontSize = 12.sp
                    ),
                    cursorBrush = SolidColor(tokens.accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                        .onFocusChanged {
                            focused = it.isFocused
                            latestOnFocusChanged?.invoke(it.isFocused)
                        }
                )
            }
            if (textState.text.isNotEmpty()) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = uiString("file.clearSearch"),
                    tint = tokens.muted,
                    modifier = Modifier
                        .size(14.dp)
                        .clickable {
                            lastEmittedText = ""
                            textState.setTextAndPlaceCursorAtEnd("")
                            latestOnValueChange(TextFieldValue())
                        }
                )
            }
        }
    }
}
