package me.newbieeming.screen.home

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeDown
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.lifecycle.viewModelScope
import com.android.ddmlib.IDevice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.newbieeming.ddmlib.ClipboardUtil
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.ddmlib.DeviceOperate
import me.newbieeming.base.BaseViewModel
import me.newbieeming.util.ScreenshotHelper
import me.newbieeming.ddmlib.DeviceOperate.findCurrentActivity
import me.newbieeming.ddmlib.Log
import me.newbieeming.ddmlib.androidVersion
import me.newbieeming.ddmlib.batteryLevel
import me.newbieeming.ddmlib.buildDate
import me.newbieeming.ddmlib.buildType
import me.newbieeming.ddmlib.cpuCoreSize
import me.newbieeming.ddmlib.ipAddress
import me.newbieeming.ddmlib.memorySize
import me.newbieeming.ddmlib.socModel
import me.newbieeming.ddmlib.wmSize
import kotlin.math.ceil

class HomeViewModel : BaseViewModel<HomeUiState>() {

    companion object {
        private const val TAG = "HomeViewModel"
    }

    override val _uiState = MutableStateFlow(
        HomeUiState(
            keyEventList = listOf(
                Triple(getString("key.taskList"), Icons.Default.ClearAll, 187),
                Triple(getString("key.home"), Icons.Outlined.Home, 3),
                Triple(getString("key.back"), Icons.AutoMirrored.Outlined.ArrowBack, 4),
                Triple(getString("key.lockScreen"), Icons.Outlined.Lock, 26),
                Triple(getString("key.volumeUp"), Icons.AutoMirrored.Outlined.VolumeUp, 24),
                Triple(getString("key.volumeDown"), Icons.AutoMirrored.Outlined.VolumeDown, 25),
                Triple(getString("key.brightnessUp"), Icons.Outlined.Add, 221),
                Triple(getString("key.brightnessDown"), Icons.Outlined.Minimize, 220)
            ),
            actionList = listOf(
                HomeActionItem(
                    titleKey = "home.currentActivity",
                    icon = Icons.Default.Search,
                    action = HomeAction.CURRENT_ACTIVITY
                ),
                HomeActionItem(
                    titleKey = "home.reboot",
                    icon = Icons.Default.Replay,
                    action = HomeAction.REBOOT,
                    needsConfirmation = true,
                    confirmationMessageKey = "home.reboot.confirm"
                ),
                HomeActionItem(
                    titleKey = "home.screenshot",
                    icon = Icons.Default.FilterCenterFocus,
                    action = HomeAction.SCREENSHOT
                ),
                HomeActionItem(
                    titleKey = "home.wifiAdb",
                    icon = Icons.Outlined.BugReport,
                    action = HomeAction.WIFI_ADB
                ),
                HomeActionItem(
                    titleKey = "home.nativeSettings",
                    icon = Icons.Outlined.Settings,
                    action = HomeAction.NATIVE_SETTINGS
                ),
                HomeActionItem(
                    titleKey = "home.clearLogcat",
                    icon = Icons.Outlined.DeleteSweep,
                    action = HomeAction.CLEAR_LOGCAT
                ),
                HomeActionItem(
                    titleKey = "home.showStatusbar",
                    icon = Icons.Default.KeyboardDoubleArrowDown,
                    action = HomeAction.SHOW_STATUSBAR
                ),
                HomeActionItem(
                    titleKey = "home.hideStatusbar",
                    icon = Icons.Default.KeyboardDoubleArrowUp,
                    action = HomeAction.HIDE_STATUSBAR
                ),
                HomeActionItem(
                    titleKey = "home.notificationAccess",
                    icon = Icons.Outlined.Notifications,
                    action = HomeAction.NOTIFICATION_ACCESS
                ),
                HomeActionItem(
                    titleKey = "home.accessibilitySettings",
                    icon = Icons.Outlined.AccessibilityNew,
                    action = HomeAction.ACCESSIBILITY_SETTINGS
                ),
                HomeActionItem(
                    titleKey = "home.pointerOn",
                    icon = Icons.Outlined.MyLocation,
                    action = HomeAction.POINTER_LOCATION_ON
                ),
                HomeActionItem(
                    titleKey = "home.pointerOff",
                    icon = Icons.Outlined.LocationDisabled,
                    action = HomeAction.POINTER_LOCATION_OFF
                ),
                HomeActionItem(
                    titleKey = "home.touchOn",
                    icon = Icons.Outlined.TouchApp,
                    action = HomeAction.SHOW_TOUCHES_ON
                ),
                HomeActionItem(
                    titleKey = "home.touchOff",
                    icon = Icons.Outlined.DoNotTouch,
                    action = HomeAction.SHOW_TOUCHES_OFF
                )
            )
        )
    )

    private val pointerSettingSeq = java.util.concurrent.atomic.AtomicLong(0L)
    private val showTouchesSettingSeq = java.util.concurrent.atomic.AtomicLong(0L)

