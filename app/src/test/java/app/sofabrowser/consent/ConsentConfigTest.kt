package app.sofabrowser.consent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Sofa refuses and never accepts: the engine must never be set up in a way that could press "Accept". */
class ConsentConfigTest {
    @Test fun onlyEverOptsOut() {
        for (enabled in listOf(true, false)) for (main in listOf(true, false)) {
            val c = ConsentRefusal.config(enabled, main)
            assertEquals("optOut", c.getString("autoAction"))
            // "tier1" and "tier2" let the engine's button-text guessing press "OK" or "Accept".
            assertEquals("off", c.getString("heuristicMode"))
            assertFalse(c.toString().contains("optIn"))
            assertFalse(c.toString().contains("tier"))
            assertEquals(true, c.getBoolean("isMainWorld"))
            assertEquals(enabled, c.getBoolean("enabled"))
        }
    }

    /** A frame gets the rules for its own address only when WebView vouches for that address's origin. */
    @Test fun aFrameCantClaimAnotherSitesAddress() {
        val origin = "https://news.example"
        assertEquals("https://news.example/a/page?x=1", ConsentRefusal.frameUrl("https://news.example/a/page?x=1", origin))
        assertEquals("https://news.example", ConsentRefusal.frameUrl("https://news.example", origin))
        assertEquals("https://news.example/", ConsentRefusal.frameUrl("https://news.example/", "$origin/"))
        // Another site, a longer name that starts the same, another scheme or port, or nothing at all: just the origin.
        for (claimed in listOf("https://other.example/", "https://news.example.other.example/", "http://news.example/",
            "https://news.example:8443/", "", "not a url")) {
            assertEquals(claimed, "https://news.example/", ConsentRefusal.frameUrl(claimed, origin))
        }
    }
}
