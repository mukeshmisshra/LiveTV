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
}
