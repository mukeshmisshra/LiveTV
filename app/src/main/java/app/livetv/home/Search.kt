package app.livetv.home

/**
 * Finds a channel from a spoken or typed name in Hindi or English.
 * Vowels vary a lot between "आज तक", "Aaj Tak" and "Aajtak", so names are also compared by consonants only.
 */
object Search {
    private val HINDI = HashMap<Char, String>().apply {
        fun put(chars: String, latin: String) = chars.forEach { put(it, latin) }
        put("कख\u0958\u0959", "k"); put("गघ\u095A", "g"); put("चछ", "c"); put("जझ\u095B", "j")
        put("टठतथ", "t"); put("डढदध\u095C\u095D", "d"); put("णनङञंँ", "n"); put("प", "p"); put("फ\u095E", "f")
        put("बभ", "b"); put("म", "m"); put("र", "r"); put("ल", "l"); put("व", "v"); put("शषस", "s")
    }
    private val WORDS = listOf(
        "न्यूज़" to "news", "न्यूज" to "news", "मूवीज" to "movies", "मूवी" to "movie", "सिनेमा" to "cinema",
        "म्यूजिक" to "music", "टीवी" to "tv", "चैनल" to "", "लाइव" to "live", "एचडी" to "hd", "एबीपी" to "abp",
        "एनडीटीवी" to "ndtv", "डीडी" to "dd", "सीएनएन" to "cnn", "बीबीसी" to "bbc",
        "एटीन" to "18", "अठारह" to "18", "ट्वेंटी फोर" to "24", "ट्वेंटीफोर" to "24", "चौबीस" to "24", "नाइन" to "9", "टेन" to "10",
        "आईबीसी" to "ibc", "जीएनटी" to "gnt", "सीएनबीसी" to "cnbc", "एमएच वन" to "mh one", "बी फॉर यू" to "b4u", "बीफॉरयू" to "b4u",
    ).sortedByDescending { it.first.length }
    private val PAIRS = listOf(
        "ph" to "f", "sh" to "s", "ch" to "\u0001", "th" to "t", "dh" to "d", "bh" to "b", "kh" to "k", "gh" to "g",
        "jh" to "j", "ck" to "k", "w" to "v", "z" to "j", "q" to "k", "c" to "k", "\u0001" to "c", "x" to "ks",
    )

    /** "आज तक" and "Aaj Tak" both become "jtk". */
    fun sound(text: String): String {
        var s = text.lowercase().replace("ज\u093C", "ज").replace("\u093C", "")
        if (s.any { it in '\u0900'..'\u097F' }) {
            for ((hindi, english) in WORDS) s = s.replace(hindi.replace("\u093C", ""), " $english ")
            s = s.map { HINDI[it] ?: if (it in '\u0900'..'\u097F') "" else it.toString() }.joinToString("")
        }
        for ((from, to) in PAIRS) s = s.replace(from, to)
        val out = StringBuilder()
        for (ch in s) if (ch.isLetterOrDigit() && ch !in "aeiouyh" && out.lastOrNull() != ch) out.append(ch)
        return out.toString()
    }

    private val VOWELS = "अaआaाaइiिiईiीiउuुuऊuूuएeेeऐaैaऑoॉoओoोoऔoौo".chunked(2).associate { it[0] to it[1] }

    /** Rough English spelling with vowels, to tell "India TV" from "NDTV" when both sound like "ndtv". */
    private fun spelling(text: String): String {
        var s = text.lowercase().replace("\u093C", "")
        for ((hindi, english) in WORDS) s = s.replace(hindi.replace("\u093C", ""), " $english ")
        return s.map { VOWELS[it]?.toString() ?: HINDI[it] ?: it.toString() }.joinToString("").filter { it in 'a'..'z' || it.isDigit() }
    }

    private fun distance(a: String, b: String): Int {
        var row = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val next = IntArray(b.length + 1); next[0] = i + 1
            for (j in b.indices) next[j + 1] = minOf(next[j] + 1, row[j + 1] + 1, row[j] + if (a[i] == b[j]) 0 else 1)
            row = next
        }
        return row[b.length]
    }

    fun plain(text: String) = text.lowercase().filter { it.isLetterOrDigit() }

    /** A dead channel sinks below close matches that do work. */
    fun find(channels: List<Channel>, query: String, vague: Boolean = true, isDead: (Channel) -> Boolean = { false }): List<Channel> =
        ranked(channels, query, vague, isDead).map { it.second }

    /** 0 is the very same name, 5 only sounds a little like it. */
    private fun ranked(channels: List<Channel>, query: String, vague: Boolean, isDead: (Channel) -> Boolean): List<Pair<Int, Channel>> {
        val q = plain(query)
        if (q.isEmpty()) return emptyList()
        val s = sound(query)
        val spelt = spelling(query)
        return channels.mapNotNull { c ->
            val name = c.plain
            val nameSound = if (s.length >= 2) c.sound else ""
            val rank = when {
                name == q || name == spelt -> 0
                name.startsWith(q) || spelt.length >= 3 && name.startsWith(spelt) -> 1
                s.length >= 2 && nameSound == s -> 2
                name.contains(q) -> 3
                s.length >= 2 && nameSound.startsWith(s) -> 4
                vague && s.length >= 3 && nameSound.contains(s) -> 5
                else -> return@mapNotNull null
            }
            Triple(if (isDead(c)) rank + 3 else rank, distance(spelt, name), c)
        }.sortedWith(compareBy({ it.first }, { it.second })).map { it.first to it.third }
    }

    /**
     * Looks through the Hindi channels and all others. A Hindi channel comes first unless another one matches much better.
     * [spoken]: play the answer at once, so from the long world list take only a name that was really said.
     */
    fun everywhere(hindi: List<Channel>, elsewhere: Map<String, List<Channel>>, query: String, spoken: Boolean, isDead: (Channel) -> Boolean): List<Channel> {
        val others = elsewhere.flatMap { (place, channels) ->
            val far = place == WORLD
            ranked(channels, query, vague = false, isDead).filter { (rank, c) -> if (far) rank < 4 && (!spoken || said(query, c)) else !spoken || rank < 3 || sound(query).length > 2 }
                .map { (rank, c) -> rank + (if (far) 2 else 1) to c }
        }
        return (ranked(hindi, query, vague = !spoken, isDead) + others).sortedBy { it.first }.map { it.second }
    }

    /** Whether [query] is the name of [c] or its first words, or both sound the same and are spelled much alike. */
    private fun said(query: String, c: Channel): Boolean {
        val q = plain(query)
        val spelt = spelling(query)
        var start = ""
        for (word in c.name.lowercase().split(' ', '-', '(', ':')) { start += plain(word); if (start.length >= 3 && (start == q || start == spelt)) return true }
        val s = sound(query)
        return s.length >= 3 && s == c.sound && distance(spelt, c.plain) * 2 <= c.plain.length
    }
}
