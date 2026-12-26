package io.github.x4cesu.sabi.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.x4cesu.sabi.Brand
import io.github.x4cesu.sabi.ai.rememberAiKeys
import io.github.x4cesu.sabi.data.*
import io.github.x4cesu.sabi.kit.*
import io.github.x4cesu.sabi.language
import io.github.x4cesu.sabi.speech.Language
import io.github.x4cesu.sabi.speech.Listening
import io.github.x4cesu.sabi.with

/** Talk on top, and the words become lines below it. They are stored at once. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpeakScreen(data: NoteData, atOnce: Boolean) {
    val app = LocalApp.current
    val talk = app.container.talk
    if (atOnce) {
        LaunchedEffect(Unit) {
            talk.wanted.value = true
            app.home()
        }
        return
    }
    val note = data.note(LocalSettings.current.draft)?.takeIf { !it.archived }
    val items = note?.let { data.itemsOf(it.id) }.orEmpty()
    TabPage("Speak") {
        BackupHint(data.notes.size > 1)
        TwoColumns({
            SpeakPanel(DRAFT)
            TypeRow(DRAFT)
        }, {
            if (note == null) {
                Section("How it works") {
                    Hint("Say \"bili ng gatas tapos bayad ng kuryente\". You get two lines: Bili ng gatas, and Bayad ng kuryente.")
                    Hint("Pauses, commas, \"tapos\", \"saka\" and \"then\" start a new line.", Modifier.padding(top = 8.dp))
                }
            } else {
                Section(if (items.size == 1) "1 thing" else "${items.size} things") {
                    items.forEach { item -> key(item.id) { LineRow(item, note.checklist) { app.open("item", item.id) } } }
                }
                FlowRow(Modifier.padding(top = 16.dp), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(10.dp)) {
                    MainButton("Done") {
                        talk.finishDraft()
                        app.say("Saved in Notes")
                    }
                    if (rememberAiKeys().isNotEmpty()) QuietButton("Tidy with AI") { talk.dictation.stopNow(); app.open("ai", note.id) }
                    QuietButton("What I said") { app.open("said", note.id) }
                    QuietButton("Delete", danger = true) {
                        talk.dictation.stopNow()
                        app.act { talk.settle(); app.container.notes.delete(note.id) }
                    }
                }
                Hint("Every line is already saved. Done starts a new note.", Modifier.padding(top = 8.dp))
            }
        })
    }
}

@Composable
fun TypeRow(target: Long) {
    val talk = LocalApp.current.container.talk
    var text by rememberText()
    LongInput("Or type here", text, Modifier.padding(top = 14.dp), lines = 1, max = 5_000) { text = it }
    if (text.isNotBlank()) {
        MainButton("Add", Modifier.fillMaxWidth().padding(top = 10.dp)) {
            talk.add(target, text)
            text = ""
        }
    }
}

private fun mayListen(context: Context) = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

/** The microphone. It goes off when this leaves the screen. */
@Composable
fun SpeakPanel(target: Long) {
    val app = LocalApp.current
    val talk = app.container.talk
    val context = LocalContext.current
    val view = LocalView.current
    val settings by rememberUpdatedState(LocalSettings.current)
    val state by talk.dictation.state.collectAsStateWithLifecycle()
    var explaining by rememberSaveable { mutableStateOf(false) }
    var refused by rememberSaveable { mutableStateOf(false) }
    fun start() {
        talk.target = target
        talk.dictation.start(settings.language)
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        refused = !allowed
        if (allowed) start()
    }
    fun begin() = when {
        state.on -> talk.dictation.stop()
        talk.dictation.isThere && !settings.speechExplained -> explaining = true
        talk.dictation.isThere && !mayListen(context) -> ask.launch(Manifest.permission.RECORD_AUDIO)
        else -> {
            refused = false
            start()
        }
    }
    val wanted by talk.wanted.collectAsStateWithLifecycle()
    LaunchedEffect(wanted) {
        if (!wanted) return@LaunchedEffect
        talk.wanted.value = false
        if (!state.on) begin()
    }
    DisposableEffect(target) { onDispose { talk.dictation.stopNow() } }
    DisposableEffect(view, state.on) {
        view.keepScreenOn = state.on
        onDispose { view.keepScreenOn = false }
    }
    // Yellow in both themes, so everything on it uses the light colors.
    AppTheme(dark = false) {
        CompositionLocalProvider(LocalContentColor provides colors.ink) {
            Column(Modifier.fillMaxWidth().background(colors.highlight, RoundedCornerShape(18.dp)).padding(18.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                if (explaining) {
                    Explanation { explaining = false; app.set { it.explained() }; if (mayListen(context)) start() else ask.launch(Manifest.permission.RECORD_AUDIO) }
                    return@Column
                }
                Words(state, settings.language)
                MicButton(state, ::begin)
                if (!state.on) {
                    if (refused) {
                        Hint("Sabi may not use the microphone yet. You can allow it in Android's settings, or type instead.", color = colors.bad)
                        QuietButton("Open settings") { context.startActivity(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) }
                    }
                    Segments(Language.entries, settings.language, { it.label }) { language -> app.set { it.with(language) } }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Explanation(onAgree: () -> Unit) {
    Text("Before you talk", Modifier.align(Alignment.Start), style = type.titleLarge)
    Text("${Brand.NAME} uses the speech service of your phone to turn your voice into text. That service may send the sound over the internet. It has its own privacy rules.")
    Text("${Brand.NAME} keeps only the text, never the sound. The microphone is on only while this screen says so.")
    MainButton("Turn on the microphone", Modifier.fillMaxWidth(), onClick = onAgree)
}

@Composable
private fun Words(state: Listening, language: Language) {
    val title = when {
        state.stopping -> "Getting the last words"
        state.on && state.ready -> "Listening in ${language.label}"
        state.on -> "One moment"
        state.problem != null -> state.problem
        else -> "Tap and talk"
    }
    Text(title, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, textAlign = TextAlign.Center, style = type.titleMedium)
    if (!state.on) return
    if (state.partial.isNotEmpty()) Text("\u201C${state.partial}\u201D", textAlign = TextAlign.Center, style = type.headlineSmall)
    if (state.ready) Hint(if (state.offline) "The sound stays on this device" else "The speech service may use the internet", color = colors.ink)
}

/** The ring around it grows with the voice. */
@Composable
private fun MicButton(state: Listening, onClick: () -> Unit) {
    val ring = colors.main
    Box(contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(124.dp)) { if (state.on) drawCircle(ring.copy(alpha = .25f), size.minDimension / 2 * (.8f + .2f * state.level)) }
        Box(Modifier.size(92.dp).clip(CircleShape).background(ring).clickable(!state.stopping, role = Role.Button, onClick = onClick), Alignment.Center) {
            Icon(if (state.on) AppIcons.Stop else AppIcons.Mic, if (state.on) "Stop listening" else "Start listening", Modifier.size(42.dp), colors.highlight)
        }
    }
}
