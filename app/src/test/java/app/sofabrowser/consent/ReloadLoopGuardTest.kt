package app.sofabrowser.consent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A site that loads again after each refusal is left alone; ordinary browsing never is. */
class ReloadLoopGuardTest {
    private val guard = ReloadLoopGuard()

    /** One page load whose banner is refused; returns what [ReloadLoopGuard.pageStarted] said. */
    private fun refuse(url: String, now: Long): Boolean = guard.pageStarted(url, now).also { guard.bannerFound(now + 500) }

    @Test fun theThirdLoadOfALoopingPageIsLeftAlone() {
        assertFalse(refuse("https://www.example.com/news", 0))
        assertFalse(refuse("https://www.example.com/news", 3_000))
        assertFalse(guard.stopped)
        assertTrue(guard.pageStarted("https://www.example.com/news", 6_000))
        assertTrue(guard.stopped)
    }

    @Test fun theWholeSiteIsLeftAloneAndSaidOnce() {
        refuse("https://www.example.com/", 0); refuse("https://www.example.com/", 1_000)
        assertTrue(guard.pageStarted("https://www.example.com/", 2_000))
        assertFalse(guard.pageStarted("https://www.example.com/", 3_000))
        assertFalse(guard.pageStarted("https://shop.example.com/cart", 600_000))
        assertTrue(guard.stopped)
        guard.pageStarted("https://example.org/", 601_000)
        assertFalse(guard.stopped)
    }

    @Test fun aQueryThatChangesWithEachReloadIsTheSamePage() {
        refuse("https://example.com/a?t=1", 0); refuse("https://example.com/a?t=2#x", 1_000)
        assertTrue(guard.pageStarted("https://example.com/a", 2_000))
    }

    @Test fun aLoopThroughASecondPageIsSeen() {
        refuse("https://example.com/", 0)
        guard.pageStarted("https://example.com/consent", 1_000)
        refuse("https://example.com/", 2_000)
        guard.pageStarted("https://example.com/consent", 3_000)
        assertTrue(guard.pageStarted("https://example.com/", 4_000))
    }

    @Test fun differentPagesOfASiteThatForgetsTheAnswerAreNoLoop() {
        for (i in 0 until 10) assertFalse(refuse("https://example.com/article/$i", i * 1_000L))
        assertFalse(guard.stopped)
    }

    @Test fun refusalsFarApartAreNoLoop() {
        for (i in 0 until 10) assertFalse(refuse("https://example.com/", i * 20_000L))
    }

    @Test fun severalFramesOfOnePageCountOnce() {
        refuse("https://example.com/", 0)
        repeat(4) { guard.bannerFound(600) }
        assertFalse(guard.pageStarted("https://example.com/", 2_000))
    }

    @Test fun aBannerOnlyHiddenDoesNotCount() {
        for (i in 0 until 5) {
            assertFalse(refuse("https://example.com/", i * 1_000L))
            guard.onlyHidden()
        }
    }
}
