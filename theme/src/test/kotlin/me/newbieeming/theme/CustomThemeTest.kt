package me.newbieeming.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import me.newbieeming.theme.json.CustomThemeJsonCodec
import me.newbieeming.theme.json.ThemeJsonError
import me.newbieeming.theme.json.ThemePackageCodec
import me.newbieeming.theme.json.ThemePackageParseResult
import me.newbieeming.theme.json.ThemeParseResult
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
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

    private fun createSolidPng(argb: Int, size: Int = 2): ByteArray {
        val image = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until size) {
            for (x in 0 until size) {
                image.setRGB(x, y, argb)
            }
        }
        val output = ByteArrayOutputStream()
        ImageIO.write(image, "png", output)
        return output.toByteArray()
    }

    private fun buildZip(entries: List<Pair<String, ByteArray?>>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zos ->
            for ((name, bytes) in entries) {
                zos.putNextEntry(ZipEntry(name))
                if (bytes != null) {
                    zos.write(bytes)
                }
                zos.closeEntry()
            }
        }
        return output.toByteArray()
    }

    private fun readZipEntryNames(zipBytes: ByteArray): Set<String> {
        val names = linkedSetOf<String>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                names.add(entry.name)
                zis.closeEntry()
            }
        }
        return names
    }

    private fun customAtmosphereThemeJson(
        id: String = "custom-festive",
        backdropPath: String = "assets/backdrop_dark.png",
        badgePath: String? = "assets/tab_badge.png"
    ): String {
        val badgeImageLine = if (badgePath != null) """, "image": "$badgePath"""" else ""
        return """
            {
              "schemaVersion": 2,
              "id": "$id",
              "name": "Custom Festive",
              "description": "Custom packaged theme",
              "dark": {
                ${minimalModeColors("#E8BA5A")},
                "atmosphere": {
                  "backdrop": {
                    "image": "$backdropPath",
                    "alpha": 0.65,
                    "alignment": "center",
                    "scale": "fit"
                  },
                  "ambientGlow": {
                    "primary": "#C9343E",
                    "secondary": "#2FA36A",
                    "alpha": 0.16
                  },
                  "decorPreset": "christmas",
                  "tabBadge": { "preset": "santaHat"$badgeImageLine },
                  "divider": {
                    "shimmerColor": "#F2C65E",
                    "secondaryColor": "#4AD28F",
                    "ornament": "holly",
                    "ornamentColor": "#E0525A"
                  },
                  "okHalo": { "enabled": true, "ringColor": "#F2C65E" },
                  "progressSpark": { "enabled": true, "highlightColor": "#85ECB8" }
                }
              }
            }
        """.trimIndent()
    }

    @Test
    fun allEightBuiltInThemesAreRegisteredAndDistinct() {
        assertEquals(8, builtInThemeDefinitions.size)
        val ids = builtInThemeDefinitions.map { it.id }.toSet()
        assertEquals(
            setOf(
                "PrecisionRuled",
                "ObsidianBlue",
                "TransitIndigo",
                "TitaniumMono",
                "NordicMist",
                "KyotoSage",
                "VelvetHolly",
                "NewYearGala"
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
    fun festiveBuiltInThemesExposeAtmosphereResourcesAndRoundTripPackage() {
        val loader = CustomThemeTest::class.java.classLoader
        for (preset in listOf(ThemePreset.VelvetHolly, ThemePreset.NewYearGala)) {
            val theme = builtInThemeDefinition(preset)
            assertTrue(theme.hasAssets)
            for (tokens in listOf(theme.light, theme.dark)) {
                val atmosphere = assertNotNull(
                    tokens.atmosphere,
                    "${preset.name} (dark=${tokens.isDark}) must define atmosphere"
                )
                val source = assertIs<ThemeAssetSource.Classpath>(
                    assertNotNull(atmosphere.backdrop).source
                )
                val resourceStream = assertNotNull(
                    loader.getResourceAsStream(source.resourcePath),
                    "Missing backdrop resource ${source.resourcePath}"
                )
                val bytes = resourceStream.use { it.readBytes() }
                assertTrue(bytes.isNotEmpty(), "Backdrop resource ${source.resourcePath} must be non-empty")
            }

            val zipped = ThemePackageCodec.encodeZip(
                theme = theme,
                resolvedName = preset.name,
                resolvedDescription = "Festive theme round-trip",
                exportId = preset.name
            )
            val reparsed = assertIs<ThemePackageParseResult.Success>(ThemePackageCodec.parseZip(zipped)).theme
            assertEquals(theme.light.canvas, reparsed.light.canvas)
            assertEquals(theme.dark.canvas, reparsed.dark.canvas)
            assertEquals(theme.light.accent, reparsed.light.accent)
            assertEquals(theme.dark.accent, reparsed.dark.accent)
            assertEquals(theme.light.controlRadius, reparsed.light.controlRadius)
            assertEquals(theme.dark.surfaceRadius, reparsed.dark.surfaceRadius)
            assertEquals(theme.light.atmosphere?.decorPreset, reparsed.light.atmosphere?.decorPreset)
            assertEquals(theme.dark.atmosphere?.tabBadge?.preset, reparsed.dark.atmosphere?.tabBadge?.preset)
        }
    }

    @Test
    fun festiveThemesExportZipImportReloadAndReExportRoundTrip() {
        val tempDir = Files.createTempDirectory("easyadb-theme-zip-roundtrip").toFile()
        try {
            val prefs = InMemoryThemePreferences()
            val store = ThemeStore(prefs, CustomThemeRepository(tempDir))

            for (preset in listOf(ThemePreset.VelvetHolly, ThemePreset.NewYearGala)) {
                val exportId = "copy-${preset.name.lowercase()}"
                val payload = assertIs<ThemeExportPayload.ZipArchive>(
                    store.exportThemePackage(preset.name, exportId = exportId)
                )
                assertTrue(payload.suggestedName.endsWith(".zip"))
                val entryNames = readZipEntryNames(payload.bytes)
                assertEquals(
                    setOf("theme.json", "assets/backdrop_dark.png", "assets/backdrop_light.png"),
                    entryNames
                )

                val imported = assertIs<ThemeImportResult.Success>(
                    store.importThemeZip(payload.bytes, activate = true)
                ).theme
                assertTrue(imported.hasAssets)
                val darkSource = assertIs<ThemeAssetSource.LocalFile>(imported.dark.atmosphere?.backdrop?.source)
                val lightSource = assertIs<ThemeAssetSource.LocalFile>(imported.light.atmosphere?.backdrop?.source)
                assertTrue(File(darkSource.filePath).isFile)
                assertTrue(File(lightSource.filePath).isFile)
                assertTrue(darkSource.contentHash.isNotEmpty())
                assertTrue(lightSource.contentHash.isNotEmpty())

                val reloaded = ThemeStore(prefs, CustomThemeRepository(tempDir))
                val reloadedTheme = reloaded.customThemes.value.first { it.id == imported.id }
                assertTrue(reloadedTheme.hasAssets)
                val reloadedDark = assertIs<ThemeAssetSource.LocalFile>(reloadedTheme.dark.atmosphere?.backdrop?.source)
                assertEquals(darkSource.contentHash, reloadedDark.contentHash)

                val reExported = assertIs<ThemeExportPayload.ZipArchive>(
                    reloaded.exportThemePackage(reloadedTheme.id)
                )
                assertEquals(
                    setOf("theme.json", "assets/backdrop_dark.png", "assets/backdrop_light.png"),
                    readZipEntryNames(reExported.bytes)
                )
                val reParsed = assertIs<ThemePackageParseResult.Success>(
                    ThemePackageCodec.parseZip(reExported.bytes)
                )
                assertEquals(reloadedTheme.dark.canvas, reParsed.theme.dark.canvas)
                assertEquals(2, reParsed.assets.size)
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun pureColorThemeExportsAsJsonContent() {
        val tempDir = Files.createTempDirectory("easyadb-theme-pure-export").toFile()
        try {
            val store = ThemeStore(InMemoryThemePreferences(), CustomThemeRepository(tempDir))
            val payload = assertIs<ThemeExportPayload.JsonContent>(
                store.exportThemePackage(ThemePreset.PrecisionRuled.name)
            )
            assertTrue(payload.suggestedName.endsWith(".json"))
            val parsed = assertIs<ThemeParseResult.Success>(CustomThemeJsonCodec.parse(payload.content)).theme
            assertFalse(parsed.hasAssets)
            assertNull(parsed.dark.atmosphere)
            assertNull(parsed.light.atmosphere)
            assertTrue(payload.content.contains("\"schemaVersion\": 1"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun customZipWithBackdropAndTabBadgeOverwritesHashAndDeletesDirectory() {
        val tempDir = Files.createTempDirectory("easyadb-theme-custom-zip").toFile()
        try {
            val prefs = InMemoryThemePreferences()
            val store = ThemeStore(prefs, CustomThemeRepository(tempDir))
            val json = customAtmosphereThemeJson(id = "holly-custom")
            val v1Backdrop = createSolidPng(0xFF112233.toInt())
            val v1Badge = createSolidPng(0xFFFF0000.toInt())
            val v1Zip = buildZip(
                listOf(
                    "theme.json" to json.toByteArray(Charsets.UTF_8),
                    "assets/" to null,
                    "assets/backdrop_dark.png" to v1Backdrop,
                    "assets/tab_badge.png" to v1Badge
                )
            )

            val firstImport = assertIs<ThemeImportResult.Success>(store.importThemeZip(v1Zip, activate = true))
            assertFalse(firstImport.replaced)
            val pkgDir = File(tempDir, "theme-holly-custom")
            assertTrue(pkgDir.isDirectory)
            assertTrue(File(pkgDir, "theme.json").isFile)
            assertTrue(File(pkgDir, "assets/backdrop_dark.png").isFile)
            assertTrue(File(pkgDir, "assets/tab_badge.png").isFile)

            val firstBackdrop = assertIs<ThemeAssetSource.LocalFile>(firstImport.theme.dark.atmosphere?.backdrop?.source)
            val firstBadge = assertIs<ThemeAssetSource.LocalFile>(firstImport.theme.dark.atmosphere?.tabBadge?.image)
            assertEquals(ThemeBackdropAlignment.Center, firstImport.theme.dark.atmosphere?.backdrop?.alignment)
            assertEquals(ThemeBackdropScale.Fit, firstImport.theme.dark.atmosphere?.backdrop?.scale)

            val v2Backdrop = createSolidPng(0xFF445566.toInt())
            val v2Badge = createSolidPng(0xFF00FF00.toInt())
            val v2ZipFile = File(tempDir, "holly-custom-v2.zip")
            try {
                v2ZipFile.writeBytes(
                    buildZip(
                        listOf(
                            "theme.json" to json.toByteArray(Charsets.UTF_8),
                            "assets/backdrop_dark.png" to v2Backdrop,
                            "assets/tab_badge.png" to v2Badge
                        )
                    )
                )
                val secondImport = assertIs<ThemeImportResult.Success>(
                    store.importThemeFile(v2ZipFile, activate = true)
                )
                assertTrue(secondImport.replaced)
                val secondBackdrop = assertIs<ThemeAssetSource.LocalFile>(secondImport.theme.dark.atmosphere?.backdrop?.source)
                val secondBadge = assertIs<ThemeAssetSource.LocalFile>(secondImport.theme.dark.atmosphere?.tabBadge?.image)
                assertNotEquals(firstBackdrop.contentHash, secondBackdrop.contentHash)
                assertNotEquals(firstBadge.contentHash, secondBadge.contentHash)
            } finally {
                v2ZipFile.delete()
            }

            assertEquals(ThemeDeleteResult.Deleted, store.deleteCustomTheme("custom:holly-custom"))
            assertFalse(pkgDir.exists())
            assertEquals(ThemePreset.PrecisionRuled.name, store.activeTheme.value.id)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun strictZipValidationRejectsAllMalformedOrUnsafePackages() {
        val tempDir = Files.createTempDirectory("easyadb-theme-bad-zip").toFile()
        try {
            val store = ThemeStore(InMemoryThemePreferences(), CustomThemeRepository(tempDir))
            val validPng = createSolidPng(0xFF336699.toInt())
            val validJson = customAtmosphereThemeJson(badgePath = null).toByteArray(Charsets.UTF_8)

            val badCases = listOf(
                "missing theme.json" to buildZip(listOf("assets/backdrop_dark.png" to validPng)),
                "extra root file" to buildZip(
                    listOf("theme.json" to validJson, "README.txt" to "hi".toByteArray(), "assets/backdrop_dark.png" to validPng)
                ),
                "nested subdir" to buildZip(
                    listOf("theme.json" to validJson, "assets/sub/a.png" to validPng)
                ),
                "macosx metadata" to buildZip(
                    listOf("theme.json" to validJson, "__MACOSX/._theme.json" to validPng, "assets/backdrop_dark.png" to validPng)
                ),
                "dot ds_store" to buildZip(
                    listOf("theme.json" to validJson, ".DS_Store" to validPng, "assets/backdrop_dark.png" to validPng)
                ),
                "path traversal" to buildZip(
                    listOf("theme.json" to validJson, "../evil.png" to validPng, "assets/backdrop_dark.png" to validPng)
                ),
                "bad extension" to buildZip(
                    listOf("theme.json" to validJson, "assets/hack.txt" to "x".toByteArray(), "assets/backdrop_dark.png" to validPng)
                ),
                "missing referenced asset" to buildZip(listOf("theme.json" to validJson)),
                "corrupted png bytes" to buildZip(
                    listOf("theme.json" to validJson, "assets/backdrop_dark.png" to "not-a-png".toByteArray())
                ),
                "too many entries" to buildZip(
                    buildList {
                        add("theme.json" to validJson)
                        add("assets/backdrop_dark.png" to validPng)
                        for (i in 1..ThemePackageCodec.MAX_ZIP_ENTRIES) {
                            add("assets/extra_$i.png" to validPng)
                        }
                    }
                )
            )

            for ((label, zipBytes) in badCases) {
                val res = store.importThemeZip(zipBytes)
                assertIs<ThemeImportResult.ParseFailure>(res, "Expected ParseFailure for case: $label")
            }

            // Build duplicate entry manually since standard tools may reject or deduplicate
            val duplicateZip = buildZip(
                listOf(
                    "theme.json" to validJson,
                    "assets/backdrop_dark.png" to validPng,
                    "assets/BACKDROP_DARK.png" to validPng
                )
            )
            assertIs<ThemeImportResult.ParseFailure>(store.importThemeZip(duplicateZip), "Duplicate case-insensitive entry must fail")
            assertTrue(store.customThemes.value.isEmpty())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun pureJsonRejectsAssetPathsAcceptsBuiltInAtmosphereAndStripsImagesOnExport() {
        val tempDir = Files.createTempDirectory("easyadb-theme-strip").toFile()
        try {
            val store = ThemeStore(InMemoryThemePreferences(), CustomThemeRepository(tempDir))

            val assetJson = customAtmosphereThemeJson(badgePath = null)
            val assetRes = CustomThemeJsonCodec.parse(assetJson)
            val assetErr = assertIs<ThemeJsonError.AssetRequiresZip>(
                assertIs<ThemeParseResult.Failure>(assetRes).error
            )
            assertEquals("dark.atmosphere.backdrop.image", assetErr.field)
            assertEquals("assets/backdrop_dark.png", assetErr.path)

            val builtInAccentJson = """
                {
                  "schemaVersion": 2,
                  "id": "vector-only",
                  "name": "Vector Only",
                  "dark": {
                    ${minimalModeColors("#E8BA5A")},
                    "atmosphere": {
                      "decorPreset": "newYear",
                      "tabBadge": { "preset": "starburst" },
                      "divider": {
                        "shimmerColor": "#E8BA5A",
                        "ornament": "diamond"
                      },
                      "okHalo": { "enabled": true, "ringColor": "#E8BA5A" },
                      "progressSpark": { "enabled": true, "highlightColor": "#F7D98C" }
                    }
                  }
                }
            """.trimIndent()
            val vectorTheme = assertIs<ThemeParseResult.Success>(
                CustomThemeJsonCodec.parse(builtInAccentJson)
            ).theme
            assertFalse(vectorTheme.hasAssets)
            assertEquals(ThemeDecorPreset.NewYear, vectorTheme.dark.atmosphere?.decorPreset)
            assertEquals(ThemeTabBadgePreset.Starburst, vectorTheme.dark.atmosphere?.tabBadge?.preset)
            assertEquals(ThemeDividerOrnament.Diamond, vectorTheme.dark.atmosphere?.divider?.ornament)

            val stripped = assertNotNull(
                store.exportThemeJson(ThemePreset.VelvetHolly.name, stripImageAssets = true)
            )
            assertFalse(stripped.contains("backdrop_dark.png"))
            assertFalse(stripped.contains("backdrop_light.png"))
            assertFalse(stripped.contains("\"backdrop\""))
            val strippedParsed = assertIs<ThemeParseResult.Success>(
                CustomThemeJsonCodec.parse(stripped)
            ).theme
            assertFalse(strippedParsed.hasAssets)
            val strippedAtmosphere = assertNotNull(strippedParsed.dark.atmosphere)
            assertEquals(ThemeDecorPreset.Christmas, strippedAtmosphere.decorPreset)
            assertEquals(ThemeTabBadgePreset.SantaHat, strippedAtmosphere.tabBadge?.preset)
            assertNotNull(strippedAtmosphere.ambientGlow)
            assertNotNull(strippedAtmosphere.divider)
            assertNotNull(strippedAtmosphere.okHalo)
            assertNotNull(strippedAtmosphere.progressSpark)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun savingPureJsonRemovesLegacyPackageDirectoryForSameThemeId() {
        val tempDir = Files.createTempDirectory("easyadb-theme-pkg-to-json").toFile()
        try {
            val repo = CustomThemeRepository(tempDir)
            val json = customAtmosphereThemeJson(id = "morph", badgePath = null)
            val zip = buildZip(
                listOf(
                    "theme.json" to json.toByteArray(Charsets.UTF_8),
                    "assets/backdrop_dark.png" to createSolidPng(0xFF224466.toInt())
                )
            )
            val parsed = assertIs<ThemePackageParseResult.Success>(ThemePackageCodec.parseZip(zip))
            repo.savePackage(parsed.theme, parsed.assets)
            val pkgDir = File(tempDir, "theme-morph")
            assertTrue(pkgDir.isDirectory)

            val pureTheme = assertIs<ThemeParseResult.Success>(
                CustomThemeJsonCodec.parse("""{"id": "morph", "name": "Morph Pure", "dark": {${minimalModeColors()}}}""")
            ).theme
            val savedJson = repo.save(pureTheme)
            assertTrue(savedJson.isFile)
            assertFalse(pkgDir.exists())
            val loaded = repo.loadAll()
            assertEquals(1, loaded.size)
            assertFalse(loaded.first().hasAssets)
        } finally {
            tempDir.deleteRecursively()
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
        val blockerFile = Files.createTempFile("easyadb-theme-not-dir", ".tmp").toFile()
        val tempDir = Files.createTempDirectory("easyadb-theme-store").toFile()
        try {
            val prefs = InMemoryThemePreferences()
            val brokenStore = ThemeStore(prefs, CustomThemeRepository(blockerFile))
            val json = """{"id": "fail-save", "name": "Fail", "dark": {${minimalModeColors()}}}"""
            assertIs<ThemeImportResult.StorageFailure>(brokenStore.importThemeJson(json, activate = true))
            assertTrue(brokenStore.customThemes.value.isEmpty())
            assertEquals(ThemePreset.PrecisionRuled.name, brokenStore.activeTheme.value.id)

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

            val tplId = store.uniqueTemplateId("custom:demo")
            assertNotEquals("demo", tplId)
            assertFalse(store.customThemes.value.any { it.id == "custom:$tplId" })

            assertEquals(ThemeDeleteResult.NotFound, store.deleteCustomTheme(ThemePreset.PrecisionRuled.name))

            assertEquals(ThemeDeleteResult.Deleted, store.deleteCustomTheme("custom:demo-2"))
            assertEquals(ThemePreset.PrecisionRuled.name, store.activeTheme.value.id)
            assertEquals(1, store.customThemes.value.size)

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

    @Test
    fun zipRejectsNonEmptyDirectoryEntryAndOversizedPayloadEarly() {
        val validJson = customAtmosphereThemeJson(badgePath = null).toByteArray(Charsets.UTF_8)
        val nonEmptyDirZip = buildZip(
            listOf(
                "assets/" to "hidden-payload".toByteArray(Charsets.UTF_8),
                "theme.json" to validJson,
                "assets/backdrop_dark.png" to createSolidPng(0xFF112233.toInt())
            )
        )
        val dirRes = assertIs<ThemePackageParseResult.Failure>(ThemePackageCodec.parseZip(nonEmptyDirZip))
        assertIs<ThemeJsonError.InvalidZipStructure>(dirRes.error)

        // Create a highly compressible 6 MiB entry exceeding MAX_ASSET_BYTES
        val oversizedEntry = ByteArray(ThemePackageCodec.MAX_ASSET_BYTES + 1024)
        val oversizedZip = buildZip(
            listOf(
                "theme.json" to validJson,
                "assets/backdrop_dark.png" to oversizedEntry
            )
        )
        val bombRes = assertIs<ThemePackageParseResult.Failure>(ThemePackageCodec.parseZip(oversizedZip))
        assertIs<ThemeJsonError.PackageTooLarge>(bombRes.error)
    }

    @Test
    fun repositoryDoesNotClobberManifestLessDirectoryOrFollowSymlinkedStorageRoot() {
        val tempDir = Files.createTempDirectory("easyadb-theme-unowned-dir").toFile()
        val outsideDir = Files.createTempDirectory("easyadb-theme-outside-root").toFile()
        try {
            val unownedDir = File(tempDir, "theme-safe-pkg").apply { mkdirs() }
            val userFile = File(unownedDir, "notes.txt").apply { writeText("keep me") }

            val repo = CustomThemeRepository(tempDir)
            val json = customAtmosphereThemeJson(id = "safe-pkg", badgePath = null)
            val zip = buildZip(
                listOf(
                    "theme.json" to json.toByteArray(Charsets.UTF_8),
                    "assets/backdrop_dark.png" to createSolidPng(0xFF223344.toInt())
                )
            )
            val parsed = assertIs<ThemePackageParseResult.Success>(ThemePackageCodec.parseZip(zip))
            val saved = repo.savePackage(parsed.theme, parsed.assets)
            val savedSource = assertIs<ThemeAssetSource.LocalFile>(saved.dark.atmosphere?.backdrop?.source)
            assertTrue(userFile.exists(), "Manifest-less directory content must remain untouched")
            assertEquals("keep me", userFile.readText())
            assertFalse(File(savedSource.filePath).toPath().startsWith(unownedDir.toPath().toRealPath()))

            // Internal staging/backup directories must be ignored by loadAll()
            val leftoverTemp = File(tempDir, ".easyadb-theme-pkg-leftover").apply { mkdirs() }
            File(leftoverTemp, "theme.json").writeText(
                """{"id": "ghost", "name": "Ghost", "dark": {${minimalModeColors()}}}"""
            )
            assertFalse(repo.loadAll().any { it.id == "custom:ghost" })

            // Symlinked storageDir must be rejected across all operations
            val symlinkRoot = File(tempDir, "linked-root")
            val created = runCatching { Files.createSymbolicLink(symlinkRoot.toPath(), outsideDir.toPath()) }.isSuccess
            if (created) {
                File(outsideDir, "theme-ext.json").writeText(
                    """{"id": "ext", "name": "Ext", "dark": {${minimalModeColors()}}}"""
                )
                val symlinkRepo = CustomThemeRepository(symlinkRoot)
                assertTrue(symlinkRepo.loadAll().isEmpty())
                val pure = assertIs<ThemeParseResult.Success>(
                    CustomThemeJsonCodec.parse("""{"id": "newext", "name": "NewExt", "dark": {${minimalModeColors()}}}""")
                ).theme
                assertFailsWith<Exception> { symlinkRepo.save(pure) }
                assertFailsWith<Exception> { symlinkRepo.savePackage(parsed.theme, parsed.assets) }
                assertIs<ThemeDeleteResult.Failed>(symlinkRepo.delete("custom:ext"))
                assertFalse(symlinkRepo.clearAll())
                assertTrue(File(outsideDir, "theme-ext.json").exists())
            }
        } finally {
            outsideDir.deleteRecursively()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun encodeZipRejectsHashMismatchSymlinkedAssetsDirAndCaseInsensitiveDuplicateExportPaths() {
        val tempDir = Files.createTempDirectory("easyadb-theme-export-guard").toFile()
        val outsideAsset = Files.createTempFile("easyadb-outside-asset", ".png").toFile()
        try {
            val pngBytes = createSolidPng(0xFF334455.toInt())
            outsideAsset.writeBytes(pngBytes)

            val repo = CustomThemeRepository(tempDir)
            val json = customAtmosphereThemeJson(id = "guard-pkg", badgePath = null)
            val zip = buildZip(
                listOf(
                    "theme.json" to json.toByteArray(Charsets.UTF_8),
                    "assets/backdrop_dark.png" to pngBytes
                )
            )
            val parsed = assertIs<ThemePackageParseResult.Success>(ThemePackageCodec.parseZip(zip))
            val saved = repo.savePackage(parsed.theme, parsed.assets)
            val darkSource = assertIs<ThemeAssetSource.LocalFile>(saved.dark.atmosphere?.backdrop?.source)

            // Hash mismatch must abort encodeZip
            val tamperedFile = File(darkSource.filePath)
            tamperedFile.writeBytes(createSolidPng(0xFF998877.toInt()))
            assertFailsWith<IllegalStateException> { ThemePackageCodec.encodeZip(saved) }

            // Restore content and verify case-insensitive duplicate export paths fail
            tamperedFile.writeBytes(pngBytes)
            val lightDupSource = darkSource.copy(exportAssetPath = "assets/BACKDROP_DARK.png")
            val lightAtmosphere = assertNotNull(saved.light.atmosphere)
            val darkAtmosphere = assertNotNull(saved.dark.atmosphere)
            val dupTheme = saved.copy(
                light = saved.light.copy(
                    atmosphere = lightAtmosphere.copy(
                        backdrop = lightAtmosphere.backdrop?.copy(source = lightDupSource)
                    )
                )
            )
            assertFailsWith<IllegalArgumentException> { ThemePackageCodec.encodeZip(dupTheme) }

            // Symlinked assets/ directory must abort encodeZip
            val pkgDir = File(tempDir, "theme-symlink-assets").apply { mkdirs() }
            val realAssets = File(tempDir, "real-assets").apply { mkdirs() }
            val realFile = File(realAssets, "bg.png").apply { writeBytes(pngBytes) }
            val linkedAssets = pkgDir.toPath().resolve("assets")
            val created = runCatching { Files.createSymbolicLink(linkedAssets, realAssets.toPath()) }.isSuccess
            if (created) {
                val symlinkedSource = ThemeAssetSource.LocalFile(
                    filePath = linkedAssets.resolve("bg.png").toString(),
                    exportAssetPath = "assets/bg.png",
                    contentHash = ThemePackageCodec.sha256Hex(realFile.readBytes())
                )
                val symlinkedTheme = saved.copy(
                    dark = saved.dark.copy(
                        atmosphere = darkAtmosphere.copy(
                            backdrop = darkAtmosphere.backdrop?.copy(source = symlinkedSource)
                        )
                    ),
                    light = saved.light.copy(
                        atmosphere = lightAtmosphere.copy(
                            backdrop = lightAtmosphere.backdrop?.copy(source = symlinkedSource)
                        )
                    )
                )
                assertFailsWith<IllegalStateException> { ThemePackageCodec.encodeZip(symlinkedTheme) }
            }
        } finally {
            outsideAsset.delete()
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun oversizedJsonIsRejectedCleanlyByStoreAndRepository() {
        val tempDir = Files.createTempDirectory("easyadb-theme-big-json").toFile()
        try {
            val store = ThemeStore(InMemoryThemePreferences(), CustomThemeRepository(tempDir))
            val hugePadding = "a".repeat(ThemePackageCodec.MAX_THEME_JSON_BYTES + 1024)
            val hugeJson = """{"id": "huge", "name": "Huge", "description": "$hugePadding", "dark": {${minimalModeColors()}}}"""

            val rawRes = assertIs<ThemeImportResult.ParseFailure>(store.importThemeJson(hugeJson))
            assertIs<ThemeJsonError.PackageTooLarge>(rawRes.error)

            val hugeFile = File(tempDir, "huge.json").apply { writeText(hugeJson, Charsets.UTF_8) }
            val fileRes = assertIs<ThemeImportResult.ParseFailure>(store.importThemeFile(hugeFile))
            assertIs<ThemeJsonError.PackageTooLarge>(fileRes.error)
            hugeFile.delete()

            val hugeParsed = assertIs<ThemeParseResult.Success>(CustomThemeJsonCodec.parse(hugeJson)).theme
            assertFailsWith<ThemeManifestTooLargeException> { CustomThemeRepository(tempDir).save(hugeParsed) }
            assertTrue(store.customThemes.value.isEmpty())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
