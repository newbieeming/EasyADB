package me.newbieeming.screen.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HomeStorageTest {
    @Test
    fun parsesAndroidDfReportInBytes() {
        val output = """
            Filesystem      1K-blocks     Used Available Use% Mounted on
            /dev/block/dm-4      2048      512      1500  26% /data/user/0
        """.trimIndent()
        assertEquals(HomeStorage(2_097_152, 524_288, 1_536_000), parseHomeStorage(output))
    }

    @Test
    fun ignoresMissingOrInvalidReports() {
        assertNull(parseHomeStorage("df: /data: Permission denied"))
        assertNull(parseHomeStorage("none 0 0 0 0% /data"))
        assertNull(parseHomeStorage("none 100 150 20 150% /data"))
    }
}
