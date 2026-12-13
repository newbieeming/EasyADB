package me.newbieeming.component

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

@Composable
internal fun WorkspaceSearch(
    query: String, onQueryChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier
) {
    var input by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    val value = input.takeIf { it.text == query } ?: TextFieldValue(query, TextRange(query.length))
    WorkspaceSearch(
        value, onValueChange = {
            input = it
            if (it.text != query) onQueryChange(it.text)
        },
        placeholder = placeholder, modifier = modifier
    )
}

@Composable
internal fun WorkspaceSearch(
    value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit, placeholder: String, modifier: Modifier = Modifier
) {
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    TextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        shape = CircleShape,
        textStyle = MaterialTheme.typography.bodyLarge,
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(Icons.Outlined.Search, null) },
        trailingIcon = if (value.text.isEmpty()) null else ({
            IconButton(onClick = { onValueChange(TextFieldValue()) }) {
                Icon(Icons.Default.Close, uiString("file.clearSearch"))
            }
        }),
        modifier = modifier.semantics { contentDescription = placeholder },
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            unfocusedContainerColor = container,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
        )
    )
}
