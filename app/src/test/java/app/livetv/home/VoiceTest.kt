package app.livetv.home

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class VoiceTest {
    private fun read(name: String) = M3u.parse(File("src/main/assets/$name.m3u").readLines().asSequence())
    private val all = Catalog.order(read("hindi"))
    private val elsewhere = Catalog.elsewhere(all, read("gujarati"), read("maithili"), read("world")).mapValues { Catalog.best(it.value) { 0 } }
    private fun wish(vararg heard: String, health: (Channel) -> Int = { 0 }): Voice.Wish? {
        val best = Catalog.best(all, health)
        return Voice.clear(best, heard.toList(), elsewhere, health) ?: Voice.guess(best, heard.toList(), health)
    }
    private fun playing(vararg heard: String): String? = (wish(*heard) as? Voice.Play)?.let { it.queue[it.index].name }

    @Test fun everyWayOfAskingForAajTakPlaysIt() {
        for (said in listOf("आज तक", "आज तक चलाओ", "आज तक लगाओ", "आज तक लगा दो", "आज तक चैनल चला दीजिए", "मुझे आज तक देखना है", "ज़रा आज तक दिखाओ ना",
            "आज तक न्यूज़ चैनल लगाओ", "आज तक टीवी चालू करो", "आजतक चलाओ", "Aaj Tak chalao", "play Aaj Tak", "aaj tak channel lagao please"))
            assertTrue("$said -> ${playing(said)}", playing(said).orEmpty().startsWith("Aaj Tak"))
    }

    @Test fun theExamplesOnTheVoiceScreenPlaySomething() {
        for (said in listOf("Play Aaj Tak", "Play bhajan", "Show news", "आज तक चलाओ", "भजन चलाओ", "न्यूज़ दिखाओ", "आज तक चलाउ", "भजन चलाउ", "समाचार देखाउ")) assertNotNull(said, playing(said))
    }

    @Test fun otherChannelsByName() {
        for ((said, expected) in listOf("आस्था चलाओ" to "Aastha", "संस्कार लगाओ" to "Sanskar", "एबीपी न्यूज़ दिखाओ" to "ABP News", "आज की खबर लगाओ" to "Aaj Ki Khabar",
            "डीडी बिहार चलाओ" to "DD Bihar", "रिपब्लिक भारत लगाओ" to "Republic Bharat", "ज़ी न्यूज़ चलाओ" to "Zee News", "इंडिया टीवी चलाओ" to "India TV",
            "एनडीटीवी इंडिया चलाओ" to "NDTV India", "न्यूज़ एटीन बिहार लगाओ" to "News18 Bihar", "आस्था भजन चलाओ" to "Aastha Bhajan", "भारत चौबीस लगाओ" to "Bharat24", "बी फॉर यू म्यूजिक चलाओ" to "B4U Music", "जी एन टी चलाओ" to "GNT")) {
            val listed = all.any { it.name.startsWith(expected) }
            println("$said -> ${playing(said)}   (listed=$listed)")
            if (listed) assertTrue("$said -> ${playing(said)}", playing(said).orEmpty().startsWith(expected))
        }
    }

    @Test fun kindsOfProgrammesPlayAChannelOfThatKind() {
        for ((said, kind) in listOf("भजन लगाओ" to "Religious", "समाचार चलाओ" to "News", "न्यूज़ लगा दो" to "News", "फ़िल्म दिखाओ" to "Movies", "गाने सुनाओ" to "Music", "कोई पिक्चर लगाओ" to "Movies")) {
            val w = wish(said) as Voice.Play
            assertTrue(said, kind in w.queue[w.index].categories); assertTrue(w.queue.size > 5)
        }
    }

    @Test fun justTvCarriesOnWithTheLastChannel() {
        for (said in listOf("टीवी चलाओ", "टीवी चालू करो", "पिछला चैनल चलाओ", "चलाओ")) assertEquals(said, Voice.Resume, wish(said))
    }

    @Test fun prefersAWorkingVersionAndTriesLaterGuesses() {
        val w = wish("आज तक चलाओ") { if (it.name == "Aaj Tak") 2 else 0 } as Voice.Play
        assertEquals("Aaj Tak HD", w.queue[w.index].name)
        assertTrue(playing("घटफच झठ", "आस्था चलाओ").orEmpty().startsWith("Aastha"))
        assertNull(wish("घटफच झठखछ")); assertNull(wish(""))
    }

    @Test fun nextAndPreviousStayInTheSameKind() {
        val w = wish("आस्था चलाओ") as Voice.Play
        assertTrue(w.queue.all { "Religious" in it.categories }); assertEquals("Aastha", w.queue[w.index].name)
    }

    @Test fun freeSentencesStillFindASuitableChannel() {
        val best = Catalog.best(all) { 0 }
        for (said in listOf("कोई अच्छी धार्मिक कहानी सुनाओ", "रामायण वाला कुछ लगा दो बेटा")) assertNull(said, Voice.clear(best, listOf(said), elsewhere) { 0 })
        val w = Voice.guess(best, listOf("कोई अच्छी धार्मिक कहानी सुनाओ")) { 0 } as Voice.Play
        assertTrue("Religious" in w.queue[w.index].categories)
    }

    @Test fun englishSentencesWorkInEitherScript() {
        for ((said, expected) in listOf("Play Aaj Tak" to "Aaj Tak", "I want to watch Star Plus" to "StarPlus", "प्ले स्टार प्लस" to "StarPlus", "आई वांट टू वॉच स्टार प्लस" to "StarPlus", "open Zee TV" to "Zee TV",
            "show me India TV" to "India TV", "put on DD Sports" to "DD Sports", "play Sony TV" to "Sony TV", "सोनी टीवी चलाओ" to "Sony TV", "कलर्स लगाओ" to "Colors", "please play Aastha channel" to "Aastha", "स्टार प्लस चलाओ" to "StarPlus"))
            assertTrue("$said -> ${playing(said)}", playing(said).orEmpty().startsWith(expected))
        for ((said, kind) in listOf("Play bhajan" to "Religious", "Show news" to "News", "show me some movies" to "Movies", "play songs" to "Music", "शो मी न्यूज़" to "News", "put on cricket" to "Sports", "play a serial" to "Entertainment", "सीरियल लगाओ" to "Entertainment")) {
            val w = wish(said) as Voice.Play
            assertTrue(said, kind in w.queue[w.index].categories)
        }
        assertEquals(listOf("Aastha", "StarPlus", "Zee News"), listOf(playing("भजन लगाओ"), playing("सीरियल लगाओ"),
            (wish("Show news", health = { if (it.key == "ZeeNews.in") 0 else 1 }) as Voice.Play).let { it.queue[it.index].name }))
        for (said in listOf("play TV", "turn on the TV", "play last channel")) assertEquals(said, Voice.Resume, wish(said))
    }

    @Test fun gujaratiMaithiliAndWorldChannelsPlayWhenAskedFor() {
        for ((said, place) in listOf("गुजराती चैनल लगाओ" to GUJARATI, "play Gujarati channel" to GUJARATI, "गुजराती न्यूज़ चलाओ" to GUJARATI, "मैथिली चैनल चलाओ" to MAITHILI, "मैथिली टीवी लगाउ" to MAITHILI, "वर्ल्ड चैनल दिखाओ" to WORLD,
            "News18 Gujarati चलाओ" to GUJARATI, "संदेश न्यूज़ चलाओ" to GUJARATI, "ABP Asmita चलाओ" to GUJARATI, "Kantipur TV लगाओ" to MAITHILI, "play Al Jazeera English" to WORLD, "अल जज़ीरा चलाओ" to WORLD, "play BBC News" to WORLD)) {
            val w = wish(said) as Voice.Play
            println("$said -> ${w.queue[w.index].name} (${w.queue[w.index].place})")
            assertEquals("$said -> ${w.queue[w.index].name}", place, w.queue[w.index].place); assertTrue(w.queue.all { it.place == place })
        }
        val news = wish("गुजराती न्यूज़ चलाओ") as Voice.Play
        assertTrue(news.queue.all { "News" in it.categories })
    }

    @Test fun hindiChannelsStillComeFirst() {
        for (said in listOf("स्टार चलाओ", "सोनी लगाओ", "ज़ी चलाओ", "Star Plus", "Sony", "Zee", "कलर्स चलाओ", "डिस्कवरी चलाओ", "रामायण दिखाओ", "कहानी सुनाओ", "अच्छा वाला लगा दो बेटा")) {
            val w = wish(said) as? Voice.Play
            println("$said -> ${w?.let { it.queue[it.index].name }}")
            assertNull("$said -> ${w?.let { it.queue[it.index].name }}", w?.let { it.queue[it.index].place })
        }
    }

    @Test fun aNameThatContainsTheWordWorldIsStillAName() {
        assertTrue(playing("NHK World चलाओ").orEmpty().startsWith("NHK World"))
    }
}
