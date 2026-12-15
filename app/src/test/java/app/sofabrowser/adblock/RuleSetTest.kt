package app.sofabrowser.adblock

import jp.hazuki.yuzubrowser.adblock.core.ContentRequest
import jp.hazuki.yuzubrowser.adblock.getContentType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

class RuleSetTest {

    private fun compile(text: String) = CompiledList.parse(text.trimIndent().reader().buffered())

    private fun rules(vararg lists: String) = RuleSet.Builder().apply { lists.forEach { add(compile(it)) } }.build()

    /** Whether [url] is blocked as a request with [accept] on a page at [page]. */
    private fun RuleSet.blocks(url: String, page: String = "https://news.example/article", accept: String = "*/*"): Boolean {
        val u = RequestUrl(url)
        val pageUrl = RequestUrl(page)
        return pageAllowed(pageUrl) && blocks(u, getContentType(u, false, mapOf("Accept" to accept)), pageUrl.host)
    }

    @Test
    fun hostsFilesAndDomainRulesBlockTheDomainAndItsSubdomains() {
        val r = rules("""
            # a hosts file
            0.0.0.0 ads.example
            127.0.0.1 one.test two.test # several on one line
            ||tracker.test^
            plain.test
        """)
        assertTrue(r.blocks("https://ads.example/x.js"))
        assertTrue(r.blocks("https://cdn.ads.example/x.js"))
        assertTrue(r.blocks("https://two.test/"))
        assertTrue(r.blocks("https://tracker.test/pixel"))
        assertTrue(r.blocks("https://plain.test/"))
        assertFalse(r.blocks("https://badads.example/"))
        assertFalse(r.blocks("https://example/"))
        assertEquals(5, r.domains.size)
    }

    @Test
    fun pathRulesBlockOnlyMatchingAddresses() {
        val r = rules("""
            /banner/*/ad_
            ||cdn.example^*/ads/
            &ad_type=
            /\/pagead[0-9]\.js/
        """)
        assertTrue(r.blocks("https://site.test/banner/top/ad_1.png"))
        assertTrue(r.blocks("https://cdn.example/static/ads/a.js"))
        assertFalse(r.blocks("https://cdn.example/static/app.js"))
        assertTrue(r.blocks("https://x.test/load?id=1&ad_type=video"))
        assertTrue(r.blocks("https://x.test/pagead2.js"))
        assertFalse(r.blocks("https://x.test/pagead.js"))
    }

    @Test
    fun builtInRulesBlockTwoTrackingPixelsWithoutAnyList() {
        assertEquals(2, BuiltInBlocking.filters.size)
        val r = rules()
        val pixels = listOf(
            "https://t.co/i/adsct?bci=4&eci=3&event_id=0b1c&p_id=Twitter&tw_sale_amount=0",
            "https://t.co/i/adsct",
            "https://T.CO/i/adsct?txn_id=o1234",
            "https://www.google.com/pagead/1p-user-list/123456789/?random=1&cv=11&fst=1&num=1",
            "https://google.com/pagead/1p-user-list/123456789/",
        )
        for (url in pixels) {
            assertTrue(url, r.blocks(url, accept = "image/avif,image/webp,*/*"))
            assertTrue(url, r.blocks(url))
            assertTrue(url, r.blocks(url, page = "https://www.google.com/search?q=x"))
            // Subresources only: never a page or a window.
            assertFalse(url, r.blocksPage(RequestUrl(url)))
            assertFalse(url, r.blocksPopup(RequestUrl(url), "news.example"))
        }
        for (url in listOf(
            "https://t.co/AbCdEf1234", "https://t.co/", "https://t.co/i/other?x=1",
            "https://at.co/i/adsct?x=1", "https://t.co.example.org/i/adsct?x=1",
            "https://www.google.com/pagead/1p-conversion/123456789/?x=1", "https://www.google.com/pagead/landing?x=1",
            "https://www.google.com/search?q=pagead+1p-user-list", "https://www.google.com/",
            "https://google.com.example.org/pagead/1p-user-list/1/", "https://example.org/pagead/1p-user-list/1/",
        )) assertFalse(url, r.blocks(url))
        // Like a list's rules, a list's exception lets them through.
        assertFalse(rules("@@||google.com/pagead/1p-user-list/\$image").blocks(pixels[3], accept = "image/*"))
    }

