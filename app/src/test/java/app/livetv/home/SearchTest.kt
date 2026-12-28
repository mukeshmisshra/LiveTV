package app.livetv.home

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class SearchTest {
    private val all = Catalog.order(M3u.parse(File("src/main/assets/hindi.m3u").readLines().asSequence()))
    private fun top(q: String) = Search.find(all, q).take(5).map { it.name }

    @Test fun hindiAndEnglishSoundTheSame() {
        assertEquals(Search.sound("Aaj Tak"), Search.sound("आज तक"))
        assertEquals(Search.sound("Aastha"), Search.sound("आस्था"))
        assertEquals(Search.sound("Zee News"), Search.sound("ज़ी न्यूज़"))
        assertEquals(Search.sound("NDTV India"), Search.sound("एनडीटीवी इंडिया"))
    }

    @Test fun spokenHindiNamesFindRealChannels() {
        for ((spoken, expected) in listOf("आज तक" to "Aaj Tak", "आस्था" to "Aastha", "संस्कार" to "Sanskar", "aajtak" to "Aaj Tak", "डीडी बिहार" to "DD Bihar")) {
            val found = top(spoken)
            println("$spoken -> $found")
            assertTrue("$spoken -> $found", found.any { it.contains(expected, ignoreCase = true) })
        }
    }

    @Test fun aWorkingNearMatchBeatsADeadExactMatch() {
        val names = Search.find(all, "aaj tak") { it.name == "Aaj Tak" }.map { it.name }
        assertEquals("Aaj Tak HD", names.first()); assertTrue("Aaj Tak" in names)
    }

    @Test fun emptyOrNonsenseFindsNothing() {
        assertTrue(Search.find(all, "  ").isEmpty()); assertTrue(Search.find(all, "qqqxxxzzzkk").isEmpty())
    }
}
