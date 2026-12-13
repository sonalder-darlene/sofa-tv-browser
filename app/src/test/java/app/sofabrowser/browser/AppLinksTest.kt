package app.sofabrowser.browser

import org.junit.Assert.assertEquals
import org.junit.Test

class AppLinksTest {

    private val magnet = "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567&dn=example"

    @Test fun aClickedMagnetLinkOpensTheAppPickerStraightAway() {
        assertEquals(AppLink.OPEN, appLink(magnet, clicked = true))
        assertEquals(AppLink.OPEN, appLink("MAGNET:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567", clicked = true))
    }

    @Test fun otherClickedAppLinksAskFirst() {
        for (link in listOf("market://details?id=com.example", "vlc://https://example.com/video.mp4", "acestream://0123abcd",
            "vnd.youtube:abcdefghijk", "spotify:track:0123", "steam://run/1", "tel:123", "mailto:someone@example.com",
            "geo:0,0?q=example")) {
            assertEquals(link, AppLink.ASK, appLink(link, clicked = true))
        }
    }

    @Test fun nothingGoesOutWithoutAClick() {
        for (link in listOf(magnet, "market://details?id=com.example", "vlc://https://example.com/video.mp4")) {
            assertEquals(link, AppLink.BLOCK, appLink(link, clicked = false))
        }
    }

    @Test fun linksIntoTheTvOrAtOneAppStayBlockedEvenWhenClicked() {
        for (link in listOf("intent://example#Intent;scheme=https;package=com.example;end", "INTENT://example#Intent;end",
            "android-app://com.example/https/example.com", "file:///sdcard/Download/a.apk",
            "content://com.example.provider/file", "javascript:alert(1)")) {
            assertEquals(link, AppLink.BLOCK, appLink(link, clicked = true))
        }
    }

    @Test fun somethingThatIsNoLinkStaysBlocked() {
        for (text in listOf("", "no scheme here", "1abc:rest", ":empty")) assertEquals(text, AppLink.BLOCK, appLink(text, clicked = true))
    }
}