    @Test
    fun bareHashLinesOfAHostsFileAreComments() {
        // The header of a downloaded hosts file, empty comment lines included.
        val text = """
            # Title: a hosts file
            #
            # This hosts file is a merged collection of hosts from reputable sources,
            # with a dash of crowd sourcing via GitHub
            #
            # ===============================================================
            #${"   "}
            127.0.0.1 localhost
            ::1 localhost
            #
            0.0.0.0 ads.example
            0.0.0.0 tracker.test # a note
            #@
            #?
            #${'$'}
            # End of file
            #
        """
        val list = compile(text)
        val withoutComments = compile(text.lines().filterNot { it.trim().startsWith("#") }.joinToString("\n"))
        assertEquals(2, list.domains.size)
        assertEquals(withoutComments.domains.size, list.domains.size)
        assertEquals(0, list.filters.values.sumOf { it.size })
        assertEquals(0, list.cosmetics.size)
        assertEquals(0, list.skipped)
        val r = RuleSet.Builder().apply { add(list) }.build()
        assertFalse(r.blocks("https://vod3.cf.example-cdn.net/sec2/AbC123/video/1080/x.m3u8#cell=cf3"))
        assertFalse(r.blocks("https://cdn.example.org/js/core/bridge3.html#goog_123"))
        assertFalse(r.blocks("https://news.example/page.html#top"))
        assertTrue(r.blocks("https://ads.example/a.js#x"))
        assertTrue(r.blocks("https://cdn.tracker.test/p.gif"))
        // Element hiding that starts with "#" still reads as element hiding.
        assertEquals(2, compile("##.ad-box\n#@#.ad-banner").cosmetics.size)
    }

    @Test
    fun rulesSeeSubresourceAddressesWithoutTheirFragment() {
        val r = rules("""
            .m3u8|
            /track.js
            =cf3
        """)
        // A fragment is never sent: an address ending in ".m3u8" before it ends there for the rules too.
        assertTrue(r.blocks("https://cdn.example.org/a/x.m3u8#t=10"))
        assertTrue(r.blocks("https://cdn.example.org/track.js#v2"))
        // Text only in the fragment matches nothing.
        assertFalse(r.blocks("https://cdn.example.org/a/x.mp4#cell=cf3"))
        assertTrue(r.blocks("https://cdn.example.org/a/x.mp4?cell=cf3"))
        assertEquals(false, r.explain(RequestUrl("https://cdn.example.org/a/x.mp4#cell=cf3"), ContentRequest.TYPE_MEDIA, "news.example")?.blocked ?: false)
    }

    @Test
    fun explainAgreesWithBlocksAndNamesTheRules() {
        val r = rules("""
            0.0.0.0 video-ads.example
            ||tracker.test^${'$'}third-party
            /banner/*
        """, """
            @@||video-ads.example^${'$'}xhr
            ||must.example^${'$'}important
            @@||fine.example/banner/
        """)
        val page = "news.example"
        fun explain(url: String, type: Int = ContentRequest.TYPE_IMAGE) = r.explain(RequestUrl(url), type, page)
        for (url in listOf("https://video-ads.example/a", "https://cdn.video-ads.example/a", "https://tracker.test/p",
            "https://x.test/banner/1.png", "https://fine.example/banner/1.png", "https://must.example/x", "https://ok.example/")) {
            for (type in listOf(ContentRequest.TYPE_IMAGE, ContentRequest.TYPE_XHR, ContentRequest.TYPE_SCRIPT)) {
                assertEquals("$url $type", r.blocks(RequestUrl(url), type, page), explain(url, type)?.blocked ?: false)
            }
        }
        assertEquals(RuleSet.Verdict(true, RuleSet.DOMAIN), explain("https://cdn.video-ads.example/a"))
        // A domain from a hosts list is let through by another list's exception.
        assertEquals(RuleSet.Verdict(false, RuleSet.DOMAIN, "@@video-ads.example"),
            explain("https://cdn.video-ads.example/a", ContentRequest.TYPE_XHR))
        assertEquals(RuleSet.Verdict(true, "third-party-domain"), explain("https://tracker.test/p"))
        assertNull(r.explain(RequestUrl("https://tracker.test/p"), ContentRequest.TYPE_IMAGE, "tracker.test"))
        assertEquals("rule /banner/", explain("https://x.test/banner/1.png")?.rule?.substringBefore('*'))
        assertEquals(false, explain("https://fine.example/banner/1.png")?.blocked)
        assertEquals(true, explain("https://must.example/x")?.blocked)
        assertNull(explain("https://ok.example/"))
    }

