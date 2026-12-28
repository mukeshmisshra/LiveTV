package app.livetv.home

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Listens for a channel name inside the app, without Google's box in front of it.
 * [done] gets the phone's guesses, best first; [cannot] is called when this phone does not let the app listen by itself.
 */
class Ear(private val context: Context, private val done: (List<String>) -> Unit, private val cannot: () -> Unit) : RecognitionListener {
    private enum class State { OFF, WAIT, ON }
    private var state by mutableStateOf(State.OFF)
    private var words by mutableStateOf("") // understood so far
    private var note by mutableStateOf<String?>(null)
    /** Google's box is open instead. */
    var box by mutableStateOf(false)
    /** 0..1 */
    var loudness by mutableFloatStateOf(0f)
        private set

    /** The microphone is on at this moment. */
    val live get() = state == State.ON || box
    val busy get() = state != State.OFF

    /** What the search boxes show in place of their usual words. */
    val says: String? get() = when {
        live -> words.ifEmpty { say("Listening…", "सुन रहा है…", "सुनि रहल अछि…") }
        busy -> words.ifEmpty { say("One moment…", "एक पल रुकें…", "एक क्षण रुकू…") }
        else -> note
    }

    private var recognizer: SpeechRecognizer? = null
    private val clock = Handler(Looper.getMainLooper())

    fun start() {
        stop()
        note = null; words = ""; loudness = 0f; state = State.WAIT
        clock.postDelayed({ if (state == State.WAIT) fail() }, 5_000) // some phones never answer
        try {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context).also {
                it.setRecognitionListener(this)
                it.startListening(Speak.listen().putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true))
            }
        } catch (e: RuntimeException) { fail() }
    }

    /** Turns the microphone off at once. */
    fun stop() {
        state = State.OFF
        clock.removeCallbacksAndMessages(null)
        recognizer?.destroy(); recognizer = null
    }

    fun forget() { note = null }

    private fun fail() { stop(); cannot() }
    private fun finish(heard: List<String>) {
        stop()
        if (heard.isEmpty()) note = say("Nothing heard", "सुनाई नहीं दिया", "सुनाइ नहि देलक") else done(heard)
    }
    private fun texts(results: Bundle?) = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { it.isNotBlank() }

    override fun onReadyForSpeech(params: Bundle?) {
        state = State.ON
        clock.removeCallbacksAndMessages(null)
        clock.postDelayed({ recognizer?.stopListening() }, LONGEST) // with a television or other people talking it would never end
    }
    override fun onRmsChanged(rms: Float) { loudness = ((rms + 2) / 12).coerceIn(0f, 1f) }
    override fun onPartialResults(results: Bundle?) { texts(results).firstOrNull()?.let { words = it } }
    override fun onEndOfSpeech() {
        state = State.WAIT
        clock.removeCallbacksAndMessages(null)
        clock.postDelayed({ finish(listOf(words).filter { it.isNotEmpty() }) }, 6_000)
    }
    override fun onResults(results: Bundle?) = finish(texts(results).ifEmpty { listOf(words).filter { it.isNotEmpty() } })
    override fun onError(error: Int) = when (error) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> finish(listOf(words).filter { it.isNotEmpty() })
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> { stop(); note = say("No internet connection", "इंटरनेट नहीं है", "इंटरनेट नहि अछि") }
        else -> fail()
    }
    override fun onBeginningOfSpeech() {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEvent(type: Int, params: Bundle?) {}

    private companion object { const val LONGEST = 10_000L }
}
