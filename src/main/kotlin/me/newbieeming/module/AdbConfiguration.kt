package me.newbieeming.module

import me.newbieeming.customerAdbAbsolutePath
import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.model.Environment
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_ADB_SOURCE
import me.newbieeming.util.PreferencesUtil.PREFERENCES_CUSTOMER_ADB_PATH
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SYSTEM_ADB_EXECUTABLE

internal object AdbConfiguration {
    val environment: Environment
        get() = Environment.fromSourceName(PreferencesUtil.get(PREFERENCES_ADB_SOURCE, Environment.System.name))

    fun initialize(
        targetEnv: Environment = environment,
        customPathOverride: String? = null,
        reuseSystemPath: Boolean = true
    ): Boolean {
        val resolvedSelection = when (targetEnv) {
            Environment.System -> Environment.SYSTEM_ADB
            Environment.Managed -> ManagedTools.installedPath(ManagedTool.PlatformTools).orEmpty()
            Environment.Custom -> (customPathOverride ?: customerAdbAbsolutePath).trim()
        }
        val isSystem = targetEnv == Environment.System
        val cached = if (isSystem && reuseSystemPath) {
            PreferencesUtil.get(PREFERENCES_SYSTEM_ADB_EXECUTABLE, "")
        } else null
        val started = DeviceManager.initialize(resolvedSelection, cached)
        if (isSystem) {
            val executable = DeviceManager.adbExecutablePath.value
            if (started || executable == null || !reuseSystemPath) {
                PreferencesUtil.set(PREFERENCES_SYSTEM_ADB_EXECUTABLE, if (started) executable.orEmpty() else "")
            }
        }
        return started
    }

    fun select(targetEnv: Environment, customPath: String? = null): Boolean {
        val previousEnv = environment
        val previousCustom = customerAdbAbsolutePath
        val started = initialize(targetEnv, customPathOverride = customPath, reuseSystemPath = false)
        val targetChanged = targetEnv != previousEnv ||
            (targetEnv == Environment.Custom && !customPath.isNullOrBlank() && customPath != previousCustom)
        if (!started && targetChanged && targetEnv != Environment.System) {
            initialize(previousEnv, customPathOverride = previousCustom)
            return false
        }
        PreferencesUtil.set(PREFERENCES_ADB_SOURCE, targetEnv.name)
        if (targetEnv == Environment.Custom) {
            val effectiveCustom = DeviceManager.adbExecutablePath.value ?: customPath.orEmpty()
            if (effectiveCustom.isNotBlank()) {
                PreferencesUtil.set(PREFERENCES_CUSTOMER_ADB_PATH, effectiveCustom)
            }
        }
        return started
    }
}
