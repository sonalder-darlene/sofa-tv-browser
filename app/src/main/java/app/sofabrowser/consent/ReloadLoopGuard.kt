package app.sofabrowser.consent

import app.sofabrowser.adblock.Sites
import app.sofabrowser.browser.PageHeaders

/**
 * Some sites load again once their cookie banner is refused, and show it again: refusing it each time would reload the
 * page for ever. When one page had its banner refused [MAX] times within [WINDOW_MS] and starts once more, its site is
 * left alone: the banner stays, for the user to answer. One per WebView, in memory only.
 *
 * A refusal counts when the banner is found, before it is answered: the reload may come before any word of the result.
 * Plain Kotlin, so the rules are unit-tested.
 */
internal class ReloadLoopGuard {
    private val refusals = ArrayList<Pair<String, Long>>()
    private val leftAlone = HashSet<String>()
    private var page = ""
    private var site: String? = null
    /** The page on screen already counts: several of its frames may have a banner. */
    private var counted = false

    /** Whether the site of the page on screen is left alone. */
    val stopped get() = site in leftAlone

    /** A page starts at [url]. True when that makes its site one to leave alone: say so, once. */
    fun pageStarted(url: String, now: Long): Boolean {
        // Without the query, which may change with each reload.
        page = url.substringBefore('#').substringBefore('?')
        site = PageHeaders.origin(url)?.host?.let(Sites::of)
        counted = false
        refusals.removeAll { now - it.second > WINDOW_MS }
        return refusals.count { it.first == page } >= MAX && site?.let(leftAlone::add) == true
    }

    /** A banner was found on the page on screen and is about to be refused. */
    fun bannerFound(now: Long) {
        if (counted) return
        counted = true
        refusals += page to now
    }

    /** That banner could only be hidden: no answer was given, so no reload can come of it. */
    fun onlyHidden() {
        if (!counted) return
        counted = false
        refusals.removeAt(refusals.lastIndex)
    }

    companion object {
        const val MAX = 2
        const val WINDOW_MS = 30_000L
    }
}
