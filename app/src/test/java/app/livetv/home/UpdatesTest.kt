package app.livetv.home

import org.junit.Assert.*
import org.junit.Test

class UpdatesTest {
    @Test fun aHigherNumberIsNewer() {
        assertTrue(Updates.newer("3.6", "3.5"))
        assertTrue(Updates.newer("4.0", "3.9"))
        assertTrue("3.10 comes after 3.9", Updates.newer("3.10", "3.9"))
        assertTrue(Updates.newer("3.5.1", "3.5"))
    }

    @Test fun theSameOrAnOlderOneIsNot() {
        assertFalse(Updates.newer("3.5", "3.5"))
        assertFalse(Updates.newer("3.5.0", "3.5"))
        assertFalse(Updates.newer("3.4", "3.5"))
        assertFalse(Updates.newer("3.9", "3.10"))
    }

    @Test fun readsTheVersionFromWhereGitHubPointsTo() {
        assertEquals("3.6", Updates.versionIn("https://github.com/mukeshmisshra/LiveTV/releases/tag/v3.6"))
        assertEquals("3.6", Updates.versionIn("https://github.com/mukeshmisshra/LiveTV/releases/tag/3.6"))
    }

    @Test fun anythingElseIsNoVersion() {
        assertNull(Updates.versionIn(null))
        assertNull("no release yet", Updates.versionIn("https://github.com/mukeshmisshra/LiveTV/releases"))
        assertNull(Updates.versionIn("https://hotel-wifi.example/login"))
        assertNull(Updates.versionIn("https://github.com/mukeshmisshra/LiveTV/releases/tag/v3.6/../../evil"))
        assertNull(Updates.versionIn("https://github.com/mukeshmisshra/LiveTV/releases/tag/beta"))
    }

    @Test fun whatIsNewIsThereInEveryLanguage() {
        val text = java.io.File("src/main/assets/news.txt").readText()
        val english = Updates.newsIn(text, "en")
        assertTrue(english.size in 1..8)
        for (code in Languages.CODES.drop(1)) Updates.newsIn(text, code).let { assertEquals(code, english.size, it.size); assertNotEquals(code, english, it) }
    }

    @Test fun whatIsNewFallsBackToEnglish() {
        assertEquals(listOf("One", "Two"), Updates.newsIn("en\nOne\nTwo\n\nhi\nएक\nदो\n", "ta"))
        assertEquals(listOf("एक", "दो"), Updates.newsIn("en\nOne\nTwo\n\nhi\nएक\nदो\n", "hi"))
        assertEquals(emptyList<String>(), Updates.newsIn("", "hi"))
    }
}
