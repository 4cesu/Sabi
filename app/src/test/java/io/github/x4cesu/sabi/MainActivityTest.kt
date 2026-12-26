package io.github.x4cesu.sabi

import android.Manifest
import androidx.compose.ui.test.hasContentDescription
import io.github.x4cesu.sabi.speech.Heard
import org.robolectric.Shadows.shadowOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
abstract class ScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    protected val notes get() = rule.activity.container.notes
    protected fun data() = runBlocking { notes.read() }

    protected fun waitFor(text: String) = try {
        rule.waitUntilAtLeastOneExists(hasText(text, substring = true), 10_000)
    } catch (e: ComposeTimeoutException) {
        val shown = rule.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes().map { node -> node.config.filter { it.key.name in setOf("Text", "EditableText") }.map { it.value } }
        throw AssertionError("\"$text\" is missing. Shown: $shown", e)
    }

    protected fun tap(text: String) {
        val button = (hasText(text) or hasContentDescription(text)) and hasClickAction()
        rule.waitUntilAtLeastOneExists(button, 10_000)
        rule.onAllNodes(button).onFirst().apply { runCatching { performScrollTo() } }.performClick()
    }

    /** The button in the form, not the title or the tab behind it. */
    protected fun tapLast(text: String) {
        rule.onAllNodes(hasText(text) and hasClickAction()).onLast().performScrollTo().performClick()
        rule.waitForIdle()
    }

    protected fun type(label: String, text: String) {
        val field = hasSetTextAction() and hasText(label, substring = true)
        rule.waitUntilAtLeastOneExists(field, 10_000)
        rule.onAllNodes(field).onFirst().performScrollTo().performTextInput(text)
        rule.waitForIdle()
    }

    protected val engine get() = (rule.activity.application as TestSabiApplication).engine

    protected fun start() {
        tap("Start")
        waitFor("Tap and talk")
    }

    protected fun turn(qualifiers: String) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        rule.activityRule.scenario.onActivity { it.onConfigurationChanged(it.applicationContext.resources.configuration) }
        rule.waitForIdle()
    }

    protected fun mic(label: String) = rule.onNode(hasContentDescription(label)).performScrollTo().performClick()

    protected fun talk() {
        shadowOf(rule.activity.application).grantPermissions(Manifest.permission.RECORD_AUDIO)
        mic("Start listening")
        if (rule.onAllNodes(hasText("Turn on the microphone")).fetchSemanticsNodes().isNotEmpty()) tap("Turn on the microphone")
        rule.waitUntil(10_000) { engine.listens > 0 }
    }

    protected fun hear(heard: Heard) {
        rule.runOnUiThread { engine.say(heard) }
        rule.waitForIdle()
    }

    protected fun lines(count: Int) = rule.waitUntil(10_000) { data().items.size == count }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 36], qualifiers = "w360dp-h700dp")
