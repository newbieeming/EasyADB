package me.newbieeming.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import me.newbieeming.theme.json.CustomThemeJsonCodec
import me.newbieeming.theme.json.ThemeJsonError
import me.newbieeming.theme.json.ThemeParseResult
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class CustomThemeTest {

    private class InMemoryThemePreferences(
        private var themeId: String? = null,
        private var mode: AppearanceMode = AppearanceMode.System
    ) : ThemePreferencesStore {
        override fun getSelectedThemeId(): String? = themeId
        override fun setSelectedThemeId(id: String) {
            themeId = id
        }

        override fun getAppearanceMode(): AppearanceMode = mode
        override fun setAppearanceMode(mode: AppearanceMode) {
            this.mode = mode
        }
    }

    private fun minimalModeColors(accent: String = "#66B2FF"): String = """
        "canvas": "#111317",
        "chrome": "#171A20",
        "panel": "#15181E",
        "card": "#1D2129",
        "controlFill": "#262B35",
        "rule": "#343B48",
        "ink": "#EEF2F7",
        "muted": "#9AA4B2",
        "accent": "$accent",
        "onAccent": "#0B1624",
        "statusOnline": "#3FD08B",
        "statusWarn": "#EAB308",
        "statusDanger": "#F16A6A"
    """.trimIndent()

    @Test
    fun allSixBuiltInThemesAreRegisteredAndDistinct() {
        assertEquals(6, builtInThemeDefinitions.size)
        val ids = builtInThemeDefinitions.map { it.id }.toSet()
        assertEquals(
            setOf(
                "PrecisionRuled",
                "ObsidianBlue",
                "TransitIndigo",
                "TitaniumMono",
                "NordicMist",
                "KyotoSage"
            ),
            ids
        )
        for (theme in builtInThemeDefinitions) {
            assertTrue(theme.isBuiltIn)
            assertFalse(theme.light.isDark)
            assertTrue(theme.dark.isDark)
            assertNotEquals(theme.light.canvas, theme.dark.canvas)
        }
    }

    @Test
    fun dualModeIndependentRadiiSurviveEncodeSaveAndReload() {
        val tempDir = Files.createTempDirectory("easyadb-theme-radii").toFile()
        try {
            val json = """
                {
                  "schemaVersion": 1,
                  "id": "dual-radii",
                  "name": "Dual Radii",
                  "light": {
                    ${minimalModeColors("#246680")},
                    "controlRadius": 2,
                    "surfaceRadius": 4
                  },
                  "dark": {
                    ${minimalModeColors("#7CC2DC")},
                    "controlRadius": 12,
                    "surfaceRadius": 18
                  }
                }
            """.trimIndent()
            val prefs = InMemoryThemePreferences()
            val store = ThemeStore(prefs, CustomThemeRepository(tempDir))
            val imported = assertIs<ThemeImportResult.Success>(store.importThemeJson(json)).theme
            assertEquals(2.dp, imported.light.controlRadius)
            assertEquals(4.dp, imported.light.surfaceRadius)
            assertEquals(12.dp, imported.dark.controlRadius)
            assertEquals(18.dp, imported.dark.surfaceRadius)

            // Reload from disk and verify light/dark radii remain distinct
            val reloaded = ThemeStore(prefs, CustomThemeRepository(tempDir))
            val active = reloaded.activeTheme.value
            assertEquals(2.dp, active.light.controlRadius)
            assertEquals(4.dp, active.light.surfaceRadius)
            assertEquals(12.dp, active.dark.controlRadius)
            assertEquals(18.dp, active.dark.surfaceRadius)

            // Export and re-parse
            val exported = reloaded.exportThemeJson(active.id)!!
            val reparsed = assertIs<ThemeParseResult.Success>(CustomThemeJsonCodec.parse(exported)).theme
            assertEquals(2.dp, reparsed.light.controlRadius)
            assertEquals(4.dp, reparsed.light.surfaceRadius)
            assertEquals(12.dp, reparsed.dark.controlRadius)
            assertEquals(18.dp, reparsed.dark.surfaceRadius)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun minimalSingleModeJsonInheritsAllFieldsAndSupportsRgbAndArgbColors() {
        val json = """
            {
              "name": "午夜终端",
              "dark": {
                "canvas": "#111",
                "chrome": "171A20",
                "panel": "#CC15181E",
                "card": "#1D2129",
                "controlFill": "#262B35",
                "rule": "#343B48",
                "ink": "#EEF2F7",
                "muted": "#9AA4B2",
                "accent": "#66B2FF",
                "onAccent": "#0B1624",
                "statusOnline": "#3FD08B",
                "statusWarn": "#EAB308",
                "statusDanger": "#F16A6A"
              }
            }
        """.trimIndent()
        val parsed = assertIs<ThemeParseResult.Success>(CustomThemeJsonCodec.parse(json)).theme
        assertTrue(parsed.id.startsWith("custom:theme-"))
        assertEquals(Color(0xFF111111), parsed.dark.canvas)
        assertEquals(Color(0xCC15181E.toInt()), parsed.dark.panel)
        assertEquals(parsed.dark.canvas, parsed.light.canvas)
        assertEquals(parsed.dark.fileIcons, parsed.light.fileIcons)
        assertFalse(parsed.light.isDark)
        assertTrue(parsed.dark.isDark)
    }

    @Test
    fun strictValidationRejectsBadTypesSignedColorsAndNonFiniteRadii() {
        // Non-string name
        val boolName = CustomThemeJsonCodec.parse("""{"name": true, "dark": {${minimalModeColors()}}}""")
        val nameErr = assertIs<ThemeJsonError.InvalidFieldType>(assertIs<ThemeParseResult.Failure>(boolName).error)
        assertEquals("name", nameErr.field)

        // Numeric color instead of string
        val numColor = CustomThemeJsonCodec.parse(
            """{"name": "Bad", "dark": {${minimalModeColors().replace("\"#111317\"", "123456")}}}"""
        )
        val colorTypeErr = assertIs<ThemeJsonError.InvalidFieldType>(assertIs<ThemeParseResult.Failure>(numColor).error)
        assertEquals("dark.canvas", colorTypeErr.field)

        // String schemaVersion instead of integer
        val strSchema = CustomThemeJsonCodec.parse("""{"schemaVersion": "1", "name": "Bad", "dark": {${minimalModeColors()}}}""")
        assertEquals(
            "schemaVersion",
            assertIs<ThemeJsonError.InvalidFieldType>(assertIs<ThemeParseResult.Failure>(strSchema).error).field
        )

        // Signed hex strings must be rejected
        for (badHex in listOf("#+12345", "#-12345", "#+1234567", "#-1234567")) {
            val res = CustomThemeJsonCodec.parse(
                """{"name": "Signed", "dark": {${minimalModeColors().replace("#111317", badHex)}}}"""
            )
            val err = assertIs<ThemeJsonError.InvalidColor>(assertIs<ThemeParseResult.Failure>(res).error)
            assertEquals("dark.canvas", err.field)
        }

        // String "NaN" radius rejected as wrong type
        val nanStr = CustomThemeJsonCodec.parse("""{"name": "NaN", "controlRadius": "NaN", "dark": {${minimalModeColors()}}}""")
        assertEquals(
            "controlRadius",
            assertIs<ThemeJsonError.InvalidFieldType>(assertIs<ThemeParseResult.Failure>(nanStr).error).field
        )

        // Negative, negative-underflow (-1e-400 -> -0.0), & overflow float radii rejected
        val negRadius = CustomThemeJsonCodec.parse("""{"name": "Neg", "controlRadius": -2, "dark": {${minimalModeColors()}}}""")
        assertEquals(
            "controlRadius",
            assertIs<ThemeJsonError.InvalidRadius>(assertIs<ThemeParseResult.Failure>(negRadius).error).field
        )
        val tinyNegRadius = CustomThemeJsonCodec.parse("""{"name": "TinyNeg", "controlRadius": -1e-400, "dark": {${minimalModeColors()}}}""")
        assertEquals(
            "controlRadius",
            assertIs<ThemeJsonError.InvalidRadius>(assertIs<ThemeParseResult.Failure>(tinyNegRadius).error).field
        )
        val overflowRadius = CustomThemeJsonCodec.parse("""{"name": "Huge", "surfaceRadius": 1e300, "dark": {${minimalModeColors()}}}""")
        assertEquals(
            "surfaceRadius",
            assertIs<ThemeJsonError.InvalidRadius>(assertIs<ThemeParseResult.Failure>(overflowRadius).error).field
        )
    }

    @Test
    fun repositorySaveNeverClobbersOtherThemeSharingTargetFilename() {
        val tempDir = Files.createTempDirectory("easyadb-theme-no-clobber").toFile()
        try {
            // Existing file theme-blue.json holds theme with id "theme-blue" (or "red")
            val oldThemeJson = """{"id": "theme-blue", "name": "Legacy Theme Blue", "dark": {${minimalModeColors("#FF4444")}}}"""
            val existingFile = File(tempDir, "theme-blue.json").apply { writeText(oldThemeJson) }

            val repo = CustomThemeRepository(tempDir)
            val newBlue = assertIs<ThemeParseResult.Success>(
                CustomThemeJsonCodec.parse("""{"id": "blue", "name": "New Blue", "dark": {${minimalModeColors("#4488FF")}}}""")
            ).theme
            val savedFile = repo.save(newBlue)

            assertNotEquals(existingFile.canonicalFile, savedFile.canonicalFile)
            val all = repo.loadAll().associateBy { it.id }
            assertEquals(setOf("custom:theme-blue", "custom:blue"), all.keys)
            assertEquals("Legacy Theme Blue", all["custom:theme-blue"]?.name)
            assertEquals("New Blue", all["custom:blue"]?.name)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun repositoryDeleteReportsFailureWhenStorageDirIsNotDirectoryOrFileUnreadable() {
        val blockerFile = Files.createTempFile("easyadb-del-blocker", ".tmp").toFile()
        try {
            val repo = CustomThemeRepository(blockerFile)
            assertIs<ThemeDeleteResult.Failed>(repo.delete("custom:any"))
        } finally {
            blockerFile.delete()
        }
    }

    @Test
    fun repositoryIgnoresSymlinksPointingOutsideStorageDirectory() {
        val tempDir = Files.createTempDirectory("easyadb-theme-symlink").toFile()
        val outsideFile = Files.createTempFile("easyadb-outside", ".json").toFile()
        try {
            val outsideContent = """{"id": "blue", "name": "Outside", "dark": {${minimalModeColors("#FF0000")}}}"""
            outsideFile.writeText(outsideContent)
            val linkPath = tempDir.toPath().resolve("theme-blue.json")
            runCatching { Files.createSymbolicLink(linkPath, outsideFile.toPath()) }.onFailure { return }

            val repo = CustomThemeRepository(tempDir)
            val blue = assertIs<ThemeParseResult.Success>(
                CustomThemeJsonCodec.parse("""{"id": "blue", "name": "Inside Blue", "dark": {${minimalModeColors("#00AAFF")}}}""")
            ).theme
            val saved = repo.save(blue)

            assertNotEquals(outsideFile.canonicalFile, saved.canonicalFile)
            assertEquals(outsideContent, outsideFile.readText(), "Outside symlink target must never be overwritten")
        } finally {
            outsideFile.delete()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun idNormalizationIsIdempotentCollisionResistantAndWindowsSafe() {
        // Distinct punctuation & non-ASCII names do not collide
        val idDot = CustomThemeJsonCodec.normalizeCustomId("blue.red", "x")
        val idSpace = CustomThemeJsonCodec.normalizeCustomId("blue red", "x")
        val idDash = CustomThemeJsonCodec.normalizeCustomId("blue-red", "x")
        assertEquals(3, setOf(idDot, idSpace, idDash).size)

        val idZh1 = CustomThemeJsonCodec.normalizeCustomId(null, "蓝色主题1")
        val idZh2 = CustomThemeJsonCodec.normalizeCustomId(null, "绿色主题1")
        assertNotEquals(idZh1, idZh2)

        // Truncated long IDs ending near separator stay idempotent across repeated normalization
        val tricky = "a".repeat(47) + "-blue"
        val once = CustomThemeJsonCodec.normalizeCustomId(tricky, "Long")
        val twice = CustomThemeJsonCodec.normalizeCustomId(once, "Long")
        assertEquals(once, twice)
        assertFalse(once.endsWith("-"))
        assertTrue(once.removePrefix(CustomThemeJsonCodec.CUSTOM_ID_PREFIX).length <= 48)

        // Windows reserved names receive safe "theme-" prefix
        for (reserved in listOf("con", "nul", "aux", "prn", "com1", "lpt1")) {
            val id = CustomThemeJsonCodec.normalizeCustomId(reserved, reserved)
            val fileKey = CustomThemeJsonCodec.safeFileKey(id)
            assertTrue(fileKey.startsWith("theme-"))
            assertNotEquals(reserved, fileKey)
        }
    }

    @Test
    fun repositoryDeleteVerifiesOwnershipAndCleansDuplicateIdFiles() {
        val tempDir = Files.createTempDirectory("easyadb-theme-ownership").toFile()
        try {
            val redJson = """{"id": "red", "name": "Red", "dark": {${minimalModeColors("#FF4444")}}}"""
            val blueJson = """{"id": "blue", "name": "Blue", "dark": {${minimalModeColors("#4488FF")}}}"""

            // Deliberately mismatch filename vs internal JSON ID, plus a duplicate file for blue
            val redFile = File(tempDir, "theme-blue.json").apply { writeText(redJson) }
            val blueFile1 = File(tempDir, "other.json").apply { writeText(blueJson) }
            val blueFile2 = File(tempDir, "blue-dup.json").apply { writeText(blueJson) }

            val repo = CustomThemeRepository(tempDir)
            val loaded = repo.loadAll()
            assertEquals(setOf("custom:red", "custom:blue"), loaded.map { it.id }.toSet())

            // Deleting custom:blue MUST NOT delete theme-blue.json (which belongs to custom:red)
            assertEquals(ThemeDeleteResult.Deleted, repo.delete("custom:blue"))
            assertTrue(redFile.exists(), "File belonging to custom:red must remain untouched")
            assertFalse(blueFile1.exists(), "Primary file for custom:blue must be deleted")
            assertFalse(blueFile2.exists(), "Duplicate file for custom:blue must also be deleted")

            val remaining = repo.loadAll()
            assertEquals(listOf("custom:red"), remaining.map { it.id })
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun storeHandlesStorageFailureWithoutMutatingStateAndSupportsNonActivatingAndClearAll() {
        // Point repository to a regular file (cannot be a directory) to force deterministic IO failure
        val blockerFile = Files.createTempFile("easyadb-theme-not-dir", ".tmp").toFile()
        val tempDir = Files.createTempDirectory("easyadb-theme-store").toFile()
        try {
            val prefs = InMemoryThemePreferences()
            val brokenStore = ThemeStore(prefs, CustomThemeRepository(blockerFile))
            val json = """{"id": "fail-save", "name": "Fail", "dark": {${minimalModeColors()}}}"""
            assertIs<ThemeImportResult.StorageFailure>(brokenStore.importThemeJson(json, activate = true))
            assertTrue(brokenStore.customThemes.value.isEmpty())
            assertEquals(ThemePreset.PrecisionRuled.name, brokenStore.activeTheme.value.id)

            // Valid store: activate = false, uniqueTemplateId, same-name/different-id, update, clearAll
            val store = ThemeStore(prefs, CustomThemeRepository(tempDir))
            val firstJson = """{"id": "demo", "name": "Demo", "dark": {${minimalModeColors("#11AAFF")}}}"""
            val secondJson = """{"id": "demo-2", "name": "Demo", "dark": {${minimalModeColors("#22BBCC")}}}"""

            val r1 = assertIs<ThemeImportResult.Success>(store.importThemeJson(firstJson, activate = false))
            assertFalse(r1.replaced)
            assertEquals(ThemePreset.PrecisionRuled.name, store.activeTheme.value.id)

            assertIs<ThemeImportResult.Success>(store.importThemeJson(secondJson, activate = true))
            assertEquals(2, store.customThemes.value.size)
            assertEquals("custom:demo-2", store.activeTheme.value.id)

            val r1Update = assertIs<ThemeImportResult.Success>(store.importThemeJson(firstJson, activate = false))
            assertTrue(r1Update.replaced)
            assertEquals("custom:demo-2", store.activeTheme.value.id)

            // uniqueTemplateId avoids collisions with existing custom IDs
            val tplId = store.uniqueTemplateId("custom:demo")
            assertNotEquals("demo", tplId)
            assertFalse(store.customThemes.value.any { it.id == "custom:$tplId" })

            // Built-in theme cannot be deleted
            assertEquals(ThemeDeleteResult.NotFound, store.deleteCustomTheme(ThemePreset.PrecisionRuled.name))

            // Deleting active custom theme falls back to default
            assertEquals(ThemeDeleteResult.Deleted, store.deleteCustomTheme("custom:demo-2"))
            assertEquals(ThemePreset.PrecisionRuled.name, store.activeTheme.value.id)
            assertEquals(1, store.customThemes.value.size)

            // clearAllCustomThemes wipes disk & memory
            assertTrue(store.clearAllCustomThemes())
            assertTrue(store.customThemes.value.isEmpty())
            assertTrue(CustomThemeRepository(tempDir).loadAll().isEmpty())
        } finally {
            blockerFile.delete()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun concurrentImportsAndDeletesPreserveStateConsistency() {
        val tempDir = Files.createTempDirectory("easyadb-theme-concurrent").toFile()
        val pool = Executors.newFixedThreadPool(4)
        try {
            val prefs = InMemoryThemePreferences()
            val store = ThemeStore(prefs, CustomThemeRepository(tempDir))

            val importTasks = (1..12).map { i ->
                Callable {
                    val json = """{"id": "worker-$i", "name": "Worker $i", "dark": {${minimalModeColors()}}}"""
                    store.importThemeJson(json, activate = false)
                }
            }
            val results = pool.invokeAll(importTasks).map { it.get() }
            assertTrue(results.all { it is ThemeImportResult.Success })
            assertEquals(12, store.customThemes.value.size)
            assertEquals(12, CustomThemeRepository(tempDir).loadAll().size)

            val deleteTasks = (1..6).map { i ->
                Callable { store.deleteCustomTheme("custom:worker-$i") }
            }
            val delResults = pool.invokeAll(deleteTasks).map { it.get() }
            assertTrue(delResults.all { it == ThemeDeleteResult.Deleted })
            assertEquals(6, store.customThemes.value.size)
            assertEquals(6, CustomThemeRepository(tempDir).loadAll().size)
        } finally {
            pool.shutdownNow()
            tempDir.deleteRecursively()
        }
    }
}
