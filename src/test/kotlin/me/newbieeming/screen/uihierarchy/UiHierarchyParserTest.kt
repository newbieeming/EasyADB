package me.newbieeming.screen.uihierarchy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UiHierarchyParserTest {
    private val xml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <hierarchy rotation="0">
          <node class="android.widget.FrameLayout" resource-id="com.demo:id/root" text="" content-desc="Root container" package="com.demo" bounds="[0,0][1080,2400]" clickable="false" enabled="true" focusable="false" focused="false" selected="false" checked="false" checkable="false" scrollable="false" long-clickable="false" password="false">
            <node class="androidx.cardview.widget.CardView" resource-id="com.demo:id/card" text="Hello" content-desc="Greeting card" package="com.demo" bounds="[0,0][1080,1200]" clickable="true" enabled="true" focusable="true" focused="true" selected="false" checked="false" checkable="false" scrollable="true" long-clickable="true" password="false">
              <node class="android.widget.TextView" resource-id="com.demo:id/title" text="Open Settings" content-desc="Settings button" package="com.demo" bounds="[100,200][500,400]" clickable="true" enabled="true" focusable="true" focused="false" selected="true" checked="false" checkable="false" scrollable="false" long-clickable="false" password="false" />
              <node class="android.widget.TextView" resource-id="com.demo:id/subtitle" text="Smaller overlay" content-desc="" package="com.demo" bounds="[100,200][300,300]" clickable="false" enabled="false" focusable="false" focused="false" selected="false" checked="true" checkable="true" scrollable="false" long-clickable="false" password="true" />
            </node>
          </node>
        </hierarchy>
    """.trimIndent()

    private val multiWindowXml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <hierarchy source="ui-agent" rotation="0">
          <window id="10" title="Background" type="application" layer="5" active="true" focused="false" bounds="[0,0][1080,2400]">
            <node index="0" class="android.widget.FrameLayout" resource-id="com.demo:id/root" text="" content-desc="" package="com.demo" bounds="[0,0][1080,2400]">
              <node index="0" class="android.widget.Button" resource-id="com.demo:id/background" text="Background button" content-desc="" package="com.demo" bounds="[100,100][500,400]" clickable="true" enabled="true" />
            </node>
          </window>
          <window id="20" title="Floating ball" type="accessibility_overlay" layer="30" active="false" focused="true" bounds="[0,0][1080,2400]">
            <node index="0" class="android.widget.FrameLayout" resource-id="com.overlay:id/root" text="" content-desc="Overlay" package="com.overlay" bounds="[0,0][1080,2400]" />
          </window>
        </hierarchy>
    """.trimIndent()

    @Test
    fun parsesNodePathsTitlesBoundsAndFlags() {
        val tree = parseUiHierarchyXml(xml)
        val root = tree.root ?: error("root missing")
        val card = root.children.single()
        val title = card.children[0]
        val subtitle = card.children[1]

        assertEquals("0", root.id)
        assertEquals("0/0", card.id)
        assertEquals("0/0/0", title.id)
        assertEquals("0/0/1", subtitle.id)
        assertEquals(listOf(0, 1, 2), listOf(root.depth, card.depth, title.depth))
        assertEquals("FrameLayout[0]", root.displayTitle)
        assertEquals("CardView[0]", card.displayTitle)
        assertEquals("TextView[1]", subtitle.displayTitle)
        assertEquals("root", root.shortResourceId)
        assertEquals("[100,200][500,400] (400×200)", title.bounds.formatDisplay())
        assertTrue(card.clickable)
        assertTrue(card.scrollable)
        assertTrue(card.longClickable)
        assertTrue(card.focused)
        assertTrue(title.selected)
        assertFalse(subtitle.enabled)
        assertTrue(subtitle.checked)
        assertTrue(subtitle.checkable)
        assertTrue(subtitle.password)
        assertEquals("***", subtitle.text)
        assertEquals("", subtitle.contentDesc)
        assertTrue(searchUiHierarchyNodes(tree, "Smaller overlay").matchIds.isEmpty())
        assertTrue(title.bounds.contains(100, 200))
        assertFalse(title.bounds.contains(500, 400))
    }

    @Test
    fun searchOnlyMatchesTheFourSupportedFields() {
        val tree = parseUiHierarchyXml(xml)

        val settings = searchUiHierarchyNodes(tree, "settings")
        assertEquals(listOf("0/0/0"), settings.matchIds)
        assertEquals(setOf("0", "0/0"), settings.ancestorIds)

        val classMatches = searchUiHierarchyNodes(tree, "cardview")
        assertEquals(listOf("0/0"), classMatches.matchIds)

        val resourceMatches = searchUiHierarchyNodes(tree, "com.demo:id/card")
        assertEquals(listOf("0/0"), resourceMatches.matchIds)

        assertTrue(searchUiHierarchyNodes(tree, "com.demo").matchIds.isNotEmpty())
        assertTrue(searchUiHierarchyNodes(tree, "package").matchIds.isEmpty())
        assertTrue(searchUiHierarchyNodes(tree, "1080").matchIds.isEmpty())
        assertTrue(searchUiHierarchyNodes(tree, " ").matchIds.isEmpty())
    }

    @Test
    fun findsDeepestSmallestAndLatestNodeAtPoint() {
        val tree = parseUiHierarchyXml(xml)

        assertEquals("0/0/1", findDeepestNodeAt(tree, 200, 250)?.id)
        assertEquals("0/0", findDeepestNodeAt(tree, 700, 700)?.id)
        assertNull(findDeepestNodeAt(tree, 2000, 2000))
    }

    @Test
    fun buildsAncestorPathAndFlattensExpandedNodes() {
        val tree = parseUiHierarchyXml(xml)

        assertEquals(listOf("0", "0/0"), ancestorPath(tree, "0/0/0").map(UiHierarchyNode::id))
        assertEquals(listOf("0"), flattenVisibleNodes(tree, emptySet()).map(UiHierarchyNode::id))
        assertEquals(
            listOf("0", "0/0"),
            flattenVisibleNodes(tree, setOf("0")).map(UiHierarchyNode::id)
        )
        assertEquals(
            listOf("0", "0/0", "0/0/0", "0/0/1"),
            flattenVisibleNodes(tree, setOf("0", "0/0")).map(UiHierarchyNode::id)
        )
    }

    @Test
    fun rejectsDocumentTypeDeclarations() {
        val externalEntityXml = """
            <?xml version="1.0"?>
            <!DOCTYPE hierarchy [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
            <hierarchy><node class="android.view.View" text="&xxe;" bounds="[0,0][10,10]" /></hierarchy>
        """.trimIndent()

        assertFails { parseUiHierarchyXml(externalEntityXml) }
    }

    @Test
    fun respectsXmlIndexAttributeAndExcludesPackageFromSearch() {
        val compressedXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <hierarchy rotation="0">
              <node index="0" class="android.widget.FrameLayout" resource-id="" text="" content-desc="" package="com.unique.pkg.only" bounds="[0,0][1920,720]">
                <node index="3" class="androidx.cardview.widget.CardView" resource-id="com.ivi:id/card_music" text="Song" content-desc="Music card" package="com.unique.pkg.only" bounds="[100,100][500,400]" />
              </node>
            </hierarchy>
        """.trimIndent()

        val tree = parseUiHierarchyXml(compressedXml)
        val card = tree.root?.children?.single() ?: error("card missing")
        assertEquals("0/0", card.id)
        assertEquals(3, card.index)
        assertEquals("CardView[3]", card.displayTitle)
        assertTrue(searchUiHierarchyNodes(tree, "unique.pkg").matchIds.isEmpty())
        assertEquals(listOf("0/0"), searchUiHierarchyNodes(tree, "Music card").matchIds)
    }

    @Test
    fun masksOnlyConfirmedPasswordsWhenReadingViewDebug() {
        val dump = """
            android.widget.FrameLayout@a getWidth()=3,100
             android.widget.TextView@b text:mText=5,Label text:getSelectionStart()=2,-1
             android.widget.EditText@c text:mText=5,Alice getContentDescription()=4,User
             demo.CustomInput@d text:mText=4,Note text:getSelectionStart()=1,0
             android.widget.EditText@e text:mText=6,secret text:getInputType()=7,0x80081 getContentDescription()=6,secret
             android.widget.EditText@f text:mText=4,Name text:getInputType()=1,1
             demo.CustomInput@10 text:mText=6,secret isPassword()=4,true
        """.trimIndent()
        val root = parseViewDebug("Demo", dump, "debug")?.root ?: error("Missing ViewDebug root")
        assertEquals(listOf("Label", "Alice", "Note", "***", "Name", "***"), root.children.map { it.text })
        assertEquals("User", root.children[1].contentDesc)
        assertFalse(root.children[1].password)
        assertTrue(root.children[3].password)
        assertEquals("***", root.children[3].contentDesc)
        val tree = UiHierarchyTree(listOf(root))
        assertTrue(searchUiHierarchyNodes(tree, "secret").matchIds.isEmpty())
        assertEquals(listOf(root.children[1].id), searchUiHierarchyNodes(tree, "Alice").matchIds)
    }

    @Test
    fun matchesSamePackageWindowsByTitleThenByDescendingLayer() {
        val tree = parseUiHierarchyXml(multiWindowXml.replace("com.overlay", "com.demo"))
        val dump = """
            Window #0 Window{a u0 Overlay}:
              mOwnerUid=10123 package=com.demo
              mFrame=[0,0][1080,2400] NOT_TOUCHABLE
            Window #1 Window{b u0 Background}:
              mOwnerUid=10123 package=com.demo
              mFrame=[0,0][1080,2400]
        """.trimIndent()
        fun matchedIds(output: String): List<String?> {
            val windows = windowInfo(output)
            val matches = matchPrimaryWindows(windows, tree.windows.zip(tree.roots).toMutableList(), emptyMap())
            return windows.map { matches[it]?.first?.id }
        }
        assertEquals(listOf("20", "10"), matchedIds(dump.replace("Background", "Overlay")))
        assertEquals(listOf("10", "20"), matchedIds(dump.replace("Background", "Floating ball")))
        assertEquals(listOf(null, "10"), matchedIds(dump.replaceFirst("com.demo", "com.other")))
    }

    @Test
    fun parsesWindowsAndPrefersHigherWindowLayerDuringHitTesting() {
        val tree = parseUiHierarchyXml(multiWindowXml)

        assertEquals(
            listOf("10", "20"),
            tree.windows.map(UiHierarchyWindow::id)
        )
        assertEquals("Floating ball", tree.windows[1].title)
        assertEquals("accessibility_overlay", tree.windows[1].type)
        assertEquals(30, tree.windows[1].layer)
        assertFalse(tree.windows[1].active)
        assertTrue(tree.windows[1].focused)
        assertEquals("[0,0][1080,2400]", tree.windows[1].bounds.formatRaw())

        assertEquals(listOf("w0/0", "w1/0"), tree.roots.map(UiHierarchyNode::id))
        assertEquals(5, tree.roots[0].windowLayer)
        assertEquals("Background", tree.roots[0].windowTitle)
        assertEquals(30, tree.roots[1].windowLayer)

        val hit = findDeepestNodeAt(tree, 200, 250)
        assertEquals("w1/0", hit?.id)
        assertEquals(
            "/android.widget.FrameLayout[0]",
            nodeRoute(tree, "w1/0")
        )
        assertEquals(
            "/android.widget.FrameLayout[0]/android.widget.Button[0]",
            nodeRoute(tree, "w0/0/0")
        )
    }
}
