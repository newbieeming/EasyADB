package me.newbieeming.screen.file.preview

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.WrapText
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Minimize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.awt.SwingWindow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.WindowDecoration
import androidx.compose.ui.window.WindowScope
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import me.newbieeming.component.DesktopTooltip
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.ClipboardUtil
import me.newbieeming.ddmlib.DeviceFileEntry
import me.newbieeming.ddmlib.DeviceFileMetadata
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.ddmlib.DeviceRootAccess
import me.newbieeming.ddmlib.SuFlavor
import me.newbieeming.screen.file.fileKindKey
import me.newbieeming.screen.file.fileSemanticIcon
import me.newbieeming.screen.tasks.AdbTasks
import me.newbieeming.screen.tasks.fileSize
import me.newbieeming.theme.DesktopTokens
import me.newbieeming.theme.LocalDesktopTokens
import me.newbieeming.theme.ui.ThemeBackdropLayer
import me.newbieeming.theme.ui.ThemeBackdropPlacement
import me.newbieeming.util.MacTitleBarUtil
import me.newbieeming.util.NativeFileDialog
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.WindowsTitleBarUtil
import org.jetbrains.skiko.hostOs
import java.awt.Dimension
import java.awt.Frame
import java.awt.Rectangle
import java.awt.Toolkit
import java.awt.Window
import kotlin.math.roundToInt

internal const val PREVIEW_HAIRLINE_DP = 1
internal const val PREVIEW_TIGHT_GAP_DP = 4
internal const val PREVIEW_COMPACT_GAP_DP = 6
internal const val PREVIEW_STANDARD_GAP_DP = 8
internal const val PREVIEW_CONTENT_PADDING_DP = 12
internal const val PREVIEW_ICON_BUTTON_SIZE_DP = 28
internal const val PREVIEW_ICON_SIZE_DP = 16
internal const val PREVIEW_SMALL_ICON_SIZE_DP = 14
internal const val PREVIEW_SCROLLBAR_THICKNESS_DP = 8
internal const val PREVIEW_FLOATING_SHADOW_DP = 4
internal const val PREVIEW_FLOATING_ALPHA = 0.94f
internal const val PREVIEW_DIVIDER_SHORT_DP = 16
internal const val PREVIEW_BODY_FONT_SIZE_SP = 12
internal const val PREVIEW_SMALL_FONT_SIZE_SP = 11
internal const val PREVIEW_PERCENT_SCALE = 100

private const val TOP_BAR_HEIGHT_DP = 48
private const val TOP_BAR_DIVIDER_HEIGHT_DP = 18
private const val STATUS_BAR_HEIGHT_DP = 30
private const val MAC_TRAFFIC_LIGHT_INSET_DP = 82
private const val TOP_BAR_SIDE_PADDING_DP = 12
private const val WINDOW_RESIZER_DP = 6
private const val CARD_PADDING_DP = 20
private const val INFO_DRAWER_WIDTH_DP = 300
private const val CARD_MAX_WIDTH_DP = 560
private const val FILE_ICON_BADGE_SIZE_DP = 28
private const val STATUS_DOT_SIZE_DP = 7
private const val BADGE_ALPHA_DARK = 0.18f
private const val BADGE_ALPHA_LIGHT = 0.12f
private const val DISABLED_ALPHA = 0.35f
private const val SCROLLBAR_MIN_HEIGHT_DP = 24
private const val SCROLLBAR_FADE_MS = 160
private const val SCROLLBAR_UNHOVERED_ALPHA = 0.22f
private const val SCROLLBAR_HOVERED_ALPHA = 0.58f
private const val TITLE_FONT_SIZE_SP = 14
private const val TOP_BAR_TITLE_FONT_SIZE_SP = 13
private const val TINY_FONT_SIZE_SP = 10
private const val NON_ZOOMABLE_SIBLING_KEY = "preview-sibling"
private const val NON_ZOOMABLE_ACTIONS_KEY = "preview-actions"
private const val BUTTON_HEIGHT_DP = 28
private const val PROGRESS_SIZE_DP = 28
private const val PROGRESS_STROKE_DP = 2
private const val CARD_ICON_BADGE_SIZE_DP = 42
private const val CARD_ICON_SIZE_DP = 20
private const val FONT_SIZE_BUTTON_HEIGHT_DP = 22
private const val FONT_SIZE_MENU_WIDTH_DP = 72
private const val UNSAVED_DIALOG_WIDTH_DP = 420
private const val UNSAVED_DOT_FONT_SIZE_SP = 18
private const val NOTICE_DURATION_MS = 1_800L
private const val PREVIEW_TEXT_BACKDROP_ALPHA = 0.34f
private const val PREVIEW_STATE_BACKDROP_ALPHA = 0.80f
private const val PREVIEW_DRAWER_BACKDROP_ALPHA = 0.60f
private const val DIMENSION_ZOOM_FORMAT = "%d×%d · %d%%"
private const val SIZE_SEPARATOR = " · "
private const val UNSAVED_INDICATOR = "•"

