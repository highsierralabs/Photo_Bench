package com.highsierralabs.photobench.testing.ui

import androidx.compose.runtime.Composable
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.Geometry
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.RectD
import com.highsierralabs.photobench.core.model.SourceRef
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.host.HostActivity
import com.highsierralabs.photobench.testing.host.HostExtras

/** What the host shows, for the device case (same process). */
object ToolHostProbe {
    @Volatile var state: ToolTestHostState? = null

    val SOURCE: SourceRef.File = SourceRef.File("t13/card.png", PictureFormat.PNG, IntSize(1200, 800), 1, null, "image/png")

    /** The card cropped to its middle 800 x 500, by hand, so the test tool has room to move the crop. */
    val INITIAL: EditDoc = EditDoc.unedited(SOURCE).let { d ->
        d.copy(geometry = Geometry(0, false, 0.0, RectD(200.0, 150.0, 1000.0, 650.0), cropAuto = false))
    }
}

/**
 * testing-ui's debug host: the stand-in ToolTestHost with TestCropTool over a generated 1200 x 800 card.
 * `node scripts/device.mjs host T13 --module testing-ui --on phone [--extra pb.theme=dark]`.
 */
class DebugHostActivity : HostActivity() {
    @Composable
    override fun Content(extras: HostExtras) {
        HostTheme(extras) {
            val state = rememberToolTestHostState {
                ToolTestHostState(ToolHostProbe.INITIAL, BitmapPreview(TestPictures.card(1200, 800)), BitmapImaging)
            }
            ToolHostProbe.state = state
            TestCropTool.historyProbe = { state.historySize }
            ToolTestHost(TestCropTool, state)
        }
    }
}
