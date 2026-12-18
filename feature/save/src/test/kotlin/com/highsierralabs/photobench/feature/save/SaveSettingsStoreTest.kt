package com.highsierralabs.photobench.feature.save

import android.content.SharedPreferences
import com.highsierralabs.photobench.contracts.ExportResult
import com.highsierralabs.photobench.contracts.OutputFormat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SaveSettingsStoreTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun defaultsAreJpeg92TargetOff() {
        val s = MemorySaveSettingsStore().read()
        assertEquals(OutputFormat.JPEG, s.format)
        assertEquals(92, s.quality)
        assertEquals(false, s.targetOn)
        val i = SaveInputs.from(s)
        assertEquals(OutputFormat.JPEG, i.format)
        assertEquals(92, i.quality)
        assertEquals(false, i.targetOn)
        // The real store over empty preferences reads the same defaults.
        assertEquals(SaveSettings(), PrefsSaveSettingsStore(MapPrefs()).read())
    }

    @Test
    fun writtenOnlyOnSuccess() = runTest {
        val store = MemorySaveSettingsStore()
        val imaging = GatedImaging(tmp.root)
        val saver = RecordingSaver()
        val c = SaveController(backgroundScope, imaging, saver, store)
        c.setDocument(Docs.file())
        c.setFormat(OutputFormat.PNG)
        c.setQuality(50)
        c.setTargetOn(true)
        c.setTargetOn(false)
        advanceTimeBy(1_000); runCurrent()
        assertEquals("moving the controls writes nothing", 0, store.writes)
        // A failed save writes nothing.
        c.save(); runCurrent()
        imaging.last.gate.complete(ExportResult.Failed("no"))
        runCurrent()
        assertEquals(0, store.writes)
        c.retry()
        c.save(); runCurrent()
        imaging.last.gate.complete(ExportResult.Encoded(imaging.encoded(100, OutputFormat.PNG, null)))
        runCurrent()
        assertEquals(1, store.writes)
        assertEquals(SaveSettings(OutputFormat.PNG, 50, false, TargetInput.DEFAULT_BYTES), store.value)
        // A new controller (the panel opened again) reads it.
        val again = SaveController(backgroundScope, imaging, saver, store)
        assertEquals(OutputFormat.PNG, again.state.value.inputs.format)
        assertEquals(50, again.state.value.inputs.quality)
        // So does a released one.
        c.release()
        assertEquals(OutputFormat.PNG, c.state.value.inputs.format)
    }

    @Test
    fun limitFileSizeStartsOffForEveryNewDocument() = runTest {
        // A save with a 30 KB limit was remembered whole, so the next picture ran a size search by itself (S-1).
        val store = MemorySaveSettingsStore(SaveSettings(OutputFormat.JPEG, 71, true, 30_000))
        val imaging = GatedImaging(tmp.root)
        val c = SaveController(backgroundScope, imaging, RecordingSaver(), store)
        c.setDocument(Docs.file())
        advanceTimeBy(1_000); runCurrent()
        val i = c.state.value.inputs
        assertEquals("the switch starts off", false, i.targetOn)
        assertEquals("no size search runs by itself", 0, imaging.calls.size)
        assertEquals("the quality is remembered", 71, i.quality)
        assertEquals("the last target is offered again when the switch is turned on", 30_000L, i.targetBytes)
        // The same after a released panel opens on the next picture.
        c.setTargetOn(true)
        c.release()
        c.setDocument(Docs.file("PXL_2.jpg"))
        advanceTimeBy(1_000); runCurrent()
        assertEquals(false, c.state.value.inputs.targetOn)
        // The format stays remembered (OUT-2).
        store.value = SaveSettings(OutputFormat.PNG, 92, true, 2_000_000)
        assertEquals(OutputFormat.PNG, SaveController(backgroundScope, imaging, RecordingSaver(), store).state.value.inputs.format)
    }

    @Test
    fun prefsRoundTrip() {
        val prefs = MapPrefs()
        val store = PrefsSaveSettingsStore(prefs)
        store.write(SaveSettings(OutputFormat.PNG, 77, true, 1_500_000))
        assertEquals(SaveSettings(OutputFormat.PNG, 77, true, 1_500_000), store.read())
        assertEquals("PNG", prefs.map[PrefsSaveSettingsStore.KEY_FORMAT])
        // Out of range values read back as the defaults.
        prefs.map[PrefsSaveSettingsStore.KEY_QUALITY] = 5
        prefs.map[PrefsSaveSettingsStore.KEY_TARGET] = 1L
        prefs.map[PrefsSaveSettingsStore.KEY_FORMAT] = "GIF"
        assertEquals(SaveSettings(OutputFormat.JPEG, 92, true, TargetInput.DEFAULT_BYTES), store.read())
    }
}

/** SharedPreferences over a map, for the JVM. */
internal class MapPrefs : SharedPreferences {
    val map = HashMap<String, Any?>()

    override fun getAll(): MutableMap<String, *> = map
    override fun getString(key: String, defValue: String?): String? = map[key] as? String ?: defValue
    override fun getStringSet(key: String, defValues: MutableSet<String>?): MutableSet<String>? = defValues
    override fun getInt(key: String, defValue: Int): Int = map[key] as? Int ?: defValue
    override fun getLong(key: String, defValue: Long): Long = map[key] as? Long ?: defValue
    override fun getFloat(key: String, defValue: Float): Float = map[key] as? Float ?: defValue
    override fun getBoolean(key: String, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
    override fun contains(key: String): Boolean = map.containsKey(key)
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val pending = HashMap<String, Any?>()
        override fun putString(key: String, value: String?) = apply { pending[key] = value }
        override fun putStringSet(key: String, values: MutableSet<String>?) = apply { pending[key] = values }
        override fun putInt(key: String, value: Int) = apply { pending[key] = value }
        override fun putLong(key: String, value: Long) = apply { pending[key] = value }
        override fun putFloat(key: String, value: Float) = apply { pending[key] = value }
        override fun putBoolean(key: String, value: Boolean) = apply { pending[key] = value }
        override fun remove(key: String) = apply { pending[key] = null }
        override fun clear() = apply { map.clear() }
        override fun commit(): Boolean { apply(); return true }
        override fun apply() { map.putAll(pending) }
    }
}
