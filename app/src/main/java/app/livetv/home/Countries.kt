package app.livetv.home

import java.util.Locale

/** The countries in the world list, told from a channel's id: "BBCNews.uk@SouthAsia". */
object Countries {
    private val FIRST = listOf("IN", "NP", "BD", "PK", "LK", "US", "GB", "CA", "AU", "AE")

    fun of(c: Channel): String? = c.id.substringBefore('@').substringAfterLast('.', "").takeIf { it.length == 2 }?.uppercase()?.let { if (it == "UK") "GB" else it }

    fun name(code: String, language: String): String = Locale("", code).getDisplayCountry(Locale(language))

    /** India and countries many people know someone in first, then by name. */
    private val order = compareBy<String?>({ it == null }, { FIRST.indexOf(it).let { i -> if (i < 0) 99 else i } }, { it?.let { code -> name(code, "en") } })

    fun all(channels: List<Channel>): List<String> = channels.mapNotNullTo(LinkedHashSet(), ::of).sortedWith(order)

    /** Country by country, so the next channel in the player is usually from the same one. */
    fun order(channels: List<Channel>): List<Channel> {
        val byCountry = channels.groupBy(::of)
        return byCountry.keys.sortedWith(order).flatMap { byCountry.getValue(it).sortedBy { c -> c.name.lowercase() } }
    }
}
