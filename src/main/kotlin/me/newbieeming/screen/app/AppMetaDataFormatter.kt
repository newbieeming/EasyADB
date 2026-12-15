package me.newbieeming.screen.app

import me.newbieeming.ddmlib.ManifestMetaData

internal data class DisplayManifestMetaData(
    val name: String,
    val content: String,
    val isResource: Boolean,
    val scopeLabel: String?
)

private val INTERNAL_META_DATA_NAMES = setOf(
    "com.android.vending.splits",
    "com.android.vending.splits.required",
    "com.android.vending.derived.apk.id",
    "com.android.dynamic.apk.fused.modules",
    "com.android.stamp.source",
    "com.android.stamp.type"
)

/**
 * Formats manifest `<meta-data>` entries for the app details panel while omitting
 * framework/Play-Store internal wiring entries.
 */
internal fun formatDeveloperMetaData(entries: List<ManifestMetaData>): List<DisplayManifestMetaData> =
    entries.mapNotNull { entry ->
        val isStartupInitializer = entry.element == "provider" &&
            entry.componentName == "androidx.startup.InitializationProvider" &&
            entry.value == "androidx.startup"
        val isFirebaseRegistrar = entry.value == "com.google.firebase.components.ComponentRegistrar"
        if (isStartupInitializer || isFirebaseRegistrar || entry.name in INTERNAL_META_DATA_NAMES) {
            return@mapNotNull null
        }

        val isResource = entry.value == null && entry.resource != null
        val rawContent = entry.value ?: entry.resource ?: return@mapNotNull null
        val scope = if (entry.element != "application" && !entry.componentName.isNullOrBlank()) {
            "${entry.element} · ${entry.componentName!!.substringAfterLast('.')}"
        } else {
            null
        }
        DisplayManifestMetaData(
            name = entry.name,
            content = rawContent,
            isResource = isResource,
            scopeLabel = scope
        )
    }
