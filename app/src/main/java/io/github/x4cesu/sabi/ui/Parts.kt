package io.github.x4cesu.sabi.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.x4cesu.sabi.data.*
import io.github.x4cesu.sabi.domain.canSplit
import io.github.x4cesu.sabi.kit.*
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.delay

/** Changes while the app stays open. */
@Composable
fun rememberNow(): LocalDateTime {
    val time = LocalApp.current.container.time
    val now by produceState(LocalDateTime.ofInstant(time.now(), time.zone())) {
        while (true) {
            value = LocalDateTime.ofInstant(time.now(), time.zone())
            delay(30_000)
        }
    }
    return now
}

val Tint.color: Color
    get() = when (this) {
        Tint.NONE -> Color.Transparent
        Tint.YELLOW -> Color(0xFFE5B100)
        Tint.RED -> Color(0xFFE0564B)
        Tint.GREEN -> Color(0xFF3E9B62)
        Tint.BLUE -> Color(0xFF3F86D9)
        Tint.PURPLE -> Color(0xFF9565D6)
    }

@Composable
fun Dot(tint: Tint, modifier: Modifier = Modifier) = Box(modifier.size(14.dp).background(tint.color, CircleShape))

fun momentText(at: LocalDateTime, today: LocalDate) = "${dayText(at.toLocalDate(), today)}, ${clockText(at.toLocalTime())}"

fun reminderText(note: NoteRow, now: LocalDateTime): String? = note.remindAt?.let(LocalDateTime::parse)?.let { "${if (it > now) "Reminder" else "Reminded"}: ${momentText(it, now.toLocalDate())}" }

/** "2 of 5 left", or how many lines a plain note has. */
fun countText(note: NoteRow, items: List<ItemRow>): String {
    val left = items.count { !it.done }
    return when {
        !note.checklist -> if (items.size == 1) "1 line" else "${items.size} lines"
        items.isEmpty() -> "Nothing in it"
        left == 0 -> "All done"
        else -> "$left of ${items.size} left"
    }
}

/** One line of a note. A tap on the words opens it. */
@Composable
fun LineRow(item: ItemRow, checklist: Boolean, onOpen: () -> Unit) {
    val app = LocalApp.current
    val notes = app.container.notes
    Row(Modifier.fillMaxWidth().heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically) {
        if (checklist) {
            val shape = RoundedCornerShape(8.dp)
            Box(
                Modifier.size(48.dp).toggleable(item.done, role = Role.Checkbox) { on -> app.inTurn { notes.tick(item.id, on) } }.semantics { contentDescription = item.text }.padding(10.dp)
                    .background(if (item.done) colors.main else Color.Transparent, shape).border(2.5.dp, if (item.done) colors.main else colors.soft, shape),
                Alignment.Center,
            ) { if (item.done) Icon(AppIcons.Check, null, tint = colors.onMain) }
        }
        Text(
            item.text, Modifier.weight(1f).clickable(onClickLabel = "Change", onClick = onOpen).padding(start = if (checklist) 6.dp else 0.dp, top = 14.dp, bottom = 14.dp),
            if (item.done) colors.soft else colors.ink, textDecoration = if (item.done) TextDecoration.LineThrough else null, style = type.titleMedium,
        )
        if (checklist && !item.done && canSplit(item.text)) RoundIcon(AppIcons.Split, "Split ${item.text}") { app.act { notes.split(item.id) } }
    }
    Line()
}

@Composable
fun LongInput(label: String, value: String, modifier: Modifier = Modifier, lines: Int = 6, max: Int = MAX_TEXT, onChange: (String) -> Unit) =
    OutlinedTextField(value, { onChange(it.take(max)) }, modifier.fillMaxWidth(), label = { Text(label) }, minLines = lines, shape = RoundedCornerShape(12.dp))

fun shareText(data: NoteData, note: NoteRow): String {
    val lines = data.itemsOf(note.id).map { if (!note.checklist) it.text else if (it.done) "\u2713 ${it.text}" else "- ${it.text}" }
    return (listOf(note.title).filter(String::isNotEmpty) + lines).joinToString("\n")
}

fun share(context: Context, text: String) =
    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share"))
