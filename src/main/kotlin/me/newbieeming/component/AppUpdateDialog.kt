package me.newbieeming.component

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.newbieeming.Config
import me.newbieeming.module.*
import me.newbieeming.theme.DesktopTokens
import me.newbieeming.theme.LocalDesktopTokens
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SKIPPED_UPDATE_VERSION
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.roundToInt
import kotlin.system.exitProcess

internal val LocalExitApplication = staticCompositionLocalOf<() -> Unit> { { exitProcess(0) } }

internal enum class ReleaseNoteItemKind { Bullet, SubBullet, Paragraph }
internal data class ReleaseNoteItem(val kind: ReleaseNoteItemKind, val text: String)
internal data class ReleaseNoteSection(val heading: String?, val items: List<ReleaseNoteItem>) {
    val topLevelCount: Int get() = items.count { it.kind == ReleaseNoteItemKind.Bullet }
}

private val headingRegex = Regex("""^#{1,6}\s+(.+?)\s*#*$""")
private val bulletRegex = Regex("""^(\s*)[-*•]\s+(.+)$""")
private val inlineTokenRegex = Regex("""`([^`]+)`|\*\*([^*]+)\*\*|\[([^\]]+)]\(([^)]+)\)""")

internal fun parseReleaseNotes(raw: String): List<ReleaseNoteSection> {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return emptyList()
    val sections = mutableListOf<ReleaseNoteSection>()
    var heading: String? = null
    val items = mutableListOf<ReleaseNoteItem>()
    fun flush() {
        if (heading != null || items.isNotEmpty()) {
            sections += ReleaseNoteSection(heading, items.toList())
            items.clear()
        }
    }
    for (rawLine in trimmed.lineSequence()) {
        val line = rawLine.trimEnd()
        val stripped = line.trim()
        if (stripped.isEmpty() || stripped == "---" || stripped == "***") continue
        headingRegex.matchEntire(stripped)?.let {
            flush()
            heading = it.groupValues[1].trim()
            continue
        }
        bulletRegex.matchEntire(line)?.let {
            val indent = it.groupValues[1].replace("\t", "  ").length
            val text = it.groupValues[2].trim()
            if (text.isNotEmpty()) {
                val kind = if (indent >= 2) ReleaseNoteItemKind.SubBullet else ReleaseNoteItemKind.Bullet
                items += ReleaseNoteItem(kind, text)
            }
            continue
        }
        if (items.isNotEmpty() && (line.startsWith("  ") || line.startsWith("\t"))) {
            val prev = items.removeAt(items.lastIndex)
            items += prev.copy(text = "${prev.text} $stripped")
        } else {
            items += ReleaseNoteItem(ReleaseNoteItemKind.Paragraph, stripped)
        }
    }
    flush()
    return sections
}

private fun localizeSectionHeading(rawHeading: String): String = when (rawHeading.trim().lowercase()) {
    "added", "new", "features", "new features" -> uiString("settings.update.dialog.section.added")
    "fixed", "bug fixes", "bugfixes", "fixes" -> uiString("settings.update.dialog.section.fixed")
    "changed", "improved", "improvements", "updated" -> uiString("settings.update.dialog.section.changed")
    "removed", "deprecated" -> uiString("settings.update.dialog.section.removed")
    "security" -> uiString("settings.update.dialog.section.security")
    else -> rawHeading
}

private fun buildInlineMarkdown(text: String, tokens: DesktopTokens): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    for (match in inlineTokenRegex.findAll(text)) {
        if (match.range.first > cursor) append(text.substring(cursor, match.range.first))
        when {
            match.groups[1] != null -> withStyle(
                SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 11.5.sp, color = tokens.ink, background = tokens.controlFill)
            ) { append("\u2009${match.groupValues[1]}\u2009") }
            match.groups[2] != null -> withStyle(
                SpanStyle(fontWeight = FontWeight.SemiBold, color = tokens.ink)
            ) { append(match.groupValues[2]) }
            match.groups[3] != null -> withStyle(
                SpanStyle(color = tokens.accent, fontWeight = FontWeight.Medium)
            ) { append(match.groupValues[3]) }
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) append(text.substring(cursor))
}

