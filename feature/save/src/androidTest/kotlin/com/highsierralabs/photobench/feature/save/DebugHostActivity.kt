package com.highsierralabs.photobench.feature.save

import android.content.Context
import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.highsierralabs.photobench.contracts.EncodedFile
import com.highsierralabs.photobench.contracts.LocalServices
import com.highsierralabs.photobench.contracts.MediaSaver
import com.highsierralabs.photobench.contracts.OpenResult
import com.highsierralabs.photobench.contracts.OutputFormat
import com.highsierralabs.photobench.contracts.Preview
import com.highsierralabs.photobench.contracts.SaveException
import com.highsierralabs.photobench.contracts.SavedPicture
import com.highsierralabs.photobench.contracts.Services
import com.highsierralabs.photobench.contracts.ToolFrame
import com.highsierralabs.photobench.core.model.Affine
import com.highsierralabs.photobench.core.model.EditDoc
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.imaging.ImagingFactory
import com.highsierralabs.photobench.imaging.ImagingParts
import com.highsierralabs.photobench.testing.FakeMarkPainter
import com.highsierralabs.photobench.testing.FakePicturePicker
import com.highsierralabs.photobench.testing.FixtureFormat
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.Fixtures
import com.highsierralabs.photobench.testing.PassThroughStripper
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.host.HostActivity
import com.highsierralabs.photobench.testing.host.HostExtras
import com.highsierralabs.photobench.testing.ui.HostTheme
import com.highsierralabs.photobench.ui.common.BenchScaffold
import com.highsierralabs.photobench.ui.common.ToolPlacement
import kotlin.math.min

/**
 * T08's debug host (`node scripts/device.mjs host T08 --on phone4 --extra key=value ...`); the device cases run in it too.
 * A generated picture in BenchScaffold's picture slot, the SavePanel in its controls slot, real Services from ImagingFactory
 * with FakeMarkPainter and PassThroughStripper and a session the host creates.
 *
 * Extras: `pb.picture` = card (4,000 x 3,000 test card, the default) | small (600 x 400 card) | noise (3,000 x 2,000 soft
 * noise, for sizes) | cap (the 4,000 x 3,000 card at scale 2.4, over the pixel cap); `pb.format` = jpeg | png,
 * `pb.targetOn` = true | false, `pb.target` = bytes, `pb.quality` = n: written into the remembered choice before the panel
 * opens (`pb.reset=true` clears it first; the panel opens with "Limit file size" off whatever is remembered, S-1, so
 * `pb.targetOn` only sets the stored flag and the device cases turn the switch on by hand); `pb.fail=save`: the saver throws; `pb.slowSearchMs=n`: each search step waits n ms (to look at Estimating); `pb.sheet=modal`: in portrait the panel
 * opens in a modal bottom sheet at 60% of the screen height, as the app's phone sheet does; `pb.theme`, `pb.orientation` (the base).
 * When the panel is closed a button opens it again. Logs `PB_SAVE saved <name> <bytes>` for each saved file.
 */
