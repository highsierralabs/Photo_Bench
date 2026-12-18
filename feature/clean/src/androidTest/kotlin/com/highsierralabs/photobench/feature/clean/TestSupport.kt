package com.highsierralabs.photobench.feature.clean

import android.content.Context
import android.os.Looper
import com.highsierralabs.photobench.core.model.MetaListing
import com.highsierralabs.photobench.core.model.MetadataLister
import com.highsierralabs.photobench.core.model.PictureFormat
import com.highsierralabs.photobench.core.model.fixtures.FixedMetadataLister
import com.highsierralabs.photobench.core.model.fixtures.ViewerFile
import com.highsierralabs.photobench.core.model.fixtures.ViewerPlanted
import com.highsierralabs.photobench.testing.FixtureFormat
import java.io.InputStream
import java.security.MessageDigest
import com.highsierralabs.photobench.contracts.Services
import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.core.meta.FileStripper
import com.highsierralabs.photobench.imaging.ImagingFactory
import com.highsierralabs.photobench.imaging.ImagingParts
import com.highsierralabs.photobench.testing.FakePicturePicker
import com.highsierralabs.photobench.testing.FixtureUri
import com.highsierralabs.photobench.testing.FixtureUris
import com.highsierralabs.photobench.testing.Fixtures
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

/**
 * One ImagingParts per process (T04), bound to core/meta's FileStripper as the app binds it, so the HEIC copy's export is
 * stripped as in the app. The lossless clean is core/meta's own and does not go through it.
 */
internal object TestServices {
    @Volatile private var parts: ImagingParts? = null

    fun parts(context: Context): ImagingParts = parts ?: synchronized(this) {
        parts ?: ImagingFactory.create(context.applicationContext, com.highsierralabs.photobench.testing.FakeMarkPainter, FileStripper).also { parts = it }
    }

    fun services(context: Context, session: SessionId): Services {
        val p = parts(context)
        return Services(p.imaging, p.mediaSaver, p.sessions, FakePicturePicker(emptyList()), session)
    }

    fun newSession(context: Context): SessionId = runBlocking { parts(context).sessions.create() }
}

/** The fixture sets the host and the device cases use (names start pbtest_). */
internal object CleanFixtures {
    class Input(val name: String, val bytes: ByteArray, val mime: String)

    fun ultra() = Input("ultra_hdr.jpg", Fixtures.ultraHdrLikeJpeg(), "image/jpeg")
    fun ultraSideways() = Input("ultra_hdr_sideways.jpg", Fixtures.ultraHdrLikeJpeg(orientation = 6), "image/jpeg")
    fun png() = Input("everything.png", Fixtures.pngWithEverything(), "image/png")
    fun webp() = Input("everything.webp", Fixtures.webpWithEverything(), "image/webp")
    fun plain() = Input("plain.jpg", Fixtures.plainJpeg(), "image/jpeg")
    fun truncated() = Input("truncated.jpg", Fixtures.truncatedJpeg(), "image/jpeg")
    fun gif() = Input("animation.gif", Fixtures.gif(), "image/gif")
    fun heic(): Input? = Fixtures.heic()?.let { Input("IMG_0001.heic", it, "image/heic") }

    fun mixed() = listOf(ultra(), ultraSideways(), png(), webp())
    fun bad() = listOfNotNull(heic(), truncated(), gif(), plain())
    fun six() = listOfNotNull(ultra(), ultraSideways(), png(), webp(), heic() ?: plain(), truncated())

    fun serve(context: Context, inputs: List<Input>): List<FixtureUri> = inputs.map { FixtureUris.of(context, it.name, it.bytes, it.mime) }

    /** (OUT-8) The viewer fixtures: fabricated values in every group (ViewerPlanted). */
    fun viewerJpeg() = Input("viewer.jpg", ViewerListers.file(FixtureFormat.JPEG).bytes, "image/jpeg")
    fun viewerPng() = Input("viewer.png", ViewerListers.file(FixtureFormat.PNG).bytes, "image/png")
    fun viewerWebp() = Input("viewer.webp", ViewerListers.file(FixtureFormat.WEBP).bytes, "image/webp")

    fun viewerSet() = listOfNotNull(viewerJpeg(), viewerPng(), viewerWebp(), heic())
}

/**
 * (OUT-8) Fake listers over `Fixtures.viewer`: [planted] answers each format with exactly the fixture's planted values
 * (ViewerPlanted.listing), as T02's real lister will once it lands. One fixture per format and process.
 */
internal object ViewerListers {
    private val files = HashMap<FixtureFormat, ViewerFile>()

    @Synchronized
    fun file(format: FixtureFormat): ViewerFile = files.getOrPut(format) { Fixtures.viewer(format) }

    fun fileOf(format: PictureFormat): ViewerFile? = when (format) {
        PictureFormat.JPEG -> file(FixtureFormat.JPEG)
        PictureFormat.PNG -> file(FixtureFormat.PNG)
        PictureFormat.WEBP -> file(FixtureFormat.WEBP)
        else -> null
    }

    fun planted(): FixedMetadataLister = FixedMetadataLister { f -> fileOf(f)?.let { ViewerPlanted.listing(it) } ?: MetaListing.empty(f) }
}

/**
 * Wraps a lister and records, per call, the SHA-256 of every byte its opener gave and whether it ran on the main thread
 * (the viewer must read the session copy off the main thread). Records no value.
 */
internal class RecordingLister(private val inner: MetadataLister) : MetadataLister {
    class Call(val format: PictureFormat, val sha256: String, val onMain: Boolean)

    private val list = java.util.Collections.synchronizedList(ArrayList<Call>())
    val calls: List<Call> get() = synchronized(list) { list.toList() }

    override fun list(open: () -> InputStream, format: PictureFormat): MetaListing {
        val bytes = open().use { it.readBytes() }
        val sha = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        list += Call(format, sha, Looper.myLooper() == Looper.getMainLooper())
        return inner.list(open, format)
    }
}

/**
 * Debug host only (`pb.bare=n`): the first n pictures arrive with bare numbers for names, as the Photo Picker gives them
 * ("277.jpg"), so the list's "Picture N" can be looked at. For looking only: a clean would save rows without the test
 * prefix, so the host is not cleaned with it.
 */
internal class BareNames(private val inner: CleanEngine, private val n: Int) : CleanEngine by inner {
    private var seen = 0

    override suspend fun prepare(input: CleanInput): ItemInfo {
        val info = inner.prepare(input)
        if (seen++ >= n) return info
        val bare = "${277 + seen - 1}.jpg"
        return info.copy(name = bare, ref = info.ref?.copy(displayName = bare))
    }
}

/** Slows each clean so the "Cleaning" state can be seen (debug host only). */
internal class SlowEngine(private val inner: CleanEngine, private val ms: Long) : CleanEngine by inner {
    override suspend fun clean(info: ItemInfo, jpegCopy: Boolean, onProgress: (Float) -> Unit): CleanOutcome {
        val steps = 20
        for (i in 0 until steps) {
            onProgress(i / (2f * steps))
            delay(ms / steps)
        }
        return inner.clean(info, jpegCopy) { onProgress(0.5f + it / 2f) }
    }
}
