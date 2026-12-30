package app.livetv.home

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class M3uTest {
    private fun parse(s: String) = M3u.parse(s.trimIndent().lineSequence())

    @Test fun readsNameLogoNotesAndCategories() {
        val c = parse("""
            #EXTM3U
            #EXTINF:-1 tvg-id="AajTak.in@SD" tvg-logo="https://x/y.png" group-title="News;General",Aaj Tak (1080p) [Not 24/7;Geo-blocked]
            https://a/b.m3u8""").single()
        assertEquals("Aaj Tak", c.name); assertEquals("AajTak.in", c.key)
        assertEquals(listOf("Not 24/7", "Geo-blocked"), c.notes)
        assertEquals("https://x/y.png", c.logo); assertEquals(listOf("News", "General"), c.categories)
    }

    @Test fun keepsCommasAndTidiesRepeatedHd() {
        fun name(n: String) = parse("#EXTINF:-1 tvg-id=\"\" group-title=\"Kids\",$n\nhttps://a").single().name
        assertEquals("One, Two, Three", name("One, Two, Three"))
        assertEquals("Capital TV HD", name("Capital TV HD HD")); assertEquals("Ray TV HD", name("Ray TV HD SD (576p)"))
        assertEquals("Aaj Tak HD", name("Aaj Tak HD (1080p)"))
    }

    @Test fun headersApplyOnlyToTheirOwnChannel() {
        val (a, b) = parse("""
            #EXTINF:-1 tvg-id="A.us" group-title="News",A
            #EXTVLCOPT:http-referrer=https://site/?a=b
            #EXTVLCOPT:http-user-agent=Mozilla/5.0 X
            https://a
            #EXTINF:-1 tvg-id="B.us" group-title="News",B
            https://b""")
        assertEquals("https://site/?a=b", a.referrer); assertEquals("Mozilla/5.0 X", a.userAgent)
        assertNull(b.referrer); assertNull(b.userAgent)
    }

    @Test fun undefinedBecomesGeneral() {
        val l = parse("""
            #EXTINF:-1 tvg-id="A.us" group-title="Undefined",A
            https://a
            #EXTINF:-1 tvg-id="Z.in" group-title="Brand New",Z
            https://z""")
        assertEquals(listOf("General", "Brand New"), Categories.of(l))
    }

    @Test fun biharChannelsComeFirst() {
        fun ch(name: String) = parse("#EXTINF:-1 tvg-id=\"$name\" group-title=\"News\",$name\nhttps://$name")
        assertEquals(listOf("DD Bihar", "Aaj Tak", "Zee"), Catalog.order(ch("Zee") + ch("Aaj Tak") + ch("DD Bihar")).map { it.name })
    }

    @Test fun aChannelIsListedOnceUsingTheVersionThatWorks() {
        val l = parse("""
            #EXTINF:-1 tvg-id="AajTak.in@SD" group-title="News",Aaj Tak
            https://sd
            #EXTINF:-1 tvg-id="AajTak.in@HD" group-title="News",Aaj Tak HD
            https://hd""")
        assertEquals(listOf("https://hd"), Catalog.best(l) { if (it.url == "https://sd") 2 else 0 }.map { it.url })
    }

    @Test fun aRankThatChangesMeanwhileDoesNotDisturbTheOrder() {
        val channels = parse((1..500).joinToString("\n") { "#EXTINF:-1 tvg-id=\"C$it.in\" group-title=\"News\",C$it\nhttps://c$it" })
        var asked = 0
        assertEquals(500, Catalog.best(channels) { asked++ % 3 }.size)
        assertEquals("each channel only once", 500, asked)
    }

    @Test fun aFailedLinkFallsBackToAnotherVersionOfTheSameChannelOnly() {
        val l = parse("""
            #EXTINF:-1 tvg-id="AajTak.in@SD" group-title="News",Aaj Tak
            https://sd
            #EXTINF:-1 tvg-id="AajTak.in@HD" group-title="News",Aaj Tak HD
            https://hd
            #EXTINF:-1 tvg-id="Zee.in@HD" group-title="News",Zee
            https://zee""")
        assertEquals("https://hd", Catalog.otherVersion(l, l[0], setOf("https://sd")) { 1 }?.url)
        assertNull(Catalog.otherVersion(l, l[0], setOf("https://sd", "https://hd")) { 1 })
        assertNull(Catalog.otherVersion(l, l[0], setOf("https://sd")) { 2 })
    }

    @Test fun readsTheRealPlaylist() {
        val lines = File("src/main/assets/hindi.m3u").readLines()
        val l = M3u.parse(lines.asSequence())
        assertEquals(lines.filter { it.isNotBlank() && !it.startsWith("#") }.toSet(), l.map { it.url }.toSet())
        assertTrue(l.size > 300); assertTrue(l.none { it.name.isBlank() || it.name.contains("tvg-") })
        println("streams=${l.size} channels=${Catalog.best(l) { 0 }.size}")
    }

    @Test fun aLinkListedTwiceKeepsBothCategories() {
        val c = parse("#EXTINF:-1 tvg-id=\"A.in\" group-title=\"News\",A\nhttps://a\n#EXTINF:-1 tvg-id=\"A.in\" group-title=\"Kids\",A\nhttps://a").single()
        assertEquals(listOf("News", "Kids"), c.categories)
    }

    @Test fun addressesInsideAHomeNetworkAreLeftOut() {
        fun kept(url: String) = parse("#EXTINF:-1 tvg-id=\"A.in\" group-title=\"News\",A\n$url").size == 1
        for (url in listOf("http://192.168.1.36:8080/canal.m3u8", "http://10.0.0.1/a", "http://172.16.0.9/a", "http://127.0.0.1/a", "http://localhost/a")) assertFalse(url, kept(url))
        for (url in listOf("http://103.255.250.188:5002/a", "http://172.32.0.1/a", "https://10.tv/a", "https://a/192.168.1.1")) assertTrue(url, kept(url))
    }

    @Test fun amongUnfamiliarCategoriesTheLargerOneComesFirst() {
        val l = parse((listOf("Aaa", "Zzz", "Zzz").mapIndexed { i, kind -> "#EXTINF:-1 tvg-id=\"$i.in\" group-title=\"$kind\",$i\nhttps://$i" }).joinToString("\n"))
        assertEquals(listOf("Zzz", "Aaa"), Categories.of(l))
    }
}
