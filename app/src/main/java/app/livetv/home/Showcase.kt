package app.livetv.home

/** A channel in the sliding pictures on the home screen, and what kind of thing is on. */
data class Slide(val kind: String, val channel: Channel)

/** What the home screen puts forward. No Android classes, so it runs in plain unit tests. */
object Showcase {
    /** The ten slides for someone who has not watched anything yet: the kind of channel, and which ones to try for it, best known first. */
    val SLIDES = listOf(
        "News" to listOf("AajTak.in", "ABPNews.in", "ZeeNews.in", "IndiaTV.in"),
        "Sports" to listOf("StarSportsKhel.in", "DDSports.in"),
        "Entertainment" to listOf("StarPlus.uk", "Colors.in", "DangalTV.in", "StarBharat.uk"),
        "Religious" to listOf("Aastha.in", "AasthaBhajan.in"),
        "Movies" to listOf("ZeeCinema.in", "Goldmines.in", "B4UMovies.in"),
        "News" to listOf("News18BiharJharkhand.in", "ABPNews.in", "ZeeNews.in", "IndiaTV.in"),
        "Entertainment" to listOf("SonyEntertainmentTelevision.in", "ZeeTV.in", "Colors.in", "DDNational.in"),
        "Music" to listOf("9XM.in", "Mastiii.in", "9XJalwa.in", "ShemarooFilmiGaane.in"),
        "Religious" to listOf("SanskarTV.in", "AasthaBhajan.in"),
        "Movies" to listOf("SonyMax.in", "Goldmines.in", "B4UMovies.in", "ZeeBollywood.in"),
    )

    /** Where to start when someone asks for a kind of channel: a well-known one that works, else the first in the list. */
    fun start(queue: List<Channel>, kind: String, rank: (Channel) -> Int): Int {
        val known = SLIDES.firstOrNull { it.first == kind }?.second.orEmpty().mapNotNull { key -> queue.find { it.key == key } }
        return known.filter { rank(it) < 2 }.minByOrNull(rank)?.let(queue::indexOf) ?: 0
    }

    val POPULAR = listOf(
        "AajTak.in", "StarPlus.uk", "Aastha.in", "SonyEntertainmentTelevision.in", "ZeeNews.in", "Colors.in", "DDNational.in",
        "News18BiharJharkhand.in", "ZeeTV.in", "ABPNews.in", "SanskarTV.in", "StarSportsKhel.in", "IndiaTV.in", "ZeeCinema.in",
        "DDSports.in", "DangalTV.in", "SonyMax.in", "NDTVIndia.in", "DDBihar.in", "Goldmines.in",
    )

    /** From so many minutes on a channel is one that the person watches; less is only a look at what is on. */
    private const val WATCHES = 3.0

    /**
     * The channels this person watches most, by [minutes]. Only while there are fewer than ten of them the rest comes from [SLIDES], with the kinds they watch most in front.
     * Never the same channel twice, and none that is known to be dead or has just failed.
     */
    fun slides(best: List<Channel>, failed: Set<String>, minutes: Map<String, Double>, rank: (Channel) -> Int): List<Slide> {
        val used = HashSet<String>()
        fun usable(c: Channel) = c.key !in used && c.url !in failed && c.url.startsWith("http") && rank(c) < 2
        val watched = best.filter { it.key in minutes }.sortedByDescending { minutes.getValue(it.key) }
        val own = watched.filter { minutes.getValue(it.key) >= WATCHES && usable(it) }.take(SLIDES.size).map { used += it.key; Slide(it.categories.first(), it) }
        val byKind = HashMap<String, Double>()
        for (c in watched) for (kind in c.categories) byKind[kind] = (byKind[kind] ?: 0.0) + minutes.getValue(c.key)
        val more = SLIDES.sortedByDescending { byKind[it.first] ?: 0.0 }.asSequence().mapNotNull { (kind, known) ->
            val first = known.mapNotNull { key -> best.find { it.key == key } }.filter(::usable).minByOrNull(rank)
            (first ?: best.firstOrNull { kind in it.categories && usable(it) })?.let { used += it.key; Slide(kind, it) }
        }
        return own + more.take(SLIDES.size - own.size)
    }

    /** The well-known channels that work. */
    fun popular(best: List<Channel>, rank: (Channel) -> Int): List<Channel> =
        POPULAR.mapNotNull { key -> best.find { it.key == key && rank(it) < 2 } }

    /** The same channels with the well-known ones that work in front. */
    fun knownFirst(channels: List<Channel>, rank: (Channel) -> Int): List<Channel> = (POPULAR + SLIDES.flatMap { it.second }).distinct()
        .mapNotNull { key -> channels.find { it.key == key && rank(it) < 2 } }.let { it + (channels - it.toSet()) }
}