class PhoneTest : ScreenTest() {
    @Test
    fun `what is said becomes lines, which can be split, ticked and found again`() {
        start()
        talk()
        hear(Heard.Ready(offline = false))
        waitFor("Listening in Filipino")
        waitFor("may use the internet")
        hear(Heard.Partial("bili ng gatas"))
        waitFor("bili ng gatas")
        hear(Heard.Final("bili ng gatas at itlog tapos bayad ng kuryente"))
        lines(2)
        mic("Stop listening")
        hear(Heard.Final("tawagan si Mama"))
        lines(3)
        waitFor("Tap and talk")
        rule.onNode(hasContentDescription("Split Bili ng gatas at itlog")).performScrollTo().performClick()
        lines(4)
        // The message with Undo may cover it, so this is no real tap.
        rule.onNode(hasContentDescription("Itlog")).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitUntil(10_000) { data().items.singleOrNull { it.done }?.text == "Itlog" }
        rule.onNode(hasText("Done") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        waitFor("How it works")
        tap("To do")
        waitFor("Bayad ng kuryente")
        rule.onAllNodes(hasText("Itlog")).assertCountEquals(0)
        assertEquals("bili ng gatas at itlog tapos bayad ng kuryente\ntawagan si Mama", data().notes.single().said)
    }

    @Test
    fun `words for a full note all go to one new note`() {
        start()
        val full = runBlocking { notes.saveText(0, "Full", List(300) { "n$it" }.joinToString("\n"), true).first }
        val talk = rule.activity.container.talk
        rule.runOnUiThread { listOf("gatas", "itlog", "kape").forEach { talk.add(full, it) } }
        lines(303)
        assertEquals(2, data().notes.size)
    }

    @Test
    fun `leaving the page turns the microphone off and keeps the words`() {
        start()
        talk()
        hear(Heard.Partial("maglaba"))
        rule.onNode(hasText("Notes") and hasClickAction()).performClick()
        lines(1)
        assertEquals(1, engine.closed)
    }

    @Test
    fun `typing works without a speech service, and the reason is told`() {
        engine.isThere = false
        start()
        mic("Start listening")
        waitFor("no speech service")
        type("Or type here", "laba, plantsa")
        tap("Add")
        lines(2)
        waitFor("2 things")
    }

    @Test
    fun `a note is written, changed and gets a reminder`() {
        start()
        tap("Notes")
        rule.onNode(hasText("Write a note") and hasClickAction()).performClick()
        type("Title (optional)", "Trip")
        type("One thing on each line", "Socks\nMap")
        tap("Save")
        lines(2)
        waitFor("2 of 2 left")
        tapLast("Map")
        tap("Move up")
        rule.waitUntil(10_000) { data().items.first().text == "Map" }
        tap("Back")
        tap("Reminder")
        tap("Tomorrow")
        tap("Set reminder")
        rule.waitUntil(10_000) { data().notes.single().remindAt?.endsWith("T08:00") == true }
        waitFor("Reminder: ")
    }

    @Test
    fun `a key is added, the AI suggests, and the note changes only on save`() {
        start()
        runBlocking { notes.add(0, "gatas at itlog") }
        val app = rule.activity.application as TestSabiApplication
        val answer = { text: String -> 200 to """{"choices":[{"message":{"content":"$text"}}]}""" }
        app.aiAnswers += 200 to """{"data":[{"id":"gemini-9-flash-lite"}]}"""
        app.aiAnswers += answer("OK")
        app.aiAnswers += answer("""{\"title\":\"Bibilhin\",\"lines\":[\"Gatas\",\"Itlog\"]}""")
        tap("Notes")
        tap("Gatas at itlog")
        tap("Ask AI")
        tap("Add a key")
        tap("Add a key")
        type("API key", "abc")
        tap("Test and save")
        waitFor("Ready, asked first")
        tap("Back")
        tap("Ask")
        waitFor("suggestion")
        assertEquals(1, data().items.size)
        tap("Save")
        lines(2)
        assertEquals("Bibilhin", data().notes.single().title)
        assertEquals("generativelanguage.googleapis.com", android.net.Uri.parse(app.aiAsked.last()).host)
    }

    @Test
    fun `turning the device keeps one bar and what was typed`() {
        start()
        repeat(2) {
            turn("w900dp-h400dp-land")
            turn("w360dp-h700dp-port")
        }
        rule.onAllNodes(hasText("More") and hasClickAction()).assertCountEquals(1)
        type("Or type here", "half a thou")
        turn("w900dp-h400dp-land")
        waitFor("half a thou")
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1000dp-h700dp")
class TabletTest : ScreenTest() {
    @Test
    fun `a tablet shows the notes and one of them side by side`() {
        start()
        runBlocking {
            notes.add(0, "gatas, itlog")
            notes.saveText(0, "Work", "Report", checklist = false)
        }
        tap("Notes")
        waitFor("Work")
        waitFor("Add by voice")
        tap("Gatas")
        waitFor("Itlog")
    }
}
