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
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.newbieeming.ddmlib.ClipboardUtil
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.ddmlib.DeviceOperate
import me.newbieeming.ddmlib.TcpIpPortStatus
import me.newbieeming.base.BaseViewModel
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_WIRELESS_DEBUG_PORT
import me.newbieeming.util.ScreenshotHelper
import me.newbieeming.ddmlib.DeviceOperate.findCurrentActivity
import me.newbieeming.ddmlib.Log
import me.newbieeming.ddmlib.androidVersion
import me.newbieeming.ddmlib.buildDate
import me.newbieeming.ddmlib.buildType
import me.newbieeming.ddmlib.ipAddress
import me.newbieeming.ddmlib.socModel

class HomeViewModel : BaseViewModel<HomeUiState>() {

    companion object {
        private const val TAG = "HomeViewModel"
        const val DEFAULT_WIRELESS_PORT = 5555

        internal fun loadRememberedWirelessPort(): Int =
            PreferencesUtil.get(PREFERENCES_WIRELESS_DEBUG_PORT, DEFAULT_WIRELESS_PORT)
                .takeIf { it in 1..65535 } ?: DEFAULT_WIRELESS_PORT
    }

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents = _toastEvents.asSharedFlow()

    override val _uiState = MutableStateFlow(
        HomeUiState(
            rememberedWirelessPort = loadRememberedWirelessPort(),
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
                    icon = Icons.Outlined.Wifi,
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
    private val tcpIpSettingSeq = java.util.concurrent.atomic.AtomicLong(0L)
    private val tcpIpInFlight = java.util.concurrent.atomic.AtomicBoolean(false)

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
                val initialTcpIpSeq = tcpIpSettingSeq.incrementAndGet()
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
                        tcpIpStatus = TcpIpPortStatus.Unknown,
                        pointerLocation = false,
                        showTouches = false
                    )
                }
                if (device == null) return@collectLatest
                try {
                    val snapshot = DeviceOverviewCache.load(device)
                    if (snapshot != null && DeviceManager.device.value === device) {
                        val cores = snapshot.cpuCores?.let { getString("device.cores", it) }
                        val overview = HomeDeviceDetails(
                            device.name,
                            snapshot.androidVersion ?: device.androidVersion,
                            snapshot.apiLevel ?: device.getProperty("ro.build.version.sdk"),
                            listOfNotNull(device.buildDate, device.buildType).joinToString(" · "),
                            listOfNotNull(device.socModel, device.abis.joinToString(", "), cores).joinToString(" · ")
                        )
                        _uiState.update {
                            it.copy(
                                details = overview,
                                wmSize = snapshot.wmSize,
                                ipAddress = snapshot.ipAddress,
                                memory = snapshot.memoryGb?.let { gb -> getString("home.memory.capacity", gb) },
                                batteryLevel = snapshot.batteryLevel,
                                storage = snapshot.storage
                            )
                        }
                    }
                    val (pointerLocation, showTouches, tcpIpStatus) = coroutineScope {
                        val pointerDeferred = async {
                            DeviceOperate.queryShell("settings get system pointer_location", device).trim() == "1"
                        }
                        val touchesDeferred = async {
                            DeviceOperate.queryShell("settings get system show_touches", device).trim() == "1"
                        }
                        val tcpIpDeferred = async {
                            queryTcpIpStatusWithRetry(device)
                        }
                        Triple(pointerDeferred.await(), touchesDeferred.await(), tcpIpDeferred.await())
                    }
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
                                },
                                tcpIpStatus = if (tcpIpSettingSeq.get() == initialTcpIpSeq) {
                                    tcpIpStatus
                                } else {
                                    current.tcpIpStatus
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
        val explicitTarget = when (event) {
            is HomeUiEvent.SystemFeature.EnableWirelessPort -> event.target
            is HomeUiEvent.SystemFeature.DisableWirelessPort -> event.target
            is HomeUiEvent.SystemFeature.ConnectWirelessAddress -> event.target
            is HomeUiEvent.SystemFeature.RefreshWirelessPort -> event.target
            else -> null
        }
        val target = explicitTarget ?: uiState.value.device ?: return
        if (explicitTarget != null && (DeviceManager.device.value !== explicitTarget || uiState.value.device !== explicitTarget)) {
            return
        }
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
            is HomeUiEvent.SystemFeature.OpenWifiAdb -> handleEnableWirelessPort(uiState.value.rememberedWirelessPort, target)
            is HomeUiEvent.SystemFeature.EnableWirelessPort -> handleEnableWirelessPort(event.port, target)
            is HomeUiEvent.SystemFeature.DisableWirelessPort -> handleDisableWirelessPort(target)
            is HomeUiEvent.SystemFeature.ConnectWirelessAddress -> handleConnectWirelessAddress(event.address, target)
            is HomeUiEvent.SystemFeature.RefreshWirelessPort -> handleRefreshWirelessPort(target)
            is HomeUiEvent.SystemFeature.ScreenShot -> handleScreenShot(target)
        }
    }

    private suspend fun handleEnableWirelessPort(port: Int, target: IDevice) {
        if (port !in 1..65535) {
            _toastEvents.tryEmit(getString("home.wirelessPort.invalidPort"))
            return
        }
        if (DeviceManager.device.value !== target) return
        if (!tcpIpInFlight.compareAndSet(false, true)) return
        val seq = tcpIpSettingSeq.incrementAndGet()
        val targetSerial = target.serialNumber
        _uiState.update { it.copy(tcpIpBusy = true) }
        try {
            val freshIp = runCatching { ipAddress(target) }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
            if (DeviceManager.device.value !== target) return
            val ip = freshIp ?: uiState.value.ipAddress?.takeIf { it.isNotBlank() }
            DeviceOperate.tcpip(port, target)
            PreferencesUtil.set(PREFERENCES_WIRELESS_DEBUG_PORT, port)
            _uiState.update { current ->
                val sameDevice = current.device?.serialNumber == targetSerial && tcpIpSettingSeq.get() == seq
                current.copy(
                    rememberedWirelessPort = port,
                    ipAddress = if (sameDevice && freshIp != null) freshIp else current.ipAddress,
                    tcpIpStatus = if (sameDevice) TcpIpPortStatus.Enabled(port) else current.tcpIpStatus
                )
            }
            val message = if (ip != null) {
                getString("home.wirelessPort.enabledWithAddress", port, "$ip:$port")
            } else {
                getString("home.wirelessPort.enabled", port)
            }
            _toastEvents.tryEmit(message)
            DeviceManager.refreshDevices()
            viewModelScope.launch(Dispatchers.IO) {
                reconcileTcpIpPort(targetSerial, seq)
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.e(TAG, "Could not enable wireless debug port $port", exception)
            _toastEvents.tryEmit(
                getString("home.wirelessPort.enableFailed", exception.message ?: exception.javaClass.simpleName)
            )
        } finally {
            tcpIpInFlight.set(false)
            _uiState.update { it.copy(tcpIpBusy = false) }
        }
    }

    private suspend fun handleDisableWirelessPort(target: IDevice) {
        if (DeviceManager.device.value !== target) return
        if (!tcpIpInFlight.compareAndSet(false, true)) return
        val seq = tcpIpSettingSeq.incrementAndGet()
        val targetSerial = target.serialNumber
        val wasWireless = uiState.value.isWireless
        _uiState.update { it.copy(tcpIpBusy = true) }
        try {
            DeviceOperate.usb(target)
            _uiState.update { current ->
                val sameDevice = current.device?.serialNumber == targetSerial && tcpIpSettingSeq.get() == seq
                current.copy(
                    tcpIpStatus = if (sameDevice) TcpIpPortStatus.Disabled else current.tcpIpStatus
                )
            }
            _toastEvents.tryEmit(getString("home.wirelessPort.disabled"))
            DeviceManager.refreshDevices()
            if (!wasWireless) {
                viewModelScope.launch(Dispatchers.IO) {
                    reconcileTcpIpPort(targetSerial, seq)
                }
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.e(TAG, "Could not disable wireless debug port", exception)
            _toastEvents.tryEmit(
                getString("home.wirelessPort.disableFailed", exception.message ?: exception.javaClass.simpleName)
            )
        } finally {
            tcpIpInFlight.set(false)
            _uiState.update { it.copy(tcpIpBusy = false) }
        }
    }

    private suspend fun handleConnectWirelessAddress(address: String, target: IDevice) {
        if (DeviceManager.device.value !== target) return
        if (!tcpIpInFlight.compareAndSet(false, true)) return
        _uiState.update { it.copy(tcpIpBusy = true) }
        try {
            val output = DeviceManager.connectWireless(address)
            _toastEvents.tryEmit(getString("wireless.connect.success", output))
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.e(TAG, "Could not connect wireless address $address", exception)
            _toastEvents.tryEmit(
                getString("home.wirelessPort.connectFailed", exception.message ?: exception.javaClass.simpleName)
            )
        } finally {
            tcpIpInFlight.set(false)
            _uiState.update { it.copy(tcpIpBusy = false) }
        }
    }

    private suspend fun handleRefreshWirelessPort(target: IDevice) {
        val seq = tcpIpSettingSeq.get()
        val (status, freshIp) = coroutineScope {
            val statusDeferred = async { DeviceOperate.queryTcpIpPort(target) }
            val ipDeferred = async {
                runCatching { ipAddress(target) }
                    .onFailure { if (it is CancellationException) throw it }
                    .getOrNull()
            }
            statusDeferred.await() to ipDeferred.await()
        }
        if (DeviceManager.device.value !== target || tcpIpSettingSeq.get() != seq) return
        _uiState.update { current ->
            if (current.device === target && tcpIpSettingSeq.get() == seq) {
                val updatedIp = when {
                    freshIp != null && freshIp.isNotBlank() -> freshIp
                    freshIp != null && status != TcpIpPortStatus.Unknown -> freshIp
                    else -> current.ipAddress
                }
                current.copy(
                    tcpIpStatus = status,
                    ipAddress = updatedIp
                )
            } else {
                current
            }
        }
    }

    private suspend fun queryTcpIpStatusWithRetry(device: IDevice, attempts: Int = 2): TcpIpPortStatus {
        repeat(attempts) { index ->
            if (DeviceManager.device.value !== device) return TcpIpPortStatus.Unknown
            val status = DeviceOperate.queryTcpIpPort(device)
            if (status != TcpIpPortStatus.Unknown) return status
            if (index + 1 < attempts) delay(400)
        }
        return TcpIpPortStatus.Unknown
    }

    private suspend fun reconcileTcpIpPort(targetSerial: String, seq: Long) {
        repeat(4) {
            delay(500)
            if (tcpIpSettingSeq.get() != seq) return
            val active = DeviceManager.device.value ?: return@repeat
            if (active.serialNumber != targetSerial) return@repeat
            when (val status = DeviceOperate.queryTcpIpPort(active)) {
                is TcpIpPortStatus.Enabled, TcpIpPortStatus.Disabled -> {
                    _uiState.update { current ->
                        if (current.device?.serialNumber == targetSerial && tcpIpSettingSeq.get() == seq) {
                            current.copy(tcpIpStatus = status)
                        } else {
                            current
                        }
                    }
                    return
                }
                TcpIpPortStatus.Unknown -> Unit
            }
        }
    }

    private suspend fun handleAction(action: HomeAction, target: IDevice, settingSeq: Long) {
        when (action) {
            HomeAction.CURRENT_ACTIVITY -> handleFindCurrentActivity(target)
            HomeAction.REBOOT -> DeviceOperate.reboot(target)
            HomeAction.SCREENSHOT -> handleScreenShot(target)
            HomeAction.WIFI_ADB -> handleEnableWirelessPort(uiState.value.rememberedWirelessPort, target)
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
