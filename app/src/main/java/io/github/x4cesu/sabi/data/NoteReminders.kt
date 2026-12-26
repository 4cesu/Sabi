package io.github.x4cesu.sabi.data

import io.github.x4cesu.sabi.kit.Notice
import io.github.x4cesu.sabi.kit.Page
import io.github.x4cesu.sabi.kit.ReminderSource
import io.github.x4cesu.sabi.kit.TimeSource
import java.time.Instant
import java.time.LocalDateTime

/** One reminder for a note, at the time the user chose. */
class NoteReminders(private val notes: Notes, private val time: TimeSource) : ReminderSource {
    private class Plan(val tag: String, val at: Instant, val note: NoteRow)

    private suspend fun plans(data: NoteData): List<Plan> = data.notes.filter { !it.archived }.mapNotNull { note ->
        note.remindAt?.let { Plan("note:${note.id}:$it", LocalDateTime.parse(it).atZone(time.zone()).toInstant(), note) }
    }

    override suspend fun between(from: Instant, to: Instant): List<Notice> {
        val data = notes.read()
        return plans(data).filter { it.at > from && it.at <= to }.sortedBy { it.at }.map { plan ->
            val lines = data.itemsOf(plan.note.id)
            val left = if (plan.note.checklist) lines.filter { !it.done } else lines
            val text = left.take(SHOWN).joinToString("\n") { it.text } + if (left.size > SHOWN) "\nand ${left.size - SHOWN} more" else ""
            Notice(plan.tag, data.nameOf(plan.note), text.ifEmpty { "Everything is done." }, "Reminder for a note", Page("note", plan.note.id))
        }
    }

    override suspend fun nextAfter(time: Instant): Instant? = plans(notes.read()).map { it.at }.filter { it > time }.minOrNull()

    override suspend fun stillTrue(tags: Set<String>): Set<String> = plans(notes.read()).map { it.tag }.toSet() intersect tags

    private companion object {
        const val SHOWN = 6
    }
}
