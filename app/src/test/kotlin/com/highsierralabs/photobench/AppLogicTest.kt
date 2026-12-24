package com.highsierralabs.photobench

import com.highsierralabs.photobench.core.model.Cover
import com.highsierralabs.photobench.core.model.CoverEffect
import com.highsierralabs.photobench.core.model.CoverGeometry
import com.highsierralabs.photobench.core.model.CoverKind
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.History
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.JoinCell
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinGrid
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.SessionCodec
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.feature.editor.EditorSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntentRoutingTest {
    private val main = "com.highsierralabs.photobench.MainActivity"
    private val alias = IntentRouting.ALIAS_CLASS

    @Test fun mainGivesHome() = assertEquals(Launch.Home, IntentRouting.route(IntentRouting.ACTION_MAIN, main, emptyList<String>(), emptyList()))

    @Test fun sendOneGivesTheEditor() = assertEquals(Launch.Edit("a"), IntentRouting.route(IntentRouting.ACTION_SEND, main, listOf("a"), emptyList()))

    @Test fun sendMultipleOfThreeKeepsTheOrderReceived() =
        assertEquals(Launch.Join(listOf("c", "a", "b")), IntentRouting.route(IntentRouting.ACTION_SEND_MULTIPLE, main, listOf("c", "a", "b"), listOf("z")))

    @Test fun twelveGiveTheFirstNineAndANote() {
        val uris = (1..12).map { "u$it" }
        val r = IntentRouting.route(IntentRouting.ACTION_SEND_MULTIPLE, main, uris, emptyList())
        assertEquals(Launch.Join(uris.take(9), LaunchNote.JOIN_TRIMMED_TO_NINE), r)
    }

    @Test fun clipDataIsReadWhenThereIsNoStream() =
        assertEquals(Launch.Join(listOf("x", "y")), IntentRouting.route(IntentRouting.ACTION_SEND_MULTIPLE, main, emptyList(), listOf("x", "y")))

    @Test fun theAliasGivesTheCleanFlowWithEveryPicture() {
        assertEquals(Launch.Clean(listOf("a", "b")), IntentRouting.route(IntentRouting.ACTION_SEND_MULTIPLE, alias, listOf("a", "b"), emptyList()))
        val many = (1..14).map { "u$it" }
        assertEquals(Launch.Clean(many), IntentRouting.route(IntentRouting.ACTION_SEND_MULTIPLE, alias, many, emptyList()))
        assertEquals(Launch.Clean(listOf("a")), IntentRouting.route(IntentRouting.ACTION_SEND, alias, listOf("a"), emptyList()))
    }

    @Test fun aShareWithNoStreamIsEmpty() = assertEquals(Launch.Empty, IntentRouting.route(IntentRouting.ACTION_SEND, main, emptyList<String>(), emptyList()))
}

class BackStackTest {
    @Test fun screenRoundTrip() {
        val r = listOf(Route.HOME, Route.JOIN, Route.EDITOR)
        assertEquals("home>join>editor", BackStack.encode(r))
        assertEquals(r, BackStack.decode("home>join>editor"))
        assertNull(BackStack.decode("home>nowhere"))
        assertNull(BackStack.decode(""))
    }

    @Test fun backByOrigin() {
        assertEquals(BackAction.FINISH, BackStack.backAction(listOf(Route.HOME)))
        assertEquals(BackAction.POP, BackStack.backAction(listOf(Route.HOME, Route.ABOUT)))
        assertEquals(BackAction.END_FLOW_TO_HOME, BackStack.backAction(listOf(Route.HOME, Route.EDITOR)))
        assertEquals(BackAction.END_FLOW_TO_HOME, BackStack.backAction(listOf(Route.HOME, Route.JOIN)))
        assertEquals(BackAction.POP, BackStack.backAction(listOf(Route.HOME, Route.JOIN, Route.EDITOR)))
        assertEquals(BackAction.POP, BackStack.backAction(listOf(Route.HOME, Route.EDITOR, Route.CLEAN)))
        assertEquals(BackAction.FINISH, BackStack.backAction(listOf(Route.EDITOR)))
        assertEquals(BackAction.FINISH, BackStack.backAction(listOf(Route.CLEAN)))
        assertEquals(BackAction.POP, BackStack.backAction(listOf(Route.JOIN, Route.EDITOR)))
        // v1.4: the gallery is not a flow; a flow begun in it ends back in it.
        assertEquals(BackAction.POP, BackStack.backAction(listOf(Route.HOME, Route.GALLERY)))
        assertEquals(BackAction.END_FLOW_TO_GALLERY, BackStack.backAction(listOf(Route.HOME, Route.GALLERY, Route.EDITOR)))
        assertEquals(BackAction.END_FLOW_TO_GALLERY, BackStack.backAction(listOf(Route.HOME, Route.GALLERY, Route.CLEAN)))
        assertEquals(BackAction.POP, BackStack.backAction(listOf(Route.HOME, Route.GALLERY, Route.JOIN, Route.EDITOR)))
        assertEquals(listOf(Route.JOIN, Route.EDITOR), BackStack.flowRoutes(listOf(Route.HOME, Route.GALLERY, Route.JOIN, Route.EDITOR)))
        assertEquals(Route.GALLERY, Route.ofCode("gallery"))
        // Review round 1, number 4: a flow that cannot be restored leaves the home and the gallery under it.
        assertEquals(listOf(Route.HOME, Route.GALLERY), BackStack.keepBase(listOf(Route.HOME, Route.GALLERY, Route.CLEAN)) { it })
        assertEquals(listOf(Route.HOME), BackStack.keepBase(listOf(Route.HOME, Route.EDITOR, Route.CLEAN)) { it })
        assertEquals(emptyList<Route>(), BackStack.keepBase(listOf(Route.EDITOR)) { it })
    }