@Composable
internal fun FilePreviewWindowsHost() {
    val sessions = FilePreviewManager.sessions
    val exitPrompt = FilePreviewManager.exitPromptState
    DisposableEffect(Unit) {
        onDispose { FilePreviewManager.closeAll() }
    }
    sessions.forEach { session ->
        key(session.id) {
            FilePreviewWindow(session)
        }
    }
    if (exitPrompt != null) {
        PreviewExitConfirmDialog(
            state = exitPrompt,
            onSaveAll = {
                FilePreviewManager.confirmExitSaveAll {
                    uiString("file.preview.saveFailed", uiString("file.preview.conflict"))
                }
            },
            onDiscardAll = FilePreviewManager::confirmExitDiscardAll,
            onCancel = FilePreviewManager::dismissExitPrompt
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun FilePreviewWindow(session: FilePreviewSession) {
    val request = session.request
    val entry = request.entry
    val siblings = request.siblingFiles
    val kind = classifyPreviewKind(entry)
    val tokens = LocalDesktopTokens.current
    val density = LocalDensity.current
    val minWidthPx = with(density) { PREVIEW_WINDOW_MIN_WIDTH_DP.dp.roundToPx() }
    val minHeightPx = with(density) { PREVIEW_WINDOW_MIN_HEIGHT_DP.dp.roundToPx() }
    val windowState = rememberWindowState(size = DpSize(PREVIEW_WINDOW_WIDTH_DP.dp, PREVIEW_WINDOW_HEIGHT_DP.dp))
    val windowHolder = remember(session.id) { arrayOfNulls<ComposeWindow>(1) }
    var isMaximized by remember(session.id) { mutableStateOf(false) }
    var normalBounds by remember(session.id) { mutableStateOf<Rectangle?>(null) }
    var wrapText by remember(session.id) {
        mutableStateOf(PreferencesUtil.get(PreferencesUtil.PREFERENCES_FILE_PREVIEW_WRAP, false))
    }
    var minimapExpanded by remember(session.id) {
        mutableStateOf(PreferencesUtil.get(PreferencesUtil.PREFERENCES_FILE_PREVIEW_MINIMAP_EXPANDED, true))
    }
    var fontSizeSp by remember(session.id) {
        mutableIntStateOf(
            sanitizePreviewFontSize(
                PreferencesUtil.get(PreferencesUtil.PREFERENCES_FILE_PREVIEW_FONT_SIZE, DEFAULT_PREVIEW_FONT_SIZE_SP)
            )
        )
    }
    var infoOpen by remember(session.id) { mutableStateOf(false) }
    var notice by remember(session.id) { mutableStateOf<String?>(null) }
    var retryToken by remember(session.id, entry.absolutePath) { mutableIntStateOf(0) }
    var imageZoom by remember(session.id, entry.absolutePath) { mutableStateOf<Float?>(null) }
    var displayedZoom by remember(session.id, entry.absolutePath) { mutableStateOf(1f) }
    val editState = remember(session.id, entry.absolutePath) { PreviewTextEditState() }
    val findController = remember(session.id) { PreviewFindController() }
    val contentState = remember(session.id, entry.absolutePath) {
        mutableStateOf<FilePreviewContent>(FilePreviewContent.Loading)
    }
    val content = contentState.value
    val connections by DeviceManager.connections.collectAsState()
    val deviceOnline = connections.any { it.device.serialNumber == request.device.serialNumber && it.device.isOnline }
    val textContent = content as? FilePreviewContent.Text
    val canEditLocally = textContent != null && !textContent.truncated && textContent.readOnlyReasonKey == null
    val isEditableText = canEditLocally && deviceOnline
    val hasUnsavedChanges = editState.hasUnsavedChanges(canEditLocally)
    val displayedContent = resolveDisplayedContent(textContent, canEditLocally, editState.draftText, content)
    val scope = rememberCoroutineScope()

    PreviewFindSearchEffect(
        text = editState.draftText,
        controller = findController,
        active = content is FilePreviewContent.Text
    )

    val maximizeActions = remember(session.id, minWidthPx, minHeightPx) {
        PreviewMaximizeActions(
            windowHolder = windowHolder,
            minWidthPx = minWidthPx,
            minHeightPx = minHeightPx,
            isMaximized = { isMaximized },
            normalBounds = { normalBounds },
            onUpdate = { max, bounds -> isMaximized = max; normalBounds = bounds }
        )
    }

    val announce: (String) -> Unit = { message ->
        scope.launch {
            notice = message
            delay(NOTICE_DURATION_MS)
            if (notice == message) notice = null
        }
    }
    val actions = rememberPreviewWindowActions(
        sessionId = session.id,
        request = request,
        siblings = siblings,
        editState = editState,
        hasUnsavedChanges = hasUnsavedChanges,
        scope = scope,
        announce = announce,
        onRetry = { retryToken += 1 }
    )
    val closeWindow = actions.closeWindow
    val switchSibling = actions.switchSibling
    val executeAction = actions.executeAction
    val download = actions.download
    val copyPath = actions.copyPath
    val reloadFile = actions.reloadFile

    RegisterPreviewSessionGuard(
        sessionId = session.id,
        entry = entry,
        hasUnsavedChanges = hasUnsavedChanges,
        editState = editState,
        contentState = contentState,
        request = session.request,
        scope = scope,
        announce = announce,
        executeAction = executeAction
    )
    PreviewSessionEffects(
        session = session,
        editState = editState,
        contentState = contentState,
        hasUnsavedChanges = hasUnsavedChanges,
        retryToken = retryToken,
        findController = findController,
        onClearZoom = { imageZoom = null },
        onRequestReload = { retryToken += 1 },
        announce = announce
    )

    val currentOnPreviewKeyEvent by rememberUpdatedState<(KeyEvent) -> Boolean> { keyEvent ->
        handlePreviewKeyEvent(
            keyEvent = keyEvent,
            isEditableText = isEditableText,
            isTextPreview = content is FilePreviewContent.Text,
            isFindOpen = findController.isOpen && content is FilePreviewContent.Text,
            isFindInputFocused = findController.inputFocused,
            isConfirmOpen = editState.pendingAction != null,
            isSaving = editState.isSaving,
            isMaximized = isMaximized,
            onCancelConfirm = editState::cancelPendingAction,
            onOpenFind = { findController.open(editState.editorValue) },
            onCloseFind = findController::close,
            onSave = {
                editState.saveFromShortcut(isEditableText, session.request, contentState, scope, announce, executeAction)
            },
            onRestore = maximizeActions::restore,
            onClose = closeWindow,
            onToggleMaximize = maximizeActions::toggle,
            onSwitchSibling = switchSibling
        )
    }

    SwingWindow(
        onCloseRequest = closeWindow,
        state = windowState,
        visible = true,
        title = formatPreviewWindowTitle(entry.name, hasUnsavedChanges),
        icon = painterResource(if (hostOs.isMacOS) "icon/logo_macos.png" else "icon/logo.png"),
        decoration = previewWindowDecoration(isMaximized),
        onPreviewKeyEvent = { currentOnPreviewKeyEvent(it) },
        init = { window ->
            windowHolder[0] = window
            FilePreviewManager.registerWindow(window)
            initPreviewWindow(window, minWidthPx, minHeightPx, tokens.canvas)
        }
    ) {
        DisposableEffect(window) {
            FilePreviewManager.registerWindow(window)
            onDispose { FilePreviewManager.unregisterWindow(window) }
        }
        LaunchedEffect(session.focusRequest) {
            window.toFront()
            window.requestFocus()
        }
        LaunchedEffect(tokens.canvas, tokens.chrome, tokens.ink, tokens.rule, tokens.isDark, isMaximized, window) {
            applyPreviewWindowAppearance(window, tokens, isMaximized)
        }
        val activeNotice = resolveActiveNotice(notice, deviceOnline, content)

        PreviewWindowContent(
            request = request,
            entry = entry,
            siblings = siblings,
            content = displayedContent,
            kind = kind,
            wrapText = wrapText,
            minimapExpanded = minimapExpanded,
            fontSizeSp = fontSizeSp,
            infoOpen = infoOpen,
            isMaximized = isMaximized,
            imageZoom = imageZoom,
            displayedZoom = displayedZoom,
            notice = activeNotice,
            hasUnsavedChanges = hasUnsavedChanges,
            deviceOnline = deviceOnline,
            editState = editState,
            findController = findController,
            onSwitchSibling = switchSibling,
            onDownload = download,
            onToggleWrap = { wrapText = togglePreviewPreference(PreferencesUtil.PREFERENCES_FILE_PREVIEW_WRAP, wrapText) },
            onToggleMinimap = {
                minimapExpanded = togglePreviewPreference(
                    PreferencesUtil.PREFERENCES_FILE_PREVIEW_MINIMAP_EXPANDED,
                    minimapExpanded
                )
            },
            onSelectFontSize = { fontSizeSp = persistPreviewFontSize(it) },
            onCopyPath = copyPath,
            onToggleInfo = { infoOpen = !infoOpen },
            onMinimize = { window.extendedState = window.extendedState or Frame.ICONIFIED },
            onToggleMaximize = maximizeActions::toggle,
            onCloseWindow = closeWindow,
            onImageZoomChange = { imageZoom = it },
            onDisplayedZoomChange = { displayedZoom = it },
            onSaveFromDialog = { forceOverwrite ->
                editState.saveFromDialog(forceOverwrite, session.request, contentState, scope, announce, executeAction)
            },
            onDiscardFromDialog = { editState.discardPendingAction(executeAction) },
            onReloadFromConflict = reloadFile,
            onRetry = { retryToken += 1 }
        )
    }
}

private data class PreviewWindowActions(
    val executeAction: (PreviewPendingAction) -> Unit,
    val closeWindow: () -> Unit,
    val switchSibling: (Int) -> Unit,
    val download: () -> Unit,
    val copyPath: () -> Unit,
    val reloadFile: () -> Unit
)

@Composable
private fun rememberPreviewWindowActions(
    sessionId: String,
    request: FilePreviewRequest,
    siblings: List<DeviceFileEntry>,
    editState: PreviewTextEditState,
    hasUnsavedChanges: Boolean,
    scope: kotlinx.coroutines.CoroutineScope,
    announce: (String) -> Unit,
    onRetry: () -> Unit
): PreviewWindowActions {
    val entry = request.entry
    val selectSibling: (Int) -> Unit = { delta ->
        val target = nextSibling(siblings, entry.absolutePath, delta)
        if (siblings.size > 1 && target != null) {
            val result = FilePreviewManager.select(sessionId, target)
            if (result is SelectSessionResult.AlreadyOpen) announce(uiString("file.preview.alreadyOpen"))
        }
    }
    val executeAction: (PreviewPendingAction) -> Unit = { action ->
        when (action) {
            PreviewPendingAction.Close -> FilePreviewManager.close(sessionId)
            is PreviewPendingAction.SwitchSibling -> selectSibling(action.delta)
        }
    }
    val requestAction: (PreviewPendingAction) -> Unit = { action ->
        editState.requestAction(action, hasUnsavedChanges, executeAction)
    }
    return PreviewWindowActions(
        executeAction = executeAction,
        closeWindow = { requestAction(PreviewPendingAction.Close) },
        switchSibling = { delta -> requestAction(PreviewPendingAction.SwitchSibling(delta)) },
        download = {
            scope.launch {
                val directory = NativeFileDialog.pickDirectory(title = uiString("file.saveTo")) ?: return@launch
                AdbTasks.download(request.device, listOf(entry), directory.absolutePath, request.suFlavor)
                announce(uiString("tasks.added"))
            }
        },
        copyPath = {
            ClipboardUtil.setSysClipboardText(entry.absolutePath)
            announce(uiString("file.copyPath.success"))
        },
        reloadFile = {
            editState.cancelPendingAction()
            onRetry()
        }
    )
}

private class PreviewMaximizeActions(
    private val windowHolder: Array<ComposeWindow?>,
    private val minWidthPx: Int,
    private val minHeightPx: Int,
    private val isMaximized: () -> Boolean,
    private val normalBounds: () -> Rectangle?,
    private val onUpdate: (Boolean, Rectangle?) -> Unit
) {
    fun restore() {
        val target = windowHolder[0] ?: return
        normalBounds()?.let { target.bounds = it }
        onUpdate(false, normalBounds())
    }

    fun toggle() {
        val target = windowHolder[0] ?: return
        if (isMaximized()) {
            restore()
            return
        }
        val previous = Rectangle(target.bounds)
        target.bounds = maximizedWindowBounds(target, minWidthPx, minHeightPx)
        onUpdate(true, previous)
    }
}

private fun resolveDisplayedContent(
    textContent: FilePreviewContent.Text?,
    canEditLocally: Boolean,
    draftText: String,
    fallback: FilePreviewContent
): FilePreviewContent {
    if (!canEditLocally || textContent == null) return fallback
    return textContent.copy(text = draftText, lineCount = previewLineCount(draftText))
}

private fun formatPreviewWindowTitle(fileName: String, hasUnsavedChanges: Boolean): String =
    if (hasUnsavedChanges) "$fileName $UNSAVED_INDICATOR" else fileName

private fun resolveActiveNotice(notice: String?, deviceOnline: Boolean, content: FilePreviewContent): String? {
    if (notice != null) return notice
    return if (!deviceOnline && content is FilePreviewContent.Text) uiString("file.preview.deviceOffline") else null
}

@Composable
private fun RegisterPreviewSessionGuard(
    sessionId: String,
    entry: DeviceFileEntry,
    hasUnsavedChanges: Boolean,
    editState: PreviewTextEditState,
    contentState: androidx.compose.runtime.MutableState<FilePreviewContent>,
    request: FilePreviewRequest,
    scope: kotlinx.coroutines.CoroutineScope,
    announce: (String) -> Unit,
    executeAction: (PreviewPendingAction) -> Unit
) {
    val currentEntry by rememberUpdatedState(entry)
    val currentHasUnsaved by rememberUpdatedState(hasUnsavedChanges)
    val currentEditState by rememberUpdatedState(editState)
    val currentContentState by rememberUpdatedState(contentState)
    val currentRequest by rememberUpdatedState(request)
    val currentExecuteAction by rememberUpdatedState(executeAction)
    val currentAnnounce by rememberUpdatedState(announce)
    val guard = remember(sessionId) {
        object : FilePreviewSessionGuard {
            override val fileName: String get() = currentEntry.name
            override val hasUnsavedChanges: Boolean get() = currentHasUnsaved
            override val isSaving: Boolean get() = currentEditState.isSaving
            override fun saveForExit(onResult: (Boolean) -> Unit) {
                currentEditState.saveFromDialog(
                    forceOverwrite = false,
                    request = currentRequest,
                    contentState = currentContentState,
                    scope = scope,
                    announce = currentAnnounce,
                    execute = currentExecuteAction,
                    onComplete = onResult
                )
            }
            override fun discardDraft() {
                currentEditState.discardPendingAction(currentExecuteAction)
            }
        }
    }
    DisposableEffect(sessionId, guard) {
        FilePreviewManager.registerGuard(sessionId, guard)
        onDispose { FilePreviewManager.unregisterGuard(sessionId, guard) }
    }
}

@Composable
private fun PreviewSessionEffects(
    session: FilePreviewSession,
    editState: PreviewTextEditState,
    contentState: androidx.compose.runtime.MutableState<FilePreviewContent>,
    hasUnsavedChanges: Boolean,
    retryToken: Int,
    findController: PreviewFindController,
    onClearZoom: () -> Unit,
    onRequestReload: () -> Unit,
    announce: (String) -> Unit
) {
    val request = session.request
    val entry = request.entry
    DisposableEffect(session.id, entry.absolutePath) {
        onDispose {
            contentState.value = FilePreviewContent.Loading
            onClearZoom()
        }
    }
    LaunchedEffect(session.id, entry.absolutePath, retryToken) {
        coroutineContext[kotlinx.coroutines.Job]?.let(FilePreviewManager::trackIoJob)
        contentState.value = FilePreviewContent.Loading
        val loaded = FilePreviewLoader.load(request)
        editState.onLoaded(loaded)
        contentState.value = loaded
    }
    // Check reconnect without discarding unsaved edits
    LaunchedEffect(session.deviceGeneration) {
        if (session.deviceGeneration <= 0L) return@LaunchedEffect
        if (!hasUnsavedChanges) {
            onRequestReload()
            return@LaunchedEffect
        }
        val stat = DeviceRootAccess.readRemoteFileStat(request.device, entry.absolutePath, request.suFlavor)
        if (stat?.version != null && editState.fileVersion != null && stat.version != editState.fileVersion) {
            editState.conflictDetected = true
            announce(uiString("file.preview.conflict"))
        }
    }
    LaunchedEffect(entry.absolutePath) { findController.resetIndex() }
}

private fun togglePreviewPreference(key: String, current: Boolean): Boolean {
    val next = !current
    PreferencesUtil.set(key, next)
    return next
}

private fun persistPreviewFontSize(fontSizeSp: Int): Int {
    val sanitized = sanitizePreviewFontSize(fontSizeSp)
    PreferencesUtil.set(PreferencesUtil.PREFERENCES_FILE_PREVIEW_FONT_SIZE, sanitized)
    return sanitized
}

@OptIn(ExperimentalComposeUiApi::class)
private fun previewWindowDecoration(isMaximized: Boolean): WindowDecoration {
    if (hostOs.isMacOS) return WindowDecoration.SystemDefault
    return WindowDecoration.Undecorated(resizerThickness = if (isMaximized) 0.dp else WINDOW_RESIZER_DP.dp)
}

private fun maximizedWindowBounds(window: ComposeWindow, minWidthPx: Int, minHeightPx: Int): Rectangle {
    val gc = window.graphicsConfiguration
    val screen = gc.bounds
    val insets = Toolkit.getDefaultToolkit().getScreenInsets(gc)
    return Rectangle(
        screen.x + insets.left,
        screen.y + insets.top,
        (screen.width - insets.left - insets.right).coerceAtLeast(minWidthPx),
        (screen.height - insets.top - insets.bottom).coerceAtLeast(minHeightPx)
    )
}

private fun initPreviewWindow(window: ComposeWindow, minWidthPx: Int, minHeightPx: Int, canvas: Color) {
    window.minimumSize = Dimension(minWidthPx, minHeightPx)
    WindowsTitleBarUtil.applyWindowBackground(window, canvas)
    if (!hostOs.isMacOS) return
    window.rootPane.putClientProperty("apple.awt.fullWindowContent", true)
    window.rootPane.putClientProperty("apple.awt.transparentTitleBar", true)
    window.rootPane.putClientProperty("apple.awt.windowTitleVisible", false)
}

private fun applyPreviewWindowAppearance(window: ComposeWindow, tokens: DesktopTokens, isMaximized: Boolean) {
    WindowsTitleBarUtil.applyWindowBackground(window, tokens.canvas)
    when {
        hostOs.isMacOS -> {
            window.rootPane.putClientProperty(
                "apple.awt.windowAppearance",
                if (tokens.isDark) "NSAppearanceNameDarkAqua" else "NSAppearanceNameAqua"
            )
            MacTitleBarUtil.applyUnifiedCompactToolbar(window)
        }
        hostOs.isWindows -> WindowsTitleBarUtil.apply(window, tokens, titleBarAlpha = 1f, isMaximized = isMaximized)
    }
}

private fun handlePreviewKeyEvent(
    keyEvent: KeyEvent,
    isEditableText: Boolean,
    isTextPreview: Boolean,
    isFindOpen: Boolean,
    isFindInputFocused: Boolean,
    isConfirmOpen: Boolean,
    isSaving: Boolean,
    isMaximized: Boolean,
    onCancelConfirm: () -> Unit,
    onOpenFind: () -> Unit,
    onCloseFind: () -> Unit,
    onSave: () -> Unit,
    onRestore: () -> Unit,
    onClose: () -> Unit,
    onToggleMaximize: () -> Unit,
    onSwitchSibling: (Int) -> Unit
): Boolean {
    if (keyEvent.type != KeyEventType.KeyDown) return false
    if (isPrimaryShortcut(keyEvent, Key.S)) {
        if (isEditableText && !isSaving) onSave()
        return true
    }
    if (isPrimaryShortcut(keyEvent, Key.F)) {
        if (!isTextPreview) return false
        onOpenFind()
        return true
    }
    if (isPrimaryShortcut(keyEvent, Key.W)) {
        onClose()
        return true
    }
    if (keyEvent.isCtrlPressed || keyEvent.isMetaPressed || keyEvent.isAltPressed || keyEvent.isShiftPressed) {
        return false
    }
    if (keyEvent.key == Key.Escape) {
        return handlePreviewEscape(isConfirmOpen, isFindOpen, isMaximized, onCancelConfirm, onCloseFind, onRestore, onClose)
    }
    if (isFindInputFocused || isEditableText) return false
    return handlePreviewUnmodifiedKey(keyEvent, onClose, onToggleMaximize, onSwitchSibling)
}

private fun handlePreviewEscape(
    isConfirmOpen: Boolean,
    isFindOpen: Boolean,
    isMaximized: Boolean,
    onCancelConfirm: () -> Unit,
    onCloseFind: () -> Unit,
    onRestore: () -> Unit,
    onClose: () -> Unit
): Boolean {
    when {
        isConfirmOpen -> onCancelConfirm()
        isFindOpen -> onCloseFind()
        isMaximized -> onRestore()
        else -> onClose()
    }
    return true
}

private fun handlePreviewUnmodifiedKey(
    keyEvent: KeyEvent,
    onClose: () -> Unit,
    onToggleMaximize: () -> Unit,
    onSwitchSibling: (Int) -> Unit
): Boolean = when (keyEvent.key) {
    Key.Spacebar -> { onClose(); true }
    Key.F -> { onToggleMaximize(); true }
    Key.DirectionLeft -> { onSwitchSibling(-1); true }
    Key.DirectionRight -> { onSwitchSibling(1); true }
    else -> false
}

private fun isPrimaryShortcut(keyEvent: KeyEvent, targetKey: Key): Boolean {
    if (keyEvent.key != targetKey || keyEvent.isAltPressed || keyEvent.isShiftPressed) return false
    return if (hostOs.isMacOS) keyEvent.isMetaPressed && !keyEvent.isCtrlPressed
    else keyEvent.isCtrlPressed && !keyEvent.isMetaPressed
}

@Composable
private fun WindowScope.PreviewWindowContent(
    request: FilePreviewRequest,
    entry: DeviceFileEntry,
    siblings: List<DeviceFileEntry>,
    content: FilePreviewContent,
    kind: FilePreviewKind,
    wrapText: Boolean,
    minimapExpanded: Boolean,
    fontSizeSp: Int,
    infoOpen: Boolean,
    isMaximized: Boolean,
    imageZoom: Float?,
    displayedZoom: Float,
    notice: String?,
    hasUnsavedChanges: Boolean,
    deviceOnline: Boolean,
    editState: PreviewTextEditState,
    findController: PreviewFindController,
    onSwitchSibling: (Int) -> Unit,
    onDownload: () -> Unit,
    onToggleWrap: () -> Unit,
    onToggleMinimap: () -> Unit,
    onSelectFontSize: (Int) -> Unit,
    onCopyPath: () -> Unit,
    onToggleInfo: () -> Unit,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onCloseWindow: () -> Unit,
    onImageZoomChange: (Float?) -> Unit,
    onDisplayedZoomChange: (Float) -> Unit,
    onSaveFromDialog: (Boolean) -> Unit,
    onDiscardFromDialog: () -> Unit,
    onReloadFromConflict: () -> Unit,
    onRetry: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val findFocusRequester = remember { FocusRequester() }
    val isFindVisible = findController.isOpen && content is FilePreviewContent.Text
    LaunchedEffect(findController.focusRequest, isFindVisible) {
        if (!isFindVisible) return@LaunchedEffect
        withFrameNanos { }
        runCatching { findFocusRequester.requestFocus() }
    }
    if (hostOs.isMacOS) {
        DisposableEffect(window) {
            val registration = MacTitleBarUtil.registerNonZoomableMonitor(window)
            onDispose {
                MacTitleBarUtil.clearNonZoomableRects(window)
                registration.close()
            }
        }
    }
    Column(Modifier.fillMaxSize().background(tokens.canvas)) {
        PreviewTopBar(
            entry = entry,
            siblings = siblings,
            kind = kind,
            wrapText = wrapText,
            hasUnsavedChanges = hasUnsavedChanges,
            infoOpen = infoOpen,
            isMaximized = isMaximized,
            onPrevious = { onSwitchSibling(-1) },
            onNext = { onSwitchSibling(1) },
            onDownload = onDownload,
            onToggleWrap = onToggleWrap,
            onCopyPath = onCopyPath,
            onToggleInfo = onToggleInfo,
            onMinimize = onMinimize,
            onToggleMaximize = onToggleMaximize,
            onCloseWindow = onCloseWindow
        )
        HorizontalDivider(thickness = PREVIEW_HAIRLINE_DP.dp, color = tokens.rule)
        if (isFindVisible) {
            PreviewFindBar(
                value = findController.fieldValue,
                options = findController.options,
                result = findController.result,
                activeIndex = findController.activeIndex,
                focusRequester = findFocusRequester,
                onValueChange = findController::updateValue,
                onOptionsChange = findController::updateOptions,
                onPrevious = { findController.requestJump(-1, findController.result.matches.size) },
                onNext = { findController.requestJump(1, findController.result.matches.size) },
                onClose = findController::close,
                onFocusChanged = { findController.inputFocused = it }
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    val backdropAlpha = when (content) {
                        is FilePreviewContent.Image -> 0f
                        is FilePreviewContent.Text -> PREVIEW_TEXT_BACKDROP_ALPHA
                        else -> PREVIEW_STATE_BACKDROP_ALPHA
                    }
                    if (backdropAlpha > 0f) {
                        ThemeBackdropLayer(
                            tokens = tokens,
                            placement = ThemeBackdropPlacement.Full,
                            modifier = Modifier.fillMaxSize(),
                            alphaScale = backdropAlpha
                        )
                    }
                    PreviewBody(
                        content = content,
                        entry = entry,
                        wrapText = wrapText,
                        minimapExpanded = minimapExpanded,
                        fontSizeSp = fontSizeSp,
                        imageZoom = imageZoom,
                        editable = deviceOnline,
                        editState = editState,
                        findController = findController,
                        onToggleMinimap = onToggleMinimap,
                        onImageZoomChange = onImageZoomChange,
                        onDisplayedZoomChange = onDisplayedZoomChange,
                        onRetry = onRetry,
                        onDownload = onDownload
                    )
                    notice?.let { message ->
                        PreviewNotice(
                            message = message,
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = PREVIEW_CONTENT_PADDING_DP.dp)
                        )
                    }
                }
                if (infoOpen) {
                    VerticalDivider(thickness = PREVIEW_HAIRLINE_DP.dp, color = tokens.rule)
                    PreviewInfoDrawer(
                        device = request.device,
                        entry = entry,
                        suFlavor = request.suFlavor,
                        refreshKey = editState.saveRevision
                    )
                }
            }
        }
        HorizontalDivider(thickness = PREVIEW_HAIRLINE_DP.dp, color = tokens.rule)
        PreviewStatusBar(
            entry = entry,
            content = content,
            displayedZoom = displayedZoom,
            fontSizeSp = fontSizeSp,
            onSelectFontSize = onSelectFontSize
        )
    }
    if (editState.pendingAction != null) {
        PreviewUnsavedChangesDialog(
            fileName = entry.name,
            isSaving = editState.isSaving,
            error = editState.saveError,
            conflict = editState.conflictDetected,
            onSave = { onSaveFromDialog(false) },
            onOverwrite = { onSaveFromDialog(true) },
            onReload = onReloadFromConflict,
            onDiscard = onDiscardFromDialog,
            onCancel = editState::cancelPendingAction
        )
    }
}

/**
 * 预览窗口顶栏，包含文件名、未保存标记、同目录切换与操作按钮（非 macOS 额外提供最小化与关闭按钮）
 *
 * @param entry 当前文件条目
 * @param siblings 同目录非目录文件列表
 * @param kind 预览类型
 * @param wrapText 是否开启自动换行
 * @param hasUnsavedChanges 是否存在未保存修改
 * @param infoOpen 是否展开右侧文件信息栏
 * @param isMaximized 是否已拉伸到屏幕可用最大区域
 * @param onPrevious 切换上一文件
 * @param onNext 切换下一文件
 * @param onDownload 下载当前文件
 * @param onToggleWrap 切换自动换行
 * @param onCopyPath 复制设备路径
 * @param onToggleInfo 切换信息侧栏
 * @param onMinimize 最小化窗口
 * @param onToggleMaximize 切换最大化
 * @param onCloseWindow 关闭窗口
 */
@Composable
private fun WindowScope.PreviewTopBar(
    entry: DeviceFileEntry,
    siblings: List<DeviceFileEntry>,
    kind: FilePreviewKind,
    wrapText: Boolean,
    hasUnsavedChanges: Boolean,
    infoOpen: Boolean,
    isMaximized: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onDownload: () -> Unit,
    onToggleWrap: () -> Unit,
    onCopyPath: () -> Unit,
    onToggleInfo: () -> Unit,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onCloseWindow: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val density = LocalDensity.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(TOP_BAR_HEIGHT_DP.dp)
            .background(tokens.chrome)
            .padding(end = TOP_BAR_SIDE_PADDING_DP.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        WindowDraggableArea(modifier = Modifier.weight(1f).fillMaxHeight()) {
            PreviewTitleSection(entry, hasUnsavedChanges, Modifier.fillMaxSize())
        }
        Spacer(Modifier.width(PREVIEW_STANDARD_GAP_DP.dp))
        PreviewSiblingSwitcher(
            siblings = siblings,
            currentPath = entry.absolutePath,
            onPrevious = onPrevious,
            onNext = onNext,
            modifier = Modifier.nonZoomableWindowRect(window, NON_ZOOMABLE_SIBLING_KEY, density)
        )
        Spacer(Modifier.width(PREVIEW_STANDARD_GAP_DP.dp))
        Box(Modifier.width(PREVIEW_HAIRLINE_DP.dp).height(TOP_BAR_DIVIDER_HEIGHT_DP.dp).background(tokens.rule))
        Spacer(Modifier.width(PREVIEW_STANDARD_GAP_DP.dp))
        PreviewTopBarActions(
            kind = kind,
            wrapText = wrapText,
            infoOpen = infoOpen,
            isMaximized = isMaximized,
            onDownload = onDownload,
            onToggleWrap = onToggleWrap,
            onCopyPath = onCopyPath,
            onToggleInfo = onToggleInfo,
            onMinimize = onMinimize,
            onToggleMaximize = onToggleMaximize,
            onCloseWindow = onCloseWindow,
            modifier = Modifier.nonZoomableWindowRect(window, NON_ZOOMABLE_ACTIONS_KEY, density)
        )
    }
}

private fun Modifier.nonZoomableWindowRect(window: Window, key: String, density: Density): Modifier {
    if (!hostOs.isMacOS) return this
    return onGloballyPositioned { coordinates ->
        val bounds = coordinates.boundsInRoot()
        MacTitleBarUtil.updateNonZoomableRect(
            window = window,
            key = key,
            xPt = bounds.left / density.density,
            yFromTopPt = bounds.top / density.density,
            widthPt = bounds.width / density.density,
            heightPt = bounds.height / density.density
        )
    }
}

@Composable
private fun PreviewTitleSection(entry: DeviceFileEntry, hasUnsavedChanges: Boolean, modifier: Modifier) {
    val tokens = LocalDesktopTokens.current
    val (iconVector, iconTint) = fileSemanticIcon(entry, tokens)
    val iconBackground = iconTint.copy(alpha = if (tokens.isDark) BADGE_ALPHA_DARK else BADGE_ALPHA_LIGHT)
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(if (hostOs.isMacOS) MAC_TRAFFIC_LIGHT_INSET_DP.dp else TOP_BAR_SIDE_PADDING_DP.dp))
        Box(Modifier.width(PREVIEW_HAIRLINE_DP.dp).height(TOP_BAR_DIVIDER_HEIGHT_DP.dp).background(tokens.rule))
        Spacer(Modifier.width(PREVIEW_COMPACT_GAP_DP.dp))
        Box(
            modifier = Modifier
                .size(FILE_ICON_BADGE_SIZE_DP.dp)
                .clip(RoundedCornerShape(tokens.controlRadius))
                .background(iconBackground),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = iconVector,
                contentDescription = uiString(fileKindKey(entry.type)),
                tint = iconTint,
                modifier = Modifier.size(PREVIEW_ICON_SIZE_DP.dp)
            )
        }
        Spacer(Modifier.width(PREVIEW_STANDARD_GAP_DP.dp))
        Text(
            text = entry.name,
            modifier = Modifier.weight(1f, fill = false),
            fontSize = TOP_BAR_TITLE_FONT_SIZE_SP.sp,
            fontWeight = FontWeight.Bold,
            color = tokens.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (hasUnsavedChanges) {
            Spacer(Modifier.width(PREVIEW_TIGHT_GAP_DP.dp))
            Text(
                text = UNSAVED_INDICATOR,
                color = tokens.accent,
                fontSize = UNSAVED_DOT_FONT_SIZE_SP.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PreviewTopBarActions(
    kind: FilePreviewKind,
    wrapText: Boolean,
    infoOpen: Boolean,
    isMaximized: Boolean,
    onDownload: () -> Unit,
    onToggleWrap: () -> Unit,
    onCopyPath: () -> Unit,
    onToggleInfo: () -> Unit,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onCloseWindow: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        PreviewPrimaryButton(uiString("file.preview.download"), Icons.Outlined.Download, onDownload)
        Spacer(Modifier.width(PREVIEW_TIGHT_GAP_DP.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PREVIEW_TIGHT_GAP_DP.dp)
        ) {
            if (kind == FilePreviewKind.Text) {
                PreviewIconButton(
                    icon = Icons.AutoMirrored.Outlined.WrapText,
                    tooltip = uiString("file.preview.wrap"),
                    selected = wrapText,
                    onClick = onToggleWrap
                )
            }
            PreviewIconButton(Icons.Outlined.ContentCopy, uiString("file.copyPath"), onCopyPath)
            PreviewIconButton(Icons.Outlined.Info, uiString("file.preview.info"), onToggleInfo, selected = infoOpen)
        }
        Spacer(Modifier.width(PREVIEW_COMPACT_GAP_DP.dp))
        PreviewOutlineButton(
            label = uiString(if (isMaximized) "file.preview.restore" else "file.preview.maximize"),
            icon = if (isMaximized) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
            onClick = onToggleMaximize
        )
        if (!hostOs.isMacOS) {
            Spacer(Modifier.width(PREVIEW_TIGHT_GAP_DP.dp))
            PreviewIconButton(Icons.Outlined.Minimize, uiString("file.preview.minimize"), onMinimize)
            PreviewIconButton(Icons.Outlined.Close, uiString("file.preview.close"), onCloseWindow)
        }
    }
}

@Composable
private fun PreviewSiblingSwitcher(
    siblings: List<DeviceFileEntry>,
    currentPath: String,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDesktopTokens.current
    val count = siblings.size.coerceAtLeast(1)
    val index = resolveSiblingIndex(siblings, currentPath).coerceAtLeast(0) + 1
    val enabled = siblings.size > 1
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(tokens.controlRadius),
        color = tokens.controlFill,
        border = BorderStroke(PREVIEW_HAIRLINE_DP.dp, tokens.rule)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PreviewIconButton(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, uiString("file.preview.prev"), onPrevious, enabled = enabled)
            Box(Modifier.width(PREVIEW_HAIRLINE_DP.dp).height(PREVIEW_DIVIDER_SHORT_DP.dp).background(tokens.rule))
            Text(
                text = "$index/$count",
                modifier = Modifier.padding(horizontal = PREVIEW_COMPACT_GAP_DP.dp),
                color = tokens.ink,
                fontFamily = FontFamily.Monospace,
                fontSize = PREVIEW_SMALL_FONT_SIZE_SP.sp,
                maxLines = 1
            )
            Box(Modifier.width(PREVIEW_HAIRLINE_DP.dp).height(PREVIEW_DIVIDER_SHORT_DP.dp).background(tokens.rule))
            PreviewIconButton(Icons.AutoMirrored.Outlined.KeyboardArrowRight, uiString("file.preview.next"), onNext, enabled = enabled)
        }
    }
}

