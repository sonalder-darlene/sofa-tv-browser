package app.sofabrowser.adblock

import jp.hazuki.yuzubrowser.adblock.filter.abp.ABP_PREFIX_DENY
import jp.hazuki.yuzubrowser.adblock.filter.unified.UnifiedFilter

/**
 * Network rules Sofa always adds to the enabled lists: tracking pixels at one path of a site that can't be blocked
 * whole, so the bundled domain lists can't have them. They block subresources only, never a page or a window.
 *
 * One rule per line in Adblock Plus syntax; "!" starts a comment. Only plain blocking rules are taken from here (no
 * exceptions, no $important), so they work like a list's rules: off where ad blocking is off, and a list's exception
 * or $badfilter still lets them through.
 */
object BuiltInBlocking {

    private const val RULES = """
! An ad conversion pixel on Twitter's link shortener, whose other addresses are links people open.
||t.co/i/adsct
! Google's remarketing pixel, on google.com itself.
||google.com/pagead/1p-user-list/
"""

    /** The rules above, parsed and tagged as a list's are. */
    val filters: List<Pair<String, UnifiedFilter>> by lazy {
        CompiledList.parse(RULES.trimIndent().reader().buffered()).filters[ABP_PREFIX_DENY].orEmpty()
    }
}
