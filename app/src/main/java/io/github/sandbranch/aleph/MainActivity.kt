package io.github.sandbranch.aleph

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val aleph get() = (application as App).aleph

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        enableEdgeToEdge()
        setContent { Dressed { Screens(aleph) } }
        // What a computer changed is read when the app is opened, and while it is looked at.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                aleph.refresh()
                while (true) {
                    delay(30_000)
                    aleph.refresh(quiet = true)
                }
            }
        }
    }

}

@Composable
private fun Screens(aleph: Aleph) {
    val look = LocalLook.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { it?.let(aleph::choose) }
    val pick = { picker.launch(null as Uri?) }
    var capturing by rememberSaveable { mutableStateOf(false) }
    val holder = rememberSaveableStateHolder()
    BackHandler(aleph.places.size > 1 && aleph.home != null) { aleph.back() }
    Box(Modifier.fillMaxSize().background(look.ground).statusBarsPadding().navigationBarsPadding().imePadding()) {
        val home = aleph.home
        if (home == null) Opening(aleph, pick)
        else Column {
            Box(Modifier.weight(1f)) {
                val at = aleph.places.last()
                // Each page keeps its scroll and its open rows while another is over it.
                holder.SaveableStateProvider("${aleph.places.size} $at") {
                    when (at) {
                        Place.List -> ListPage(aleph, home, pick)
                        is Place.Day -> DayPage(aleph, at.day)
                        is Place.Node -> NodePage(aleph, at.id)
                        Place.Search -> SearchPage(aleph)
                    }
                }
            }
            if (aleph.working) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = look.accent, trackColor = look.rule) else HorizontalDivider(color = look.rule, thickness = 1.dp)
            aleph.trouble?.let { Text(it, color = look.danger, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth().clickable(onClickLabel = "Dismiss") { aleph.trouble = null }.padding(horizontal = 20.dp, vertical = 6.dp)) }
            if (aleph.waiting > 0 && !aleph.working) Text(if (aleph.waiting == 1) "1 note is on this phone only" else "${aleph.waiting} notes are on this phone only", color = look.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            if (aleph.places.last() != Place.Search) Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp)).background(look.card).clickable(role = Role.Button) { aleph.words = ""; aleph.go(Place.Search) }.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.search), null, Modifier.size(20.dp), tint = look.muted)
                    Text("Search nodes…", color = look.muted, modifier = Modifier.padding(start = 10.dp))
                }
                IconButton({ capturing = true }, Modifier.padding(start = 10.dp).size(48.dp).background(look.accent, RoundedCornerShape(24.dp))) { Icon(painterResource(R.drawable.add), "Capture", tint = look.ground) }
            }
        }
    }
    if (capturing) Capture(aleph) { capturing = false }
}

@Composable
private fun Opening(aleph: Aleph, pick: () -> Unit) {
    val look = LocalLook.current
    val folder = aleph.folder
    Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        val reading = folder != null && aleph.trouble == null
        Text(if (reading) "Reading your notes…" else "Aleph", style = MaterialTheme.typography.headlineMedium, fontFamily = Serif, fontWeight = FontWeight.SemiBold, color = look.ink)
        Text(
            aleph.trouble ?: if (reading) "The first time takes longest: every file is copied to the phone." else "Choose your workspace’s folder: the one with home.org in it. Your Org files are only read. Notes you take here go in as files of their own, for Aleph on a computer to put in their days.",
            color = if (aleph.trouble != null) look.danger else look.muted, modifier = Modifier.padding(vertical = 20.dp),
        )
        if (reading) LinearProgressIndicator(color = look.accent, trackColor = look.rule)
        else {
            Button(pick) { Text("Choose the folder") }
            if (folder != null) TextButton({ aleph.refresh() }) { Text("Try again") }
        }
    }
}

@Composable
private fun Bar(aleph: Aleph, buttons: @Composable () -> Unit = {}) {
    val look = LocalLook.current
    Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (aleph.places.size > 1) IconButton(aleph::back) { Icon(painterResource(R.drawable.back), "Back", tint = look.ink) }
        Box(Modifier.weight(1f))
        buttons()
    }
}

@Composable
private fun Title(text: String) = Text(text, color = LocalLook.current.ink, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 25.sp, lineHeight = 32.sp, modifier = Modifier.semantics { heading() })

// --- the list ----------------------------------------------------------------------

