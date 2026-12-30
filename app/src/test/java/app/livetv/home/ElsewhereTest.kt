package app.livetv.home

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ElsewhereTest {
    private fun read(name: String) = M3u.parse(File("src/main/assets/$name.m3u").readLines().asSequence())
    private val hindi = read("hindi")
    private val elsewhere = Catalog.elsewhere(hindi, read("gujarati"), read("maithili"), read("world"))

    @Test fun everyChannelIsInOnePlaceOnly() {
        val lists = listOf(hindi) + elsewhere.values
        assertEquals(lists.sumOf { it.size }, lists.flatten().map { it.url }.distinct().size)
        for ((place, channels) in elsewhere) { println("$place: ${channels.size}"); assertTrue(channels.isNotEmpty()); assertTrue(channels.all { it.place == place && it.url.startsWith("http") }) }
        assertEquals(read("gujarati").size, elsewhere.getValue(GUJARATI).size); assertEquals(read("maithili").size, elsewhere.getValue(MAITHILI).size)
        assertTrue(elsewhere.getValue(WORLD).size > 10_000)
    }

    @Test fun hindiCategoriesHaveOnlyHindiChannelsAndNoOther() {
        val names = Categories.of(hindi)
        assertFalse("Other" in names); assertTrue(Categories.ELSEWHERE.none { it in names })
        assertTrue(hindi.all { it.place == null && it.categories.isNotEmpty() })
    }

    @Test fun languagesOfOneChannelStaySeparateButHdAndSdDoNot() {
        val shown = Catalog.best(elsewhere.getValue(WORLD)) { 0 }
        assertTrue(shown.any { it.name == "Al Jazeera English" }); assertTrue(shown.any { it.name == "Al Jazeera" })
        assertEquals(shown.size, shown.map { it.key }.distinct().size)
    }

    @Test fun countriesStartWithIndiaAndHaveNames() {
        val all = Countries.all(elsewhere.getValue(WORLD))
        assertEquals(listOf("IN", "NP"), all.take(2)); assertTrue(all.size > 100); assertFalse("UK" in all)
        assertEquals("United Kingdom", Countries.name("GB", "en")); assertEquals("भारत", Countries.name("IN", "hi"))
        assertEquals("IN", Countries.of(elsewhere.getValue(WORLD).first()))
    }

    @Test fun typingFindsChannelsEverywhereHindiFirst() {
        val best = Catalog.best(hindi) { 0 }
        fun top(q: String) = Search.everywhere(best, elsewhere, q, spoken = false) { false }
        assertNull(top("zee").first().place); assertNull(top("star plus").first().place)
        assertEquals(GUJARATI, top("sandesh").first().place); assertEquals(WORLD, top("al jazeera").first().place)
    }

    @Test fun aHindiChannelComesBeforeASlightlyBetterMatchFromAbroad() {
        fun c(name: String, place: String?) = Channel("$name.x", name, "https://$name", null, emptyList(), listOf("News"), null, null, place)
        val found = Search.everywhere(listOf(c("Aastha Bhajan", null)), mapOf(WORLD to listOf(c("Aastha", WORLD))), "aastha", spoken = false) { false }
        assertEquals(listOf("Aastha Bhajan", "Aastha"), found.map { it.name })
    }
}
