package me.newbieeming.component

import kotlin.test.Test
import kotlin.test.assertEquals

class AppUpdateDialogTest {

    @Test
    fun `parseReleaseNotes groups sections, bullets, sub-bullets and counts top-level items`() {
        val raw = """
            ### Added
            - **桌面端主题体系与一体化顶栏**:
              - 新增三套桌面主题 (`ThemeScreen`)
              - 支持顶栏一键切换导航栏
            - **Scrcpy 自动检测**: 自动扫描 `PATH`

            ---

            ### Fixed
            - 修复重复下载问题
        """.trimIndent()

        val sections = parseReleaseNotes(raw)
        assertEquals(2, sections.size)

        val added = sections[0]
        assertEquals("Added", added.heading)
        assertEquals(2, added.topLevelCount)
        assertEquals(4, added.items.size)
        assertEquals(ReleaseNoteItemKind.Bullet, added.items[0].kind)
        assertEquals(ReleaseNoteItemKind.SubBullet, added.items[1].kind)
        assertEquals(ReleaseNoteItemKind.SubBullet, added.items[2].kind)
        assertEquals(ReleaseNoteItemKind.Bullet, added.items[3].kind)

        val fixed = sections[1]
        assertEquals("Fixed", fixed.heading)
        assertEquals(1, fixed.topLevelCount)
        assertEquals("修复重复下载问题", fixed.items.single().text)
    }

    @Test
    fun `parseReleaseNotes handles blank and plain paragraph input`() {
        assertEquals(emptyList(), parseReleaseNotes("   \n  "))

        val sections = parseReleaseNotes("常规维护与性能优化。")
        assertEquals(1, sections.size)
        assertEquals(null, sections[0].heading)
        assertEquals(0, sections[0].topLevelCount)
        assertEquals(ReleaseNoteItemKind.Paragraph, sections[0].items.single().kind)
    }
}
