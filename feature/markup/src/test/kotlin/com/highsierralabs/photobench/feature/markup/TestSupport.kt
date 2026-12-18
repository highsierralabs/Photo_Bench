package com.highsierralabs.photobench.feature.markup

import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.EditSession
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.Mark
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.core.model.Vec2

/** A fake measurer: 0.6 x size per character. */
val FakeMeasure = TextMeasure { line, size -> 0.6 * size * line.length }
const val FAKE_BASELINE = 0.35

fun source(w: Int = 4000, h: Int = 3000): SourceRef.File = SourceRef.File("t06/pic.jpg", PictureFormat.JPEG, IntSize(w, h), 1, null, "image/jpeg")

fun doc(w: Int = 4000, h: Int = 3000): EditDoc = EditDoc.unedited(source(w, h))

/** The tool's host over EditSession, as ToolTestHost does it. */
class FakeHost(initial: EditDoc, var s: Affine) : MarkupHost {
    var session: EditSession<EditDoc> = EditSession.of(initial)
    var commits = 0
    var proposals = 0
    override val committed: EditDoc get() = session.committed
    override val shown: EditDoc get() = session.shown
    /** Empty: the picture on screen is taken as the visible part (a test may set a viewport). */
    var viewport: IntSize = IntSize(0, 0)
    override val viewportSize: IntSize get() = viewport
    override val sourceToScreen: Affine get() = s
    override val pictureOnScreen: RectD get() = (committed.sourceToOutput().inverse()!! then s).mapRect(RectD.of(committed.outputPixelSize()))
    override val sourceSize: IntSize get() = committed.sourceSize
    override fun propose(doc: EditDoc) { proposals++; session = session.propose(doc) }
    override fun commit(doc: EditDoc) { commits++; session = session.commit(doc) }
    override fun cancel() { session = session.cancel() }
    val history: Int get() = session.history.size
    fun undo() { session = session.undo() }
    fun redo() { session = session.redo() }
}

class FieldStore(override var state: ToolState = ToolState()) : ToolStateStore

const val DENSITY = 2.0

fun interaction(host: FakeHost, store: FieldStore = FieldStore(), memory: StyleMemory? = null): MarkupInteraction = MarkupInteraction(
    host, store, { DENSITY },
    { marks, s, at ->
        MarkHitTest.topmost(marks, s, at.x, at.y, MarkupInteraction.STROKE_TOLERANCE_DP * DENSITY, MarkupInteraction.TEXT_TOLERANCE_DP * DENSITY, FakeMeasure, FAKE_BASELINE)
    },
    localBounds = { MarkGeometry.bounds(it, FakeMeasure, FAKE_BASELINE) },
    memory = memory,
)

/** Size units per source px for the default 4000 x 3000 picture: 10 source px a unit. */
const val PX_PER_UNIT = 10.0

/** Where a mark's local point lands on screen. */
fun onScreen(m: Mark, s: Affine, local: Vec2 = Vec2.ZERO): Vec2 = (m.affine then s).mapPoint(local)

fun near(a: Vec2, b: Vec2, eps: Double = 1e-6): Boolean = (a - b).length <= eps
