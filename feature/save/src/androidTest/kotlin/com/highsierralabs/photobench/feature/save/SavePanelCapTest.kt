package com.highsierralabs.photobench.feature.save

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.ui.common.CapSubject
import com.highsierralabs.photobench.ui.common.Formats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** PF-2 (1 of 3, with T07's JoinCapTest). */
@RunWith(AndroidJUnit4::class)
class SavePanelCapTest : SaveCaseSupport() {

    @Test
    fun capNoticeBeforeSaveAndSavedDimensions() {
        // The 4,000 x 3,000 card at scale 2.4: 9,600 x 7,200 (69 MP), over the 64 MP cap.
        launch("pb.picture" to "cap")
        val doc = SaveHost.doc!!
        assertEquals(2.4, doc.scaleX, 0.0)
        val plan = DebugHostActivity.parts(ctx).imaging.plan(doc)
        assertTrue("the plan is capped", plan.capped)
        assertNotEquals(plan.uncapped, plan.size)
        assertTrue(plan.size.pixels <= Limits.PIXEL_CAP)
        waitTag(SaveTags.CAP_NOTICE)
        // Shown before any save starts, with the plan's two sizes.
        assertTrue("no save has run", SaveHost.saved.isEmpty())
        val notice = text(SaveTags.CAP_NOTICE)
        assertEquals(Formats.capNotice(plan.uncapped, plan.size, CapSubject.PICTURE), notice)
        assertTrue(notice!!.contains(Formats.dimensions(plan.uncapped)))
        assertTrue(notice.contains("saved at ${Formats.dimensions(plan.size)}"))
        assertEquals(SaveWording.dimensions(plan.size), text(SaveTags.DIMENSIONS))
        click(SaveTags.SAVE)
        val p = waitSaved(timeoutMs = 300_000)
        assertUnderSaveFolder(p)
        val f = savedFile(p)
        assertEquals("the file has the notice's scaled size", plan.size, SavedFiles.sizeOf(f))
        assertEquals(plan.size, p.size)
        report("cap: notice ${plan.uncapped} -> ${plan.size} before saving; saved ${SavedFiles.sizeOf(f)}, ${f.length()} bytes")
    }
}