    @Test
    fun exceptionsWinOverBlocksAndImportantWinsOverExceptions() {
        val r = rules("""
            ||ads.example^
            @@||ads.example/allowed/
            ||tracker.test^${'$'}important
            @@||tracker.test^
        """)
        assertTrue(r.blocks("https://ads.example/x.js"))
        assertFalse(r.blocks("https://ads.example/allowed/x.js"))
        assertTrue(r.blocks("https://tracker.test/x.js"))
    }

    @Test
    fun typeThirdPartyAndDomainOptionsNarrowARule() {
        val r = rules("""
            ||media.example^${'$'}image
            ||widgets.example^${'$'}third-party
            /promo.js${'$'}script,domain=news.example|~sport.news.example
            ||api.example^${'$'}~xhr
        """)
        assertTrue(r.blocks("https://media.example/a.png"))
        assertFalse(r.blocks("https://media.example/a.js"))
        assertTrue(r.blocks("https://widgets.example/w.js"))
        assertFalse(r.blocks("https://widgets.example/w.js", page = "https://www.widgets.example/"))
        assertTrue(r.blocks("https://cdn.test/promo.js"))
        assertFalse(r.blocks("https://cdn.test/promo.js", page = "https://sport.news.example/"))
        assertFalse(r.blocks("https://cdn.test/promo.js", page = "https://other.example/"))
        assertTrue(r.blocks("https://api.example/a.png"))
    }

    @Test
    fun aDocumentExceptionLetsTheWholePageThrough() {
        val r = rules("""
            ||ads.example^
            @@||trusted.example^${'$'}document
            @@||cdn.example^
        """)
        assertTrue(r.blocks("https://ads.example/x.js"))
        assertFalse(r.blocks("https://ads.example/x.js", page = "https://trusted.example/"))
        // A plain exception only allows requests to that host; it never allows a whole page.
        assertTrue(r.blocks("https://ads.example/x.js", page = "https://cdn.example/"))
    }

    @Test
    fun badfilterCancelsTheSameRuleInAnyList() {
        val r = rules("||ads.example^\n||track.example^\$third-party\n/ad.js\$script", """
            ||ads.example^${'$'}badfilter
            ||track.example^${'$'}third-party,badfilter
            /ad.js${'$'}script,badfilter
        """)
        assertFalse(r.blocks("https://ads.example/x.js"))
        assertFalse(r.blocks("https://track.example/x.js"))
        assertFalse(r.blocks("https://x.test/ad.js"))
    }

    @Test
    fun unsupportedRulesAreSkippedRatherThanAppliedTooWidely() {
        val list = compile("""
            ${'$'}popup,third-party
            @@${'$'}sitekey=abc,document
            ||site.example^${'$'}csp=script-src 'none'
            ||site.example^${'$'}removeparam=utm_source
            ||site.example/v.js${'$'}redirect-rule=noop.js
            @@||site.example^${'$'}redirect
            *${'$'}script
            example.com##+js(nobab)
            example.com#?#.ad:-abp-has(.x)
            example.com##.ad {height: 0}
            example.com${'$'}${'$'}script[tag-content="ad"]
        """)
        assertEquals(0, list.rules)
        assertEquals(11, list.skipped)
        val r = RuleSet.Builder().apply { add(list) }.build()
        assertFalse(r.blocks("https://site.example/v.js"))
        assertFalse(r.blocks("https://ads.example/"))
    }

    @Test
    fun aRedirectRuleStillBlocks() {
        val r = rules("||ads.example/v.js\$script,redirect=noop.js\n||cdn.example^\$empty,image")
        assertTrue(r.blocks("https://ads.example/v.js"))
        assertTrue(r.blocks("https://cdn.example/a.png"))
    }

