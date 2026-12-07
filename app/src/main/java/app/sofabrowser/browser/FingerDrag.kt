package app.sofabrowser.browser

import kotlin.math.min

/**
 * The synthetic finger drags that scroll a page for the pointer, the right stick, scroll mode and Channel+/−.
 *
 * The finger stays inside an inner rectangle ([setBounds]), at least a pixel from its edges, so a drag never starts
 * near the screen's edge. It moves against the scroll and goes down under the pointer when the move fits from there,
 * or else at the side of the rectangle it moves away from ([grab]): where the pointer is never stops a scroll. When
 * it reaches the rectangle's edge it is lifted (with CANCEL, so there is no fling) and put down again, and the rest of
 * the move is made at once, so no part of a scroll is lost.
 */
internal class FingerDrag(private val finger: Finger) {

    /** Where the synthetic touches go; [lift] must not fling. */
    interface Finger {
        fun down(x: Float, y: Float)
        fun move(x: Float, y: Float)
        fun lift(x: Float, y: Float)
    }

    private var left = 0f
    private var top = 0f
    private var right = 0f
    private var bottom = 0f

    var down = false
        private set
    var x = 0f
        private set
    var y = 0f
        private set

    fun setBounds(left: Float, top: Float, right: Float, bottom: Float) {
        this.left = left; this.top = top; this.right = right; this.bottom = bottom
    }

    /** Scrolls by ([dx], [dy]), for a pointer at ([pointerX], [pointerY]). */
    fun scroll(pointerX: Float, pointerY: Float, dx: Float, dy: Float) {
        if (right - left <= 2 || bottom - top <= 2) return
        var mx = -dx
        var my = -dy
        repeat(MAX_GRABS_PER_STEP) {
            if (!down) {
                x = grab(pointerX, mx, left, right)
                y = grab(pointerY, my, top, bottom)
                finger.down(x, y)
                down = true
            }
            val share = share(x, y, mx, my, left, top, right, bottom)
            if (share > 0f) {
                x += mx * share
                y += my * share
                finger.move(x, y)
            }
            if (share >= 1f) return
            mx -= mx * share
            my -= my * share
            end()
        }
    }

    /** Lifts the finger, if it is down. */
    fun end() {
        if (!down) return
        finger.lift(x, y)
        down = false
    }

    companion object {
        /** Put-downs one scroll step may use: room for the first frame of ten Channel presses in a row. */
        private const val MAX_GRABS_PER_STEP = 8

        /**
         * Where the finger goes down on one axis, for a finger [move] along it, inside [lo]..[hi]: under the
         * [pointer] (clamped inside) when the move fits from there, or else at the side the finger moves away from.
         */
        fun grab(pointer: Float, move: Float, lo: Float, hi: Float): Float {
            val at = pointer.coerceIn(lo + 1, hi - 1)
            return when {
                move < 0 && at + move < lo + 1 -> hi - 1
                move > 0 && at + move > hi - 1 -> lo + 1
                else -> at
            }
        }

        /** The share (0..1) of the finger move ([mx], [my]) from ([x], [y]) that stays inside the rectangle. */
        fun share(x: Float, y: Float, mx: Float, my: Float, left: Float, top: Float, right: Float, bottom: Float): Float =
            min(axis(x, mx, left, right), axis(y, my, top, bottom)).coerceIn(0f, 1f)

        private fun axis(p: Float, m: Float, lo: Float, hi: Float) = when {
            m < 0 -> (lo + 1 - p) / m
            m > 0 -> (hi - 1 - p) / m
            else -> 1f
        }
    }
}
