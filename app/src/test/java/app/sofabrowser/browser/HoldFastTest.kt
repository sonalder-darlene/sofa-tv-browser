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
        assertEquals(HoldFast.Release.ShowBar, h.up(120, film))
        assertFalse(h.holding)
    }

    @Test fun holdPlaysFastAndReleasePutsTheSpeedBack() {
        val h = HoldFast()
        assertTrue(h.hold(2000))
        assertTrue(h.holding)
        assertEquals(HoldFast.Release.Restore(1.25), h.up(2000, film))
        assertFalse(h.holding)
    }

    @Test fun startsOnceOnly() {
        val h = HoldFast()
        h.down(0, 0, film)
        assertTrue(h.down(1, 400, film))
        assertFalse(h.down(2, 450, film))
        // The video now reports 2×: the speed put back is still the one from before.
        assertFalse(h.down(3, 500, film.copy(rate = 2.0)))
        assertEquals(HoldFast.Release.Restore(1.25), h.up(500, film))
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
        assertEquals(HoldFast.Release.Nothing, h.up(2000, film))
    }

    @Test fun pausedLiveOrAlreadyFastVideosStayAsTheyAre() {
        for (state in listOf(film.copy(paused = true), film.copy(duration = 0.0), film.copy(rate = 2.0), null)) {
            val h = HoldFast()
            assertFalse(h.hold(2000, state))
            assertEquals(HoldFast.Release.ShowBar, h.up(2000, state))
        }
    }

    @Test fun stopPutsTheSpeedBackOnce() {
        val h = HoldFast()
        h.hold(1000)
        assertEquals(1.25, h.stop()!!, 0.0)
        assertNull(h.stop())
        // The release that comes after (if any) does nothing more.
        assertEquals(HoldFast.Release.Nothing, h.up(1000, film))
    }

    @Test fun stopWithoutAHold() {
        val h = HoldFast()
        h.down(0, 0, film)
        assertNull(h.stop())
        assertFalse(h.tracking)
    }

    // Remotes that send OK once, without repeats, and whose release Android makes up about 550 ms later.

    /** OK down, then its release [ms] later, with no repeat in between. */
    private fun HoldFast.once(ms: Long, state: VideoState? = film): HoldFast.Release {
        assertFalse(down(0, 0, state))
        return up(ms, state)
    }

    @Test fun longPressWithoutRepeatsTurns2xOnUntilTheNextKey() {
        val h = HoldFast()
        assertEquals(HoldFast.Release.Toggle, h.once(551))
        assertTrue(h.toggled)
        assertTrue(h.holding)
        assertFalse(h.tracking)
        // The next key, whichever it is, puts the speed from before back.
        assertEquals(1.25, h.stop()!!, 0.0)
        assertFalse(h.toggled)
        assertFalse(h.holding)
        assertNull(h.stop())
    }

    @Test fun aToggleRestoresTheSpeedItFound() {
        val h = HoldFast()
        assertEquals(HoldFast.Release.Toggle, h.once(551, film.copy(rate = 1.5)))
        assertEquals(1.5, h.stop()!!, 0.0)
    }

    @Test fun pressJustUnderTheThresholdIsShort() {
        val h = HoldFast()
        assertEquals(HoldFast.Release.ShowBar, h.once(HoldFast.LONG_MS - 1))
        assertFalse(h.toggled)
        assertEquals(HoldFast.Release.Toggle, HoldFast().once(HoldFast.LONG_MS))
    }

    @Test fun shortPressesStayShort() {
        for (ms in listOf(70L, 170L)) {
            val h = HoldFast()
            assertEquals(HoldFast.Release.ShowBar, h.once(ms))
            assertFalse(h.holding)
        }
    }

    @Test fun aRepeatingHoldLeavesNoToggleBehind() {
        for (ms in listOf(400L, 551L, 2000L)) {
            val h = HoldFast()
            assertTrue(h.hold(ms))
            assertEquals(HoldFast.Release.Restore(1.25), h.up(ms, film))
            assertFalse(h.toggled)
            assertFalse(h.holding)
            assertNull(h.stop())
        }
    }

    @Test fun aRepeatThatStartsNoHoldIsNoToggleEither() {
        // A paused video: OK repeated but nothing sped up; its release only brings the bar up, as before.
        val h = HoldFast()
        val paused = film.copy(paused = true)
        h.hold(600, paused)
        assertEquals(HoldFast.Release.ShowBar, h.up(600, film))
        assertFalse(h.toggled)
    }

    @Test fun noToggleOnPausedLiveOrAlreadyFastVideos() {
        for (state in listOf(film.copy(paused = true), film.copy(duration = 0.0), film.copy(rate = 2.0), null)) {
            val h = HoldFast()
            assertEquals(HoldFast.Release.ShowBar, h.once(551, state))
            assertFalse(h.toggled)
        }
    }

    @Test fun aToggleEndsWhenTheVideoPauses() {
        val h = HoldFast()
        h.once(551)
        assertNull(h.video(film.copy(rate = 2.0)))
        assertEquals(HoldFast.Release.Restore(1.25), h.video(film.copy(rate = 2.0, paused = true)))
        assertFalse(h.toggled)
        assertNull(h.stop())
    }

    @Test fun aToggleGivesWayToTheSitesOwnSpeed() {
        val h = HoldFast()
        h.once(551)
        // Reports from before 2× reached the video change nothing.
        assertNull(h.video(film))
        assertTrue(h.toggled)
        assertNull(h.video(film.copy(rate = 2.0)))
        // The site set 1× itself, say for the next video: the toggle ends and that speed stays.
        assertEquals(HoldFast.Release.Nothing, h.video(film.copy(rate = 1.0)))
        assertFalse(h.toggled)
        assertNull(h.stop())
    }

    @Test fun videoReportsDoNotTouchAHold() {
        val h = HoldFast()
        h.hold(1000)
        assertNull(h.video(film.copy(paused = true)))
        assertTrue(h.holding)
    }
}
