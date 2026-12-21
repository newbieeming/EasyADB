package me.newbieeming.screen.debug

import androidx.lifecycle.viewModelScope
import com.android.ddmlib.IDevice
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import me.newbieeming.base.BaseViewModel
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.ddmlib.DeviceOperate
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_BROADCAST_LAST_ACTION
import me.newbieeming.util.PreferencesUtil.PREFERENCES_BROADCAST_PROFILES
import me.newbieeming.util.PreferencesUtil.PREFERENCES_BROADCAST_RECEIVE_FILTER
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private const val BROADCAST_POLL_INTERVAL_MS = 1200L
private const val BROADCAST_HISTORY_LIMIT = 1000
private val BROADCAST_TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss")

internal class BroadcastViewModel : BaseViewModel<BroadcastUiState>() {
    private val gson = Gson()
    private val profileMap = loadProfiles()
    private val seenSignatures = mutableSetOf<String>()
    private var pollingJob: Job? = null
    private var sendJob: Job? = null
    override val _uiState = MutableStateFlow(loadInitialState())
    init {
        viewModelScope.launch {
            DeviceManager.device.collectLatest { device ->
                pollingJob?.cancel()
                pollingJob = null
                sendJob?.cancel()
                sendJob = null
                seenSignatures.clear()
                _uiState.update {
                    it.copy(
                        device = device,
                        listening = false,
                        received = emptyList(),
                        receiveError = null,
                        sending = false,
                        sendResult = null,
                        sendSucceeded = null,
                        validationError = null
                    )
                }
            }
        }
    }
    fun updateAction(value: String) {
        val current = _uiState.value
        if (current.action.trim() == value.trim()) {
            _uiState.value = current.copy(action = value).withPreview()
            return
        }
        // 切换 Action 前保存旧条目；连续输入前缀只更新当前文本，不写入预设列表。
        if (shouldPersistOnActionSwitch(current)) {
            saveProfile(current)
        }
        val key = value.trim()
        val profile = profileMap[key]
        _uiState.value = current.copy(
            action = value,
            extras = profile?.extras.orEmpty(),
            advanced = profile?.advanced ?: BroadcastAdvancedOptions(),
            favorite = profile?.favorite ?: false,
            profiles = sortedProfiles(),
            validationError = null,
            sendResult = null,
            sendSucceeded = null
        ).withPreview()
        PreferencesUtil.set(PREFERENCES_BROADCAST_LAST_ACTION, key)
    }

    fun selectPreset(action: String) {
        val key = action.trim()
        if (key.isEmpty() || key == _uiState.value.action.trim()) return
        if (shouldPersistOnActionSwitch(_uiState.value)) {
            saveProfile(_uiState.value)
        }
        val profile = profileMap[key] ?: return
        _uiState.update {
            it.copy(
                action = profile.action,
                extras = profile.extras,
                advanced = profile.advanced,
                favorite = profile.favorite,
                profiles = sortedProfiles(),
                validationError = null,
                sendResult = null,
                sendSucceeded = null
            ).withPreview()
        }
        PreferencesUtil.set(PREFERENCES_BROADCAST_LAST_ACTION, key)
    }

    fun deletePreset(action: String) {
        val key = action.trim()
        if (key.isEmpty() || profileMap.remove(key) == null) return
        persistProfiles()
        _uiState.update {
            it.copy(
                favorite = if (it.action.trim() == key) false else it.favorite,
                profiles = sortedProfiles()
            )
        }
    }

    fun toggleFavorite() {
        val current = _uiState.value
        if (current.action.isBlank()) return
        commitEditor(current.copy(favorite = !current.favorite))
    }

    fun addExtra() {
        val current = _uiState.value
        commitEditor(current.copy(extras = current.extras + BroadcastExtra()))
    }

    fun updateExtra(index: Int, extra: BroadcastExtra) {
        val current = _uiState.value
        if (index !in current.extras.indices) return
        commitEditor(
            current.copy(
                extras = current.extras.mapIndexed { itemIndex, item ->
                    if (itemIndex == index) extra else item
                }
            )
        )
    }

