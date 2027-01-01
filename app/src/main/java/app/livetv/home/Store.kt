package app.livetv.home

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Small things the app remembers, such as recently watched channels. */
object Store {
    private lateinit var prefs: SharedPreferences
    /** The app's own folder on the phone. */
    lateinit var folder: File private set
    fun init(context: Context) {
        prefs = context.getSharedPreferences("store", Context.MODE_PRIVATE)
        folder = context.filesDir
    }

    /** What each profile has for itself. Everything else is the same for all of them. */
    private val PERSONAL = setOf("recents", "minutes", "minutesDay", "mine", "hidden", "onlyMine", "rows", "hiddenRows", "language", "textSize")
    /** Added to the names of what is [PERSONAL]; "" for the first profile, and as long as there is none. */
    private var place = ""
    private fun at(name: String) = if (name in PERSONAL) name + place else name
    private val readAgain = mutableListOf<() -> Unit>()
    /** For what keeps a value of its own: it has to follow when the profile changes. */
    fun onTurn(read: () -> Unit) { readAgain += read }
    fun turnTo(place: String) { this.place = place; readAgain.forEach { it() } }
    fun wipe(place: String) = prefs.edit().apply { for (name in PERSONAL) remove(name + place) }.apply()

    fun list(name: String): List<String> =
        JSONArray(prefs.getString(at(name), "[]")).let { a -> List(a.length()) { a.getString(it) } }
    fun save(name: String, value: List<String>) = prefs.edit().putString(at(name), JSONArray(value).toString()).apply()

    val recents: List<String> get() = list("recents")

    fun watched(c: Channel) = save("recents", (listOf(c.key) + (recents - c.key)).take(20))

    /** Minutes watched per channel, faded to today. */
    val minutes: Map<String, Double> get() {
        val saved = JSONObject(prefs.getString(at("minutes"), "{}")!!)
        return Habits.faded(saved.keys().asSequence().associateWith { saved.getDouble(it) }, today() - prefs.getLong(at("minutesDay"), today()))
    }
    fun addMinutes(key: String, more: Double) =
        prefs.edit().putString(at("minutes"), JSONObject(Habits.add(minutes, key, more)).toString()).putLong(at("minutesDay"), today()).apply()
    private fun today() = System.currentTimeMillis() / 86_400_000

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> option(name: String, first: T): T = (prefs.all[at(name)] as T?) ?: first
    fun setOption(name: String, value: Any) = prefs.edit().apply { at(name).let { if (value is Boolean) putBoolean(it, value) else putInt(it, value as Int) } }.apply()

    fun etag(file: String): String? = prefs.getString("etag:$file", null)
    fun setEtag(file: String, value: String?) = prefs.edit().putString("etag:$file", value).apply()
}
