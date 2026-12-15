package app.sofabrowser.adblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CosmeticsTest {

    private fun rules(text: String) =
        RuleSet.Builder().apply { add(CompiledList.parse(text.trimIndent().reader().buffered())) }.build()

    private fun RuleSet.page(url: String) = cosmeticsFor(RequestUrl(url))

    @Test
    fun siteRulesApplyToTheSiteAndItsSubdomains() {
        val r = rules("""
            news.example##.sponsored
            news.example,~m.news.example##.sidebar-ad
            shop.*###top-banner
        """)
        assertEquals(listOf(".sponsored", ".sidebar-ad"), r.page("https://www.news.example/a")?.selectors)
        assertEquals(listOf(".sponsored"), r.page("https://m.news.example/")?.selectors)
        assertEquals(listOf("#top-banner"), r.page("https://shop.co.uk/")?.selectors)
        assertEquals(listOf("#top-banner"), r.page("https://www.shop.com/")?.selectors)
        assertEquals(emptyList<String>(), r.page("https://shop.evil.com/")?.selectors)
        assertEquals(emptyList<String>(), r.page("https://notnews.example/")?.selectors)
    }

    @Test
    fun genericRulesWithAClassOrIdAreLookedUpOnlyForNamesThePageUses() {
        val r = rules("""
            ##.ad-banner
            ###ad_top
            ##.adbox > .inner
            ##div[id^="google_ads_"]
            ##ins.adsbygoogle
            example.com#@#.ad-banner
        """)
        val page = r.page("https://site.test/")!!
        // Selectors that don't start with a class or id go to every page.
        assertEquals(listOf("div[id^=\"google_ads_\"]", "ins.adsbygoogle"), page.selectors)
        assertTrue(page.generic)
        assertEquals(listOf(".ad-banner", "#ad_top", ".adbox > .inner"),
            r.cosmetics.forKeys(page, listOf(".ad-banner", "#ad_top", ".adbox", ".header")))
        assertEquals(emptyList<String>(), r.cosmetics.forKeys(page, listOf(".ad", "#main")))
        // An exception for one site removes the selector there only.
        val excepted = r.page("https://www.example.com/")!!
        assertEquals(emptyList<String>(), r.cosmetics.forKeys(excepted, listOf(".ad-banner")))
    }

    @Test
    fun aGenericExceptionRemovesASelectorEverywhere() {
        val r = rules("##.ad\nnews.example##.ad\n#@#.ad")
        assertEquals(emptyList<String>(), r.page("https://news.example/")?.selectors)
        assertEquals(emptyList<String>(), r.cosmetics.forKeys(r.page("https://a.test/")!!, listOf(".ad")))
    }

    @Test
    fun pageExceptionsSwitchElementHidingOff() {
        val r = rules("""
            ##.ad
            ##[data-ad]
            video.example##.promo
            @@||video.example^${'$'}generichide
            @@||mail.example^${'$'}elemhide
            @@||bank.example^${'$'}document
        """)
        val video = r.page("https://video.example/watch")!!
        assertEquals(listOf(".promo"), video.selectors)
        assertFalse(video.generic)
        assertEquals(emptyList<String>(), r.cosmetics.forKeys(video, listOf(".ad")))
        assertNull(r.page("https://mail.example/"))
        assertNull(r.page("https://bank.example/"))
    }

    @Test
    fun selectorsThatCouldLeaveTheirRuleOrRunScriptAreRefused() {
        val out = mutableListOf<CosmeticRule>()
        assertFalse(CosmeticRule.parse("##.a{} body{background:url(https://tracker.test/)}", out))
        assertFalse(CosmeticRule.parse("##.a /* comment", out))
        assertFalse(CosmeticRule.parse("##@import url(x)", out))
        assertFalse(CosmeticRule.parse("example.com##+js(set-constant, x, 1)", out))
        assertFalse(CosmeticRule.parse("example.com##^script:has-text(ad)", out))
        assertFalse(CosmeticRule.parse("example.com##.x:has-text(Sponsored)", out))
        assertFalse(CosmeticRule.parse("example.com#\$#.x { color: red }", out))
        assertFalse(CosmeticRule.parse("/example\\.com/##.ad", out))
        assertTrue(out.isEmpty())
        assertTrue(CosmeticRule.parse("example.com##.ad:has(> .sponsor)", out))
        assertTrue(CosmeticRule.parse("##a[href^=\"https://ads.example/\"]", out))
    }

    @Test
    fun keysAreTheLeadingClassOrId() {
        assertEquals(".ad", CosmeticRule.key(".ad"))
        assertEquals(".ad-box", CosmeticRule.key(".ad-box > img"))
        assertEquals("#ad_top", CosmeticRule.key("#ad_top.wide"))
        assertNull(CosmeticRule.key("div.ad"))
        assertNull(CosmeticRule.key("[class^=\"ad\"]"))
        assertNull(CosmeticRule.key(".ad\\:x"))
        assertNull(CosmeticRule.key(".1x"))
    }

    @Test
    fun builtInExceptionsUnhideABaitOnItsSiteOnly() {
        val site = baitExceptionSite()
        // Lines as EasyList writes them, plus one site rule.
        val r = rules("""
            ##.ad_box:not(.text-ad)
            ##.ad_box_top
            ###top_ad_box
            ##div[id^="div-gpt-ad"]
            takken-k.co.jp#@#.ad_box:not(.text-ad)
            $site##div[class^="AdBanner"]
        """)
        val keys = listOf(".ad_box", ".ad_box_top", "#top_ad_box")
        for (url in listOf("https://$site/", "https://www.$site/video/x1", "https://geo.$site/player.html")) {
            val page = r.page(url)!!
            assertEquals(listOf(".ad_box_top", "#top_ad_box"), r.cosmetics.forKeys(page, keys))
            assertEquals(listOf("div[class^=\"AdBanner\"]", "div[id^=\"div-gpt-ad\"]"), page.selectors)
        }
        for (url in listOf("https://news.example/", "https://not$site/", "https://$site.evil.test/")) {
            assertEquals(listOf(".ad_box:not(.text-ad)", ".ad_box_top", "#top_ad_box"), r.cosmetics.forKeys(r.page(url)!!, keys))
        }
    }

    @Test
    fun builtInExceptionsAreOnlyElementHidingExceptions() {
        assertTrue(BuiltInExceptions.cosmetics.isNotEmpty())
        assertTrue(BuiltInExceptions.cosmetics.all { it.kind == CosmeticRule.EXCEPTION && it.domain.isNotEmpty() })
        // Nothing is blocked or let through by them: a set with no lists has only the built-in blocking rules.
        assertEquals(BuiltInBlocking.filters.size, RuleSet.EMPTY.rules)
        assertEquals(emptyList<String>(), RuleSet.EMPTY.cosmeticsFor(RequestUrl("https://www.${baitExceptionSite()}/"))?.selectors)
    }

    /** The site of the built-in exception for the ".ad_box" bait, read from the rule itself. */
    private fun baitExceptionSite() =
        BuiltInExceptions.cosmetics.single { it.selector == ".ad_box:not(.text-ad)" }.domain

    @Test
    fun hostsCommentsAreNotElementRules() {
        val list = CompiledList.parse("# Title: hosts\n#0.0.0.0 old.test\n###ad\n".reader().buffered())
        assertEquals(1, list.cosmetics.size)
        assertEquals(0, list.skipped)
    }
}
