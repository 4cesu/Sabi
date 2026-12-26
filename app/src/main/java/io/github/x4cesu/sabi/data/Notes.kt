package io.github.x4cesu.sabi.data

import androidx.room.withTransaction
import io.github.x4cesu.sabi.domain.*
import io.github.x4cesu.sabi.kit.*
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

const val MAX_ITEMS = 300
/** For a whole note as text. */
const val MAX_TEXT = 40_000
private const val MAX_ROWS = 200_000
val DATES = LocalDate.of(2000, 1, 1)..LocalDate.of(2150, 12, 31)
private val json = Json { encodeDefaults = true }

@Serializable
data class NoteData(val notes: List<NoteRow> = emptyList(), val items: List<ItemRow> = emptyList()) {
    private val byNote by lazy { items.groupBy { it.noteId } }
    fun note(id: Long) = notes.firstOrNull { it.id == id }
    fun itemsOf(id: Long): List<ItemRow> = byNote[id].orEmpty()

    /** Pinned first, then what changed last. */
    fun shown(archived: Boolean) = notes.filter { it.archived == archived }.sortedWith(compareBy<NoteRow> { !it.pinned }.thenByDescending { it.changed }.thenByDescending { it.id })

    /** A note without a title is called after its first line. */
    fun nameOf(note: NoteRow): String = note.title.ifEmpty { itemsOf(note.id).firstOrNull()?.text?.lineSequence()?.first()?.take(MAX_NAME) ?: "Empty note" }

    /** Room can deliver one table a moment before the other. */
    fun clean(): NoteData = notes.map { it.id }.toSet().let { known -> copy(items = items.filter { it.noteId in known }) }
}

/** Every change to notes. Each one happens completely or not at all. */
class Notes(private val database: NoteDatabase, override val vault: FileVault, private val time: TimeSource) : BackupStore {
    private val dao = database.notes()

    val all: Flow<NoteData> = combine(dao.notes(), dao.items()) { notes, items -> NoteData(notes, items).clean() }

    suspend fun read(): NoteData = database.withTransaction { NoteData(dao.readNotes(), dao.readItems()).clean() }

    /** Undo puts back only the rows this change touched, so later changes to other rows stay. */
    private suspend fun edit(message: String, change: suspend (NoteData) -> Unit): Undo {
        val (before, after) = database.withTransaction {
            val old = read()
            change(old)
            old to read()
        }
        return Undo(message) {
            database.withTransaction {
                // Words may have been added since. Those stay in what was said.
                val said = read().notes.associate { it.id to it.said }
                takeBack(before.notes, after.notes, dao::deleteNote) { dao.put(it.copy(said = said[it.id] ?: it.said)) }
                takeBack(before.items, after.items, dao::deleteItem) { dao.put(it) }
                if (read().items.groupBy { it.noteId }.values.any { it.size > MAX_ITEMS }) throw AppException("Can't undo. The note would have more than $MAX_ITEMS lines.")
            }
        }
    }

    private suspend fun <T : Row> takeBack(before: List<T>, after: List<T>, delete: suspend (Long) -> Unit, put: suspend (T) -> Unit) {
        val old = before.associateBy { it.id }
        after.filter { it.id !in old }.forEach { delete(it.id) }
        (before - after.toSet()).forEach { put(it) }
    }

    private fun now() = time.now().toEpochMilli()
    private fun NoteData.need(id: Long) = note(id) ?: throw AppException("This note was deleted.")
    private fun NoteData.needItem(id: Long) = items.firstOrNull { it.id == id } ?: throw AppException("This line was deleted.")

    /** Writes the lines of a note in this order. Lines that are gone from the list are deleted. */
    private suspend fun arrange(old: NoteData, note: NoteRow, rows: List<ItemRow>) {
        if (rows.size > MAX_ITEMS) throw AppException("A note can have up to $MAX_ITEMS lines.")
        val kept = rows.map { it.id }.toSet()
        old.itemsOf(note.id).filter { it.id !in kept }.forEach { dao.deleteItem(it.id) }
        rows.forEachIndexed { place, row -> dao.put(row.copy(noteId = note.id, place = place)) }
        dao.put(note.copy(changed = now()))
    }

