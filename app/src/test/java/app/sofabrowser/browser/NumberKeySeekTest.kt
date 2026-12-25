package app.sofabrowser.browser

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NumberKeySeekTest {
    private val film = VideoState(15.0, 3600.0, false, 1.0)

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
