package io.github.x4cesu.sabi.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

interface Row { val id: Long }

enum class Tint(val label: String) { NONE("No color"), YELLOW("Yellow"), RED("Red"), GREEN("Green"), BLUE("Blue"), PURPLE("Purple") }

@Serializable
@Entity(tableName = "note")
data class NoteRow(
    @PrimaryKey(autoGenerate = true) override val id: Long = 0, val title: String = "",
    /** False for a plain note, which has lines but nothing to tick. */
    val checklist: Boolean = true,
    val tint: Tint = Tint.NONE,
    /** Exactly what was heard or typed, one line for each time. */
    val said: String = "",
    val pinned: Boolean = false, val archived: Boolean = false,
    /** Local date and time, such as 2026-12-28T15:00. */
    val remindAt: String? = null,
    val created: Long, val changed: Long,
) : Row

@Serializable
@Entity(tableName = "item", indices = [Index("noteId")])
data class ItemRow(@PrimaryKey(autoGenerate = true) override val id: Long = 0, val noteId: Long, val text: String, val place: Int, val done: Boolean = false) : Row

@Dao
interface NoteDao {
    @Query("SELECT * FROM note ORDER BY id") fun notes(): Flow<List<NoteRow>>
    @Query("SELECT * FROM item ORDER BY place, id") fun items(): Flow<List<ItemRow>>
    @Query("SELECT * FROM note ORDER BY id") suspend fun readNotes(): List<NoteRow>
    @Query("SELECT * FROM item ORDER BY place, id") suspend fun readItems(): List<ItemRow>
    @Upsert suspend fun put(row: NoteRow): Long
    @Upsert suspend fun put(row: ItemRow): Long
    @Query("DELETE FROM note WHERE id = :id") suspend fun deleteNote(id: Long)
    @Query("DELETE FROM item WHERE id = :id") suspend fun deleteItem(id: Long)
}

@Database([NoteRow::class, ItemRow::class], version = 1)
abstract class NoteDatabase : RoomDatabase() {
    abstract fun notes(): NoteDao

    companion object {
        fun create(context: Context) = Room.databaseBuilder(context, NoteDatabase::class.java, "notes.db").build()
    }
}
