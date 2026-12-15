package me.newbieeming.screen.customer

import androidx.lifecycle.viewModelScope
import com.android.ddmlib.IDevice
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.dialogs.openFilePicker
import io.github.vinceglb.filekit.dialogs.openFileSaver
import io.github.vinceglb.filekit.path
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.newbieeming.Config
import me.newbieeming.appStorageAbsolutePath
import me.newbieeming.base.BaseViewModel
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.ddmlib.DeviceOperate
import me.newbieeming.ddmlib.Log
import me.newbieeming.locale.PropertiesLocalization
import me.newbieeming.screen.customer.entity.*
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_DEBUG_SHORTCUT_INPUTS
import java.io.File
import java.util.Locale

class CustomerViewModel : BaseViewModel<CustomerUiState>() {

    companion object {

        private const val TAG = "CustomerViewModel"

        // 类型映射
        private val typeMap = mapOf(
            FastBroadType.INPUT_SEND to InputSendData::class.java,
            FastBroadType.BUTTON_GROUP to ButtonGroupData::class.java,
            FastBroadType.SHELL_SEND to ShellSendData::class.java
        )
    }

    override val _uiState: MutableStateFlow<CustomerUiState> = MutableStateFlow(CustomerUiState())
    private val configFile = File(appStorageAbsolutePath, "config.json")
    private val gson = Gson()
    private val legacyDefaults by lazy {
        // Older versions copied the Simplified Chinese defaults to the user directory.
        val chinese = PropertiesLocalization.create(Config.STRINGS_NAME, Locale.SIMPLIFIED_CHINESE)
        getDefaultConfig(chinese::get)
    }

    init {
        _uiState.update { it.copy(inputValues = loadInputValues()) }
        loadConfig()
    }

    fun onEvent(event: CustomerUiEvent) {
        val target = DeviceManager.device.value
        if (event is CustomerUiEvent.UI) {
            handleUIEvent(event)
            return
        }
        viewModelScope.launch {
            when (event) {
                is CustomerUiEvent.Config -> handleConfigEvent(event)
                is CustomerUiEvent.Command -> if (target != null && DeviceManager.device.value === target) {
                    handleCommandEvent(event, target)
                }
                is CustomerUiEvent.UI -> Unit
            }
        }
    }

    private suspend fun handleConfigEvent(event: CustomerUiEvent.Config) {
        when (event) {
            is CustomerUiEvent.Config.Refresh -> loadConfig()
            is CustomerUiEvent.Config.Export -> handleExportConfig()
            is CustomerUiEvent.Config.Import -> handleImportConfig()
        }
    }

    private suspend fun handleCommandEvent(event: CustomerUiEvent.Command, target: IDevice) {
        when (event) {
            is CustomerUiEvent.Command.Execute -> handleExecuteCommand(event.cmd, target)
        }
    }

    private fun handleUIEvent(event: CustomerUiEvent.UI) {
        when (event) {
            is CustomerUiEvent.UI.UpdateInputValue -> handleUpdateInputValue(event.uuid, event.value)
            is CustomerUiEvent.UI.Toast -> handleToast(event.message)
        }
    }

    private fun loadConfig() {
        var toastMessage = ""
        val configList = runCatching {
            if (!configFile.exists()) {
                return@runCatching getDefaultConfig()
            }

            val saved = parseConfig(configFile.readText())
            if (saved.isEmpty()) {
                toastMessage = getString("customer.config.empty")
            }
            if (saved.isEmpty() || saved == legacyDefaults) getDefaultConfig() else saved
        }.onFailure {
            Log.e(TAG, "Error: ${it.message}")
            toastMessage = getString("customer.config.load.failed")
        }.getOrNull() ?: getDefaultConfig()

        _uiState.value = _uiState.value.copy(
            configList = configList,
            toast = toastMessage
        )
        Log.e(TAG, "loadConfig finished, toast: $toastMessage")
    }

    private fun parseConfig(json: String): List<BaseFastBroadData> {
        val entries: List<Map<String, Any>> =
            gson.fromJson(json, object : TypeToken<List<Map<String, Any>>>() {}.type)
        return entries.mapIndexed { index, entry ->
            val dataClass = requireNotNull(typeMap[entry["type"]])
            gson.fromJson(gson.toJson(entry), dataClass).apply {
                val rawUuid = entry["uuid"] as? String
                if (rawUuid.isNullOrBlank()) {
                    // Use index-based fallback ID so persisted input values survive app restarts.
                    uuid = "${type}-$index"
                }
            }
        }
    }

    private suspend fun handleExportConfig() {
        withContext(Dispatchers.IO) {
            try {
                val file = FileKit.openFileSaver(
                    extension = "json",
                    suggestedName = "config"
                )

                if (file != null) {
                    val saved = configFile.takeIf(File::exists)?.readText()
                    val configContent = saved?.takeUnless {
                        runCatching { parseConfig(it) }.getOrNull() == legacyDefaults
                    } ?: gson.toJson(getDefaultConfig())
                    File(file.path).writeText(configContent)
                    _uiState.value = _uiState.value.copy(toast = getString("customer.export.success"))
                }
            } catch (e: Exception) {
                e.printStackTrace()
                _uiState.value = _uiState.value.copy(toast = "${getString("customer.export.failed")}: ${e.message}")
            }
        }
    }

