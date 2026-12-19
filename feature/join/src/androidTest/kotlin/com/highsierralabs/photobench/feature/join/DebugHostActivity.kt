package com.highsierralabs.photobench.feature.join

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.highsierralabs.photobench.contracts.LocalServices
import com.highsierralabs.photobench.contracts.PicturePicker
import com.highsierralabs.photobench.contracts.Services
import com.highsierralabs.photobench.core.model.History
import com.highsierralabs.photobench.core.model.IntSize
import com.highsierralabs.photobench.core.model.JoinDoc
import com.highsierralabs.photobench.core.model.Trim
import com.highsierralabs.photobench.imaging.ImagingFactory
import com.highsierralabs.photobench.imaging.ImagingParts
import com.highsierralabs.photobench.testing.FakeMarkPainter
import com.highsierralabs.photobench.testing.FakePicturePicker
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.PassThroughStripper
import com.highsierralabs.photobench.testing.TestPictures
import com.highsierralabs.photobench.testing.host.HostActivity
import com.highsierralabs.photobench.testing.host.HostExtras
import com.highsierralabs.photobench.ui.common.PhotoBenchTheme
import com.highsierralabs.photobench.ui.common.SystemPicturePicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What a device test reads from the host. */
object JoinHostProbe {
    @Volatile var vm: JoinViewModel? = null
    @Volatile var nextDoc: JoinDoc? = null
    @Volatile var picker: FakePicturePicker? = null

    /** The 12 MP JPEG for the large scene, made by the test before it starts the host. Kept by reset(). */
    @Volatile var largeFile: java.io.File? = null

    /**
     * Switches a case sets on the main thread (v1.3 review repairs, M14): [away] composes a placeholder instead of the join
     * screen while the view model stays (the editor in front of the join); [rtl] lays the screen out right to left;
     * [widthDp] narrows it; [fontScale] scales its text as the system font setting does.
     */
    var away by androidx.compose.runtime.mutableStateOf(false)
    var rtl by androidx.compose.runtime.mutableStateOf(false)
    var widthDp by androidx.compose.runtime.mutableStateOf<Float?>(null)
    var fontScale by androidx.compose.runtime.mutableStateOf<Float?>(null)

    fun reset() {
        vm = null
        nextDoc = null
        picker = null
        away = false
        rtl = false
        widthDp = null
        fontScale = null
    }
}

/** One ImagingParts per process (T04). */
internal object HostParts {
    private var parts: ImagingParts? = null
    fun get(context: Context): ImagingParts = synchronized(this) {
        parts ?: ImagingFactory.create(context.applicationContext, FakeMarkPainter, PassThroughStripper).also { parts = it }
    }
}

/** Shapes and colours of the generated pictures (unlike shapes on purpose). */
internal object HostPictures {
    val SIZES = listOf(
        IntSize(1200, 800), IntSize(600, 900), IntSize(800, 800), IntSize(1000, 500), IntSize(500, 1000),
        IntSize(900, 600), IntSize(700, 700), IntSize(1100, 700), IntSize(640, 960),
    )
    val COLOURS = listOf(
        TestPictures.RED, TestPictures.GREEN, TestPictures.BLUE, TestPictures.YELLOW,
        0xFF00FFFF.toInt(), 0xFFFF8000.toInt(), 0xFF8000FF.toInt(), 0xFF008080.toInt(), 0xFF804000.toInt(),
    )
    /** Queued in the fake picker (Add, then Replace, ...). */
    val EXTRA_COLOURS = listOf(0xFFFF00FF.toInt(), 0xFF00FF80.toInt(), 0xFF404040.toInt())

