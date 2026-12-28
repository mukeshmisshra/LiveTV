package app.livetv.home

import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent

/** From the microphone to a playing channel. */
object Speak {
    fun listen(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
        // Hindi, which also understands English names; newer phones switch to English for a whole English sentence.
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
        .putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, arrayListOf("hi-IN", "en-IN"))
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        .putExtra(RecognizerIntent.EXTRA_PROMPT, say("Say, for example: Play Aaj Tak", "जैसे बोलें: आज तक चलाओ", "जेना बाजू: आज तक चलाउ"))

    fun heard(data: Intent?): List<String> = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS).orEmpty()

    /** Starts the channel at once. False when nothing suitable exists. */
    fun play(context: Context, heard: List<String>): Boolean {
        val best = Catalog.best(Repo.channels.value, Health::rank)
        val elsewhere = Repo.elsewhere.value.mapValues { Catalog.best(it.value, Health::rank) }
        val wish = Voice.clear(best, heard, elsewhere, Health::rank)
            ?: Voice.guess(best, heard, Health::rank)
        when (wish) {
            is Voice.Play -> PlayerActivity.open(context, wish.queue, wish.index)
            Voice.Resume -> PlayerActivity.open(context, Repo.byKey(Store.recents).ifEmpty { best }, 0)
            null -> return false
        }
        return true
    }
}
