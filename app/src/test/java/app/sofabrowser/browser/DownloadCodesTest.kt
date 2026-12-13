package app.sofabrowser.browser

import app.sofabrowser.data.SettingsFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadCodesTest {

    @Test fun fiveToEightDigitsAreACode() {
        for (code in listOf("12345", "123456", "4644450", "12345678", "00012")) assertEquals(code, DownloadCodes.code(code))
    }

    @Test fun spacesAroundAreDropped() {
        assertEquals("123456", DownloadCodes.code("  123456 "))
    }

    @Test fun yearsShortNumbersAndLongOnesStaySearches() {
        for (text in listOf("", "1", "2026", "123456789", "4644 450", "12345a", "+12345", "12.345", "-12345")) {
            assertNull(text, DownloadCodes.code(text))
        }
    }

    @Test fun onlyAsciiDigits() {
        // Arabic-Indic and full-width digits: what a keyboard in another script may type.
        assertNull(DownloadCodes.code("١٢٣٤٥"))
        assertNull(DownloadCodes.code("１２３４５"))
    }

    @Test fun aCodeOpensAtItsService() {
        assertEquals("https://aftv.news/4644450", DownloadCodes.AFTVNEWS.url("4644450"))
    }

    @Test fun offAndUnknownServicesAreNone() {
        assertNull(DownloadCodes.service(""))
        assertNull(DownloadCodes.service("gone"))
        assertSame(DownloadCodes.AFTVNEWS, DownloadCodes.service("aftvnews"))
    }

    @Test fun aBackupCarriesTheServiceAndOff() {
        val (taken, leftOut) = SettingsFile.clean(mapOf("download_codes" to "aftvnews"))
        assertEquals(mapOf("download_codes" to "aftvnews"), taken)
        assertEquals(0, leftOut)
        assertEquals(mapOf("download_codes" to ""), SettingsFile.clean(mapOf("download_codes" to "")).first)
        val (none, bad) = SettingsFile.clean(mapOf("download_codes" to "https://example.com/%s"))
        assertTrue(none.isEmpty())
        assertEquals(1, bad)
    }
}
