package io.github.x4cesu.sabi.speech

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi

/** Android's own speech service. Sabi gets only the text, never the sound. */
class AndroidSpeech(private val context: Context) : SpeechEngine {
    private var recognizer: SpeechRecognizer? = null
    /** Languages that work without internet, asked once each time the microphone goes on. */
    private var offline: Boolean? = null

    override val isThere get() = SpeechRecognizer.isRecognitionAvailable(context)

    override fun listen(language: Language, onHeard: (Heard) -> Unit) {
        val speech = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also { recognizer = it }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.tag)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Written commas help to separate things.
            intent.putExtra(RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_QUALITY)
        }
        fun go(offline: Boolean) {
            // It may have been closed while the question about languages was open.
            if (recognizer !== speech) return
            speech.setRecognitionListener(Listener(offline, onHeard))
            speech.startListening(intent.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, offline))
        }
        val known = offline
        if (known != null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) go(known == true)
        else askOffline(speech, intent, language) {
            // Some services answer twice. Listening twice at the same time fails.
            if (offline == null && recognizer === speech) {
                offline = it
                go(it)
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun askOffline(speech: SpeechRecognizer, intent: Intent, language: Language, onAnswer: (Boolean) -> Unit) {
        speech.checkRecognitionSupport(intent, context.mainExecutor, object : RecognitionSupportCallback {
            override fun onSupportResult(support: RecognitionSupport) = onAnswer(support.installedOnDeviceLanguages.any { it.equals(language.tag, ignoreCase = true) })
            // Not every service can answer this. Then it is asked to listen as usual.
            override fun onError(error: Int) = onAnswer(false)
        })
    }

    override fun finish() {
        recognizer?.stopListening()
    }

    override fun close() {
        recognizer?.destroy()
        recognizer = null
        offline = null
    }

    private class Listener(private val offline: Boolean, private val onHeard: (Heard) -> Unit) : RecognitionListener {
        private fun textIn(results: Bundle?) = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

        override fun onReadyForSpeech(params: Bundle?) = onHeard(Heard.Ready(offline))
        override fun onRmsChanged(rmsdB: Float) = onHeard(Heard.Level(rmsdB))
        override fun onPartialResults(partialResults: Bundle?) = onHeard(Heard.Partial(textIn(partialResults)))
        override fun onResults(results: Bundle?) = onHeard(Heard.Final(textIn(results)))
        override fun onError(error: Int) = onHeard(Heard.Failed(error))
        override fun onBeginningOfSpeech() = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}
