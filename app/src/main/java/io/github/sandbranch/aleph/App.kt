package io.github.sandbranch.aleph

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate

class App : Application() {
    val aleph by lazy { Aleph(this) }
}

/** Where the app is. */
sealed interface Place {
    data object List : Place
    data class Day(val day: LocalDate) : Place
    data class Node(val id: String) : Place
    data object Search : Place
}

/** What the screens show, for as long as the app lives. */
class Aleph(private val context: Context) {
    private val kept = context.getSharedPreferences("aleph", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val busy = Mutex()

    var folder by mutableStateOf(kept.getString("folder", null)?.let { Folder(context, Uri.parse(it)) })
        private set
    var home by mutableStateOf<Home?>(null)
        private set
    /** Goes up each time the workspace is read again, so that a page asks anew. */
    var read by mutableIntStateOf(0)
        private set
    var working by mutableStateOf(false)
        private set
    /** What went wrong last, in a sentence. */
    var trouble by mutableStateOf<String?>(null)
    /** How many notes haven't reached the folder yet. */
    var waiting by mutableIntStateOf(0)
        private set
    var words by mutableStateOf("")

    /** The app opens on today, over the list. */
    val places = mutableStateListOf<Place>(Place.List, Place.Day(LocalDate.now()))

    fun go(to: Place) {
        if (places.last() != to) places.add(to)
    }

    fun back() {
        if (places.size > 1) places.removeAt(places.lastIndex)
    }

    fun choose(tree: Uri) {
        val both = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val may = runCatching { context.contentResolver.takePersistableUriPermission(tree, both) }
        if (may.isFailure) {
            trouble = "Android didn’t let the app keep that folder. Choose it again."
            return
        }
        val old = folder
        // The old folder is let go of, unless notes still wait to go there.
        if (old != null && old.tree != tree && old.waiting().isEmpty()) runCatching { context.contentResolver.releasePersistableUriPermission(old.tree, both) }
        kept.edit().putString("folder", tree.toString()).apply()
        folder = Folder(context, tree)
        home = null
        places.clear()
        places.addAll(listOf(Place.List, Place.Day(LocalDate.now())))
        refresh()
    }

    /** Shows what the phone has, then what the folder has now. A `quiet` look shows no sign of itself. */
    fun refresh(quiet: Boolean = false) {
        val f = folder ?: return
        scope.launch {
            busy.withLock {
                if (folder !== f) return@withLock
                working = !quiet || home == null
                val start = System.nanoTime()
                try {
                    if (home == null && f.copy.resolve("home.org").exists()) open(f)
                    val sent = withContext(Dispatchers.IO) { runCatching { f.send() } }
                    withContext(Dispatchers.IO) { f.update() }
                    val copied = System.nanoTime()
                    if (f.isNew || home == null) open(f)
                    Log.i("Aleph", "looked in the folder in ${(copied - start) / 1_000_000} ms, read it in ${(System.nanoTime() - copied) / 1_000_000} ms")
                    trouble = sent.exceptionOrNull()?.let { "Your notes are kept on the phone. They couldn’t be put in the folder: ${it.message}" }
                } catch (e: Exception) {
                    trouble = e.message ?: "The folder can’t be read."
                } finally {
                    waiting = f.waiting().size
                    working = false
                }
            }
        }
    }

    private suspend fun open(f: Folder) {
        f.isNew = false
        val h = runCatching { Core.openAt(f.copy.path, f.outbox.path) }.onFailure { f.isNew = true }.getOrThrow()
        if (folder === f) {
            home = h
            read++
        }
    }

    /** Keeps a note on the phone, shows it in its day, and sends it on. */
    fun capture(words: String, note: String, task: Boolean, done: (String?) -> Unit) {
        val f = folder ?: return
        scope.launch {
            try {
                Core.keep(f.outbox.path, words, note, task, LocalDate.now().toString(), System.currentTimeMillis())
            } catch (e: Exception) {
                return@launch done(e.message)
            }
            done(null)
            waiting = f.waiting().size
            busy.withLock { runCatching { open(f) }.onFailure { trouble = it.message } }
            refresh()
        }
    }
}
