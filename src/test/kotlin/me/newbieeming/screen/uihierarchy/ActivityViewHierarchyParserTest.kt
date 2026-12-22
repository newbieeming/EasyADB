package me.newbieeming.screen.uihierarchy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ActivityViewHierarchyParserTest {
    private val carDump = """
        ACTIVITY com.txznet.txz/com.txznet.reserve.activity.ReserveNoHistoryStandardActivity6 aa9bac6 pid=32735
          View Hierarchy:
            com.android.internal.policy.DecorView{49ac2a V.E..... ... 0,0-1280,720}
              android.widget.LinearLayout{44f4a1b V.E..... ... 0,0-1280,720}
                android.view.ViewStub{a38f7b8 G.E..... ... 0,0-0,0 #10201b3 android:id/action_mode_bar_stub}
                android.widget.FrameLayout{60bb991 V.E..... ... 0,60-1280,720 #1020002 android:id/content}
                  com.txznet.plugin.smarthandy.ui.servicehall.ServiceHallMainView{d4f2bc5 V.E..... ... 0,0-1280,660}
                    android.widget.TextView{a12f00b VFED..C. ... 509,2-705,50}
                      android.widget.TextView{2b5bee8 GFED..C. ... 0,0-0,0}
    """.trimIndent()

    @Test
    fun parsesCarDumpAndAccumulatesScreenCoordinates() {
        val hierarchy = assertNotNull(
            parseActivityViewHierarchy(carDump, "com.txznet.txz/com.txznet.reserve.activity.ReserveNoHistoryStandardActivity6")
        )
        val tree = UiHierarchyTree(roots = listOf(hierarchy.root), windows = listOf(hierarchy.window))
        val decor = hierarchy.root
        val content = tree.allNodes.first { it.resourceId == "android:id/content" }
        val serviceHall = tree.allNodes.first { it.shortClassName == "ServiceHallMainView" }
        val title = tree.allNodes.first { it.shortClassName == "TextView" }

        assertEquals("dumpsys-0", hierarchy.window.id)
        assertEquals("ReserveNoHistoryStandardActivity6 (dumpsys)", hierarchy.window.title)
        assertEquals("application", hierarchy.window.type)
        assertTrue(hierarchy.window.active)
        assertTrue(hierarchy.window.focused)
        assertEquals(UiBounds(0, 0, 1280, 720), hierarchy.window.bounds)
        assertEquals("d0/0", decor.id)
        assertEquals(UiBounds(0, 60, 1280, 720), content.bounds)
        assertEquals(UiBounds(0, 60, 1280, 720), serviceHall.bounds)
        assertEquals(UiBounds(509, 62, 705, 110), title.bounds)
        assertEquals("[509,62][705,110]", title.rawBounds)
    }

    @Test
    fun parsesAndroid35DecorTitleAndExtendedFlags() {
        val dump = """
            ACTIVITY com.demo/.Main 100 pid=1
              View Hierarchy:
                com.android.internal.policy.DecorView{a30 V.E...... R......D 0,0-1080,2400 aid=0}[Main]
                  android.view.ViewStub{b31 G.E...... ........ 0,0-0,0}
                  android.widget.Button{c32 VFED..CLX .FSpHAID 10,20-110,80 #7f0a0010 app:id/ok aid=1}
        """.trimIndent()

        val root = assertNotNull(parseActivityViewHierarchy(dump)).root
        assertEquals("DecorView", root.shortClassName)
        assertEquals(UiBounds(0, 0, 1080, 2400), root.bounds)
        val button = root.children.single()
        assertEquals("com.demo:id/ok", button.resourceId)
        assertTrue(button.clickable)
        assertTrue(button.longClickable)
        assertTrue(button.focused)
        assertTrue(button.selected)
    }

    @Test
    fun rejectsUnrelatedActivityWhenTargetIsMissingOrHasNoVisibleRoot() {
        val dump = """
            ACTIVITY com.demo/.Main 100 pid=1
              View Hierarchy:
                android.widget.FrameLayout{1 I.E...... ........ 0,0-200,200}
            ACTIVITY com.demo/.Other 200 pid=2
              View Hierarchy:
                android.widget.FrameLayout{2 V.E...... ........ 0,0-200,200}
        """.trimIndent()

        assertNull(parseActivityViewHierarchy(dump, "com.demo/.Main"))
        assertNull(parseActivityViewHierarchy(dump, "com.demo/.Missing"))
        assertNull(parseActivityViewHierarchy(dump, "com.maps/.Other"))
        assertEquals("Other (dumpsys)", parseActivityViewHierarchy(dump)?.window?.title)
    }

    @Test
    fun skipsGoneAndInvisibleSubtreesWithoutMisplacingSiblings() {
        val dump = """
            ACTIVITY com.demo/.Main
              View Hierarchy:
                android.widget.FrameLayout{1 V.E..... ... 0,0-200,200}
                  android.widget.LinearLayout{2 G.E..... ... 10,10-190,190}
                    android.widget.TextView{3 V.E..... ... 0,0-50,50}
                  android.widget.FrameLayout{4 V.E..... ... 20,20-180,180}
                    android.widget.TextView{5 I.E..... ... 0,0-40,40}
                      android.widget.TextView{6 V.E..... ... 0,0-30,30}
                    android.widget.TextView{7 V.E..... ... 5,5-35,35 #8}
        """.trimIndent()

        val hierarchy = assertNotNull(parseActivityViewHierarchy(dump, "com.demo/.Main"))
        val root = hierarchy.root
        val content = root.children.single()
        val sibling = content.children.single()

        assertEquals("FrameLayout", content.shortClassName)
        assertEquals(0, content.index)
        assertEquals("d0/0/0", content.id)
        assertEquals("TextView", sibling.shortClassName)
        assertEquals("#8", sibling.resourceId)
        assertEquals(0, sibling.index)
        assertEquals("d0/0/0/0", sibling.id)
        val nodes = UiHierarchyTree(listOf(root)).allNodes
        assertEquals(3, nodes.size)
        assertFalse(nodes.any { it.shortClassName == "LinearLayout" })
        assertFalse(nodes.any { it.bounds == UiBounds(20, 20, 50, 50) })
        assertTrue(nodes.any { it.bounds == UiBounds(25, 25, 55, 55) })
    }

    @Test
    fun matchesNormalizedComponentAndParsesFlagsAndResourceIds() {
        val dump = """
            ACTIVITY com.google.android.apps.maps/com.google.android.maps.MapsActivity 100 pid=1
              View Hierarchy:
                com.google.android.maps.MapView{1 V.E..... ... 0,0-100,100}
            ACTIVITY com.txznet.txz/com.txznet.reserve.activity.ReserveNoHistoryStandardActivity6 200 pid=2
              View Hierarchy:
                android.widget.FrameLayout{2 V.E..... ... 0,0-100,100}
                  com.demo.OldTargetView{3 V.E..... ... 0,0-100,100}
            ACTIVITY com.txznet.txz/com.txznet.reserve.activity.ReserveNoHistoryStandardActivity6 300 pid=3
              View Hierarchy:
                android.widget.FrameLayout{4 V.E..... ... 0,0-200,200}
                  android.widget.Button{5 VFEDH.CL FS. 10,20-110,80 #7f0a0010 app:id/btn_ok}
                  android.widget.TextView{6 V.E..... ... 0,0-20,20 #8}
        """.trimIndent()

        val hierarchy = assertNotNull(
            parseActivityViewHierarchy(
                dump,
                "com.txznet.txz/com.txznet.reserve.activity.ReserveNoHistoryStandardActivity6"
            )
        )
        val root = hierarchy.root
        val button = root.children.first()
        val plainIdNode = root.children.last()

        assertEquals(2, root.children.size, root.children.joinToString { it.className })
        assertFalse(root.children.any { it.className == "com.demo.OldTargetView" })
        assertEquals("android.widget.Button", button.className)
        assertEquals("com.txznet.txz:id/btn_ok", button.resourceId)
        assertEquals("btn_ok", button.shortResourceId)
        assertTrue(button.focusable)
        assertTrue(button.enabled)
        assertTrue(button.scrollable)
        assertTrue(button.clickable)
        assertTrue(button.longClickable)
        assertTrue(button.focused)
        assertTrue(button.selected)
        assertEquals("#8", plainIdNode.resourceId)
    }

    @Test
    fun matchesShorthandAndFullComponentForms() {
        val dump = """
            ACTIVITY com.demo/com.demo.Main 100 pid=1
              View Hierarchy:
                com.demo.ShortView{1 V.E..... ... 0,0-20,20}
        """.trimIndent()

        assertNotNull(parseActivityViewHierarchy(dump, "com.demo/.Main"))
        assertNotNull(parseActivityViewHierarchy(dump, "com.demo/com.demo.Main"))
    }

    @Test
    fun mergePlacesSupplementAboveAppsAndRaisesCoveredSystemWindows() {
        val baseTree = parseUiHierarchyXml(
            """
                <hierarchy>
                  <window id="maps" title="Maps" type="application" layer="0" active="true" focused="false" bounds="[0,0][1280,720]">
                    <node class="android.widget.FrameLayout" package="com.google.android.apps.maps" bounds="[0,0][1280,720]">
                      <node class="android.widget.Button" package="com.google.android.apps.maps" bounds="[200,200][800,600]" />
                    </node>
                  </window>
                  <window id="status" title="StatusBar" type="system" layer="1" active="false" focused="true" bounds="[0,0][1280,40]">
                    <node class="android.view.View" package="com.android.systemui" bounds="[0,0][1280,40]" />
                  </window>
                </hierarchy>
            """.trimIndent()
        )
        val supplement = assertNotNull(parseActivityViewHierarchy(carDump))
        val merged = mergeSupplementWindow(baseTree, supplement.window, supplement.root)

        assertEquals(
            mapOf("maps" to 0, "status" to 2, "dumpsys-0" to 1),
            merged.windows.associate { it.id to it.layer }
        )
        assertEquals(3, merged.roots.size)
        assertEquals(1, merged.roots.last().windowLayer)
        assertEquals(1, merged.allNodes.count { it.windowLayer == 2 })

        val centerHit = assertNotNull(findDeepestNodeAt(merged, 640, 360))
        assertEquals("com.txznet.txz", centerHit.packageName)
        assertTrue(centerHit.id.startsWith("d0/0"))
        val statusHit = assertNotNull(findDeepestNodeAt(merged, 640, 10))
        assertEquals("com.android.systemui", statusHit.packageName)
    }

    @Test
    fun recognizesLauncherBehindEmbeddedMapWithoutAddingAnotherFullScreenWindow() {
        val tree = parseUiHierarchyXml(
            """
                <hierarchy>
                  <window title="com.syu.launcher/com.syu.launcher.MainActivity" type="BASE_APPLICATION" layer="5">
                    <node class="FrameLayout" package="com.syu.launcher" bounds="[0,0][1280,720]" />
                  </window>
                  <window title="地图" type="application" layer="6" focused="true">
                    <node class="FrameLayout" package="com.google.android.apps.maps" bounds="[721,70][1263,426]">
                      <node class="FrameLayout" content-desc="已保存" bounds="[940,374][1043,426]" />
                    </node>
                  </window>
                </hierarchy>
            """.trimIndent()
        )
        assertTrue(tree.containsActivity("com.syu.launcher/.MainActivity"))
        assertTrue(tree.containsActivity("com.google.android.apps.maps/com.google.android.maps.MapsActivity"))
        assertFalse(tree.containsActivity("com.syu.launcher/.OtherActivity"))
        assertEquals("已保存", findDeepestNodeAt(tree, 941, 375)?.contentDesc)
    }

    @Test
    fun preservesOverlayOrderWhenInsertingAboveWindowManagerApplication() {
        val base = parseUiHierarchyXml(
            """
                <hierarchy>
                  <window id="top" type="system" layer="3">
                    <node class="Top" bounds="[0,0][100,100]" />
                  </window>
                  <window id="app" type="BASE_APPLICATION" layer="1">
                    <node class="App" bounds="[0,0][100,100]" />
                  </window>
                  <window id="lower" type="system" layer="2">
                    <node class="Lower" bounds="[0,0][100,100]">
                      <node class="Button" bounds="[0,0][50,50]" />
                    </node>
                  </window>
                </hierarchy>
            """.trimIndent()
        )
        val supplement = assertNotNull(parseActivityViewHierarchy(carDump))
        val merged = mergeSupplementWindow(base, supplement.window, supplement.root)
        assertEquals(listOf(4, 1, 3, 2), merged.windows.map { it.layer })
        assertEquals("Top", findDeepestNodeAt(merged, 10, 10)?.className)
    }

    @Test
    fun mergeWrapsSingleWindowBaseForGroupedTreeDisplay() {
        val baseTree = parseUiHierarchyXml(
            """
                <hierarchy>
                  <node class="android.widget.FrameLayout" package="com.google.android.apps.maps" bounds="[0,0][1280,720]" />
                </hierarchy>
            """.trimIndent()
        )
        val supplement = assertNotNull(parseActivityViewHierarchy(carDump))
        val merged = mergeSupplementWindow(baseTree, supplement.window, supplement.root)

        assertEquals(listOf("base-0", "dumpsys-0"), merged.windows.map(UiHierarchyWindow::id))
        assertEquals(listOf(0, 1), merged.windows.map(UiHierarchyWindow::layer))
        assertEquals(merged.windows.size, merged.roots.size)
        assertEquals("com.google.android.apps.maps", merged.windows.first().title)
    }

    @Test
    fun ignoresUntitledFloatingBallWhenCheckingFocusedActivityPresence() {
        val tree = parseUiHierarchyXml(
            """
                <hierarchy>
                  <window id="full" title="地图" type="application" layer="1" active="true" focused="true" bounds="[0,0][1280,720]">
                    <node class="android.widget.FrameLayout" package="com.google.android.apps.maps" bounds="[0,0][1280,720]" />
                  </window>
                  <window id="ball" title="" type="application" layer="2" bounds="[1180,340][1280,440]">
                    <node class="android.widget.FrameLayout" package="com.txznet.txz" bounds="[1180,340][1280,440]" />
                  </window>
                </hierarchy>
            """.trimIndent()
        )
        assertFalse(tree.containsActivity("com.txznet.txz/com.txznet.reserve.activity.ReserveNoHistoryStandardActivity6"))
        assertTrue(tree.containsActivity("com.google.android.apps.maps/com.google.android.apps.maps.MapsActivity"))
    }

    @Test
    fun normalizesComponentWithWindowTokenPrefix() {
        assertEquals(
            ComponentKey("com.syu.launcher", "com.syu.launcher.MainActivity"),
            normalizeComponent("5826b6d com.syu.launcher/com.syu.launcher.MainActivity")
        )
    }

    @Test
    fun keepsLauncherSupplementBelowEmbeddedMapUsingRealZOrder() {
        val base = parseUiHierarchyXml(
            """
                <hierarchy>
                  <window id="maps" title="地图" type="application" layer="1" active="true" focused="true" bounds="[721,70][1263,426]">
                    <node class="android.widget.FrameLayout" package="com.google.android.apps.maps" bounds="[721,70][1263,426]">
                      <node class="android.widget.FrameLayout" content-desc="探索" bounds="[730,360][820,420]" />
                    </node>
                  </window>
                </hierarchy>
            """.trimIndent()
        )
        val launcherDump = """
            ACTIVITY com.syu.launcher/.MainActivity 123 pid=1613
              View Hierarchy:
                DecorView@74a9f89[MainActivity]
                  android.widget.LinearLayout{457db8e V.E...... ........ 0,0-1280,720}
                    android.widget.FrameLayout{1168068 V.E...... ........ 721,70-1263,426 #7f0b0307 app:id/task_root}
        """.trimIndent()
        val supplement = assertNotNull(parseActivityViewHierarchy(launcherDump, "com.syu.launcher/.MainActivity"))
        val windowInfos = listOf(
            WindowInfo(
                token = "907cf12",
                title = "com.google.android.apps.maps/com.google.android.apps.maps.MapsActivity",
                layer = 6,
                type = "BASE_APPLICATION",
                bounds = UiBounds(721, 70, 1263, 426),
                packageName = "com.google.android.apps.maps",
                pid = 2909,
                app = true,
                touchable = true
            ),
            WindowInfo(
                token = "5826b6d",
                title = "com.syu.launcher/com.syu.launcher.MainActivity",
                layer = 5,
                type = "BASE_APPLICATION",
                bounds = UiBounds(0, 0, 1280, 720),
                packageName = "com.syu.launcher",
                pid = 1613,
                app = true,
                touchable = true
            )
        )
        val merged = mergeSupplementWindow(
            baseTree = base,
            supplementWindow = supplement.window,
            supplementRoot = supplement.root,
            focusedActivity = "com.syu.launcher/.MainActivity",
            windowInfos = windowInfos
        )
        val mapsLayer = merged.windows.first { it.id == "maps" }.layer
        val launcherLayer = merged.windows.first { it.id == "dumpsys-0" }.layer
        assertTrue(launcherLayer < mapsLayer)
        assertEquals("探索", findDeepestNodeAt(merged, 760, 380)?.contentDesc)
    }
}
