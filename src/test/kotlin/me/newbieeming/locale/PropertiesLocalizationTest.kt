package me.newbieeming.locale

import java.util.Locale
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PropertiesLocalizationTest {
    @Test
    fun translationsMatchDefaultResourceKeysAndFormatArguments() {
        val default = properties("strings.properties")
        val signature = Regex("""%(?:\d+\$)?[,.\d]*[dfs]""")
        for (name in listOf("strings_en.properties", "strings_zh.properties")) {
            val translation = properties(name)
            assertEquals(default.stringPropertyNames(), translation.stringPropertyNames(), name)
            for (key in default.stringPropertyNames()) {
                val expected = signature.findAll(default.getProperty(key)).map { it.value }.sorted().toList()
                val text = translation.getProperty(key)
                assertTrue(text.isNotBlank(), "$name/$key")
                assertEquals(expected, signature.findAll(text).map { it.value }.sorted().toList(), "$name/$key")
            }
        }
    }

    @Test
    fun explicitLocalesAndEnglishFallbackWork() {
        val chinese = PropertiesLocalization.create("strings", Locale.SIMPLIFIED_CHINESE)
        val english = PropertiesLocalization.create("strings", Locale.ENGLISH)
        val fallback = PropertiesLocalization.create("strings", Locale.JAPAN)
        assertEquals("任务列表", chinese.get("tasks.title"))
        assertEquals("Task list", english.get("tasks.title"))
        assertEquals(english.get("tasks.title"), fallback.get("tasks.title"))
        assertEquals("标题栏不透明度 · 80%", chinese.get("settings.titlebar.alphaValue", 80))
        assertEquals("1,024 bytes", english.get("file.bytes", 1024))
    }

    private fun properties(name: String) = Properties().apply {
        val resource = requireNotNull(PropertiesLocalizationTest::class.java.classLoader.getResourceAsStream(name))
        resource.bufferedReader(Charsets.UTF_8).use { load(it) }
    }
}
