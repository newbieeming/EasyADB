package me.newbieeming.module

import me.newbieeming.ddmlib.DeviceManager
import me.newbieeming.model.Environment
import me.newbieeming.util.PreferencesUtil
import me.newbieeming.util.PreferencesUtil.PREFERENCES_ADB_PATH
import me.newbieeming.util.PreferencesUtil.PREFERENCES_CUSTOMER_ADB_PATH
import me.newbieeming.util.PreferencesUtil.PREFERENCES_SYSTEM_ADB_EXECUTABLE

internal object AdbConfiguration {
    val selectedPath get() = PreferencesUtil.get(PREFERENCES_ADB_PATH, Environment.SYSTEM_ADB)
    val environment get() = Environment.fromPreference(selectedPath)

    fun initialize(selection: String = selectedPath, reuseSystemPath: Boolean = true): Boolean {
        val path = when (Environment.fromPreference(selection)) {
            Environment.Managed -> ManagedTools.installedPath(ManagedTool.PlatformTools).orEmpty()
            else -> selection
        }
        val system = selection == Environment.SYSTEM_ADB
        val cached = if (system && reuseSystemPath) PreferencesUtil.get(PREFERENCES_SYSTEM_ADB_EXECUTABLE, "") else null
        val started = DeviceManager.initialize(path, cached)
        if (system) {
            val executable = DeviceManager.adbExecutablePath.value
            if (started || executable == null || !reuseSystemPath) {
                PreferencesUtil.set(PREFERENCES_SYSTEM_ADB_EXECUTABLE, if (started) executable.orEmpty() else "")
            }
        }
        return started
    }

    fun select(selection: String): Boolean {
        val previous = selectedPath
        val started = initialize(selection, reuseSystemPath = false)
        if (!started && selection != previous && selection != Environment.SYSTEM_ADB) {
            initialize(previous)
            return false
        }
        PreferencesUtil.set(PREFERENCES_ADB_PATH, selection)
        if (Environment.fromPreference(selection) == Environment.Custom) {
            PreferencesUtil.set(PREFERENCES_CUSTOMER_ADB_PATH, selection)
        }
        return started
    }
}
