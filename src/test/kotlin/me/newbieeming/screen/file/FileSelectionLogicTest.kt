package me.newbieeming.screen.file

import com.android.ddmlib.FileListingService
import me.newbieeming.ddmlib.DeviceFileEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FileSelectionLogicTest {
    private val visible = listOf("/sdcard/a.txt", "/sdcard/b.txt", "/sdcard/c.txt", "/sdcard/d.txt", "/sdcard/e.txt")

    @Test
    fun fileViewModeParsesSafelyWithDefaultFallback() {
        assertEquals(FileViewMode.List, FileViewMode.fromPreference("List"))
        assertEquals(FileViewMode.Grid, FileViewMode.fromPreference("Grid"))
        assertEquals(FileViewMode.Grid, FileViewMode.fromPreference("  grid "))
        assertEquals(FileViewMode.List, FileViewMode.fromPreference(null))
        assertEquals(FileViewMode.List, FileViewMode.fromPreference(""))
        assertEquals(FileViewMode.List, FileViewMode.fromPreference("Compact"))
    }

    @Test
    fun gridZoomClampsAndAppliesWheelDeltasSymmetrically() {
        assertEquals(GRID_ZOOM_MIN, clampGridZoom(0.10f))
        assertEquals(GRID_ZOOM_MAX, clampGridZoom(3.50f))
        assertEquals(GRID_ZOOM_DEFAULT, clampGridZoom(Float.NaN))
        assertEquals(GRID_ZOOM_DEFAULT, clampGridZoom(Float.POSITIVE_INFINITY))
        assertEquals(1.35f, GRID_ZOOM_META_REVEAL)

        val zoomedIn = applyGridWheelZoom(GRID_ZOOM_DEFAULT, -1f)
        assertTrue(zoomedIn > GRID_ZOOM_DEFAULT)
        assertEquals(GRID_ZOOM_DEFAULT, applyGridWheelZoom(zoomedIn, 1f), 0.0001f)
        assertEquals(GRID_ZOOM_DEFAULT, applyGridWheelZoom(GRID_ZOOM_DEFAULT, 0f))
        assertEquals(GRID_ZOOM_DEFAULT, applyGridWheelZoom(GRID_ZOOM_DEFAULT, Float.NaN))
        assertEquals(GRID_ZOOM_MAX, applyGridWheelZoom(GRID_ZOOM_MAX, -2f))
        assertEquals(GRID_ZOOM_MIN, applyGridWheelZoom(GRID_ZOOM_MIN, 2f))
    }

    @Test
    fun selectSingleAndClearSelectionResetFieldsConsistently() {
        val single = FileSelectionLogic.selectSingle(visible[1])
        assertEquals(setOf(visible[1]), single.selectedPaths)
        assertEquals(visible[1], single.anchorPath)
        assertEquals(visible[1], single.focusedPath)
        assertFalse(single.isSelectionMode)

        val cleared = FileSelectionLogic.clearSelection()
        assertTrue(cleared.selectedPaths.isEmpty())
        assertNull(cleared.anchorPath)
        assertNull(cleared.focusedPath)
        assertFalse(cleared.isSelectionMode)
    }

    @Test
    fun toggleSelectionPreservesOthersAndHonorsExplicitEmptyMode() {
        val initial = FileSelectionLogic.selectSingle(visible[0])
        val added = FileSelectionLogic.toggleSelection(initial, visible[2])
        assertEquals(setOf(visible[0], visible[2]), added.selectedPaths)
        assertEquals(visible[2], added.anchorPath)
        assertEquals(visible[2], added.focusedPath)
        assertTrue(added.isSelectionMode)

        val removedOne = FileSelectionLogic.toggleSelection(added, visible[0])
        assertEquals(setOf(visible[2]), removedOne.selectedPaths)
        assertEquals(visible[0], removedOne.anchorPath)
        assertEquals(visible[0], removedOne.focusedPath)
        assertTrue(removedOne.isSelectionMode)

        val removedLastImplicit = FileSelectionLogic.toggleSelection(removedOne, visible[2])
        assertTrue(removedLastImplicit.selectedPaths.isEmpty())
        assertFalse(removedLastImplicit.isSelectionMode)
        assertEquals(visible[2], removedLastImplicit.focusedPath)

        val removedLastExplicit = FileSelectionLogic.toggleSelection(
            current = removedOne,
            path = visible[2],
            preserveEmptySelectionMode = true
        )
        assertTrue(removedLastExplicit.selectedPaths.isEmpty())
        assertTrue(removedLastExplicit.isSelectionMode)
    }

    @Test
    fun selectRangeRespectsAnchorPriorityOrderAndAdditiveMode() {
        // 锚点优先：从 anchorPath 扩展并保持锚点不变，再反向选择仍基于原锚点
        val anchored = FileSelectionLogic.selectSingle(visible[1])
        val forward = FileSelectionLogic.selectRange(anchored, visible[3], visible, additive = false)
        assertEquals(setOf(visible[1], visible[2], visible[3]), forward.selectedPaths)
        assertEquals(visible[1], forward.anchorPath)
        assertEquals(visible[3], forward.focusedPath)
        assertTrue(forward.isSelectionMode)

        val reversed = FileSelectionLogic.selectRange(forward, visible[0], visible, additive = false)
        assertEquals(setOf(visible[0], visible[1]), reversed.selectedPaths)
        assertEquals(visible[1], reversed.anchorPath)
        assertEquals(visible[0], reversed.focusedPath)

        // 叠加范围选择（Shift+Cmd/Ctrl）保留原有选择并合并新区间
        val toggled = FileSelectionLogic.toggleSelection(reversed, visible[4])
        val additiveRange = FileSelectionLogic.selectRange(toggled, visible[3], visible, additive = true)
        assertEquals(setOf(visible[0], visible[1], visible[3], visible[4]), additiveRange.selectedPaths)
        assertEquals(visible[4], additiveRange.anchorPath)
        assertEquals(visible[3], additiveRange.focusedPath)

        // 锚点不在可见列表时，依次回退到 focusedPath、单选已选项、targetPath
        val fallbackFromFocus = FileSelectionLogic.selectRange(
            current = FileSelectionSnapshot(
                selectedPaths = setOf(visible[0]),
                anchorPath = "/sdcard/missing.txt",
                focusedPath = visible[2]
            ),
            targetPath = visible[4],
            visiblePaths = visible
        )
        assertEquals(setOf(visible[2], visible[3], visible[4]), fallbackFromFocus.selectedPaths)
        assertEquals(visible[2], fallbackFromFocus.anchorPath)

        val fallbackFromSingleSelected = FileSelectionLogic.selectRange(
            current = FileSelectionSnapshot(
                selectedPaths = setOf(visible[3]),
                anchorPath = null,
                focusedPath = null
            ),
            targetPath = visible[1],
            visiblePaths = visible
        )
        assertEquals(setOf(visible[1], visible[2], visible[3]), fallbackFromSingleSelected.selectedPaths)
        assertEquals(visible[3], fallbackFromSingleSelected.anchorPath)

        val fallbackToTarget = FileSelectionLogic.selectRange(
            current = FileSelectionSnapshot(),
            targetPath = visible[2],
            visiblePaths = visible
        )
        assertEquals(setOf(visible[2]), fallbackToTarget.selectedPaths)
        assertEquals(visible[2], fallbackToTarget.anchorPath)
        assertEquals(visible[2], fallbackToTarget.focusedPath)

        // 目标路径不在可见列表时保持原状态不变
        assertEquals(anchored, FileSelectionLogic.selectRange(anchored, "/sdcard/absent.txt", visible))
    }

    @Test
    fun moveFocusHandlesPlainExtendAndFocusOnlyWithinBounds() {
        assertNull(FileSelectionLogic.resolveMovedFocusPath(FileSelectionSnapshot(), emptyList(), 1))
        assertEquals(FileSelectionSnapshot(), FileSelectionLogic.moveFocus(FileSelectionSnapshot(), emptyList(), 1))

        // 无焦点时向下落到首项，向上落到末项
        val first = FileSelectionLogic.moveFocus(FileSelectionSnapshot(), visible, delta = 1)
        assertEquals(setOf(visible[0]), first.selectedPaths)
        assertEquals(visible[0], first.focusedPath)
        assertEquals(visible[0], first.anchorPath)

        val last = FileSelectionLogic.moveFocus(FileSelectionSnapshot(), visible, delta = -1)
        assertEquals(setOf(visible[4]), last.selectedPaths)
        assertEquals(visible[4], last.focusedPath)

        // 网格跨行偏移被安全限制在 0..lastIndex
        val jumpedDown = FileSelectionLogic.moveFocus(first, visible, delta = 3)
        assertEquals(setOf(visible[3]), jumpedDown.selectedPaths)
        val clampedEnd = FileSelectionLogic.moveFocus(jumpedDown, visible, delta = 10)
        assertEquals(setOf(visible[4]), clampedEnd.selectedPaths)

        // Shift+方向键保留锚点并扩展范围
        val extended = FileSelectionLogic.moveFocus(first, visible, delta = 2, extendRange = true)
        assertEquals(setOf(visible[0], visible[1], visible[2]), extended.selectedPaths)
        assertEquals(visible[0], extended.anchorPath)
        assertEquals(visible[2], extended.focusedPath)
        assertTrue(extended.isSelectionMode)

        // Cmd/Ctrl+方向键仅移动焦点，不改变已选项与锚点
        val focusOnly = FileSelectionLogic.moveFocus(extended, visible, delta = 2, focusOnly = true)
        assertEquals(extended.selectedPaths, focusOnly.selectedPaths)
        assertEquals(extended.anchorPath, focusOnly.anchorPath)
        assertEquals(visible[4], focusOnly.focusedPath)
        assertTrue(focusOnly.isSelectionMode)

        // Shift+Cmd/Ctrl+方向键保留已有不连续选择并追加新区间
        val baseDisjoint = FileSelectionSnapshot(
            selectedPaths = setOf(visible[0], visible[2]),
            anchorPath = visible[2],
            focusedPath = visible[2],
            isSelectionMode = true
        )
        val additiveExtended = FileSelectionLogic.moveFocus(
            current = baseDisjoint,
            visiblePaths = visible,
            delta = 2,
            extendRange = true,
            additive = true
        )
        assertEquals(setOf(visible[0], visible[2], visible[3], visible[4]), additiveExtended.selectedPaths)
        assertEquals(visible[2], additiveExtended.anchorPath)
        assertEquals(visible[4], additiveExtended.focusedPath)
        assertTrue(additiveExtended.isSelectionMode)
    }

    @Test
    fun reconcileVisibleDropsHiddenItemsAndFallsBackAnchorAndFocus() {
        val current = FileSelectionSnapshot(
            selectedPaths = setOf(visible[0], visible[2], visible[4]),
            anchorPath = visible[0],
            focusedPath = visible[4],
            isSelectionMode = true
        )
        val partial = FileSelectionLogic.reconcileVisible(current, listOf(visible[1], visible[2]))
        assertEquals(setOf(visible[2]), partial.selectedPaths)
        assertEquals(visible[2], partial.anchorPath)
        assertEquals(visible[2], partial.focusedPath)
        assertTrue(partial.isSelectionMode)

        val noneVisible = FileSelectionLogic.reconcileVisible(current, listOf(visible[1]))
        assertTrue(noneVisible.selectedPaths.isEmpty())
        assertNull(noneVisible.anchorPath)
        assertNull(noneVisible.focusedPath)
        assertFalse(noneVisible.isSelectionMode)

        val noneVisibleExplicit = FileSelectionLogic.reconcileVisible(
            current = current,
            visiblePaths = listOf(visible[1]),
            preserveEmptySelectionMode = true
        )
        assertTrue(noneVisibleExplicit.selectedPaths.isEmpty())
        assertTrue(noneVisibleExplicit.isSelectionMode)
    }

    @Test
    fun summarizeSelectionCountsFilesAndFoldersAccurately() {
        val entries = listOf(
            fileEntry("notes.txt", "/sdcard/notes.txt", FileListingService.TYPE_FILE),
            fileEntry("photo.png", "/sdcard/photo.png", FileListingService.TYPE_FILE),
            fileEntry("DCIM", "/sdcard/DCIM", FileListingService.TYPE_DIRECTORY),
            fileEntry("linkDir", "/sdcard/linkDir", FileListingService.TYPE_DIRECTORY_LINK)
        )
        assertEquals(FileSelectionCounts(0, 0), FileSelectionLogic.summarizeSelection(entries, emptySet()))
        assertEquals(
            FileSelectionCounts(fileCount = 1, folderCount = 2),
            FileSelectionLogic.summarizeSelection(entries, setOf("/sdcard/notes.txt", "/sdcard/DCIM", "/sdcard/linkDir"))
        )
        assertEquals(3, FileSelectionLogic.summarizeSelection(entries, setOf("/sdcard/notes.txt", "/sdcard/DCIM", "/sdcard/linkDir")).totalCount)
    }

    private fun fileEntry(name: String, path: String, type: Int): DeviceFileEntry = DeviceFileEntry(
        name = name,
        absolutePath = path,
        permissions = if (type == FileListingService.TYPE_DIRECTORY) "drwxr-xr-x" else "-rw-r--r--",
        size = "1024",
        date = "2026-12-30",
        time = "10:00",
        type = type
    )
}