@Composable
internal fun PreviewPrimaryButton(
    label: String,
    icon: ImageVector?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDesktopTokens.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(tokens.controlRadius)
    Surface(
        modifier = modifier
            .height(BUTTON_HEIGHT_DP.dp)
            .clip(shape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        shape = shape,
        color = if (hovered) tokens.accent.copy(alpha = PREVIEW_FLOATING_ALPHA) else tokens.accent,
        contentColor = tokens.onAccent
    ) {
        Row(
            modifier = Modifier.padding(horizontal = PREVIEW_STANDARD_GAP_DP.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PREVIEW_COMPACT_GAP_DP.dp)
        ) {
            if (icon != null) Icon(icon, null, modifier = Modifier.size(PREVIEW_SMALL_ICON_SIZE_DP.dp))
            Text(label, fontSize = PREVIEW_SMALL_FONT_SIZE_SP.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

@Composable
internal fun PreviewOutlineButton(
    label: String,
    icon: ImageVector?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDesktopTokens.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val shape = RoundedCornerShape(tokens.controlRadius)
    Surface(
        modifier = modifier
            .height(BUTTON_HEIGHT_DP.dp)
            .clip(shape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        shape = shape,
        color = if (hovered) tokens.accentSoft else tokens.controlFill,
        contentColor = tokens.ink,
        border = BorderStroke(PREVIEW_HAIRLINE_DP.dp, tokens.rule)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = PREVIEW_STANDARD_GAP_DP.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PREVIEW_COMPACT_GAP_DP.dp)
        ) {
            if (icon != null) Icon(icon, null, modifier = Modifier.size(PREVIEW_SMALL_ICON_SIZE_DP.dp))
            Text(label, fontSize = PREVIEW_SMALL_FONT_SIZE_SP.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

@Composable
internal fun PreviewIconButton(
    icon: ImageVector,
    tooltip: String,
    onClick: () -> Unit,
    selected: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDesktopTokens.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val background = when {
        selected -> Modifier.background(tokens.accentSoft)
        hovered && enabled -> Modifier.background(tokens.controlFill)
        else -> Modifier
    }
    val tint = when {
        !enabled -> tokens.muted.copy(alpha = DISABLED_ALPHA)
        selected -> tokens.accent
        else -> tokens.muted
    }
    val clickModifier = if (enabled) {
        Modifier.pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    } else Modifier
    DesktopTooltip(tooltip) {
        Box(
            modifier = modifier
                .size(PREVIEW_ICON_BUTTON_SIZE_DP.dp)
                .clip(RoundedCornerShape(tokens.controlRadius))
                .then(background)
                .hoverable(interaction)
                .then(clickModifier),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = tooltip, tint = tint, modifier = Modifier.size(PREVIEW_ICON_SIZE_DP.dp))
        }
    }
}

@Composable
internal fun PreviewBadge(text: String) {
    val tokens = LocalDesktopTokens.current
    Surface(
        shape = RoundedCornerShape(tokens.controlRadius),
        color = tokens.controlFill,
        border = BorderStroke(PREVIEW_HAIRLINE_DP.dp, tokens.rule)
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = PREVIEW_COMPACT_GAP_DP.dp, vertical = 2.dp),
            color = tokens.muted,
            fontFamily = FontFamily.Monospace,
            fontSize = TINY_FONT_SIZE_SP.sp,
            maxLines = 1
        )
    }
}

/**
 * 根据预览内容类型分发正文渲染
 *
 * @param content 当前预览内容
 * @param entry 当前文件条目
 * @param wrapText 是否开启自动换行
 * @param minimapExpanded 是否展开缩略图
 * @param fontSizeSp 当前字号
 * @param imageZoom 用户指定的图片缩放比例
 * @param editable 当前设备连接是否支持编辑保存
 * @param editState 文本编辑状态
 * @param findController 搜索控制器
 * @param onToggleMinimap 切换缩略图展开状态
 * @param onImageZoomChange 更新图片缩放比例
 * @param onDisplayedZoomChange 更新图片实际显示比例
 * @param onRetry 重试加载
 * @param onDownload 下载文件
 */
@Composable
private fun PreviewBody(
    content: FilePreviewContent,
    entry: DeviceFileEntry,
    wrapText: Boolean,
    minimapExpanded: Boolean,
    fontSizeSp: Int,
    imageZoom: Float?,
    editable: Boolean,
    editState: PreviewTextEditState,
    findController: PreviewFindController,
    onToggleMinimap: () -> Unit,
    onImageZoomChange: (Float?) -> Unit,
    onDisplayedZoomChange: (Float) -> Unit,
    onRetry: () -> Unit,
    onDownload: () -> Unit
) {
    when (content) {
        FilePreviewContent.Loading -> PreviewLoadingCard()
        is FilePreviewContent.Text -> key(entry.absolutePath) {
            PreviewTextBody(
                content = content,
                fileName = entry.name,
                wrapText = wrapText,
                minimapExpanded = minimapExpanded,
                fontSizeSp = fontSizeSp,
                editable = editable && !content.truncated,
                editState = editState,
                findController = findController,
                onToggleMinimap = onToggleMinimap
            )
        }
        is FilePreviewContent.Image -> PreviewImageBody(content, entry, imageZoom, onImageZoomChange, onDisplayedZoomChange)
        is FilePreviewContent.Apk -> PreviewApkBody(content, onDownload)
        is FilePreviewContent.Unsupported -> PreviewMessageCard(
            icon = Icons.AutoMirrored.Outlined.InsertDriveFile,
            tint = LocalDesktopTokens.current.statusWarn,
            message = uiString(content.reasonKey),
            detail = content.fileSizeBytes?.let(::fileSize),
            primaryLabel = uiString("file.preview.download"),
            primaryIcon = Icons.Outlined.Download,
            onPrimary = onDownload
        )
        is FilePreviewContent.Error -> {
            val localizedError = if (content.message.isBlank()) {
                uiString("file.preview.failed.unknown")
            } else {
                uiString("file.preview.failed", content.message)
            }
            PreviewMessageCard(
                icon = Icons.Outlined.ErrorOutline,
                tint = LocalDesktopTokens.current.statusDanger,
                message = localizedError,
                detail = null,
                primaryLabel = uiString("file.preview.retry"),
                primaryIcon = null,
                onPrimary = onRetry,
                secondaryLabel = uiString("file.preview.download"),
                onSecondary = onDownload
            )
        }
    }
}

@Composable
private fun PreviewLoadingCard() {
    val tokens = LocalDesktopTokens.current
    Box(Modifier.fillMaxSize().background(tokens.canvas), contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(tokens.surfaceRadius),
            color = tokens.card,
            border = BorderStroke(PREVIEW_HAIRLINE_DP.dp, tokens.rule)
        ) {
            Column(
                modifier = Modifier.padding(CARD_PADDING_DP.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(PREVIEW_CONTENT_PADDING_DP.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(PROGRESS_SIZE_DP.dp),
                    color = tokens.accent,
                    trackColor = tokens.rule,
                    strokeWidth = PROGRESS_STROKE_DP.dp
                )
                Text(uiString("file.preview.loading"), color = tokens.muted, fontSize = PREVIEW_BODY_FONT_SIZE_SP.sp)
            }
        }
    }
}

@Composable
private fun PreviewMessageCard(
    icon: ImageVector,
    tint: Color,
    message: String,
    detail: String?,
    primaryLabel: String,
    primaryIcon: ImageVector?,
    onPrimary: () -> Unit,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null
) {
    val tokens = LocalDesktopTokens.current
    Box(Modifier.fillMaxSize().background(tokens.canvas).padding(CARD_PADDING_DP.dp), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.widthIn(max = CARD_MAX_WIDTH_DP.dp),
            shape = RoundedCornerShape(tokens.surfaceRadius),
            color = tokens.card,
            border = BorderStroke(PREVIEW_HAIRLINE_DP.dp, tokens.rule)
        ) {
            Column(
                modifier = Modifier.padding(CARD_PADDING_DP.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(PREVIEW_CONTENT_PADDING_DP.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(CARD_ICON_BADGE_SIZE_DP.dp)
                        .clip(RoundedCornerShape(tokens.controlRadius))
                        .background(tint.copy(alpha = if (tokens.isDark) BADGE_ALPHA_DARK else BADGE_ALPHA_LIGHT)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, null, tint = tint, modifier = Modifier.size(CARD_ICON_SIZE_DP.dp))
                }
                Text(message, color = tokens.ink, fontSize = TITLE_FONT_SIZE_SP.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
                if (!detail.isNullOrBlank()) {
                    Text(detail, color = tokens.muted, fontFamily = FontFamily.Monospace, fontSize = PREVIEW_SMALL_FONT_SIZE_SP.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(PREVIEW_STANDARD_GAP_DP.dp)) {
                    if (secondaryLabel != null && onSecondary != null) {
                        PreviewOutlineButton(secondaryLabel, Icons.Outlined.Download, onSecondary)
                    }
                    PreviewPrimaryButton(primaryLabel, primaryIcon, onPrimary)
                }
            }
        }
    }
}

@Composable
private fun PreviewApkBody(content: FilePreviewContent.Apk, onDownload: () -> Unit) {
    val tokens = LocalDesktopTokens.current
    val metadata = content.metadata
    Box(Modifier.fillMaxSize().background(tokens.canvas).padding(PREVIEW_CONTENT_PADDING_DP.dp), contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.fillMaxWidth().widthIn(max = CARD_MAX_WIDTH_DP.dp),
            shape = RoundedCornerShape(tokens.surfaceRadius),
            color = tokens.card,
            border = BorderStroke(PREVIEW_HAIRLINE_DP.dp, tokens.rule)
        ) {
            Column(
                modifier = Modifier.padding(CARD_PADDING_DP.dp),
                verticalArrangement = Arrangement.spacedBy(PREVIEW_CONTENT_PADDING_DP.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(PREVIEW_STANDARD_GAP_DP.dp)
                ) {
                    val iconTint = tokens.fileIcons.apk
                    Box(
                        modifier = Modifier
                            .size(FILE_ICON_BADGE_SIZE_DP.dp)
                            .clip(RoundedCornerShape(tokens.controlRadius))
                            .background(iconTint.copy(alpha = if (tokens.isDark) BADGE_ALPHA_DARK else BADGE_ALPHA_LIGHT)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Android, null, tint = iconTint, modifier = Modifier.size(PREVIEW_ICON_SIZE_DP.dp))
                    }
                    Text(uiString("file.apkMetadata"), color = tokens.ink, fontSize = TITLE_FONT_SIZE_SP.sp, fontWeight = FontWeight.SemiBold)
                }
                if (metadata == null) {
                    Text(uiString("file.apkMetadataUnavailable"), color = tokens.muted, fontSize = PREVIEW_BODY_FONT_SIZE_SP.sp)
                } else {
                    PreviewInfoField(uiString("file.apkLabel"), metadata.label.orEmpty())
                    PreviewInfoField(uiString("app.packageName"), metadata.packageName)
                    PreviewInfoField(
                        uiString("file.apkVersion"),
                        listOfNotNull(metadata.versionName, metadata.versionCode?.toString()).joinToString(SIZE_SEPARATOR)
                    )
                    PreviewInfoField(uiString("app.sdkRange"), "${metadata.minSdk ?: "—"} / ${metadata.targetSdk ?: "—"}")
                }
                HorizontalDivider(thickness = PREVIEW_HAIRLINE_DP.dp, color = tokens.rule)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = content.fileSizeBytes?.let(::fileSize) ?: "—",
                        modifier = Modifier.weight(1f),
                        color = tokens.muted,
                        fontFamily = FontFamily.Monospace,
                        fontSize = PREVIEW_SMALL_FONT_SIZE_SP.sp
                    )
                    PreviewPrimaryButton(uiString("file.preview.download"), Icons.Outlined.Download, onDownload)
                }
            }
        }
    }
}

@Composable
private fun PreviewInfoDrawer(
    device: com.android.ddmlib.IDevice,
    entry: DeviceFileEntry,
    suFlavor: SuFlavor?,
    refreshKey: Int
) {
    val tokens = LocalDesktopTokens.current
    var metadata by remember(device, entry.absolutePath, suFlavor, refreshKey) {
        mutableStateOf<DeviceFileMetadata?>(null)
    }
    LaunchedEffect(device, entry.absolutePath, suFlavor, refreshKey) {
        metadata = null
        metadata = DeviceRootAccess.fileMetadata(device, entry.absolutePath, suFlavor)
    }
    val scrollState = rememberScrollState()
    val scrollbarStyle = remember(tokens) { previewScrollbarStyle(tokens) }
    val permissions = listOfNotNull(entry.permissions, metadata?.mode)
        .filter(String::isNotBlank)
        .distinct()
        .joinToString(SIZE_SEPARATOR)
    Box(Modifier.width(INFO_DRAWER_WIDTH_DP.dp).fillMaxHeight().background(tokens.panel)) {
        ThemeBackdropLayer(
            tokens = tokens,
            placement = ThemeBackdropPlacement.Right,
            modifier = Modifier.fillMaxSize(),
            alphaScale = PREVIEW_DRAWER_BACKDROP_ALPHA
        )
        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().height(TOP_BAR_HEIGHT_DP.dp).padding(horizontal = CARD_PADDING_DP.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(uiString("file.preview.info"), color = tokens.ink, fontSize = PREVIEW_BODY_FONT_SIZE_SP.sp, fontWeight = FontWeight.SemiBold)
            }
            HorizontalDivider(thickness = PREVIEW_HAIRLINE_DP.dp, color = tokens.rule)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(scrollState).padding(CARD_PADDING_DP.dp),
                    verticalArrangement = Arrangement.spacedBy(PREVIEW_CONTENT_PADDING_DP.dp)
                ) {
                    PreviewInfoField(uiString("file.path"), entry.absolutePath)
                    PreviewInfoField(uiString("file.column.size"), (metadata?.size ?: entry.size.toLongOrNull())?.let(::fileSize).orEmpty())
                    PreviewInfoField(uiString("file.permissions"), permissions)
                    PreviewInfoField(uiString("file.column.modified"), metadata?.modifiedAt ?: "${entry.date} ${entry.time}".trim())
                    if (metadata != null) {
                        HorizontalDivider(thickness = PREVIEW_HAIRLINE_DP.dp, color = tokens.rule)
                        Text(uiString("file.metadata"), color = tokens.muted, fontSize = PREVIEW_SMALL_FONT_SIZE_SP.sp, fontWeight = FontWeight.SemiBold)
                        PreviewInfoField(uiString("file.owner"), metadata?.owner.orEmpty())
                        PreviewInfoField(uiString("file.group"), metadata?.group.orEmpty())
                    }
                }
                VerticalScrollbar(
                    adapter = rememberScrollbarAdapter(scrollState),
                    modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = PREVIEW_STANDARD_GAP_DP.dp),
                    style = scrollbarStyle
                )
            }
        }
    }
}

