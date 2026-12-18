package com.highsierralabs.photobench.feature.save

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.imaging.DisplayNames
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * OUT-7, review round 1, 3: the name the field accepts is the name imaging's saver asks MediaStore for. The saver's own
 * rewrites (DisplayNames.sanitise) leave every accepted name unchanged. On the device only because feature/save's main
 * and JVM test code cannot reach imaging (architecture.md §3.2); the check itself is pure.
 */
@RunWith(AndroidJUnit4::class)
class SaveNameSaverAgreementTest {

    private val cases: List<String> = listOf(
        "Lake Tahoe", "v2.", "v2. ", "v2 .", "v2...", "a. b", "my.holiday", "x.jpg", "x.JPG", "x.jpeg.", "x.png",
        "日".repeat(70), "日".repeat(67), "日".repeat(66), "é".repeat(100), "é".repeat(101),
        "🌄".repeat(50), "🌄".repeat(51), "a".repeat(120), "a".repeat(121),
        "a" + "日".repeat(66), "a ".repeat(60), " padded ", "a:b", "a*b", "a?b", "a\"b", "a<b", "a>b", "a|b",
        "a/b", "a\\b", "a\u0007b", ".hidden", "Lake (1)", " x ",
    )

    @Test
    fun everyAcceptedNameIsStoredAsTyped() {
        val disagree = ArrayList<String>()
        var accepted = 0
        for (typed in cases) {
            val base = (SaveName.check(typed) as? NameCheck.Ok)?.base ?: continue
            accepted++
            for (f in OutputFormat.values()) {
                val asked = "$base.${f.extension}"
                val stored = DisplayNames.sanitise(asked, f.mimeType)
                if (stored != asked) disagree += "\"$typed\" asked $asked, the saver makes $stored"
            }
        }
        assertEquals("accepted names the saver would rewrite:\n" + disagree.joinToString("\n"), emptyList<String>(), disagree)
        assertTrue("some names are accepted ($accepted)", accepted >= 10)
        TestReport.line("agreement: $accepted of ${cases.size} names accepted, each stored as typed in every format")
    }

    @Test
    fun everyDefaultIsStoredAsShown() {
        val now = java.time.LocalDateTime.of(2026, 12, 18, 8, 30, 15)
        val sources = listOf("PXL_1.jpg", "日".repeat(150) + ".jpg", "é".repeat(150) + ".jpg", "x".repeat(300), "a.b.", null, "281.jpg")
        for (src in sources) for (join in listOf(false, true)) {
            val b = saveBaseName(src, join, now)
            assertEquals("default for $src passes the field", NameCheck.Ok(b), SaveName.check(b))
            for (f in OutputFormat.values()) assertEquals("$b.${f.extension}", DisplayNames.sanitise("$b.${f.extension}", f.mimeType))
        }
    }
}
