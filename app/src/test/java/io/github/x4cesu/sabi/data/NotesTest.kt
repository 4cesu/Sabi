package io.github.x4cesu.sabi.data

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.x4cesu.sabi.FakeSecrets
import io.github.x4cesu.sabi.kit.*
import io.github.x4cesu.sabi.domain.MAX_ITEM
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NotesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var now = Instant.parse("2026-12-27T04:00:00Z")
    private val clock = object : TimeSource {
        override fun now(): Instant = now
        override fun zone(): ZoneId = ZoneId.of("Asia/Manila")
    }
    private val database = Room.inMemoryDatabaseBuilder(context, NoteDatabase::class.java).allowMainThreadQueries().build()
    private val notes by lazy { Notes(database, PlainVault(File(folder.root, "files")), clock) }

    @After
    fun close() = database.close()

    private fun lines(id: Long) = runBlocking { notes.read().itemsOf(id).map { it.text } }
    private fun item(text: String) = runBlocking { notes.read().items.single { it.text == text }.id }

    private suspend fun refused(block: suspend () -> Unit): String {
        try {
            block()
        } catch (e: AppException) {
            return e.message.orEmpty()
        }
        fail("Should be refused")
        return ""
    }

    @Test
    fun `words go to the note, and to a new one when it is gone, archived or full`() = runBlocking {
        val id = notes.add(0, "gatas, itlog")
        assertEquals(id, notes.add(id, "tapos tinapay"))
        assertEquals(listOf("Gatas", "Itlog", "Tinapay"), lines(id))
        assertEquals("gatas, itlog\ntapos tinapay", notes.read().note(id)?.said)
        assertEquals("noise makes no line", id, notes.add(id, "um"))
        assertEquals("and no empty note", 0, notes.add(0, "um"))
        notes.archive(id, true)
        val second = notes.add(id, "kape")
        assertNotEquals(id, second)
        notes.saveText(second, "", List(MAX_ITEMS) { "$it" }.joinToString("\n"), true)
        val third = notes.add(second, "asukal")
        assertEquals(listOf("Asukal"), lines(third))
        notes.delete(third)
        assertNotEquals(third, notes.add(third, "asin"))
    }

    @Test
    fun `lines are changed, split, joined, moved and deleted, and each can be undone`() = runBlocking {
        val id = notes.add(0, "gatas at itlog, tinapay, kape")
        val start = notes.read().items
        val split = notes.split(item("Gatas at itlog"))
        assertEquals(listOf("Gatas", "Itlog", "Tinapay", "Kape"), lines(id))
        split.run()
        assertEquals(start, notes.read().items)
        val join = notes.joinWithAbove(item("Kape"))
        assertEquals(listOf("Gatas at itlog", "Tinapay kape"), lines(id))
        join.run()
        notes.move(item("Kape"), -1)
        notes.move(item("Kape"), -5)
        assertEquals(listOf("Kape", "Gatas at itlog", "Tinapay"), lines(id))
        notes.changeItem(item("Kape"), "Kape\n\n Asukal ")
        assertEquals(listOf("Kape", "Asukal", "Gatas at itlog", "Tinapay"), lines(id))
        val gone = notes.changeItem(item("Asukal"), "  ")
        assertEquals(3, lines(id).size)
        gone.run()
        assertEquals(listOf("Kape", "Asukal", "Gatas at itlog", "Tinapay"), lines(id))
        assertTrue(refused { notes.joinWithAbove(item("Kape")) }.contains("above"))
        assertTrue(refused { notes.changeItem(999, "x") }.contains("deleted"))
    }

    @Test
    fun `new words come last, long lines keep every word, and undo keeps what was said since`() = runBlocking {
        val id = notes.add(0, "a1, b2, c3, d4")
        notes.tick(item("A1"), true)
        notes.tick(item("B2"), true)
        val undo = notes.removeTicked(id)
        notes.add(id, "eggs")
        assertEquals(listOf("C3", "D4", "Eggs"), lines(id))
        undo.run()
        assertTrue(notes.read().note(id)!!.said.endsWith("eggs"))
        val long = List(200) { "word$it" }.joinToString(" ")
        notes.changeItem(item("Eggs"), long)
        assertEquals(long, lines(id).filter { it.startsWith("word") }.joinToString(" "))
        val (plain) = notes.saveText(0, "", long, checklist = false)
        assertEquals(long, lines(plain).joinToString(" "))
    }

    @Test
    fun `undo never makes a note too long for a backup`() = runBlocking {
        val (id) = notes.saveText(0, "", List(MAX_ITEMS) { "n$it" }.joinToString("\n"), true)
        val undo = notes.deleteItem(item("n5"))
        assertEquals(id, notes.add(id, "one more"))
        assertTrue(refused { undo.run() }.contains("lines"))
        assertEquals(MAX_ITEMS, lines(id).size)
    }

    @Test
    fun `changing the text keeps the ticks of lines that stay`() = runBlocking {
        val (id) = notes.saveText(0, " Trip ", "Socks\nMap\nMap\n", checklist = true)
        notes.tick(notes.read().itemsOf(id)[1].id, true)
        notes.saveText(id, "Trip", "Map\nHat\nMap\n" + "x".repeat(MAX_ITEM + 5), checklist = true)
        assertEquals(listOf("Map" to true, "Hat" to false, "Map" to false), notes.read().itemsOf(id).take(3).map { it.text to it.done })
        assertEquals(5, notes.read().items.size)
        notes.removeTicked(id)
        assertEquals(4, notes.read().items.size)
        assertTrue(refused { notes.saveText(0, "", " \n ", true) }.contains("Write"))
        val undo = notes.delete(id)
        assertEquals(NoteData(), notes.read())
        undo.run()
        assertEquals(4, lines(id).size)
    }

    @Test
    fun `pinned notes come first, then the newest, and archived ones not at all`() = runBlocking {
        val ids = List(3) { now = now.plusSeconds(60); notes.add(0, "note $it") }
        notes.pin(ids[0], true)
        notes.archive(ids[1], true)
        assertEquals(listOf(ids[0], ids[2]), notes.read().shown(archived = false).map { it.id })
        assertEquals("Note 0", notes.read().let { it.nameOf(it.notes[0]) })
    }

    @Test
    fun `a reminder comes once at its time, with what is still open`() = runBlocking {
        val id = notes.add(0, "gatas, itlog")
        assertTrue(refused { notes.remind(id, LocalDateTime.of(2026, 12, 27, 12, 0)) }.contains("still to come"))
        notes.remind(id, LocalDateTime.of(2026, 12, 27, 15, 0))
        notes.tick(item("Gatas"), true)
        val at = Instant.parse("2026-12-27T07:00:00Z")
        val source = NoteReminders(notes, clock)
        assertEquals(at, source.nextAfter(now))
        assertEquals(emptyList<Notice>(), source.between(now, at.minusSeconds(1)))
        val notice = source.between(now, at).single()
        assertEquals("Gatas" to "Itlog", notice.title to notice.text)
        assertEquals("not on the lock screen", "Reminder for a note", notice.lockScreenText)
        assertEquals(emptyList<Notice>(), source.between(at, at.plusSeconds(60)))
        assertEquals(setOf(notice.tag), source.stillTrue(setOf(notice.tag, "x")))
        notes.archive(id, true)
        assertEquals(emptySet<String>(), source.stillTrue(setOf(notice.tag)))
        assertEquals(null, source.nextAfter(now))
    }

    @Test
    fun `a backup comes back the same, and impossible data is refused`() = runBlocking {
        val id = notes.add(0, "gatas, " + "a".repeat(MAX_ITEM + 20))
        notes.paint(id, Tint.BLUE)
        notes.remind(id, LocalDateTime.of(2026, 12, 28, 8, 0))
        notes.saveText(0, "Plain", "One\nTwo", checklist = false)
        val settings = SettingsRepository(PreferenceDataStoreFactory.create { File(folder.root, "s.preferences_pb") })
        settings.update { it.copy(started = true) }
        val backups = Backups(context, notes, settings, clock, FakeSecrets())
        val file = File(folder.root, "x.sabi")
        backups.save(Uri.fromFile(file), "secret")
        val good = notes.read()
        notes.deleteAll()
        assertTrue(backups.pick(Uri.fromFile(file)))
        backups.restore(backups.openPicked("secret"))
        assertEquals(good, notes.read())

        fun check(data: NoteData) = notes.check(Json.encodeToJsonElement(NoteData.serializer(), data), 1)
        check(good)
        listOf(
            good.copy(notes = good.notes + good.notes), good.copy(notes = good.notes.map { it.copy(remindAt = "2026-12-28T08:00:00.5") }), good.copy(notes = good.notes.map { it.copy(remindAt = "2999-12-28T08:00") }),
            good.copy(notes = good.notes.map { it.copy(title = "x".repeat(200)) }), good.copy(items = good.items.map { it.copy(text = " ") }), good.copy(items = good.items.map { it.copy(id = 0) }),
        ).forEach { bad -> assertThrows(IllegalArgumentException::class.java) { check(bad) } }
        assertEquals("a line without its note is left out", 2, (notes.check(Json.encodeToJsonElement(NoteData.serializer(), good.copy(notes = good.notes.drop(1))), 1)).summary[1].second.toInt())
    }
}
