package app.sofabrowser.browser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class FingerDragTest {

    // A 1920 × 1080 screen: the rectangle is the screen less a quarter of its height on every side.
    private val left = 270f
    private val top = 270f
    private val right = 1650f
    private val bottom = 810f

    /** Records the touches and adds up how far the finger moved while down. */
    private class Recorder : FingerDrag.Finger {
        val events = mutableListOf<Triple<Char, Float, Float>>()
        var movedX = 0f
        var movedY = 0f
        private var lastX = 0f
        private var lastY = 0f
        override fun down(x: Float, y: Float) { events += Triple('D', x, y); lastX = x; lastY = y }
        override fun move(x: Float, y: Float) {
            events += Triple('M', x, y); movedX += x - lastX; movedY += y - lastY; lastX = x; lastY = y
        }
        override fun lift(x: Float, y: Float) { events += Triple('L', x, y) }
        val downs get() = events.filter { it.first == 'D' }
    }

    private fun drag(recorder: Recorder) = FingerDrag(recorder).apply { setBounds(left, top, right, bottom) }

    @Test
    fun theFingerGoesDownUnderThePointerWhenTheMoveFits() {
        assertEquals(540f, FingerDrag.grab(540f, -200f, top, bottom), 0f)
        assertEquals(540f, FingerDrag.grab(540f, 200f, top, bottom), 0f)
        // Outside the rectangle the pointer's spot is clamped inside, when that leaves room.
        assertEquals(271f, FingerDrag.grab(50f, 200f, top, bottom), 0f)
        assertEquals(809f, FingerDrag.grab(1030f, -200f, top, bottom), 0f)
    }

    @Test
    fun withoutRoomTheFingerGoesDownAtTheFarSide() {
        // Scrolling down moves the finger up: with the pointer near the top, it starts at the bottom.
        assertEquals(809f, FingerDrag.grab(50f, -200f, top, bottom), 0f)
        assertEquals(809f, FingerDrag.grab(300f, -200f, top, bottom), 0f)
        // And the mirror image near the bottom.
        assertEquals(271f, FingerDrag.grab(1030f, 200f, top, bottom), 0f)
        assertEquals(271f, FingerDrag.grab(780f, 200f, top, bottom), 0f)
    }

    @Test
    fun shareIsWhatFitsBeforeTheEdge() {
        assertEquals(1f, FingerDrag.share(540f, 540f, 0f, -100f, left, top, right, bottom), 0f)
        assertEquals(0.5f, FingerDrag.share(540f, 371f, 0f, -200f, left, top, right, bottom), 1e-6f)
        assertEquals(0f, FingerDrag.share(540f, 271f, 0f, -10f, left, top, right, bottom), 0f)
        // The tighter axis decides.
        assertEquals(0.25f, FingerDrag.share(1549f, 540f, 400f, -10f, left, top, right, bottom), 1e-6f)
    }

    @Test
    fun aPageScrollsTheSameDistanceWhereverThePointerIs() {
        for (pages in listOf(1f, -1f)) {
            for (pointerY in listOf(0f, 50f, 270f, 400f, 540f, 680f, 810f, 1030f, 1079f)) {
                val recorder = Recorder()
                val drag = drag(recorder)
                // The frame loop of CursorLayout.scrollPages: 22 % of what is left each frame, the end in one go.
                val distance = pages * 1080f * 0.875f
                var pending = distance
                while (pending != 0f) {
                    val step = if (abs(pending) < 8f) pending else pending * 0.22f
                    pending -= step
                    drag.scroll(960f, pointerY, 0f, step)
                }
                drag.end()
                assertEquals("pages $pages, pointer at y $pointerY", -distance, recorder.movedY, 0.5f)
                assertEquals(0f, recorder.movedX, 0f)
                assertFalse(drag.down)
            }
        }
    }

    @Test
    fun theFingerNeverLeavesTheRectangle() {
        val recorder = Recorder()
        val drag = drag(recorder)
        // Ten quick Channel presses add up: one frame then moves several rectangles' length.
        drag.scroll(960f, 50f, 0f, 2079f)
        drag.scroll(960f, 50f, 0f, -2079f)
        drag.scroll(10f, 1070f, -3000f, 700f)
        for ((_, x, y) in recorder.events) {
            assertTrue("x $x", x >= left + 1 && x <= right - 1)
            assertTrue("y $y", y >= top + 1 && y <= bottom - 1)
        }
        assertEquals(-700f, recorder.movedY, 0.5f)
        assertEquals(3000f, recorder.movedX, 0.5f)
    }

    @Test
    fun aLongMoveIsSplitAcrossPutDownsWithNothingLost() {
        val recorder = Recorder()
        val drag = drag(recorder)
        drag.scroll(960f, 540f, 0f, 2079f)
        assertEquals(-2079f, recorder.movedY, 0.5f)
        // Too long to fit from the pointer, so from the bottom each time; each lift before the next down.
        assertEquals(listOf(809f, 809f, 809f, 809f), recorder.downs.map { it.third })
        val kinds = recorder.events.map { it.first }.joinToString("")
        assertEquals("DMLDMLDMLDM", kinds)
    }

    @Test
    fun aDragInProgressKeepsGoingAndTurnsAround() {
        val recorder = Recorder()
        val drag = drag(recorder)
        // The right stick near the top: pushed down, then up, as a continuous drag.
        repeat(5) { drag.scroll(960f, 30f, 0f, 43f) }
        repeat(5) { drag.scroll(960f, 30f, 0f, -43f) }
        assertEquals(1, recorder.downs.size)
        assertEquals(809f, recorder.downs[0].third, 0f)
        assertEquals(0f, recorder.movedY, 0.01f)
        assertTrue(drag.down)
    }

    @Test
    fun aSidewaysScrollUsesTheSameRules() {
        val recorder = Recorder()
        val drag = drag(recorder)
        // Scrolling right with the pointer at the left edge: the finger starts at the rectangle's right side.
        drag.scroll(5f, 540f, 300f, 0f)
        assertEquals(1649f, recorder.downs[0].second, 0f)
        assertEquals(-300f, recorder.movedX, 0.01f)
    }

    @Test
    fun aRectangleWithNoRoomDoesNothing() {
        val recorder = Recorder()
        val drag = FingerDrag(recorder).apply { setBounds(0f, 0f, 0f, 0f) }
        drag.scroll(0f, 0f, 0f, 100f)
        assertTrue(recorder.events.isEmpty())
    }
}
