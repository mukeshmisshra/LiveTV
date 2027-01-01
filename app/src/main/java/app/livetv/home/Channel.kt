package app.livetv.home

data class Channel(
    val id: String,
    val name: String,
    val url: String,
    val logo: String?,
    val notes: List<String>,
    val categories: List<String>,
    val userAgent: String?,
    val referrer: String?,
    /** The one category this channel is shown in, for channels that are not in the Hindi list: [OWN], [WORLD], [GUJARATI] or [MAITHILI]. */
    val place: String? = null,
) {
    /** The HD and SD versions of one channel share this, so it is listed only once. In the world list other versions are often in other languages, so there they count as channels. Lists that people add use the same id for all kinds of things. */
    val key: String get() = if (place == OWN) url else (if (place == WORLD) id.removeSuffix("@SD").removeSuffix("@HD") else id.substringBefore('@')).ifEmpty { url }

    // For searching; the world list is too long to work these out again for every letter typed.
    val plain by lazy(LazyThreadSafetyMode.PUBLICATION) { Search.plain(name) }
    val sound by lazy(LazyThreadSafetyMode.PUBLICATION) { Search.sound(name) }
}

const val WORLD = "World"
/** The channels of the lists that the person added. */
const val OWN = "My list"
const val GUJARATI = "Gujarati"
const val MAITHILI = "Maithili"

/** Reads iptv-org playlists. No Android classes, so it runs in plain unit tests. */
object M3u {
    // Each of these looks at a letter only once or twice: a list made to hang the app would be full of what nearly fits.
    private val ATTR = Regex("""(?<![\w-])([\w-]+)="([^"]*)"""")
    private val QUALITY = Regex("""\((\d{3,4}[pi])\)""")
    private val NOTES = Regex("""\[([^\[\]]+)]""")
    private val SPACES = Regex("\\s+")
    private val REPEATED = Regex("""(?<!\b[HS]D )\b(HD|SD)( (HD|SD))+$""")
    private const val LONGEST = 10_000 // three times the longest line of iptv-org

    fun parse(lines: Sequence<String>): List<Channel> {
        val byUrl = LinkedHashMap<String, Channel>()
        var info: String? = null
        var agent: String? = null
        var referrer: String? = null
        for (raw in lines) {
            if (raw.length > LONGEST) { info = null; continue }
            val line = raw.trim()
            when {
                line.startsWith("#EXTINF") -> { info = line; agent = null; referrer = null }
                line.startsWith("#EXTVLCOPT:http-user-agent=") -> agent = line.substringAfter('=')
                line.startsWith("#EXTVLCOPT:http-referrer=") -> referrer = line.substringAfter('=')
                line.isEmpty() || line.startsWith("#") -> Unit
                AtHome.written(line) -> Unit // someone's own device: here it would be a stranger's router or camera
                info != null -> {
                    val channel = build(info, line, agent, referrer)
                    val seen = byUrl[line]
                    byUrl[line] = seen?.copy(categories = (seen.categories + channel.categories).distinct()) ?: channel
                    info = null
                }
            }
        }
        return byUrl.values.toList()
    }

    private fun build(info: String, url: String, agent: String?, referrer: String?): Channel {
        val attrs = HashMap<String, String>()
        var end = 0
        for (m in ATTR.findAll(info)) { attrs[m.groupValues[1]] = m.groupValues[2]; end = m.range.last + 1 }
        val title = info.substring(info.indexOf(',', end) + 1)
        val id = attrs["tvg-id"].orEmpty()
        return Channel(
            id = id,
            name = CALLED[id.substringBefore('@')] ?: title.replace(QUALITY, "").replace(NOTES, "").replace(SPACES, " ").trim().replace(REPEATED, "$1").ifEmpty { url },
            url = url,
            logo = attrs["tvg-logo"]?.takeIf { it.startsWith("http") && !AtHome.written(it) },
            notes = NOTES.findAll(title).flatMap { it.groupValues[1].split(';') }.map { it.trim() }.toList(),
            categories = attrs["group-title"].orEmpty().split(';').map { if (it.isEmpty() || it == "Undefined") GENERAL else it }.distinct(),
            userAgent = agent ?: attrs["http-user-agent"],
            referrer = referrer ?: attrs["http-referrer"],
        )
    }

    /** Channels that everyone calls by another name than the list does. */
    private val CALLED = mapOf("SonyEntertainmentTelevision.in" to "Sony TV")

    private const val GENERAL = "General"
}

object Catalog {
    /** Hindi channels from Bihar first, the rest by name. */
    fun order(channels: List<Channel>): List<Channel> =
        channels.sortedWith(compareBy({ !it.name.contains("bihar", ignoreCase = true) }, { it.name.lowercase() }))

    /** The channels that are not in Hindi. Each is in one place only, and none of them is in the Hindi list. */
    fun elsewhere(hindi: List<Channel>, gujarati: List<Channel>, maithili: List<Channel>, world: List<Channel>): Map<String, List<Channel>> {
        val taken = HashSet<String>()
        hindi.mapTo(taken) { it.url }
        fun rest(channels: List<Channel>, place: String) = channels.filter { it.url.startsWith("http") && taken.add(it.url) }.map { it.copy(place = place) }
        val near = mapOf(GUJARATI to order(rest(gujarati, GUJARATI)), MAITHILI to order(rest(maithili, MAITHILI)))
        return mapOf(WORLD to Countries.order(rest(world, WORLD))) + near
    }

    /** Another link for the same channel (say HD instead of SD) that has not been tried and is not known to be dead. */
    fun otherVersion(channels: List<Channel>, of: Channel, tried: Set<String>, rank: (Channel) -> Int): Channel? =
        channels.filter { it.key == of.key && it.url !in tried && rank(it) < 2 }.minByOrNull(rank)

    /** Best working version of every channel, working channels first. Asks for each rank only once: it can change meanwhile, and sorting by something that changes can crash. */
    fun best(channels: List<Channel>, rank: (Channel) -> Int): List<Channel> = channels.groupBy(rank).toSortedMap().values.flatten().distinctBy { it.key }
}

object Categories {
    private val FIRST = listOf("News", "Religious", "Entertainment", "Movies", "Series", "Music", "Sports", "Kids", "General")

    /** Shown after the Hindi categories. */
    val ELSEWHERE = listOf(WORLD, GUJARATI, MAITHILI)

    /** The same and then the person's own list, once there is one. With [only] their own channels to show, just the ones that have any. */
    fun places(elsewhere: Map<String, List<Channel>>, only: Boolean): List<String> =
        (ELSEWHERE + OWN).filter { it != OWN && !only || !elsewhere[it].isNullOrEmpty() }

    /** Familiar ones first, then by size. New upstream categories show up by themselves. */
    fun of(channels: List<Channel>): List<String> {
        val counts = HashMap<String, Int>()
        for (c in channels) for (cat in c.categories) counts[cat] = (counts[cat] ?: 0) + 1
        return counts.keys.sortedWith(compareBy({ FIRST.indexOf(it).let { i -> if (i < 0) 99 else i } }, { -counts.getValue(it) }))
    }
}
