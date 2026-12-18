package com.highsierralabs.photobench.feature.clean

import com.highsierralabs.photobench.core.model.PictureFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.SimpleDateFormat
import java.util.Locale

class CleanFileNameTest {
    private val now = SimpleDateFormat("yyyyMMdd HHmmss", Locale.ROOT).parse("20261217 093005")!!.time

    private fun n(name: String?, f: PictureFormat = PictureFormat.JPEG) = CleanFileName.of(name, f, now)

    @Test
    fun pixelName() = assertEquals("PXL_20261201_123456789_clean.jpg", n("PXL_20261201_123456789.jpg"))

    @Test
    fun extensionCaseAndSpellingKept() {
        assertEquals("IMG_1_clean.JPG", n("IMG_1.JPG"))
        assertEquals("IMG_1_clean.jpeg", n("IMG_1.jpeg"))
        assertEquals("shot_clean.png", n("shot.png", PictureFormat.PNG))
        assertEquals("shot_clean.webp", n("shot.webp", PictureFormat.WEBP))
    }

    @Test
    fun wrongExtensionGetsTheFormats() {
        assertEquals("fake_clean.png", n("fake.jpg", PictureFormat.PNG))
        assertEquals("noext_clean.webp", n("noext", PictureFormat.WEBP))
    }

    @Test
    fun heicCopyIsJpg() = assertEquals("IMG_0001_clean.jpg", n("IMG_0001.HEIC", PictureFormat.JPEG))

    @Test
    fun noName() {
        assertEquals("Photo_20261217_093005_clean.jpg", n(null))
        assertEquals("Photo_20261217_093005_clean.png", n("   ", PictureFormat.PNG))
        assertEquals("Photo_20261217_093005_clean.jpg", n(".jpg"))
    }

    @Test
    fun bareNumberFromThePhotoPicker() {
        // C-2: the Photo Picker hides names; a bare number is no name. The base agrees with feature/save's S-2.
        assertEquals("Photo_20261217_093005_clean.jpg", n("277.jpg"))
        assertEquals("Photo_20261217_093005_clean.png", n("1000000042.png", PictureFormat.PNG))
        assertTrue(CleanFileName.isBare("277.jpg"))
        assertTrue(CleanFileName.isBare(null))
        // A real name is kept, digits and all (OUT-5).
        assertEquals("IMG_1234_clean.jpg", n("IMG_1234.jpg"))
        assertEquals("20261201_123456_clean.jpg", n("20261201_123456.jpg"))
        assertEquals("PXL_20261201_123456789_clean.jpg", CleanFileName.of("PXL_20261201_123456789.jpg", PictureFormat.JPEG, now))
    }

    @Test
    fun oneRunNumbersItsUnnamedPictures() {
        var clock = now
        val namer = RunNamer { clock }
        namer.startRun()
        assertEquals("Photo_20261217_093005_clean.jpg", namer.name("277.jpg", PictureFormat.JPEG))
        clock += 2_000 // the run's stamp holds for every picture in it
        assertEquals("IMG_1_clean.jpg", namer.name("IMG_1.jpg", PictureFormat.JPEG))
        // v1.1 fixes 2.9: a name the run already gave is numbered as the saver numbers a taken name, " (1)".
        assertEquals("Photo_20261217_093005_clean.png", namer.name("278.png", PictureFormat.PNG))
        assertEquals("Photo_20261217_093005_clean (1).jpg", namer.name(null, PictureFormat.JPEG))
        assertEquals("Photo_20261217_093005_clean (2).jpg", namer.name("280.jpg", PictureFormat.JPEG))
        assertEquals("Photo_20261217_093005_clean (1).png", namer.name("281.png", PictureFormat.PNG))
        assertEquals("IMG_1_clean (1).jpg", namer.name("IMG_1.jpg", PictureFormat.JPEG))
        // A new run: a new stamp, nothing given yet.
        namer.startRun()
        assertEquals("Photo_20261217_093007_clean.jpg", namer.name("279.jpg", PictureFormat.JPEG))
        assertEquals("IMG_1_clean.jpg", namer.name("IMG_1.jpg", PictureFormat.JPEG))
    }

    @Test
    fun numbersLikeTheSaver() {
        assertEquals("a_clean.jpg", CleanFileName.firstFree("a_clean.jpg", listOf("b_clean.jpg")))
        assertEquals("a_clean (1).jpg", CleanFileName.firstFree("a_clean.jpg", listOf("A_CLEAN.JPG")))
        assertEquals("a_clean (3).jpg", CleanFileName.firstFree("a_clean.jpg", listOf("a_clean.jpg", "a_clean (1).jpg", "a_clean (2).jpg")))
        assertEquals("noext (1)", CleanFileName.firstFree("noext", listOf("noext")))
        // Every name of a long run is unique.
        val namer = RunNamer { now }
        namer.startRun()
        val names = (1..25).map { namer.name("$it.jpg", PictureFormat.JPEG) }
        assertEquals(25, names.map { it.lowercase() }.toSet().size)
        assertEquals("Photo_20261217_093005_clean (24).jpg", names.last())
    }

    @Test
    fun unsafeCharacters() {
        assertEquals("a_b_c_ d-e (1)_clean.jpg", n("a/b:c* d-e (1).jpg"))
        // A dot that is not a picture extension stays part of the name.
        assertEquals("v1.2 final_clean.jpg", n("v1.2 final"))
    }

    @Test
    fun longName() {
        val r = n("x".repeat(300) + ".jpg")
        assertEquals("x".repeat(100) + "_clean.jpg", r)
        assertTrue(r.length <= 100 + "_clean.jpg".length)
    }

    /**
     * imaging's DisplayNames.base (T04, not on this module's JVM classpath; its rule is copied here): the wish without its
     * extension is cut to 120 characters, then to 200 UTF-8 bytes, from the end. Review round 1, finding 3: a 70-character
     * CJK base (210 bytes) lost its whole `_clean` there.
     */
    private fun storedBase(wish: String): String {
        var s = wish.substringBeforeLast('.')
        if (s.length > 120) s = s.substring(0, 120)
        while (s.toByteArray(Charsets.UTF_8).size > 200) s = s.substring(0, s.length - 1)
        return s
    }

    @Test
    fun aLongMultibyteNameKeepsCleanThroughTheSaversCut() {
        for (name in listOf("日".repeat(70) + ".jpg", "日".repeat(100) + ".jpg", "é".repeat(150) + ".jpg", "x".repeat(300) + ".jpg")) {
            val wish = n(name)
            assertTrue(wish, wish.endsWith("_clean.jpg"))
            assertEquals("the saver cuts nothing: $wish", wish.substringBeforeLast('.'), storedBase(wish))
            // A run's numbering (" (n)", up to four digits) still fits.
            val numbered = CleanFileName.firstFree(wish, listOf(wish) + (1..1200).map { wish.replace("_clean.", "_clean ($it).") })
            assertTrue(numbered, numbered.contains("_clean (1201)."))
            assertEquals("the saver cuts nothing: $numbered", numbered.substringBeforeLast('.'), storedBase(numbered))
        }
    }
}
