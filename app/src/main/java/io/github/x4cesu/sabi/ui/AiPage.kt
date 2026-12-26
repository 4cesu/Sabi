package io.github.x4cesu.sabi.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.x4cesu.sabi.ai.rememberAiKeys
import io.github.x4cesu.sabi.data.*
import io.github.x4cesu.sabi.domain.*
import io.github.x4cesu.sabi.kit.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The AI only makes a suggestion. The note changes when the user saves it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiPage(data: NoteData, id: Long) {
    val app = LocalApp.current
    val ai = app.container.ai
    val scope = rememberCoroutineScope()
    val note = data.note(id) ?: return SubPage("", app::back) { EmptyText("This was deleted.") }
    val keys = rememberAiKeys()
    // Ticked lines are done, so they are not sent, and stay as they are.
    val (done, open) = data.itemsOf(id).partition { note.checklist && it.done }
    var job by rememberSaveable { mutableStateOf(AiJob.SORT) }
    var wish by rememberText()
    var title by rememberText(note.title)
    var answer by rememberText()
    var asked by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var work by remember { mutableStateOf<Job?>(null) }

    fun ask() {
        problem = null
        asked = "Asking"
        work = scope.launch {
            try {
                val reply = readAiNote(ai.ask(aiOrder(job, wish.trim()), open.joinToString("\n") { it.text }) { asked = "Asking ${it.label}" })
                if (reply == null) {
                    problem = "The answer could not be read. Try again."
                } else {
                    if (note.title.isEmpty()) title = reply.title.take(MAX_NAME)
                    answer = reply.lines.joinToString("\n")
                }
            } catch (e: AppException) {
                problem = e.message
            } finally {
                asked = null
            }
        }
    }

    FormPage("Ask AI", changed = answer.isNotEmpty()) {
        if (keys.isEmpty()) {
            Text("An AI can sort, correct, shorten or translate this note. You need your own key from an AI service.")
            MainButton("Add a key", Modifier.fillMaxWidth().padding(top = 16.dp)) { app.open("ai_keys") }
            return@FormPage
        }
        if (answer.isNotEmpty()) {
            Hint("This is a suggestion. An AI can make mistakes, so check it before you save.")
            TextInput("Title (optional)", title, Modifier.padding(top = 12.dp)) { title = it }
            LongInput("One thing on each line", answer, Modifier.padding(top = 12.dp)) { answer = it }
            MainButton("Save", Modifier.fillMaxWidth().padding(top = 16.dp), answer.isNotBlank()) {
                val lines = listOf(answer) + done.map { it.text }
                app.act(app::back) { app.container.notes.saveText(id, title, lines.joinToString("\n"), note.checklist || job == AiJob.SORT).second }
            }
            QuietButton("Try something else", Modifier.padding(top = 12.dp)) { answer = "" }
            return@FormPage
        }
        if (open.isEmpty()) return@FormPage EmptyText("Every line is ticked, so there is nothing to ask about.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { AiJob.entries.forEach { Chip(it.label, job == it) { if (asked == null) job = it } } }
        if (job == AiJob.OTHER) LongInput("What should it do?", wish, Modifier.padding(top = 12.dp), lines = 2, max = 500) { wish = it }
        val receiver = (keys.firstOrNull { it.isReady(System.currentTimeMillis()) } ?: keys.first()).receiver
        Hint(
            "Sends ${if (open.size == 1) "1 line" else "${open.size} lines"} to $receiver" + (if (keys.size > 1) ", or to your next key if that one cannot answer. " else ". ") + "Do not send what must stay private.",
            Modifier.padding(top = 12.dp),
        )
        Problem(problem)
        val now = asked
        if (now == null) {
            MainButton("Ask", Modifier.fillMaxWidth().padding(top = 16.dp), job != AiJob.OTHER || wish.isNotBlank(), ::ask)
        } else {
            Text("$now\u2026", Modifier.padding(top = 16.dp), style = type.titleMedium)
            QuietButton("Stop", Modifier.padding(top = 10.dp)) { work?.cancel() }
        }
        if (problem != null) QuietButton("Open AI keys", Modifier.padding(top = 12.dp)) { app.open("ai_keys") }
    }
}
