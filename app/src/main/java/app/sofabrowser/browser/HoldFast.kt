package app.sofabrowser.browser

/**
 * Hold OK for 2×: in fullscreen with the bar hidden, holding OK plays the video at [FAST] until it is let go, then the
 * speed it had comes back. A short press brings the bar up, on release, so a hold doesn't flash it first.
 *
 * Only the rules live here, so they can be tested; the fullscreen session gives it OK's key events and the video's
 * state, and sends the speeds it returns. A hold starts only on a playing video with a length (a live stream at 2×
 * would only run into its live edge) and slower than [FAST]. Anything that might lose OK's release (another key,
 * leaving fullscreen, the app going out of sight) calls [stop], so the video never stays fast by mistake.
 */
class HoldFast {

    /** OK went down with the bar hidden, and its release hasn't come yet. */
    private var pressed = false

    /** The speed to put back while a hold lasts; null when none does. */
    private var restoreTo: Double? = null

    val holding get() = restoreTo != null

    /** OK is down from a press this class saw start; its repeats and release are then its own. */
    val tracking get() = pressed

    /**
     * OK down (the first event or a repeat), [heldMs] after it went down, with the video in [state]: true when a hold
     * starts now, and the video should play at [FAST].
     */
    fun down(repeat: Int, heldMs: Long, state: VideoState?): Boolean {
        if (repeat == 0) { pressed = true; return false }
        if (!pressed || holding || heldMs < HOLD_MS || state == null || !allowed(state)) return false
        restoreTo = state.rate
        return true
    }

    /** What letting go of OK leads to. */
    sealed interface Release {
        /** A short press: the bar comes up. */
        data object ShowBar : Release
        /** A hold ended: the video plays at [rate] again. */
        data class Restore(val rate: Double) : Release
        /** OK went down elsewhere (the bar was up): nothing to do here. */
        data object Nothing : Release
    }

    fun up(): Release {
        val was = pressed
        pressed = false
        restoreTo?.let { restoreTo = null; return Release.Restore(it) }
        return if (was) Release.ShowBar else Release.Nothing
    }

    /** The hold ends without OK's release: the speed to put back, or null if no hold was on. */
    fun stop(): Double? {
        pressed = false
        return restoreTo.also { restoreTo = null }
    }

    companion object {
        const val FAST = 2.0

        /** How long OK is held before the video speeds up; Android's own key repeat starts about then. */
        const val HOLD_MS = 300L

        fun allowed(state: VideoState) = !state.paused && state.duration > 0 && state.rate < FAST - 0.01
    }
}