    /**
     * Adds what was said or typed to a note, and returns the note it went to. That is a new one when [id] is gone,
     * put away or full, because nothing that was said may be lost.
     */
    suspend fun add(id: Long, said: String): Long = database.withTransaction {
        val text = said.trim().take(MAX_TEXT)
        val data = read()
        val old = data.note(id)?.takeIf { !it.archived }
        val lines = if (old?.checklist == false) asLine(text) else tidy(text)
        if (lines.isEmpty()) return@withTransaction old?.id ?: 0
        val fits = old != null && data.itemsOf(old.id).size + lines.size <= MAX_ITEMS
        val note = if (old != null && fits) old else NoteRow(created = now(), changed = now()).let { it.copy(id = dao.put(it)) }
        val start = (data.itemsOf(note.id).maxOfOrNull { it.place } ?: -1) + 1
        lines.take(MAX_ITEMS).forEachIndexed { index, line -> dao.put(ItemRow(noteId = note.id, text = line, place = start + index)) }
        dao.put(note.copy(said = (note.said + "\n" + text).trim().takeLast(MAX_TEXT), changed = now()))
        note.id
    }

    suspend fun tick(id: Long, done: Boolean): Undo? {
        edit("") { old -> dao.put(old.needItem(id).copy(done = done)) }
        return null
    }

    /** [text] with several lines becomes several items. */
    suspend fun changeItem(id: Long, text: String): Undo {
        val lines = text.lines().map(String::trim).filter(String::isNotEmpty).flatMap(::fit)
        if (lines.isEmpty()) return deleteItem(id)
        return replace(id, lines, if (lines.size == 1) "Line saved" else "Split into ${lines.size}")
    }

    suspend fun split(id: Long): Undo = splitAtAnd(read().needItem(id).text).let { replace(id, it, "Split into ${it.size}") }

    private suspend fun replace(id: Long, lines: List<String>, message: String): Undo = edit(message) { old ->
        val item = old.needItem(id)
        val new = lines.mapIndexed { index, line -> item.copy(id = if (index == 0) item.id else 0, text = line) }
        arrange(old, old.need(item.noteId), old.itemsOf(item.noteId).flatMap { if (it.id == id) new else listOf(it) })
    }

    suspend fun joinWithAbove(id: Long): Undo = edit("Joined") { old ->
        val rows = old.itemsOf(old.needItem(id).noteId)
        val index = rows.indexOfFirst { it.id == id }
        if (index < 1) throw AppException("There is nothing above it.")
        val above = rows[index - 1]
        val text = "${above.text} ${rows[index].text.replaceFirstChar(Char::lowercaseChar)}"
        if (text.length > MAX_ITEM) throw AppException("Together they are too long for one line.")
        arrange(old, old.need(above.noteId), rows.filter { it.id != id }.map { if (it.id == above.id) it.copy(text = text, done = false) else it })
    }

    suspend fun move(id: Long, by: Int): Undo? {
        edit("") { old ->
            val item = old.needItem(id)
            val rows = old.itemsOf(item.noteId).toMutableList()
            val from = rows.indexOfFirst { it.id == id }
            rows.add((from + by).coerceIn(0, rows.size - 1), rows.removeAt(from))
            arrange(old, old.need(item.noteId), rows)
        }
        return null
    }

    suspend fun deleteItem(id: Long): Undo = edit("Line deleted") { old ->
        dao.put(old.need(old.needItem(id).noteId).copy(changed = now()))
        dao.deleteItem(id)
    }

    /** Title and lines as one text. A line that did not change keeps its tick. */
    suspend fun saveText(id: Long, title: String, text: String, checklist: Boolean): Pair<Long, Undo> {
        val lines = text.lines().map(String::trim).filter(String::isNotEmpty)
        val name = title.trim().take(MAX_NAME)
        if (lines.isEmpty() && name.isEmpty()) throw AppException("Write something first.")
        var saved = id
        val undo = edit("Note saved") { old ->
            val note = if (id == 0L) NoteRow(said = lines.joinToString("\n").take(MAX_TEXT), created = now(), changed = now()).let { it.copy(id = dao.put(it)) } else old.need(id)
            saved = note.id
            val free = old.itemsOf(note.id).toMutableList()
            val rows = lines.flatMap(::fit).map { line -> free.firstOrNull { it.text == line }?.also(free::remove) ?: ItemRow(noteId = note.id, text = line, place = 0) }
            arrange(old, note.copy(title = name, checklist = checklist), rows)
        }
        return saved to undo
    }

