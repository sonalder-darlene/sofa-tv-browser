package app.sofabrowser.browser

/**
 * Hold OK for 2×: in fullscreen with the bar hidden, holding OK plays the video at [FAST] until it is let go, then the
 * speed it had comes back. A short press brings the bar up, on release, so a hold doesn't flash it first.
 *
 * Some TV remotes over HDMI-CEC send OK once without repeats, however long it is held, and Android then lets it go by
 * itself about half a second later: the real release never arrives. A press that lasts [LONG_MS] or more without a
 * repeat therefore turns 2× on until the next key ([toggled]), which ends it as it would end a hold.
 *
 * Only the rules live here, so they can be tested; the fullscreen session gives it OK's key events and the video's
 * state, and sends the speeds it returns. A hold starts only on a playing video with a length (a live stream at 2×
 * would only run into its live edge) and slower than [FAST]. Anything that might lose OK's release (another key,
 * leaving fullscreen, the app going out of sight) calls [stop], so the video never stays fast by mistake.
 */
class HoldFast {

    /** OK went down with the bar hidden, and its release hasn't come yet. */
    private var pressed = false

    /** The press OK is in has repeated: it is a hold, never a toggle. */
    private var repeated = false

    /** The speed to put back while a hold or a toggle lasts; null when none does. */
    private var restoreTo: Double? = null

    /** 2× is on until the next key, from a long press that didn't repeat. */
    var toggled = false
        private set

    /** The video has reported [FAST] since the toggle began, so a later other speed is the site's own. */
    private var seenFast = false

    val holding get() = restoreTo != null

    /** OK is down from a press this class saw start; its repeats and release are then its own. */
    val tracking get() = pressed

    /**
     * OK down (the first event or a repeat), [heldMs] after it went down, with the video in [state]: true when a hold
     * starts now, and the video should play at [FAST].
     */
    fun down(repeat: Int, heldMs: Long, state: VideoState?): Boolean {
        if (repeat == 0) { pressed = true; repeated = false; return false }
        if (pressed) repeated = true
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
        /** A long press that didn't repeat: the video plays at [FAST] until the next key. */
        data object Toggle : Release
        /** OK went down elsewhere (the bar was up): nothing to do here. */
        data object Nothing : Release
    }

    /** OK let go, [heldMs] after it went down, with the video in [state]. */
    fun up(heldMs: Long, state: VideoState?): Release {
        val was = pressed
        pressed = false
        restoreTo?.let { restoreTo = null; return Release.Restore(it) }
        if (!was) return Release.Nothing
        if (repeated || heldMs < LONG_MS || state == null || !allowed(state)) return Release.ShowBar
        restoreTo = state.rate
        toggled = true
        seenFast = false
        return Release.Toggle
    }

    /**
     * The video reports [state] during a toggle: null while it plays on at [FAST]. If it was paused, the speed to put
     * back comes as [Release.Restore]; if the site set another speed itself, [Release.Nothing], and that speed stays.
     * Reports from before the change to [FAST] reached the video are not taken for the site's.
     */
    fun video(state: VideoState): Release? {
        if (!toggled) return null
        if (state.paused) return Release.Restore(stop()!!)
        if (state.rate >= FAST - 0.01 && state.rate <= FAST + 0.01) { seenFast = true; return null }
        if (!seenFast) return null
        stop()
        return Release.Nothing
    }

    /** The hold or toggle ends without OK's release: the speed to put back, or null if none was on. */
    fun stop(): Double? {
        pressed = false
        toggled = false
        return restoreTo.also { restoreTo = null }
    }

    companion object {
        const val FAST = 2.0

        /** How long OK is held before the video speeds up; Android's own key repeat starts about then. */
        const val HOLD_MS = 300L

        /**
         * How long a press without repeats lasts before it turns 2× on until the next key. Short presses take well
         * under 200 ms; a remote that sends OK once is let go by Android about 550 ms after it went down (measured on
         * a TV). It is also past Android's usual 400 ms key repeat delay, so a remote that repeats has repeated by
         * then and keeps the plain hold.
         */
        const val LONG_MS = 450L

        fun allowed(state: VideoState) = !state.paused && state.duration > 0 && state.rate < FAST - 0.01
    }
}