    @Test fun editorGuard() {
        val a = Fx.doc(1); val b = Fx.doc(2); val c = Fx.doc(3)
        assertFalse(Guard.editorDirty(History.of(a), null))
        val h = History.of(a).push(b)
        assertTrue(Guard.editorDirty(h, null))
        assertFalse(Guard.editorDirty(h, b))
        assertTrue(Guard.editorDirty(h.push(c), b))
        // Saved at b, undone to a, then a new edit: the saved document is gone from the history and the new one differs.
        val h2 = h.undo().push(c)
        assertTrue(Guard.editorDirty(h2, b))
        assertNull(Guard.indexOf(h2, b))
        assertEquals(1, Guard.indexOf(h, b))
        assertEquals(b, Guard.at(h, 1))
        // Undone back to the start: nothing to lose.
        assertFalse(Guard.editorDirty(h.undo(), null))
    }

    @Test fun joinGuard() {
        val a = Fx.join("c1", "c2"); val b = Fx.join("c2", "c1")
        assertFalse(Guard.joinDirty(History.of(a), null))
        val h = History.of(a).push(b)
        assertTrue(Guard.joinDirty(h, null))
        assertFalse(Guard.joinDirty(h, b))
        assertTrue(Guard.joinDirty(h.undo().push(Fx.join("c1", "c3")), b))
    }
}

class SessionStateMappingTest {
    @Test fun anEditorFlowRoundTripsThroughTheCodec() {
        val h = History.of(Fx.doc(1)).push(Fx.doc(2)).push(Fx.doc(3)).undo()
        val f = FlowState(listOf(Route.HOME, Route.EDITOR), Origin.HOME, EditorSnapshot(h, "markup"), editorSavedIndex = 1)
        val s = SessionMapping.toState(f)
        assertEquals("home>editor", s.screen)
        assertEquals("markup", s.extras[SessionMapping.KEY_TOOL])
        val back = SessionMapping.fromState(SessionCodec.decode(SessionCodec.encode(s)))
        assertEquals(f, back)
    }

    /** v1.6, BL-8: the areas of every step of the history, and the open tool, come back from the session's text. */
    @Test fun theAreasOfAnEditorFlowRoundTripThroughTheCodec() {
        val solid = Cover(1, CoverKind.SQUARE, Vec2(100.0, 90.0), 40.0, 40.0, 0.0, emptyList(), CoverEffect.Solid(0xFFE53935.toInt()))
        val frost = CoverGeometry.freehand(2, listOf(Vec2(200.0, 50.0), Vec2(320.0, 60.0), Vec2(260.0, 200.0)), 400, CoverEffect.Frosted(70))!!
        val h = History.of(Fx.doc(1)).push(Fx.doc(1).copy(covers = listOf(solid))).push(Fx.doc(1).copy(covers = listOf(solid, frost)))
        val f = FlowState(listOf(Route.HOME, Route.EDITOR), Origin.HOME, EditorSnapshot(h, "blur"))
        val back = SessionMapping.fromState(SessionCodec.decode(SessionCodec.encode(SessionMapping.toState(f))))!!
        assertEquals(listOf(solid, frost), back.editor!!.history.present.covers)
        assertEquals(f, back)
    }

    @Test fun aJoinWithItsEditorRoundTrips() {
        val j = History.of(Fx.join("c1", "c2")).push(Fx.join("c2", "c1"))
        val f = FlowState(listOf(Route.JOIN, Route.EDITOR), Origin.SHARE_EDIT, EditorSnapshot(History.of(Fx.doc(5)), null), null, j, 1)
        assertEquals(f, SessionMapping.fromState(SessionCodec.decode(SessionCodec.encode(SessionMapping.toState(f)))))
    }

    @Test fun aCleanFlowKeepsItsRefs() {
        val refs = listOf(Fx.ref("a"), Fx.ref("b"))
        val f = FlowState(listOf(Route.CLEAN), Origin.SHARE_CLEAN, clean = refs)
        assertEquals(f, SessionMapping.fromState(SessionMapping.toState(f)))
    }

    @Test fun missingDataCannotBeRestored() {
        assertNull(SessionMapping.fromState(SessionMapping.toState(FlowState(listOf(Route.HOME, Route.EDITOR), Origin.HOME))))
        assertNull(SessionMapping.fromState(SessionMapping.toState(FlowState(listOf(Route.CLEAN), Origin.SHARE_CLEAN))))
        assertNull(SessionMapping.fromState(SessionMapping.toState(FlowState(listOf(Route.HOME), Origin.HOME))))
    }
}

private object Fx {
    fun ref(name: String, w: Int = 400) = SourceRef.File("s-1/$name.jpg", PictureFormat.JPEG, IntSize(w, 300), 1, "$name.jpg", "image/jpeg")

    /** Distinct documents: a different output scale each. */
    fun doc(n: Int): EditDoc = EditDoc.unedited(ref("p")).let { if (n == 1) it else it.copy(scaleX = 1.0 / n, scaleY = 1.0 / n) }

    fun join(vararg ids: String) = JoinDoc(ids.map { JoinCell(it, ref(it)) }, JoinGrid(1, ids.size))
}
