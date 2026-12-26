package io.github.x4cesu.sabi.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.x4cesu.sabi.data.*
import io.github.x4cesu.sabi.kit.*
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

private const val PAGE = 50
private val MORNING = LocalTime.of(8, 0)
private val EVENING = LocalTime.of(20, 0)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotesScreen(data: NoteData) {
    val app = LocalApp.current
    val wide = LocalWide.current
    var text by rememberText()
    var archived by rememberSaveable { mutableStateOf(false) }
    var shownCount by rememberSaveable(text, archived) { mutableIntStateOf(PAGE) }
    var picked by rememberSaveable { mutableLongStateOf(0) }
    val found = remember(data, text, archived) {
        val wanted = text.trim()
        data.shown(archived).filter { note -> wanted.isEmpty() || note.title.contains(wanted, true) || note.said.contains(wanted, true) || data.itemsOf(note.id).any { it.text.contains(wanted, true) } }
    }
    val chosen = found.firstOrNull { it.id == picked } ?: found.firstOrNull()
    TabPage("Notes") {
        TwoColumns({
            TextInput("Search", text) { text = it }
            FlowRow(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(8.dp)) {
                Chip("Notes", !archived) { archived = false }
                Chip("Archive", archived) { archived = true }
            }
            if (found.isEmpty()) EmptyText(if (text.isNotBlank()) "Nothing found." else if (archived) "Archived notes come here." else "No notes yet. Tap Speak and say what is on your mind.")
            found.take(shownCount).forEach { note -> key(note.id) { NoteItem(data, note, wide && note.id == chosen?.id) { if (wide) picked = note.id else app.open("note", note.id) } } }
            if (found.size > shownCount) QuietButton("Show more", Modifier.padding(top = 12.dp)) { shownCount += PAGE }
        }, { if (wide && chosen != null) key(chosen.id) { NoteDetails(data, chosen) } })
    }
}

@Composable
private fun NoteItem(data: NoteData, note: NoteRow, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 58.dp).padding(vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (note.tint != Tint.NONE) Dot(note.tint)
        Column(Modifier.weight(1f)) {
            Text(data.nameOf(note), color = if (selected && colors.main != colors.ink) colors.main else colors.ink, style = type.titleMedium)
            Hint(listOfNotNull(countText(note, data.itemsOf(note.id)), reminderText(note, rememberNow())).joinToString(". "))
        }
        if (note.pinned) Icon(AppIcons.Pin, "Pinned", Modifier.size(22.dp), colors.soft)
    }
    Line()
}

