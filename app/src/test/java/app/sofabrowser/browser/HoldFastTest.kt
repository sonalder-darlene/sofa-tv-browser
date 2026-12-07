package app.sofabrowser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HoldFastTest {
    private val film = VideoState(position = 60.0, duration = 3600.0, paused = false, rate = 1.25)

    /** OK down, then repeats every 50 ms from Android's key repeat delay on, up to [ms]. */
    private fun HoldFast.hold(ms: Long, state: VideoState? = film): Boolean {
        var started = down(0, 0, state)
        var repeat = 1
        var t = 400L
        while (t <= ms) { started = down(repeat++, t, state) || started; t += 50 }
        return started
    }

    @Test fun shortPressShowsTheBar() {
        val h = HoldFast()
        assertFalse(h.down(0, 0, film))
        assertEquals(HoldFast.Release.ShowBar, h.up())
        assertFalse(h.holding)
    }

    @Test fun holdPlaysFastAndReleasePutsTheSpeedBack() {
        val h = HoldFast()
        assertTrue(h.hold(2000))
        assertTrue(h.holding)
        assertEquals(HoldFast.Release.Restore(1.25), h.up())
        assertFalse(h.holding)
    }

    @Test fun startsOnceOnly() {
        val h = HoldFast()
        h.down(0, 0, film)
        assertTrue(h.down(1, 400, film))
        assertFalse(h.down(2, 450, film))
        // The video now reports 2×: the speed put back is still the one from before.
        assertFalse(h.down(3, 500, film.copy(rate = 2.0)))
        assertEquals(HoldFast.Release.Restore(1.25), h.up())
    }

    @Test fun earlyRepeatWaits() {
        val h = HoldFast()
        h.down(0, 0, film)
        // A remote that repeats faster than Android's own delay.
        assertFalse(h.down(1, 100, film))
        assertTrue(h.down(2, HoldFast.HOLD_MS, film))
    }

    @Test fun repeatsOfAPressSeenElsewhereDoNothing() {
        val h = HoldFast()
        // OK went down while the bar was up; the bar then hid during the hold.
        assertFalse(h.down(5, 2000, film))
        assertFalse(h.holding)
        assertEquals(HoldFast.Release.Nothing, h.up())
    }

    @Test fun pausedLiveOrAlreadyFastVideosStayAsTheyAre() {
        for (state in listOf(film.copy(paused = true), film.copy(duration = 0.0), film.copy(rate = 2.0), null)) {
            val h = HoldFast()
            assertFalse(h.hold(2000, state))
            assertEquals(HoldFast.Release.ShowBar, h.up())
        }
    }

    @Test fun stopPutsTheSpeedBackOnce() {
        val h = HoldFast()
        h.hold(1000)
        assertEquals(1.25, h.stop()!!, 0.0)
        assertNull(h.stop())
        // The release that comes after (if any) does nothing more.
        assertEquals(HoldFast.Release.Nothing, h.up())
    }

    @Test fun stopWithoutAHold() {
        val h = HoldFast()
        h.down(0, 0, film)
        assertNull(h.stop())
        assertFalse(h.tracking)
    }
}
