package me.newbieeming.screen.customer

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Upload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import me.newbieeming.LocalSnackbarHostState
import me.newbieeming.component.WorkspaceEmpty
import me.newbieeming.component.uiString
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.screen.customer.entity.ButtonGroupData
import me.newbieeming.screen.customer.entity.InputSendData
import me.newbieeming.screen.customer.entity.ShellSendData
import me.newbieeming.screen.customer.widget.ButtonGroupWidget
import me.newbieeming.screen.customer.widget.InputSendWidget
import me.newbieeming.screen.customer.widget.ShellSendWidget
import me.newbieeming.screen.empty.EmptyScreen

@Composable
fun CustomerScreen() {
    val viewModel: CustomerViewModel = viewModel()
    val state by viewModel.uiState.collectAsState()
    val device by DeviceManager.device.collectAsState()
    val snackbar = LocalSnackbarHostState.current
    var configurationOpen by remember { mutableStateOf(false) }

    LaunchedEffect(state.toast) {
        if (state.toast.isNotEmpty()) {
            snackbar.showSnackbar(state.toast)
            if (viewModel.uiState.value.toast == state.toast) viewModel.onEvent(CustomerUiEvent.UI.Toast(""))
        }
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 1160.dp).fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.End
            ) {
            Box {
                OutlinedButton(onClick = { configurationOpen = true }) {
                    Icon(Icons.Outlined.Settings, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(uiString("customer.configuration"))
                    Icon(Icons.Default.ArrowDropDown, null)
                }
                DropdownMenu(configurationOpen, onDismissRequest = { configurationOpen = false }) {
                    val actions = listOf(
                        Triple("customer.import.title", Icons.Outlined.Upload, CustomerUiEvent.Config.Import),
                        Triple("customer.export.title", Icons.Outlined.Download, CustomerUiEvent.Config.Export),
                        Triple("customer.refresh.title", Icons.Outlined.Refresh, CustomerUiEvent.Config.Refresh)
                    )
                    actions.forEach { (label, icon, event) ->
                        DropdownMenuItem(
                            text = { Text(uiString(label)) }, leadingIcon = { Icon(icon, null) },
                            onClick = { configurationOpen = false; viewModel.onEvent(event) }
                        )
                    }
                }
            }
        }
        val target = device
        if (target == null) {
            EmptyScreen()
        } else if (state.configList.isEmpty()) {
            WorkspaceEmpty(Icons.Outlined.Terminal, uiString("customer.empty"), modifier = Modifier.fillMaxSize())
        } else {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val columns = if (maxWidth >= 740.dp) 2 else 1
                val dispatch: (CustomerUiEvent) -> Unit = { event ->
                    if (event !is CustomerUiEvent.Command || DeviceManager.device.value === target) viewModel.onEvent(event)
                }
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        state.configList,
                        span = { GridItemSpan(if (it is ButtonGroupData) 1 else maxLineSpan) }
                    ) { config ->
                        when (config) {
                            is InputSendData -> QuickActionGroup(config.title, Icons.Outlined.Keyboard) {
                                InputSendWidget(config, state.inputValues[config.uuid].orEmpty(), dispatch)
                            }
                            is ButtonGroupData -> QuickActionGroup(config.title, Icons.Outlined.Tune) {
                                ButtonGroupWidget(config, dispatch)
                            }
                            is ShellSendData -> QuickActionGroup(config.title, Icons.Outlined.Terminal) {
                                ShellSendWidget(config, state.inputValues[config.uuid].orEmpty(), dispatch)
                            }
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun QuickActionGroup(title: String, icon: ImageVector, content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLow
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = MaterialTheme.shapes.medium, color = colors.secondaryContainer,
                    contentColor = colors.onSecondaryContainer
                ) {
                    Icon(icon, null, Modifier.padding(8.dp).size(20.dp))
                }
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}
