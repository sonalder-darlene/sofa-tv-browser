package app.sofabrowser.browser

/** The lower-case extension of [url]'s last path segment, ignoring query and fragment ("" without one). */
fun extensionOf(url: String): String =
    url.substringBefore('#').substringBefore('?').substringAfterLast('/').substringAfterLast('.', "").lowercase()

/** What a link to another app (any address that isn't a web page's) may do when a page opens it: see [appLink]. */
enum class AppLink { OPEN, ASK, BLOCK }

/**
 * What happens to [url], a link to another app, when a page opens it. Only a link the user [clicked] goes out: a
 * magnet link opens Android's app picker straight away (a torrent app takes it); any other kind first asks, since an
 * ad clicked by mistake shouldn't land in an app or a store. A page opening one by itself (a script, a timer, a
 * redirect), and the kinds that reach into the TV or aim at one app (files, content, intent: and android-app:
 * links), stay blocked.
 */
fun appLink(url: String, clicked: Boolean): AppLink {
    val scheme = url.substringBefore(':', "").lowercase()
    return when {
        !clicked || !SCHEME.matches(scheme) || scheme in NEVER_HANDED -> AppLink.BLOCK
        scheme == "magnet" -> AppLink.OPEN
        else -> AppLink.ASK
    }
}

private val SCHEME = Regex("[a-z][a-z0-9+.-]*")
private val NEVER_HANDED = setOf("http", "https", "file", "content", "intent", "android-app", "javascript", "about", "data", "blob")
