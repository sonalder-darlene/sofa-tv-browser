package app.sofabrowser.adblock

import jp.hazuki.yuzubrowser.adblock.core.ContentRequest
import org.junit.Assert.assertEquals
import org.junit.Test

class RequestLogTest {

    private fun where(url: String) = RequestLog.where(RequestUrl(url))

    @Test fun writesHostAndPathOnly() {
        assertEquals("ads.example/pixel.gif", where("https://ads.example/pixel.gif?uid=123&ip=1#frag"))
        assertEquals("ads.example/", where("https://user:pw@ADS.example:8443/?uid=123"))
        assertEquals("ads.example/", where("https://ads.example?next=/path/with/slashes"))
        assertEquals("ads.example/", where("https://ads.example#/route"))
        assertEquals("ads.example/a/b", where("wss://ads.example/a/b"))
        assertEquals("?", where("data:image/gif;base64,R0lGOD"))
    }

    @Test fun cutsLongPaths() {
        val path = "/" + "a".repeat(200)
        assertEquals("ads.example" + path.take(RequestLog.MAX_PATH) + "…", where("https://ads.example$path?x=1"))
    }

    @Test fun namesTheKinds() {
        assertEquals("image", RequestLog.kind(ContentRequest.TYPE_IMAGE))
        assertEquals("xhr+script", RequestLog.kind(ContentRequest.TYPE_XHR or ContentRequest.TYPE_SCRIPT))
        assertEquals("other", RequestLog.kind(0))
    }

    @Test fun linesNameTheRuleTheListsAndTheException() {
        val url = RequestUrl("https://cdn.ads.example/v.js?token=secret")
        assertEquals("blocked: cdn.ads.example/v.js type=script by=domain list=one,two",
            RequestLog.line(RuleSet.Verdict(true, RuleSet.DOMAIN), url, ContentRequest.TYPE_SCRIPT, listOf("one", "two")))
        assertEquals("let through: cdn.ads.example/v.js type=script by=domain exception=@@x",
            RequestLog.line(RuleSet.Verdict(false, RuleSet.DOMAIN, "@@x"), url, ContentRequest.TYPE_SCRIPT))
    }
}
