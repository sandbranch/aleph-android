package io.github.sandbranch.aleph

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import org.json.JSONObject
import java.io.File
import java.io.IOException

private const val CAPTURES = "captures"

/**
 * The workspace's folder as Android hands it over: one the person picked, in
 * the phone's storage or in an app that syncs it. The core reads plain files,
 * so its Org files are copied into the app's own storage, each only when it
 * changed. The one thing ever written to the folder is a new file in `captures/`.
 */
class Folder(private val context: Context, val tree: Uri) {
    private class Doc(val id: String, val name: String, val isFolder: Boolean, val stamp: String)

    private val resolver = context.contentResolver
    private val own = File(context.filesDir, "workspaces/" + Integer.toHexString(tree.toString().hashCode()))
    val copy = File(own, "copy")
    val outbox = File(own, "outbox")
    private val index = File(own, "index.json")
    private val root = DocumentsContract.getTreeDocumentId(tree)

    /** The copy holds something the core hasn't read yet: so until it has, even when copying stopped half way. */
    @Volatile var isNew = false

    val name: String by lazy { runCatching { read(DocumentsContract.buildDocumentUriUsingTree(tree, root)).firstOrNull()?.name }.getOrNull() ?: "Workspace" }

    private fun read(at: Uri): List<Doc> {
        val asked = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_SIZE)
        // No answer is no empty folder: what was copied before stays.
        val rows = resolver.query(at, asked, null, null, null) ?: throw IOException("The folder doesn’t answer. What you see is how it was when it last did.")
        return rows.use { c ->
            generateSequence { if (c.moveToNext()) c else null }.map {
                Doc(it.getString(0), it.getString(1) ?: "", it.getString(2) == Document.MIME_TYPE_DIR, "${it.getString(0)} ${it.getLong(3)} ${it.getLong(4)}")
            }.toList()
        }
    }

    private fun under(id: String) = read(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id))

    private fun uri(id: String): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    /** Brings the copy up to date with the folder; `isNew` says whether anything in it changed. */
    fun update() {
        val top = under(root)
        if (top.none { it.name == "home.org" }) throw IOException("There is no home.org in “$name”, so it isn’t an Aleph workspace.")
        val there = top.filter { !it.isFolder && it.name.endsWith(".org") }.associateBy { it.name }.toMutableMap()
        for (sub in top.filter { it.isFolder && it.name in listOf("calendar", "library", ".aleph", CAPTURES) }) {
            for (d in under(sub.id)) {
                val wanted = when (sub.name) {
                    ".aleph" -> d.name == "settings.json"
                    CAPTURES -> d.name.endsWith(".json") && !d.name.startsWith(".")
                    else -> d.name.endsWith(".org")
                }
                if (!d.isFolder && wanted) there["${sub.name}/${d.name}"] = d
            }
        }
        val known = runCatching { JSONObject(index.readText()) }.getOrDefault(JSONObject())
        val now = JSONObject()
        for ((path, d) in there) {
            val to = File(copy, path)
            if (known.optString(path) != d.stamp || !to.exists()) {
                to.parentFile?.mkdirs()
                val half = File(own, "half")
                (resolver.openInputStream(uri(d.id)) ?: throw IOException("$path can’t be read.")).use { from -> half.outputStream().use { from.copyTo(it) } }
                isNew = true
                if (!half.renameTo(to)) throw IOException("There is no room on the phone for $path.")
            }
            now.put(path, d.stamp)
        }
        copy.walkBottomUp().filter { it.isFile && it.relativeTo(copy).path !in there }.forEach {
            isNew = true
            it.delete()
        }
        index.writeText(now.toString())
    }

    /** How many captures wait on the phone to be put in the folder. */
    fun waiting() = File(outbox, CAPTURES).listFiles { f -> f.name.endsWith(".json") && !f.name.startsWith(".") }.orEmpty().sortedBy { it.name }

    /**
     * Puts the captures of the outbox in the folder. One leaves the phone once
     * the folder gives back the same bytes, and until then it is tried again.
     */
    fun send() {
        val all = waiting()
        if (all.isEmpty()) return
        val at = under(root).firstOrNull { it.isFolder && it.name == CAPTURES }?.id
            ?: DocumentsContract.getDocumentId(DocumentsContract.createDocument(resolver, uri(root), Document.MIME_TYPE_DIR, CAPTURES) ?: throw IOException("“$name” can’t be written to."))
        for (f in all) {
            val bytes = f.readBytes()
            // One that stopped half way is written again, not twice.
            val to = under(at).firstOrNull { it.name == f.name }?.let { uri(it.id) }
                ?: DocumentsContract.createDocument(resolver, uri(at), "application/json", f.name) ?: throw IOException("“$name” can’t be written to.")
            (resolver.openOutputStream(to, "wt") ?: throw IOException("“$name” can’t be written to.")).use { it.write(bytes) }
            if (resolver.openInputStream(to)?.use { it.readBytes() }.contentEquals(bytes)) {
                // In the copy too, so its row never leaves the screen on the way.
                File(copy, "$CAPTURES/${f.name}").apply { parentFile?.mkdirs() }.writeBytes(bytes)
                f.delete()
            }
        }
    }

    /** A file a node links to, `assets/pear.jpg`; null when the folder has none. */
    fun file(path: String): Uri? {
        var at = root
        val parts = path.removePrefix("./").split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty() || ".." in parts) return null
        for (p in parts) at = under(at).firstOrNull { it.name == p }?.id ?: return null
        return uri(at)
    }
}