    fun uris(context: Context, scene: String, count: Int, kind: String): List<Uri> = when (scene) {
        "ruled" -> (0 until 2).map { i ->
            val b = TestPictures.ruledCard(600, 400, if (i == 0) TestPictures.MID_GREY else 0xFF4060A0.toInt(), RULE_COLOURS[i], RULE_PX, setOf("left", "top", "right", "bottom"))
            png(context, "ruled-$i.png", b)
        }
        "margins" -> marginCards(context)
        // Three phone-screenshot-sized cards (1080 x 2000), as in stranger report 2's column (v1.1 fixes, R1, R2).
        "tall" -> (0 until 3).map { i -> png(context, "tall-$i.png", tinted(TestPictures.card(1080, 2000), COLOURS[i])) }
        // A narrow card and three wide ones (review round 1, finding 5): in a row at fit on the phone the first is about 20 dp wide.
        "narrow" -> (0 until 4).map { i -> png(context, "narrow-$i.png", tinted(TestPictures.card(if (i == 0) 300 else 1800, 1000), COLOURS[i])) }
        // Two 1000 x 6000 JPEGs, white with a 2-px black line every 24 px (v1.2 review finding 13): in a row at fit on the
        // phone the loupe's scale is about 2.4 times the 1,536-px previews', so it asks for the sharper copy; the lines are
        // dark only in that copy (the previews average them to a light grey).
        "lines" -> {
            val f = java.io.File(context.cacheDir, "pbtest-host-lines-1000x6000.jpg")
            if (!f.exists()) {
                val b = lines(1000, 6000)
                f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                b.recycle()
            }
            (0 until 2).map { i -> FixtureUris.ofFile(context, "lines-$i.jpg", f, "image/jpeg").uri }
        }
        "large" -> {
            // A test makes the file first, on its own thread (it uses UiAutomation's shell); by hand the host makes it here.
            val f = JoinHostProbe.largeFile ?: java.io.File(context.cacheDir, "pbtest-host-large-4000x3000.jpg").also { out ->
                if (!out.exists()) {
                    val b = TestPictures.card(4000, 3000)
                    out.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                    b.recycle()
                }
            }
            (0 until 9).map { i -> FixtureUris.ofFile(context, "large-$i.jpg", f, "image/jpeg").uri }
        }
        else -> (0 until count.coerceIn(2, 9)).map { i ->
            val s = SIZES[i % SIZES.size]
            val b = if (kind == "colour") TestPictures.colourCard(s.width, s.height, COLOURS[i]) else tinted(TestPictures.card(s.width, s.height), COLOURS[i])
            png(context, "cell-$i.png", b)
        }
    }

    /** The ruled scene's band colours (left card, right card) and width. */
    val RULE_COLOURS = listOf(0xFFFF0000.toInt(), 0xFFFFFF00.toInt())
    const val RULE_PX = 40

    /** Three cards in a row: white margins on seam-facing edges (one noisy inside tolerance, one outside), one outer margin. */
    val MARGINS = listOf(
        Trim(left = 50, top = 0, right = 30, bottom = 0), // left card: an outer left margin (kept) and a right margin
        Trim(left = 24, top = 0, right = 36, bottom = 0), // middle: noisy margins inside the tolerance
        Trim(left = 20, top = 0, right = 0, bottom = 0), // right: a noisy margin outside the tolerance on its left
    )
    val MARGIN_NOISE = listOf(0, 6, 40)

    private fun marginCards(context: Context): List<Uri> = (0 until 3).map { i ->
        val content = TestPictures.colourCard(500, 400, COLOURS[i])
        val b = TestPictures.withMargins(content, MARGINS[i], 0xFFFFFFFF.toInt(), MARGIN_NOISE[i], seed = 7L + i)
        content.recycle()
        png(context, "margins-$i.png", b)
    }

