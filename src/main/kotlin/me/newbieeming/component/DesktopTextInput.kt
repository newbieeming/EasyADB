package me.newbieeming.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.theme.LocalDesktopTokens

internal class FocusInputRegistry {
    // 输入框以独立对象为键保存边界，销毁时反注册，避免不同输入框之间覆盖。
    private val boundsByInput = mutableMapOf<Any, Rect>()

    fun update(key: Any, bounds: Rect) {
        boundsByInput[key] = bounds
    }

    fun unregister(key: Any) {
        boundsByInput.remove(key)
    }

    fun contains(point: Offset): Boolean = boundsByInput.values.any { it.contains(point) }
}

internal val LocalFocusInputRegistry = compositionLocalOf<FocusInputRegistry?> { null }

/**
 * 为子树提供输入框区域登记表，并在点击任何输入框外部时统一清除焦点。
 * PointerEventPass.Initial 让判断先于输入框接收手势，点击空白区域时不会再次聚焦。
 */
@Composable
internal fun ProvideFocusDismissRoot(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val registry = remember { FocusInputRegistry() }
    val focusManager = LocalFocusManager.current
    val rootCoordinates = remember { mutableStateOf<LayoutCoordinates?>(null) }

    Box(
        modifier = modifier
            .onGloballyPositioned { rootCoordinates.value = it }
            .pointerInput(registry, focusManager) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val rootPoint = rootCoordinates.value?.localToRoot(down.position)
                    if (rootPoint != null && !registry.contains(rootPoint)) {
                        focusManager.clearFocus(force = true)
                    }
                }
            }
    ) {
        CompositionLocalProvider(LocalFocusInputRegistry provides registry) {
            content()
        }
    }
}

@Composable
internal fun Modifier.registerFocusInput(): Modifier {
    // DisposableEffect 在输入框离开组合时移除登记，避免保留过期区域。
    val registry = LocalFocusInputRegistry.current
    val key = remember { Any() }
    DisposableEffect(registry, key) {
        onDispose { registry?.unregister(key) }
    }
    if (registry == null) return this
    return onGloballyPositioned { registry.update(key, it.boundsInRoot()) }
}

/**
 * 项目统一的轻量输入框，默认 36.dp 与常规按钮齐平。
 * 外观集中使用桌面主题色，具体业务只传入文本状态与键盘动作。
 */
@Suppress("DEPRECATION")
@Composable
internal fun DesktopTextInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    onClear: (() -> Unit)? = null,
    monospace: Boolean = false,
    isError: Boolean = false,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    minHeight: Dp = 36.dp,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    focusRequester: FocusRequester? = null,
    onFocusChanged: ((Boolean) -> Unit)? = null
) {
    val tokens = LocalDesktopTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(tokens.controlRadius)
    val borderColor = when {
        isError -> tokens.statusDanger
        focused -> tokens.accent
        else -> tokens.rule
    }

    Surface(
        modifier = modifier.registerFocusInput(),
        shape = shape,
        color = if (enabled) tokens.panel else tokens.controlFill,
        border = BorderStroke(1.dp, borderColor)
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            maxLines = maxLines,
            textStyle = TextStyle(
                fontSize = 13.sp,
                lineHeight = if (singleLine) 18.sp else 19.sp,
                color = if (enabled) tokens.ink else tokens.muted,
                fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default
            ),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            interactionSource = interactionSource,
            cursorBrush = SolidColor(if (enabled) tokens.accent else tokens.muted),
            modifier = Modifier
                .fillMaxWidth()
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .onFocusChanged {
                    onFocusChanged?.invoke(it.isFocused)
                },
            decorationBox = { innerTextField ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = minHeight)
                        .padding(
                            horizontal = 10.dp,
                            vertical = if (singleLine) 0.dp else 8.dp
                        ),
                    verticalAlignment = if (singleLine) {
                        Alignment.CenterVertically
                    } else {
                        Alignment.Top
                    },
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    leadingIcon?.invoke()
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = if (singleLine) {
                            Alignment.CenterStart
                        } else {
                            Alignment.TopStart
                        }
                    ) {
                        if (value.isEmpty() && placeholder != null) {
                            Text(
                                text = placeholder,
                                fontSize = 13.sp,
                                color = tokens.muted,
                                maxLines = if (singleLine) 1 else Int.MAX_VALUE,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        innerTextField()
                    }
                    trailingIcon?.invoke()
                    if (enabled && onClear != null && value.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .clickable(enabled = enabled, onClick = onClear)
                                .pointerHoverIcon(PointerIcon.Hand),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = uiString("component.input.clear"),
                                tint = tokens.muted,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        )
    }
}
