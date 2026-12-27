package io.github.sandbranch.aleph

import org.json.JSONArray
import org.json.JSONObject

private fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).ifEmpty { null }

private fun <T> JSONArray?.each(read: (Any) -> T?): List<T> = if (this == null) emptyList() else (0 until length()).mapNotNull { read(get(it)) }

private fun JSONObject.texts(key: String): List<String> = optJSONArray(key).each { it as? String }

/** A name that opens a node, or only a text when `id` is null. */
data class Name(val id: String?, val title: String, val icon: String?) {
    constructor(o: JSONObject) : this(o.text("id"), o.optString("title"), o.text("icon"))

    val shown get() = if (icon == null) title else "$icon $title"
}

/** A piece of a text: `kind` is text, link, web, file or code. */
class Run(o: JSONObject) {
    val kind: String = o.optString("t")
    val text: String = o.optJSONObject("formula")?.let { f -> f.text("value") ?: f.optJSONObject("error")?.text("token") } ?: o.optString("s")
    val to: String? = o.text("id") ?: o.text("href") ?: o.text("path")
    val marks: List<String> = o.texts("em")
}

class Field(o: JSONObject) {
    val name: String = o.optString("name")
    val values: List<Name> = o.optJSONArray("values").each { Name(it as JSONObject) }
}

/** A node as a row or a page draws it (the snapshot format's node, with what the bridge adds). */
class Node(o: JSONObject) {
    val id: String = o.getString("id")
    val title: String = o.optString("title")
    val runs: List<Run> = o.optJSONArray("runs").each { Run(it as JSONObject) }
    val kind: String? = o.text("kind")
    val icon: String? = o.text("icon")
    val note: String? = o.text("note")
    val task: String? = o.text("task")
    val tags: List<String> = o.texts("tags")
    val aliases: List<String> = o.texts("aliases")
    val fields: List<Field> = o.optJSONArray("fields").each { Field(it as JSONObject) }
    val searchLine: String? = o.text("searchLine")
    /** What a formula's row came to. */
    val value: String? = o.optJSONObject("formula")?.let { it.text("value") ?: it.optJSONObject("error")?.text("words") }
    val holds: Boolean = o.optBoolean("holds")
    /** Captured on a phone, and not filed by a computer yet. */
    val waiting: Boolean = o.optBoolean("waiting")
    val path: String? = o.text("path")
}

class Page(o: JSONObject) {
    val node = Node(o.getJSONObject("node"))
    val rows = nodes(o.get("rows"))
    val path: List<Name> = o.optJSONArray("path").each { Name(it as JSONObject) }
    val named = nodes(o.get("named"))
}

class Home(o: JSONObject) {
    val home: String = o.getString("home")
    val library: String = o.getString("library")
    val calendar: String = o.getString("calendar")
    val tags: String = o.getString("tags")
    val properties: String = o.getString("properties")
    val count: Int = o.optInt("count")
    val pinned: List<Name> = o.optJSONArray("pinned").each { Name(it as JSONObject) }
    /** Each tag's node and color, by its name. */
    val colors: Map<String, Pair<String, String?>> = o.getJSONObject("colors").let { c -> c.keys().asSequence().associateWith { k -> c.getJSONObject(k).let { it.getString("id") to it.text("color") } } }
}

fun nodes(list: Any): List<Node> = (list as? JSONArray).each { Node(it as JSONObject) }
