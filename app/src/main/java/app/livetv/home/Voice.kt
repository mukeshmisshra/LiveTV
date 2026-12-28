package app.livetv.home

import java.text.Normalizer

/** Turns a spoken sentence such as "आज तक चलाओ" or "भजन लगा दो" into something to play straight away. */
object Voice {
    sealed interface Wish
    /** Play [queue] starting at [index]; next and previous then move within the same kind of channel. */
    data class Play(val queue: List<Channel>, val index: Int) : Wish
    /** "टीवी चलाओ": no channel named, so carry on with the last one. */
    object Resume : Wish

    private fun words(text: String) = text.trim().split(Regex("\\s+")).toSet()

    private val ACTIONS = words("""
        चलाओ चला चलाइए चलाइये चलाएं चलाएँ चलाना चलाए चलाये चलादो चलो चलाव चालू लगाओ लगा लगाइए लगाइये लगाएं लगाएँ लगाना लगाए लगादो लगाव
        दिखाओ दिखा दिखाइए दिखाइये दिखाएं दिखाएँ दिखाना दिखादो दिखाव खोलो खोल खोलिए खोलिये खोलना खोलें सुनाओ सुना सुनाइए सुनना बजाओ बजा बजाइए
        देखना देखनी देखने देखो देखेंगे देखूंगा देखूंगी शुरू स्टार्ट प्ले ऑन ओपन दो दे दीजिए दीजिये देना करो कर कीजिए कीजिये करें करना करदो
        मुझे मुझको हमें हमको मेरे मेरा मेरी जरा प्लीज कृपया चाहिए चाहता चाहती है हैं हूं हूँ अब अभी सुनो अरे चैनल वाला वाली वाले
        वॉच वाच वांट वॉन्ट पुट टर्न लिसन शो watch see want wanna listen hear
        चलाउ चलाऊ लगाउ लगाऊ देखाउ देखाऊ देखाबू सुनाउ सुनाऊ बजाउ खोलू करू दिअ दियौ हमरा अछि छै कने कनी
        play start open show put turn on please channel chalao chala chalaiye chalana chalu lagao laga lagaiye lagana dikhao dikha dikhaiye
        kholo khol karo kar do de dijiye dena mujhe hamko hame zara jara chahiye hai dekhna sunao bajao wala
    """)
    private val PARTICLES = words("को पर पे का की के में से ना न तो ही भी यह ये वो वह एक कोई कुछ आई टू मी द सम एनी ko par pe ka ki ke mein me se to a an the i us my for let some any")
    private val GENERIC = words("टीवी लाइव न्यूज एचडी tv live news hd")
    private val JUST_TV = words("टीवी लाइव पिछला पिछले वही फिर दोबारा लास्ट tv live last pichla phir")

    private val KINDS = listOf(
        "News" to words("समाचार न्यूज खबर खबरें खबरे खबरों ताजा news samachar khabar khabrein"),
        "Religious" to words("भजन भक्ति भगवान धार्मिक धर्म पूजा सत्संग आरती कथा प्रवचन bhajan bhakti satsang aarti katha pravachan religious devotional bhajans prayer"),
        "Movies" to words("फिल्म फिल्में फिल्मे फिल्मों मूवी मूवीज पिक्चर सिनेमा movie movies film films cinema picture"),
        "Music" to words("गाना गाने गानों गीत संगीत म्यूजिक सॉन्ग सॉन्ग्स music song songs gana gaana gane"),
        "Sports" to words("खेल क्रिकेट मैच स्पोर्ट्स स्पोर्ट sports sport cricket match khel"),
        "Kids" to words("बच्चों बच्चे कार्टून किड्स kids cartoon cartoons"),
        "Entertainment" to words("मनोरंजन सीरियल सीरियल्स नाटक धारावाहिक serial serials series natak entertainment manoranjan"),
        "Comedy" to words("कॉमेडी हास्य comedy"),
        "Cooking" to words("रसोई खाना cooking"),
    )

