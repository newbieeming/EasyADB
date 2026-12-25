package me.newbieeming.theme.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.newbieeming.theme.AppearanceMode
import me.newbieeming.theme.DesktopTokens
import me.newbieeming.theme.LocalDesktopTokens
import me.newbieeming.theme.ThemeDefinition
import me.newbieeming.theme.ThemeDeleteResult
import me.newbieeming.theme.ThemeExportPayload
import me.newbieeming.theme.ThemeImportResult
import me.newbieeming.theme.ThemeStore
import me.newbieeming.theme.json.CustomThemeJsonCodec
import me.newbieeming.theme.json.ThemeJsonError
import me.newbieeming.theme.json.ThemeParseResult
import org.jetbrains.skiko.hostOs
import kotlin.math.roundToInt

fun interface ThemeStringResolver {
    fun get(key: String, vararg args: Any): String
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThemeScreen(
    themeStore: ThemeStore,
    titleBarAlpha: Float,
    onTitleBarAlphaChange: (Float) -> Unit,
    strings: ThemeStringResolver,
    onPickThemeFile: suspend () -> File?,
    onSaveThemeExport: suspend (payload: ThemeExportPayload) -> Boolean,
    onNotify: (String) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val selectedThemeId by themeStore.selectedThemeId.collectAsState()
    val appearanceMode by themeStore.appearanceMode.collectAsState()
    val customThemes by themeStore.customThemes.collectAsState()
    val activeTheme by themeStore.activeTheme.collectAsState()
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()

    var showJsonDialog by remember { mutableStateOf(false) }
    var pendingDeleteTheme by remember { mutableStateOf<ThemeDefinition?>(null) }
    var ioBusy by remember { mutableStateOf(false) }

    fun displayTitle(theme: ThemeDefinition): String =
        theme.titleKey?.let { strings.get(it) } ?: theme.name

    fun displayDescription(theme: ThemeDefinition): String =
        theme.descKey?.let { strings.get(it) }
            ?: theme.description.ifBlank { strings.get("theme.custom.noDescription") }

    fun formatJsonError(error: ThemeJsonError): String = when (error) {
        ThemeJsonError.EmptyInput -> strings.get("theme.custom.error.empty")
        is ThemeJsonError.InvalidSyntax -> strings.get("theme.custom.error.syntax", error.detail)
        is ThemeJsonError.InvalidFieldType -> strings.get("theme.custom.error.invalidType", error.field, error.expected)
        is ThemeJsonError.InvalidRadius -> strings.get("theme.custom.error.invalidRadius", error.field, error.value)
        is ThemeJsonError.UnsupportedSchemaVersion -> strings.get("theme.custom.error.schemaVersion", error.version)
        ThemeJsonError.MissingName -> strings.get("theme.custom.error.missingName")
        ThemeJsonError.MissingModes -> strings.get("theme.custom.error.missingModes")
        is ThemeJsonError.MissingColor -> strings.get("theme.custom.error.missingColor", error.field)
        is ThemeJsonError.InvalidColor -> strings.get("theme.custom.error.invalidColor", error.field, error.value)
        is ThemeJsonError.InvalidAtmosphere -> strings.get("theme.custom.error.invalidAtmosphere", error.field, error.detail)
        is ThemeJsonError.AssetRequiresZip -> strings.get("theme.custom.error.assetRequiresZip", error.field, error.path)
        is ThemeJsonError.InvalidZipStructure -> strings.get("theme.custom.error.invalidZipStructure", error.detail)
        ThemeJsonError.MissingThemeJson -> strings.get("theme.custom.error.missingThemeJson")
        is ThemeJsonError.MissingAsset -> strings.get("theme.custom.error.missingAsset", error.path)
        is ThemeJsonError.InvalidAsset -> strings.get("theme.custom.error.invalidAsset", error.path, error.detail)
        is ThemeJsonError.PackageTooLarge -> strings.get("theme.custom.error.packageTooLarge", error.detail)
    }

    fun handleImportResult(result: ThemeImportResult): Boolean = when (result) {
        is ThemeImportResult.Success -> {
            val key = if (result.replaced) "theme.custom.import.updated" else "theme.custom.import.success"
            onNotify(strings.get(key, result.theme.name))
            true
        }
        is ThemeImportResult.ParseFailure -> {
            onNotify(formatJsonError(result.error))
            false
        }
        is ThemeImportResult.StorageFailure -> {
            onNotify(strings.get("theme.custom.error.storage", result.detail))
            false
        }
    }

    fun exportTheme(theme: ThemeDefinition) {
        if (ioBusy) return
        val title = displayTitle(theme)
        val description = theme.descKey?.let { strings.get(it) } ?: theme.description
        scope.launch {
            ioBusy = true
            try {
                val payload = withContext(Dispatchers.IO) {
                    themeStore.exportThemePackage(
                        themeId = theme.id,
                        resolvedName = title,
                        resolvedDescription = description
                    )
                } ?: return@launch
                if (onSaveThemeExport(payload)) {
                    onNotify(strings.get("theme.custom.export.success", title))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onNotify(strings.get("theme.custom.export.failed", e.message.orEmpty()))
            } finally {
                ioBusy = false
            }
        }
    }

    fun importFromFile() {
        if (ioBusy) return
        scope.launch {
            ioBusy = true
            try {
                val file = onPickThemeFile() ?: return@launch
                val result = withContext(Dispatchers.IO) {
                    themeStore.importThemeFile(file, activate = true)
                }
                handleImportResult(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onNotify(strings.get("theme.custom.import.failed", e.message.orEmpty()))
            } finally {
                ioBusy = false
            }
        }
    }

    Box(Modifier.fillMaxSize().background(tokens.canvas)) {
        ThemeBackdropLayer(
            tokens = tokens,
            placement = ThemeBackdropPlacement.Full,
            modifier = Modifier.fillMaxSize()
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Top Page Header + Appearance Mode Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = strings.get("theme.page.title"),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.ink,
                    modifier = Modifier.weight(1f).padding(end = 16.dp)
                )
                RuledSegmentedControl(
                    options = AppearanceMode.entries,
                    selected = appearanceMode,
                    labelFor = { strings.get(it.titleKey) },
                    onSelect = themeStore::setAppearanceMode
                )
            }

            HorizontalDivider(thickness = 1.dp, color = tokens.rule)

            // Section 1: Built-in Themes (no delete button)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = strings.get("theme.section.builtIn"),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = tokens.ink
                    )
                    CountBadge(count = themeStore.builtInThemes.size)
                }
                ThemeCardGrid(
                    themes = themeStore.builtInThemes,
                    selectedThemeId = selectedThemeId,
                    titleFor = ::displayTitle,
                    descriptionFor = ::displayDescription,
                    badgeFor = { theme -> theme.badgeKey?.let { strings.get(it) } },
                    strings = strings,
                    actionsEnabled = !ioBusy,
                    onSelect = { themeStore.selectTheme(it.id) },
                    onExport = ::exportTheme,
                    onDelete = null
                )
            }

            HorizontalDivider(thickness = 1.dp, color = tokens.rule)

            // Section 2: Custom Themes (JSON import / export / delete)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = strings.get("theme.section.custom"),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = tokens.ink
                        )
                        if (customThemes.isNotEmpty()) {
                            CountBadge(count = customThemes.size)
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThemeActionButton(
                            icon = Icons.Outlined.Upload,
                            label = strings.get("theme.custom.importFile"),
                            enabled = !ioBusy,
                            onClick = ::importFromFile
                        )
                        ThemeActionButton(
                            icon = Icons.Outlined.Code,
                            label = strings.get("theme.custom.pasteJson"),
                            enabled = !ioBusy,
                            onClick = { showJsonDialog = true }
                        )
                        ThemeActionButton(
                            icon = Icons.Outlined.Download,
                            label = strings.get("theme.custom.exportTemplate"),
                            enabled = !ioBusy,
                            onClick = { exportTheme(activeTheme) }
                        )
                    }
                }

                if (customThemes.isEmpty()) {
                    CustomThemeEmptyCard(strings = strings)
                } else {
                    ThemeCardGrid(
                        themes = customThemes,
                        selectedThemeId = selectedThemeId,
                        titleFor = ::displayTitle,
                        descriptionFor = ::displayDescription,
                        badgeFor = { strings.get("theme.custom.badge") },
                        strings = strings,
                        actionsEnabled = !ioBusy,
                        onSelect = { themeStore.selectTheme(it.id) },
                        onExport = ::exportTheme,
                        onDelete = { pendingDeleteTheme = it }
                    )
                }
            }

            // Section 3: Appearance Details (Title bar alpha)
            if (hostOs.isMacOS || hostOs.isWindows) {
                HorizontalDivider(thickness = 1.dp, color = tokens.rule)

                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        text = strings.get("theme.section.layout"),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = tokens.ink
                    )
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
                            text = strings.get("settings.titlebar.alphaValue", (sliderState.value * 100).roundToInt()),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = tokens.ink
                        )
                        Spacer(Modifier.weight(1f))
                        RuledSlider(
                            state = sliderState,
                            onValueChange = { sliderState.value = it },
                            onValueChangeFinished = { onTitleBarAlphaChange(sliderState.value) },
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

    if (showJsonDialog) {
        val templateJson = remember(activeTheme.id, customThemes) {
            val freshId = themeStore.uniqueTemplateId(activeTheme.id)
            themeStore.exportThemeJson(
                themeId = activeTheme.id,
                resolvedName = "${displayTitle(activeTheme)} Custom",
                resolvedDescription = activeTheme.descKey?.let { strings.get(it) } ?: activeTheme.description,
                exportId = freshId,
                stripImageAssets = true
            ).orEmpty()
        }
        val existingCustomMap = remember(customThemes) {
            customThemes.associateBy { it.id }
        }
        JsonThemeImportDialog(
            initialTemplate = templateJson,
            existingCustomThemes = existingCustomMap,
            busy = ioBusy,
            strings = strings,
            errorFormatter = ::formatJsonError,
            onDismiss = { if (!ioBusy) showJsonDialog = false },
            onConfirmImport = { json ->
                if (ioBusy) return@JsonThemeImportDialog
                scope.launch {
                    ioBusy = true
                    try {
                        val result = withContext(Dispatchers.IO) {
                            themeStore.importThemeJson(json, activate = true)
                        }
                        if (handleImportResult(result)) {
                            showJsonDialog = false
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        onNotify(strings.get("theme.custom.import.failed", e.message.orEmpty()))
                    } finally {
                        ioBusy = false
                    }
                }
            }
        )
    }

    pendingDeleteTheme?.let { target ->
        val safeName = remember(target.name) {
            target.name.replace(Regex("[\\r\\n]+"), " ").trim()
        }
        AlertDialog(
            onDismissRequest = { if (!ioBusy) pendingDeleteTheme = null },
            containerColor = tokens.card,
            titleContentColor = tokens.ink,
            textContentColor = tokens.ink,
            title = { Text(strings.get("theme.custom.delete.title")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(tokens.controlRadius),
                        color = tokens.panel,
                        border = BorderStroke(1.dp, tokens.rule),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = safeName,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = tokens.ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                    Text(
                        text = strings.get("theme.custom.delete.confirm"),
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        color = tokens.muted
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !ioBusy,
                    onClick = {
                        if (ioBusy) return@TextButton
                        scope.launch {
                            ioBusy = true
                            try {
                                when (val result = withContext(Dispatchers.IO) { themeStore.deleteCustomTheme(target.id) }) {
                                    ThemeDeleteResult.Deleted -> {
                                        pendingDeleteTheme = null
                                        onNotify(strings.get("theme.custom.delete.success", safeName))
                                    }
                                    ThemeDeleteResult.NotFound -> {
                                        pendingDeleteTheme = null
                                    }
                                    is ThemeDeleteResult.Failed -> {
                                        pendingDeleteTheme = null
                                        onNotify(strings.get("theme.custom.delete.failed", result.detail))
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } finally {
                                ioBusy = false
                            }
                        }
                    }
                ) {
                    Text(strings.get("theme.custom.delete"), color = tokens.statusDanger)
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !ioBusy,
                    onClick = { pendingDeleteTheme = null }
                ) {
                    Text(strings.get("button.cancel"), color = tokens.muted)
                }
            }
        )
    }
}

@Composable
private fun ThemeCardGrid(
    themes: List<ThemeDefinition>,
    selectedThemeId: String,
    titleFor: (ThemeDefinition) -> String,
    descriptionFor: (ThemeDefinition) -> String,
    badgeFor: (ThemeDefinition) -> String?,
    strings: ThemeStringResolver,
    actionsEnabled: Boolean,
    onSelect: (ThemeDefinition) -> Unit,
    onExport: (ThemeDefinition) -> Unit,
    onDelete: ((ThemeDefinition) -> Unit)?
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = when {
            maxWidth >= 780.dp -> 3
            maxWidth >= 500.dp -> 2
            else -> 1
        }
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            themes.chunked(columns).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    rowItems.forEach { theme ->
                        ThemePresetCard(
                            theme = theme,
                            title = titleFor(theme),
                            description = descriptionFor(theme),
                            badge = badgeFor(theme),
                            selected = theme.id == selectedThemeId,
                            actionsEnabled = actionsEnabled,
                            strings = strings,
                            onClick = { onSelect(theme) },
                            onExport = { onExport(theme) },
                            onDelete = if (!theme.isBuiltIn && onDelete != null) ({ onDelete(theme) }) else null,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun CountBadge(count: Int) {
    val tokens = LocalDesktopTokens.current
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = tokens.controlFill,
        border = BorderStroke(1.dp, tokens.rule)
    ) {
        Text(
            text = count.toString(),
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = tokens.muted,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
        )
    }
}

@Composable
private fun ThemeActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    accent: Boolean = false
) {
    val tokens = LocalDesktopTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val bg = when {
        !enabled -> tokens.panel
        accent -> tokens.accent
        hovered -> tokens.controlFill
        else -> tokens.card
    }
    val border = if (accent && enabled) tokens.accent else tokens.rule
    val contentColor = when {
        !enabled -> tokens.muted.copy(alpha = 0.55f)
        accent -> tokens.onAccent
        else -> tokens.ink
    }
    val iconColor = when {
        !enabled -> tokens.muted.copy(alpha = 0.55f)
        accent -> tokens.onAccent
        else -> tokens.muted
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(tokens.controlRadius),
        color = bg,
        border = BorderStroke(1.dp, border),
        modifier = Modifier
            .height(30.dp)
            .hoverable(interactionSource, enabled = enabled)
            .let { if (enabled) it.pointerHoverIcon(PointerIcon.Hand) else it }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = contentColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CustomThemeEmptyCard(strings: ThemeStringResolver) {
    val tokens = LocalDesktopTokens.current
    Surface(
        shape = RoundedCornerShape(tokens.surfaceRadius),
        color = tokens.panel,
        border = BorderStroke(1.dp, tokens.rule),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = strings.get("theme.custom.empty.title"),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = tokens.ink
            )
            Text(
                text = strings.get("theme.custom.empty.desc"),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = tokens.muted
            )
        }
    }
}

@Composable
private fun ThemePresetCard(
    theme: ThemeDefinition,
    title: String,
    description: String,
    badge: String?,
    selected: Boolean,
    actionsEnabled: Boolean,
    strings: ThemeStringResolver,
    onClick: () -> Unit,
    onExport: () -> Unit,
    onDelete: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDesktopTokens.current
    val darkPreview = theme.dark
    val lightPreview = theme.light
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
                    .height(108.dp)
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
                            text = strings.get("theme.preset.current"),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = tokens.onAccent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f).padding(end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!badge.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(3.dp),
                            color = tokens.controlFill,
                            border = BorderStroke(1.dp, tokens.rule)
                        ) {
                            Text(
                                text = badge,
                                fontSize = 10.sp,
                                color = tokens.muted,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    CardIconAction(
                        icon = Icons.Outlined.Download,
                        tooltip = strings.get("theme.custom.exportJson"),
                        danger = false,
                        enabled = actionsEnabled,
                        onClick = onExport
                    )
                    if (onDelete != null) {
                        CardIconAction(
                            icon = Icons.Outlined.DeleteOutline,
                            tooltip = strings.get("theme.custom.delete"),
                            danger = true,
                            enabled = actionsEnabled,
                            onClick = onDelete
                        )
                    }
                }
            }

            Text(
                text = description,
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
                    text = strings.get("theme.preset.supportsBoth"),
                    fontSize = 11.sp,
                    color = tokens.muted
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CardIconAction(
    icon: ImageVector,
    tooltip: String,
    danger: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val bg = when {
        !enabled -> Color.Transparent
        hovered && danger -> tokens.statusDangerSoft
        hovered -> tokens.controlFill
        else -> Color.Transparent
    }
    val tint = when {
        !enabled -> tokens.muted.copy(alpha = 0.45f)
        hovered && danger -> tokens.statusDanger
        hovered -> tokens.ink
        else -> tokens.muted
    }

    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = {
            Surface(
                shape = RoundedCornerShape(tokens.controlRadius),
                color = tokens.card,
                contentColor = tokens.ink,
                border = BorderStroke(1.dp, tokens.rule),
                shadowElevation = 4.dp
            ) {
                Text(
                    text = tooltip,
                    color = tokens.ink,
                    fontSize = 11.5.sp,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        },
        state = rememberTooltipState()
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(tokens.controlRadius))
                .background(bg)
                .hoverable(interactionSource, enabled = enabled)
                .let { if (enabled) it.pointerHoverIcon(PointerIcon.Hand) else it }
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = tooltip,
                tint = tint,
                modifier = Modifier.size(15.dp)
            )
        }
    }
}

@Composable
private fun JsonThemeImportDialog(
    initialTemplate: String,
    existingCustomThemes: Map<String, ThemeDefinition>,
    busy: Boolean,
    strings: ThemeStringResolver,
    errorFormatter: (ThemeJsonError) -> String,
    onDismiss: () -> Unit,
    onConfirmImport: (String) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    var jsonText by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val dialogScrollState = rememberScrollState()
    val parsePreview = remember(jsonText) {
        if (jsonText.isBlank()) null else CustomThemeJsonCodec.parse(jsonText)
    }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.card,
        titleContentColor = tokens.ink,
        textContentColor = tokens.ink,
        modifier = Modifier.widthIn(min = 500.dp, max = 640.dp),
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = strings.get("theme.custom.dialog.title"),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                TextButton(
                    enabled = !busy,
                    onClick = {
                        jsonText = initialTemplate
                        focusRequester.requestFocus()
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = strings.get("theme.custom.dialog.fillTemplate"),
                        fontSize = 12.sp,
                        color = tokens.accent
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 390.dp)
                    .verticalScroll(dialogScrollState),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = strings.get("theme.custom.dialog.hint"),
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = tokens.muted
                )
                OutlinedTextField(
                    value = jsonText,
                    onValueChange = { jsonText = it },
                    enabled = !busy,
                    placeholder = {
                        Text(
                            text = strings.get("theme.custom.dialog.placeholder"),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            color = tokens.muted.copy(alpha = 0.7f)
                        )
                    },
                    textStyle = TextStyle(
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        fontFamily = FontFamily.Monospace,
                        color = tokens.ink
                    ),
                    shape = RoundedCornerShape(tokens.controlRadius),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = tokens.accent,
                        unfocusedBorderColor = tokens.rule,
                        focusedContainerColor = tokens.panel,
                        unfocusedContainerColor = tokens.panel,
                        cursorColor = tokens.accent
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 240.dp)
                        .focusRequester(focusRequester)
                )

                when (parsePreview) {
                    is ThemeParseResult.Success -> {
                        val parsed = parsePreview.theme
                        val existing = existingCustomThemes[parsed.id]
                        val isOverwrite = existing != null
                        val bannerBg = if (isOverwrite) tokens.statusWarnSoft else tokens.statusOnlineSoft
                        val bannerFg = if (isOverwrite) tokens.statusWarn else tokens.statusOnline
                        val bannerText = if (isOverwrite) {
                            strings.get(
                                "theme.custom.dialog.overwritePreview",
                                existing.name.replace(Regex("[\\r\\n]+"), " "),
                                parsed.id.removePrefix(CustomThemeJsonCodec.CUSTOM_ID_PREFIX)
                            )
                        } else {
                            strings.get(
                                "theme.custom.dialog.validPreview",
                                parsed.name.replace(Regex("[\\r\\n]+"), " ")
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(tokens.controlRadius),
                            color = bannerBg,
                            border = BorderStroke(1.dp, bannerFg.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = bannerText,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = bannerFg,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    SwatchDot(parsed.dark.canvas, tokens.rule)
                                    SwatchDot(parsed.light.canvas, tokens.rule)
                                    SwatchDot(parsed.dark.accent, tokens.rule)
                                    SwatchDot(parsed.light.accent, tokens.rule)
                                }
                            }
                        }
                    }
                    is ThemeParseResult.Failure -> {
                        Text(
                            text = errorFormatter(parsePreview.error),
                            fontSize = 12.sp,
                            color = tokens.statusDanger,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    null -> Unit
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmImport(jsonText) },
                enabled = !busy && parsePreview is ThemeParseResult.Success,
                shape = RoundedCornerShape(tokens.controlRadius),
                colors = ButtonDefaults.buttonColors(
                    containerColor = tokens.accent,
                    contentColor = tokens.onAccent
                )
            ) {
                Text(strings.get("theme.custom.dialog.import"), fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) {
                Text(strings.get("button.cancel"), fontSize = 12.sp, color = tokens.muted)
            }
        }
    )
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
