package app.sofabrowser.adblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class DomainBlocklistTest {

    private fun listOf(text: String) = parse(text.trimIndent().reader().buffered())

    /** A list of the domains that [reader]'s lines block ([DomainBlocklist.parseLine]). */
    private fun parse(reader: BufferedReader): DomainBlocklist {
        val hashes = DomainBlocklist.Hashes()
        reader.forEachLine { raw -> DomainBlocklist.parseLine(raw)?.let { hashes += DomainBlocklist.fnv1a(it) } }
        return DomainBlocklist.of(hashes)
    }

    @Test
    fun parsesHostsAbpAndPlainLines() {
        assertEquals("ads.example.com", DomainBlocklist.parseLine("0.0.0.0 ads.example.com"))
        assertEquals("ads.example.com", DomainBlocklist.parseLine("127.0.0.1\tADS.example.com.  # comment"))
        assertEquals("tracker.net", DomainBlocklist.parseLine("||tracker.net^"))
        assertEquals("plain.org", DomainBlocklist.parseLine("plain.org"))
    }

    @Test
    fun skipsRulesADomainMatcherCannotHonour() {
        assertNull(DomainBlocklist.parseLine("! comment"))
        assertNull(DomainBlocklist.parseLine("[Adblock Plus 2.0]"))
        assertNull(DomainBlocklist.parseLine("||ads.example.com^\$third-party"))
        assertNull(DomainBlocklist.parseLine("||example.com/ads/*"))
        assertNull(DomainBlocklist.parseLine("@@||example.com^"))
        assertNull(DomainBlocklist.parseLine("example.com##.ad-banner"))
        assertNull(DomainBlocklist.parseLine("0.0.0.0 0.0.0.0"))
        assertNull(DomainBlocklist.parseLine("127.0.0.1 localhost"))
        assertNull(DomainBlocklist.parseLine("192.168.1.1 router.lan"))
        assertNull(DomainBlocklist.parseLine("com"))
    }

    @Test
    fun blocksDomainAndSubdomainsButNotParentsOrLookalikes() {
        val list = listOf("""
            # header
            0.0.0.0 doubleclick.net
            ||ads.example.com^
        """)
        assertEquals(2, list.size)
        assertTrue(list.isBlocked("doubleclick.net"))
        assertTrue(list.isBlocked("stats.g.doubleclick.net"))
        assertTrue(list.isBlocked("ADS.Example.com."))
        assertTrue(list.isBlocked("x.ads.example.com"))
        assertFalse(list.isBlocked("example.com"))
        assertFalse(list.isBlocked("www.example.com"))
        assertFalse(list.isBlocked("notdoubleclick.net"))
        assertFalse(list.isBlocked("net"))
    }

    @Test
    fun compiledFormRoundTrips() {
        val list = listOf("0.0.0.0 a.test\n0.0.0.0 b.test\n")
        val bytes = ByteArrayOutputStream().also(list::writeTo).toByteArray()
        val read = DomainBlocklist.read(ByteArrayInputStream(bytes))
        assertEquals(2, read.size)
        assertTrue(read.isBlocked("sub.a.test"))
        assertFalse(read.isBlocked("c.test"))
    }

    @Test
    fun aMergedListBlocksWhatEitherBlocksAndCountsSharedDomainsOnce() {
        val main = listOf("0.0.0.0 tracker.test\n0.0.0.0 shared.test\n")
        val popups = listOf("popunder.test\nshared.test\n")
        val both = DomainBlocklist.merge(main, popups)
        assertEquals(3, both.size)
        assertTrue(both.isBlocked("tracker.test"))
        assertTrue(both.isBlocked("x.popunder.test"))
        assertFalse(both.isBlocked("example.test"))
        assertEquals(2, DomainBlocklist.merge(main, DomainBlocklist.EMPTY).size)
    }

    @Test
    fun mergingOverlappingListsKeepsEachDomainOnce() {
        val a = listOf((1..50).joinToString("\n") { "a$it.test" })
        val b = listOf((25..80).joinToString("\n") { "a$it.test" })
        val both = DomainBlocklist.merge(a, b)
        assertEquals(80, both.size)
        assertEquals(50, DomainBlocklist.merge(a, a).size)
        assertTrue((1..80).all { both.isBlocked("a$it.test") })
        assertEquals(80, DomainBlocklist.merge(DomainBlocklist.EMPTY, both).size)
    }

    @Test
    fun aListLargerThanTheFirstArrayIsReadWholeWithRepeatsCountedOnce() {
        // 40,000 lines, past the collector's first 16,384 slots, each domain twice.
        val text = (1..20_000).joinToString("\n") { "d$it.test\n0.0.0.0 d$it.test" }
        val list = parse(text.reader().buffered())
        assertEquals(20_000, list.size)
        assertTrue(list.isBlocked("d1.test") && list.isBlocked("www.d20000.test"))
        assertFalse(list.isBlocked("d20001.test"))
    }

    @Test
    fun emptyListBlocksNothing() {
        assertFalse(DomainBlocklist.EMPTY.isBlocked("doubleclick.net"))
    }
}