    @Test
    fun fromIsTheSameAsDomain() {
        val r = rules("/ad.js\$from=news.example")
        assertTrue(r.blocks("https://cdn.test/ad.js"))
        assertFalse(r.blocks("https://cdn.test/ad.js", page = "https://other.example/"))
    }

    @Test
    fun conditionsLeaveOutLinesForOtherPlatforms() {
        val r = rules("""
            !#if env_firefox
            ||firefox-only.test^
            !#else
            ||not-firefox.test^
            !#endif
            !#if env_mobile && !env_safari
            ||mobile.test^
            !#endif
            !#if (env_mv3 || cap_html_filtering)
            ||never.test^
            !#endif
        """)
        assertFalse(r.blocks("https://firefox-only.test/"))
        assertTrue(r.blocks("https://not-firefox.test/"))
        assertTrue(r.blocks("https://mobile.test/"))
        assertFalse(r.blocks("https://never.test/"))
    }

    @Test
    fun conditionsNestAndElseFlipsOnlyItsOwnLevel() {
        val r = rules("""
            !#if env_mobile
            !#if env_firefox
            ||a.test^
            !#else
            ||b.test^
            !#endif
            ||c.test^
            !#else
            ||d.test^
            !#endif
            ||e.test^
        """)
        assertFalse(r.blocks("https://a.test/"))
        assertTrue(r.blocks("https://b.test/"))
        assertTrue(r.blocks("https://c.test/"))
        assertFalse(r.blocks("https://d.test/"))
        assertTrue(r.blocks("https://e.test/"))
    }

    @Test(timeout = 10_000)
    fun deepConditionsLeaveTheirLinesOutAndStayFast() {
        val n = 200_000
        val text = buildString {
            repeat(n) { append("!#if env_mobile\n") }
            append("||inside.test^\n!#else\n||else.test^\n")
            repeat(n) { append("!#endif\n") }
            append("||after.test^\n")
        }
        val r = RuleSet.Builder().apply { add(CompiledList.parse(text.reader().buffered())) }.build()
        assertFalse(r.blocks("https://inside.test/"))
        assertFalse(r.blocks("https://else.test/"))
        assertTrue(r.blocks("https://after.test/"))
    }

    @Test
    fun aCompiledListReadsBackTheSame() {
        val list = compile("""
            ! Title: Test list
            ! Expires: 4 days
            0.0.0.0 ads.example
            ||widgets.example^${'$'}third-party
            /banner/*/ad_${'$'}image,domain=a.test|~b.a.test
            @@||ok.example^${'$'}document
            ##.ad-box
            example.com,~m.example.com##.promo
        """)
        val bytes = ByteArrayOutputStream().also { list.writeTo(DataOutputStream(it), 42) }.toByteArray()
        val input = DataInputStream(ByteArrayInputStream(bytes))
        assertEquals(42L, CompiledList.readSource(input))
        val back = CompiledList.readBody(input)
        assertEquals("Test list", back.title)
        assertEquals(96, back.expiresHours)
        assertEquals(list.rules, back.rules)
        val r = RuleSet.Builder().apply { add(back) }.build()
        assertTrue(r.blocks("https://ads.example/"))
        assertTrue(r.blocks("https://x.test/banner/1/ad_2.png", page = "https://a.test/", accept = "image/webp,*/*"))
        assertFalse(r.blocks("https://x.test/banner/1/ad_2.png", page = "https://b.a.test/", accept = "image/webp,*/*"))
        assertFalse(r.pageAllowed(RequestUrl("https://ok.example/")))
        val page = r.cosmeticsFor(RequestUrl("https://www.example.com/"))!!
        assertEquals(listOf(".promo"), page.selectors)
        assertEquals(listOf(".ad-box"), r.cosmetics.forKeys(page, listOf(".ad-box")))
    }

    @Test
    fun anOldOrDamagedCacheIsNotRead() {
        assertNull(CompiledList.readSource(DataInputStream(ByteArrayInputStream(ByteArray(16)))))
    }

