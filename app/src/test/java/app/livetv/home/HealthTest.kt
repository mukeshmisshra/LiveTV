package app.livetv.home

import org.junit.Assert.*
import org.junit.Test

class HealthTest {
    /** Otherwise a world channel that failed once would be called off air for ever. */
    @Test fun aResultIsCheckedAgainAfterHalfADay() {
        val c = Channel("BBCNews.uk@SD", "BBC News", "https://health-test", null, emptyList(), listOf("News"), null, null, WORLD)
        assertTrue("never checked", Health.due(c))
        for (ok in listOf(false, true)) {
            Health.mark(c, ok)
            assertFalse(Health.due(c))
            assertTrue(Health.due(c, System.currentTimeMillis() + 13 * 3600_000L))
        }
    }

    @Test fun workingChannelsComeFirstAndDeadOnesLast() {
        fun c(name: String) = Channel("$name.in", name, "https://health-test/$name", null, emptyList(), listOf("News"), null, null)
        Health.mark(c("dead"), false); Health.mark(c("works"), true)
        assertEquals(listOf("works", "unknown", "dead"), listOf("dead", "unknown", "works").map(::c).sortedBy(Health::rank).map { it.name })
        assertEquals("a dead one must be told from an unknown one", 2, Health.rank(c("dead")))
    }
}
