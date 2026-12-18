package com.highsierralabs.photobench.imaging

import com.highsierralabs.photobench.contracts.SessionId
import com.highsierralabs.photobench.contracts.SessionStore
import com.highsierralabs.photobench.core.model.Limits
import com.highsierralabs.photobench.core.model.SessionCodec
import com.highsierralabs.photobench.core.model.SessionFormatException
import com.highsierralabs.photobench.core.model.SessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.random.Random

/**
 * The session store (T00 §4.4.5) over java.io.File only, so it runs in JVM tests. [root] is noBackupFilesDir/sessions/ in the
 * app (D-14); a session is the folder root/<id>/ holding the copied originals and state.json. [exportCache] is emptied by
 * [deleteOlderThan]. [log] gets reasons, never a session's content. Nothing in imaging writes a session by itself (D-28).
 */
class FileSessionStore(
    override val root: File,
    private val exportCache: File?,
    private val log: (String) -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
) : SessionStore {

    override suspend fun create(): SessionId = withContext(Dispatchers.IO) {
        root.mkdirs()
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(now()))
        var made: SessionId? = null
        while (made == null) {
            val id = SessionId("s-$stamp-" + Random.nextInt(0x10000).toString(16).padStart(4, '0'))
            val dir = folder(id)
            if (dir.mkdirs()) made = id
            else if (!dir.exists()) throw java.io.IOException("could not create a session folder")
        }
        made
    }

    override fun folder(id: SessionId): File = File(root, id.value)

    override suspend fun write(id: SessionId, state: SessionState) = withContext(Dispatchers.IO) {
        val dir = folder(id)
        dir.mkdirs()
        val text = SessionCodec.encode(state)
        val tmp = File(dir, STATE_NEW)
        FileOutputStream(tmp).use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.flush()
            out.fd.sync()
        }
        val target = File(dir, STATE)
        try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        Unit
    }

    override suspend fun read(id: SessionId): SessionState? = withContext(Dispatchers.IO) {
        val f = File(folder(id), STATE)
        if (!f.isFile) return@withContext null
        try {
            SessionCodec.decode(f.readText(Charsets.UTF_8))
        } catch (e: SessionFormatException) {
            log("session ${id.value}: state.json unreadable (${e.message?.take(120)})")
            null
        } catch (e: java.io.IOException) {
            log("session ${id.value}: state.json could not be read (${e.javaClass.simpleName})")
            null
        }
    }

    override suspend fun latest(): SessionId? = withContext(Dispatchers.IO) {
        val dirs = root.listFiles()?.filter { it.isDirectory && File(it, STATE).isFile && isId(it.name) } ?: return@withContext null
        dirs.maxByOrNull { File(it, STATE).lastModified() }?.let { SessionId(it.name) }
    }

    override suspend fun delete(id: SessionId) = withContext(Dispatchers.IO) {
        folder(id).deleteRecursively()
        Unit
    }

    override suspend fun deleteOlderThan(maxAgeDays: Int): Int = withContext(Dispatchers.IO) {
        val cutoff = now() - maxAgeDays * DAY_MS
        var n = 0
        root.listFiles()?.filter { it.isDirectory && isId(it.name) }?.forEach { dir ->
            if (newest(dir) < cutoff && dir.deleteRecursively()) n++
        }
        exportCache?.listFiles()?.forEach { it.deleteRecursively() }
        n
    }

    private fun newest(dir: File): Long = dir.walkTopDown().maxOf { it.lastModified() }

    private fun isId(name: String) = name.isNotEmpty() && name.all { it in 'a'..'z' || it in '0'..'9' || it == '-' }

    companion object {
        const val STATE: String = "state.json"
        const val STATE_NEW: String = "state.json.new"
        private const val DAY_MS: Long = 24L * 60 * 60 * 1000

        /** Limits.SESSION_MAX_AGE_DAYS, named here for callers that read this class only. */
        const val MAX_AGE_DAYS: Int = Limits.SESSION_MAX_AGE_DAYS
    }
}
