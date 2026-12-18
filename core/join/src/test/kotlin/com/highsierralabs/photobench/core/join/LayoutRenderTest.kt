package com.highsierralabs.photobench.core.join

import com.highsierralabs.photobench.core.model.GridMode
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.JoinLayout
import com.highsierralabs.photobench.core.model.Trim
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO

/**
 * Draws layouts the way T04 will (background, then each cell's src into its dst) with a distinct colour per cell and a
 * checker of 40 source px, so a distortion or a wrong crop shows; writes them to build/layouts/ for a person to open, and
 * reads them back to check each cell's colours fill its dst and appear nowhere else.
 */
class LayoutRenderTest {
    private val hues = intArrayOf(0xE53935, 0x1E88E5, 0x43A047, 0xFDD835, 0x8E24AA, 0xFB8C00, 0x00ACC1, 0x6D4C41, 0xD81B60)
    private val background = 0xFF9E9E9E.toInt()

    private fun outDir(): File {
        var f: File? = File(LayoutRenderTest::class.java.protectionDomain.codeSource.location.toURI())
        while (f != null && f.name != "classes") f = f.parentFile
        val dir = File(f?.parentFile ?: File("build"), "layouts")
        dir.mkdirs()
        return dir
    }

    private fun shade(i: Int, dark: Boolean): Int {
        val c = hues[i % hues.size]
        if (!dark) return c or (0xFF shl 24)
        val r = ((c shr 16) and 0xFF) * 3 / 5
        val g = ((c shr 8) and 0xFF) * 3 / 5
        val b = (c and 0xFF) * 3 / 5
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun render(name: String, d: JoinDoc, l: JoinLayout) {
        val w = l.canvas.width
        val h = l.canvas.height
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until h) for (x in 0 until w) img.setRGB(x, y, background)
        for (s in l.emptySlots) {
            // A "+" where T07 draws one, in a background tint (not a cell colour).
            val cx = (s.left + s.right) / 2
            val cy = (s.top + s.bottom) / 2
            for (k in -10..10) {
                img.setRGB(cx + k, cy, 0xFFFFFFFF.toInt())
                img.setRGB(cx, cy + k, 0xFFFFFFFF.toInt())
            }
        }
        for (c in l.cells) {
            for (y in c.dst.top until c.dst.bottom) for (x in c.dst.left until c.dst.right) {
                val sx = c.src.left + (x - c.dst.left + 0.5) * c.src.width / c.dst.width
                val sy = c.src.top + (y - c.dst.top + 0.5) * c.src.height / c.dst.height
                val dark = ((sx / 40).toInt() + (sy / 40).toInt()) % 2 == 1
                img.setRGB(x, y, shade(c.index, dark))
            }
        }
        val file = File(outDir(), "$name.png")
        ImageIO.write(img, "png", file)
        val back = ImageIO.read(file)
        assertEquals(w, back.width)
        for (c in l.cells) {
            val mine = setOf(shade(c.index, false), shade(c.index, true))
            var count = 0
            for (y in 0 until h) for (x in 0 until w) {
                val p = back.getRGB(x, y)
                val inDst = x >= c.dst.left && x < c.dst.right && y >= c.dst.top && y < c.dst.bottom
                if (inDst) assertTrue("$name cell ${c.index} pixel ($x,$y) not its colour", p in mine)
                if (p in mine) count++
            }
            assertEquals("$name cell ${c.index} colour outside its dst", c.dst.width * c.dst.height, count)
        }
        println("RENDER $name ${l.canvas} natural=${l.natural} capped=${l.capped} scale=${l.scale} -> ${file.name}")
    }

    @Test
    fun rowOfThreeUnlikeShapes() {
        val d = J.doc(J.sizes(400, 300, 200, 500, 600, 200), 1, 3, gap = 8, border = true)
        render("row-1x3", d, layout(d))
    }

    @Test
    fun fillTwoByThreeWithFive() {
        val d0 = J.doc(J.sizes(400, 300, 300, 400, 500, 200, 200, 500, 300, 300), 2, 3, GridMode.FILL, gap = 6)
        val d = d0.copy(cells = d0.cells.mapIndexed { i, c -> if (i == 2) c.copy(fill = c.fill.copy(x = -1.0)) else c })
        val l = layout(d)
        assertEquals(1, l.emptySlots.size)
        render("fill-2x3-of-5", d, l)
    }

    @Test
    fun tightThreeByThreeWithSeven() {
        val d = J.doc(J.sizes(400, 300, 300, 400, 500, 200, 200, 500, 300, 300, 450, 250, 250, 450), 3, 3, GridMode.TIGHT, gap = 5)
        render("tight-3x3-of-7", d, layout(d))
    }

    @Test
    fun tightThreeByThreeWithEight() {
        val d = J.doc(J.sizes(400, 300, 300, 400, 500, 200, 200, 500, 300, 300, 450, 250, 250, 450, 400, 400), 3, 3, GridMode.TIGHT, gap = 5)
        render("tight-3x3-of-8", d, layout(d))
    }

    @Test
    fun fitTwoByTwoWithGapAndBorder() {
        val d = J.doc(J.sizes(400, 300, 300, 400, 500, 200, 200, 500), 2, 2, GridMode.FIT, gap = 12, border = true)
        render("fit-2x2-gap12-border", d, layout(d))
    }

    @Test
    fun cappedThreeByThree() {
        val d = J.doc(List(9) { 400 to 300 }, 3, 3, GridMode.FILL, gap = 10, border = true)
        val l = layout(d, cap = 400_000)
        assertTrue(l.capped)
        render("capped-3x3", d, l)
    }

    @Test
    fun trimmedRowClosesUp() {
        val d0 = J.doc(J.sizes(400, 300, 400, 300, 400, 300), 1, 3, gap = 4)
        val d = d0.copy(cells = d0.cells.mapIndexed { i, c -> if (i == 0) c.copy(trim = Trim(right = 150)) else c })
        render("row-1x3-trimmed", d, layout(d))
    }
}
