package app.sofabrowser.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StillLoadingTest {
    private val after = StillLoading.AFTER_MS

    /** Sofa Player on the screen (the page's report doesn't count then). */
    private fun StillLoading.player(now: Long) = shows(now, playerInView = true, pagePaused = false, pageReportAt = 0)

    /** The page's video on the screen, playing, last reported at [reportAt]. */
    private fun StillLoading.page(now: Long, reportAt: Long, paused: Boolean? = false) =
        shows(now, playerInView = false, pagePaused = paused, pageReportAt = reportAt)

    // Sofa Player in view

    @Test fun playerShowsOnlyAfterTheDelay() {
        val s = StillLoading().apply { playerLoading(1000) }
        assertFalse(s.player(1000 + after - 1))
        assertTrue(s.player(1000 + after))
    }

    @Test fun playerThatPlaysOnSaysNothing() {
        val s = StillLoading()
        assertFalse(s.player(1_000_000))
        s.playerLoading(1000)
        s.playerMoving()
        assertFalse(s.player(1000 + after * 3))
    }

    @Test fun aSeekDuringAWaitKeepsItsStart() {
        // Buffering since the start; a seek meanwhile doesn't start the count again.
        val s = StillLoading().apply { playerLoading(1000) }
        s.playerLoading(10_000)
        assertTrue(s.player(1000 + after))
    }

    @Test fun aStallWhilePlayingCountsFromItsOwnStart() {
        // It played, then ran out of data a minute in: the count starts there.
        val s = StillLoading().apply { playerLoading(1000) }
        s.playerMoving()
        s.playerLoading(60_000)
        assertFalse(s.player(60_000 + after - 1))
        assertTrue(s.player(60_000 + after))
    }

    @Test fun playerWaitingUnseenSaysNothingWhileThePagesVideoPlays() {
        // Sofa Player gets ready under the page's video, which reports twice a second.
        val s = StillLoading().apply { pageShown(0); playerLoading(1000) }
        assertFalse(s.page(1000 + after * 3, reportAt = 1000 + after * 3 - 500))
    }

    // The page's video in view

    @Test fun pageShowsOnceItsReportsStopForTheDelay() {
        val s = StillLoading().apply { pageShown(0) }
        assertFalse(s.page(5000 + after - 1, reportAt = 5000))
        assertTrue(s.page(5000 + after, reportAt = 5000))
    }

    @Test fun pagePausedByTheViewerSaysNothing() {
        val s = StillLoading().apply { pageShown(0) }
        assertFalse(s.page(after * 4, reportAt = 1000, paused = true))
    }

    @Test fun pageThatNeverReportedSaysNothing() {
        // Fullscreen of something that isn't a video, or a video Sofa can't reach: no word about loading.
        val s = StillLoading().apply { pageShown(0) }
        assertFalse(s.page(after * 4, reportAt = 0, paused = null))
    }

    @Test fun pageSilenceCountsFromWhenItCameBack() {
        // Its last report is from before Sofa Player took over; back on the screen, it gets the full delay again.
        val s = StillLoading().apply { pageShown(0) }
        s.pageShown(100_000)
        assertFalse(s.page(100_000 + after - 1, reportAt = 2000))
        assertTrue(s.page(100_000 + after, reportAt = 2000))
    }
}
