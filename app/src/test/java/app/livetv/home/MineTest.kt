package app.livetv.home

import org.junit.Assert.*
import org.junit.Test

class MineTest {
    private fun channel(id: String, url: String = "http://a/$id", place: String? = null) = Channel("$id.in", id, url, null, emptyList(), listOf("News"), null, null, place)
    private val all = listOf("a", "b", "c", "d").map { channel(it) }
    private fun names(channels: List<Channel>) = channels.joinToString("") { it.name }

    @Test fun whatWasPutInOrderComesFirstAndTheOthersStayBehindAsTheyWere() {
        assertEquals("dbac", names(Arrange.first(all, listOf("d.in", "gone.in", "b.in")) { it.key }))
        assertEquals("abcd", names(Arrange.first(all, emptyList()) { it.key }))
    }

    @Test fun whatPeopleMakeThemselvesIsBelowTheCategoriesUntilTheyMoveItUp() {
        assertEquals(listOf("slides", "popular", "categories", "mine", "added"), Arrange.homeRows(tv = true))
        assertEquals(listOf("slides", "again", "popular", "categories", "mine", "added"), Arrange.homeRows(tv = false))
        assertEquals("a row that came later goes to the end", listOf("popular", "slides", "categories", "mine", "added"), Arrange.first(listOf("slides", "popular", "categories", "mine", "added"), listOf("popular", "slides")) { it })
    }

    @Test fun oneGoesUpOnePlaceAndTheFirstStays() {
        assertEquals(listOf("b", "a", "c"), Arrange.up(listOf("a", "b", "c"), "b"))
        assertEquals(listOf("a", "b", "c"), Arrange.up(listOf("a", "b", "c"), "a"))
        assertEquals(listOf("a"), Arrange.up(listOf("a"), "x"))
    }

    @Test fun hiddenOnesAreGoneAndOnlyMineNeverLeavesNothing() {
        assertEquals("acd", names(Arrange.shown(all, listOf("a.in"), listOf("b.in"), only = false)))
        assertEquals("a", names(Arrange.shown(all, listOf("a.in"), listOf("b.in"), only = true)))
        assertEquals("ax", names(Arrange.shown(all + channel("x", place = OWN), listOf("a.in"), emptyList(), only = true)))
        assertEquals("acd", names(Arrange.shown(all, emptyList(), listOf("b.in"), only = true)))
    }

    @Test fun ownListGetsItsPlaceAndEmptyPlacesGoWhenOnlyOwnChannelsAreShown() {
        val some = mapOf(OWN to all, WORLD to emptyList(), GUJARATI to all, MAITHILI to emptyList())
        assertEquals(listOf(WORLD, GUJARATI, MAITHILI, OWN), Categories.places(some, only = false))
        assertEquals(listOf(GUJARATI, OWN), Categories.places(some, only = true))
        assertEquals(Categories.ELSEWHERE, Categories.places(some - OWN, only = false))
    }

    @Test fun channelsOfAnAddedListAreToldApartByTheirLink() {
        assertEquals("http://x/1", channel("a", "http://x/1", OWN).key)
        assertEquals("a.in", channel("a", "http://x/1").key)
    }

    @Test fun onlyWebLinksAreTaken() {
        assertEquals("https://example.com/tv.m3u", webLink(" example.com/tv.m3u "))
        assertEquals("http://1.2.3.4:8080/get.php?a=b&c=d", webLink("http://1.2.3.4:8080/get.php?a=b&c=d"))
        for (bad in listOf("", "aaj tak", "file:///sdcard/a.m3u", "ftp://example.com/a", "content://a.b/c", "https://", "javascript:alert(1).x y")) assertNull(bad, webLink(bad))
    }
}
