package app.sofabrowser.adblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterListTest {

    @Test
    fun aNewInstallHasTheTwoBundledListsOnAndEverythingElseOff() {
        val lists = FilterList.migrate(null, downloaded = false)
        assertEquals(listOf(FilterList.STEVENBLACK, FilterList.POPUPS, FilterList.EASYLIST, FilterList.EASYPRIVACY,
            FilterList.ADULT, FilterList.GAMBLING, FilterList.UNSAFE, FilterList.UNSAFE_MALWARE, FilterList.UNSAFE_PHISHING,
            FilterList.UNSAFE_PL, FilterList.DRUGS), lists.map { it.id })
        assertTrue(lists.filter { it.site }.none { it.enabled || it.bundled })
        assertEquals(FilterList.CATEGORIES, lists.filter { it.site }.map { it.id }.toSet())
        assertTrue(lists.filter { it.bundled }.all { it.enabled })
        assertTrue(lists.filter { it.stronger }.none { it.enabled || it.bundled })
    }

    @Test
    fun theDefaultAddressFromSofa11IsNotACustomList() {
        assertEquals(FilterList.defaults().size, FilterList.migrate(FilterList.STEVENBLACK_URL, downloaded = true).size)
    }

    @Test
    fun easyListSetAsTheAddressInSofa11IsTheEasyListSwitchTurnedOn() {
        val lists = FilterList.migrate(FilterList.EASYLIST_URL, downloaded = true)
        assertEquals(FilterList.defaults().size, lists.size)
        assertTrue(lists.single { it.id == FilterList.EASYLIST }.enabled)
        assertFalse(lists.single { it.id == FilterList.STEVENBLACK }.enabled)
    }

    @Test
    fun storedListsGetTheMissingOnesAndAnAddedEasyListBecomesTheSwitch() {
        val added = FilterList("u123", "EasyList", FilterList.EASYLIST_URL, rules = 9)
        val stored = FilterList.defaults().take(2) + added
        val (lists, renamed) = FilterList.complete(stored)
        assertEquals(mapOf("u123" to FilterList.EASYLIST), renamed)
        assertEquals(9, lists.single { it.id == FilterList.EASYLIST }.rules)
        assertTrue(lists.single { it.id == FilterList.EASYLIST }.enabled)
        assertFalse(lists.single { it.id == FilterList.EASYPRIVACY }.enabled)
        assertEquals(FilterList.defaults().size, lists.size)
        assertEquals(stored.take(2) + FilterList.defaults().drop(2), FilterList.complete(FilterList.defaults().take(2)).first)
    }

    @Test
    fun aListIsDueWhenOlderThanItAsksBetweenADayAndAWeek() {
        val hour = 60 * 60 * 1000L
        val now = 1000 * 24 * hour
        val easy = FilterList(FilterList.EASYLIST, "EasyList", FilterList.EASYLIST_URL, updated = now - 95 * hour, expiresHours = 96)
        assertFalse(FilterList.isDue(easy, installed = 0, now = now))
        assertTrue(FilterList.isDue(easy.copy(updated = now - 97 * hour), installed = 0, now = now))
        // Never downloaded: due at once.
        assertTrue(FilterList.isDue(easy.copy(updated = 0), installed = 0, now = now))
        // "Expires: 1 hour" still waits a day, "30 days" no more than a week.
        assertFalse(FilterList.isDue(easy.copy(updated = now - 2 * hour, expiresHours = 1), installed = 0, now = now))
        assertTrue(FilterList.isDue(easy.copy(updated = now - 8 * 24 * hour, expiresHours = 720), installed = 0, now = now))
        // A bundled copy is as fresh as the installed version of Sofa.
        val bundled = FilterList.defaults().first()
        assertFalse(FilterList.isDue(bundled, installed = now - 24 * hour, now = now))
        assertTrue(FilterList.isDue(bundled, installed = now - 5 * 24 * hour, now = now))
    }

    @Test
    fun aCustomAddressIsKeptAndStillReplacesTheHostsListWhenItWasDownloaded() {
        val url = "https://lists.example/my-hosts.txt"
        val used = FilterList.migrate(url, downloaded = true)
        val custom = used.single { it.id == FilterList.CUSTOM_ID }
        assertEquals(url, custom.url)
        assertEquals("lists.example", custom.name)
        assertTrue(custom.enabled)
        assertFalse(used.single { it.id == FilterList.STEVENBLACK }.enabled)
        assertTrue(used.single { it.id == FilterList.POPUPS }.enabled)

        // Set but never downloaded: the bundled list was still the one in use.
        val notUsed = FilterList.migrate(url, downloaded = false)
        assertTrue(notUsed.single { it.id == FilterList.STEVENBLACK }.enabled)
        assertTrue(notUsed.any { it.id == FilterList.CUSTOM_ID })
    }

    @Test
    fun addressesAreReadWithoutAndroid() {
        assertEquals("ads.example", RequestUrl.hostOf("https://user@ADS.example.:8080/x?y"))
        assertEquals("::1", RequestUrl.hostOf("http://[::1]:80/"))
        assertNull(RequestUrl.hostOf("data:text/plain,hi"))
        assertEquals("//a.test/p?q=1", RequestUrl("https://a.test/p?q=1").ssp)
    }

    @Test
    fun strongerCountsAsChosenWhenOnOrOnceDownloaded() {
        val fresh = FilterList.defaults()
        assertFalse(FilterList.strongerChosen(fresh))
        fun with(change: (FilterList) -> FilterList) = fresh.map { if (it.id == FilterList.EASYLIST) change(it) else it }
        assertTrue(FilterList.strongerChosen(with { it.copy(enabled = true) }))
        assertTrue(FilterList.strongerChosen(with { it.copy(updated = 1_700_000_000_000) }))
        assertTrue(FilterList.strongerChosen(with { it.copy(error = "timeout") }))
        assertFalse(FilterList.strongerChosen(fresh.map { if (it.bundled) it.copy(updated = 1_700_000_000_000) else it }))
    }

    @Test
    fun anUpgradeGetsTheSiteFiltersOffAndAnAdListWithTheSameAddressStaysAnAdList() {
        // Added before Site filters existed, as an ad list: it must not start blocking whole sites.
        val added = FilterList("u1", "NSFW", FilterList.ADULT_URL, enabled = true, rules = 5)
        val (lists, renamed) = FilterList.complete(FilterList.defaults().take(4) + added)
        assertTrue(renamed.isEmpty())
        assertEquals(added, lists.single { it.id == "u1" })
        val adult = lists.single { it.id == FilterList.ADULT }
        assertTrue(adult.site && !adult.enabled)
        // Nor does setting its address as Sofa 1.1's one list.
        assertTrue(FilterList.migrate(FilterList.ADULT_URL, downloaded = true).filter { it.site }.none { it.enabled })
    }

    @Test
    fun theCategoriesAreSiteListsAndGamblingStartsAtTheRecommendedSize() {
        val defaults = FilterList.defaults()
        assertTrue(defaults.filter { it.category }.all { it.site && it.url!!.startsWith("https://") })
        assertTrue(defaults.none { it.category && !it.site })
        assertFalse(FilterList("u2", "my sites", "https://lists.example/sites.txt", site = true).category)
        assertEquals(FilterList.GAMBLING_MEDIUM_URL, defaults.single { it.id == FilterList.GAMBLING }.url)
        assertEquals(1, FilterList.GAMBLING_URLS.indexOf(FilterList.GAMBLING_MEDIUM_URL))
    }

    @Test
    fun aVeryLargeListWaitsAtLeastThreeDaysBetweenUpdates() {
        val hour = 60 * 60 * 1000L
        val now = 1000 * 24 * hour
        // HaGeZi asks for every 8 hours: a day for an ordinary list, three days for one of several hundred thousand.
        val medium = FilterList(FilterList.GAMBLING, "g", FilterList.GAMBLING_MEDIUM_URL, rules = 180_000, updated = now - 25 * hour, expiresHours = 8, site = true)
        assertTrue(FilterList.isDue(medium, installed = 0, now = now))
        val full = medium.copy(url = FilterList.GAMBLING_FULL_URL, rules = 627_000)
        assertFalse(FilterList.isDue(full, installed = 0, now = now))
        assertTrue(FilterList.isDue(full.copy(updated = now - 73 * hour), installed = 0, now = now))
    }

    @Test
    fun aSiteListKeepsOnlyWholeDomains() {
        val compiled = CompiledList.parse("""
            ! Title: Sites
            casino.example
            0.0.0.0 bets.example
            ||poker.example^
            ||ads.example/banner.js
            example.org##.ad
        """.trimIndent().reader().buffered())
        val sites = CompiledList.sitesOnly(compiled)
        assertEquals(3, sites.rules)
        assertEquals("Sites", sites.title)
        assertTrue(sites.filters.isEmpty() && sites.cosmetics.isEmpty())
        assertTrue(sites.domains.isBlocked("www.casino.example") && sites.domains.isBlocked("poker.example"))
        assertFalse(sites.domains.isBlocked("ads.example"))
    }

    @Test
    fun sitesUseTheCommonCountryAndHostingSuffixes() {
        assertEquals("bbc.co.uk", Sites.of("www.news.bbc.co.uk"))
        assertEquals("co.uk", Sites.of("co.uk"))
        assertEquals("example.com", Sites.of("a.b.example.com"))
        assertEquals("me.github.io", Sites.of("me.github.io"))
        assertEquals("192.168.1.2", Sites.of("192.168.1.2"))
        assertEquals("www.example", Sites.withoutSuffix("www.example.com.au"))
    }

    @Test
    fun unsafeAndPhishingSitesIsOneRowOfFourLists() {
        val unsafe = listOf(FilterList.UNSAFE, FilterList.UNSAFE_MALWARE, FilterList.UNSAFE_PHISHING, FilterList.UNSAFE_PL)
        val defaults = FilterList.defaults()
        assertEquals(unsafe, defaults.filter { it.row == FilterList.UNSAFE }.map { it.id })
        assertTrue(defaults.filter { it.row == FilterList.UNSAFE }
            .all { it.category && it.site && !it.enabled && it.url!!.startsWith("https://") })
        unsafe.forEach { assertEquals(unsafe, FilterList.membersOf(it)) }
        // The other categories and the lists the user adds are rows of their own.
        assertEquals(listOf(FilterList.ADULT), FilterList.membersOf(FilterList.ADULT))
        assertEquals(FilterList.DRUGS, FilterList.rowOf(FilterList.DRUGS))
        assertEquals("u1", FilterList("u1", "mine", "https://lists.example/sites.txt", site = true).row)
    }

    @Test
    fun anUpgradeWithUnsafeSitesOnTurnsOnTheNewListsOfItsRow() {
        // The lists before the row had more than one.
        val before = FilterList.defaults().filter { it.row != FilterList.UNSAFE || it.id == FilterList.UNSAFE }
        val on = before.map { if (it.id == FilterList.UNSAFE) it.copy(enabled = true, rules = 1200, updated = 5) else it }
        val (lists, renamed) = FilterList.complete(on)
        assertTrue(renamed.isEmpty())
        assertEquals(FilterList.defaults().map { it.id }.toSet(), lists.map { it.id }.toSet())
        assertTrue(lists.filter { it.row == FilterList.UNSAFE }.all { it.enabled })
        assertEquals(1200, lists.single { it.id == FilterList.UNSAFE }.rules)
        // The other categories stay as they were.
        assertTrue(lists.filter { it.site && it.row != FilterList.UNSAFE }.none { it.enabled })
        // Off, the new lists are off too.
        assertTrue(FilterList.complete(before).first.filter { it.row == FilterList.UNSAFE }.none { it.enabled })
    }

    @Test
    fun unsafeListsThatDontSayHowOftenAreRefreshedDaily() {
        val hour = 60 * 60 * 1000L
        val now = 1000 * 24 * hour
        val pl = FilterList(FilterList.UNSAFE_PL, "pl", FilterList.UNSAFE_PL_URL, rules = 130_000, updated = now - 25 * hour, site = true)
        assertTrue(FilterList.isDue(pl, installed = 0, now = now))
        assertFalse(FilterList.isDue(pl.copy(updated = now - 23 * hour), installed = 0, now = now))
        // Another category without "Expires" keeps the usual four days.
        val drugs = FilterList(FilterList.DRUGS, "d", FilterList.DRUGS_URL, rules = 26_000, updated = now - 25 * hour, site = true)
        assertFalse(FilterList.isDue(drugs, installed = 0, now = now))
        assertTrue(FilterList.isDue(drugs.copy(updated = now - 97 * hour), installed = 0, now = now))
    }

    @Test
    fun theUnsafeListsFormatsGiveTheirDomains() {
        // A hosts file with a header, and plain domains.
        val hosts = CompiledList.sitesOnly(CompiledList.parse("""
            # Title: Phishing filter
            # Expires: 1 day
            # License: CC BY-SA 4.0
            0.0.0.0 bank-login.example
            0.0.0.0 parcel-fee.example
        """.trimIndent().reader().buffered()))
        assertEquals(2, hosts.rules)
        assertTrue(hosts.domains.isBlocked("bank-login.example") && hosts.domains.isBlocked("www.parcel-fee.example"))
        assertFalse(hosts.domains.isBlocked("example"))
        val plain = CompiledList.sitesOnly(CompiledList.parse("""
            sign-in-check.example
            delivery-pay.example
        """.trimIndent().reader().buffered()))
        assertEquals(2, plain.rules)
        assertTrue(plain.domains.isBlocked("delivery-pay.example"))
        assertFalse(plain.domains.isBlocked("pay.example"))
    }
}