    /** White, with a 2-px black vertical line every [LINE_STEP] px. */
    private fun lines(w: Int, h: Int): Bitmap {
        val row = IntArray(w) { if (it % LINE_STEP < 2) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (y in 0 until h) b.setPixels(row, 0, w, 0, y, w, 1)
        return b
    }

    const val LINE_STEP = 24

    /** The colour every region of the marked renderer is painted (finding 13): magenta, found on no test picture here. */
    const val MARKED_DETAIL: Int = 0xFFFF00FF.toInt()

    /**
     * The real imaging with every rendered region repainted [MARKED_DETAIL] (same size, frame, rectangle and scale), so a
     * case can tell the loupe's sharper copy from the screen's coarse one by colour (`pb.detail=marked`).
     */
    fun marked(imaging: com.highsierralabs.photobench.contracts.Imaging): com.highsierralabs.photobench.contracts.Imaging =
        object : com.highsierralabs.photobench.contracts.Imaging by imaging {
            override suspend fun renderRegion(
                doc: com.highsierralabs.photobench.core.model.EditDoc,
                frame: com.highsierralabs.photobench.contracts.ToolFrame,
                frameRect: com.highsierralabs.photobench.core.model.RectD,
                scale: Double,
            ): com.highsierralabs.photobench.contracts.RenderedRegion {
                val real = imaging.renderRegion(doc, frame, frameRect, scale)
                val b = Bitmap.createBitmap(real.size.width, real.size.height, Bitmap.Config.ARGB_8888)
                b.eraseColor(MARKED_DETAIL)
                val out = com.highsierralabs.photobench.contracts.RenderedRegion(b, real.frame, real.frameRect, real.scale)
                real.release()
                return out
            }
        }

    private fun tinted(card: Bitmap, colour: Int): Bitmap {
        // A test card with a coloured frame, so each picture is told apart at a glance.
        val c = android.graphics.Canvas(card)
        val p = android.graphics.Paint().apply { color = colour; style = android.graphics.Paint.Style.STROKE; strokeWidth = card.width * 0.04f }
        c.drawRect(0f, 0f, card.width.toFloat(), card.height.toFloat(), p)
        return card
    }

    fun png(context: Context, name: String, b: Bitmap): Uri {
        val u = FixtureUris.png(context, name, b).uri
        b.recycle()
        return u
    }
}

/**
 * T07's debug host: `node scripts/device.mjs host T07 --on phone3 [--extra pb.count=5] [--extra pb.kind=colour]
 * [--extra pb.scene=ruled|margins|large|tall|narrow|lines] [--extra pb.detail=marked] [--extra pb.picker=system] [--extra pb.theme=dark] [--extra pb.orientation=landscape]
 * [--extra pb.rtl=1] [--extra pb.width=320] [--extra pb.fontScale=1.3]`.
 * The join screen over generated pictures, with real Services from T04's factory and a FakePicturePicker queued with three more.
 */
class DebugHostActivity : HostActivity() {
    @Composable
    override fun Content(extras: HostExtras) {
        val context = LocalContext.current
        val parts = remember { HostParts.get(context) }
        var services by remember { mutableStateOf<Services?>(null) }
        var initial by remember { mutableStateOf<History<JoinDoc>?>(null) }
        var error by remember { mutableStateOf<String?>(null) }
        val scene = extras.string("pb.scene") ?: "cards"
        val count = extras.string("pb.count")?.toIntOrNull() ?: 4
        val kind = extras.string("pb.kind") ?: "card"
        // By hand (M14): --extra pb.rtl=1, pb.width=320, pb.fontScale=1.3 set the probe's switches once.
        remember {
            extras.string("pb.rtl")?.let { JoinHostProbe.rtl = it == "1" }
            extras.string("pb.width")?.toFloatOrNull()?.let { JoinHostProbe.widthDp = it }
            extras.string("pb.fontScale")?.toFloatOrNull()?.let { JoinHostProbe.fontScale = it }
            true
        }
        LaunchedEffect(Unit) {
            val session = parts.sessions.create()
            val (extra, uris) = withContext(Dispatchers.IO) {
                HostPictures.EXTRA_COLOURS.mapIndexed { i, c ->
                    listOf(HostPictures.png(context, "extra-$i.png", TestPictures.colourCard(700 + 100 * i, 500, c)))
                } to HostPictures.uris(context, scene, count, kind)
            }
            val picker: PicturePicker = if (extras.string("pb.picker") == "system") {
                SystemPicturePicker()
            } else {
                FakePicturePicker(extra).also { JoinHostProbe.picker = it }
            }
            val imaging = if (extras.string("pb.detail") == "marked") HostPictures.marked(parts.imaging) else parts.imaging
            val s = Services(imaging, parts.mediaSaver, parts.sessions, picker, session)
            val r = JoinStart.fromUris(parts.imaging, session, uris)
            val doc = r.doc
            if (doc == null) {
                error = "The pictures did not open: ${r.refused.size} refused"
            } else {
                services = s
                initial = History.of(doc)
            }
        }
        val theme = when (extras.theme) {
            "dark" -> true
            "light" -> false
            else -> androidx.compose.foundation.isSystemInDarkTheme()
        }
        PhotoBenchTheme(darkTheme = theme) {
            val s = services
            val h = initial
            if (s == null || h == null) {
                Box(Modifier.fillMaxSize().padding(48.dp)) { Text(error ?: "Making pictures...") }
                return@PhotoBenchTheme
            }
            CompositionLocalProvider(LocalServices provides s) {
                val vm: JoinViewModel = viewModel(factory = JoinViewModel.factory(s, h))
                JoinHostProbe.vm = vm
                if (JoinHostProbe.away) {
                    Box(Modifier.fillMaxSize().padding(48.dp)) { Text("Away from the join") }
                } else {
                val d = androidx.compose.ui.platform.LocalDensity.current
                val scale = JoinHostProbe.fontScale
                val dir = if (JoinHostProbe.rtl) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.platform.LocalLayoutDirection.current
                CompositionLocalProvider(
                    androidx.compose.ui.platform.LocalDensity provides if (scale != null) androidx.compose.ui.unit.Density(d.density, scale) else d,
                    androidx.compose.ui.platform.LocalLayoutDirection provides dir,
                ) {
                    val w = JoinHostProbe.widthDp
                    // The host's Recreate button sits in the top end corner: keep the screen's top bar below it.
                    val m = Modifier.padding(top = 48.dp).let { if (w != null) it.width(w.dp) else it }
                    JoinScreen(vm, onNext = { JoinHostProbe.nextDoc = it }, onBack = { finish() }, modifier = m)
                }
                }
            }
        }
    }
}
