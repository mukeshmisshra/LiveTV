package app.livetv.home

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/** Small things the app remembers, such as recently watched channels. */
object Store {
    private lateinit var prefs: SharedPreferences
    fun init(context: Context) {
        prefs = context.getSharedPreferences("store", Context.MODE_PRIVATE)
    }

    private fun list(name: String): List<String> =
        JSONArray(prefs.getString(name, "[]")).let { a -> List(a.length()) { a.getString(it) } }
    private fun save(name: String, value: List<String>) = prefs.edit().putString(name, JSONArray(value).toString()).apply()

    val recents: List<String> get() = list("recents")

    fun watched(c: Channel) = save("recents", (listOf(c.key) + (recents - c.key)).take(20))

    /** Minutes watched per channel, faded to today. */
    val minutes: Map<String, Double> get() {
        val saved = JSONObject(prefs.getString("minutes", "{}")!!)
        return Habits.faded(saved.keys().asSequence().associateWith { saved.getDouble(it) }, today() - prefs.getLong("minutesDay", today()))
    }
    fun addMinutes(key: String, more: Double) =
        prefs.edit().putString("minutes", JSONObject(Habits.add(minutes, key, more)).toString()).putLong("minutesDay", today()).apply()
    private fun today() = System.currentTimeMillis() / 86_400_000

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> option(name: String, first: T): T = (prefs.all[name] as T?) ?: first
    fun setOption(name: String, value: Any) = prefs.edit().apply { if (value is Boolean) putBoolean(name, value) else putInt(name, value as Int) }.apply()

    fun etag(file: String): String? = prefs.getString("etag:$file", null)
    fun setEtag(file: String, value: String?) = prefs.edit().putString("etag:$file", value).apply()
}
