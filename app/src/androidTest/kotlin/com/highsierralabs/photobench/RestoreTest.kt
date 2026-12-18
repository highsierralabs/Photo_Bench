package com.highsierralabs.photobench

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.SessionCodec
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.feature.editor.EditorTags
import com.highsierralabs.photobench.feature.markup.MarkKind
import com.highsierralabs.photobench.feature.markup.MarkupTags
import com.highsierralabs.photobench.testing.InputInjector
import com.highsierralabs.photobench.testing.Smoke
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.TestReport
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * PL-4 (1 of 2; the second is checks/restore.mjs, a process kill driven from outside, T10 §0): a configuration change loses
 * nothing. A join with one commit, Next, an editor with a turn and a line, one undo, the save sheet open; recreate(): the
 * same editor history (codec text equal) and tool, undo and redo both available, the sheet still open, and back (through the
 * guard) gives the join with its history. Planted fault: onCreate reads the launch intent even when a saved state exists.
 */
@RunWith(AndroidJUnit4::class)
class RestoreTest {
    private var before: Set<Long> = emptySet()

    @Before fun setUp() {
        E2E.finishAll()
        before = E2E.savedRows()
    }

    @After fun tearDown() {
        E2E.finishAll()
        E2E.cleanUp(before)
    }

    @Smoke
    @Test
    fun recreateKeepsEditorJoinAndSheet() {
        val a = E2E.card("restore_a", TestPictures.RED)
        val b = E2E.card("restore_b", TestPictures.BLUE)
        E2E.start(E2E.share(listOf(a, b)))
        E2E.waitForRoute(Route.JOIN)
        E2E.waitForPicture(JoinT.VIEWPORT)
        E2E.tap(JoinT.layout(2, 1))
        E2E.tap(JoinT.NEXT)
        E2E.waitForRoute(Route.EDITOR)
        E2E.waitForPicture(EditorTags.VIEWPORT)
        E2E.tap(EditorTags.tool("geometry"))
        E2E.tap("pb.geometry.rotateRight")
        E2E.tap(EditorTags.tool("markup"))
        E2E.tap(MarkupTags.kind(MarkKind.LINE))
        val v = E2E.bounds(EditorTags.VIEWPORT)
        InputInjector.drag(listOf(Vec2(v.left + v.width() * 0.4, v.top + v.height() * 0.4), Vec2(v.left + v.width() * 0.6, v.top + v.height() * 0.6)), 400, 60)
        E2E.settle(700)
        E2E.tap(EditorTags.UNDO)
        val flow = E2E.app().flowForTest!!
        val h = flow.editor!!.history
        assertTrue("one undo leaves both undo and redo", h.canUndo && h.canRedo)
        E2E.tap(EditorTags.SAVE)
        assertNotNull(E2E.find(com.highsierralabs.photobench.feature.save.SaveTags.PANEL, 8000))
        E2E.settle(800)

        val activity = E2E.resumed()!!
        E2E.onMain { activity.recreate() }
        E2E.settle(2500)
        val again = E2E.app()
        val after = again.flowForTest!!
        TestReport.line("T10 recreate: editor history ${h.size} entries, tool ${flow.editor.toolId}, after ${after.editor?.history?.size} and ${after.editor?.toolId}")
        assertEquals("the editor's history", SessionCodec.encodeEditHistory(h), SessionCodec.encodeEditHistory(after.editor!!.history))
        assertEquals("the editor's tool", flow.editor.toolId, after.editor.toolId)
        assertEquals("the join's history", SessionCodec.encodeJoinHistory(flow.join!!), SessionCodec.encodeJoinHistory(after.join!!))
        assertEquals(listOf(Route.JOIN, Route.EDITOR), again.stack.map { it.route })
        assertNotNull("the save sheet is still open", again.saveDoc)
        assertTrue("the save panel is on screen", E2E.has(com.highsierralabs.photobench.feature.save.SaveTags.PANEL, 5000))

        // Back: the sheet closes, the tool closes, then the guard (a turn is unsaved), then the join as it was.
        E2E.device.pressBack()
        E2E.settle(800)
        var tries = 0
        while (E2E.top() == Route.EDITOR && tries++ < 4) {
            if (E2E.has(AppTags.GUARD_DISCARD, 600)) E2E.tap(AppTags.GUARD_DISCARD) else {
                E2E.device.pressBack()
                E2E.settle(800)
            }
        }
        E2E.waitForRoute(Route.JOIN)
        assertEquals("the join's history after back", SessionCodec.encodeJoinHistory(flow.join), SessionCodec.encodeJoinHistory(E2E.app().flowForTest!!.join!!))
    }
}
