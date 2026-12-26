package io.github.x4cesu.sabi.speech

import android.speech.SpeechRecognizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Language(val label: String, val tag: String) { FILIPINO("Filipino", "fil-PH"), ENGLISH("English", "en-US") }

sealed interface Heard {
    /** [offline] means that the sound stays on this device. */
    data class Ready(val offline: Boolean) : Heard
    data class Level(val decibels: Float) : Heard
    data class Partial(val text: String) : Heard
    data class Final(val text: String) : Heard
    data class Failed(val code: Int) : Heard
}

/** The speech service of the phone. It hears one phrase and then stops by itself. Used on the main thread only. */
interface SpeechEngine {
    val isThere: Boolean
    fun listen(language: Language, onHeard: (Heard) -> Unit)
    /** Ends the phrase. Its text still arrives. */
    fun finish()
    fun close()
}

data class Listening(
    val on: Boolean = false, val ready: Boolean = false, val stopping: Boolean = false, val partial: String = "", val level: Float = 0f, val offline: Boolean = false,
    /** Why it stopped, in plain words. */
    val problem: String? = null,
)

/** Keeps listening through pauses, one phrase after the other, until it is stopped. Used on the main thread only. */
class Dictation(private val engine: SpeechEngine, private val scope: CoroutineScope, private val onPhrase: (String) -> Unit) {
    private val _state = MutableStateFlow(Listening())
    val state = _state.asStateFlow()
    val isThere get() = engine.isThere

    private var language = Language.FILIPINO
    private var silences = 0
    private var retries = 0
    /** Answers of an earlier phrase have an old number and are ignored. */
    private var phrase = 0
    private var waiting: Job? = null

    fun start(language: Language) {
        if (_state.value.on) return
        if (!engine.isThere) return fail(NO_SERVICE)
        this.language = language
        silences = 0
        retries = 0
        _state.value = Listening(on = true)
        listen()
    }

    /** The last words may take a moment to arrive. */
    fun stop() {
        if (!_state.value.on || _state.value.stopping) return
        _state.update { it.copy(stopping = true) }
        waiting?.cancel()
        engine.finish()
        waiting = scope.launch {
            delay(LAST_WORDS_MILLIS)
            end()
        }
    }

    /** For when the app leaves the screen: the microphone goes off at once, and what was understood so far is kept. */
    fun stopNow() {
        if (_state.value.on) end()
    }

    fun report(problem: String) = _state.update { it.copy(problem = problem) }

    private fun listen() {
        val mine = ++phrase
        engine.listen(language) { if (mine == phrase) hear(it) }
    }

    private fun hear(heard: Heard) {
        when (heard) {
            is Heard.Ready -> _state.update { it.copy(ready = true, offline = heard.offline) }
            is Heard.Level -> _state.update { it.copy(level = ((heard.decibels + 2) / 12).coerceIn(0f, 1f)) }
            is Heard.Partial -> if (heard.text.isNotBlank()) _state.update { it.copy(partial = heard.text) }
            is Heard.Final -> {
                // Some services leave the last answer empty.
                val text = heard.text.ifBlank { _state.value.partial }
                _state.update { it.copy(partial = "", level = 0f) }
                if (text.isNotBlank()) {
                    silences = 0
                    retries = 0
                    onPhrase(text)
                } else silences++
                goOn()
            }
            is Heard.Failed -> failed(heard.code)
        }
    }

    private fun failed(code: Int) {
        keepPartial()
        when {
            _state.value.stopping -> end()
            code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                silences++
                goOn()
            }
            // The service was still busy with the phrase before.
            code in PASSING && retries < MAX_RETRIES -> {
                retries++
                // A new connection does not have the trouble of the old one.
                engine.close()
                again(RETRY_MILLIS)
            }
            else -> fail(problemOf(code, language))
        }
    }

    private fun goOn() = when {
        _state.value.stopping -> end()
        silences >= MAX_SILENCES -> fail(QUIET)
        else -> again(0)
    }

    private fun again(after: Long) {
        phrase++
        waiting?.cancel()
        waiting = scope.launch {
            delay(after)
            listen()
        }
    }

    private fun keepPartial() {
        val text = _state.value.partial
        _state.update { it.copy(partial = "") }
        if (text.isNotBlank()) {
            silences = 0
            onPhrase(text)
        }
    }

    private fun end() = fail(null)

    private fun fail(problem: String?) {
        keepPartial()
        phrase++
        waiting?.cancel()
        engine.close()
        _state.value = Listening(problem = problem)
    }

    companion object {
        const val MAX_SILENCES = 3
        const val MAX_RETRIES = 3
        const val RETRY_MILLIS = 400L
        const val LAST_WORDS_MILLIS = 2_500L
        const val QUIET = "Stopped, because it was quiet. Your words are saved."
        const val NO_SERVICE = "This phone has no speech service. You can type instead, or install one such as Speech Services by Google."
        private val PASSING = setOf(SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_CLIENT, SpeechRecognizer.ERROR_SERVER_DISCONNECTED)

        fun problemOf(code: Int, language: Language) = when (code) {
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_SERVER_DISCONNECTED ->
                "The speech service could not be reached. Check the internet, or type instead."
            SpeechRecognizer.ERROR_AUDIO -> "The microphone could not be used. Another app may be using it."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "The speech service may not use the microphone. Allow it in Android's settings."
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "The speech service needs a break. Try again in a minute, or type instead."
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                "The speech service does not have ${language.label} ready. Choose the other language, or type instead."
            else -> "The speech service stopped. Try again, or type instead."
        }
    }
}
