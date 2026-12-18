package com.highsierralabs.photobench

import android.app.Activity
import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.Vec2
import com.highsierralabs.photobench.testing.FixtureFormat
import com.highsierralabs.photobench.testing.Fixtures
import com.highsierralabs.photobench.testing.InputInjector
import com.highsierralabs.photobench.testing.MediaStoreFixtures
import com.highsierralabs.photobench.testing.PixelProbe
import com.highsierralabs.photobench.testing.Screen
import com.highsierralabs.photobench.testing.TestPictures
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue

/** Shared by T10's end-to-end device cases: the installed app driven by real intents and UI Automator. */
object E2E {
    val instr get() = InstrumentationRegistry.getInstrumentation()
    val ctx: Context get() = instr.targetContext
    val device: UiDevice get() = UiDevice.getInstance(instr)
    const val PKG = "com.highsierralabs.photobench"
    const val MAIN = "$PKG.MainActivity"
    const val ALIAS = "$PKG.RemoveMetadataAlias"

    /** The viewport's backdrop (ui/common), light and dark. */
    const val BACKDROP_LIGHT: Int = 0xFFE4E4E4.toInt()
    const val BACKDROP_DARK: Int = 0xFF0C0C0C.toInt()

    fun settle(ms: Long = 500) {
        instr.waitForIdleSync()
        SystemClock.sleep(ms)
    }

    /** A published MediaStore row owned by the app (the test runs in its process), named pbtest_<name>. */
    fun insert(name: String, bytes: ByteArray, mime: String): Uri = MediaStoreFixtures.insert(ctx, bytes, name, mime)

    fun card(name: String, colour: Int, w: Int = 600, h: Int = 400): Uri =
        insert("$name.png", Fixtures.encode(TestPictures.colourCard(w, h, colour), FixtureFormat.PNG), "image/png")

    fun share(uris: List<Uri>, alias: Boolean = false, mime: String = "image/*"): Intent {
        val i = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        i.type = mime
        i.component = ComponentName(PKG, if (alias) ALIAS else MAIN)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return i
    }

    fun home(): Intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(ComponentName(PKG, MAIN))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)

    /** Starts the intent and returns the resumed MainActivity. */
    fun start(intent: Intent): MainActivity {
        ctx.startActivity(intent)
        val until = SystemClock.uptimeMillis() + 20_000
        while (SystemClock.uptimeMillis() < until) {
            resumed()?.let { settle(300); return it }
            SystemClock.sleep(100)
        }
        throw AssertionError("MainActivity did not start")
    }

    fun resumed(): MainActivity? = onMain { resumedHere() }

    /** On the main thread. */
    private fun resumedHere(): MainActivity? =
        ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).filterIsInstance<MainActivity>().firstOrNull()

    fun <T> onMain(f: () -> T): T {
        var r: Result<T>? = null
        instr.runOnMainSync { r = runCatching(f) }
        return r!!.getOrThrow()
    }

    fun app(): AppViewModel = onMain { (resumedHere() ?: throw AssertionError("no resumed MainActivity")).appModel }

    fun top(): Route? = onMain { resumedHere()?.appModel?.stack?.lastOrNull()?.route }

    fun waitForRoute(route: Route, timeoutMs: Long = 30_000) {
        val until = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < until) {
            if (top() == route && onMain { resumedHere()?.appModel?.busy } == null) {
                settle(600)
                return
            }
            SystemClock.sleep(150)
        }
        throw AssertionError("the screen did not become $route (it is ${top()})")
    }

    fun find(tag: String, timeoutMs: Long = 5000): UiObject2 {
        val o = device.wait(Until.findObject(By.res(tag)), timeoutMs)
        assertNotNull("nothing tagged $tag on the screen", o)
        return o!!
    }

    fun has(tag: String, timeoutMs: Long = 1500): Boolean = device.wait(Until.hasObject(By.res(tag)), timeoutMs) == true

    /** A tap with a real down and up at the element's centre. */
    fun tap(tag: String) {
        val b = find(tag).visibleBounds
        tapAt(Vec2(b.exactCenterX().toDouble(), b.exactCenterY().toDouble()))
    }

    fun tapAt(p: Vec2) {
        InputInjector.drag(listOf(p, p), 60, 60)
        settle(400)
    }

    fun bounds(tag: String): Rect = find(tag).visibleBounds

    /** The screen's region of tag. */
    fun capture(tag: String): Bitmap {
        val r = bounds(tag)
        val full = Screen.capture()
        try {
            return Bitmap.createBitmap(full, r.left, r.top, r.width(), r.height())
        } finally {
            full.recycle()
        }
    }

    /** Until the picture slot shows something other than its backdrop at its centre. */
    fun waitForPicture(tag: String, timeoutMs: Long = 20_000) {
        val until = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < until) {
            val b = capture(tag)
            val c = b.getPixel(b.width / 2, b.height / 2)
            b.recycle()
            if (!PixelProbe.matches(c, BACKDROP_LIGHT, 6) && !PixelProbe.matches(c, BACKDROP_DARK, 6)) {
                settle(300)
                return
            }
            SystemClock.sleep(250)
        }
        throw AssertionError("no picture reached $tag in $timeoutMs ms")
    }

    /** The order in which the given colours first appear along the middle row of b, left to right. */
    fun colourOrder(b: Bitmap, colours: List<Int>, tol: Int = 40): List<Int> {
        val y = b.height / 2
        val seen = ArrayList<Int>()
        for (x in 0 until b.width) {
            val p = b.getPixel(x, y)
            val c = colours.firstOrNull { PixelProbe.matches(p, it, tol) } ?: continue
            if (seen.lastOrNull() != c && c !in seen) seen += c
        }
        return seen
    }

    /** MediaStore ids of the app's rows under Pictures/Photo Bench/ (pending ones included). */
    fun savedRows(): Set<Long> {
        val out = HashSet<Long>()
        val images = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val sel = "${MediaStore.MediaColumns.RELATIVE_PATH} = ?"
        val args = arrayOf(Limits.SAVE_RELATIVE_PATH)
        val c = if (Build.VERSION.SDK_INT >= 30) {
            val q = android.os.Bundle().apply {
                putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
                putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, sel)
                putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
            }
            ctx.contentResolver.query(images, arrayOf(MediaStore.MediaColumns._ID), q, null)
        } else {
            @Suppress("DEPRECATION")
            ctx.contentResolver.query(MediaStore.setIncludePending(images), arrayOf(MediaStore.MediaColumns._ID), sel, args, null)
        }
        c?.use { while (it.moveToNext()) out += it.getLong(0) }
        return out
    }

    fun rowUri(id: Long): Uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)

    /** Waits for exactly one new saved row compared with before; returns its id. */
    fun newRow(before: Set<Long>, timeoutMs: Long = 60_000): Long {
        val until = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < until) {
            val now = savedRows() - before
            if (now.size == 1 && has(com.highsierralabs.photobench.feature.save.SaveTags.RESULT_NAME, 200)) return now.single()
            SystemClock.sleep(250)
        }
        throw AssertionError("no new saved picture appeared")
    }

    /** Deletes rows this run created under Pictures/Photo Bench/, and the pbtest_ fixtures. */
    fun cleanUp(before: Set<Long>) {
        for (id in savedRows() - before) runCatching { ctx.contentResolver.delete(rowUri(id), null, null) }
        MediaStoreFixtures.deleteWithPrefix(ctx)
    }

    /** Finishes every activity of the app and waits until none is resumed. */
    fun finishAll() {
        instr.runOnMainSync {
            for (s in listOf(Stage.RESUMED, Stage.PAUSED, Stage.STOPPED, Stage.CREATED, Stage.STARTED)) {
                ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(s).forEach { (it as Activity).finish() }
            }
        }
        settle(800)
    }

    fun assertTop(route: Route) = assertTrue("the screen is ${top()}, not $route", top() == route)
}

