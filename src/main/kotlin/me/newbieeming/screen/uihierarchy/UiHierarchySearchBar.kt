package me.newbieeming.screen.uihierarchy

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import me.newbieeming.component.DesktopTextInput
import me.newbieeming.theme.DesktopTokens
import me.newbieeming.theme.LocalDesktopTokens

@Composable
internal fun CohesiveSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    onClear: () -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDesktopTokens.current
    DesktopTextInput(
        value = value,
        onValueChange = onValueChange,
        placeholder = placeholder,
        modifier = modifier,
        leadingIcon = {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = tokens.muted,
                modifier = Modifier.size(16.dp)
            )
        },
        onClear = onClear
    )
}

@Composable
internal fun highlightText(
    text: String,
    query: String,
    tokens: DesktopTokens
): AnnotatedString {
    if (query.isBlank()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        var startIndex = 0
        while (startIndex < text.length) {
            val matchIndex = text.indexOf(query, startIndex, ignoreCase = true)
            if (matchIndex < 0) break
            addStyle(
                style = SpanStyle(
                    color = tokens.accent,
                    background = tokens.accentSoft,
                    fontWeight = FontWeight.SemiBold
                ),
                start = matchIndex,
                end = matchIndex + query.length
            )
            startIndex = matchIndex + query.length
        }
    }
}