    init {
        viewModelScope.launch(Dispatchers.IO) {
            DeviceManager.connections.collect { connections ->
                val active = DeviceManager.device.value ?: return@collect
                val wireless = connections.firstOrNull { it.device === active }?.wireless == true
                _uiState.update { current ->
                    if (current.device === active && current.isWireless != wireless) {
                        current.copy(isWireless = wireless)
                    } else {
                        current
                    }
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            DeviceManager.device.collectLatest { device ->
                val initialPointerSeq = pointerSettingSeq.incrementAndGet()
                val initialTouchesSeq = showTouchesSettingSeq.incrementAndGet()
                val wireless = device != null &&
                    DeviceManager.connections.value.firstOrNull { it.device === device }?.wireless == true
                _uiState.update {
                    it.copy(
                        device = device,
                        details = null,
                        wmSize = null,
                        ipAddress = null,
                        memory = null,
                        batteryLevel = null,
                        storage = null,
                        currentActivity = null,
                        isWireless = wireless,
                        pointerLocation = false,
                        showTouches = false
                    )
                }
                if (device == null) return@collectLatest
                try {
                    val cores = cpuCoreSize(device).trim().toIntOrNull()?.takeIf { it > 0 }
                        ?.let { getString("device.cores", it) }
                    val overview = HomeDeviceDetails(
                        device.name, device.androidVersion, device.getProperty("ro.build.version.sdk"),
                        listOfNotNull(device.buildDate, device.buildType).joinToString(" · "),
                        listOfNotNull(device.socModel, device.abis.joinToString(", "), cores).joinToString(" · ")
                    )
                    val screen = listOf(wmSize(device), "${device.density} dpi").filter(String::isNotBlank).joinToString(" · ")
                    val ip = ipAddress(device)
                    val memory = memorySize(device).trim().toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
                        ?.let { getString("home.memory.capacity", ceil(it / 1024.0).toInt()) }
                    val battery = batteryLevel(device).lineSequence().map(String::trim)
                        .firstOrNull { it.toIntOrNull()?.let { level -> level in 0..100 } == true }
                    if (DeviceManager.device.value === device) {
                        _uiState.update {
                            it.copy(
                                details = overview,
                                wmSize = screen,
                                ipAddress = ip,
                                memory = memory,
                                batteryLevel = battery
                            )
                        }
                    }
                    val storage = parseHomeStorage(DeviceOperate.queryShell("df -k /data", device))
                    if (DeviceManager.device.value === device) {
                        _uiState.update { it.copy(storage = storage) }
                    }
                    val pointerLocation =
                        DeviceOperate.queryShell("settings get system pointer_location", device).trim() == "1"
                    val showTouches =
                        DeviceOperate.queryShell("settings get system show_touches", device).trim() == "1"
                    if (DeviceManager.device.value === device) {
                        _uiState.update { current ->
                            current.copy(
                                pointerLocation = if (pointerSettingSeq.get() == initialPointerSeq) {
                                    pointerLocation
                                } else {
                                    current.pointerLocation
                                },
                                showTouches = if (showTouchesSettingSeq.get() == initialTouchesSeq) {
                                    showTouches
                                } else {
                                    current.showTouches
                                }
                            )
                        }
                    }
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: Exception) {
                    Log.e(TAG, "Could not read device information", exception)
                }
            }
        }
    }


    fun onEvent(event: HomeUiEvent) {
        if (event == HomeUiEvent.AppOperation.ClearCurrentActivity) {
            _uiState.update { it.copy(currentActivity = null) }
            return
        }
        val target = uiState.value.device ?: return
        var settingSeq = 0L
        if (event is HomeUiEvent.Action.ExecuteAction && DeviceManager.device.value === target) {
            when (event.action) {
                HomeAction.POINTER_LOCATION_ON -> {
                    settingSeq = pointerSettingSeq.incrementAndGet()
                    _uiState.update { it.copy(pointerLocation = true) }
                }
                HomeAction.POINTER_LOCATION_OFF -> {
                    settingSeq = pointerSettingSeq.incrementAndGet()
                    _uiState.update { it.copy(pointerLocation = false) }
                }
                HomeAction.SHOW_TOUCHES_ON -> {
                    settingSeq = showTouchesSettingSeq.incrementAndGet()
                    _uiState.update { it.copy(showTouches = true) }
                }
                HomeAction.SHOW_TOUCHES_OFF -> {
                    settingSeq = showTouchesSettingSeq.incrementAndGet()
                    _uiState.update { it.copy(showTouches = false) }
                }
                else -> Unit
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            if (DeviceManager.device.value !== target) return@launch
            try {
                when (event) {
                    is HomeUiEvent.DeviceControl -> handleDeviceControlEvent(event, target)
                    HomeUiEvent.AppOperation.FindCurrentActivity -> handleFindCurrentActivity(target)
                    HomeUiEvent.AppOperation.ClearCurrentActivity -> Unit
                    is HomeUiEvent.SystemFeature -> handleSystemFeatureEvent(event, target)
                    is HomeUiEvent.Action.ExecuteAction -> handleAction(event.action, target, settingSeq)
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.e(TAG, "Could not execute device action", exception)
                if (event is HomeUiEvent.Action.ExecuteAction) {
                    reconcileTouchSetting(event.action, target, settingSeq)
                }
            }
        }
    }

    private fun handleDeviceControlEvent(event: HomeUiEvent.DeviceControl, target: IDevice) {
        when (event) {
            is HomeUiEvent.DeviceControl.InputKey -> DeviceOperate.inputKey(event.key, target)
            is HomeUiEvent.DeviceControl.Reboot -> DeviceOperate.reboot(target)
            is HomeUiEvent.DeviceControl.ShowStatusbar -> DeviceOperate.controlStatusbar(true, target)
            is HomeUiEvent.DeviceControl.HideStatusbar -> DeviceOperate.controlStatusbar(false, target)
        }
    }

    private suspend fun handleSystemFeatureEvent(event: HomeUiEvent.SystemFeature, target: IDevice) {
        when (event) {
            is HomeUiEvent.SystemFeature.OpenSettings -> DeviceOperate.openSettings(target)
            is HomeUiEvent.SystemFeature.OpenWifiAdb -> DeviceOperate.tcpip(target = target)
            is HomeUiEvent.SystemFeature.ScreenShot -> handleScreenShot(target)
        }
    }

    private suspend fun handleAction(action: HomeAction, target: IDevice, settingSeq: Long) {
        when (action) {
            HomeAction.CURRENT_ACTIVITY -> handleFindCurrentActivity(target)
            HomeAction.REBOOT -> DeviceOperate.reboot(target)
            HomeAction.SCREENSHOT -> handleScreenShot(target)
            HomeAction.WIFI_ADB -> DeviceOperate.tcpip(target = target)
            HomeAction.NATIVE_SETTINGS -> DeviceOperate.openSettings(target)
            HomeAction.CLEAR_LOGCAT -> DeviceOperate.logcatC(target)
            HomeAction.SHOW_STATUSBAR -> DeviceOperate.controlStatusbar(true, target)
            HomeAction.HIDE_STATUSBAR -> DeviceOperate.controlStatusbar(false, target)
            HomeAction.NOTIFICATION_ACCESS ->
                DeviceOperate.shell("am start -a android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS", target)
            HomeAction.ACCESSIBILITY_SETTINGS ->
                DeviceOperate.shell("am start -a android.settings.ACCESSIBILITY_SETTINGS", target)
            HomeAction.POINTER_LOCATION_ON -> {
                DeviceOperate.shell("settings put system pointer_location 1", target)
                reconcileTouchSetting(action, target, settingSeq)
            }
            HomeAction.POINTER_LOCATION_OFF -> {
                DeviceOperate.shell("settings put system pointer_location 0", target)
                reconcileTouchSetting(action, target, settingSeq)
            }
            HomeAction.SHOW_TOUCHES_ON -> {
                DeviceOperate.shell("settings put system show_touches 1", target)
                reconcileTouchSetting(action, target, settingSeq)
            }
            HomeAction.SHOW_TOUCHES_OFF -> {
                DeviceOperate.shell("settings put system show_touches 0", target)
                reconcileTouchSetting(action, target, settingSeq)
            }
        }
    }

    private suspend fun reconcileTouchSetting(action: HomeAction, target: IDevice, settingSeq: Long) {
        if (DeviceManager.device.value !== target) return
        when (action) {
            HomeAction.POINTER_LOCATION_ON, HomeAction.POINTER_LOCATION_OFF -> {
                if (pointerSettingSeq.get() != settingSeq) return
                val actual = try {
                    DeviceOperate.queryShell("settings get system pointer_location", target).trim() == "1"
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    return
                }
                if (DeviceManager.device.value === target && pointerSettingSeq.get() == settingSeq) {
                    _uiState.update { it.copy(pointerLocation = actual) }
                }
            }
            HomeAction.SHOW_TOUCHES_ON, HomeAction.SHOW_TOUCHES_OFF -> {
                if (showTouchesSettingSeq.get() != settingSeq) return
                val actual = try {
                    DeviceOperate.queryShell("settings get system show_touches", target).trim() == "1"
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    return
                }
                if (DeviceManager.device.value === target && showTouchesSettingSeq.get() == settingSeq) {
                    _uiState.update { it.copy(showTouches = actual) }
                }
            }
            else -> Unit
        }
    }

    private suspend fun handleFindCurrentActivity(target: IDevice) {
        val activity = findCurrentActivity(target)
        if (DeviceManager.device.value === target) {
            ClipboardUtil.setSysClipboardText(activity)
            _uiState.update { it.copy(currentActivity = activity) }
        }
    }

    private fun handleScreenShot(target: IDevice) {
        ScreenshotHelper.capture(target)
    }
}
