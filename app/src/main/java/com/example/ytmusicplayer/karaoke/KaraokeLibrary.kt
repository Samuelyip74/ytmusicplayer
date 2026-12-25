package com.example.ytmusicplayer.karaoke

import android.content.Context
import android.util.Log
import com.example.ytmusicplayer.database.PlaylistDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.ConcurrentHashMap

internal object KaraokeLibrary {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private data class Request(val source: File, val language: String?, val repair: Boolean)
    private val pending = linkedMapOf<String, Request>()
    private val revisions = ConcurrentHashMap<String, Long>()
    private var running: String? = null
    private val messages = ConcurrentHashMap<String, String>()

    private fun root(context: Context) = File(context.noBackupFilesDir, "karaoke-v1")
    private fun prefs(context: Context) = context.getSharedPreferences("karaoke", Context.MODE_PRIVATE)
    fun automatic(context: Context) = prefs(context).getBoolean("automatic", true)

    fun setAutomatic(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean("automatic", enabled).apply()
        if (enabled) scan(context.applicationContext)
        else synchronized(pending) {
            pending.keys.forEach { messages.remove(it) }
            pending.clear()
        }
    }

    fun directory(context: Context, file: File) = File(root(context),
        "${java.util.UUID.nameUUIDFromBytes(file.path.toByteArray())}-${file.length()}-${file.lastModified()}")

    fun summary(): String {
        val states = messages.values.toList()
        val waiting = states.count { it == "Queued" }
        val active = states.filterNot { it == "Queued" }
        return (active.take(4) + "$waiting queued").joinToString("\n")
    }

    fun status(dir: File) = messages[dir.name]
    fun revision(dir: File) = revisions[dir.name] ?: 0L

    fun scan(context: Context) {
        scope.launch {
            lock.withLock {
                val sources = PlaylistDatabase.getDatabase(context).playlistDao().getAllPlaylistItems()
                    .mapNotNull { it.downloadedFilePath?.let(::File) }.filter { it.isFile }.distinct()
                // Removing a collection must not erase its offline stems or lyrics.
                if (automatic(context)) sources.forEach { enqueue(context, it) }
            }
        }
    }

    fun enqueue(context: Context, source: File, priority: Boolean = false, language: String? = null, repair: Boolean = false) {
        val app = context.applicationContext
        val dir = directory(app, source)
        if (!source.isFile || (!repair && language == null && File(dir, LYRICS_FILE).isFile)) return
        val request = Request(source, language, repair)
        synchronized(pending) {
            if (!priority && !automatic(app)) return
            if (running == dir.name) return
            val startWorker = pending.isEmpty()
            if (priority) {
                val others = pending - dir.name
                pending.clear()
                pending[dir.name] = request
                pending.putAll(others)
            } else if (pending.putIfAbsent(dir.name, request) != null) return
            messages[dir.name] = "Queued"
            if (!startWorker) return
        }
        scope.launch {
            lock.withLock {
                while (true) {
                    val entry = synchronized(pending) {
                        running = pending.keys.firstOrNull()
                        val key = running ?: return@withLock
                        key to pending.remove(key)!!
                    }
                    val (key, job) = entry
                    val file = job.source
                    val target = directory(app, file)
                    if (target.name != key || !file.isFile ||
                        (!job.repair && job.language == null && File(target, LYRICS_FILE).isFile)) {
                        messages.remove(key)
                        continue
                    }
                    val work = File(root(app), "processing")
                    try {
                        work.deleteRecursively()
                        check(work.mkdirs()) { "Cannot create workspace" }
                        val engine = KaraokeEngine(app)
                        if (job.repair && target.isDirectory) {
                            // Restore only the missing/damaged backing, keeping the existing words and vocals.
                            engine.process(file, work) { messages[key] = it }
                            check(target == directory(app, file)) { "Song changed" }
                            check(File(work, "backing.mp3").renameTo(File(target, "backing.mp3"))) {
                                "Cannot replace instrumental"
                            }
                        } else if (target.isDirectory) {
                            messages[key] = "Updating lyrics"
                            engine.refresh(target, work, job.language ?: "auto") { messages[key] = it }
                        } else {
                            engine.process(file, work) { messages[key] = it }
                            check(target == directory(app, file) && work.renameTo(target)) { "Song changed" }
                        }
                        revisions[key] = System.nanoTime()
                        messages.remove(key)
                    } catch (e: Exception) {
                        Log.e("Karaoke", "Processing failed", e)
                        messages[key] = "Failed · " + (e.message ?: "Try again").take(70)
                    } finally {
                        work.deleteRecursively()
                    }
                }
            }
        }
    }
}