    /** The categories of channels that are not in Hindi. */
    private val PLACES = listOf(
        GUJARATI to words("गुजराती गुजराति गुजरात gujarati gujrati"),
        MAITHILI to words("मैथिली मैथली मैथिल मिथिला maithili maithli mithila"),
        WORLD to words("वर्ल्ड दुनिया विदेशी विदेश world foreign international"),
    )

    private fun split(text: String) = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace("\u093C", "")
        .split(Regex("[\\s,.!?।|\"'-]+")).filter { it.isNotEmpty() }

    private val DROPS = listOf(ACTIONS, ACTIONS + PARTICLES, ACTIONS + PARTICLES + GENERIC)

    /** The sentence without "please play the ... channel" words. */
    fun name(text: String) = split(text).filter { it !in ACTIONS }.joinToString(" ")

    /**
     * Sentences that plainly name a channel or a kind of channel.
     * [heard] holds the phone's guesses at what was said, best guess first; [elsewhere] the channels that are not in Hindi.
     */
    fun clear(best: List<Channel>, heard: List<String>, elsewhere: Map<String, List<Channel>> = emptyMap(), health: (Channel) -> Int): Wish? {
        for (guess in heard) {
            val left = split(guess).filter { it !in ACTIONS && it !in PARTICLES }
            if (left.all { it in JUST_TV }) { if (split(guess).isNotEmpty()) return Resume else continue }
            kind(best, health) { names -> left.all { it in names } }?.let { return it }
            place(elsewhere, left, health)?.let { return it }
        }
        for (drop in DROPS) for (guess in heard) {
            val query = split(guess).filter { it !in drop }.joinToString(" ")
            val found = Search.everywhere(best, elsewhere, query, spoken = true) { health(it) == 2 }.firstOrNull() ?: continue
            return if (found.place == null) playing(best, found) else elsewhere.getValue(found.place).let { Play(it, it.indexOf(found)) }
        }
        return null
    }

    /** Last resort for sentences nothing else understood: any familiar word, then any similar sounding name. */
    fun guess(best: List<Channel>, heard: List<String>, health: (Channel) -> Int): Wish? {
        for (guess in heard) { val said = split(guess); kind(best, health) { names -> said.any { it in names } }?.let { return it } }
        for (drop in DROPS) for (guess in heard) {
            val query = split(guess).filter { it !in drop }.joinToString(" ")
            Search.find(best, query) { health(it) == 2 }.firstOrNull()?.let { return playing(best, it) }
        }
        return null
    }

    /** Plays [channel] with its own kind around it for next and previous. */
    private fun playing(best: List<Channel>, channel: Channel): Play {
        val queue = best.filter { channel.categories.first() in it.categories }
        return Play(queue, queue.indexOf(channel))
    }

    private fun kind(best: List<Channel>, health: (Channel) -> Int, matches: (Set<String>) -> Boolean): Play? {
        val kind = KINDS.firstOrNull { matches(it.second) }?.first ?: return null
        return best.filter { kind in it.categories }.takeIf { it.isNotEmpty() }?.let { Play(it, Showcase.start(it, kind, health)) }
    }

    /** "गुजराती चैनल लगाओ" or "गुजराती न्यूज़": the first one of that category that works. */
    private fun place(elsewhere: Map<String, List<Channel>>, said: List<String>, health: (Channel) -> Int): Play? {
        val (place, names) = PLACES.firstOrNull { (_, names) -> said.any { it in names } } ?: return null
        val rest = said.filter { it !in names }
        val kind = KINDS.firstOrNull { (_, words) -> rest.any { it in words } }
        if (rest.any { it !in GENERIC && it !in kind?.second.orEmpty() }) return null
        val all = elsewhere[place].orEmpty()
        val queue = all.filter { kind == null || kind.first in it.categories }.ifEmpty { all }
        return queue.indices.minByOrNull { health(queue[it]) }?.let { Play(queue, it) }
    }
}
