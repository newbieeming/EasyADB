package me.newbieeming.util

import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NativeFileDialogTest {
    @Test
    fun normalizeExtensionsTrimsStripsLeadingDotAndFiltersBlanks() {
        val actual = NativeFileDialog.normalizeExtensions(
            setOf(" .JSON ", "APK", "", "   ", ".", "log", "json")
        )
        assertEquals(setOf("json", "apk", "log"), actual)
    }

    @Test
    fun normalizeExtensionsReturnsEmptySetForEmptyOrBlankInputs() {
        assertEquals(emptySet(), NativeFileDialog.normalizeExtensions(emptySet()))
        assertEquals(emptySet(), NativeFileDialog.normalizeExtensions(setOf("", "  ", ".")))
    }

    @Test
    fun buildSuggestedFileNameAvoidsDoubleExtensionAndHandlesBlankExtension() {
        assertEquals("config.json", NativeFileDialog.buildSuggestedFileName("config", "json"))
        assertEquals("config.json", NativeFileDialog.buildSuggestedFileName("config.json", "json"))
        assertEquals("config.JSON", NativeFileDialog.buildSuggestedFileName("config.JSON", "json"))
        assertEquals("config.json", NativeFileDialog.buildSuggestedFileName("  config  ", ".JSON"))
        assertEquals("config.txt.json", NativeFileDialog.buildSuggestedFileName("config.txt", "json"))
        assertEquals("config", NativeFileDialog.buildSuggestedFileName("config", "   "))
        assertEquals("config", NativeFileDialog.buildSuggestedFileName("config", null))
        assertEquals("", NativeFileDialog.buildSuggestedFileName("   ", "json"))
    }

    @Test
    fun stripMatchingExtensionRemovesCaseInsensitiveSuffixOnly() {
        assertEquals("config", NativeFileDialog.stripMatchingExtension("config.json", "json"))
        assertEquals("config", NativeFileDialog.stripMatchingExtension("config.JSON", ".json"))
        assertEquals("config", NativeFileDialog.stripMatchingExtension("  config  ", "json"))
        assertEquals("config.txt", NativeFileDialog.stripMatchingExtension("config.txt", "json"))
        assertEquals("config.json", NativeFileDialog.stripMatchingExtension("config.json", "   "))
        assertEquals("config.json", NativeFileDialog.stripMatchingExtension("config.json", null))
    }

    @Test
    fun resolveValidDirectoryAcceptsOnlyExistingDirectories() {
        val tempDir = Files.createTempDirectory("easyadb-native-dialog-test-").toFile()
        try {
            val regularFile = File(tempDir, "sample.txt").apply { writeText("test", Charsets.UTF_8) }
            val missingDir = File(tempDir, "does-not-exist")

            assertEquals(tempDir, NativeFileDialog.resolveValidDirectory(tempDir))
            assertNull(NativeFileDialog.resolveValidDirectory(regularFile))
            assertNull(NativeFileDialog.resolveValidDirectory(missingDir))
            assertNull(NativeFileDialog.resolveValidDirectory(null))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun buildGradleDeclaresMacOsAppearanceAndLocalizations() {
        val gradleFile = File("build.gradle.kts")
        assertTrue(gradleFile.isFile, "Expected build.gradle.kts at repository root")
        val content = gradleFile.readText(Charsets.UTF_8)
        assertTrue(content.contains("CFBundleAllowMixedLocalizations"))
        assertTrue(content.contains("CFBundleLocalizations"))
        assertTrue(content.contains("\"zh-Hans\""))
        assertTrue(content.contains("\"zh_CN\""))
        assertTrue(content.contains("\"en\""))
        assertTrue(content.contains("prepareMacOsDevBundle"))
        assertTrue(content.contains("javaLauncher.set("))
        assertTrue(content.contains("codesign"))
        assertTrue(content.contains("File(contentsDir, \"lib\")"))
        assertTrue(content.contains("-Dapple.awt.application.appearance=system"))
    }
}
