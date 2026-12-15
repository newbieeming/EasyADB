package me.newbieeming.model

enum class Environment(val labelKey: String) {
    System("env.system"),
    Managed("env.managed"),
    Custom("env.custom");

    companion object {
        const val SYSTEM_ADB = "adb"
        const val MANAGED_ADB = "managed"

        fun fromPreference(path: String): Environment = when (path) {
            SYSTEM_ADB -> System
            MANAGED_ADB -> Managed
            else -> Custom
        }

        fun fromSourceName(name: String?): Environment =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: System
    }
}
