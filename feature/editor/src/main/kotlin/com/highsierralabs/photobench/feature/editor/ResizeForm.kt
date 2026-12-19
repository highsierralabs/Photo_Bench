package com.highsierralabs.photobench.feature.editor

import com.highsierralabs.photobench.core.geometry.Resize
import com.highsierralabs.photobench.core.geometry.ResizeRequest
import com.highsierralabs.photobench.core.geometry.ResizeResult
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.ui.common.CapSubject
import com.highsierralabs.photobench.ui.common.Formats
import java.math.BigDecimal
import java.math.RoundingMode

enum class ResizeField { WIDTH, HEIGHT, PERCENT }

/**
 * The resize tool's form (pure, immutable): the three fields' text, which was typed last, and the lock. The result comes from
 * T01's [Resize.compute] on [base] (the crop's size before scaling), so what the result line says is what Apply commits and the
 * save writes. With the lock on, typing one side fills the other with the derived value; a percentage fills both.
 */
data class ResizeForm(
    val base: IntSize,
    val widthText: String,
    val heightText: String,
    val percentText: String,
    val lastTyped: ResizeField = ResizeField.WIDTH,
    val locked: Boolean = true,
    /**
     * (v1.4, review round 1, number 6) The document's own output size while the form is as [from] built it, untouched; null
     * once anything is typed or chosen. An untouched form says the document's size and offers no Apply: re-deriving a scale
     * from the rounded width (1,502 for 1,001 at 150%) would otherwise give the other side one pixel more on a second Apply.
     */
    val shown: IntSize? = null,
) {
    /** What the fields ask for, or null when a field it needs does not hold a valid number. */
    val request: ResizeRequest?
        get() {
            if (lastTyped == ResizeField.PERCENT) return percent()?.let { ResizeRequest.ByPercent(it) }
            if (locked) {
                return if (lastTyped == ResizeField.HEIGHT) side(heightText)?.let { ResizeRequest.ByHeight(it) }
                else side(widthText)?.let { ResizeRequest.ByWidth(it) }
            }
            val w = side(widthText) ?: return null
            val h = side(heightText) ?: return null
            return ResizeRequest.Exact(w, h)
        }

    val result: ResizeResult? get() = request?.let { Resize.compute(base, it) }

    val canApply: Boolean get() = shown == null && request != null

    /** The largest width and height a locked request may ask without the cap reducing it. */
    val maxAtAspect: IntSize get() = Resize.maxAtAspect(base)

    /** Why Apply is disabled, or null. */
    val error: String?
        get() {
            if (request != null) return null
            val m = maxAtAspect
            return when {
                lastTyped == ResizeField.PERCENT -> "Enter a percentage from 1 to ${MAX_PERCENT.toInt()}"
                lastTyped == ResizeField.HEIGHT || (!locked && side(heightText) == null && side(widthText) != null) ->
                    "Enter a height from 1 to ${Formats.dimensions(m.height, 0).substringBefore(" x")}"
                else -> "Enter a width from 1 to ${Formats.dimensions(m.width, 0).substringBefore(" x")}"
            }
        }

    /** "Result: 1,000 x 667 px", or null when the request is not valid. */
    val resultLine: String? get() = shown?.let { "Result: ${Formats.dimensions(it.width, it.height)} px" } ?: result?.let { "Result: ${Formats.dimensions(it.width, it.height)} px" }

    /** "From 3,000 x 2,000". */
    val fromLine: String get() = "From ${Formats.dimensions(base)}"

    /** ui/common's shared cap wording when the request passes the pixel cap, else null. */
    val capNotice: String?
        get() {
            if (shown != null) return null
            val r = result ?: return null
            if (!r.capped) return null
            return Formats.capNotice(IntSize(r.requestedWidth, r.requestedHeight), IntSize(r.width, r.height), CapSubject.PICTURE)
        }

    fun typeWidth(text: String): ResizeForm = derive(copy(widthText = clean(text), lastTyped = ResizeField.WIDTH, shown = null))

    fun typeHeight(text: String): ResizeForm = derive(copy(heightText = clean(text), lastTyped = ResizeField.HEIGHT, shown = null))

    fun typePercent(text: String): ResizeForm = derive(copy(percentText = cleanPercent(text), lastTyped = ResizeField.PERCENT, shown = null))

    fun choosePercent(p: Int): ResizeForm = typePercent(p.toString())

    fun withLock(on: Boolean): ResizeForm {
        if (on == locked) return this
        val next = copy(locked = on, shown = null)
        // Unlocking keeps both numbers as they stand; locking derives the other side from the one typed last.
        return if (on) derive(next) else next.copy(lastTyped = if (lastTyped == ResizeField.PERCENT) ResizeField.WIDTH else lastTyped, percentText = "")
    }

    /** The document Apply commits: the scales of the (capped) result, or null when invalid. */
    fun applyTo(doc: EditDoc): EditDoc? {
        val r = result ?: return null
        return doc.copy(scaleX = r.scaleX, scaleY = r.scaleY)
    }

    private fun derive(f: ResizeForm): ResizeForm {
        val r = f.result ?: return f
        val pct = if (f.locked || f.lastTyped == ResizeField.PERCENT) percentText(r.requestedWidth / base.width.coerceAtLeast(1).toDouble() * 100.0) else ""
        return when (f.lastTyped) {
            ResizeField.WIDTH -> if (f.locked) f.copy(heightText = r.requestedHeight.toString(), percentText = pct) else f.copy(percentText = "")
            ResizeField.HEIGHT -> if (f.locked) f.copy(widthText = r.requestedWidth.toString(), percentText = pct) else f.copy(percentText = "")
            ResizeField.PERCENT -> f.copy(widthText = r.requestedWidth.toString(), heightText = r.requestedHeight.toString())
        }
    }

    private fun percent(): Double? {
        val p = percentText.toDoubleOrNull() ?: return null
        return if (p.isFinite() && p > 0.0 && p <= MAX_PERCENT) p else null
    }

    companion object {
        /** A typed side above this is refused as a typing slip; anything up to it is accepted and capped if need be. */
        const val MAX_TYPED_SIDE: Int = 1_000_000
        const val MAX_PERCENT: Double = 1000.0

        /**
         * The form for a document: the current output size and scale. The lock is [keepLock] (the user's last choice), and off
         * whatever it was when the document's two scales differ. A percentage leaves the switch as it is (pre-review fix E-4):
         * it scales both sides alike, so applying one made the scales equal and the next form turned the lock back on.
         */
        fun from(doc: EditDoc, keepLock: Boolean = true): ResizeForm {
            val base = doc.geometry.outputSize(doc.sourceSize)
            val out = doc.outputPixelSize()
            val uniform = doc.scaleX == doc.scaleY
            return ResizeForm(
                base = base,
                widthText = out.width.toString(),
                heightText = out.height.toString(),
                percentText = if (uniform) percentText(doc.scaleX * 100.0) else "",
                lastTyped = ResizeField.WIDTH,
                locked = uniform && keepLock,
                shown = out,
            )
        }

        /**
         * "From 1,070 x 1,070" while the scale is 1; "From 1,070 x 1,070, now 535 x 535" once a resize is applied, so the panel
         * says what the document is after Apply (v1.1 polish, report 2.6). The crop's size is the base the fields scale.
         */
        fun fromLineFor(doc: EditDoc): String {
            val base = doc.geometry.outputSize(doc.sourceSize)
            val out = doc.outputPixelSize()
            val from = "From ${Formats.dimensions(base)}"
            return if (out == base) from else "$from, now ${Formats.dimensions(out)}"
        }

        /** "Resized to 535 x 535 px": shown after Apply until the next typing. */
        fun appliedLine(size: IntSize): String = "Resized to ${Formats.dimensions(size)} px"

        /**
         * The line for an Apply: [applied] is the document that Apply committed (null when none counts), [committed] the
         * document now. The line says what Apply made, so it is shown only while that document is the committed one; Reset,
         * Undo, Redo or another tool's commit make it something else (review round 1, number 10). Null: show the form's own line.
         */
        fun appliedLineFor(applied: EditDoc?, committed: EditDoc): String? =
            if (applied != null && applied == committed) appliedLine(committed.outputPixelSize()) else null

        fun side(text: String): Int? {
            val v = text.trim().toIntOrNull() ?: return null
            return if (v in 1..MAX_TYPED_SIDE) v else null
        }

        /** "50", "33.3". */
        fun percentText(p: Double): String {
            if (!p.isFinite()) return ""
            val one = BigDecimal(p).setScale(1, RoundingMode.HALF_UP)
            return if (one.stripTrailingZeros().scale() <= 0) one.setScale(0, RoundingMode.HALF_UP).toPlainString() else one.toPlainString()
        }

        private fun clean(text: String): String = text.filter { it.isDigit() }.take(7)

        private fun cleanPercent(text: String): String {
            val sb = StringBuilder()
            var dot = false
            for (c in text) {
                if (c.isDigit()) sb.append(c) else if ((c == '.' || c == ',') && !dot) { dot = true; sb.append('.') }
            }
            return sb.toString().take(7)
        }
    }
}
