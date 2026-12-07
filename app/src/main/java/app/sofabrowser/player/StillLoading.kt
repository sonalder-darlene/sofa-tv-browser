package app.sofabrowser.player

/**
 * "Still loading": in fullscreen, the video on the screen should play and hasn't moved for [AFTER_MS]. A load that
 * hangs says nothing for a long time otherwise: Media3 reports a failed load only after its retries (tens of seconds
 * with Sofa Player's 10 s timeouts), and the page's own player, whose controls Sofa hides in fullscreen, shows only
 * black. The line goes as soon as the video moves, on an error, or when fullscreen ends.
 *
 * Which video is on the screen decides what "moved" means:
 * - Sofa Player: Media3 has been buffering since it started, seeked or ran out of data ([playerLoading]), without
 *   playing on ([playerMoving]) since.
 * - The page's video (also while Sofa Player gets ready unseen under it): it isn't paused, it has reported in this
 *   fullscreen, and its last report is [AFTER_MS] old. A playing video reports twice a second; one that waits for
 *   data reports once and then goes quiet. Its silence counts from [pageShown] at the earliest.
 *
 * Only the rules live here, so they can be tested; VideoSession asks [shows] once a second in fullscreen.
 */
class StillLoading {

    /** When Sofa Player began to buffer; null while it plays on, or there is no Sofa Player. */
    private var playerSince: Long? = null

    /** The page's video counts as quiet from here at the earliest: fullscreen began, or it came back from Sofa Player. */
    private var pageFrom = 0L

    /** Sofa Player buffers from [now] (it starts, seeks or ran out of data) until [playerMoving]. A wait keeps its start. */
    fun playerLoading(now: Long) {
        if (playerSince == null) playerSince = now
    }

    /** Sofa Player is ready to play on, or it stopped. */
    fun playerMoving() {
        playerSince = null
    }

    /** The page's video is the one on the screen again from [now]. */
    fun pageShown(now: Long) {
        pageFrom = now
    }

    /**
     * Whether the line shows at [now]. [playerInView]: Sofa Player is on the screen. Otherwise the page's video is:
     * [pagePaused] null when it hasn't reported in this fullscreen (perhaps not a video at all), [pageReportAt] when
     * it last did.
     */
    fun shows(now: Long, playerInView: Boolean, pagePaused: Boolean?, pageReportAt: Long): Boolean {
        if (playerInView) return playerSince?.let { now - it >= AFTER_MS } == true
        return pagePaused == false && now - maxOf(pageReportAt, pageFrom) >= AFTER_MS
    }

    companion object {
        /** How long the video on the screen stays still before the line shows (ms). */
        const val AFTER_MS = 15_000L
    }
}
