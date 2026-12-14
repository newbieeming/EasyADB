package me.newbieeming.screen.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.newbieeming.Config
import me.newbieeming.component.uiString
import me.newbieeming.theme.DesktopTokens
import me.newbieeming.theme.LocalDesktopTokens
import me.newbieeming.theme.desktopTokensFor
import org.jetbrains.skiko.hostOs
import kotlin.math.roundToInt

@Composable
internal fun ThemeScreen() {
    val tokens = LocalDesktopTokens.current
    val currentPreset by Config.themePreset.collectAsState()
    val appearanceMode by Config.appearanceMode.collectAsState()
    val navPosition by Config.navBarPosition.collectAsState()
    val titleBarAlpha by Config.titleBarAlpha.collectAsState()
    val scrollState = rememberScrollState()

    Box(Modifier.fillMaxSize().background(tokens.canvas)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = uiString("theme.page.title"),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.ink
                    )
                    Text(
                        text = uiString("theme.page.subtitle"),
                        fontSize = 12.sp,
                        color = tokens.muted
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RuledSegmentedControl(
                        options = Config.NavBarPosition.entries,
                        selected = navPosition,
                        labelFor = { uiString(it.titleKey) },
                        onSelect = Config::setNavBarPosition
                    )
                    RuledSegmentedControl(
                        options = Config.AppearanceMode.entries,
                        selected = appearanceMode,
                        labelFor = { uiString(it.titleKey) },
                        onSelect = Config::setAppearanceMode
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = tokens.rule)

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = uiString("theme.section.presets"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = tokens.ink
                )
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val wide = maxWidth >= 760.dp
                    if (wide) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Config.ThemePreset.entries.forEach { preset ->
                                ThemePresetCard(
                                    preset = preset,
                                    selected = preset == currentPreset,
                                    onClick = { Config.setThemePreset(preset) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Config.ThemePreset.entries.forEach { preset ->
                                ThemePresetCard(
                                    preset = preset,
                                    selected = preset == currentPreset,
                                    onClick = { Config.setThemePreset(preset) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = tokens.rule)

            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = uiString("theme.section.layout"),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = tokens.ink
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f).padding(end = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = uiString("settings.nav.position"),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = tokens.ink
                        )
                        Text(
                            text = uiString("settings.nav.position.desc"),
                            fontSize = 12.sp,
                            color = tokens.muted
                        )
                    }
                    RuledSegmentedControl(
                        options = Config.NavBarPosition.entries,
                        selected = navPosition,
                        labelFor = { uiString(it.titleKey) },
                        onSelect = Config::setNavBarPosition
                    )
                }

                if (hostOs.isMacOS || hostOs.isWindows) {
                    HorizontalDivider(thickness = 1.dp, color = tokens.rule)
                    val sliderState = remember(titleBarAlpha) {
                        SliderState(
                            value = titleBarAlpha.coerceIn(0.4f, 1f),
                            trackRange = 0.4f..1f
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(
                            text = uiString("settings.titlebar.alphaValue", (sliderState.value * 100).roundToInt()),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = tokens.ink
                        )
                        Spacer(Modifier.weight(1f))
                        RuledSlider(
                            state = sliderState,
                            onValueChange = { sliderState.value = it },
                            onValueChangeFinished = { Config.setTitleBarAlpha(sliderState.value) },
                            modifier = Modifier.width(240.dp)
                        )
                    }
                }
            }
        }
        VerticalScrollbar(
            adapter = rememberScrollbarAdapter(scrollState),
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 8.dp, horizontal = 3.dp)
        )
    }
}

