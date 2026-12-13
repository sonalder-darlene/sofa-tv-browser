package app.sofabrowser.browser

/**
 * Download codes: short numbers that a code service turns into a link, given instead of a long address (often to
 * install an app on a TV). Off until the user picks a service; then a code typed in the search box opens there, and
 * nothing is sent before that.
 */
object DownloadCodes {

    /** A code service; [template] holds `%s` for the code. Its [name] is a proper name, never translated. */
    data class Service(val id: String, val name: String, val template: String) {
        fun url(code: String) = template.replace("%s", code)
    }

    /** AFTVnews' short links: the codes of the Downloader app. aftv.news sends a code on to its own page for it. */
    val AFTVNEWS = Service("aftvnews", "Downloader (AFTVnews)", "https://aftv.news/%s")

    /** The services offered, in the order Settings lists them. */
    val SERVICES = listOf(AFTVNEWS)

    /** The service with [id], or null for "" (off) and for an id this version doesn't know. */
    fun service(id: String): Service? = SERVICES.firstOrNull { it.id == id }

    /**
     * [text] as a code, or null: 5 to 8 digits and nothing else, spaces around it aside. Codes have 5 to 7 digits
     * today; 8 leaves room for them to grow, and shorter numbers, such as years, are still searched.
     */
    fun code(text: String): String? = text.trim().takeIf(CODE::matches)

    private val CODE = Regex("^[0-9]{5,8}$")
}