    fun removeExtra(index: Int) {
        val current = _uiState.value
        if (index !in current.extras.indices) return
        commitEditor(
            current.copy(
                extras = current.extras.filterIndexed { itemIndex, _ -> itemIndex != index }
            )
        )
    }

    fun updateAdvanced(options: BroadcastAdvancedOptions) {
        commitEditor(_uiState.value.copy(advanced = options))
    }

    fun updateFilterQuery(query: String) {
        PreferencesUtil.set(PREFERENCES_BROADCAST_RECEIVE_FILTER, query)
        _uiState.update { it.copy(filterQuery = query) }
    }

    fun toggleListening() {
        if (_uiState.value.listening) {
            stopListening()
            return
        }
        startListening()
    }

    fun clearReceived() {
        _uiState.update { it.copy(received = emptyList(), receiveError = null) }
    }

    fun sendBroadcast() {
        val current = _uiState.value
        if (current.sending) return
        val device = current.device ?: return
        val command = try {
            validateAndBuildBroadcastCommand(current.action, current.extras, current.advanced)
        } catch (exception: IllegalArgumentException) {
            val message = exception.message.orEmpty()
            _uiState.update {
                it.copy(validationError = message, sendResult = message, sendSucceeded = false)
            }
            return
        }
        saveProfile(current)
        PreferencesUtil.set(PREFERENCES_BROADCAST_LAST_ACTION, current.action.trim())
        _uiState.update {
            it.copy(
                profiles = sortedProfiles(),
                sending = true,
                validationError = null,
                sendResult = null,
                sendSucceeded = null,
                commandPreview = command.preview
            )
        }
        sendJob?.cancel()
        sendJob = viewModelScope.launch {
            try {
                val output = DeviceOperate.sendBroadcast(command.command, device)
                if (!isCurrentDevice(device)) return@launch
                val result = output.lineSequence()
                    .map { it.trim() }
                    .filter(String::isNotEmpty)
                    .toList()
                    .takeLast(2)
                    .joinToString(" · ")
                    .ifBlank { getString("broadcast.sent") }
                    .take(500)
                _uiState.update {
                    it.copy(sending = false, sendResult = result, sendSucceeded = true)
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                if (!isCurrentDevice(device)) return@launch
                _uiState.update {
                    it.copy(
                        sending = false,
                        sendResult = exception.message?.takeIf(String::isNotBlank)
                            ?: getString("broadcast.send.failed"),
                        sendSucceeded = false
                    )
                }
            }
        }
    }

    private fun startListening() {
        val device = _uiState.value.device ?: return
        pollingJob?.cancel()
        seenSignatures.clear()
        _uiState.update { it.copy(listening = true, receiveError = null) }
        pollingJob = viewModelScope.launch {
            var baselineCaptured = false
            while (isActive) {
                try {
                    val output = DeviceOperate.dumpBroadcastHistory(device)
                    if (!isCurrentDevice(device)) return@launch
                    val items = parseDumpsysBroadcasts(
                        output,
                        LocalTime.now().format(BROADCAST_TIME_FORMATTER)
                    )
                    if (!baselineCaptured) {
                        // 首轮轮询只建立已有广播基线，后续按去序号指纹筛选新增事件。
                        seenSignatures.addAll(items.map(ReceivedBroadcastItem::signature))
                        baselineCaptured = true
                        _uiState.update { it.copy(receiveError = null) }
                    } else {
                        val incoming = items.asReversed()
                            .distinctBy(ReceivedBroadcastItem::signature)
                            .filterNot { it.signature in seenSignatures }
                        seenSignatures.addAll(items.map(ReceivedBroadcastItem::signature))
                        if (incoming.isNotEmpty()) {
                            _uiState.update {
                                it.copy(
                                    received = (it.received + incoming).takeLast(BROADCAST_HISTORY_LIMIT),
                                    receiveError = null
                                )
                            }
                        } else if (_uiState.value.receiveError != null) {
                            _uiState.update { it.copy(receiveError = null) }
                        }
                    }
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: Exception) {
                    if (!isCurrentDevice(device)) return@launch
                    _uiState.update {
                        it.copy(
                            receiveError = exception.message?.takeIf(String::isNotBlank)
                                ?: getString("broadcast.receive.failed")
                        )
                    }
                }
                delay(BROADCAST_POLL_INTERVAL_MS)
            }
        }
    }

    private fun stopListening() {
        pollingJob?.cancel()
        pollingJob = null
        _uiState.update { it.copy(listening = false) }
    }

    private fun commitEditor(next: BroadcastUiState) {
        val key = next.action.trim()
        if (key.isNotEmpty()) {
            // Extras 与高级选项只写入当前 Action 的独立配置，避免不同 Action 的参数互相污染。
            profileMap[key] = BroadcastActionProfile(
                action = key,
                extras = next.extras,
                advanced = next.advanced,
                favorite = next.favorite,
                updatedAt = System.currentTimeMillis()
            )
            persistProfiles()
        }
        _uiState.value = next.copy(profiles = sortedProfiles()).withPreview()
    }

    private fun shouldPersistOnActionSwitch(state: BroadcastUiState): Boolean {
        val key = state.action.trim()
        if (key.isEmpty()) return false
        return key in profileMap ||
            state.favorite ||
            state.extras.isNotEmpty() ||
            state.advanced.packageName.isNotBlank() ||
            state.advanced.component.isNotBlank() ||
            state.advanced.flags.isNotBlank() ||
            state.advanced.user.isNotBlank()
    }

    private fun saveProfile(state: BroadcastUiState) {
        val key = state.action.trim()
        if (key.isEmpty()) return
        profileMap[key] = BroadcastActionProfile(
            action = key,
            extras = state.extras,
            advanced = state.advanced,
            favorite = state.favorite,
            updatedAt = System.currentTimeMillis()
        )
        persistProfiles()
    }

    private fun persistProfiles() {
        PreferencesUtil.set(PREFERENCES_BROADCAST_PROFILES, gson.toJson(sortedProfiles()))
    }

    private fun sortedProfiles(): List<BroadcastActionProfile> =
        profileMap.values.sortedWith(
            compareByDescending<BroadcastActionProfile> { it.favorite }
                .thenByDescending { it.updatedAt }
                .thenBy { it.action.lowercase() }
        )

    private fun loadProfiles(): MutableMap<String, BroadcastActionProfile> {
        val json = PreferencesUtil.get(PREFERENCES_BROADCAST_PROFILES, "")
        if (json.isBlank()) return mutableMapOf()
        val type = object : TypeToken<List<BroadcastActionProfile>>() {}.type
        return runCatching {
            gson.fromJson<List<BroadcastActionProfile>>(json, type)
                .orEmpty()
                .filter { it.action.isNotBlank() }
                .associateByTo(mutableMapOf()) { it.action.trim() }
        }.getOrElse { mutableMapOf() }
    }

    private fun loadInitialState(): BroadcastUiState {
        val lastAction = PreferencesUtil.get(PREFERENCES_BROADCAST_LAST_ACTION, "")
        val action = lastAction.trim().ifEmpty { sortedProfiles().firstOrNull()?.action.orEmpty() }
        val profile = profileMap[action]
        return BroadcastUiState(
            device = DeviceManager.device.value,
            action = profile?.action ?: action,
            extras = profile?.extras.orEmpty(),
            advanced = profile?.advanced ?: BroadcastAdvancedOptions(),
            favorite = profile?.favorite ?: false,
            profiles = sortedProfiles(),
            filterQuery = PreferencesUtil.get(PREFERENCES_BROADCAST_RECEIVE_FILTER, "")
        ).withPreview()
    }

    private fun BroadcastUiState.withPreview(): BroadcastUiState {
        val preview = try {
            validateAndBuildBroadcastCommand(action, extras, advanced).preview
        } catch (_: IllegalArgumentException) {
            null
        }
        return copy(commandPreview = preview)
    }

    private fun isCurrentDevice(device: IDevice): Boolean =
        DeviceManager.device.value === device && _uiState.value.device === device

    override fun onCleared() {
        pollingJob?.cancel()
        sendJob?.cancel()
        super.onCleared()
    }
}
