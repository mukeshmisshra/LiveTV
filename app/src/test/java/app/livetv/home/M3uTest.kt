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
        val l = parse((listOf("Aaa", "Zzz", "Zzz").mapIndexed { i, kind -> "#EXTINF:-1 tvg-id=\"$i.in\" group-title=\"$kind\",$i\nhttps://a$i" }).joinToString("\n"))
        assertEquals(listOf("Zzz", "Aaa"), Categories.of(l))
    }

    /** Home devices can be written in many ways, and a logo is asked for just like a channel. */
    @Test fun leavesOutDisguisedHomeAddressesAndLogos() {
        fun read(url: String, logo: String = "") = M3u.parse(sequenceOf("#EXTINF:-1 tvg-logo=\"$logo\",A", url)).singleOrNull()
        for (host in listOf("user@192.168.1.1", "user:pass@10.0.0.1:80", "[::1]", "[fe80::1]", "[fd00::1]:8080", "[::ffff:192.168.1.1]", "0.0.0.0", "169.254.1.1", "3232235777", "0x7f.1", "0300.0250.1.1", "127.1", "LOCALHOST", "localhost.")) {
            assertEquals(host, null, read("http://$host/a"))
            assertEquals(host, null, read("https://a.b/c", logo = "http://$host/a.png")!!.logo)
        }
        for (host in listOf("103.255.250.188:5002", "[2606:4700::1111]", "4tv.in", "user@a.b")) {
            assertTrue(host, read("http://$host/a") != null)
            assertEquals("https://$host/a.png", read("https://a.b/c", logo = "https://$host/a.png")!!.logo)
        }
    }

    /** A list someone made to hang the app: as long as one may be, full of what is slow to look through. */
    @Test(timeout = 15_000) fun readsHostileListsQuickly() {
        for (piece in listOf("a", "[", "HD ", "a=\"", " ", "(1080")) for (length in listOf(9_000, 4_900_000)) {
            val line = "#EXTINF:-1 " + piece.repeat(length / piece.length) + ",x" + piece.repeat(if (length > 9_000) 0 else 100)
            M3u.parse(generateSequence { line }.take(4_900_000 / line.length + 1).flatMap { sequenceOf(it, "https://a.b/c") })
        }
    }

    @Test fun skipsOnlyTheLineThatIsTooLong() {
        val long = "#EXTINF:-1," + "x".repeat(20_000)
        assertEquals(listOf("B"), M3u.parse(sequenceOf("#EXTINF:-1,A", long, "https://a.b/1", "#EXTINF:-1,B", "https://a.b/2")).map { it.name })
    }
}
