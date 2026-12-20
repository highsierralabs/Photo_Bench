package com.highsierralabs.photobench.feature.gallery

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.highsierralabs.photobench.testing.DeviceShell
import com.highsierralabs.photobench.testing.FixtureFormat
import com.highsierralabs.photobench.testing.Fixtures
import com.highsierralabs.photobench.testing.TestPictures
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

/**
 * Device support for T14's cases. Every folder a case seeds is `Pictures/pbtest_gal_<tag>_<unique>/`, written through
 * MediaStore as this test package's own rows (the shell adds what MediaStore will not take, a text file, and sets modified
 * times), and deleted with its rows by [SeededFolder.delete]. [GalleryDevice.reset] releases every persisted grant this
 * package holds and forgets the stored folder.
 */
internal object GalleryDevice {
    val inst get() = InstrumentationRegistry.getInstrumentation()
    val context: Context get() = inst.targetContext
    val device: UiDevice get() = UiDevice.getInstance(inst)
    const val PREFIX = "pbtest_gal_"

    /** No grant, no stored folder, nothing in memory. */
    fun reset() {
        val cr = context.contentResolver
        // Read and write each on their own: a planted read-and-write grant must not survive a read-only release.
        for (p in cr.persistedUriPermissions) {
            runCatching { cr.releasePersistableUriPermission(p.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            runCatching { cr.releasePersistableUriPermission(p.uri, Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
        }
        context.getSharedPreferences(PrefsFolderStore.FILE, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(PrefsViewStore.FILE, Context.MODE_PRIVATE).edit().clear().commit()
        clearMemory()
        HostCalls.clear()
    }

    /** What a new process would not have: the listing and thumbnail caches and the probe. */
    fun clearMemory() {
        GalleryMemory.listings.clear()
        GalleryImages.thumbs.clear()
        GalleryMemory.aspects.clear()
        GalleryProbe.reset()
    }

    /** 1.4.1: the grid's stored level (a tile width in dp), as a new view model reads it; null forgets it. */
    fun storeTileDp(dp: Int?) {
        val prefs = context.getSharedPreferences(PrefsViewStore.FILE, Context.MODE_PRIVATE)
        if (dp == null) prefs.edit().clear().commit() else prefs.edit().putInt(PrefsViewStore.KEY, dp).commit()
    }

    /** Everything in a private preferences file, as text (the cases check what each file holds). */
    fun prefsContent(file: String): Map<String, Any?> = context.getSharedPreferences(file, Context.MODE_PRIVATE).all.toSortedMap()

    /** Folders left by a run that died: this package's rows under them, then the folders themselves. */
    fun removeStale() {
        val cr = context.contentResolver
        runCatching {
            cr.delete(MediaStore.Files.getContentUri("external"), "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?", arrayOf("Pictures/$PREFIX%"))
        }
        val names = DeviceShell.run("ls /sdcard/Pictures").lines().map { it.trim() }.filter { it.startsWith(PREFIX) }
        for (n in names) DeviceShell.run("rm -r /sdcard/Pictures/$n")
    }

    /** The persisted grants that are read-only (review 13 C1: a read and write grant does not count). */
    fun persistedReadTrees(): List<String> =
        context.contentResolver.persistedUriPermissions.filter { it.isReadPermission && !it.isWritePermission }.map { it.uri.toString() }

    /** Every persisted grant this package holds, of any kind (a write-only grant left on an old folder shows here). */
    fun persistedAnyTrees(): List<String> = context.contentResolver.persistedUriPermissions.map { it.uri.toString() }

    fun storedTree(): String? = PrefsFolderStore(context).read()

    /**
     * Drives the system folder picker that is on screen: "Use this folder" (Android 16) or "Allow access to ..." (Android
     * 10), then "Allow". The picker must already show the folder to choose.
     */
    fun drivePicker(expectFolder: String? = null) {
        val d = device
        // A big folder takes the picker a while to open; its name shows once it is the folder on screen.
        if (expectFolder != null) d.wait(Until.hasObject(By.text(Pattern.compile(".*" + Pattern.quote(expectFolder) + ".*"))), 30_000)
        val use = d.wait(Until.findObject(By.text(Pattern.compile("(?i)(use this folder|allow access.*)"))), 20_000)
            ?: error("the folder picker's button did not appear (package ${d.currentPackageName})")
        use.click()
        val allow = d.wait(Until.findObject(By.text(Pattern.compile("(?i)allow"))), 10_000)
            ?: error("the picker's Allow dialog did not appear")
        allow.click()
        d.wait(Until.gone(By.text(Pattern.compile("(?i)allow"))), 10_000)
    }

    /** The picker's package while it is up (for the report). */
    fun pickerPackage(): String = device.currentPackageName ?: "?"

    /**
     * The grant the gallery needs, without the gallery: a bare activity opens the picker at folder, the picker is driven,
     * the grant is persisted and the tree stored, as the gallery does. Returns the tree URI.
     */
    fun grantByPicker(folder: SeededFolder): String {
        val latch = CountDownLatch(1)
        var picked: Uri? = null
        val scenario = ActivityScenario.launch(ComponentActivity::class.java)
        try {
            scenario.onActivity { a ->
                a.activityResultRegistry.register("pb.gallery.test", ActivityResultContracts.OpenDocumentTree()) { picked = it; latch.countDown() }
                    .launch(folder.documentUri)
            }
            drivePicker(folder.name)
            check(latch.await(20, TimeUnit.SECONDS)) { "no picker result" }
            val tree = picked ?: error("the picker returned nothing")
            val id = DocumentsContract.getTreeDocumentId(tree)
            check(id.endsWith(folder.relative)) { "the picker chose another folder: $id" }
            context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            PrefsFolderStore(context).write(tree.toString())
            return tree.toString()
        } finally {
            scenario.close()
        }
    }

    /** Every file under the package's own storage whose first bytes are a picture's (GL-7: no thumbnail on disk). */
    fun imageFilesInAppStorage(): List<String> {
        val roots = listOfNotNull(context.dataDir, context.getExternalFilesDir(null)?.parentFile, context.externalCacheDir)
        val out = ArrayList<String>()
        for (root in roots) root.walkTopDown().filter { it.isFile }.forEach { f ->
            if (looksLikeImage(f)) out += root.name + "/" + f.relativeTo(root).path
        }
        return out.distinct()
    }

    private fun looksLikeImage(f: File): Boolean {
        val head = ByteArray(16)
        val n = runCatching { f.inputStream().use { it.read(head) } }.getOrDefault(0)
        if (n < 4) return false
        fun at(i: Int) = head[i].toInt() and 0xFF
        val jpeg = at(0) == 0xFF && at(1) == 0xD8 && at(2) == 0xFF
        val png = at(0) == 0x89 && at(1) == 0x50 && at(2) == 0x4E && at(3) == 0x47
        val riff = n >= 12 && String(head, 0, 4, Charsets.US_ASCII) == "RIFF" && String(head, 8, 4, Charsets.US_ASCII) == "WEBP"
        val heif = n >= 12 && String(head, 4, 4, Charsets.US_ASCII) == "ftyp"
        val gif = String(head, 0, 3, Charsets.US_ASCII) == "GIF"
        val bmp = String(head, 0, 2, Charsets.US_ASCII) == "BM"
        return jpeg || png || riff || heif || gif || bmp
    }

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** A distinct, readable generated picture: a colour field with a number in it. */
    fun numbered(n: Int, width: Int = 480, height: Int = 360): Bitmap {
        val b = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val hue = (n * 47) % 360
        c.drawColor(Color.HSVToColor(floatArrayOf(hue.toFloat(), 0.55f, 0.85f)))
        val p = Paint().apply { color = Color.WHITE; textSize = height * 0.45f; isAntiAlias = true; textAlign = Paint.Align.CENTER }
        c.drawText(n.toString(), width / 2f, height * 0.65f, p)
        return b
    }

    fun jpeg(b: Bitmap): ByteArray = Fixtures.encode(b, FixtureFormat.JPEG, 90).also { b.recycle() }
}

/** One file a case seeded: its display name, its subfolder below the seeded folder ("" for the folder itself). */
internal class SeededFile(val displayName: String, val sub: String, val mediaUri: Uri?, val sha: String)

/**
 * A folder a case seeds under Pictures/ and deletes. Names start with Limits.TEST_NAME_PREFIX ("pbtest_"), so a file's
 * display name is "pbtest_" + the name given.
 */
internal class SeededFolder(tag: String, exactName: String? = null) {
    val name: String = exactName ?: (GalleryDevice.PREFIX + tag + "_" + java.lang.Long.toString(System.currentTimeMillis() % 2_000_000_000L, 36))

    companion object {
        /** A folder an earlier phase seeded (only its name and its files' names are known). */
        fun existing(name: String, fileNames: List<String>): SeededFolder = SeededFolder("", name).also { f ->
            for (n in fileNames) f.files += SeededFile("pbtest_$n", "", null, "")
        }
    }
    val relative: String = "Pictures/$name"
    val shellPath: String = "/sdcard/Pictures/$name"
    val documentUri: Uri = DocumentsContract.buildDocumentUri(AndroidGallerySource.EXTERNAL_STORAGE, "primary:$relative")
    val files = ArrayList<SeededFile>()
    private val cr get() = GalleryDevice.context.contentResolver

    /** The document id a tree child of this folder has (ExternalStorageProvider: "primary:<path>"). */
    fun documentId(displayName: String, sub: String = ""): String = "primary:$relative/" + (if (sub.isEmpty()) "" else "$sub/") + displayName

    /** A picture through MediaStore (no pending row: fast enough for 2,000). Returns its display name. */
    fun add(fileName: String, bytes: ByteArray, mime: String, sub: String = ""): String {
        val display = "pbtest_$fileName"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, display)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$relative/" + (if (sub.isEmpty()) "" else "$sub/"))
        }
        val uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: error("MediaStore refused $display")
        cr.openOutputStream(uri)!!.use { it.write(bytes) }
        files += SeededFile(display, sub, uri, GalleryDevice.sha256(bytes))
        return display
    }

    /** A file MediaStore will not take under Pictures/ (a text file): written by the shell. API 31+. */
    fun addByShell(fileName: String, bytes: ByteArray, sub: String = ""): String {
        val display = "pbtest_$fileName"
        val tmp = File(GalleryDevice.context.cacheDir, "pbtest-xfer.bin")
        tmp.writeBytes(bytes)
        try {
            DeviceShell.writeFile(shellPath + (if (sub.isEmpty()) "" else "/$sub") + "/$display", tmp)
        } finally {
            tmp.delete()
        }
        files += SeededFile(display, sub, null, GalleryDevice.sha256(bytes))
        return display
    }

    /** Sets a file's modified time by the shell (toybox touch -t [[CC]YY]MMDDhhmm[.ss]). */
    fun touch(displayName: String, stamp: String, sub: String = "") {
        DeviceShell.run("touch -m -t $stamp ${pathOf(displayName, sub)}")
    }

    fun pathOf(displayName: String, sub: String = ""): String = shellPath + (if (sub.isEmpty()) "" else "/$sub") + "/$displayName"

    /** GL-6: each file's SHA-256 (read by the shell) and its modified time with nanoseconds. */
    fun fingerprint(): Map<String, String> = files.associate { f ->
        val path = pathOf(f.displayName, f.sub)
        val stat = DeviceShell.run("stat -c %y $path").trim()
        val tmp = File(GalleryDevice.context.cacheDir, "pbtest-fp.bin")
        DeviceShell.copyFile(path, tmp)
        val sha = GalleryDevice.sha256(tmp.readBytes())
        tmp.delete()
        (if (f.sub.isEmpty()) "" else f.sub + "/") + f.displayName to "$sha $stat"
    }

    /** The bytes each file was seeded with, as a fingerprint's sha part. */
    fun seededShas(): Map<String, String> = files.associate { (if (it.sub.isEmpty()) "" else it.sub + "/") + it.displayName to it.sha }

    fun delete() {
        runCatching { cr.delete(MediaStore.Files.getContentUri("external"), "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?", arrayOf("$relative/%")) }
        DeviceShell.run("rm -r $shellPath")
    }

    fun existsOnDevice(): Boolean = DeviceShell.run("ls -d $shellPath").trim() == shellPath
}

/** The debug host's look folder (`pb.seed=1`): generated pictures only. Kept until the next device run removes it. */
internal object LookFolder {
    const val NAME = "pbtest_gal_look"
    private const val REL = "Pictures/$NAME/"

    fun seedIfAbsent(context: Context) {
        val cr = context.contentResolver
        val have = cr.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.MediaColumns._ID), "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?", arrayOf("$REL%"), null)?.use { it.count } ?: 0
        if (have > 0) return
        fun put(name: String, bytes: ByteArray, mime: String, sub: String = "") {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "pbtest_$name")
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, REL + (if (sub.isEmpty()) "" else "$sub/"))
            }
            val uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return
            cr.openOutputStream(uri)?.use { it.write(bytes) }
        }
        for (i in 1..24) put("photo_%02d.jpg".format(i), GalleryDevice.jpeg(GalleryDevice.numbered(i, if (i % 3 == 0) 360 else 480, if (i % 3 == 0) 480 else 360)), "image/jpeg")
        put("card_sideways.jpg", Fixtures.orientedJpeg(6, 600, 400), "image/jpeg")
        put("card.png", Fixtures.encode(TestPictures.card(600, 400), FixtureFormat.PNG), "image/png")
        put("card.webp", Fixtures.encode(TestPictures.card(400, 600), FixtureFormat.WEBP), "image/webp")
        if (Build.VERSION.SDK_INT >= 30) Fixtures.heic()?.let { put("camera.heic", it, "image/heic") }
        put("animation.gif", Fixtures.gif(), "image/gif")
        for (i in 1..5) put("trip_%02d.jpg".format(i), GalleryDevice.jpeg(GalleryDevice.numbered(100 + i)), "image/jpeg", "Trip")
        for (i in 1..3) put("shot_%02d.png".format(i), Fixtures.encode(GalleryDevice.numbered(200 + i, 360, 720), FixtureFormat.PNG), "image/png", "Screenshots")
    }
}
