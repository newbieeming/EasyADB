package me.newbieeming.screen.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.viewModelScope
import com.android.ddmlib.IDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.newbieeming.base.BaseViewModel
import me.newbieeming.ddmlib.ApkInstallOptions
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.screen.tasks.AdbTasks

class NaviViewModule : BaseViewModel<NaviUiState>() {
    val destinations = listOf(
        NaviDestination(
            route = HomeRoute,
            name = getString("nav.overview"),
            icon = Icons.Outlined.Home,
            selectedIcon = Icons.Filled.Home
        ),
        NaviDestination(
            route = AppRoute,
            name = getString("nav.apps"),
            icon = Icons.Outlined.GridView,
            selectedIcon = Icons.Filled.GridView
        ),
        NaviDestination(
            route = FileRoute,
            name = getString("nav.files"),
            icon = Icons.Outlined.FolderOpen,
            selectedIcon = Icons.Filled.Folder
        ),
        NaviDestination(
            route = UiHierarchyRoute,
            name = getString("nav.uiHierarchy"),
            icon = Icons.Outlined.AccountTree,
            selectedIcon = Icons.Filled.AccountTree
        ),
        NaviDestination(
            route = CustomerRoute,
            name = getString("nav.actions"),
            icon = Icons.Outlined.BugReport,
            selectedIcon = Icons.Filled.BugReport
        ),
        NaviDestination(
            route = ThemeRoute,
            name = getString("nav.theme"),
            icon = Icons.Outlined.Palette,
            selectedIcon = Icons.Filled.Palette
        ),
        NaviDestination(
            route = SettingsRoute,
            name = getString("nav.settings"),
            icon = Icons.Outlined.Settings,
            selectedIcon = Icons.Filled.Settings
        )
    )

    override val _uiState = MutableStateFlow(NaviUiState())

    init {
        viewModelScope.launch {
            DeviceManager.device.collect { device ->
                _uiState.update { it.copy(device = device) }
            }
        }

        viewModelScope.launch {
            DeviceManager.connections.collect { connections ->
                _uiState.update { it.copy(devices = connections) }
            }
        }
    }

    fun onEvent(event: NaviUiEvent) {
        when (event) {
            is NaviUiEvent.Navigation -> handleNavigationEvent(event)
            is NaviUiEvent.DeviceManagement -> handleDeviceManagementEvent(event)
        }
    }

    private fun handleNavigationEvent(event: NaviUiEvent.Navigation) {
        when (event) {
            is NaviUiEvent.Navigation.SelectDestination -> selectDestination(event.route)
        }
    }

    private fun handleDeviceManagementEvent(event: NaviUiEvent.DeviceManagement) {
        when (event) {
            is NaviUiEvent.DeviceManagement.SelectDevice -> selectDevice(event.device)
            is NaviUiEvent.DeviceManagement.ShowDeviceList -> showDeviceList(event.show)
            is NaviUiEvent.DeviceManagement.RefreshDevice -> refreshDevice()
        }
    }

    fun install(files: List<String>, device: IDevice, options: ApkInstallOptions) {
        check(DeviceManager.device.value === device) { getString("file.operation.contextChanged") }
        files.forEach { AdbTasks.install(device, it, options) }
    }

    private fun selectDestination(route: NaviRoute) {
        _uiState.value = _uiState.value.copy(currentRoute = route)
    }

    private fun showDeviceList(show: Boolean) {
        _uiState.value = _uiState.value.copy(devicesListShow = show)
    }

    private fun selectDevice(iDevice: IDevice) {
        DeviceManager.changeDevice(iDevice)
        showDeviceList(false)
    }

    private fun refreshDevice() {
        DeviceManager.refreshDevices()
    }

}

data class NaviDestination(
    val route: NaviRoute,
    val name: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector = icon
)
