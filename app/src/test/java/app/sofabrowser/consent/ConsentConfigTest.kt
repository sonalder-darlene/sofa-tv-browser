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
}
