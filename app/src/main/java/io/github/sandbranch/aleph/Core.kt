package io.github.sandbranch.aleph

import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONTokener
import java.util.concurrent.Executors

/** The Rust core (`rust/src/lib.rs`). It holds the open workspace on one thread, where every call is made. */
object Core {
    init {
        System.loadLibrary("aleph_phone")
    }

    @JvmStatic private external fun open(dir: String, outbox: String): String
    @JvmStatic private external fun page(id: String): String
    @JvmStatic private external fun rows(id: String): String
    @JvmStatic private external fun day(day: String): String
    @JvmStatic private external fun search(words: String): String
    @JvmStatic private external fun capture(outbox: String, words: String, note: String, task: Boolean, day: String, now: Long): String

    class Refused(why: String) : Exception(why)

    // Deep outlines are read by recursion, so the thread has room for it.
    private val thread = Executors.newSingleThreadExecutor { Thread(null, it, "aleph-core", 64L shl 20) }.asCoroutineDispatcher()

    private suspend fun ask(call: () -> String): Any = withContext(thread) {
        val said = JSONTokener(call()).nextValue() as JSONObject
        if (said.has("error")) throw Refused(said.getString("error"))
        said.get("ok")
    }

    suspend fun openAt(dir: String, outbox: String) = Home(ask { open(dir, outbox) } as JSONObject)
    suspend fun pageOf(id: String) = (ask { page(id) } as? JSONObject)?.let(::Page)
    suspend fun dayOf(day: String) = (ask { this.day(day) } as? JSONObject)?.let(::Page)
    suspend fun rowsOf(id: String) = nodes(ask { rows(id) })
    suspend fun find(words: String) = nodes(ask { search(words) })
    suspend fun keep(outbox: String, words: String, note: String, task: Boolean, day: String, now: Long) {
        ask { capture(outbox, words, note, task, day, now) }
    }
}
