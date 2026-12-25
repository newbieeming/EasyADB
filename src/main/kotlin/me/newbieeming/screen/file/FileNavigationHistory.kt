package me.newbieeming.screen.file

internal class FileNavigationHistory {
    companion object {
        internal const val MAX_HISTORY_SIZE = 100
    }

    private val backStack = ArrayDeque<String>()
    private val forwardStack = ArrayDeque<String>()

    /** 返回是否可以后退 */
    fun canGoBack(): Boolean = backStack.isNotEmpty()

    /** 返回是否可以前进 */
    fun canGoForward(): Boolean = forwardStack.isNotEmpty()

    /**
     * 记录一次目录跳转
     *
     * @param fromPath 跳转前目录
     * @param toPath 跳转后目录
     */
    fun record(fromPath: String, toPath: String) {
        if (fromPath.isBlank() || toPath.isBlank() || fromPath == toPath) return
        pushBounded(backStack, fromPath)
        forwardStack.clear()
    }

    /**
     * 返回上一个目录
     *
     * @param currentPath 当前目录
     * @return 上一个目录，历史为空时返回 null
     */
    fun goBack(currentPath: String): String? {
        if (backStack.isEmpty()) return null
        pushBounded(forwardStack, currentPath)
        return backStack.removeLast()
    }

    /**
     * 返回下一个目录
     *
     * @param currentPath 当前目录
     * @return 下一个目录，历史为空时返回 null
     */
    fun goForward(currentPath: String): String? {
        if (forwardStack.isEmpty()) return null
        pushBounded(backStack, currentPath)
        return forwardStack.removeLast()
    }

    /** 清空全部目录历史 */
    fun clear() {
        backStack.clear()
        forwardStack.clear()
    }

    private fun pushBounded(stack: ArrayDeque<String>, path: String) {
        if (stack.size >= MAX_HISTORY_SIZE) stack.removeFirst()
        stack.addLast(path)
    }
}