@Composable
private fun ThemePresetCard(
    preset: Config.ThemePreset,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDesktopTokens.current
    val darkPreview = remember(preset) { desktopTokensFor(preset, dark = true) }
    val lightPreview = remember(preset) { desktopTokensFor(preset, dark = false) }
    val shape = RoundedCornerShape(tokens.surfaceRadius)

    Surface(
        onClick = onClick,
        shape = shape,
        color = tokens.card,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) tokens.accent else tokens.rule
        ),
        modifier = modifier.pointerHoverIcon(PointerIcon.Hand)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .clip(RoundedCornerShape(tokens.controlRadius))
                    .border(1.dp, tokens.rule, RoundedCornerShape(tokens.controlRadius))
            ) {
                Row(Modifier.fillMaxSize()) {
                    SplitThemeMiniWindow(darkPreview, Modifier.weight(1f).fillMaxHeight(), isLeftHalf = true)
                    Box(Modifier.width(1.dp).fillMaxHeight().background(tokens.rule))
                    SplitThemeMiniWindow(lightPreview, Modifier.weight(1f).fillMaxHeight(), isLeftHalf = false)
                }
                if (selected) {
                    Surface(
                        shape = RoundedCornerShape(tokens.controlRadius),
                        color = tokens.accent,
                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                    ) {
                        Text(
                            text = uiString("theme.preset.current"),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = tokens.onAccent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = uiString(preset.titleKey),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                preset.badgeKey?.let { badgeKey ->
                    Surface(
                        shape = RoundedCornerShape(3.dp),
                        color = tokens.controlFill,
                        border = BorderStroke(1.dp, tokens.rule)
                    ) {
                        Text(
                            text = uiString(badgeKey),
                            fontSize = 10.sp,
                            color = tokens.muted,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            Text(
                text = uiString(preset.descKey),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = tokens.muted,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    SwatchDot(darkPreview.canvas, tokens.rule)
                    SwatchDot(lightPreview.canvas, tokens.rule)
                    SwatchDot(darkPreview.accent, tokens.rule)
                    SwatchDot(darkPreview.fileIcons.folder, tokens.rule)
                    SwatchDot(darkPreview.statusOnline, tokens.rule)
                }
                Text(
                    text = uiString("theme.preset.supportsBoth"),
                    fontSize = 11.sp,
                    color = tokens.muted
                )
            }
        }
    }
}

@Composable
private fun SplitThemeMiniWindow(
    preview: DesktopTokens,
    modifier: Modifier,
    isLeftHalf: Boolean
) {
    Column(modifier.background(preview.canvas)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(18.dp)
                .background(preview.chrome)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (isLeftHalf) Arrangement.spacedBy(3.dp) else Arrangement.End
        ) {
            if (isLeftHalf) {
                Box(Modifier.size(5.dp).background(Color(0xFFFF5F56), CircleShape))
                Box(Modifier.size(5.dp).background(Color(0xFFFFBD2E), CircleShape))
                Box(Modifier.size(5.dp).background(Color(0xFF27C93F), CircleShape))
            } else {
                Box(
                    Modifier
                        .width(24.dp)
                        .height(7.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(preview.accent)
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(preview.rule))
        Row(Modifier.fillMaxSize()) {
            if (isLeftHalf) {
                Column(
                    modifier = Modifier
                        .width(18.dp)
                        .fillMaxHeight()
                        .background(preview.chrome)
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(preview.accent))
                    Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(preview.rule))
                    Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(preview.rule))
                }
                Box(Modifier.width(1.dp).fillMaxHeight().background(preview.rule))
            }
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight().padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(0.75f)
                        .height(7.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(preview.ink.copy(alpha = 0.78f))
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                        .clip(RoundedCornerShape(preview.controlRadius))
                        .background(preview.card)
                        .border(1.dp, preview.rule, RoundedCornerShape(preview.controlRadius))
                        .padding(horizontal = 5.dp, vertical = 4.dp)
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(0.45f)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(preview.accent)
                            .align(Alignment.CenterStart)
                    )
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .clip(RoundedCornerShape(preview.controlRadius))
                        .background(preview.panel)
                        .border(1.dp, preview.rule, RoundedCornerShape(preview.controlRadius))
                )
            }
        }
    }
}

@Composable
private fun SwatchDot(color: Color, borderColor: Color) {
    Box(
        modifier = Modifier
            .size(12.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(color)
            .border(1.dp, borderColor, RoundedCornerShape(3.dp))
    )
}

@Composable
internal fun <T> RuledSegmentedControl(
    options: List<T>,
    selected: T,
    labelFor: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    enabledFor: (T) -> Boolean = { true },
    fillWidth: Boolean = false
) {
    val tokens = LocalDesktopTokens.current
    val shape = RoundedCornerShape(tokens.controlRadius)
    Surface(
        modifier = modifier,
        shape = shape,
        color = if (enabled) tokens.card else tokens.panel,
        border = BorderStroke(1.dp, if (enabled) tokens.rule else tokens.rule.copy(alpha = 0.65f))
    ) {
        Row(
            modifier = Modifier.height(30.dp).let { if (fillWidth) it.fillMaxWidth() else it },
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEachIndexed { index, option ->
                if (index > 0) {
                    Box(
                        Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(if (enabled) tokens.rule else tokens.rule.copy(alpha = 0.65f))
                    )
                }
                val isSelected = option == selected
                val itemEnabled = enabled && enabledFor(option)
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .let { if (fillWidth) it.weight(1f) else it }
                        .background(
                            when {
                                !isSelected -> Color.Transparent
                                itemEnabled -> tokens.accentSoft
                                else -> tokens.accentSoft.copy(alpha = 0.5f)
                            }
                        )
                        .let { if (itemEnabled) it.pointerHoverIcon(PointerIcon.Hand) else it }
                        .clickable(enabled = itemEnabled) { onSelect(option) }
                        .padding(horizontal = if (fillWidth) 6.dp else 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = labelFor(option),
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = when {
                            isSelected && itemEnabled -> tokens.accent
                            isSelected -> tokens.accent.copy(alpha = 0.55f)
                            itemEnabled -> tokens.muted
                            else -> tokens.muted.copy(alpha = 0.42f)
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RuledSlider(
    state: SliderState,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val tokens = LocalDesktopTokens.current
    Slider(
        state = state,
        onValueChange = onValueChange,
        onValueChangeFinished = onValueChangeFinished,
        enabled = enabled,
        modifier = modifier.height(24.dp).pointerHoverIcon(PointerIcon.Hand),
        thumb = {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(tokens.accent)
                    .border(2.dp, tokens.card, CircleShape)
            )
        },
        track = { sliderState ->
            val range = sliderState.trackRange
            val span = (range.endInclusive - range.start).takeIf { it > 0f } ?: 1f
            val fraction = ((sliderState.value - range.start) / span).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(tokens.rule)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(tokens.accent)
                )
            }
        }
    )
}