    /** For small things about a note, which do not move it up in the list. */
    private suspend fun set(id: Long, message: String, change: (NoteRow) -> NoteRow): Undo = edit(message) { old -> dao.put(change(old.need(id))) }

    suspend fun pin(id: Long, on: Boolean) = set(id, if (on) "Pinned to the top" else "Not pinned anymore") { it.copy(pinned = on) }
    suspend fun paint(id: Long, tint: Tint) = set(id, if (tint == Tint.NONE) "Color removed" else "Now ${tint.label.lowercase()}") { it.copy(tint = tint) }
    suspend fun archive(id: Long, on: Boolean) = set(id, if (on) "Note archived" else "Note is back") { it.copy(archived = on) }

    suspend fun remind(id: Long, at: LocalDateTime?): Undo {
        val moment = at?.truncatedTo(ChronoUnit.MINUTES)
        if (moment != null && !moment.atZone(time.zone()).toInstant().isAfter(time.now())) throw AppException("Choose a time that is still to come.")
        return set(id, if (moment == null) "Reminder removed" else "Reminder set") { it.copy(remindAt = moment?.toString()) }
    }

    suspend fun untickAll(id: Long): Undo = edit("Ready to use again") { old -> old.itemsOf(id).filter { it.done }.forEach { dao.put(it.copy(done = false)) } }

    suspend fun removeTicked(id: Long): Undo {
        val count = read().itemsOf(id).count { it.done }
        return edit(if (count == 1) "1 line removed" else "$count lines removed") { old -> old.itemsOf(id).filter { it.done }.forEach { dao.deleteItem(it.id) } }
    }

    suspend fun delete(id: Long): Undo = edit("Note deleted") { old ->
        old.itemsOf(old.need(id).id).forEach { dao.deleteItem(it.id) }
        dao.deleteNote(id)
    }

    suspend fun deleteAll() = replaceWith(NoteData())

    private suspend fun replaceWith(data: NoteData) = database.withTransaction {
        dao.readNotes().forEach { dao.deleteNote(it.id) }
        dao.readItems().forEach { dao.deleteItem(it.id) }
        data.notes.forEach { dao.put(it) }
        data.items.forEach { dao.put(it) }
    }

    // Backup

    override val dataVersion = 1

    override suspend fun snapshot() = Snapshot(json.encodeToJsonElement(NoteData.serializer(), read()), emptySet())

    private class Checked(val data: NoteData) : CheckedData {
        override val files = emptySet<String>()
        override val summary = listOf("Notes" to data.notes.size.toString(), "Lines" to data.items.size.toString(), "Archived" to data.notes.count { it.archived }.toString())
    }

    override fun check(data: JsonElement, version: Int): CheckedData {
        val saved = json.decodeFromJsonElement(NoteData.serializer(), data)
        listOf(saved.notes, saved.items).forEach { rows -> require(rows.size <= MAX_ROWS && rows.all { it.id > 0 } && rows.distinctBy { it.id }.size == rows.size) }
        require(saved.notes.all { it.title.length <= MAX_NAME && it.said.length <= MAX_TEXT + 1 })
        require(saved.items.all { it.text.isNotBlank() && it.text.length <= MAX_ITEM * 2 && it.place >= 0 })
        require(saved.items.groupBy { it.noteId }.values.all { it.size <= MAX_ITEMS })
        // Written the same way everywhere, because the tag of a reminder contains it.
        require(saved.notes.mapNotNull { it.remindAt }.all { LocalDateTime.parse(it).let { at -> at.toLocalDate() in DATES && at.toString() == it } })
        return Checked(saved.clean())
    }

    override suspend fun replaceAll(data: CheckedData, newNames: Map<String, String>) = replaceWith((data as Checked).data)
}