/** feature/join's tags (its JoinTags object is internal to that module; these are its strings, T07 §4). */
object JoinT {
    const val VIEWPORT = "join.viewport"
    const val NEXT = "join.next"
    const val BACK = "join.back"
    fun layout(rows: Int, cols: Int) = "join.layout.${rows}x$cols"
}

/** The save sheet driven from the editor (T08's tags). */
object SaveFlow {
    /** Opens the sheet, picks the format (and a byte target), saves; returns the new row's id. */
    fun save(png: Boolean, before: Set<Long> = E2E.savedRows(), targetBytes: Long? = null): Long {
        if (!E2E.has(com.highsierralabs.photobench.feature.save.SaveTags.PANEL, 300)) {
            E2E.tap(com.highsierralabs.photobench.feature.editor.EditorTags.SAVE)
            E2E.find(com.highsierralabs.photobench.feature.save.SaveTags.PANEL, 10_000)
            E2E.settle(800)
        }
        E2E.tap(if (png) com.highsierralabs.photobench.feature.save.SaveTags.FORMAT_PNG else com.highsierralabs.photobench.feature.save.SaveTags.FORMAT_JPEG)
        // The sheet remembers the last choice (OUT-2): set the byte target on or off as asked.
        val target = E2E.find(com.highsierralabs.photobench.feature.save.SaveTags.TARGET)
        if (target.isChecked != (targetBytes != null)) E2E.tap(com.highsierralabs.photobench.feature.save.SaveTags.TARGET)
        if (targetBytes != null) E2E.tap(com.highsierralabs.photobench.feature.save.SaveTags.PRESET_PREFIX + targetBytes)
        E2E.settle(600)
        // Save is enabled once the estimate is there.
        val until = SystemClock.uptimeMillis() + 120_000
        while (SystemClock.uptimeMillis() < until) {
            val b = E2E.device.findObject(By.res(com.highsierralabs.photobench.feature.save.SaveTags.SAVE))
            if (b != null && b.isEnabled) break
            SystemClock.sleep(300)
        }
        E2E.tap(com.highsierralabs.photobench.feature.save.SaveTags.SAVE)
        return E2E.newRow(before, 180_000)
    }

    fun close() {
        if (E2E.has(com.highsierralabs.photobench.feature.save.SaveTags.DONE, 500)) E2E.tap(com.highsierralabs.photobench.feature.save.SaveTags.DONE)
        else E2E.device.pressBack()
        E2E.settle(800)
    }
}

/** Waits for at least one new saved row compared with before (a clean writes no save panel); returns the newest id. */
fun E2E.newRowAny(before: Set<Long>, timeoutMs: Long = 60_000): Long {
    val until = SystemClock.uptimeMillis() + timeoutMs
    while (SystemClock.uptimeMillis() < until) {
        val now = savedRows() - before
        if (now.isNotEmpty()) {
            settle(1500)
            return (savedRows() - before).max()
        }
        SystemClock.sleep(300)
    }
    throw AssertionError("no new saved picture appeared")
}
