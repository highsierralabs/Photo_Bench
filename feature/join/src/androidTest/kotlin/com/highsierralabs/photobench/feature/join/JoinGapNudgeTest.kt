package com.highsierralabs.photobench.feature.join

import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.TestReport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

/**
 * JN-4's gap, 1.4.3 (the operator: "The gap adjustment on the join screen is a bit fiddley. It needs fine adjustment controls
 * like straighten in the crop panel. Also the n.n% (nnpx) goes from one line to using two lines when the gap is 10px+").
 * Four cards. Through real touches: -1 px is off at 0; three taps on +1 px give 3 px in three undo steps; one tap on -1 px
 * gives 2; holding +1 px for 1.5 s steps on and is one undo step; at the largest gap +1 px is off and the value is on one
 * line, at 411 dp, at the 1.3 font and at 320 dp with the 1.3 font, inside the screen. Planted faults, each failed: the
 * value back in its 96 dp box beside the slider (two lines at the 1.3 font); a held nudge committing every step.
 */
@RunWith(AndroidJUnit4::class)
class JoinGapNudgeTest {
    @get:Rule val rule = createEmptyComposeRule()

    private fun dp(): Float = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density

    @Test
    fun theGapHasFineStepsAndItsValueStaysOnOneLine() {
        JoinHost(rule, mapOf("pb.count" to "4")).use { host ->
            val vm = host.ready()
            rule.onNodeWithTag(JoinTags.GAP_PLUS).performScrollTo()
            host.settle()
            assertEquals("the gap starts at 0", 0, host.onMain { vm.committed.gap })
            rule.onNodeWithTag(JoinTags.GAP_MINUS).assertIsNotEnabled()
            rule.onNodeWithTag(JoinTags.GAP_PLUS).assertIsEnabled()
            val label0 = host.bounds(JoinTags.GAP_LABEL)
            val past0 = host.onMain { vm.historyState.past.size }

            // Three taps on +1 px, then one on -1 px: one px and one undo step each.
            repeat(3) { host.tapNode(JoinTags.GAP_PLUS) }
            assertEquals("three taps on +1 px", 3, host.onMain { vm.committed.gap })
            assertEquals("one undo step a tap", past0 + 3, host.onMain { vm.historyState.past.size })
            rule.onNodeWithTag(JoinTags.GAP_MINUS).assertIsEnabled()
            host.tapNode(JoinTags.GAP_MINUS)
            assertEquals("a tap on -1 px", 2, host.onMain { vm.committed.gap })

            // Held for 1.5 s: the first step, then one every 80 ms after 400 ms (about 14 more); one undo step for the hold.
            val pastHeld = host.onMain { vm.historyState.past.size }
            val b = host.bounds(JoinTags.GAP_PLUS)
            val finger = Touch.down(Vec2(b.center.x.toDouble(), b.center.y.toDouble()))
            var during = 0
            try {
                // The repeat's delays run on the compose rule's clock, which stands still in a plain sleep (seen: one
                // step in 1.5 s; an adb hold of 1.5 s on the host gave 15 px): advance it by 1.5 s in 100 ms frames.
                repeat(15) {
                    rule.mainClock.advanceTimeBy(100)
                    SystemClock.sleep(10)
                }
                during = host.onMain { vm.shown.gap }
            } finally {
                finger.up()
            }
            host.settle()
            val held = host.onMain { vm.committed.gap }
            assertTrue("held 1.5 s, the gap steps on while held (shown $during)", during >= 2 + 8)
            assertTrue("and keeps that on release: $held, shown $during while held", held >= during)
            assertEquals("one undo step for the hold", pastHeld + 1, host.onMain { vm.historyState.past.size })

            // The largest gap: +1 px off, the value on one line, at most a few px taller or shorter than at 0.
            val max = host.onMain { JoinReducer.maxGap(vm.committed) }
            rule.onNodeWithTag(JoinTags.GAP).performSemanticsAction(SemanticsActions.SetProgress) { it(max.toFloat()) }
            host.settle()
            assertEquals("the slider at its end", max, host.onMain { vm.committed.gap })
            rule.onNodeWithTag(JoinTags.GAP_PLUS).assertIsNotEnabled()
            val labelMax = host.bounds(JoinTags.GAP_LABEL)
            assertTrue("the value at $max px is one line: ${labelMax.height} px high, ${label0.height} at 0", abs(labelMax.height - label0.height) < 2 * dp())
            val screenWidth = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.widthPixels.toFloat()
            // The same at a larger font and on a narrow screen (the 96 dp box beside the slider wrapped "n.n% (nn px)" at the
            // 1.3 font even at 160 px): one line (bodySmall's 16 sp line), inside the screen, the +1 px inside too.
            val lines = ArrayList<String>()
            for ((name, width, scale) in listOf(Triple("411 dp", null, null), Triple("411 dp at font 1.3", null, 1.3f), Triple("320 dp at font 1.3", 320f, 1.3f))) {
                host.onMain {
                    JoinHostProbe.widthDp = width
                    JoinHostProbe.fontScale = scale
                }
                host.settle(500)
                rule.onNodeWithTag(JoinTags.GAP_PLUS).performScrollTo()
                host.settle()
                val limit = if (width != null) width * dp() else screenWidth
                val line = 16f * (scale ?: 1f) * dp()
                val l = host.bounds(JoinTags.GAP_LABEL)
                val plus = host.bounds(JoinTags.GAP_PLUS)
                val slider = host.bounds(JoinTags.GAP)
                assertTrue("$name: the value at $max px is one line: ${l.height} px high, a line is $line", l.height < 1.5f * line)
                assertTrue("$name: the value fits: ${l.right} of $limit", l.right <= limit + 0.5f)
                assertTrue("$name: +1 px fits: ${plus.right} of $limit", plus.right <= limit + 0.5f)
                assertTrue("$name: the slider keeps room: ${slider.width / dp()} dp", slider.width >= 120 * dp())
                lines += "%s: the value %.0f px high (a line %.0f), right %.0f of %.0f; slider %.0f dp".format(name, l.height, line, l.right, limit, slider.width / dp())
            }
            host.onMain {
                JoinHostProbe.widthDp = null
                JoinHostProbe.fontScale = null
            }
            TestReport.line(
                "JN-4 (1.4.3): -1 px off at 0; +1 px x3 -> 3 px (3 undo steps); -1 px -> 2; held 1.5 s -> $held px (shown $during while held, 1 undo step); " +
                    "at the largest $max px +1 px off; ${lines.joinToString("; ")}",
            )
        }
    }
}
