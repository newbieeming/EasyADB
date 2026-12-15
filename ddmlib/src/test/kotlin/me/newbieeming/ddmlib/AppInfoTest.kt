package me.newbieeming.ddmlib

import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipInputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AppInfoTest {
    @Test
    fun manifestMetaDataKeepsValuesResourcesAndComponentScope() {
        val firebaseName = "com.google.firebase.components:com.google.firebase.analytics.connector.internal.AnalyticsConnectorRegistrar"
        val firebaseValue = "com.google.firebase.components.ComponentRegistrar"
        val manifest = """
            <manifest xmlns:a="http://schemas.android.com/apk/res/android"
                      package="mark.via" a:versionCode="20261210" a:versionName="7.6.1">
              <uses-sdk a:minSdkVersion="21" a:targetSdkVersion="37"/>
              <application a:label="Via">
                <meta-data a:name="feature" a:value="中文 &amp; 100%"/>
                <meta-data a:name="configuration" a:resource="@xml/feature_config"/>
                <activity a:name="com.example.Main">
                  <meta-data a:name="feature" a:value="true"/>
                  <meta-data a:name="empty" a:value=""/>
                  <meta-data a:value="unnamed"/>
                </activity>
                <service a:name="com.google.firebase.components.ComponentDiscoveryService">
                  <meta-data a:name="$firebaseName" a:value="$firebaseValue"/>
                </service>
              </application>
            </manifest>
        """.trimIndent()

        val parsed = parseApkManifest(manifest)
        assertEquals("mark.via", parsed.packageName)
        assertEquals("Via", parsed.label)
        assertEquals("7.6.1", parsed.versionName)
        assertEquals(20261210L, parsed.versionCode)
        assertEquals("21", parsed.minSdk)
        assertEquals("37", parsed.targetSdk)
        assertEquals(
            listOf(
                ManifestMetaData("application", null, "feature", "中文 & 100%", null),
                ManifestMetaData("application", null, "configuration", null, "@xml/feature_config"),
                ManifestMetaData("activity", "com.example.Main", "feature", "true", null),
                ManifestMetaData("activity", "com.example.Main", "empty", "", null),
                ManifestMetaData("service", "com.google.firebase.components.ComponentDiscoveryService", firebaseName, firebaseValue, null)
            ),
            parsed.metaData
        )
    }

    @Test
    fun apkResourceArchiveAcceptsEitherOrderAndRejectsTruncatedChunks() {
        fun chunk(type: Int, value: Int): ByteArray =
            ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
                .putShort(type.toShort()).putShort(8.toShort()).putInt(12).putInt(value).array()

        val resources = chunk(0x0002, 43)
        val manifest = chunk(0x0003, 82)
        val archive = requireNotNull(archiveApkResources(resources + manifest))
        ZipInputStream(ByteArrayInputStream(archive)).use { zip ->
            assertEquals("resources.arsc", zip.nextEntry.name)
            assertContentEquals(resources, zip.readBytes())
            assertEquals("AndroidManifest.xml", zip.nextEntry.name)
            assertContentEquals(manifest, zip.readBytes())
        }
        assertNull(archiveApkResources(resources + manifest.copyOf(9)))
    }

    @Test
    fun updatedSystemAppKeepsInstalledAndFactoryVersionsSeparate() {
        val dump = """
            Packages:
              Package [com.example.other] (ab):
                versionCode=999 minSdk=1 targetSdk=1
              Package [com.example.system] (cd):
                versionCode=180 minSdk=29 targetSdk=36
                versionName=18.0
                lastUpdateTime=2026-12-12 20:05:00
                installerPackageName=com.android.vending
                User 0: ceDataInode=1 installed=true
                  firstInstallTime=2026-09-01 10:00:00
              Package [com.example.extra] (ef):
                versionCode=700 minSdk=1 targetSdk=1

            Hidden system packages:
              Package [com.example.system] (ac):
                versionCode=120 minSdk=28 targetSdk=34
                versionName=12.0
        """.trimIndent()
        val (installed, factory) = parsePackageMetadata(dump, "com.example.system")
        assertEquals("18.0", installed.versionName)
        assertEquals("180", installed.versionCode)
        assertEquals("36", installed.targetSdk)
        assertEquals("2026-12-12 20:05:00", installed.updatedAt)
        assertEquals("2026-09-01 10:00:00", installed.installedAt)
        assertEquals("com.android.vending", installed.installer)
        assertEquals("12.0", factory?.versionName)
        assertEquals("120", factory?.versionCode)
        assertNull(parsePackageMetadata(dump, "com.example.other").second)
    }

    @Test
    fun `parsePackageDetails extracts requested install and runtime permissions`() {
        val dump = """
            Packages:
              Package [com.example.app] (ab12):
                versionCode=10 minSdk=26 targetSdk=35
                versionName=1.0.0
                requested permissions:
                  android.permission.INTERNET
                  android.permission.CAMERA
                  android.permission.POST_NOTIFICATIONS
                  android.permission.ACCESS_FINE_LOCATION
                install permissions:
                  android.permission.INTERNET: granted=true
                User 0: ceDataInode=1 installed=true
                  runtime permissions:
                    android.permission.CAMERA: granted=true, flags=[ USER_SET ]
                    android.permission.POST_NOTIFICATIONS: granted=false, flags=[ USER_SENSITIVE_WHEN_DENIED ]
        """.trimIndent()

        val (_, _, perms) = parsePackageDetails(dump, "com.example.app")
        assertEquals(4, perms.size)
        val byName = perms.associateBy { it.name }
        assertEquals(AppPermissionInfo("android.permission.CAMERA", granted = true, runtime = true), byName["android.permission.CAMERA"])
        assertEquals(AppPermissionInfo("android.permission.POST_NOTIFICATIONS", granted = false, runtime = true), byName["android.permission.POST_NOTIFICATIONS"])
        assertEquals(AppPermissionInfo("android.permission.INTERNET", granted = true, runtime = false), byName["android.permission.INTERNET"])
        assertEquals(AppPermissionInfo("android.permission.ACCESS_FINE_LOCATION", granted = false, runtime = false), byName["android.permission.ACCESS_FINE_LOCATION"])
    }

    @Test
    fun `parsePackageDetails merges appops modes for special permissions`() {
        val dump = """
            Packages:
              Package [com.example.devkit] (ab12):
                requested permissions:
                  android.permission.MANAGE_EXTERNAL_STORAGE
                  android.permission.SYSTEM_ALERT_WINDOW
                  android.permission.WRITE_SETTINGS
                  android.permission.PACKAGE_USAGE_STATS
        """.trimIndent()
        val appOps = """
            Uid mode: MANAGE_EXTERNAL_STORAGE: allow; time=+2d3h ago
            SYSTEM_ALERT_WINDOW: allow; time=+5m2s ago; duration=+1m10s
            WRITE_SETTINGS: ignore
            GET_USAGE_STATS: default
        """.trimIndent()

        val (_, _, perms) = parsePackageDetails(dump, "com.example.devkit", appOps)
        val byName = perms.associateBy { it.name }
        assertEquals(
            AppPermissionInfo("android.permission.MANAGE_EXTERNAL_STORAGE", granted = true, runtime = false, appOp = "MANAGE_EXTERNAL_STORAGE"),
            byName["android.permission.MANAGE_EXTERNAL_STORAGE"]
        )
        assertEquals(
            AppPermissionInfo("android.permission.SYSTEM_ALERT_WINDOW", granted = true, runtime = false, appOp = "SYSTEM_ALERT_WINDOW"),
            byName["android.permission.SYSTEM_ALERT_WINDOW"]
        )
        assertEquals(
            AppPermissionInfo("android.permission.WRITE_SETTINGS", granted = false, runtime = false, appOp = "WRITE_SETTINGS"),
            byName["android.permission.WRITE_SETTINGS"]
        )
        assertEquals(
            AppPermissionInfo("android.permission.PACKAGE_USAGE_STATS", granted = false, runtime = false, appOp = "GET_USAGE_STATS"),
            byName["android.permission.PACKAGE_USAGE_STATS"]
        )
    }
}