/** Everything that is still open, from all notes. */
@Composable
fun TodoScreen(data: NoteData) {
    val app = LocalApp.current
    var shownCount by rememberSaveable { mutableIntStateOf(PAGE) }
    val open = data.shown(archived = false).filter { it.checklist }.mapNotNull { note -> data.itemsOf(note.id).filter { !it.done }.takeIf { it.isNotEmpty() }?.let { note to it } }
    TabPage("To do") {
        if (open.isEmpty()) EmptyText("Nothing to do. What you say or write shows up here until you tick it off.")
        var left = shownCount
        open.forEach { (note, items) ->
            if (left <= 0) return@forEach
            val shown = items.take(left)
            left -= shown.size
            key(note.id) {
                Row(Modifier.fillMaxWidth().clickable { app.open("note", note.id) }.heightIn(min = 48.dp).padding(top = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    if (note.tint != Tint.NONE) Dot(note.tint)
                    Text(note.title.ifEmpty { "Note of ${dateOf(note.created)}" }, Modifier.weight(1f), style = type.titleLarge)
                    Icon(AppIcons.Next, null, tint = colors.soft)
                }
                shown.forEach { item -> key(item.id) { LineRow(item, true) { app.open("item", item.id) } } }
            }
        }
        if (open.sumOf { it.second.size } > shownCount) QuietButton("Show more", Modifier.padding(top = 12.dp)) { shownCount += PAGE }
    }
}

@Composable
fun NotePage(data: NoteData, id: Long) {
    val app = LocalApp.current
    val note = data.note(id)
    SubPage("", app::back) { if (note == null) EmptyText("This note was deleted.") else NoteDetails(data, note) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NoteDetails(data: NoteData, note: NoteRow) {
    val app = LocalApp.current
    val store = app.container.notes
    val context = LocalContext.current
    val items = data.itemsOf(note.id)
    var adding by rememberSaveable { mutableStateOf(false) }
    var painting by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        if (note.tint != Tint.NONE) Dot(note.tint)
        Text(note.title.ifEmpty { "Note" }, Modifier.weight(1f), style = type.headlineMedium)
        RoundIcon(if (note.pinned) AppIcons.PinOff else AppIcons.Pin, if (note.pinned) "Take the pin off" else "Pin to the top") { app.inTurn { store.pin(note.id, !note.pinned) } }
    }
    Hint(listOfNotNull(countText(note, items), reminderText(note, rememberNow()), "Archived".takeIf { note.archived }).joinToString(". "))
    if (!note.archived) {
        if (adding) {
            Spacer(Modifier.height(12.dp))
            SpeakPanel(note.id)
            TypeRow(note.id)
            QuietButton("Close the microphone", Modifier.padding(top = 10.dp)) { adding = false }
        } else {
            FlowRow(Modifier.padding(top = 14.dp), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(10.dp)) {
                MainButton("Add by voice") { adding = true }
                QuietButton("Change text") { app.open("write", note.id) }
            }
        }
    }
    Column(Modifier.padding(top = 10.dp)) { items.forEach { item -> key(item.id) { LineRow(item, note.checklist) { app.open("item", item.id) } } } }
    if (items.isEmpty()) EmptyText("There is nothing in this note.")
    Section("More for this note") {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!note.archived && items.isNotEmpty()) QuietButton("Ask AI") { app.open("ai", note.id) }
            if (!note.archived) QuietButton("Reminder") { app.open("remind", note.id) }
            QuietButton("Color") { painting = true }
            if (items.isNotEmpty()) QuietButton("Share") { share(context, shareText(data, note)) }
            if (note.said.isNotEmpty()) QuietButton("What I said") { app.open("said", note.id) }
            if (note.checklist && items.any { it.done }) {
                QuietButton("Untick all") { app.act { store.untickAll(note.id) } }
                QuietButton("Remove ticked") { app.act { store.removeTicked(note.id) } }
            }
            QuietButton(if (note.archived) "Take out of archive" else "Archive") { app.act { store.archive(note.id, !note.archived) } }
            QuietButton("Delete", danger = true) { app.act({ app.close("note", note.id) }) { store.delete(note.id) } }
        }
    }
    if (painting) PickDialog("Color", Tint.entries, note.tint, { it.label }, { painting = false }) { tint -> app.act { store.paint(note.id, tint) } }
}

/** The whole note as text. */
@Composable
fun WritePage(data: NoteData, id: Long) {
    val app = LocalApp.current
    val note = data.note(id)
    if (id != 0L && note == null) return Gone()
    val startText = remember { data.itemsOf(id).joinToString("\n") { it.text } }
    var title by rememberText(note?.title.orEmpty())
    var text by rememberText(startText)
    var checklist by rememberSaveable { mutableStateOf(note?.checklist != false) }
    FormPage(if (id == 0L) "Write a note" else "Change text", changed = title != note?.title.orEmpty() || text != startText || checklist != (note?.checklist != false)) {
        Segments(listOf(true, false), checklist, { if (it) "Checklist" else "Plain note" }) { checklist = it }
        TextInput("Title (optional)", title, Modifier.padding(top = 12.dp)) { title = it }
        LongInput(if (checklist) "One thing on each line" else "Your note", text, Modifier.padding(top = 12.dp)) { text = it }
        MainButton("Save", Modifier.fillMaxWidth().padding(top = 16.dp)) {
            var saved = id
            app.act({ app.back(); if (id == 0L) app.open("note", saved) }) {
                val (new, undo) = app.container.notes.saveText(id, title, text, checklist)
                saved = new
                undo
            }
        }
    }
}

