package com.highsierralabs.photobench.testing

import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.highsierralabs.photobench.contracts.copyInto
import com.highsierralabs.photobench.contracts.shareIntent
import com.highsierralabs.photobench.contracts.toAffine
import com.highsierralabs.photobench.contracts.toMatrix
import com.highsierralabs.photobench.core.model.Affine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Self-test of the contracts' code: the matrix conversions and shareIntent. */
@RunWith(AndroidJUnit4::class)
class ContractsSmokeTest {
    @Test
    fun affineAndShareIntent() {
        val a = Affine(1.5, -0.25, 30.0, 0.75, 2.0, -12.5)
        val m = android.graphics.Matrix()
        a.copyInto(m)
        assertTrue("copyInto and back: ${m.toAffine()}", m.toAffine().approxEquals(a, 1e-6))
        assertTrue(a.toMatrix().toAffine().approxEquals(a, 1e-6))

        val uris = listOf(Uri.parse("content://media/external/images/media/1"), Uri.parse("content://media/external/images/media/2"))
        val chooser = shareIntent(uris, "image/jpeg")
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION")
        val inner = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND_MULTIPLE, inner.action)
        assertEquals("image/jpeg", inner.type)
        assertEquals(2, inner.clipData!!.itemCount)
        assertEquals(uris, (0 until 2).map { inner.clipData!!.getItemAt(it).uri })
        assertTrue("read grant", inner.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        @Suppress("DEPRECATION")
        assertEquals(uris, inner.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM))

        val one = shareIntent(uris.take(1), "image/png")
        @Suppress("DEPRECATION")
        val single = one.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, single.action)
        assertTrue(single.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
    }
}