    private suspend fun handleImportConfig() {
        withContext(Dispatchers.IO) {
            try {
                val file = FileKit.openFilePicker(
                    title = getString("customer.import.title")
                ) ?: return@withContext

                val configJson = File(file.path).readText()

                // Validate and parse config
                val validationResult = validateConfigJson(configJson)
                if (!validationResult.isValid) {
                    _uiState.value = _uiState.value.copy(toast = validationResult.errorMessage!!)
                    return@withContext
                }

                saveConfig(configJson)
                _uiState.value = _uiState.value.copy(toast = getString("customer.import.success"))

            } catch (e: Exception) {
                Log.e(TAG, "Import config failed: ${e.message}")
                _uiState.value = _uiState.value.copy(toast = "${getString("customer.import.failed")}: ${e.message}")
            }
        }
    }

    private fun validateConfigJson(configJson: String): ValidationResult {
        return try {
            val gson = Gson()
            val listMap: List<Map<String, Any>> =
                gson.fromJson(configJson, object : TypeToken<List<Map<String, Any>>>() {}.type)

            if (listMap.isEmpty()) {
                return ValidationResult(false, getString("customer.import.empty"))
            }

            // Validate each item's type and structure
            val parsedList = listMap.mapIndexed { index, itemMap ->
                val type = itemMap["type"]
                val dataClass = typeMap[type]
                    ?: return ValidationResult(false, getString("customer.import.invalid.type"))

                try {
                    gson.fromJson(gson.toJson(itemMap), dataClass)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to parse item at index $index: ${e.message}")
                    return ValidationResult(false, getString("customer.import.invalid.format"))
                }
            }

            if (parsedList.isEmpty()) {
                ValidationResult(false, getString("customer.import.empty"))
            } else {
                ValidationResult(true)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Config validation failed: ${e.message}")
            ValidationResult(false, getString("customer.import.invalid.format"))
        }
    }

    private data class ValidationResult(
        val isValid: Boolean,
        val errorMessage: String? = null
    )

    private fun saveConfig(str: String) {
        configFile.parentFile.mkdirs()
        configFile.writeText(str)
        loadConfig()
    }

    private suspend fun handleExecuteCommand(cmd: String, target: IDevice) {
        try {
            withContext(Dispatchers.IO) {
                if (DeviceManager.device.value === target) {
                    DeviceOperate.shell(cmd.trim().removePrefix("adb shell ").trimStart(), target)
                }
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.e(TAG, "Unable to execute command", exception)
            handleToast("${getString("customer.command.failed")}: ${exception.message.orEmpty()}")
        }
    }

    private fun handleUpdateInputValue(uuid: String?, value: String) {
        if (uuid == null) return
        val updated = _uiState.updateAndGet { state ->
            val next = if (value.isEmpty()) state.inputValues - uuid else state.inputValues + (uuid to value)
            state.copy(inputValues = next)
        }.inputValues
        PreferencesUtil.set(PREFERENCES_DEBUG_SHORTCUT_INPUTS, gson.toJson(updated))
    }

    private fun loadInputValues(): Map<String, String> {
        val raw = PreferencesUtil.get(PREFERENCES_DEBUG_SHORTCUT_INPUTS, "")
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val parsed: Map<String, String> =
                gson.fromJson(raw, object : TypeToken<Map<String, String>>() {}.type)
            parsed.filterValues(String::isNotEmpty)
        }.getOrDefault(emptyMap())
    }

    private fun handleToast(message: String) {
        _uiState.value = _uiState.value.copy(toast = message)
    }

    private fun getDefaultConfig(text: (String) -> String = ::getString): List<BaseFastBroadData> {
        return listOf(
            InputSendData(
                title = text("customer.default.textInput.title"),
                cmd = "input keyboard text \"{action}\"",
                template = "{action}",
                hint = text("customer.default.textInput.hint"),
                btnText = text("customer.default.textInput.btn")
            ),
            ButtonGroupData(
                title = text("customer.default.systemSettings.title"),
                list = listOf(
                    ButtonData(
                        btnText = text("customer.default.systemSettings.home"),
                        cmd = "adb shell am start com.android.settings/com.android.settings.Settings"
                    ),
                    ButtonData(
                        btnText = text("customer.default.systemSettings.wifi"),
                        cmd = "adb shell am start -a android.settings.WIFI_SETTINGS"
                    ),
                    ButtonData(
                        btnText = text("customer.default.systemSettings.bluetooth"),
                        cmd = "adb shell am start -a android.settings.BLUETOOTH_SETTINGS"
                    )
                )
            ),
            ShellSendData(
                title = text("customer.default.shell.title"),
                btnText = text("customer.default.shell.btn"),
                hintText = text("customer.default.shell.hint"),
                minHeight = 270
            )
        ).onEachIndexed { index, item ->
            item.uuid = "${item.type}-$index"
        }
    }
}