    @Test
    fun requestTypesComeFromTheAddressAndHeaders() {
        fun type(url: String, accept: String? = null) =
            getContentType(RequestUrl(url), false, if (accept == null) emptyMap() else mapOf("accept" to accept))
        assertEquals(ContentRequest.TYPE_SCRIPT, type("https://a.test/x/app.js?v=2"))
        assertEquals(ContentRequest.TYPE_IMAGE, type("https://a.test/p.webp"))
        assertEquals(ContentRequest.TYPE_STYLE_SHEET, type("https://a.test/s.css"))
        assertEquals(ContentRequest.TYPE_MEDIA, type("https://a.test/v/seg.m3u8"))
        assertEquals(ContentRequest.TYPE_IMAGE, type("https://a.test/img", "image/avif,image/webp,*/*"))
        assertEquals(ContentRequest.TYPE_SUB_DOCUMENT, type("https://a.test/frame", "text/html,application/xhtml+xml"))
        // A host that looks like a file name is not an extension.
        assertTrue(type("https://cdn.js/") and ContentRequest.TYPE_XHR != 0)
    }

    @Test
    fun popupRulesOnlyMatchWindowsAndPlainRulesDontMatchWindowsByPath() {
        val r = rules("""
            ||popads.example^${'$'}popup
            ||mixed.example^${'$'}popup,script
            /go/out^${'$'}popup,third-party
            @@||popads.example/ok^${'$'}popup
            /ads/*
            0.0.0.0 listed.example
        """)
        fun popup(url: String, opener: String? = "news.example") = r.blocksPopup(RequestUrl(url), opener)
        assertTrue(popup("https://popads.example/x"))
        assertFalse(popup("https://popads.example/ok"))
        assertTrue(popup("https://mixed.example/"))
        assertTrue(popup("https://redir.test/go/out?u=1"))
        assertFalse(popup("https://news.example/go/out?u=1"))
        // A domain on a list blocks windows to it, as before; a path rule without $popup doesn't.
        assertTrue(popup("https://listed.example/"))
        assertFalse(popup("https://shop.test/ads/summer"))
        // $popup rules never block a page's own requests.
        assertFalse(r.blocks("https://popads.example/x.js"))
        assertTrue(r.blocks("https://mixed.example/x.js"))
    }

    @Test
    fun documentRulesBlockPagesNotRequests() {
        val r = rules("""
            ||scam.example^${'$'}document
            @@||scam.example/help^${'$'}document
            0.0.0.0 listed.example
        """)
        assertTrue(r.blocksPage(RequestUrl("https://scam.example/win")))
        assertFalse(r.blocksPage(RequestUrl("https://scam.example/help")))
        assertTrue(r.blocksPage(RequestUrl("https://listed.example/")))
        assertFalse(r.blocksPage(RequestUrl("https://news.example/")))
        assertFalse(r.blocks("https://scam.example/x.js"))
    }

    @Test
    fun aWebPageServedInsteadOfAListHasNoRules() {
        val page = compile("""
            <!doctype html>
            <html><head><title>Sign in to the Wi-Fi</title></head>
            <body>ads.example.com</body></html>
        """)
        assertEquals(0, page.rules)
    }

    @Test
    fun domainLinesAreReadWithoutTheRuleParser() {
        assertEquals("ads.example.com", CompiledList.plainDomain("Ads.Example.com."))
        assertNull(CompiledList.plainDomain("-ad-banner."))
        assertNull(CompiledList.plainDomain("a..b"))
        assertNull(CompiledList.plainDomain("localhost.localdomain"))
        assertNull(CompiledList.plainDomain("ads"))
        assertEquals(listOf("a.test", "b.test"), CompiledList.hostsLine("0.0.0.0\ta.test  b.test # two"))
        assertNull(CompiledList.hostsLine("192.168.1.1 router.lan"))
    }

    @Test
    fun partiesFollowTheSite() {
        assertEquals(jp.hazuki.yuzubrowser.adblock.filter.unified.STRICT_FIRST_PARTY, RuleSet.party("a.example", "a.example"))
        assertEquals(jp.hazuki.yuzubrowser.adblock.filter.unified.FIRST_PARTY, RuleSet.party("cdn.bbc.co.uk", "www.bbc.co.uk"))
        assertEquals(jp.hazuki.yuzubrowser.adblock.filter.unified.THIRD_PARTY, RuleSet.party("ads.co.uk", "www.bbc.co.uk"))
        assertEquals(jp.hazuki.yuzubrowser.adblock.filter.unified.THIRD_PARTY, RuleSet.party("a.github.io", "b.github.io"))
    }
}
