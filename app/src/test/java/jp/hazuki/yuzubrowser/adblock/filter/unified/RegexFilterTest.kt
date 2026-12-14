package jp.hazuki.yuzubrowser.adblock.filter.unified

import app.sofabrowser.adblock.RequestUrl
import jp.hazuki.yuzubrowser.adblock.core.ContentRequest
import org.junit.Assert.assertEquals
import org.junit.Test

class RegexFilterTest {

    private fun rule(regex: String) = RegexFilter(regex, ContentRequest.TYPE_ALL, true, null, -1)

    @Test
    fun matchesAsBefore() {
        val r = rule("^https?://[a-z]+\\.example/ads?/[0-9]+\\.js")
        assertEquals(true, r.check(RequestUrl("https://cdn.example/ad/12.js")))
        assertEquals(true, r.check(RequestUrl("HTTPS://CDN.EXAMPLE/ADS/3.JS")))
        assertEquals(false, r.check(RequestUrl("https://cdn.example/x/12.js")))
    }

    @Test
    fun onlyTheStartOfALongAddressIsRead() {
        val r = rule("tail-marker")
        val head = "https://a.example/?" + "x".repeat(RegexFilter.MAX_INPUT)
        assertEquals(false, r.check(RequestUrl(head + "tail-marker")))
        assertEquals(true, r.check(RequestUrl("https://a.example/tail-marker?" + "x".repeat(5_000))))
    }

    @Test(timeout = 5_000)
    fun aRuleThatBacktracksWithoutEndGivesUp() {
        val r = rule("(a+)+\$")
        assertEquals(false, r.check(RequestUrl("https://a.example/" + "a".repeat(40) + "!")))
        assertEquals(true, r.check(RequestUrl("https://a.example/aaa")))
    }
}
