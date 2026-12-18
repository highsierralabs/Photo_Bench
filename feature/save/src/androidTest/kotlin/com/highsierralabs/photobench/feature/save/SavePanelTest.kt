package com.highsierralabs.photobench.feature.save

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.SavedFiles
import com.highsierralabs.photobench.testing.ShareReceiverActivity
import com.highsierralabs.photobench.testing.TestPictures
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** OUT-1 (1 of 3), OUT-2 (2 of 2), OUT-6 (1 of 1). */
@RunWith(AndroidJUnit4::class)
class SavePanelTest : SaveCaseSupport() {

    @Test
    fun defaultJpegSavesNewFileAndShares() {
        launch("pb.picture" to "card")
        // The controls read JPEG and 92 (OUT-2's default).
        compose.onNodeWithTag(SaveTags.FORMAT_JPEG).assertIsSelected()
        assertEquals("Quality 92", text(SaveTags.QUALITY_VALUE))
        val source = File(File(ctx.cacheDir, "pbtest-fixtures"), "pbtest_card.png")
        assertTrue("the source fixture is where FixtureUris keeps it", source.exists())
        val before = SavedFiles.sha256(source)

        click(SaveTags.SAVE)
        val p = waitSaved()
        assertUnderSaveFolder(p)
        assertEquals("pbtest_card_edited.jpg", p.displayName)
        assertEquals("image/jpeg", p.mimeType)
        val f = savedFile(p)
        assertEquals(p.bytes, f.length())
        assertArrayEquals("JPEG SOI", JPEG_SOI, head(f, 3))
        assertEquals(IntSize(4000, 3000), SavedFiles.sizeOf(f))
        val b = SavedFiles.decode(f)
        try {
            val patch = (3000 * 0.08).toInt()
            val probes = listOf(
                Triple(patch / 2, patch / 2, TestPictures.RED),
                Triple(4000 - patch / 2, patch / 2, TestPictures.GREEN),
                Triple(4000 - patch / 2, 3000 - patch / 2, TestPictures.BLUE),
                Triple(patch / 2, 3000 - patch / 2, TestPictures.YELLOW),
                Triple(1000, 750, TestPictures.CARD_DOTS[0]),
            )
            for ((x, y, colour) in probes) {
                val got = PixelProbe.colourAt(b, x, y)
                assertTrue("probe ($x, $y) is %08x, expected %08x".format(got, colour), PixelProbe.matches(got, colour, 8))
            }
        } finally {
            b.recycle()
        }
        assertEquals("the source is unchanged", before, SavedFiles.sha256(source))
        report("saved ${p.displayName} ${p.bytes} bytes, 4000x3000, source hash unchanged")

        // Share: the chooser is captured, its inner intent checked, then delivered to the test's own receiver.
        Intents.init()
        val chooser: Intent
        try {
            intending(hasAction(Intent.ACTION_CHOOSER)).respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))
            click(SaveTags.SHARE)
            compose.waitUntil(10_000) { Intents.getIntents().any { it.action == Intent.ACTION_CHOOSER } }
            chooser = Intents.getIntents().first { it.action == Intent.ACTION_CHOOSER }
        } finally {
            Intents.release()
        }
        val inner = innerOf(chooser)
        assertEquals(Intent.ACTION_SEND, inner.action)
        assertEquals("image/jpeg", inner.type)
        assertEquals(p.uri, streamOf(inner))
        assertEquals(p.uri, inner.clipData?.getItemAt(0)?.uri)
        assertTrue("read grant", inner.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val deliver = Intent(inner).setClassName(ctx, ShareReceiverActivity::class.java.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(deliver)
        compose.waitUntil(20_000) { ShareReceiverActivity.received.value != null }
        val got = ShareReceiverActivity.received.value!!
        assertEquals(listOf(p.uri), got.uris)
        assertEquals(SavedFiles.sha256(f), got.sha256s.single())
        report("shared ${p.displayName}: ACTION_SEND, EXTRA_STREAM and ClipData carry the row, read grant set, receiver hash equal")
    }

    @Test
    fun pngIsRememberedAcrossRecreate() {
        launch("pb.picture" to "small")
        click(SaveTags.FORMAT_PNG)
        compose.onNodeWithTag(SaveTags.FORMAT_PNG).assertIsSelected()
        click(SaveTags.SAVE)
        val p = waitSaved()
        assertUnderSaveFolder(p)
        assertEquals("image/png", p.mimeType)
        assertTrue(p.displayName.endsWith(".png"))
        val f = savedFile(p)
        assertArrayEquals("PNG signature", PNG_SIG, head(f, 8))
        // The stored preference reads PNG.
        val prefs = ctx.getSharedPreferences(PrefsSaveSettingsStore.FILE, Context.MODE_PRIVATE)
        assertEquals(OutputFormat.PNG.name, prefs.getString(PrefsSaveSettingsStore.KEY_FORMAT, null))
        // Done closes the panel (its state goes); the activity is recreated; the panel opened again shows PNG.
        click(SaveTags.DONE)
        waitTag(DebugHostActivity.OPEN_TAG)
        scenario!!.recreate()
        waitTag(DebugHostActivity.OPEN_TAG)
        click(DebugHostActivity.OPEN_TAG)
        waitTag(SaveTags.PANEL)
        compose.onNodeWithTag(SaveTags.FORMAT_PNG).assertIsSelected()
        assertTrue("the PNG line shows", has(SaveTags.PNG_LINE))
        report("PNG remembered: preference ${prefs.getString(PrefsSaveSettingsStore.KEY_FORMAT, null)}, reopened panel after recreate shows PNG")
    }

    @Suppress("DEPRECATION")
    private fun innerOf(chooser: Intent): Intent {
        val i = if (Build.VERSION.SDK_INT >= 33) chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else chooser.getParcelableExtra(Intent.EXTRA_INTENT)
        assertNotNull("the chooser carries the send intent", i)
        return i!!
    }

    @Suppress("DEPRECATION")
    private fun streamOf(i: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM)
}
