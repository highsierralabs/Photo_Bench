package com.highsierralabs.photobench.feature.blur

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.contracts.ToolHost
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.SourceRef
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

/** What the process-wide [BlurProbe] holds on to: the session reaches the editor's view model through its host. */
class BlurProbeTest {
    private class Host : ToolHost {
        private val doc = EditDoc.unedited(SourceRef.File("s/a.jpg", PictureFormat.JPEG, IntSize(400, 300), 1, null, "image/jpeg"))
        override val shown: EditDoc get() = doc
        override val committed: EditDoc get() = doc
        override val sourceSize = IntSize(400, 300)
        override val frame = ToolFrame.OUTPUT
        override val frameToScreen: Affine = Affine.IDENTITY
        override val sourceToScreen: Affine = Affine.IDENTITY
        override val viewportSize = IntSize(400, 300)
        override fun propose(doc: EditDoc) = Unit
        override fun commit(doc: EditDoc) = Unit
        override fun cancel() = Unit
    }

    private class NoNodes : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }

    /** The tool's session in a composition of its own, with no window. */
    private fun session(recomposer: Recomposer): Composition = Composition(NoNodes(), recomposer).apply {
        setContent { CompositionLocalProvider(LocalDensity provides Density(1f)) { BlurTool.rememberSession(Host()) } }
    }

    @Test
    fun theSessionIsLetGoWhenItLeavesTheComposition() {
        val recomposer = Recomposer(Dispatchers.Unconfined)
        try {
            val first = session(recomposer)
            assertNotNull("the device cases find the session here", BlurProbe.session)
            // A second editor opened before the first is gone: the first one's end does not take the second's away.
            val second = session(recomposer)
            val live = BlurProbe.session
            first.dispose()
            assertSame(live, BlurProbe.session)
            second.dispose()
            assertNull("the closed editor's session is still held", BlurProbe.session)
        } finally {
            recomposer.cancel()
        }
    }
}
