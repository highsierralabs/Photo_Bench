package com.highsierralabs.photobench.feature.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** GL-3, GL-5, GL-7: the gallery's pure rules. */
class GalleryRulesTest {
    private fun pic(name: String, mime: String, modified: Long) = GalleryEntry("id:$name", name, mime, modified, isFolder = false)
    private fun dir(name: String) = GalleryEntry("id:$name", name, GalleryRules.DIR_MIME, 0, isFolder = true)

    @Test
    fun filterKeepsTheFourPictureTypesAndFoldersOnly() {
        val children = listOf(
            pic("a.jpg", "image/jpeg", 1), pic("b.png", "image/png", 2), pic("c.webp", "image/webp", 3),
            pic("d.heic", "image/heic", 4), pic("e.heif", "image/heif", 5), pic("f.JPG", "IMAGE/JPEG", 6),
            pic("g.gif", "image/gif", 7), pic("h.txt", "text/plain", 8), pic("i.mp4", "video/mp4", 9),
            pic("j.dng", "image/x-adobe-dng", 10), pic("k.avif", "image/avif", 11), pic("l", "", 12),
            pic("m.bmp", "image/bmp", 13), dir("Sub"),
        )
        val l = GalleryRules.arrange(children)
        assertEquals(setOf("a.jpg", "b.png", "c.webp", "d.heic", "e.heif", "f.JPG"), l.pictures.map { it.name }.toSet())
        assertEquals(listOf("Sub"), l.folders.map { it.name })
        assertTrue(GalleryRules.isPicture("image/jpeg; charset=binary"))
        assertFalse(GalleryRules.isPicture(null))
    }

    @Test
    fun picturesNewestFirstThenByNameFoldersByName() {
        val l = GalleryRules.arrange(
            listOf(
                pic("old.jpg", "image/jpeg", 100), pic("new.png", "image/png", 300), pic("mid.webp", "image/webp", 200),
                pic("b-same.jpg", "image/jpeg", 150), pic("A-same.jpg", "image/jpeg", 150),
                dir("zeta"), dir("Alpha"), dir("beta"),
            ),
        )
        assertEquals(listOf("new.png", "mid.webp", "A-same.jpg", "b-same.jpg", "old.jpg"), l.pictures.map { it.name })
        assertEquals(listOf("Alpha", "beta", "zeta"), l.folders.map { it.name })
        assertEquals(2, l.indexOfPicture("id:A-same.jpg"))
    }

    @Test
    fun folderPathClimbsToTheChosenFolderNeverAbove() {
        val root = FolderPath()
        assertTrue(root.atRoot)
        assertEquals(root, root.up())
        val p = root.into(Crumb("r/a", "a")).into(Crumb("r/a/b", "b"))
        assertEquals("r/a/b", p.currentId("r"))
        assertEquals("r/a", p.up().currentId("r"))
        assertEquals("r", p.up().up().currentId("r"))
        assertTrue(p.up().up().up().atRoot)
        assertEquals(p, FolderPath.of(p.ids(), p.names()))
        assertEquals(FolderPath(), FolderPath.of(listOf("x"), listOf()))
        assertEquals(FolderPath(), FolderPath.of(null, null))
    }

    @Test
    fun selectionNumbersInTheOrderPickedAndJoinTakesTwoToNine() {
        var s = Selection()
        assertFalse(s.active)
        s = s.toggle("c").toggle("a").toggle("b")
        assertEquals(listOf("c", "a", "b"), s.ids)
        assertEquals(1, s.numberOf("c"))
        assertEquals(3, s.numberOf("b"))
        assertTrue(s.canJoin)
        s = s.toggle("c")
        assertEquals(listOf("a", "b"), s.ids)
        assertEquals(1, s.numberOf("a"))
        assertNull(s.numberOf("c"))
        assertTrue(s.canJoin)
        val one = Selection(listOf("a"))
        assertFalse(one.canJoin)
        assertTrue(one.canClean)
        val nine = Selection((1..9).map { "p$it" })
        assertTrue(nine.canJoin)
        assertFalse(nine.tooManyToJoin)
        val ten = nine.toggle("p10")
        assertFalse(ten.canJoin)
        assertTrue(ten.tooManyToJoin)
        assertTrue(ten.canClean)
        assertEquals(listOf("p2", "p10"), ten.keepOnly(setOf("p10", "p2")).ids)
    }

