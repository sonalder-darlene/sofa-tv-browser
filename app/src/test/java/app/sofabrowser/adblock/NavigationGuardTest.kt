package app.sofabrowser.adblock

import app.sofabrowser.adblock.NavigationGuard.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationGuardTest {

    private val guard = NavigationGuard()

    @Test
    fun popUpToListedHostIsBlocked() {
        guard.onInput()
        assertEquals(Verdict.BLOCK, guard.newWindow(blocking = true, listed = true))
    }

    @Test
    fun onePressOpensAtMostOneWindow() {
        guard.onInput()
        assertEquals(Verdict.ALLOW, guard.newWindow(blocking = true, listed = false))
        assertEquals(Verdict.BLOCK, guard.newWindow(blocking = true, listed = false))
        guard.onInput()
        assertEquals(Verdict.ALLOW, guard.newWindow(blocking = true, listed = false))
    }

    @Test
    fun aBlockedWindowStillUsesUpThePress() {
        guard.onInput()
        assertEquals(Verdict.BLOCK, guard.newWindow(blocking = true, listed = true))
        assertEquals(Verdict.BLOCK, guard.newWindow(blocking = true, listed = false))
    }

    // Navigation flags below are what WebView 113 reports for each case:
    // a server redirect never carries a gesture, even when the user pressed the link that started it.

    @Test
    fun pageNavigationToListedHostWithoutPressIsBlocked() {
        assertEquals(Verdict.BLOCK, guard.navigation(gesture = false, redirect = false, listed = true, blocking = true))
    }

    @Test
    fun pressedLinkPassesThroughListedRedirectHops() {
        assertEquals(Verdict.ALLOW, guard.navigation(gesture = true, redirect = false, listed = false, blocking = true))
        assertEquals(Verdict.ALLOW, guard.navigation(gesture = false, redirect = true, listed = true, blocking = true))
    }

    @Test
    fun pageStartedChainIsBlockedAtItsFirstListedHop() {
        assertEquals(Verdict.ALLOW, guard.navigation(gesture = false, redirect = false, listed = false, blocking = true))
        assertEquals(Verdict.BLOCK, guard.navigation(gesture = false, redirect = true, listed = true, blocking = true))
    }

    @Test
    fun sofasOwnLoadsStartAUserChain() {
        guard.navigation(gesture = false, redirect = false, listed = false, blocking = true)
        guard.userNavigation()
        assertEquals(Verdict.ALLOW, guard.navigation(gesture = false, redirect = true, listed = true, blocking = true))
    }

    @Test
    fun aNewPageNavigationEndsTheUserChain() {
        guard.userNavigation()
        assertEquals(Verdict.BLOCK, guard.navigation(gesture = false, redirect = false, listed = true, blocking = true))
    }

    @Test
    fun siteSwitchOffAllowsRedirects() {
        assertEquals(Verdict.ALLOW, guard.navigation(gesture = false, redirect = false, listed = true, blocking = false))
    }

    @Test
    fun aBlockedAddressCanBeAllowedOnceWithinThirtySeconds() {
        guard.blocked("https://ads.test/x", now = 1_000)
        assertEquals("https://ads.test/x", guard.pending(now = 30_999))
        assertEquals("https://ads.test/x", guard.takePending(now = 31_000))
        assertNull(guard.pending(now = 31_000))
    }

    @Test
    fun allowOnceExpires() {
        guard.blocked("https://ads.test/x", now = 1_000)
        assertNull(guard.pending(now = 31_001))
        assertNull(guard.takePending(now = 31_001))
    }

    @Test
    fun allowOnceOffersTheLatestBlockAndEndsWithTheNextPage() {
        guard.blocked("https://ads.test/1", now = 0)
        guard.blocked("https://ads.test/2", now = 10)
        assertEquals("https://ads.test/2", guard.pending(now = 20))
        guard.pageStarted()
        assertNull(guard.pending(now = 20))
    }

    @Test
    fun siteSwitchOffAllowsEveryWindow() {
        guard.onInput()
        assertEquals(Verdict.ALLOW, guard.newWindow(blocking = false, listed = true))
        assertEquals(Verdict.ALLOW, guard.newWindow(blocking = false, listed = true))
    }

    @Test
    fun aPressAnywhereCantOpenAnotherSitesWindow() {
        // The pop-under: a press on a button or the page opens an ad network no list knows yet.
        guard.onInput()
        assertEquals(Verdict.BLOCK, guard.newWindow(blocking = true, listed = false, fromLink = false, sameSite = false))
    }

    @Test
    fun linksAndTheSitesOwnWindowsStillOpen() {
        guard.onInput()
        assertEquals(Verdict.ALLOW, guard.newWindow(blocking = true, listed = false, fromLink = true, sameSite = false))
        guard.onInput()
        assertEquals(Verdict.ALLOW, guard.newWindow(blocking = true, listed = false, fromLink = false, sameSite = true))
        // A link to a listed host is still blocked.
        guard.onInput()
        assertEquals(Verdict.BLOCK, guard.newWindow(blocking = true, listed = true, fromLink = true, sameSite = false))
    }

    @Test
    fun aPressThatFollowedALinkGetsNoWindowAsWell() {
        // A press on a card opens the series page and, from a script on the same press, an ad window.
        guard.onInput()
        guard.windowRequested(gesture = true)
        assertEquals(Verdict.ALLOW, guard.navigation(gesture = false, redirect = false, listed = false, blocking = true))
        assertEquals(Verdict.BLOCK, guard.newWindow(blocking = true, listed = false, fromLink = true, sameSite = false))
        // The next press may open a window again.
        guard.onInput()
        assertEquals(Verdict.ALLOW, guard.newWindow(blocking = true, listed = false, fromLink = true, sameSite = false))
    }

    @Test
    fun aPressThatOpensAWindowCantAlsoSendThePageToAnotherSite() {
        // The tab-under: the page opens itself in a window and sends the view to an ad.
        guard.onInput()
        guard.windowRequested(gesture = true)
        assertEquals(Verdict.BLOCK, guard.navigation(gesture = true, redirect = false, listed = false, blocking = true,
            fromLink = false, crossSite = true))
        // ... and the hops after it are not the user's either.
        assertEquals(Verdict.BLOCK, guard.navigation(gesture = false, redirect = true, listed = true, blocking = true))
    }

    @Test
    fun buttonsThatGoToAnotherSiteStillWork() {
        // No window on this press: a "Sign in with …" button or a form that leaves the site.
        guard.onInput()
        assertEquals(Verdict.ALLOW, guard.navigation(gesture = true, redirect = false, listed = false, blocking = true,
            fromLink = false, crossSite = true))
        // A window on an earlier press doesn't count against this one.
        guard.windowRequested(gesture = true)
        guard.onInput()
        assertEquals(Verdict.ALLOW, guard.navigation(gesture = true, redirect = false, listed = false, blocking = true,
            fromLink = false, crossSite = true))
    }

    @Test
    fun eachKeyPressMustBeCountedOrItInheritsAnEarlierWindow() {
        // A press opened a window; later, OK on a page control (keys-to-page mode) leaves for another site.
        guard.onInput()
        guard.windowRequested(gesture = true)
        assertEquals(Verdict.ALLOW, guard.newWindow(blocking = true, listed = false))
        // Not counted, the key press looks like the window's press sending the page away too: a tab-under.
        assertEquals(Verdict.BLOCK, guard.navigation(gesture = true, redirect = false, listed = false, blocking = true,
            fromLink = false, crossSite = true))
        // Counted (the browser does it where WebView receives the key), it is a press of its own.
        guard.onInput()
        assertEquals(Verdict.ALLOW, guard.navigation(gesture = true, redirect = false, listed = false, blocking = true,
            fromLink = false, crossSite = true))
    }

    @Test
    fun aPressThatIsNotOnALinkCantSendThePageToAListedHost() {
        guard.onInput()
        assertEquals(Verdict.BLOCK, guard.navigation(gesture = true, redirect = false, listed = true, blocking = true,
            fromLink = false, crossSite = true))
        guard.onInput()
        assertEquals(Verdict.ALLOW, guard.navigation(gesture = true, redirect = false, listed = true, blocking = true,
            fromLink = true, crossSite = true))
    }

    @Test
    fun aTapSofaMakesOnItsOwnOpensNoWindow() {
        guard.onUnattendedInput()
        assertEquals(Verdict.BLOCK, guard.newWindow(blocking = true, listed = false))
        guard.onInput()
        assertEquals(Verdict.ALLOW, guard.newWindow(blocking = true, listed = false))
    }

    @Test
    fun aTapSofaMakesOnItsOwnCantSendThePageToAListedHost() {
        guard.onUnattendedInput()
        assertEquals(Verdict.BLOCK, guard.navigation(gesture = true, redirect = false, listed = true, blocking = true))
        assertEquals(Verdict.ALLOW, guard.navigation(gesture = true, redirect = false, listed = false, blocking = true))
        guard.onUnattendedInput()
        guard.windowRequested(gesture = true)
        assertEquals(Verdict.BLOCK, guard.navigation(gesture = true, redirect = false, listed = false, blocking = true,
            fromLink = false, crossSite = true))
    }

    @Test
    fun aTapSofaMakesOnItsOwnIsNoPress() {
        assertFalse(guard.pressed(gesture = false))
        guard.onUnattendedInput()
        assertFalse(guard.pressed(gesture = true))
        guard.onInput()
        assertTrue(guard.pressed(gesture = true))
        assertFalse(guard.pressed(gesture = false))
    }

    @Test
    fun siteSwitchOffAllowsScriptWindowsAndTabUnders() {
        guard.onInput()
        guard.windowRequested(gesture = true)
        assertEquals(Verdict.ALLOW, guard.newWindow(blocking = false, listed = false, fromLink = false, sameSite = false))
        assertEquals(Verdict.ALLOW, guard.navigation(gesture = true, redirect = false, listed = false, blocking = false,
            fromLink = false, crossSite = true))
    }

    @Test
    fun intentFallbackNeedsThePressInTheMainFrame() {
        guard.onInput()
        assertEquals(true, guard.intentFallback(gesture = true, redirect = false, mainFrame = true))
        assertEquals(false, guard.intentFallback(gesture = true, redirect = false, mainFrame = false))
        assertEquals(false, guard.intentFallback(gesture = false, redirect = false, mainFrame = true))
    }

    @Test
    fun intentFallbackOnARedirectFollowsWhoStartedTheNavigation() {
        guard.onInput()
        guard.navigation(gesture = true, redirect = false, listed = false, blocking = true)
        assertEquals(true, guard.intentFallback(gesture = false, redirect = true, mainFrame = true))
        guard.navigation(gesture = false, redirect = false, listed = false, blocking = true)
        assertEquals(false, guard.intentFallback(gesture = false, redirect = true, mainFrame = true))
    }

    @Test
    fun thePressedIntentLinksOwnFallbackIsALinkNotATabUnder() {
        // The press was on an intent: link whose fallback is on another host, and a script asked for a window on it.
        guard.onInput()
        guard.windowRequested(gesture = true)
        assertEquals(true, guard.intentFallback(gesture = true, redirect = false, mainFrame = true))
        // The browser passes fromLink = true for the pressed link's own fallback: the page goes there ...
        assertEquals(Verdict.ALLOW, guard.navigation(gesture = true, redirect = false, listed = false, blocking = true,
            fromLink = true, crossSite = true))
        // ... and the script's window on the same press is refused.
        assertEquals(Verdict.BLOCK, guard.newWindow(blocking = true, listed = false))
        // A fallback the press wasn't on (a script's other intent: address) is still a tab-under.
        guard.onInput()
        guard.windowRequested(gesture = true)
        assertEquals(Verdict.BLOCK, guard.navigation(gesture = true, redirect = false, listed = false, blocking = true,
            fromLink = false, crossSite = true))
    }

    @Test
    fun intentFallbackNotOnATapSofaMakesOnItsOwn() {
        guard.onUnattendedInput()
        assertEquals(false, guard.intentFallback(gesture = true, redirect = false, mainFrame = true))
    }

    @Test
    fun allowOnceKeepsOnlyWebAddresses() {
        guard.blocked("https://a.example/", 1_000)
        assertEquals("https://a.example/", guard.pending(1_000))
        guard.blocked("magnet:?xt=urn:btih:0", 2_000)
        assertNull(guard.pending(2_000))
        guard.blocked("javascript:alert(1)", 3_000)
        assertNull(guard.takePending(3_000))
    }
}
