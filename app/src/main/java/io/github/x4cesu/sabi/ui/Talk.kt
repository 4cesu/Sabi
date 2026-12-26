package io.github.x4cesu.sabi.ui

import android.util.Log
import io.github.x4cesu.sabi.data.Notes
import io.github.x4cesu.sabi.kit.Settings
import io.github.x4cesu.sabi.kit.SettingsRepository
import io.github.x4cesu.sabi.speech.Dictation
import io.github.x4cesu.sabi.speech.SpeechEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** The page id that turns the microphone on. */
const val TALK_AT_ONCE = 1L
/** For [Talk.target]: the note on the Speak tab, which starts with the first words. */
const val DRAFT = 0L
private const val DRAFT_NOTE = "draft"
private const val EXPLAINED = "speech_explained"

val Settings.draft: Long get() = extras[DRAFT_NOTE]?.toLongOrNull() ?: 0
/** The user knows that the speech service may use the internet. */
val Settings.speechExplained: Boolean get() = isOn(EXPLAINED)
fun Settings.explained() = with(EXPLAINED, true)

/** Everything that is said or typed is stored at once, in the order it came. It lives as long as the app, so leaving a page loses nothing. */
class Talk(engine: SpeechEngine, private val notes: Notes, private val settings: SettingsRepository, scope: CoroutineScope) {
    val dictation = Dictation(engine, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) { add(target, it) }

    /** Set by the Talk shortcut. The Speak tab turns the microphone on, if the user allowed that before. */
    val wanted = MutableStateFlow(false)

    /** The note that gets what is said. */
    var target = DRAFT

    /** From a note that is full or gone to the new one that its words started. */
    private val moved = HashMap<Long, Long>()
    private val work = Channel<suspend () -> Unit>(Channel.UNLIMITED)

    init {
        scope.launch { for (job in work) job() }
    }

    fun add(to: Long, said: String) {
        work.trySend {
            try {
                val note = if (to == DRAFT) settings.current().draft else moved[to] ?: to
                val now = notes.add(note, said)
                if (to == DRAFT && now != note) settings.update { it.with(DRAFT_NOTE, now) }
                // The note was full or gone, so the words started a new one.
                if (to != DRAFT && now != note && now != 0L) {
                    moved[to] = now
                    dictation.report("This note is full or was put away. Your words are in a new note.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Talk", "Could not store what was said", e)
                dictation.report("Could not save: \"$said\". Check that the phone has free space.")
            }
        }
    }

    /** Waits for the last words, so that they are deleted too. */
    suspend fun settle() {
        val done = CompletableDeferred<Unit>()
        work.send { done.complete(Unit) }
        done.await()
    }

    /** The next words start a new note. */
    fun finishDraft() {
        dictation.stopNow()
        work.trySend { settings.update { it.with(DRAFT_NOTE, 0) } }
    }
}
