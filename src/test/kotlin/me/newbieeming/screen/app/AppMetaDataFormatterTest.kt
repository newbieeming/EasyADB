package me.newbieeming.screen.app

import me.newbieeming.ddmlib.ManifestMetaData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppMetaDataFormatterTest {
    @Test
    fun formatsValuesResourcesAndComponentScopeAndFiltersBoilerplate() {
        val formatted = formatDeveloperMetaData(
            listOf(
                ManifestMetaData("application", null, "BUILD_TIME", "2026-08-22 01:37:30 +08:00", null),
                ManifestMetaData("provider", "androidx.core.content.FileProvider", "android.support.FILE_PROVIDER_PATHS", null, "@xml/paths"),
                ManifestMetaData("provider", "androidx.startup.InitializationProvider", "androidx.work.WorkManagerInitializer", "androidx.startup", null),
                ManifestMetaData("service", "com.google.firebase.components.ComponentDiscoveryService", "com.google.firebase.components:Registrar", "com.google.firebase.components.ComponentRegistrar", null),
                ManifestMetaData("application", null, "com.android.vending.splits.required", "true", null),
                ManifestMetaData("activity", "com.example.MainActivity", "emptyFlag", "", null),
                ManifestMetaData("application", null, "missingPayload", null, null)
            )
        )

        assertEquals(3, formatted.size)
        assertEquals("BUILD_TIME", formatted[0].name)
        assertEquals("2026-08-22 01:37:30 +08:00", formatted[0].content)
        assertFalse(formatted[0].isResource)
        assertNull(formatted[0].scopeLabel)

        assertEquals("android.support.FILE_PROVIDER_PATHS", formatted[1].name)
        assertEquals("@xml/paths", formatted[1].content)
        assertTrue(formatted[1].isResource)
        assertEquals("provider · FileProvider", formatted[1].scopeLabel)

        assertEquals("emptyFlag", formatted[2].name)
        assertEquals("", formatted[2].content)
        assertEquals("activity · MainActivity", formatted[2].scopeLabel)
    }
}