@Composable
private fun ListPage(aleph: Aleph, home: Home, pick: () -> Unit) {
    val look = LocalLook.current
    val name = remember(aleph.folder) { mutableStateOf("") }
    LaunchedEffect(aleph.folder) { name.value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { aleph.folder?.name ?: "" } }
    Column {
        Bar(aleph) {
            IconButton({ aleph.refresh() }) { Icon(painterResource(R.drawable.refresh), "Read the folder again", tint = look.ink) }
            IconButton(pick) { Icon(painterResource(R.drawable.folder), "Choose another folder", tint = look.ink) }
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            item { Title(name.value) }
            item {
                Row(Modifier.padding(vertical = 16.dp), Arrangement.spacedBy(12.dp)) {
                    Tile("Today", R.drawable.calendar, Modifier.weight(1f)) { aleph.go(Place.Day(LocalDate.now())) }
                    Tile("Notebook", R.drawable.book, Modifier.weight(1f)) { aleph.go(Place.Node(home.home)) }
                }
            }
            if (home.pinned.isNotEmpty()) item { Text("Favorites", color = look.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp, bottom = 4.dp).semantics { heading() }) }
            itemsIndexed(home.pinned) { _, p -> p.id?.let { id -> Line(p.shown, null) { aleph.go(Place.Node(id)) } } }
            item { HorizontalDivider(Modifier.padding(vertical = 10.dp), color = look.rule) }
            item { Line("Calendar", R.drawable.calendar) { aleph.go(Place.Node(home.calendar)) } }
            item { Line("Library", R.drawable.library) { aleph.go(Place.Node(home.library)) } }
            item { Line("Tags", R.drawable.tag) { aleph.go(Place.Node(home.tags)) } }
            item { Line("Properties", R.drawable.list) { aleph.go(Place.Node(home.properties)) } }
        }
    }
}

@Composable
private fun Tile(name: String, icon: Int, modifier: Modifier, open: () -> Unit) {
    val look = LocalLook.current
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(look.card).clickable(role = Role.Button, onClick = open).padding(14.dp), Arrangement.spacedBy(14.dp)) {
        Icon(painterResource(icon), null, tint = look.accent)
        Text(name, color = look.ink, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Line(name: String, icon: Int?, open: () -> Unit) {
    val look = LocalLook.current
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) Icon(painterResource(icon), null, Modifier.padding(end = 14.dp).size(22.dp), tint = look.accent)
        Text(name, color = look.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// --- pages -------------------------------------------------------------------------

/** What is asked of the core: nothing yet, or its answer, which may be that there is no such page. */
private class Asked(val page: Page?)

@Composable
private fun NodePage(aleph: Aleph, id: String) {
    var asked by remember { mutableStateOf<Asked?>(null) }
    LaunchedEffect(id, aleph.read) { asked = runCatching { Asked(Core.pageOf(id)) }.getOrElse { aleph.trouble = it.message; null } }
    Column {
        Bar(aleph)
        asked?.let { a -> if (a.page != null) Outline(aleph, a.page, null) else Text("This isn’t in the workspace any more.", color = LocalLook.current.muted, modifier = Modifier.padding(20.dp)) }
    }
}

private val dayName: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.ENGLISH)
private val dayAndYear: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, MMMM d, yyyy", Locale.ENGLISH)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayPage(aleph: Aleph, start: LocalDate) {
    val look = LocalLook.current
    var shown by rememberSaveable { mutableStateOf(start.toString()) }
    var picking by remember { mutableStateOf(false) }
    val day = LocalDate.parse(shown)
    Column {
        Bar(aleph) {
            IconButton({ shown = day.minusDays(1).toString() }) { Icon(painterResource(R.drawable.left), "Previous day", tint = look.ink) }
            TextButton({ shown = LocalDate.now().toString() }) { Text("Today", color = look.accent) }
            IconButton({ shown = day.plusDays(1).toString() }) { Icon(painterResource(R.drawable.right), "Next day", tint = look.ink) }
            IconButton({ picking = true }) { Icon(painterResource(R.drawable.calendar), "Pick a date", tint = look.ink) }
        }
        key(shown) {
            var asked by remember { mutableStateOf<Asked?>(null) }
            LaunchedEffect(aleph.read) { asked = runCatching { Asked(Core.dayOf(shown)) }.getOrElse { aleph.trouble = it.message; null } }
            val title = day.format(if (day.year == LocalDate.now().year) dayName else dayAndYear)
            asked?.let { a ->
                if (a.page != null) Outline(aleph, a.page, title)
                else Column(Modifier.padding(horizontal = 20.dp)) {
                    Title(title)
                    Text(if (day == LocalDate.now()) "Nothing today yet." else "Nothing on this day.", color = look.muted, modifier = Modifier.padding(top = 16.dp))
                }
            }
        }
    }
    if (picking) {
        val state = rememberDatePickerState(day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog({ picking = false }, confirmButton = {
            TextButton({
                state.selectedDateMillis?.let { shown = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString() }
                picking = false
            }) { Text("Go") }
        }) { DatePicker(state) }
    }
}

/** A row as it is drawn: where it stands, so that one node in two places opens in one. */
private class Line(val at: String, val node: Node, val depth: Int, val loops: Boolean)

@Composable
private fun Outline(aleph: Aleph, page: Page, title: String?) {
    val look = LocalLook.current
    val node = page.node
    var open by rememberSaveable(node.id) { mutableStateOf(listOf<String>()) }
    val under = remember(node.id) { mutableStateMapOf<String, List<Node>>() }
    // The rows open now are asked for again when the workspace is read again.
    LaunchedEffect(open, page) {
        for (id in open.map { it.substringAfterLast('/') }.toSet()) runCatching { under[id] = Core.rowsOf(id) }.onFailure { aleph.trouble = it.message }
    }
    val lines = buildList {
        fun add(rows: List<Node>, at: String, depth: Int, above: Set<String>) {
            for (n in rows) {
                val here = "$at/${n.id}"
                val loops = n.id in above
                add(Line(here, n, depth, loops))
                if (here in open && !loops) under[n.id]?.let { add(it, here, depth + 1, above + n.id) }
            }
        }
        add(page.rows, node.id, 0, setOf(node.id))
    }
    LazyColumn(Modifier.fillMaxSize(), rememberLazyListState()) {
        item(key = "head") {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 14.dp)) {
                if (page.path.isNotEmpty()) Text(page.path.joinToString(" › ") { it.title }, color = look.muted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.StartEllipsis, modifier = Modifier.clickable(onClickLabel = "Open ${page.path.last().title}") { page.path.last().id?.let { aleph.go(Place.Node(it)) } }.padding(vertical = 4.dp))
                if (title != null) Title(title)
                else if (node.kind == "code") NodeText(node, MaterialTheme.typography.bodyLarge, aleph)
                else Text(textOf(node, aleph), color = look.ink, fontFamily = Serif, fontWeight = FontWeight.SemiBold, fontSize = 25.sp, lineHeight = 32.sp, modifier = Modifier.semantics { heading() })
                Tags(node.tags, aleph)
                node.searchLine?.let { Text(it, color = look.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp)) }
                if (node.aliases.isNotEmpty()) Text("Also ${node.aliases.joinToString(", ")}", color = look.muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp))
                node.note?.let { Text(it, color = look.muted, modifier = Modifier.padding(top = 6.dp)) }
                Pictures(node, aleph)
                if (node.fields.isNotEmpty()) Fields(node.fields, aleph)
            }
        }
        itemsIndexed(lines, key = { _, l -> l.at }) { _, l ->
            NodeRow(l.node, l.depth, l.at in open, aleph, if (l.loops) null else { { open = if (l.at in open) open - l.at else open + l.at } })
        }
        if (page.named.isNotEmpty()) {
            item(key = "named") {
                HorizontalDivider(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp), color = look.rule)
                Text("Mentioned in", color = look.muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp).semantics { heading() })
            }
            itemsIndexed(page.named, key = { _, n -> "named/${n.id}" }) { _, n -> NodeRow(n, 0, false, aleph, null) }
        }
        item(key = "foot") { Box(Modifier.height(32.dp)) }
    }
}

