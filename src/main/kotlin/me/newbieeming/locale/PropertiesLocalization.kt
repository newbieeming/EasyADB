package me.newbieeming.locale

import me.newbieeming.Config
import java.util.Locale
import java.util.MissingResourceException
import java.util.ResourceBundle

class PropertiesLocalization(private val resourceBundle: ResourceBundle, private val locale: Locale) {
    /**
     * 获取字符串（无参数）
     */
    fun get(key: String): String = resourceBundle.getString(key)

    fun get(key: String, vararg args: Any): String = String.format(locale, get(key), *args)

    companion object {
        /**
         * 加载指定语言的 ResourceBundle
         * @param baseName 资源文件基础名
         * @param locale 语言环境（如 Locale.CHINA）
         */
        @Throws(MissingResourceException::class)
        fun create(baseName: String, locale: Locale = Config.locale): PropertiesLocalization {
            val control = ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES)
            return PropertiesLocalization(ResourceBundle.getBundle(baseName, locale, control), locale)
        }
    }
}
