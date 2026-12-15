package me.newbieeming.screen.app

import me.newbieeming.ddmlib.AppPermissionInfo
import kotlin.test.Test
import kotlin.test.assertEquals

class AppPermissionsFilterTest {
    @Test
    fun filtersOutDefaultInstallTimeAndBoilerplatePermissions() {
        val raw = listOf(
            AppPermissionInfo("android.permission.RECORD_AUDIO", granted = true, runtime = true),
            AppPermissionInfo("com.example.custom.RUNTIME_FEATURE", granted = false, runtime = true),
            AppPermissionInfo("android.permission.SYSTEM_ALERT_WINDOW", granted = false, runtime = false),
            AppPermissionInfo("android.permission.MANAGE_EXTERNAL_STORAGE", granted = true, runtime = false),
            AppPermissionInfo("android.permission.ACCESS_FINE_LOCATION", granted = false, runtime = false),
            AppPermissionInfo("android.permission.ACCESS_NETWORK_STATE", granted = true, runtime = false),
            AppPermissionInfo("android.permission.FOREGROUND_SERVICE", granted = true, runtime = false),
            AppPermissionInfo("android.permission.MODIFY_AUDIO_SETTINGS", granted = true, runtime = false),
            AppPermissionInfo("android.permission.QUERY_ALL_PACKAGES", granted = true, runtime = false),
            AppPermissionInfo("android.permission.REQUEST_DELETE_PACKAGES", granted = true, runtime = false),
            AppPermissionInfo("com.example.app.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION", granted = true, runtime = false),
            AppPermissionInfo("android.permission.INTERNET", granted = true, runtime = false)
        )

        val filtered = filterDeveloperPermissions(raw)
        assertEquals(
            listOf(
                "android.permission.RECORD_AUDIO",
                "com.example.custom.RUNTIME_FEATURE",
                "android.permission.SYSTEM_ALERT_WINDOW",
                "android.permission.MANAGE_EXTERNAL_STORAGE",
                "android.permission.ACCESS_FINE_LOCATION"
            ),
            filtered.map { it.name }
        )
    }
}
