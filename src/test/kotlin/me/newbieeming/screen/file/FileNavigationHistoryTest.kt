package me.newbieeming.screen.file

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FileNavigationHistoryTest {
    @Test
    fun recordAddsPreviousDirectory() {
        val history = FileNavigationHistory()

        history.record("/sdcard", "/sdcard/Download")

        assertTrue(history.canGoBack())
        assertFalse(history.canGoForward())
        assertEquals("/sdcard", history.goBack("/sdcard/Download"))
    }

    @Test
    fun recordIgnoresBlankAndEqualDirectories() {
        val history = FileNavigationHistory()

        history.record("/sdcard", "/sdcard")
        history.record("", "/sdcard/Download")
        history.record("/sdcard", " ")

        assertFalse(history.canGoBack())
        assertFalse(history.canGoForward())
    }

    @Test
    fun newNavigationClearsForwardHistory() {
        val history = FileNavigationHistory()
        history.record("/sdcard", "/sdcard/Download")
        assertEquals("/sdcard", history.goBack("/sdcard/Download"))

        history.record("/sdcard", "/sdcard/DCIM")

        assertFalse(history.canGoForward())
    }

    @Test
    fun backAndForwardRoundTrip() {
        val history = FileNavigationHistory()
        history.record("/sdcard", "/sdcard/Download")
        history.record("/sdcard/Download", "/sdcard/Download/archive")

        assertEquals("/sdcard/Download", history.goBack("/sdcard/Download/archive"))
        assertEquals("/sdcard", history.goBack("/sdcard/Download"))
        assertEquals("/sdcard/Download", history.goForward("/sdcard"))
        assertEquals("/sdcard/Download/archive", history.goForward("/sdcard/Download"))
    }

    @Test
    fun recordTrimsOldestHistoryAtCapacity() {
        val history = FileNavigationHistory()
        val navigationCount = FileNavigationHistory.MAX_HISTORY_SIZE + 2

        repeat(navigationCount) { index ->
            history.record("/path/$index", "/path/${index + 1}")
        }

        var currentPath = "/path/$navigationCount"
        repeat(FileNavigationHistory.MAX_HISTORY_SIZE) {
            currentPath = requireNotNull(history.goBack(currentPath))
        }

        assertEquals("/path/2", currentPath)
        assertFalse(history.canGoBack())
        assertNull(history.goBack(currentPath))
    }

    @Test
    fun clearRemovesAllHistory() {
        val history = FileNavigationHistory()
        history.record("/sdcard", "/sdcard/Download")
        history.goBack("/sdcard/Download")

        history.clear()

        assertFalse(history.canGoBack())
        assertFalse(history.canGoForward())
        assertNull(history.goBack("/sdcard"))
        assertNull(history.goForward("/sdcard"))
    }
}