    @Test
    fun cacheReplacesOnlyWhenTheListingChanged() {
        val c = ListingCache()
        val a = GalleryRules.arrange(listOf(pic("a.jpg", "image/jpeg", 1)))
        assertNull(c.get("t", "r"))
        assertTrue(c.offer("t", "r", a))
        assertFalse(c.offer("t", "r", GalleryRules.arrange(listOf(pic("a.jpg", "image/jpeg", 1)))))
        val b = GalleryRules.arrange(listOf(pic("a.jpg", "image/jpeg", 1), pic("b.jpg", "image/jpeg", 2)))
        assertTrue(c.offer("t", "r", b))
        assertEquals(b, c.get("t", "r"))
        assertTrue(c.offer("t", "r/sub", a))
        assertTrue(c.offer("u", "r", a))
        c.forget("t")
        assertNull(c.get("t", "r"))
        assertNull(c.get("t", "r/sub"))
        assertEquals(a, c.get("u", "r"))
    }

    @Test
    fun thumbnailCacheIsBoundedInBytesAndDropsTheLeastRecentlyUsed() {
        val lru = ByteLru<String, Int>(100) { it.toLong() }
        lru.put("a", 40)
        lru.put("b", 40)
        assertEquals(40, lru["a"]) // a is now the most recent
        lru.put("c", 40) // 120 > 100: b goes
        assertNull(lru["b"])
        assertEquals(40, lru["a"])
        assertEquals(40, lru["c"])
        assertEquals(80, lru.bytes)
        lru.put("huge", 101) // never kept
        assertNull(lru["huge"])
        assertEquals(80, lru.bytes)
        lru.put("a", 10) // replacing counts the new size only
        assertEquals(50, lru.bytes)
        lru.clear()
        assertEquals(0, lru.size())
        assertEquals(32L * 1024 * 1024, GalleryRules.THUMB_CACHE_BYTES)
    }

    /** Review 13 #7: the thumbnail fallback's cover decode of an extreme aspect ratio stays within 4x the tile's area. */
    @Test
    fun theThumbnailFallbackIsBoundedInPixels() {
        val bound = 4L * 512 * 512
        for ((w, h) in listOf(512 to 60_000, 60_000 to 512, 300 to 20_000, 1 to 1_000_000)) {
            val (tw, th) = GalleryRules.decodeTarget(w, h, 512, 512, cover = true) ?: (w to h)
            assertTrue("${w}x$h decoded at ${tw}x$th", tw.toLong() * th <= bound)
            assertTrue("aspect kept for ${w}x$h", kotlin.math.abs(tw.toDouble() / th - w.toDouble() / h) <= 0.02 * w / h + 1.0 / th)
        }
        // An ordinary photo: covering the tile, as before.
        assertEquals(683 to 512, GalleryRules.decodeTarget(4000, 3000, 512, 512, cover = true))
        assertEquals(512 to 384, GalleryRules.decodeTarget(4000, 3000, 512, 512, cover = false))
        assertNull(GalleryRules.decodeTarget(300, 200, 512, 512, cover = true))
    }

    @Test
    fun aLostFolderIsNamedFromItsDocumentId() {
        assertEquals("Holiday", GalleryRules.nameFromTreeDocumentId("primary:Pictures/Holiday"))
        assertEquals("Camera", GalleryRules.nameFromTreeDocumentId("primary:DCIM/Camera/"))
        assertEquals("DCIM", GalleryRules.nameFromTreeDocumentId("primary:DCIM"))
        assertNull(GalleryRules.nameFromTreeDocumentId("primary:"))
        assertNull(GalleryRules.nameFromTreeDocumentId(null))
    }
}