class DebugHostActivity : HostActivity() {
    @Composable
    override fun Content(extras: HostExtras) {
        val context = LocalContext.current
        var services by remember { mutableStateOf<Services?>(null) }
        var doc by remember { mutableStateOf<EditDoc?>(null) }
        var preview by remember { mutableStateOf<Preview?>(null) }
        var open by rememberSaveable { mutableStateOf(true) }
        var applied by rememberSaveable { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            // Once per host, not again after a recreate (a remembered choice must survive it).
            if (!applied) {
                applySettings(context, extras)
                applied = true
            }
            val parts = parts(context)
            val session = parts.sessions.create()
            val saver = if (extras.string("pb.fail") == "save") FailingSaver else parts.mediaSaver
            val slow = extras.string("pb.slowSearchMs")?.toLongOrNull()
            val imaging = if (slow != null) SlowSearch(parts.imaging, slow) else parts.imaging
            services = Services(imaging, saver, parts.sessions, FakePicturePicker(emptyList()), session)
            val d = openDoc(context, parts, session, extras.string("pb.picture") ?: "card")
            preview = parts.imaging.loadPreview(d.source, 1024)
            doc = d
            SaveHost.doc = d
        }
        DisposableEffect(Unit) { onDispose { preview?.release() } }
        HostTheme(extras) {
            val s = services
            val d = doc
            val p = preview
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val density = LocalDensity.current
                val insets = WindowInsets.safeDrawing
                val usable = maxHeight - with(density) { (insets.getTop(density) + insets.getBottom(density)).toDp() } - TOP_BAR
                val under = maxHeight * 0.45f
                val sheetHeight = (androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.6f).dp
                BenchScaffold(
                    topBar = {
                        Text("T08 save host", style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.fillMaxWidth().heightIn(min = TOP_BAR).padding(horizontal = 12.dp, vertical = 8.dp))
                    },
                    picture = {
                        if (s != null && d != null && p != null) Painted(s, d, p)
                    },
                    controls = { placement ->
                        if (s != null && d != null) {
                            CompositionLocalProvider(LocalServices provides s) {
                                if (open && extras.string("pb.sheet") == "modal" && placement == ToolPlacement.UNDER) {
                                    AppLikeSheet(d, onClose = { open = false }, height = sheetHeight)
                                } else if (open) {
                                    val max = if (placement == ToolPlacement.UNDER) under else usable
                                    SavePanel(
                                        doc = d,
                                        onSaved = { pic ->
                                            SaveHost.saved += pic
                                            Log.i(TAG, "saved ${pic.displayName} ${pic.bytes}")
                                        },
                                        onClose = { open = false },
                                        modifier = (if (placement == ToolPlacement.UNDER) Modifier.heightIn(max = max) else Modifier.height(max)).align(Alignment.CenterHorizontally),
                                    )
                                } else {
                                    Button(onClick = { open = true }, modifier = Modifier.padding(16.dp).testTag(OPEN_TAG)) { Text("Open the save panel") }
                                }
                            }
                        }
                    },
                )
            }
        }
    }

    /**
     * `pb.sheet=modal` (portrait): the panel as the app shows it on a phone (T10's `SaveSheet`, AppRoot.kt): a modal
     * bottom sheet, expanded, with the panel at an exact 60% of the screen height. For looking only.
     */
    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    @Composable
    private fun AppLikeSheet(doc: EditDoc, onClose: () -> Unit, height: androidx.compose.ui.unit.Dp) {
        val state = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        androidx.compose.material3.ModalBottomSheet(onDismissRequest = onClose, sheetState = state) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                SavePanel(doc, onSaved = { pic -> SaveHost.saved += pic }, onClose = onClose, modifier = Modifier.height(height))
            }
        }
    }

    @Composable
    private fun Painted(s: Services, doc: EditDoc, preview: Preview) {
        Box(Modifier.fillMaxSize().padding(8.dp)) {
            Canvas(Modifier.fillMaxSize()) {
                val f: IntSize = doc.outputPixelSize()
                val k = min(size.width / f.width, size.height / f.height).toDouble()
                val frameToCanvas = Affine.scale(k) then Affine.translate((size.width - f.width * k) / 2, (size.height - f.height * k) / 2)
                drawIntoCanvas { s.imaging.paint(it.nativeCanvas, doc, preview, ToolFrame.OUTPUT, frameToCanvas) }
            }
        }
    }

    companion object {
        const val TAG: String = "PB_SAVE"
        const val OPEN_TAG: String = "pb.saveHost.open"
        private val TOP_BAR = 40.dp

        @Volatile private var partsOnce: ImagingParts? = null

        /** One ImagingParts per process (T04). */
        fun parts(context: Context): ImagingParts = synchronized(this) {
            partsOnce ?: ImagingFactory.create(context, FakeMarkPainter, PassThroughStripper).also { partsOnce = it }
        }

        private fun applySettings(context: Context, extras: HostExtras) {
            val store = PrefsSaveSettingsStore(context)
            if (extras.string("pb.reset") == "true") {
                context.getSharedPreferences(PrefsSaveSettingsStore.FILE, Context.MODE_PRIVATE).edit().clear().commit()
            }
            val format = extras.string("pb.format")
            val targetOn = extras.string("pb.targetOn")
            val target = extras.string("pb.target")?.toLongOrNull()
            val quality = extras.string("pb.quality")?.toIntOrNull()
            if (format == null && targetOn == null && target == null && quality == null) return
            val s = store.read()
            store.write(
                s.copy(
                    format = when (format) { "png" -> OutputFormat.PNG; "jpeg" -> OutputFormat.JPEG; else -> s.format },
                    targetOn = targetOn?.toBoolean() ?: s.targetOn,
                    targetBytes = target ?: s.targetBytes,
                    quality = quality ?: s.quality,
                ),
            )
        }

        /** The host's pictures, opened through Imaging.open from fixture URIs (names start with pbtest_). */
        suspend fun openDoc(context: Context, parts: ImagingParts, session: com.highsierralabs.photobench.contracts.SessionId, picture: String): EditDoc {
            val (name, bytes, mime) = when (picture) {
                "small" -> Triple("small.png", Fixtures.encode(TestPictures.card(600, 400), FixtureFormat.PNG), "image/png")
                "noise" -> Triple("noise.png", Fixtures.encode(SoftNoise.make(NOISE.width, NOISE.height), FixtureFormat.PNG), "image/png")
                "whitenoise" -> Triple("whitenoise.jpg", Fixtures.encode(TestPictures.noise(NOISE.width, NOISE.height), FixtureFormat.JPEG, 95), "image/jpeg")
                else -> Triple("card.png", Fixtures.encode(TestPictures.card(4000, 3000), FixtureFormat.PNG), "image/png")
            }
            val fx = FixtureUris.of(context, name, bytes, mime)
            val r = parts.imaging.open(fx.uri, session)
            check(r is OpenResult.Opened) { "the host picture did not open: $r" }
            val d = EditDoc.unedited(r.ref)
            return if (picture == "cap") d.copy(scaleX = 2.4, scaleY = 2.4) else d
        }

        val NOISE: IntSize = IntSize(3000, 2000)
    }
}

