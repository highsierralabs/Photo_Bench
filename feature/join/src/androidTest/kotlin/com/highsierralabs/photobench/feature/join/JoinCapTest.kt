package com.highsierralabs.photobench.feature.join

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.join.layout
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.testing.NativeHeapProbe
import com.highsierralabs.photobench.testing.TestReport
import com.highsierralabs.photobench.ui.common.CapSubject
import com.highsierralabs.photobench.ui.common.Formats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * PF-2 (1 of 3, with T08's SavePanelCapTest): nine 12 MP cards (4000 x 3000) in 3x3 fill, about 108 MP natural, over the
 * cap. The notice on screen names layout(doc).natural and .canvas; the export is the canvas's size. PF-1's memory as a side
 * reading: the native heap while the nine are on screen stays under 200 MB above the empty host (plan §10). Planted fault: the
 * notice prints the natural size twice.
 */
@RunWith(AndroidJUnit4::class)
class JoinCapTest {
    @get:Rule val rule = createEmptyComposeRule()

    @Test
    fun noticeAndExportDimensions() {
        // Made (once per device) on the test's thread before the host starts: it goes through UiAutomation's shell.
        val large = com.highsierralabs.photobench.testing.Fixtures.large12MpJpeg()
        JoinHostProbe.largeFile = large
        val probe = NativeHeapProbe.start()
        JoinHost(rule, mapOf("pb.scene" to "large")).use { host ->
            val vm = host.ready(timeoutMs = 120_000)
            val doc: JoinDoc = host.onMain { vm.committed }
            probe.stop()
            val heapMb = (probe.peak - probe.baseline) / (1024.0 * 1024.0)
            val l = layout(doc)
            assertEquals(9, doc.cells.size)
            assertTrue("the natural join is at least 1.5 x the cap: ${l.natural}", l.natural.pixels >= Limits.PIXEL_CAP * 3 / 2)
            assertTrue("capped", l.capped)
            assertNotEquals(l.natural, l.canvas)
            rule.onNodeWithTag(JoinTags.CAP_NOTICE).assertTextEquals(Formats.capNotice(l.natural, l.canvas, CapSubject.JOIN))
            val text = Formats.capNotice(l.natural, l.canvas, CapSubject.JOIN)
            assertTrue(text.contains(Formats.dimensions(l.natural)) && text.contains(Formats.dimensions(l.canvas)))
            val b = host.export(doc)
            assertEquals("the export is the canvas's size", l.canvas, IntSize(b.width, b.height))
            b.recycle()
            assertTrue("native heap with nine previews on screen: %.1f MB above the host's start".format(heapMb), heapMb < 200.0)
            TestReport.line("PF-2: 3x3 of 12 MP, natural ${l.natural}, saved ${l.canvas}; notice matches; export ${l.canvas}")
            TestReport.metric("join_nine_previews_native_heap", heapMb, "MB")
        }
        JoinHostProbe.largeFile = null
        large.delete()
    }
}