@Composable
private fun PreviewInfoField(label: String, value: String) {
    val tokens = LocalDesktopTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(PREVIEW_TIGHT_GAP_DP.dp)) {
        Text(label, color = tokens.muted, fontSize = TINY_FONT_SIZE_SP.sp, fontWeight = FontWeight.Medium)
        SelectionContainer {
            Text(value.ifBlank { "—" }, color = tokens.ink, fontSize = PREVIEW_SMALL_FONT_SIZE_SP.sp)
        }
    }
}

@Composable
private fun PreviewStatusBar(
    entry: DeviceFileEntry,
    content: FilePreviewContent,
    displayedZoom: Float,
    fontSizeSp: Int,
    onSelectFontSize: (Int) -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val summary = previewStatusText(entry, content, displayedZoom)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(STATUS_BAR_HEIGHT_DP.dp)
            .background(tokens.panel)
            .padding(horizontal = PREVIEW_CONTENT_PADDING_DP.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(STATUS_DOT_SIZE_DP.dp).clip(CircleShape).background(tokens.statusOnline))
        Spacer(Modifier.width(PREVIEW_COMPACT_GAP_DP.dp))
        Text(
            text = entry.absolutePath,
            modifier = Modifier.weight(1f),
            color = tokens.muted,
            fontFamily = FontFamily.Monospace,
            fontSize = TINY_FONT_SIZE_SP.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (summary.isNotEmpty()) {
            Spacer(Modifier.width(PREVIEW_CONTENT_PADDING_DP.dp))
            Text(summary, color = tokens.muted, fontFamily = FontFamily.Monospace, fontSize = TINY_FONT_SIZE_SP.sp, maxLines = 1)
        }
        if (content is FilePreviewContent.Text) {
            Spacer(Modifier.width(PREVIEW_COMPACT_GAP_DP.dp))
            PreviewFontSizeMenu(fontSizeSp, onSelectFontSize)
        }
    }
}

