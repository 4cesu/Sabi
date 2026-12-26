package io.github.x4cesu.sabi.speech

import android.speech.SpeechRecognizer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Says what a test tells it to say. */
class FakeSpeech(override var isThere: Boolean = true) : SpeechEngine {
    var listens = 0
    var closed = 0
    var finished = 0
    var say: (Heard) -> Unit = {}
    override fun listen(language: Language, onHeard: (Heard) -> Unit) {
        listens++
        say = onHeard
    }
    override fun finish() { finished++ }
    override fun close() { closed++ }
}

@OptIn(ExperimentalCoroutinesApi::class)
class DictationTest {
    private val engine = FakeSpeech()
    private val phrases = mutableListOf<String>()
    private fun TestScope.dictation() = Dictation(engine, backgroundScope) { phrases += it }

    @Test
    fun `it listens on through pauses until it is stopped`() = runTest {
        val dictation = dictation()
        dictation.start(Language.FILIPINO)
        engine.say(Heard.Ready(offline = true))
        engine.say(Heard.Partial("bili ng"))
        assertEquals("bili ng", dictation.state.value.partial)
        assertTrue(dictation.state.value.offline)
        engine.say(Heard.Final("bili ng gatas"))
        runCurrent()
        assertEquals(2, engine.listens)
        engine.say(Heard.Final("bayad ng kuryente"))
        runCurrent()
        dictation.stop()
        assertTrue("the last words still come", dictation.state.value.on)
        engine.say(Heard.Final("tawagan si Mama"))
        assertEquals(listOf("bili ng gatas", "bayad ng kuryente", "tawagan si Mama"), phrases)
        assertFalse(dictation.state.value.on)
        assertEquals(1, engine.closed)
        assertEquals(3, engine.listens)
    }

    @Test
    fun `words on screen are kept when the service fails, answers nothing or the app is left`() = runTest {
        val dictation = dictation()
        dictation.start(Language.ENGLISH)
        engine.say(Heard.Partial("one"))
        engine.say(Heard.Final(""))
        runCurrent()
        engine.say(Heard.Partial("two"))
        engine.say(Heard.Failed(SpeechRecognizer.ERROR_NETWORK))
        assertTrue(dictation.state.value.problem.orEmpty().contains("internet"))
        dictation.start(Language.ENGLISH)
        assertNull(dictation.state.value.problem)
        engine.say(Heard.Partial("three"))
        dictation.stopNow()
        dictation.start(Language.ENGLISH)
        engine.say(Heard.Partial("four"))
        dictation.stop()
        advanceTimeBy(Dictation.LAST_WORDS_MILLIS + 1)
        assertFalse(dictation.state.value.on)
        assertEquals(listOf("one", "two", "three", "four"), phrases)
    }

    @Test
    fun `it turns itself off when nobody speaks`() = runTest {
        val dictation = dictation()
        dictation.start(Language.ENGLISH)
        repeat(Dictation.MAX_SILENCES) {
            assertTrue(dictation.state.value.on)
            engine.say(Heard.Failed(SpeechRecognizer.ERROR_SPEECH_TIMEOUT))
            runCurrent()
        }
        assertEquals(Dictation.QUIET, dictation.state.value.problem)
        assertFalse(dictation.state.value.on)
    }

    @Test
    fun `a busy service is tried again, but not for ever`() = runTest {
        val dictation = dictation()
        dictation.start(Language.ENGLISH)
        repeat(Dictation.MAX_RETRIES) {
            engine.say(Heard.Failed(SpeechRecognizer.ERROR_RECOGNIZER_BUSY))
            advanceTimeBy(Dictation.RETRY_MILLIS + 1)
        }
        assertEquals(Dictation.MAX_RETRIES + 1, engine.listens)
        engine.say(Heard.Failed(SpeechRecognizer.ERROR_RECOGNIZER_BUSY))
        assertFalse(dictation.state.value.on)
        assertTrue(dictation.state.value.problem != null)
    }

    @Test
    fun `a late answer of an old phrase is ignored`() = runTest {
        val dictation = dictation()
        dictation.start(Language.ENGLISH)
        val old = engine.say
        old(Heard.Final("once"))
        old(Heard.Final("once"))
        dictation.stopNow()
        old(Heard.Final("once"))
        assertEquals(listOf("once"), phrases)
    }

    @Test
    fun `every problem has a way forward`() = runTest {
        engine.isThere = false
        val dictation = dictation()
        dictation.start(Language.ENGLISH)
        assertEquals(Dictation.NO_SERVICE, dictation.state.value.problem)
        (0..20).forEach { code -> assertTrue(Dictation.problemOf(code, Language.FILIPINO).length > 30) }
        assertTrue(Dictation.problemOf(SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, Language.FILIPINO).contains("Filipino"))
    }
}
