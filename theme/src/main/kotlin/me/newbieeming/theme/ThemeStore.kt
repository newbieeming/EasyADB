package me.newbieeming.theme

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import me.newbieeming.theme.json.CustomThemeJsonCodec
import me.newbieeming.theme.json.ThemeJsonError
import me.newbieeming.theme.json.ThemeParseResult

interface ThemePreferencesStore {
    fun getSelectedThemeId(): String?
    fun setSelectedThemeId(id: String)
    fun getAppearanceMode(): AppearanceMode
    fun setAppearanceMode(mode: AppearanceMode)
}

sealed interface ThemeImportResult {
    data class Success(val theme: ThemeDefinition, val replaced: Boolean) : ThemeImportResult
    data class ParseFailure(val error: ThemeJsonError) : ThemeImportResult
    data class StorageFailure(val detail: String) : ThemeImportResult
}

class ThemeStore(
    private val preferences: ThemePreferencesStore,
    private val repository: CustomThemeRepository
) {
    // ioLock serializes disk persistence operations; stateLock guards fast in-memory updates so UI reads/switches never wait on disk IO.
    private val ioLock = Any()
    private val stateLock = Any()

    val builtInThemes: List<ThemeDefinition> = builtInThemeDefinitions

    private val _customThemes = MutableStateFlow(repository.loadAll())
    val customThemes: StateFlow<List<ThemeDefinition>> = _customThemes.asStateFlow()

    private val _selectedThemeId = MutableStateFlow(resolveInitialThemeId())
    val selectedThemeId: StateFlow<String> = _selectedThemeId.asStateFlow()

    private val _appearanceMode = MutableStateFlow(preferences.getAppearanceMode())
    val appearanceMode: StateFlow<AppearanceMode> = _appearanceMode.asStateFlow()

    private val _activeTheme = MutableStateFlow(resolveTheme(_selectedThemeId.value, _customThemes.value))
    val activeTheme: StateFlow<ThemeDefinition> = _activeTheme.asStateFlow()

    private fun resolveInitialThemeId(): String {
        val saved = preferences.getSelectedThemeId()?.takeIf { it.isNotBlank() }
            ?: return ThemePreset.PrecisionRuled.name
        return if (findTheme(saved, _customThemes.value) != null) {
            saved
        } else {
            ThemePreset.PrecisionRuled.name
        }
    }

    private fun findTheme(id: String, customs: List<ThemeDefinition>): ThemeDefinition? =
        builtInThemeById(id) ?: customs.firstOrNull { it.id == id }

    private fun resolveTheme(id: String, customs: List<ThemeDefinition>): ThemeDefinition =
        findTheme(id, customs) ?: builtInThemeDefinition(ThemePreset.PrecisionRuled)

    fun selectTheme(themeId: String) = synchronized(stateLock) {
        val resolved = findTheme(themeId, _customThemes.value) ?: return@synchronized
        preferences.setSelectedThemeId(resolved.id)
        _selectedThemeId.update { resolved.id }
        _activeTheme.update { resolved }
    }

    fun selectPreset(preset: ThemePreset) {
        selectTheme(preset.name)
    }

    fun setAppearanceMode(mode: AppearanceMode) = synchronized(stateLock) {
        preferences.setAppearanceMode(mode)
        _appearanceMode.update { mode }
    }

    fun importThemeJson(json: String, activate: Boolean = true): ThemeImportResult = synchronized(ioLock) {
        when (val parsed = CustomThemeJsonCodec.parse(json)) {
            is ThemeParseResult.Failure -> ThemeImportResult.ParseFailure(parsed.error)
            is ThemeParseResult.Success -> {
                val imported = parsed.theme
                try {
                    repository.save(imported)
                } catch (e: Exception) {
                    return@synchronized ThemeImportResult.StorageFailure(e.message ?: e.javaClass.simpleName)
                }
                val existed = synchronized(stateLock) {
                    val alreadyPresent = _customThemes.value.any { it.id == imported.id }
                    val updatedList = _customThemes.value
                        .filterNot { it.id == imported.id } + imported
                    _customThemes.value = updatedList
                    if (activate || _selectedThemeId.value == imported.id) {
                        preferences.setSelectedThemeId(imported.id)
                        _selectedThemeId.value = imported.id
                        _activeTheme.value = imported
                    }
                    alreadyPresent
                }
                ThemeImportResult.Success(imported, replaced = existed)
            }
        }
    }

    fun deleteCustomTheme(themeId: String): ThemeDeleteResult = synchronized(ioLock) {
        if (builtInThemeById(themeId) != null) return@synchronized ThemeDeleteResult.NotFound
        val existedInMemory = synchronized(stateLock) {
            _customThemes.value.any { it.id == themeId }
        }
        if (!existedInMemory) return@synchronized ThemeDeleteResult.NotFound

        val result = repository.delete(themeId)
        if (result is ThemeDeleteResult.Failed) {
            return@synchronized result
        }

        synchronized(stateLock) {
            val remaining = _customThemes.value.filterNot { it.id == themeId }
            _customThemes.value = remaining
            if (_selectedThemeId.value == themeId) {
                val fallback = builtInThemeDefinition(ThemePreset.PrecisionRuled)
                preferences.setSelectedThemeId(fallback.id)
                _selectedThemeId.value = fallback.id
                _activeTheme.value = fallback
            }
        }
        ThemeDeleteResult.Deleted
    }

    fun exportThemeJson(
        themeId: String,
        resolvedName: String? = null,
        resolvedDescription: String? = null,
        exportId: String? = null
    ): String? {
        val theme = synchronized(stateLock) {
            findTheme(themeId, _customThemes.value)
        } ?: return null
        return CustomThemeJsonCodec.encode(
            theme = theme,
            resolvedName = resolvedName ?: theme.name,
            resolvedDescription = resolvedDescription ?: theme.description,
            exportId = exportId
        )
    }

    fun uniqueTemplateId(baseThemeId: String): String {
        val existingIds = synchronized(stateLock) {
            _customThemes.value.mapTo(hashSetOf()) { it.id }
        }
        val bareBase = CustomThemeJsonCodec
            .normalizeCustomId(baseThemeId, baseThemeId)
            .removePrefix(CustomThemeJsonCodec.CUSTOM_ID_PREFIX)
        val trimmedBase = bareBase.take(36).trimEnd('-', '_').ifEmpty { "theme" }

        var index = 1
        while (true) {
            val candidateBare = if (index == 1) "$trimmedBase-custom" else "$trimmedBase-custom-$index"
            val canonical = CustomThemeJsonCodec.normalizeCustomId(candidateBare, candidateBare)
            if (canonical !in existingIds) {
                return canonical.removePrefix(CustomThemeJsonCodec.CUSTOM_ID_PREFIX)
            }
            index++
        }
    }

    fun reloadCustomThemes() = synchronized(ioLock) {
        val reloaded = repository.loadAll()
        synchronized(stateLock) {
            _customThemes.value = reloaded
            val resolved = resolveTheme(_selectedThemeId.value, reloaded)
            if (_selectedThemeId.value != resolved.id) {
                preferences.setSelectedThemeId(resolved.id)
                _selectedThemeId.value = resolved.id
            }
            _activeTheme.value = resolved
        }
    }

    fun clearAllCustomThemes(): Boolean = synchronized(ioLock) {
        val cleared = repository.clearAll()
        val remaining = repository.loadAll()
        synchronized(stateLock) {
            _customThemes.value = remaining
            val resolved = resolveTheme(_selectedThemeId.value, remaining)
            if (_selectedThemeId.value != resolved.id) {
                preferences.setSelectedThemeId(resolved.id)
                _selectedThemeId.value = resolved.id
            }
            _activeTheme.value = resolved
        }
        cleared
    }
}
