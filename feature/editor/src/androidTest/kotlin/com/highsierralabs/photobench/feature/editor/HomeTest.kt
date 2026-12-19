package com.highsierralabs.photobench.feature.editor

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * ED-13 (v1.3, plans/T05-editor.md M12), the editor's share: on the debug host in phone portrait (the narrowest case), the
 * top bar's seven controls lie left to right as Back, Undo, Redo, Reset, Home ... Preview, Save, on one row, none
 * overlapping, all inside the window, Home immediately right of Reset. Home is enabled with nothing to reset; a tap raises
 * exactly one EditorEvent.Home (no Back) and changes no document; with the geometry tool open a tap raises one more Home and
 * the tool stays open. The question and the navigation are the app's (T10). Planted fault: Home raises Back.
 */
@RunWith(AndroidJUnit4::class)
class HomeTest {
    @Test
    fun homeIsRightOfResetAndSendsHomeOnce() {
        EditorRig("pb.size" to "1200x800", "pb.hostRoom" to "true").use { rig ->
            val density = rig.instr.targetContext.resources.displayMetrics.density
            val width = rig.device.displayWidth
            val order = listOf(
                EditorTags.BACK, EditorTags.UNDO, EditorTags.REDO, EditorTags.RESET, EditorTags.HOME, EditorTags.PREVIEW, EditorTags.SAVE,
            )
            val bounds = order.map { rig.find(it).visibleBounds }
            TestReport.line("T05 home: window ${width}px (${width / density} dp) bar " + order.zip(bounds).joinToString { (t, b) -> "${t.substringAfterLast('.')}=${b.left}..${b.right}" })
            for (i in order.indices) {
                val b = bounds[i]
                assertTrue("${order[i]} is not inside the window: $b", b.left >= 0 && b.right <= width)
                assertTrue("${order[i]} is clipped: ${b.width()} px wide", b.width() >= (40 * density).toInt())
                assertTrue("${order[i]} is not on the bar's row", kotlin.math.abs(b.centerY() - bounds[0].centerY()) <= 4 * density)
                if (i > 0) assertTrue("${order[i]} is not right of ${order[i - 1]} (or overlaps it)", b.left >= bounds[i - 1].right)
            }
            val gap = bounds[4].left - bounds[3].right
            assertTrue("Home is not immediately right of Reset (gap $gap px)", gap <= 8 * density)

            assertFalse("Reset is enabled before any edit", rig.find(EditorTags.RESET).isEnabled)
            assertTrue("Home is disabled with nothing to reset", rig.find(EditorTags.HOME).isEnabled)
            val opened = rig.committed()
            val n = rig.historySize()

            rig.click(EditorTags.HOME)
            val first = synchronized(EditorHostProbe.events) { EditorHostProbe.events.toList() }
            val snap = rig.main { it.snapshot.value }
            assertEquals("Home did not raise exactly one Home event", listOf<EditorEvent>(EditorEvent.Home(snap)), first)
            assertEquals("Home changed the document", opened, rig.committed())
            assertEquals("Home changed the history", n, rig.historySize())

            rig.click(EditorTags.tool(GeometryTool.ID))
            assertEquals(GeometryTool.ID, rig.main { it.toolId })
            rig.click(EditorTags.HOME)
            val second = synchronized(EditorHostProbe.events) { EditorHostProbe.events.toList() }
            val snap2 = rig.main { it.snapshot.value }
            assertEquals("Home with a tool open", listOf<EditorEvent>(EditorEvent.Home(snap), EditorEvent.Home(snap2)), second)
            assertEquals("the second Home's snapshot lost the open tool", GeometryTool.ID, snap2.toolId)
            assertEquals("Home closed the tool (Back would)", GeometryTool.ID, rig.main { it.toolId })
            assertEquals("Home changed the history", n, rig.historySize())
            TestReport.line("T05 home: events $second, tool ${rig.main { it.toolId }}, history $n")
        }
    }
}
