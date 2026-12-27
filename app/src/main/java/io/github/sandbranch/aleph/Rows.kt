package io.github.sandbranch.aleph

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val pictures = setOf("png", "jpg", "jpeg", "gif", "webp", "avif", "bmp", "heic", "heif")

fun isPicture(path: String) = path.substringAfterLast('.').lowercase() in pictures

/** A node's text with its marks and links, each link opening what it names. */
@Composable
fun textOf(node: Node, aleph: Aleph): AnnotatedString {
    val look = LocalLook.current
    val context = LocalContext.current
    fun view(uri: Uri, grant: Boolean) {
        val ask = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (grant) ask.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { context.startActivity(ask) }.onFailure { aleph.trouble = "No app on this phone opens that." }
    }
    return buildAnnotatedString {
        if (node.icon != null) append("${node.icon} ")
        if (node.kind == "formula") return@buildAnnotatedString append(node.value ?: node.title)
        if (node.runs.isEmpty()) return@buildAnnotatedString append(node.title)
        for (r in node.runs) {
            val lines = listOfNotNull(TextDecoration.Underline.takeIf { "underline" in r.marks }, TextDecoration.LineThrough.takeIf { "strike" in r.marks })
            val style = SpanStyle(
                fontWeight = if ("bold" in r.marks) FontWeight.SemiBold else null,
                fontStyle = if ("italic" in r.marks) FontStyle.Italic else null,
                textDecoration = if (lines.isEmpty()) null else TextDecoration.combine(lines),
                background = if ("highlight" in r.marks) look.highlight else if (r.kind == "code" && node.kind != "code") look.code else Color.Unspecified,
                fontFamily = if (r.kind == "code") Mono else null,
            )
            val to = r.to
            withStyle(style) {
                if (to == null) append(r.text)
                else withLink(LinkAnnotation.Clickable(to, TextLinkStyles(SpanStyle(color = look.accent))) {
                    when (r.kind) {
                        "link" -> aleph.go(Place.Node(to))
                        "web" -> view(Uri.parse(to), false)
                        else -> Thread { runCatching { aleph.folder?.file(to) }.getOrNull()?.let { view(it, true) } ?: run { aleph.trouble = "$to isn’t in the folder." } }.start()
                    }
                }) { append(r.text) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Tags(tags: List<String>, aleph: Aleph) {
    if (tags.isEmpty()) return
    val look = LocalLook.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
        for (t in tags) {
            val own = aleph.home?.colors?.get(t)
            val (ink, ground) = look.tag(own?.second)
            val open = if (own == null) Modifier else Modifier.clickable(role = Role.Button) { aleph.go(Place.Node(own.first)) }
            Text("# ${t.replace('_', ' ')}", color = ink, style = MaterialTheme.typography.bodySmall, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(ground).then(open).padding(horizontal = 7.dp, vertical = 2.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Fields(fields: List<Field>, aleph: Aleph) {
    val look = LocalLook.current
    val small = MaterialTheme.typography.bodyMedium
    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (f in fields) Row {
            Text(f.name, color = look.muted, style = small, modifier = Modifier.width(116.dp).padding(end = 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (v in f.values) {
                    val id = v.id
                    Text(v.shown, color = look.ink, style = small, modifier = if (id == null) Modifier else Modifier.clickable { aleph.go(Place.Node(id)) })
                }
            }
        }
    }
}

/** The pictures a node's text links. */
@Composable
fun Pictures(node: Node, aleph: Aleph) {
    val folder = aleph.folder ?: return
    val context = LocalContext.current
    for (path in node.runs.filter { it.kind == "file" }.mapNotNull { it.to }.filter(::isPicture)) {
        val picture by produceState<Bitmap?>(null, path, aleph.read) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    folder.file(path)?.let { at ->
                        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, at)) { d, info, _ ->
                            d.setTargetSampleSize(maxOf(1, maxOf(info.size.width, info.size.height) / 1400))
                        }
                    }
                }.getOrNull()
            }
        }
        picture?.let { Image(it.asImageBitmap(), node.title, Modifier.padding(vertical = 6.dp).heightIn(max = 320.dp).clip(RoundedCornerShape(8.dp))) }
    }
}

/** One row of an outline: its bullet opens it in place, and a tap anywhere else opens its page. */
@Composable
fun NodeRow(node: Node, depth: Int, open: Boolean, aleph: Aleph, toggle: (() -> Unit)?) {
    val look = LocalLook.current
    val body = MaterialTheme.typography.bodyLarge
    Row(
        Modifier.fillMaxWidth().clickable { aleph.go(Place.Node(node.id)) }.padding(start = (12 + 22 * depth).dp, end = 20.dp).alpha(if (node.waiting) 0.65f else 1f),
    ) {
        val says = if (toggle == null) null else if (open) "Open" else "Closed"
        Box(
            Modifier.size(32.dp, 36.dp).then(if (toggle != null && node.holds) Modifier.clickable(onClickLabel = if (open) "Close" else "Open here", role = Role.Button, onClick = toggle).semantics {
                contentDescription = node.title
                says?.let { stateDescription = it }
            } else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            if (node.holds && !open) Box(Modifier.size(16.dp).background(look.rule, CircleShape))
            Box(Modifier.size(6.dp).background(if (node.holds) look.muted else look.ghost, CircleShape))
        }
        Column(Modifier.padding(vertical = 6.dp).weight(1f)) {
            node.path?.let { Text(it, color = look.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.StartEllipsis) }
            Row {
                node.task?.let { TaskBox(it == "done") }
                NodeText(node, body, aleph)
            }
            Tags(node.tags, aleph)
            node.note?.let { Text(it, color = look.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp)) }
            Pictures(node, aleph)
            if (open && node.fields.isNotEmpty()) Fields(node.fields, aleph)
            if (node.waiting) Text("Waiting for a computer to file it", color = look.muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun TaskBox(done: Boolean) {
    val look = LocalLook.current
    val box = Modifier.padding(top = 3.dp, end = 8.dp).size(18.dp).clip(RoundedCornerShape(5.dp)).semantics { contentDescription = if (done) "Done" else "To do" }
    if (done) Icon(painterResource(R.drawable.check), null, box.background(look.accent).padding(2.dp), tint = look.ground)
    else Box(box.background(look.faint).padding(1.5.dp).background(look.ground, RoundedCornerShape(3.5.dp)))
}

@Composable
fun NodeText(node: Node, style: TextStyle, aleph: Aleph) {
    val look = LocalLook.current
    val text = textOf(node, aleph)
    when (node.kind) {
        "code" -> Text(text, color = look.ink, style = MaterialTheme.typography.bodyMedium, fontFamily = Mono, modifier = Modifier.fillMaxWidth().background(look.code, RoundedCornerShape(8.dp)).padding(10.dp))
        "quote" -> Row {
            Text(text, color = look.muted, style = style, fontStyle = FontStyle.Italic)
        }
        else -> Text(text.ifEmpty { AnnotatedString("Empty") }, color = if (text.isEmpty()) look.faint else if (node.task == "done") look.muted else look.ink, style = style)
    }
}

private fun AnnotatedString.ifEmpty(other: () -> AnnotatedString) = if (isEmpty()) other() else this