@Composable
private fun PreviewFontSizeMenu(fontSizeSp: Int, onSelect: (Int) -> Unit) {
    val tokens = LocalDesktopTokens.current
    var expanded by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(tokens.controlRadius)
    DesktopTooltip(uiString("file.preview.fontSize")) {
        Box {
            PreviewFontSizeTrigger(fontSizeSp, expanded, shape) { expanded = !expanded }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.width(FONT_SIZE_MENU_WIDTH_DP.dp),
                shape = shape,
                containerColor = tokens.card,
                shadowElevation = PREVIEW_FLOATING_SHADOW_DP.dp,
                border = BorderStroke(PREVIEW_HAIRLINE_DP.dp, tokens.rule)
            ) {
                PREVIEW_FONT_SIZE_OPTIONS.forEach { option ->
                    PreviewFontSizeMenuItem(option, option == fontSizeSp) {
                        expanded = false
                        onSelect(option)
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewFontSizeTrigger(
    fontSizeSp: Int,
    expanded: Boolean,
    shape: RoundedCornerShape,
    onClick: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Surface(
        modifier = Modifier
            .height(FONT_SIZE_BUTTON_HEIGHT_DP.dp)
            .clip(shape)
            .hoverable(interaction)
            .pointerHoverIcon(PointerIcon.Hand)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        shape = shape,
        color = if (hovered || expanded) tokens.accentSoft else tokens.controlFill,
        contentColor = tokens.ink,
        border = BorderStroke(PREVIEW_HAIRLINE_DP.dp, tokens.rule)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = PREVIEW_COMPACT_GAP_DP.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(PREVIEW_TIGHT_GAP_DP.dp)
        ) {
            Text(
                text = uiString("file.preview.fontSize.option", fontSizeSp),
                fontFamily = FontFamily.Monospace,
                fontSize = PREVIEW_SMALL_FONT_SIZE_SP.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = tokens.muted,
                modifier = Modifier.size(PREVIEW_SMALL_ICON_SIZE_DP.dp)
            )
        }
    }
}

@Composable
private fun PreviewFontSizeMenuItem(option: Int, selected: Boolean, onClick: () -> Unit) {
    val tokens = LocalDesktopTokens.current
    val textColor = if (selected) tokens.accent else tokens.ink
    DropdownMenuItem(
        text = {
            Text(
                text = uiString("file.preview.fontSize.option", option),
                color = textColor,
                fontFamily = FontFamily.Monospace,
                fontSize = PREVIEW_SMALL_FONT_SIZE_SP.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1
            )
        },
        onClick = onClick,
        modifier = Modifier.background(if (selected) tokens.accentSoft else tokens.card),
        colors = MenuDefaults.itemColors(textColor = textColor)
    )
}

@Composable
private fun PreviewUnsavedChangesDialog(
    fileName: String,
    isSaving: Boolean,
    error: String?,
    conflict: Boolean,
    onSave: () -> Unit,
    onOverwrite: () -> Unit,
    onReload: () -> Unit,
    onDiscard: () -> Unit,
    onCancel: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val cancelAction: () -> Unit = if (isSaving) ({}) else onCancel
    val discardAction: () -> Unit = if (isSaving) ({}) else onDiscard
    val saveAction: () -> Unit = if (isSaving) ({}) else if (conflict) onOverwrite else onSave
    val saveLabel = uiString(
        when {
            isSaving -> "file.preview.saving"
            conflict -> "file.preview.overwrite"
            else -> "file.preview.save"
        }
    )
    Dialog(onDismissRequest = cancelAction) {
        Surface(
            modifier = Modifier.width(UNSAVED_DIALOG_WIDTH_DP.dp),
            shape = RoundedCornerShape(tokens.surfaceRadius),
            color = tokens.card,
            border = BorderStroke(PREVIEW_HAIRLINE_DP.dp, tokens.rule),
            shadowElevation = PREVIEW_FLOATING_SHADOW_DP.dp
        ) {
            Column(
                modifier = Modifier.padding(CARD_PADDING_DP.dp),
                verticalArrangement = Arrangement.spacedBy(PREVIEW_CONTENT_PADDING_DP.dp)
            ) {
                Text(uiString("file.preview.unsaved.title"), color = tokens.ink, fontSize = TITLE_FONT_SIZE_SP.sp, fontWeight = FontWeight.SemiBold)
                Text(uiString("file.preview.unsaved.message", fileName), color = tokens.muted, fontSize = PREVIEW_BODY_FONT_SIZE_SP.sp)
                error?.let { Text(it, color = tokens.statusDanger, fontSize = PREVIEW_SMALL_FONT_SIZE_SP.sp) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PreviewOutlineButton(uiString("button.cancel"), null, cancelAction)
                    Spacer(Modifier.width(PREVIEW_STANDARD_GAP_DP.dp))
                    if (conflict && !isSaving) {
                        PreviewOutlineButton(uiString("file.preview.reload"), null, onReload)
                        Spacer(Modifier.width(PREVIEW_STANDARD_GAP_DP.dp))
                    }
                    PreviewOutlineButton(uiString("file.preview.discard"), null, discardAction)
                    Spacer(Modifier.width(PREVIEW_STANDARD_GAP_DP.dp))
                    PreviewPrimaryButton(saveLabel, null, saveAction)
                }
            }
        }
    }
}

@Composable
private fun PreviewExitConfirmDialog(
    state: PreviewExitPromptState,
    onSaveAll: () -> Unit,
    onDiscardAll: () -> Unit,
    onCancel: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val cancelAction: () -> Unit = if (state.isSaving) ({}) else onCancel
    val discardAction: () -> Unit = if (state.isSaving) ({}) else onDiscardAll
    val saveAction: () -> Unit = if (state.isSaving) ({}) else onSaveAll
    Dialog(onDismissRequest = cancelAction) {
        Surface(
            modifier = Modifier.width(UNSAVED_DIALOG_WIDTH_DP.dp),
            shape = RoundedCornerShape(tokens.surfaceRadius),
            color = tokens.card,
            border = BorderStroke(PREVIEW_HAIRLINE_DP.dp, tokens.rule),
            shadowElevation = PREVIEW_FLOATING_SHADOW_DP.dp
        ) {
            Column(
                modifier = Modifier.padding(CARD_PADDING_DP.dp),
                verticalArrangement = Arrangement.spacedBy(PREVIEW_CONTENT_PADDING_DP.dp)
            ) {
                Text(uiString("file.preview.exit.title"), color = tokens.ink, fontSize = TITLE_FONT_SIZE_SP.sp, fontWeight = FontWeight.SemiBold)
                Text(uiString("file.preview.exit.message", state.dirtyCount), color = tokens.muted, fontSize = PREVIEW_BODY_FONT_SIZE_SP.sp)
                state.errorMessage?.let { Text(it, color = tokens.statusDanger, fontSize = PREVIEW_SMALL_FONT_SIZE_SP.sp) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PreviewOutlineButton(uiString("button.cancel"), null, cancelAction)
                    Spacer(Modifier.width(PREVIEW_STANDARD_GAP_DP.dp))
                    PreviewOutlineButton(uiString("file.preview.exit.discardAll"), null, discardAction)
                    Spacer(Modifier.width(PREVIEW_STANDARD_GAP_DP.dp))
                    PreviewPrimaryButton(
                        label = uiString(if (state.isSaving) "file.preview.saving" else "file.preview.exit.saveAll"),
                        icon = null,
                        onClick = saveAction
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewNotice(message: String, modifier: Modifier = Modifier) {
    val tokens = LocalDesktopTokens.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(tokens.controlRadius),
        color = tokens.card.copy(alpha = PREVIEW_FLOATING_ALPHA),
        border = BorderStroke(PREVIEW_HAIRLINE_DP.dp, tokens.rule),
        shadowElevation = PREVIEW_FLOATING_SHADOW_DP.dp
    ) {
        Text(
            text = message,
            modifier = Modifier.padding(horizontal = PREVIEW_CONTENT_PADDING_DP.dp, vertical = PREVIEW_COMPACT_GAP_DP.dp),
            color = tokens.ink,
            fontSize = PREVIEW_SMALL_FONT_SIZE_SP.sp
        )
    }
}

private fun previewStatusText(entry: DeviceFileEntry, content: FilePreviewContent, displayedZoom: Float): String = when (content) {
    is FilePreviewContent.Text -> formatTextFooterSummary(content.charsetName, content.lineCount)
    is FilePreviewContent.Image -> DIMENSION_ZOOM_FORMAT.format(
        content.width,
        content.height,
        (displayedZoom * PREVIEW_PERCENT_SCALE).roundToInt()
    )
    else -> previewByteCount(entry, content)?.let(::fileSize).orEmpty()
}

private fun previewByteCount(entry: DeviceFileEntry, content: FilePreviewContent): Long? = when (content) {
    is FilePreviewContent.Image -> content.byteCount
    is FilePreviewContent.Text -> content.byteCount
    is FilePreviewContent.Apk -> content.fileSizeBytes
    is FilePreviewContent.Unsupported -> content.fileSizeBytes ?: entry.size.toLongOrNull()
    FilePreviewContent.Loading -> entry.size.toLongOrNull()
    is FilePreviewContent.Error -> entry.size.toLongOrNull()
}

internal fun previewScrollbarStyle(tokens: DesktopTokens): ScrollbarStyle = ScrollbarStyle(
    minimalHeight = SCROLLBAR_MIN_HEIGHT_DP.dp,
    thickness = PREVIEW_SCROLLBAR_THICKNESS_DP.dp,
    shape = RoundedCornerShape(tokens.controlRadius),
    hoverDurationMillis = SCROLLBAR_FADE_MS,
    unhoverColor = tokens.muted.copy(alpha = SCROLLBAR_UNHOVERED_ALPHA),
    hoverColor = tokens.muted.copy(alpha = SCROLLBAR_HOVERED_ALPHA)
)
