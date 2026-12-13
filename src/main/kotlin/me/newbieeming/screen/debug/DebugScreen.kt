package me.newbieeming.screen.debug

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import me.newbieeming.Config
import me.newbieeming.component.uiString
import me.newbieeming.screen.customer.CustomerScreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DebugScreen(onOpenSettings: () -> Unit) {
    var selectedTab by remember { mutableStateOf(Config.debugDefaultTab.value) }

    Column(Modifier.fillMaxSize()) {
        PrimaryTabRow(
            selectedTabIndex = selectedTab.ordinal,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Config.DebugDefaultTab.entries.forEach { tab ->
                Tab(
                    selected = selectedTab == tab,
                    onClick = { selectedTab = tab },
                    text = { Text(uiString(tab.titleKey), maxLines = 1) }
                )
            }
        }
        when (selectedTab) {
            Config.DebugDefaultTab.Shortcuts -> CustomerScreen()
            Config.DebugDefaultTab.Logcat -> LogcatTab()
            Config.DebugDefaultTab.Scrcpy -> ScrcpyTab(onOpenSettings = onOpenSettings)
        }
    }
}
