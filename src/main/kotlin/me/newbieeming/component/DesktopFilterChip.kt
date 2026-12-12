package me.newbieeming.component

import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DesktopFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null
) {
    CompositionLocalProvider(
        LocalRippleConfiguration provides RippleConfiguration(
            color = MaterialTheme.colorScheme.onSurface,
            rippleAlpha = RippleAlpha(
                draggedAlpha = 0.12f, focusedAlpha = 0.10f, hoveredAlpha = 0.05f, pressedAlpha = 0.10f
            )
        )
    ) {
        FilterChip(selected, onClick, label, leadingIcon = leadingIcon, trailingIcon = trailingIcon)
    }
}