@Composable
private fun Gone() = SubPage("", LocalApp.current::back) { EmptyText("This was deleted.") }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemPage(data: NoteData, id: Long) {
    val app = LocalApp.current
    val store = app.container.notes
    val item = data.items.firstOrNull { it.id == id } ?: return Gone()
    val all = data.itemsOf(item.noteId)
    val place = all.indexOfFirst { it.id == id }
    // Splitting or joining changes the words, and then the box starts again from them.
    key(item.text) {
        var text by rememberText(item.text)
        val changed = text != item.text
        FormPage("Line ${place + 1} of ${all.size}", changed) {
            LongInput("Words", text, lines = 3) { text = it }
            Hint("Press Enter between two things to split them into lines.", Modifier.padding(top = 6.dp))
            MainButton("Save", Modifier.fillMaxWidth().padding(top = 16.dp)) { if (changed) app.act(app::back) { store.changeItem(id, text) } else app.back() }
            if (!changed) {
                FlowRow(Modifier.padding(top = 20.dp), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(10.dp)) {
                    if (place > 0) {
                        QuietButton("Move up") { app.inTurn { store.move(id, -1) } }
                        QuietButton("Join with the line above") { app.act(app::back) { store.joinWithAbove(id) } }
                    }
                    if (place < all.size - 1) QuietButton("Move down") { app.inTurn { store.move(id, 1) } }
                    QuietButton("Delete line", danger = true) { app.act(app::back) { store.deleteItem(id) } }
                }
                if (place > 0) Hint("Above it: ${all[place - 1].text}", Modifier.padding(top = 12.dp))
            }
        }
    }
}

/** Nothing that was said is lost, whatever happened to the lines. */
@Composable
fun SaidPage(data: NoteData, id: Long) {
    val app = LocalApp.current
    val note = data.note(id) ?: return Gone()
    SubPage("What I said", app::back) {
        Hint("Your own words, before they were sorted. Changes to the lines do not change this.")
        SelectionContainer { Text(note.said, Modifier.padding(top = 14.dp)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemindPage(data: NoteData, id: Long) {
    val app = LocalApp.current
    val note = data.note(id) ?: return Gone()
    val now = rememberNow()
    val old = note.remindAt?.let(LocalDateTime::parse)
    val start = remember { old?.takeIf { it > now } ?: now.plusHours(1).truncatedTo(ChronoUnit.HOURS) }
    var moment by rememberText("$start")
    val at = LocalDateTime.parse(moment)
    val today = now.toLocalDate()
    FormPage("Reminder", changed = moment != "$start") {
        NotificationHint("Android blocks notifications from Sabi, so reminders cannot arrive.")
        val quick = listOf(
            "In 1 hour" to now.plusHours(1).truncatedTo(ChronoUnit.MINUTES),
            "Tonight" to today.atTime(EVENING),
            "Tomorrow" to today.plusDays(1).atTime(MORNING),
            "Monday" to today.with(TemporalAdjusters.next(DayOfWeek.MONDAY)).atTime(MORNING),
        ).filter { it.second > now }
        FlowRow(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { quick.forEach { (name, time) -> Chip(name, time == at) { moment = "$time" } } }
        DateRow("Day", at.toLocalDate(), today..LocalDate.of(2150, 12, 31), today) { moment = "${it.atTime(at.toLocalTime())}" }
        TimeRow("Time", at.toLocalTime()) { moment = "${at.toLocalDate().atTime(it)}" }
        Hint("Android may deliver it some minutes late to save battery.", Modifier.padding(top = 8.dp))
        MainButton("Set reminder", Modifier.fillMaxWidth().padding(top = 16.dp)) {
            app.act(app::back) { app.container.notes.remind(id, at).also { app.container.refresh() } }
        }
        if (old != null) QuietButton("Remove reminder", Modifier.padding(top = 12.dp), danger = true) { app.act(app::back) { app.container.notes.remind(id, null).also { app.container.refresh() } } }
    }
}
