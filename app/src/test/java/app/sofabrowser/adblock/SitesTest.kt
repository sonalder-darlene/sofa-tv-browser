package app.sofabrowser.adblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SitesTest {

    @Test
    fun withoutSuffix() {
        assertEquals("www.example", Sites.withoutSuffix("www.example.co.uk"))
        assertEquals("blog", Sites.withoutSuffix("blog.github.io"))
        assertNull(Sites.withoutSuffix("localhost"))
        assertNull(Sites.withoutSuffix("192.168.1.1"))
    }

    @Test
    fun aSuffixItselfHasNothingLeft() {
        // A shared hosting domain is a suffix, yet some are sites at their own address.
        assertNull(Sites.withoutSuffix("github.io"))
        assertNull(Sites.withoutSuffix("wordpress.com"))
    }

    @Test
    fun wildcardRulesOnAPageAtASuffix() {
        val r = RuleSet.Builder().apply {
            add(CompiledList.parse("/ad.js\$domain=example.*\n".reader().buffered()))
        }.build()
        val ad = RequestUrl("https://cdn.test/ad.js")
        val type = jp.hazuki.yuzubrowser.adblock.core.ContentRequest.TYPE_SCRIPT
        assertFalse(r.blocks(ad, type, "wordpress.com"))
        assertFalse(r.blocks(ad, type, "github.io"))
        assertTrue(r.blocks(ad, type, "www.example.co.uk"))
    }
}