@Composable
internal fun AppUpdateDialog(
    info: UpdateInfo,
    showSkipButton: Boolean = true,
    onDismiss: () -> Unit
) {
    val tokens = LocalDesktopTokens.current
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    val exitApp = LocalExitApplication.current

    var downloadJob by remember(info.tagName) { mutableStateOf<Job?>(null) }
    var progress by remember(info.tagName) { mutableStateOf<UpdateDownloadProgress?>(null) }
    var downloadedFile by remember(info.tagName) { mutableStateOf<Path?>(null) }
    var fromLocalCache by remember(info.tagName) { mutableStateOf(false) }
    var checkingCache by remember(info.tagName) { mutableStateOf(info.asset != null) }
    var isInstalling by remember(info.tagName) { mutableStateOf(false) }
    var errorMessage by remember(info.tagName) { mutableStateOf<String?>(null) }
    var openedExternal by remember(info.tagName) { mutableStateOf(false) }

    val isDownloading = downloadJob?.isActive == true
    val isBusy = isDownloading || isInstalling
    val installAction = remember(info.tagName, info.asset?.name, info.installKind) {
        AppUpdater.preferredInstallAction(info)
    }
    val sections = remember(info.releaseNotes) { parseReleaseNotes(info.releaseNotes) }

    LaunchedEffect(info.tagName, info.asset?.name, info.asset?.size, info.sha256) {
        if (info.asset == null) {
            checkingCache = false
            return@LaunchedEffect
        }
        checkingCache = true
        try {
            AppUpdater.findVerifiedCachedDownload(info)?.let {
                downloadedFile = it
                fromLocalCache = true
            }
        } finally {
            checkingCache = false
        }
    }

    fun cancelAndDismiss() {
        downloadJob?.cancel()
        onDismiss()
    }

    fun startDownload(forceRedownload: Boolean = false) {
        if (isBusy) return
        val previousFile = downloadedFile
        val previousFromCache = fromLocalCache
        errorMessage = null
        downloadedFile = null
        fromLocalCache = false
        openedExternal = false
        downloadJob = scope.launch {
            try {
                downloadedFile = AppUpdater.downloadUpdate(info, Config.buildVersion, forceRedownload) { progress = it }
                fromLocalCache = false
                progress = null
            } catch (e: CancellationException) {
                progress = null
                if (previousFile != null && Files.isRegularFile(previousFile)) {
                    downloadedFile = previousFile
                    fromLocalCache = previousFromCache
                }
                throw e
            } catch (e: Exception) {
                progress = null
                errorMessage = uiString("settings.update.dialog.downloadFailed", e.message.orEmpty())
            } finally {
                downloadJob = null
            }
        }
    }

    fun triggerInstall() {
        val file = downloadedFile ?: return
        if (isBusy) return
        errorMessage = null
        isInstalling = true
        scope.launch {
            try {
                val exists = withContext(Dispatchers.IO) { Files.isRegularFile(file) }
                if (!exists) {
                    downloadedFile = null
                    fromLocalCache = false
                    openedExternal = false
                    errorMessage = uiString("settings.update.dialog.installFailed", "Downloaded file does not exist")
                    return@launch
                }
                if (openedExternal) {
                    withContext(Dispatchers.IO) { AppUpdater.openDownloadedFileLocation(file) }
                    return@launch
                }
                when (withContext(Dispatchers.IO) { AppUpdater.installUpdate(file, info.installKind) }) {
                    InstallOutcome.Restarting, InstallOutcome.ExitToInstall -> exitApp()
                    is InstallOutcome.OpenedExternal -> openedExternal = true
                }
            } catch (e: Exception) {
                errorMessage = uiString("settings.update.dialog.installFailed", e.message.orEmpty())
            } finally {
                isInstalling = false
            }
        }
    }

    val buttonShape = RoundedCornerShape(tokens.controlRadius)
    val notesScroll = rememberScrollState()
    val scrollbarStyle = LocalScrollbarStyle.current.copy(
        minimalHeight = 28.dp,
        thickness = 4.dp,
        shape = CircleShape,
        unhoverColor = tokens.muted.copy(alpha = 0.35f),
        hoverColor = tokens.muted.copy(alpha = 0.65f)
    )

    Dialog(
        onDismissRequest = { if (!isBusy) cancelAndDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(tokens.surfaceRadius + 2.dp),
            color = tokens.card,
            border = BorderStroke(1.dp, tokens.rule),
            shadowElevation = if (tokens.isDark) 16.dp else 12.dp,
            modifier = Modifier.padding(24.dp).widthIn(min = 460.dp, max = 560.dp).fillMaxWidth()
        ) {
            Column(Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, top = 22.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(tokens.controlRadius + 2.dp),
                        color = tokens.accentSoft,
                        border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.28f)),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.ArrowUpward, null, tint = tokens.accent, modifier = Modifier.size(20.dp))
                        }
                    }

                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                uiString("settings.update.dialog.headline"),
                                fontSize = 16.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                shape = buttonShape,
                                color = tokens.accentSoft,
                                border = BorderStroke(1.dp, tokens.accent.copy(alpha = 0.28f))
                            ) {
                                Text(
                                    "${Config.buildVersion} → ${info.version}",
                                    style = TextStyle(fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = tokens.accent, fontFeatureSettings = "tnum"),
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                            if (info.prerelease) {
                                Surface(shape = buttonShape, color = tokens.statusWarnSoft) {
                                    Text(
                                        uiString("settings.update.dialog.prerelease"),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = tokens.statusWarn,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        if (info.publishedAt.isNotBlank()) {
                            Text(
                                uiString("settings.update.dialog.published", info.publishedAt),
                                style = TextStyle(fontSize = 12.sp, color = tokens.muted, fontFeatureSettings = "tnum"),
                                maxLines = 1
                            )
                        }
                    }

                    if (!isBusy) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(30.dp).clip(buttonShape).pointerHoverIcon(PointerIcon.Hand).clickable { cancelAndDismiss() }
                        ) {
                            Icon(Icons.Outlined.Close, uiString("action.close"), tint = tokens.muted, modifier = Modifier.size(17.dp))
                        }
                    }
                }

                // Seamless scrollable release notes
                Box(Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 300.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().verticalScroll(notesScroll).padding(start = 24.dp, end = 24.dp, top = 6.dp, bottom = 22.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (sections.isEmpty()) {
                            Text(uiString("settings.update.dialog.noNotes"), fontSize = 13.sp, color = tokens.muted)
                        } else {
                            sections.forEach { ReleaseNoteSectionView(it, tokens) }
                        }
                    }
                    if (notesScroll.value > 0) {
                        Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(18.dp).background(Brush.verticalGradient(listOf(tokens.card, tokens.card.copy(alpha = 0f)))))
                    }
                    if (notesScroll.maxValue > 0 && notesScroll.value < notesScroll.maxValue) {
                        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(32.dp).background(Brush.verticalGradient(listOf(tokens.card.copy(alpha = 0f), tokens.card))))
                    }
                    VerticalScrollbar(
                        adapter = rememberScrollbarAdapter(notesScroll),
                        style = scrollbarStyle,
                        modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(end = 6.dp, top = 6.dp, bottom = 10.dp)
                    )
                }

                // Footer status + action bar
                Column(
                    modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 6.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    val statusSnapshot: UpdateStatusSnapshot = when {
                        errorMessage != null -> UpdateStatusSnapshot.Error(errorMessage.orEmpty())
                        progress != null -> UpdateStatusSnapshot.Downloading(info.asset?.name.orEmpty(), progress!!)
                        downloadedFile != null -> UpdateStatusSnapshot.Ready(
                            fileName = downloadedFile!!.fileName.toString(),
                            fromCache = fromLocalCache,
                            sizeText = info.asset?.takeIf { it.size > 0L }?.let { formatBytes(it.size) }
                        )
                        info.asset == null -> UpdateStatusSnapshot.NoAsset
                        else -> UpdateStatusSnapshot.Idle(
                            assetName = info.asset.name,
                            trailingText = when {
                                checkingCache -> uiString("settings.update.dialog.verifyingCache")
                                info.asset.size > 0L -> formatBytes(info.asset.size)
                                else -> "GitHub Release"
                            }
                        )
                    }
                    AnimatedContent(
                        targetState = statusSnapshot,
                        contentKey = { it::class },
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "update-status"
                    ) { snapshot ->
                        when (snapshot) {
                            is UpdateStatusSnapshot.Error -> FooterStatusRow(Icons.Outlined.ErrorOutline, tokens.statusDanger, snapshot.message, tokens.statusDanger, maxLines = 2)
                            is UpdateStatusSnapshot.Downloading -> DownloadingStatusBar(snapshot.assetName, snapshot.progress, tokens)
                            is UpdateStatusSnapshot.Ready -> FooterStatusRow(
                                icon = Icons.Outlined.CheckCircle,
                                iconTint = tokens.statusOnline,
                                text = uiString(if (snapshot.fromCache) "settings.update.dialog.cachedReady" else "settings.update.dialog.downloaded", snapshot.fileName),
                                textColor = tokens.ink.copy(alpha = 0.9f),
                                trailing = snapshot.sizeText,
                                trailingColor = tokens.muted
                            )
                            UpdateStatusSnapshot.NoAsset -> FooterStatusRow(Icons.Outlined.Info, tokens.statusWarn, uiString("settings.update.dialog.noAsset"), tokens.muted, maxLines = 2)
                            is UpdateStatusSnapshot.Idle -> FooterStatusRow(
                                icon = Icons.Outlined.Inventory2,
                                iconTint = tokens.muted,
                                text = snapshot.assetName,
                                textColor = tokens.ink.copy(alpha = 0.85f),
                                trailing = snapshot.trailingText,
                                trailingColor = tokens.muted
                            )
                        }
                    }

                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            if (!isBusy) {
                                if (downloadedFile != null && info.asset != null) {
                                    QuietFooterAction(uiString("settings.update.dialog.redownload"), tokens.muted) { startDownload(forceRedownload = true) }
                                } else if (showSkipButton) {
                                    QuietFooterAction(uiString("settings.update.dialog.skip"), tokens.muted) {
                                        PreferencesUtil.set(PREFERENCES_SKIPPED_UPDATE_VERSION, info.version)
                                        onDismiss()
                                    }
                                }
                                if (info.asset != null) {
                                    QuietFooterAction(uiString("settings.update.dialog.github"), tokens.muted, external = true) {
                                        runCatching { uriHandler.openUri(info.htmlUrl) }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.weight(1f))

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { if (isDownloading) downloadJob?.cancel() else cancelAndDismiss() },
                                enabled = !isInstalling,
                                shape = buttonShape,
                                border = BorderStroke(1.dp, tokens.rule),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = tokens.controlFill.copy(alpha = 0.5f),
                                    contentColor = tokens.ink
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                modifier = Modifier.height(34.dp).pointerHoverIcon(PointerIcon.Hand)
                            ) {
                                Text(uiString(if (isDownloading) "button.cancel" else "settings.update.dialog.later"), fontSize = 13.sp)
                            }

                            if (!isDownloading) {
                                val (icon, labelKey, enabled, onClick) = when {
                                    downloadedFile != null -> {
                                        val action = if (openedExternal) InstallAction.OpenDownloadedFile else installAction
                                        val (ic, key) = when (action) {
                                            InstallAction.SelfUpdateAndRestart -> Icons.Outlined.SystemUpdateAlt to "settings.update.dialog.installNow"
                                            InstallAction.LaunchInstallerAndExit -> Icons.Outlined.SystemUpdateAlt to "settings.update.dialog.installAndExit"
                                            InstallAction.OpenExternalInstaller -> Icons.Outlined.SystemUpdateAlt to "settings.update.dialog.openInstaller"
                                            InstallAction.OpenDownloadedFile -> Icons.Outlined.FolderOpen to "settings.update.dialog.openFolder"
                                        }
                                        PrimaryActionSpec(ic, key, !isInstalling) { triggerInstall() }
                                    }
                                    info.asset != null -> PrimaryActionSpec(Icons.Outlined.Download, "settings.update.dialog.downloadNow", !checkingCache && !isInstalling) { startDownload(false) }
                                    else -> PrimaryActionSpec(Icons.AutoMirrored.Outlined.OpenInNew, "settings.update.dialog.openRelease", true) { runCatching { uriHandler.openUri(info.htmlUrl) } }
                                }
                                Button(
                                    onClick = onClick,
                                    enabled = enabled,
                                    shape = buttonShape,
                                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accent, contentColor = tokens.onAccent),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                                    modifier = Modifier.height(34.dp).pointerHoverIcon(PointerIcon.Hand)
                                ) {
                                    Icon(icon, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(uiString(labelKey), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private sealed interface UpdateStatusSnapshot {
    data class Error(val message: String) : UpdateStatusSnapshot
    data class Downloading(val assetName: String, val progress: UpdateDownloadProgress) : UpdateStatusSnapshot
    data class Ready(val fileName: String, val fromCache: Boolean, val sizeText: String?) : UpdateStatusSnapshot
    data object NoAsset : UpdateStatusSnapshot
    data class Idle(val assetName: String, val trailingText: String) : UpdateStatusSnapshot
}

private data class PrimaryActionSpec(
    val icon: ImageVector,
    val labelKey: String,
    val enabled: Boolean,
    val onClick: () -> Unit
)

@Composable
private fun FooterStatusRow(
    icon: ImageVector,
    iconTint: Color,
    text: String,
    textColor: Color,
    trailing: String? = null,
    trailingColor: Color = textColor,
    maxLines: Int = 1
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, tint = iconTint, modifier = Modifier.size(15.dp))
        Text(text, fontSize = 12.5.sp, color = textColor, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        trailing?.let {
            Text(it, style = TextStyle(fontSize = 12.sp, color = trailingColor, fontFeatureSettings = "tnum"), maxLines = 1)
        }
    }
}

@Composable
private fun DownloadingStatusBar(assetName: String, progress: UpdateDownloadProgress?, tokens: DesktopTokens) {
    val fraction = progress?.fraction
    val pct = ((fraction ?: 0f) * 100f).roundToInt()
    val downloadedText = formatBytes(progress?.downloadedBytes ?: 0L)
    val totalText = progress?.totalBytes?.takeIf { it > 0L }?.let(::formatBytes) ?: "?"
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                uiString("settings.update.dialog.downloadingNamed", assetName),
                fontSize = 12.5.sp,
                color = tokens.ink.copy(alpha = 0.9f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text("$downloadedText / $totalText · $pct%", style = TextStyle(fontSize = 12.sp, color = tokens.muted, fontFeatureSettings = "tnum"), maxLines = 1)
        }
        val barMod = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape)
        if (fraction == null) {
            LinearProgressIndicator(modifier = barMod, color = tokens.accent, trackColor = tokens.controlFill, gapSize = 0.dp)
        } else {
            LinearProgressIndicator(progress = { fraction }, modifier = barMod, color = tokens.accent, trackColor = tokens.controlFill, drawStopIndicator = {}, gapSize = 0.dp)
        }
    }
}

@Composable
private fun ReleaseNoteSectionView(section: ReleaseNoteSection, tokens: DesktopTokens) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        section.heading?.let { heading ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 2.dp)) {
                Box(Modifier.width(3.dp).height(13.dp).clip(CircleShape).background(tokens.accent))
                Text(localizeSectionHeading(heading), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = tokens.ink)
                if (section.topLevelCount > 0) {
                    Text(section.topLevelCount.toString(), style = TextStyle(fontSize = 12.sp, color = tokens.muted.copy(alpha = 0.85f), fontFeatureSettings = "tnum"))
                }
            }
        }
        section.items.forEach { item ->
            val annotated = remember(item.text, tokens) { buildInlineMarkdown(item.text, tokens) }
            if (item.kind == ReleaseNoteItemKind.Paragraph) {
                Text(annotated, fontSize = 13.sp, lineHeight = 20.sp, color = tokens.ink.copy(alpha = 0.88f))
            } else {
                val sub = item.kind == ReleaseNoteItemKind.SubBullet
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = if (sub) 16.dp else 0.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(if (sub) "◦" else "•", fontSize = if (sub) 12.5.sp else 13.sp, lineHeight = if (sub) 19.sp else 20.sp, color = tokens.muted.copy(alpha = if (sub) 0.85f else 1f))
                    Text(annotated, fontSize = if (sub) 12.5.sp else 13.sp, lineHeight = if (sub) 19.sp else 20.sp, color = tokens.ink.copy(alpha = if (sub) 0.82f else 0.9f), modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun QuietFooterAction(text: String, color: Color, external: Boolean = false, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.clip(RoundedCornerShape(4.dp)).pointerHoverIcon(PointerIcon.Hand).clickable(onClick = onClick).padding(horizontal = 2.dp, vertical = 4.dp)
    ) {
        Text(text, fontSize = 12.5.sp, color = color)
        if (external) {
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, null, tint = color.copy(alpha = 0.85f), modifier = Modifier.size(13.dp))
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    return when {
        mb >= 1.0 -> String.format("%.1f MB", mb)
        kb >= 1.0 -> String.format("%.0f KB", kb)
        else -> "$bytes B"
    }
}
