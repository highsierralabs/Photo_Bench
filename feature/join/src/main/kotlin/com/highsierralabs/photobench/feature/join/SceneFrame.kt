package com.highsierralabs.photobench.feature.join

import com.highsierralabs.photobench.core.join.Edge
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.JoinLayout
import kotlin.math.max
import kotlin.math.min

/**
 * The screen geometry the join draws each frame, kept between frames (PF-3; v1.2 review finding 12: no allocation per
 * frame in the draw paths). [update] recomputes the pictures' screen rectangles and source-to-screen maps only when the
 * layout or a map changes (a cut's drag changes neither); [cut] writes the loupe's focus and the shade into fields. Once the
 * layout and the maps hold still, nothing here allocates. The maps are the viewport's: a scale and a translation.
 */
internal class SceneFrame {
    private var layout: JoinLayout? = null
    private var drawnToFrame: Affine? = null
    private var frameToScreen: Affine? = null

    /** Drawn canvas px to screen px. */
    var toScreen: Affine = Affine.IDENTITY
        private set

    /** The placements' count, then per placement k (`layout.cells[k]`): its cell index, its screen rectangle, its map. */
    var count: Int = 0
        private set
    var index: IntArray = IntArray(0)
        private set

    /** left, top, right, bottom of placement k's picture on screen at 4k .. 4k + 3. */
    var rects: FloatArray = FloatArray(0)
        private set

    /** Placement k's source px to screen px (null when its source or screen rectangle is empty). */
    var maps: Array<Affine?> = arrayOfNulls(0)
        private set

    /** The canvas on screen: left, top, right, bottom. */
    val canvas: FloatArray = FloatArray(4)

    /** Whether [cut] found the cut's cell; then the loupe's focus and the shade (screen px; [hasShade] false when none). */
    var focusX: Double = 0.0
        private set
    var focusY: Double = 0.0
        private set
    var hasShade: Boolean = false
        private set
    val shade: FloatArray = FloatArray(4)

    fun update(layout: JoinLayout, drawnToFrame: Affine, frameToScreen: Affine) {
        if (layout === this.layout && drawnToFrame == this.drawnToFrame && frameToScreen == this.frameToScreen) return
        this.layout = layout
        this.drawnToFrame = drawnToFrame
        this.frameToScreen = frameToScreen
        val m = drawnToFrame then frameToScreen
        toScreen = m
        val n = layout.cells.size
        if (index.size != n) {
            index = IntArray(n)
            rects = FloatArray(4 * n)
            maps = arrayOfNulls(n)
        }
        count = n
        canvas[0] = x(m, 0.0)
        canvas[1] = y(m, 0.0)
        canvas[2] = x(m, layout.canvas.width.toDouble())
        canvas[3] = y(m, layout.canvas.height.toDouble())
        for (k in 0 until n) {
            val p = layout.cells[k]
            index[k] = p.index
            val l = m.sx * p.dst.left + m.tx
            val t = m.sy * p.dst.top + m.ty
            val r = m.sx * p.dst.right + m.tx
            val b = m.sy * p.dst.bottom + m.ty
            rects[4 * k] = l.toFloat()
            rects[4 * k + 1] = t.toFloat()
            rects[4 * k + 2] = r.toFloat()
            rects[4 * k + 3] = b.toFloat()
            val s = p.src
            maps[k] = if (s.width > 0.0 && s.height > 0.0 && r > l && b > t) {
                val sx = (r - l) / s.width
                val sy = (b - t) / s.height
                Affine(sx, 0.0, l - s.left * sx, 0.0, sy, t - s.top * sy)
            } else {
                null
            }
        }
    }

    /**
     * The loupe's focus for [cut] with the finger at (fx, fy) in screen px, as [CutGeometry.focus] gives it (the cut line,
     * level with the finger, kept on the cut's picture), and the shade as [CutGeometry.shade] on screen. False when the
     * cut's cell is not in the layout. Call after [update].
     */
    fun cut(cut: PendingCut, fx: Double, fy: Double): Boolean {
        val l = layout ?: return false
        var k = -1
        for (j in 0 until count) if (index[j] == cut.cell) k = j
        if (k < 0) return false
        val p = l.cells[k]
        val vertical = cut.edge == Edge.LEFT || cut.edge == Edge.RIGHT
        val sc = if (vertical) p.dst.width / p.src.width else p.dst.height / p.src.height
        val d = cut.amount * (if (sc.isFinite() && sc > 0.0) sc else 0.0)
        val at = when (cut.edge) {
            Edge.LEFT -> p.dst.left + d
            Edge.RIGHT -> p.dst.right - d
            Edge.TOP -> p.dst.top + d
            Edge.BOTTOM -> p.dst.bottom - d
        }
        val m = toScreen
        val left = rects[4 * k].toDouble()
        val top = rects[4 * k + 1].toDouble()
        val right = rects[4 * k + 2].toDouble()
        val bottom = rects[4 * k + 3].toDouble()
        if (vertical) {
            focusX = m.sx * at + m.tx
            focusY = fy.coerceIn(min(m.sy * p.dst.top + m.ty, m.sy * p.dst.bottom + m.ty), max(m.sy * p.dst.top + m.ty, m.sy * p.dst.bottom + m.ty))
        } else {
            focusX = fx.coerceIn(min(m.sx * p.dst.left + m.tx, m.sx * p.dst.right + m.tx), max(m.sx * p.dst.left + m.tx, m.sx * p.dst.right + m.tx))
            focusY = m.sy * at + m.ty
        }
        hasShade = false
        if (cut.amount > 0) {
            val line = if (vertical) focusX else focusY
            var sl = left
            var st = top
            var sr = right
            var sb = bottom
            when (cut.edge) {
                Edge.LEFT -> sr = min(line, right)
                Edge.RIGHT -> sl = max(line, left)
                Edge.TOP -> sb = min(line, bottom)
                Edge.BOTTOM -> st = max(line, top)
            }
            if (sr > sl && sb > st) {
                shade[0] = sl.toFloat()
                shade[1] = st.toFloat()
                shade[2] = sr.toFloat()
                shade[3] = sb.toFloat()
                hasShade = true
            }
        }
        return true
    }

    private fun x(m: Affine, v: Double): Float = (m.sx * v + m.tx).toFloat()
    private fun y(m: Affine, v: Double): Float = (m.sy * v + m.ty).toFloat()
}

/**
 * The cut label's text ("120 px") in a buffer of its own, rewritten only when the amount changes and never allocated after
 * the first use (finding 12); draw it with `drawText(chars, 0, length, ...)`.
 */
internal class CutLabelText {
    val chars: CharArray = CharArray(16)
    var length: Int = 0
        private set
    private var amount: Int = Int.MIN_VALUE

    fun set(value: Int) {
        if (value == amount) return
        amount = value
        var v = if (value < 0) -value.toLong() else value.toLong()
        var n = 0
        val tmp = chars
        // Digits from the end of the buffer, then moved to its start.
        var i = tmp.size
        do {
            tmp[--i] = ('0' + (v % 10).toInt())
            v /= 10
            n++
        } while (v > 0 && i > 4)
        if (value < 0 && i > 3) {
            tmp[--i] = '-'
            n++
        }
        System.arraycopy(tmp, i, tmp, 0, n)
        tmp[n] = ' '
        tmp[n + 1] = 'p'
        tmp[n + 2] = 'x'
        length = n + 3
    }

    override fun toString(): String = String(chars, 0, length)
}
