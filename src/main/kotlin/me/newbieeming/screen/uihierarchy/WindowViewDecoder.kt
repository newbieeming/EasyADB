package me.newbieeming.screen.uihierarchy

import java.io.DataInputStream
import java.io.IOException
import java.util.zip.ZipInputStream
import kotlin.math.roundToInt

internal data class WindowView(val title: String, val hash: Int?, val root: UiHierarchyNode)

internal fun decodeWindowViews(bytes: ByteArray): List<WindowView> = buildList {
    ZipInputStream(bytes.inputStream()).use { zip ->
        while (true) {
            val entry = zip.nextEntry ?: break
            try {
                val input = DataInputStream(zip)
                val origin = mutableMapOf<Int, String>()
                // ViewHierarchyEncoder 在根对象之前写入窗口位置，在末尾写入属性名称表。
                repeat(2) { origin[input.key()] = input.scalar(input.readUnsignedByte().toChar()) }
                input.expect('M')
                val view = input.properties(0)
                input.expect('M')
                val keys = input.properties(0).values.entries.associate { it.value to it.key }
                val root = view.node(
                    keys, "wm$size", null, 0, 0,
                    origin[keys["window:left"]]?.toIntOrNull() ?: 0,
                    origin[keys["window:top"]]?.toIntOrNull() ?: 0
                ) ?: continue
                add(WindowView(entry.name, view.values[keys["meta:__hash__"]]?.toIntOrNull(), root))
            } catch (_: IOException) {
                // 窗口在导出期间关闭时，保留其他条目。
            }
        }
    }
}

private fun DataInputStream.expect(tag: Char) {
    if (readUnsignedByte() != tag.code) throw IOException("Invalid ViewHierarchyEncoder tag")
}

private fun DataInputStream.key(): Int {
    expect('S')
    return readUnsignedShort()
}

private fun DataInputStream.scalar(tag: Char): String {
    when (tag) {
        'Z' -> return readBoolean().toString()
        'B' -> return readByte().toString()
        'S' -> return readShort().toString()
        'I' -> return readInt().toString()
        'J' -> return readLong().toString()
        'F' -> return readFloat().toString()
        'D' -> return readDouble().toString()
        'R' -> return ByteArray(readUnsignedShort()).also(::readFully).toString(Charsets.UTF_8)
    }
    throw IOException("Unknown ViewHierarchyEncoder tag: $tag")
}

private class EncodedView {
    val values = mutableMapOf<Int, String>()
    val objects = mutableMapOf<Int, EncodedView>()
}

private fun DataInputStream.properties(depth: Int): EncodedView {
    if (depth > 256) throw IOException("View hierarchy too deep")
    val view = EncodedView()
    while (true) {
        val key = key()
        if (key == 0) return view
        val tag = readUnsignedByte().toChar()
        if (tag == 'M') {
            view.objects[key] = properties(depth + 1)
            continue
        }
        view.values[key] = scalar(tag)
    }
}

private fun EncodedView.node(
    keys: Map<String, Int>, id: String, parent: String?, depth: Int, index: Int, x: Int, y: Int
): UiHierarchyNode? {
    fun value(name: String) = values[keys[name]].orEmpty()
    fun number(name: String) = value(name).toFloatOrNull()?.roundToInt() ?: 0
    if (number("misc:visibility") != 0) return null
    val left = x + number("layout:left") + number("drawing:translationX")
    val top = y + number("layout:top") + number("drawing:translationY")
    val bounds = UiBounds(left, top, left + number("layout:width"), top + number("layout:height"))
    val className = value("meta:__name__")
    val password = value("text:password").toBoolean() || isPasswordInput(value("text:inputType"))
    val resource = value("id").takeUnless { it == "NO_ID" || it == "-1" }.orEmpty()
    return UiHierarchyNode(
        id = id, parentId = parent, depth = depth, index = index,
        className = className, shortClassName = shortClassName(className),
        resourceId = resource, shortResourceId = resource.substringAfterLast('/'),
        text = value("text:text").maskPassword(password),
        contentDesc = value("accessibility:contentDescription").maskPassword(password),
        packageName = "", bounds = bounds, rawBounds = bounds.formatRaw(),
        clickable = value("misc:clickable").toBoolean(), enabled = value("misc:enabled").toBoolean(),
        focusable = value("focus:isFocusable").toBoolean(), focused = value("focus:isFocused").toBoolean(),
        selected = value("misc:selected").toBoolean(), checked = value("misc:checked").toBoolean(),
        checkable = false, scrollable = false, longClickable = false, password = password,
        source = "WindowManager",
        children = (0 until number("meta:__childCount__")).mapNotNull { i ->
            objects[keys["meta:__child__$i"]]?.node(
                keys, "$id/$i", id, depth + 1, i,
                left - number("scrolling:scrollX"), top - number("scrolling:scrollY")
            )
        }
    )
}
