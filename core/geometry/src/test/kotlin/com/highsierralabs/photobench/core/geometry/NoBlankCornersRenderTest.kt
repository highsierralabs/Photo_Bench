package com.highsierralabs.photobench.core.geometry

import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.RectD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Color
import java.awt.RenderingHints
import java.awt.geom.AffineTransform
import java.awt.geom.Rectangle2D
import java.awt.image.BufferedImage
import kotlin.math.ceil
import kotlin.math.floor

/** ED-4 seen as pixels: a white picture turned onto black, cut by the automatic boxes, has no black inside them. */
class NoBlankCornersRenderTest {
    private val pad = 64

    private fun blackInside(w: Int, h: Int, angle: Double, box: RectD): Int {
        System.setProperty("java.awt.headless", "true")
        val img = BufferedImage(w + 2 * pad, h + 2 * pad, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF)
        g.color = Color.BLACK
        g.fillRect(0, 0, img.width, img.height)
        val t = AffineTransform()
        t.translate(pad.toDouble(), pad.toDouble())
        t.rotate(Math.toRadians(angle), w / 2.0, h / 2.0) // positive = clockwise on screen in y-down AWT space
        g.transform = t
        g.color = Color.WHITE
        g.fill(Rectangle2D.Double(0.0, 0.0, w.toDouble(), h.toDouble()))
        g.dispose()
        var black = 0
        // Pixels whose centres lie more than 1 px inside the box's border.
        val x0 = ceil(box.left + 1.0 - 0.5).toInt(); val x1 = floor(box.right - 1.0 - 0.5).toInt()
        val y0 = ceil(box.top + 1.0 - 0.5).toInt(); val y1 = floor(box.bottom - 1.0 - 0.5).toInt()
        for (y in y0..y1) for (x in x0..x1) {
            if (img.getRGB(x + pad, y + pad) and 0xFFFFFF != 0xFFFFFF) black++
        }
        return black
    }

    @Test fun noBlackPixelInsideTheAutomaticBoxes() {
        for ((w, h) in listOf(400 to 300, 301 to 199)) for (angle in listOf(0.1, 7.3, -30.0, 45.0)) {
            val src = IntSize(w, h)
            for (preset in listOf(AspectPreset.FREE, AspectPreset.R16_9)) {
                val g = GeometryOps.snap(GeometryOps.straighten(Geometry.identity(src), src, angle, preset), src)
                assertEquals("$w x $h at $angle, $preset: ${g.crop}", 0, blackInside(w, h, angle, g.crop))
            }
        }
    }

    @Test fun theCheckSeesABlankCorner() {
        // The full frame at 7.3 degrees has blank corners: the check must count them.
        val black = blackInside(400, 300, 7.3, RectD(0.0, 0.0, 400.0, 300.0))
        assertTrue("a full-frame crop at 7.3 degrees should show black corners, saw $black", black > 100)
    }
}
