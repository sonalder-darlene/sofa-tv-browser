package app.sofabrowser.adblock

/**
 * Element-hiding exceptions Sofa always adds on top of the enabled lists. EasyList leaves site fixes to the blockers
 * that use it (uBlock Origin and AdGuard ship their own), so a few of its generic hiding rules hide a site's ad-blocker
 * bait: an empty element the site checks for, and when it finds it hidden, walls the page off or stops its videos.
 *
 * One rule per line, in the usual "domains#@#selector" syntax; "!" starts a comment. Only element-hiding exceptions
 * are taken from here, so an entry can un-hide a bait element but never lets an ad or tracker request through.
 * Each exception covers the site and its subdomains, and nothing changes on other sites.
 */
object BuiltInExceptions {

    private const val RULES = """
! A video site checks its "ad_box" bait and shows an ad-blocker wall that pauses the video (also in AdGuard Base).
dailymotion.com#@#.ad_box:not(.text-ad)
"""

    /** The exceptions above, parsed; anything that isn't an element-hiding exception is dropped. */
    val cosmetics: List<CosmeticRule> by lazy {
        CompiledList.parse(RULES.trimIndent().reader().buffered()).cosmetics
            .filter { it.kind == CosmeticRule.EXCEPTION }
    }
}
