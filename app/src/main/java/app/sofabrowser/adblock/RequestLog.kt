package app.sofabrowser.adblock

import jp.hazuki.yuzubrowser.adblock.core.ContentRequest

/**
 * The lines debug builds log about requests the filter rules decided on (tag SofaAdblock). An address is written as
 * its host and path only, never its query string or fragment, which can carry personal data; long paths are cut.
 */
object RequestLog {
    const val MAX_PATH = 80

    /** "host/path": no scheme, user, port, query string or fragment; the path cut to [MAX_PATH] characters. */
    fun where(url: RequestUrl): String {
        val host = url.host ?: return "?"
        val rest = url.ssp.removePrefix("//")
        val end = rest.indexOfFirst { it == '/' || it == '?' || it == '#' || it == '\\' }
        val path = if (end < 0 || rest[end] != '/') "/" else rest.substring(end).substringBefore('?').substringBefore('#')
        return host + if (path.length > MAX_PATH) path.take(MAX_PATH) + "…" else path
    }

    /** The resource kinds in a ContentRequest type, such as "script" or "xhr+script". */
    fun kind(type: Int): String = KINDS.filter { type and it.first != 0 }.joinToString("+") { it.second }.ifEmpty { "other" }

    /**
     * One line for [verdict] on [url]: "blocked: …" or "let through: …", the kind, the rule and, for a blocked domain,
     * the [lists] whose domains have it when known.
     */
    fun line(verdict: RuleSet.Verdict, url: RequestUrl, type: Int, lists: List<String>? = null): String = buildString {
        append(if (verdict.blocked) "blocked: " else "let through: ").append(where(url))
        append(" type=").append(kind(type))
        append(" by=").append(verdict.rule)
        if (!lists.isNullOrEmpty()) append(" list=").append(lists.joinToString(","))
        verdict.exception?.let { append(" exception=").append(it) }
    }

    private val KINDS = listOf(
        ContentRequest.TYPE_DOCUMENT to "document", ContentRequest.TYPE_SUB_DOCUMENT to "subdocument",
        ContentRequest.TYPE_XHR to "xhr", ContentRequest.TYPE_WEB_SOCKET to "websocket",
        ContentRequest.TYPE_SCRIPT to "script", ContentRequest.TYPE_STYLE_SHEET to "stylesheet",
        ContentRequest.TYPE_IMAGE to "image", ContentRequest.TYPE_MEDIA to "media", ContentRequest.TYPE_FONT to "font",
        ContentRequest.TYPE_OTHER to "other",
    )
}
