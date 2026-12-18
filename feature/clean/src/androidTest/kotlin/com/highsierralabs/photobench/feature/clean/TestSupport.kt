package com.highsierralabs.photobench.feature.clean

import android.content.Context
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