/** What the device cases read from the host. */
object SaveHost {
    @Volatile var doc: EditDoc? = null
    val saved: MutableList<SavedPicture> = java.util.Collections.synchronizedList(ArrayList())
}

/** pb.fail=save: every save throws, so the Failed state can be seen. */
private object FailingSaver : MediaSaver {
    override suspend fun save(file: EncodedFile, displayName: String): SavedPicture =
        throw SaveException("The picture could not be written to Pictures/Photo Bench (a test failure).")

    override suspend fun saveStream(displayName: String, mimeType: String, size: IntSize?, write: suspend (java.io.OutputStream) -> Unit): SavedPicture =
        throw SaveException("test failure")
}

/** pb.slowSearchMs=n: each search step waits n ms after it is reported, so the Estimating state can be looked at. */
private class SlowSearch(private val inner: com.highsierralabs.photobench.contracts.Imaging, private val ms: Long) :
    com.highsierralabs.photobench.contracts.Imaging by inner {
    override suspend fun export(
        doc: EditDoc,
        request: com.highsierralabs.photobench.contracts.ExportRequest,
        onProgress: (com.highsierralabs.photobench.contracts.ExportProgress) -> Unit,
    ): com.highsierralabs.photobench.contracts.ExportResult =
        inner.export(doc, request) { p ->
            onProgress(p)
            if (p.phase == com.highsierralabs.photobench.contracts.ExportPhase.SEARCHING) Thread.sleep(ms)
        }
}
