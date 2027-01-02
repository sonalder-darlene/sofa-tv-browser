package app.sofabrowser.browser

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NumberKeySeekTest {
    private val film = VideoState(15.0, 3600.0, false, 1.0)

    @Test
    fun anEarlierReportCannotMoveTheBarBackBetweenTwoJumps() {
        val seek = PageSeek()
        val page = film.copy(frame = "main")
        val first = seek.request(page, 1800.0)
        val second = seek.request(page, 2160.0)
        val old = page.copy(position = 1800.0, paused = true, rate = 1.5, seekId = first)
        assertEquals(old.copy(position = 2160.0), seek.forBar(old))
        val refused = page.copy(seekId = second)
        assertEquals(refused, seek.forBar(refused))
        assertNull(seek.target)
    }

    @Test
    fun aJumpDoesNotFollowAnotherVideo() {
        val seek = PageSeek()
        val page = film.copy(frame = "main")
        for (next in listOf(page.copy(frame = "other"), page.copy(duration = 900.0))) {
            seek.request(page, 1800.0)
            assertEquals(next, seek.forBar(next))
            assertNull(seek.target)
        }
    }

    @Test
    fun zeroRestartsAndEachDigitJumpsToATenthOfTheFilm() {
        for (digit in 0..9) {
            assertEquals(digit * 360.0, film.numberKeyTarget(KeyEvent.KEYCODE_0 + digit)!!, 0.0)
            assertEquals(digit * 360.0, film.numberKeyTarget(KeyEvent.KEYCODE_NUMPAD_0 + digit)!!, 0.0)
        }
        val paused = film.copy(duration = 61.5, paused = true)
        assertEquals(30.75, paused.numberKeyTarget(KeyEvent.KEYCODE_5)!!, 0.0)
    }

    @Test
    fun liveOrUnknownLengthsAndOtherKeysDoNotSeek() {
        for (duration in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertNull(film.copy(duration = duration).numberKeyTarget(KeyEvent.KEYCODE_5))
        }
        assertNull(film.numberKeyTarget(KeyEvent.KEYCODE_DPAD_LEFT))
        assertNull(film.numberKeyTarget(KeyEvent.KEYCODE_ENTER))
    }
}
