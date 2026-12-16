package me.newbieeming.screen.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.openFilePicker
import io.github.vinceglb.filekit.dialogs.openFileSaver
import io.github.vinceglb.filekit.path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.newbieeming.Config
import me.newbieeming.LocalSnackbarHostState
import me.newbieeming.component.uiString
import me.newbieeming.theme.ui.ThemeScreen as ModuleThemeScreen
import me.newbieeming.theme.ui.ThemeStringResolver
import java.io.File

@Composable
internal fun ThemeScreen() {
    val titleBarAlpha by Config.titleBarAlpha.collectAsState()
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val strings = remember {
        ThemeStringResolver { key, args ->
            if (args.isEmpty()) uiString(key) else uiString(key, *args)
        }
    }

    ModuleThemeScreen(
        themeStore = Config.themeStore,
        titleBarAlpha = titleBarAlpha,
        onTitleBarAlphaChange = Config::setTitleBarAlpha,
        strings = strings,
        onPickJsonText = {
            val file = FileKit.openFilePicker(
                type = FileKitType.File("json"),
                title = uiString("theme.custom.importFile")
            ) ?: return@ModuleThemeScreen null
            withContext(Dispatchers.IO) {
                File(file.path).readText(Charsets.UTF_8)
            }
        },
        onSaveJsonText = { suggestedName, content ->
            val file = FileKit.openFileSaver(
                extension = "json",
                suggestedName = suggestedName
            ) ?: return@ModuleThemeScreen false
            withContext(Dispatchers.IO) {
                File(file.path).writeText(content, Charsets.UTF_8)
            }
            true
        },
        onNotify = { message ->
            scope.launch {
                snackbar.currentSnackbarData?.dismiss()
                snackbar.showSnackbar(message)
            }
        }
    )
}
