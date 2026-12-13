package app.sofabrowser.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class UrlInputTest {

    @Test fun anEmptyPathBecomesASlash() {
        assertEquals("https://example.com/", UrlInput.canonical("https://example.com"))
        assertEquals("https://example.com/?q=1", UrlInput.canonical("https://example.com?q=1"))
        assertEquals("https://example.com/#top", UrlInput.canonical("https://example.com#top"))
        assertEquals("http://192.168.1.1:8080/", UrlInput.canonical("http://192.168.1.1:8080"))
    }

    @Test fun schemeAndHostInLowerCaseThePathAsTyped() {
        assertEquals("https://example.com/Some/Path?Q=A", UrlInput.canonical("HTTPS://Example.COM/Some/Path?Q=A"))
        // A user name keeps its case.
        assertEquals("https://Me@Example.com/", UrlInput.canonical("https://Me@Example.com"))
    }

    @Test fun whatIsAlreadyWrittenSoStays() {
        listOf("https://example.com/", "https://example.com/a/b?c#d", "about:blank", "not an address", "")
            .forEach { assertEquals(it, UrlInput.canonical(it)) }
    }
}
