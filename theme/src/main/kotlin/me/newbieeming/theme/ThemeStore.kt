package me.newbieeming.theme

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import me.newbieeming.theme.json.CustomThemeJsonCodec
import me.newbieeming.theme.json.ThemeJsonError
import me.newbieeming.theme.json.ThemePackageCodec
import me.newbieeming.theme.json.ThemePackageParseResult
import me.newbieeming.theme.json.ThemeParseResult
import me.newbieeming.theme.ui.ThemeAssetImageCache
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption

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

sealed interface ThemeExportPayload {
    data class JsonContent(val suggestedName: String, val content: String) : ThemeExportPayload

    data class ZipArchive(val suggestedName: String, val bytes: ByteArray) : ThemeExportPayload {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is ZipArchive) return false
            return suggestedName == other.suggestedName && bytes.contentEquals(other.bytes)
        }

        override fun hashCode(): Int {
            var result = suggestedName.hashCode()
            result = 31 * result + bytes.contentHashCode()
            return result
        }
    }
}

class ThemeStore(
    private val preferences: ThemePreferencesStore,
    private val repository: CustomThemeRepository
) {
    private companion object {
        const val MAX_ZIP_FILE_BYTES = 18 * 1024 * 1024
        const val ZIP_EXTENSION = "zip"
        const val JSON_EXTENSION = "json"
        const val TEMPLATE_ID_MAX_BASE_LENGTH = 36
        const val ZIP_HEADER_PROBE_BYTES = 4
    }

    // ioLock 串行化磁盘持久化，stateLock 保护内存状态更新，避免 UI 切换等待磁盘 IO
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

    /**
     * 导入纯文本 JSON 主题配置，超过 256 KiB 或引用图片素材时返回对应解析错误
     *
     * @param json 主题 JSON 字符串
     * @param activate 导入成功后是否立即切换为当前主题
     * @return 导入结果
     */
    fun importThemeJson(json: String, activate: Boolean = true): ThemeImportResult = synchronized(ioLock) {
        if (json.length > ThemePackageCodec.MAX_THEME_JSON_BYTES ||
            json.toByteArray(Charsets.UTF_8).size > ThemePackageCodec.MAX_THEME_JSON_BYTES
        ) {
            return@synchronized ThemeImportResult.ParseFailure(
                ThemeJsonError.PackageTooLarge("Theme JSON exceeds ${ThemePackageCodec.MAX_THEME_JSON_BYTES} bytes")
            )
        }
        when (val parsed = CustomThemeJsonCodec.parse(json)) {
            is ThemeParseResult.Failure -> ThemeImportResult.ParseFailure(parsed.error)
            is ThemeParseResult.Success -> persistAndApplyTheme(activate) {
                repository.save(parsed.theme)
                parsed.theme
            }
        }
    }

    /**
     * 导入 ZIP 主题包，自动校验布局、图片完整性与尺寸上限并持久化
     *
     * @param zipBytes ZIP 文件字节数组
     * @param activate 导入成功后是否立即切换为当前主题
     * @return 导入结果
     */
    fun importThemeZip(zipBytes: ByteArray, activate: Boolean = true): ThemeImportResult = synchronized(ioLock) {
        when (val parsed = ThemePackageCodec.parseZip(zipBytes)) {
            is ThemePackageParseResult.Failure -> ThemeImportResult.ParseFailure(parsed.error)
            is ThemePackageParseResult.Success -> persistAndApplyTheme(activate) {
                if (parsed.theme.hasAssets || parsed.assets.isNotEmpty()) {
                    repository.savePackage(parsed.theme, parsed.assets)
                } else {
                    repository.save(parsed.theme)
                    parsed.theme
                }
            }
        }
    }

    /**
     * 从本地文件读取并导入主题，根据扩展名或 PK 魔数自动识别 ZIP 与 JSON
     *
     * @param file 用户选择的 .json 或 .zip 主题文件
     * @param activate 导入成功后是否立即切换为当前主题
     * @return 导入结果
     */
    fun importThemeFile(file: File, activate: Boolean = true): ThemeImportResult {
        val path = file.toPath()
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
            return ThemeImportResult.StorageFailure("Theme file not found: ${file.name}")
        }
        val treatAsZip = try {
            file.extension.equals(ZIP_EXTENSION, ignoreCase = true) || hasZipMagic(path)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return ThemeImportResult.StorageFailure(e.message ?: e.javaClass.simpleName)
        }

        val maxBytes = if (treatAsZip) MAX_ZIP_FILE_BYTES else ThemePackageCodec.MAX_THEME_JSON_BYTES
        val bytes = try {
            if (Files.size(path) > maxBytes) {
                return ThemeImportResult.ParseFailure(
                    ThemeJsonError.PackageTooLarge("Theme file exceeds $maxBytes bytes")
                )
            }
            Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS).use { stream ->
                ThemePackageCodec.readBoundedStream(stream, maxBytes)
            } ?: return ThemeImportResult.ParseFailure(
                ThemeJsonError.PackageTooLarge("Theme file exceeds $maxBytes bytes")
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return ThemeImportResult.StorageFailure(e.message ?: e.javaClass.simpleName)
        }

        return if (treatAsZip) {
            importThemeZip(bytes, activate)
        } else {
            importThemeJson(bytes.toString(Charsets.UTF_8), activate)
        }
    }

    fun deleteCustomTheme(themeId: String): ThemeDeleteResult = synchronized(ioLock) {
        if (builtInThemeById(themeId) != null) return@synchronized ThemeDeleteResult.NotFound
        val existingTheme = synchronized(stateLock) {
            _customThemes.value.firstOrNull { it.id == themeId }
        } ?: return@synchronized ThemeDeleteResult.NotFound

        val result = repository.delete(themeId)
        if (result is ThemeDeleteResult.Failed) {
            return@synchronized result
        }

        val keepKeys = synchronized(stateLock) {
            val remaining = _customThemes.value.filterNot { it.id == themeId }
            _customThemes.value = remaining
            if (_selectedThemeId.value == themeId) {
                val fallback = builtInThemeDefinition(ThemePreset.PrecisionRuled)
                preferences.setSelectedThemeId(fallback.id)
                _selectedThemeId.value = fallback.id
                _activeTheme.value = fallback
            }
            collectAllCacheKeys(remaining)
        }
        evictUnusedCacheKeys(existingTheme, keepKeys)
        ThemeDeleteResult.Deleted
    }

    /**
     * 导出指定主题的 JSON 文本
     *
     * @param themeId 目标主题 ID
     * @param resolvedName 可选展示名称
     * @param resolvedDescription 可选描述文案
     * @param exportId 可选导出 ID
     * @param stripImageAssets 为 true 时剥离图片素材字段以便粘贴导入
     * @return 序列化 JSON 文本，主题不存在时返回 null
     */
    fun exportThemeJson(
        themeId: String,
        resolvedName: String? = null,
        resolvedDescription: String? = null,
        exportId: String? = null,
        stripImageAssets: Boolean = false
    ): String? {
        val theme = synchronized(stateLock) {
            findTheme(themeId, _customThemes.value)
        } ?: return null
        return CustomThemeJsonCodec.encode(
            theme = theme,
            resolvedName = resolvedName ?: theme.name,
            resolvedDescription = resolvedDescription ?: theme.description,
            exportId = exportId,
            stripImageAssets = stripImageAssets
        )
    }

    /**
     * 导出指定主题，含图片素材时在 ioLock 下打包为 ZIP 避免并发修改导致读取竞态
     *
     * @param themeId 目标主题 ID
     * @param resolvedName 可选展示名称
     * @param resolvedDescription 可选描述文案
     * @param exportId 可选导出 ID
     * @return 导出载体对象，主题不存在时返回 null
     */
    fun exportThemePackage(
        themeId: String,
        resolvedName: String? = null,
        resolvedDescription: String? = null,
        exportId: String? = null
    ): ThemeExportPayload? = synchronized(ioLock) {
        val theme = synchronized(stateLock) {
            findTheme(themeId, _customThemes.value)
        } ?: return@synchronized null
        val name = resolvedName ?: theme.name
        val description = resolvedDescription ?: theme.description
        val safeStem = CustomThemeJsonCodec.safeFileKey(exportId ?: theme.id)
        if (theme.hasAssets) {
            val zipBytes = ThemePackageCodec.encodeZip(
                theme = theme,
                resolvedName = name,
                resolvedDescription = description,
                exportId = exportId
            )
            ThemeExportPayload.ZipArchive(suggestedName = "$safeStem.$ZIP_EXTENSION", bytes = zipBytes)
        } else {
            val json = CustomThemeJsonCodec.encode(
                theme = theme,
                resolvedName = name,
                resolvedDescription = description,
                exportId = exportId,
                stripImageAssets = false
            )
            ThemeExportPayload.JsonContent(suggestedName = "$safeStem.$JSON_EXTENSION", content = json)
        }
    }

    fun uniqueTemplateId(baseThemeId: String): String {
        val existingIds = synchronized(stateLock) {
            _customThemes.value.mapTo(hashSetOf()) { it.id }
        }
        val bareBase = CustomThemeJsonCodec
            .normalizeCustomId(baseThemeId, baseThemeId)
            .removePrefix(CustomThemeJsonCodec.CUSTOM_ID_PREFIX)
        val trimmedBase = bareBase.take(TEMPLATE_ID_MAX_BASE_LENGTH).trimEnd('-', '_').ifEmpty { "theme" }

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
        ThemeAssetImageCache.clear()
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
        ThemeAssetImageCache.clear()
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

    private fun hasZipMagic(path: java.nio.file.Path): Boolean {
        val header = ByteArray(ZIP_HEADER_PROBE_BYTES)
        val read = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS).use { stream ->
            var offset = 0
            while (offset < header.size) {
                val count = stream.read(header, offset, header.size - offset)
                if (count < 0) break
                offset += count
            }
            offset
        }
        return read == ZIP_HEADER_PROBE_BYTES && ThemePackageCodec.isZipHeader(header)
    }

    private fun persistAndApplyTheme(
        activate: Boolean,
        persist: () -> ThemeDefinition
    ): ThemeImportResult {
        val finalized = try {
            persist()
        } catch (e: ThemeManifestTooLargeException) {
            return ThemeImportResult.ParseFailure(
                ThemeJsonError.PackageTooLarge(e.message ?: "Theme JSON exceeds limit")
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return ThemeImportResult.StorageFailure(e.message ?: e.javaClass.simpleName)
        }
        return applyImportedTheme(finalized, activate)
    }

    private fun applyImportedTheme(imported: ThemeDefinition, activate: Boolean): ThemeImportResult.Success {
        val (previousTheme, keepKeys) = synchronized(stateLock) {
            val previous = _customThemes.value.firstOrNull { it.id == imported.id }
            val updatedList = _customThemes.value.filterNot { it.id == imported.id } + imported
            _customThemes.value = updatedList
            if (activate || _selectedThemeId.value == imported.id) {
                preferences.setSelectedThemeId(imported.id)
                _selectedThemeId.value = imported.id
                _activeTheme.value = imported
            }
            previous to collectAllCacheKeys(updatedList)
        }
        if (previousTheme != null) {
            evictUnusedCacheKeys(previousTheme, keepKeys)
        }
        return ThemeImportResult.Success(imported, replaced = previousTheme != null)
    }

    private fun collectAllCacheKeys(customs: List<ThemeDefinition>): Set<String> {
        val keys = hashSetOf<String>()
        for (theme in builtInThemes + customs) {
            collectThemeCacheKeys(theme, keys)
        }
        return keys
    }

    private fun collectThemeCacheKeys(theme: ThemeDefinition, target: MutableSet<String>) {
        for (source in ThemePackageCodec.collectAssetSources(theme.light.atmosphere)) {
            target.add(source.cacheKey)
        }
        for (source in ThemePackageCodec.collectAssetSources(theme.dark.atmosphere)) {
            target.add(source.cacheKey)
        }
    }

    private fun evictUnusedCacheKeys(oldTheme: ThemeDefinition, keepKeys: Set<String>) {
        val oldKeys = hashSetOf<String>()
        collectThemeCacheKeys(oldTheme, oldKeys)
        val staleKeys = oldKeys - keepKeys
        if (staleKeys.isNotEmpty()) {
            ThemeAssetImageCache.evict { it in staleKeys }
        }
    }
}
