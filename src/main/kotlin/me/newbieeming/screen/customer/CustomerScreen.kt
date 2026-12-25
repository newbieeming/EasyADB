package me.newbieeming.screen.customer

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import me.newbieeming.theme.LocalDesktopTokens
import me.newbieeming.theme.ui.ThemeBackdropLayer
import me.newbieeming.theme.ui.ThemeBackdropPlacement

private const val SHORTCUTS_BACKDROP_ALPHA = 0.78f

@Composable
fun CustomerScreen(onOpenSettings: () -> Unit = {}) {
    val viewModel: CustomerViewModel = viewModel()
    val state by viewModel.uiState.collectAsState()
    val device by DeviceManager.device.collectAsState()
    val snackbar = LocalSnackbarHostState.current
    val tokens = LocalDesktopTokens.current
    var configurationOpen by remember { mutableStateOf(false) }

    LaunchedEffect(state.toast) {
        if (state.toast.isNotEmpty()) {
            snackbar.showSnackbar(state.toast)
            if (viewModel.uiState.value.toast == state.toast) viewModel.onEvent(CustomerUiEvent.UI.Toast(""))
        }
    }

    Column(Modifier.fillMaxSize().background(tokens.canvas)) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(tokens.panel)
                .padding(horizontal = 16.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            Box {
                Surface(
                    onClick = { configurationOpen = true },
                    shape = RoundedCornerShape(tokens.controlRadius),
                    color = tokens.card,
                    border = BorderStroke(1.dp, tokens.rule),
                    modifier = Modifier.height(30.dp).pointerHoverIcon(PointerIcon.Hand)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Outlined.Settings, null, tint = tokens.muted, modifier = Modifier.size(14.dp))
                        Text(uiString("customer.configuration"), fontSize = 12.sp, color = tokens.ink)
                        Icon(Icons.Default.ArrowDropDown, null, tint = tokens.muted, modifier = Modifier.size(16.dp))
                    }
                }
                DropdownMenu(configurationOpen, onDismissRequest = { configurationOpen = false }) {
                    val actions = listOf(
                        Triple("customer.import.title", Icons.Outlined.Upload, CustomerUiEvent.Config.Import),
                        Triple("customer.export.title", Icons.Outlined.Download, CustomerUiEvent.Config.Export),
                        Triple("customer.refresh.title", Icons.Outlined.Refresh, CustomerUiEvent.Config.Refresh)
                    )
                    actions.forEach { (label, icon, event) ->
                        DropdownMenuItem(
                            text = { Text(uiString(label)) },
                            leadingIcon = { Icon(icon, null) },
                            onClick = { configurationOpen = false; viewModel.onEvent(event) }
                        )
                    }
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = tokens.rule)

        val target = device
        if (target == null) {
            EmptyScreen(onOpenSettings = onOpenSettings)
        } else {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                ThemeBackdropLayer(
                    tokens = tokens,
                    placement = ThemeBackdropPlacement.Full,
                    modifier = Modifier.fillMaxSize(),
                    alphaScale = SHORTCUTS_BACKDROP_ALPHA
                )
                if (state.configList.isEmpty()) {
                    WorkspaceEmpty(Icons.Outlined.Terminal, uiString("customer.empty"), modifier = Modifier.fillMaxSize())
                } else {
                    val gridState = rememberLazyGridState()
                    val orderedConfigs = remember(state.configList) {
                        state.configList.sortedBy {
                            when (it) {
                                is ButtonGroupData -> 0
                                is InputSendData -> 1
                                is ShellSendData -> 2
                                else -> 3
                            }
                        }
                    }
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val columns = if (maxWidth >= 740.dp) 2 else 1
                        val dispatch: (CustomerUiEvent) -> Unit = { event ->
                            if (event !is CustomerUiEvent.Command || DeviceManager.device.value === target) viewModel.onEvent(event)
                        }
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(columns),
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 24.dp, top = 16.dp, end = 24.dp, bottom = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            itemsIndexed(
                                orderedConfigs,
                                key = { index, cfg -> "${cfg.uuid}#$index" },
                                span = { _, it -> GridItemSpan(if (it is ButtonGroupData) 1 else maxLineSpan) }
                            ) { _, config ->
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
                        VerticalScrollbar(
                            adapter = rememberScrollbarAdapter(gridState),
                            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 8.dp, horizontal = 3.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionGroup(title: String, icon: ImageVector, content: @Composable () -> Unit) {
    val tokens = LocalDesktopTokens.current
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(tokens.surfaceRadius),
        color = tokens.card,
        border = BorderStroke(1.dp, tokens.rule)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(RoundedCornerShape(tokens.controlRadius))
                        .background(tokens.controlFill)
                        .border(1.dp, tokens.rule, RoundedCornerShape(tokens.controlRadius)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, null, tint = tokens.muted, modifier = Modifier.size(15.dp))
                }
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = tokens.ink)
            }
            content()
        }
    }
}
