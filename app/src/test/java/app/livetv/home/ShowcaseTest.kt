package app.livetv.home

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ShowcaseTest {
    private val best = Catalog.best(Catalog.order(File("src/main/assets/hindi.m3u").useLines { M3u.parse(it) })) { 0 }
    private fun slides(failed: Set<String> = emptySet(), minutes: Map<String, Double> = emptyMap(), rank: (Channel) -> Int) = Showcase.slides(best, failed, minutes, rank)
    private fun byKey(key: String) = best.first { it.key == key }

    @Test fun everyNamedChannelIsInTheRealList() {
        val keys = best.map { it.key }.toSet()
        assertEquals(emptyList<String>(), (Showcase.POPULAR + Showcase.SLIDES.flatMap { it.second }).filter { it !in keys })
    }

    @Test fun tenSlidesShowNewsSportsSerialsPrayerFilmsAndMusic() {
        assertEquals(listOf("AajTak.in", "StarSportsKhel.in", "StarPlus.uk", "Aastha.in", "ZeeCinema.in", "News18BiharJharkhand.in", "SonyEntertainmentTelevision.in", "9XM.in", "SanskarTV.in", "SonyMax.in"),
            slides() { 0 }.map { it.channel.key })
    }

    @Test fun noChannelIsShownTwiceEvenWhenManyFail() {
        val failed = Showcase.SLIDES.map { byKey(it.second.first()).url }.toSet()
        val keys = slides(failed) { 0 }.map { it.channel.key }
        assertEquals(10, keys.size); assertEquals(keys.distinct(), keys)
        assertTrue(slides(failed) { 0 }.none { it.channel.url in failed })
    }

    @Test fun aSlideThatFailsIsReplacedByTheNextOneOfItsKind() {
        val khel = byKey("StarSportsKhel.in"); val dd = byKey("DDSports.in")
        fun sports(failed: Set<String>, rank: (Channel) -> Int = { 0 }) = slides(failed, rank = rank).find { it.kind == "Sports" }?.channel?.key
        assertEquals("DDSports.in", sports(setOf(khel.url)))
        assertEquals("DDSports.in", sports(emptySet()) { if (it == khel) 2 else 1 })
        assertEquals("Kabaddi24x7.in", sports(setOf(khel.url, dd.url)))
        assertNull(sports(emptySet()) { if ("Sports" in it.categories) 2 else 0 })
    }

    @Test fun popularRowIsTheWellKnownChannelsWithoutDeadOnes() {
        val row = Showcase.popular(best) { if (it.key == "StarPlus.uk") 2 else 0 }.map { it.key }
        assertEquals(listOf("AajTak.in", "Aastha.in"), row.take(2))
        assertFalse("StarPlus.uk" in row); assertEquals(row.distinct(), row)
    }

    @Test fun whatIsWatchedMostComesFirstAndItsKindFillsTheRest() {
        val row = slides(minutes = mapOf("DDBihar.in" to 5.0, "AasthaBhajan.in" to 90.0, "SanskarTV.in" to 30.0, "9XJalwa.in" to 1.0, "Gone.in" to 999.0)) { 0 }
        assertEquals(listOf("AasthaBhajan.in", "SanskarTV.in", "DDBihar.in", "Aastha.in"), row.take(4).map { it.channel.key })
        assertTrue("only looked into", row.none { it.channel.key == "9XJalwa.in" })
        assertEquals(10, row.size); assertEquals(10, row.map { it.channel.key }.distinct().size)
        assertTrue("others stay visible", row.any { it.kind == "News" } && row.any { it.kind == "Entertainment" })
    }

    @Test fun nothingButWatchedChannelsOnceThereAreTenAndNoDeadOnes() {
        val news = best.filter { "News" in it.categories }.take(12)
        val row = slides(minutes = news.withIndex().associate { (i, c) -> c.key to 100.0 - i }) { if (it == news[0]) 2 else 0 }
        assertEquals(news.subList(1, 11).map { it.key }, row.map { it.channel.key })
    }

    @Test fun watchingAddsUpFadesAndIgnoresSkipping() {
        var m = Habits.add(emptyMap(), "a", 10.0); m = Habits.add(m, "a", 5.0); m = Habits.add(m, "b", 0.1); m = Habits.add(m, "c", 900.0)
        assertEquals(mapOf("a" to 15.0, "c" to 180.0), m)
        assertEquals(m, Habits.faded(m, 0)); assertEquals(7.3, Habits.faded(m, 10).getValue("a"), 0.1)
        assertTrue(Habits.faded(m, 365).isEmpty())
    }

    @Test fun askingForNewsStartsWithAWellKnownChannelThatWorks() {
        val news = best.filter { "News" in it.categories }
        assertEquals("AajTak.in", news[Showcase.start(news, "News") { 0 }].key)
        assertEquals("ABPNews.in", news[Showcase.start(news, "News") { if (it.key == "AajTak.in") 2 else 0 }].key)
        val famous = Showcase.SLIDES.first { it.first == "News" }.second
        assertEquals("all of them off air: the first in the list", 0, Showcase.start(news, "News") { if (it.key in famous) 2 else 0 })
    }

    @Test fun aLinkThePlayerCannotOpenIsNoSlide() {
        val odd = best.map { if (it.key == "AajTak.in") it.copy(url = "rtmp://aajtak") else it }
        assertTrue(Showcase.slides(odd, emptySet(), emptyMap()) { 0 }.none { it.channel.key == "AajTak.in" })
    }

    @Test fun wellKnownChannelsComeFirstInLists() {
        fun ch(key: String) = Channel(key, key, "http://x/$key", null, emptyList(), listOf("News"), null, null)
        val all = listOf("Aaa.in", "ABPNews.in", "ZeeNews.in", "AajTak.in", "9XM.in", "Zzz.in").map(::ch)
        // ABP News does not work: it stays in its place among the others, and no channel gets lost or comes twice.
        val order = Showcase.knownFirst(all) { if (it.key == "ABPNews.in") 2 else 0 }.map { it.key }
        assertEquals(listOf("AajTak.in", "ZeeNews.in", "9XM.in", "Aaa.in", "ABPNews.in", "Zzz.in"), order)
    }
}
