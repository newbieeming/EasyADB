package me.newbieeming.base

import androidx.lifecycle.ViewModel
import me.newbieeming.Config
import me.newbieeming.locale.PropertiesLocalization
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

abstract class BaseViewModel<T> : ViewModel() {
    protected val strings =
        PropertiesLocalization.create(Config.STRINGS_NAME)

    protected abstract val _uiState: MutableStateFlow<T>
    val uiState by lazy { _uiState.asStateFlow() }

    fun getString(key: String) = strings.get(key)
    fun getString(key: String, vararg args: Any) = strings.get(key, *args)
}