// --- search ------------------------------------------------------------------------

@Composable
private fun SearchPage(aleph: Aleph) {
    val look = LocalLook.current
    val focus = remember { FocusRequester() }
    var found by remember { mutableStateOf<List<Node>?>(null) }
    var fresh by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) { if (fresh) focus.requestFocus(); fresh = false }
    LaunchedEffect(aleph.words, aleph.read) {
        delay(120)
        found = if (aleph.words.isBlank()) null else runCatching { Core.find(aleph.words) }.getOrElse { aleph.trouble = it.message; null }
    }
    Column {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(aleph::back) { Icon(painterResource(R.drawable.back), "Back", tint = look.ink) }
            OutlinedTextField(aleph.words, { aleph.words = it }, Modifier.weight(1f).padding(end = 8.dp).focusRequester(focus), placeholder = { Text("Search nodes…") }, singleLine = true, shape = RoundedCornerShape(24.dp), keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search), trailingIcon = {
                if (aleph.words.isNotEmpty()) IconButton({ aleph.words = "" }) { Icon(painterResource(R.drawable.close), "Clear", tint = look.muted) }
            })
        }
        val all = found
        if (all == null || all.isEmpty()) Text(if (all == null) "Nodes whose text, other names or note hold the words you type appear here." else "No node holds “${aleph.words.trim()}”. Try fewer words, or the start of a word.", color = look.muted, modifier = Modifier.padding(20.dp))
        else LazyColumn(Modifier.fillMaxSize()) { itemsIndexed(all, key = { _, n -> n.id }) { _, n -> NodeRow(n, 0, false, aleph, null) } }
    }
}

// --- capture -----------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Capture(aleph: Aleph, close: () -> Unit) {
    val look = LocalLook.current
    var words by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var task by rememberSaveable { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val add = {
        if (!sending && (words.isNotBlank() || note.isNotBlank())) {
            sending = true
            aleph.capture(words, note, task) { failure = it; sending = false; if (it == null) close() }
        }
    }
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = look.ground) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 16.dp).imePadding(), Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(words, { words = it }, Modifier.fillMaxWidth().focusRequester(focus), label = { Text("Capture") }, keyboardOptions = KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { add() }, maxLines = 6)
            OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Note") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions { add() }, maxLines = 3)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clickable(role = Role.Checkbox) { task = !task }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(task, { task = it })
                    Text("Task", color = look.ink)
                }
                Button(add, enabled = !sending && (words.isNotBlank() || note.isNotBlank())) { Text("Add") }
            }
            Text(failure ?: "Lands under today. #words become tags.", color = if (failure != null) look.danger else look.muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}
