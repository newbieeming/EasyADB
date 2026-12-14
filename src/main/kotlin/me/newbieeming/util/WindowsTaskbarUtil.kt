package me.newbieeming.util

import com.sun.jna.Memory
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.WString
import com.sun.jna.ptr.IntByReference
import org.jetbrains.skiko.OS
import org.jetbrains.skiko.hostOs

internal object WindowsTaskbarUtil {
    private const val SUB_KEY = "Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize"
    private const val VALUE_NAME = "SystemUsesLightTheme"
    private const val RRF_RT_REG_DWORD = 0x00000010
    private val hkeyCurrentUser = Pointer.createConstant(0x80000001.toInt().toLong())

    private val regGetValueW by lazy {
        NativeLibrary.getInstance("advapi32").getFunction("RegGetValueW")
    }

    /**
     * 判断 Windows 任务栏是否处于深色模式（读取注册表 SystemUsesLightTheme：0 为深色，1 为浅色）
     */
    fun isTaskbarDark(fallbackIsDark: Boolean, os: OS = hostOs): Boolean {
        if (!os.isWindows) return fallbackIsDark
        return resolveTaskbarDark(readSystemUsesLightTheme(), fallbackIsDark)
    }

    internal fun resolveTaskbarDark(systemUsesLightTheme: Int?, fallbackIsDark: Boolean): Boolean =
        when (systemUsesLightTheme) {
            0 -> true
            1 -> false
            else -> fallbackIsDark
        }

    private fun readSystemUsesLightTheme(): Int? = runCatching {
        val data = Memory(Int.SIZE_BYTES.toLong())
        val size = IntByReference(Int.SIZE_BYTES)
        val status = regGetValueW.invokeInt(
            arrayOf(
                hkeyCurrentUser,
                WString(SUB_KEY),
                WString(VALUE_NAME),
                RRF_RT_REG_DWORD,
                null,
                data,
                size
            )
        )
        if (status == 0 && size.value == Int.SIZE_BYTES) data.getInt(0) else null
    }.getOrNull()
}
