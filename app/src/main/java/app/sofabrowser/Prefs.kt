package app.sofabrowser

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import app.sofabrowser.browser.DownloadCodes
import app.sofabrowser.browser.ProtectedMedia
import app.sofabrowser.browser.ResumeStore
import app.sofabrowser.browser.WatchTarget
import app.sofabrowser.data.HistoryRetention
import app.sofabrowser.player.PlayerChoices
import app.sofabrowser.ui.Arrangement
import app.sofabrowser.ui.HomeLayout
import app.sofabrowser.ui.MenuLayout
import app.sofabrowser.ui.OpenAtStart

data class SearchEngine(
    val id: String,
    val name: String,
    val template: String,
    val suggestTemplate: String?,
    /** Short description for the picker (string resource), or 0. */
    val tagline: Int = 0,
    /** Bundled icon (drawable resource), or 0. */
    val icon: Int = 0,
    /** Works only with a paid account or key. */
    val paid: Boolean = false,
) {
    fun searchUrl(query: String) = template.replace("%s", Uri.encode(query))
}

/**
 * A string map kept in its own preferences file: put, putAll, remove and clear write through. Read it fresh for
 * each use, since another screen may change the file; its key, value and entry views are not written back.
 */
class PrefsMap(private val p: SharedPreferences,
               private val map: MutableMap<String, String> = HashMap(p.all.mapValues { it.value.toString() })) :
    MutableMap<String, String> by map {
    override fun put(key: String, value: String): String? = map.put(key, value).also { p.edit().putString(key, value).apply() }
    override fun putAll(from: Map<out String, String>) = from.forEach { (k, v) -> put(k, v) }
    override fun remove(key: String): String? = map.remove(key).also { p.edit().remove(key).apply() }
    override fun clear() { map.clear(); p.edit().clear().apply() }
}

/** Where long films were left (see ResumeStore), read fresh from its file. */
fun resumeStore(context: Context) = ResumeStore(PrefsMap(context.getSharedPreferences("resume", Context.MODE_PRIVATE)))

/** User settings. Every default favours privacy; nothing here is ever sent anywhere. */
class Prefs internal constructor(private val p: SharedPreferences) {
    constructor(context: Context) : this(context.getSharedPreferences("settings", Context.MODE_PRIVATE))

    /** The first-run search engine choice has been made. */
    var setupDone by boolean("setup_done", false)
    /** "dark", "light" or "system". Websites follow it too (prefers-color-scheme). */
    var theme by string("theme", "dark")
    var searchEngineId by string("search_engine", "duckduckgo")
    var customSearchTemplate by string("custom_search", "https://searx.example/search?q=%s")
    /** Sends typed text to the search engine for suggestions; off because it leaks every keystroke. */
    var searchSuggestions by boolean("search_suggestions", false)
    /**
     * The download code service (a DownloadCodes.Service id), or "" for off, the default: with one chosen, a code
     * typed in the search box opens at that service, which sees the code and the TV's IP address.
     */
    var downloadCodes by string("download_codes", "")
    /** Download codes were offered (once, in setup or at the first start after an update) or set in Settings. */
    var downloadCodesAsked by boolean("download_codes_asked", false)
    /** Shows the mic buttons; voice search runs on the TV's speech service. */
    var voiceSearch by boolean("voice_search", true)
    var adBlock by boolean("adblock", true)
    /** Downloads the filter lists that are on again every few days (AdBlocker.refreshIfDue); asked at first start. */
    var autoUpdateLists by boolean("auto_update_lists", false)
    /** The question about automatic list updates was answered (in setup, or once after updating from 1.1). */
    var listUpdatesAsked by boolean("list_updates_asked", false)
    /** "Stronger ad blocking" was offered (once, in setup) or switched in Settings either way: never offered again. */
    var strongerAsked by boolean("stronger_asked", false)
    var cookies by boolean("cookies", true)
    var blockThirdPartyCookies by boolean("block_3p_cookies", true)
    /**
     * Answers "reject" for the user when a site asks about cookies (ConsentRefusal); never accepts. Experimental: off
     * until the user turns it on in Settings, and never offered at first start.
     */
    var refuseCookieBanners by boolean("refuse_cookie_banners", false)
    /**
     * Sends the Global Privacy Control signal, asking sites not to sell or share the visitor's data. Off until the
     * user turns it on.
     */
    var sendGpc by boolean("send_gpc", false)
    /** One of [UA_MODES]. Desktop suits a big screen and the pointer best. */
    var userAgent by string("user_agent", "desktop")
    var customUserAgent by string("custom_user_agent", "")
    /** BACK goes to the previous page when there is one, instead of opening the menu (BrowsHere's behaviour). */
    var backGoesBack by boolean("back_goes_back", false)
    var javascript by boolean("javascript", true)
    var autoplay by boolean("autoplay", true)
    /** In fullscreen, switch the TV to the video's frame rate (RefreshRateMatch). Off by default: the screen blanks. */
    var matchFrameRate by boolean("match_frame_rate", false)
    /** Sofa Player takes over fullscreen videos whose stream it can play. */
    var sofaPlayer by boolean("sofa_player", true)
    /** A video the user starts on a page goes fullscreen by itself, so Sofa Player (or the "Play in…" app) takes it. */
    var openInPlayer by boolean("open_in_player", true)
    /**
     * The player for "Play in…" (a flattened component name): picked in Android's chooser the first time ("" until
     * then) or in Settings; [ASK_EVERY_TIME] keeps the chooser.
     */
    var videoPlayer by string("video_player", "")
    /** Watch hands fullscreen videos to the "Play in…" app instead of Sofa Player. Experimental, off by default. */
    var forceExternalPlayer by boolean("force_external_player", false)
    /** The quality, subtitles and sound picked by hand in Sofa Player, for every later video (never from private browsing). */
    var playerChoices: PlayerChoices
        get() = PlayerChoices(PlayerChoices.decode(p.getString("player_quality", null)), p.getString("player_subtitles", null),
            p.getString("player_audio", null))
        set(v) = p.edit().putString("player_quality", PlayerChoices.encode(v.quality).ifEmpty { null }).putString("player_subtitles", v.subtitles)
            .putString("player_audio", v.audio).apply()
    var textZoom by int("text_zoom", 100)
    var cursorSpeed by int("cursor_speed", 2) // 1 slow .. 3 fast
    /** How often the game pad card was shown. */
    var padHints by int("pad_hints", 0)
    /** "Keep history for", in days, or HistoryRetention.ALWAYS / NEVER; 1.0.0's on/off switch carries over. */
    var historyDays: Int
        get() = if (p.contains("history_days")) p.getInt("history_days", HistoryRetention.DEFAULT)
        else HistoryRetention.fromOldSwitch(p.getBoolean("remember_history", true))
        set(v) = p.edit().putInt("history_days", v).apply()
    /** Clears cookies, site storage, cache and history whenever the app is closed. */
    var clearOnExit by boolean("clear_on_exit", false)
    var safeBrowsing by boolean("safe_browsing", false)
    /**
     * Custom DNS (SecureDns): the main and the fallback DNS, each a DnsProviders id, an address typed in (CustomDns:
     * "https://…", "tls://…" or an IP address), or "" for the device's own DNS. Both empty by default: Sofa then
     * contacts no DNS provider of its own.
     */
    var dnsMain by string("dns_main", "")
    var dnsFallback by string("dns_fallback", "")
    /** "Never use your TV's DNS": when no chosen DNS can be reached, sites fail instead of using the device's DNS. */
    var dnsStrict by boolean("dns_strict", false)
    /** Lets WebView darken pages that have no dark theme of their own. */
    var darkPages by boolean("dark_pages", false)
    var showMostVisited by boolean("most_visited", true)
    /** The browse menu's buttons, in the user's order (MenuLayout.encode); "" is the default menu. A setting: clearing browsing data never touches it. */
    var menuButtons by string("menu_buttons", "")
    var menuLayout: Arrangement<MenuLayout.Item>
        get() = MenuLayout.decode(menuButtons)
        set(v) { menuButtons = v.encode() }
    /** The start page's rows and buttons (HomeLayout.encode); "" is the default page. A setting, like [menuButtons]. */
    var homeLayoutText by string("home_layout", "")
    /** Most visited's switch ([showMostVisited]) is the one place its shown state is kept. */
    var homeLayout: HomeLayout
        get() = HomeLayout.decode(homeLayoutText, showMostVisited)
        set(v) { homeLayoutText = v.encode(); showMostVisited = v.mostVisited }
    /** What Sofa shows when it starts without a link (an OpenAtStart.Choice id). A setting, like [menuButtons]. */
    var openAtStartId by string("open_at_start", OpenAtStart.Choice.START_PAGE.id)
    var openAtStart: OpenAtStart.Choice
        get() = OpenAtStart.choice(openAtStartId)
        set(v) { openAtStartId = v.id }
    /** The web page chosen for [openAtStart]: kept when another choice is made, so choosing it again shows it. */
    var startPage by string("start_page", "")
    /**
     * Where "Where I left off" left off (OpenAtStart.toRemember): browsing data, so clearing it forgets this, and a
     * settings export never carries it. Empty with any other choice.
     */
    var lastPage by string("last_page", "")
    /**
     * The normal tabs' addresses and which one was in sight (TabList.encode), for the next start. Never private tabs,
     * nothing with "Clear data on exit", and, like [lastPage], never in a settings export.
     */
    var tabs by string("tabs", "")
    /** What the start page is drawn on (HomeBackground.encode); "" is the theme's own background. A setting, like [menuButtons]. */
    var homeBackground by string("home_background", "")
    /** How much a picture on the start page is veiled (a HomeBackground.Dim id). */
    var homeDim by string("home_dim", "medium")
    var privateMode by boolean("private_mode", false)
    var askedNotifications by boolean("asked_notifications", false)
    /** The WebView version the old-WebView warning was last shown for, and when. */
    var webViewWarnedVersion by string("webview_warned_version", "")
    var webViewWarnedAt by long("webview_warned_at", 0L)

    /**
     * Looks for a new release on GitHub when Sofa starts, at most once a day. Only offered to copies that no app
     * store keeps up to date, and off until the user turns it on.
     */
    var checkUpdates by boolean("check_updates", false)
    /** The first-start update question has been answered. */
    var updatesAsked by boolean("updates_asked", false)
    var lastUpdateCheck by long("last_update_check", 0L)
    /** A version the user chose to skip when it was offered at launch. */
    var skippedUpdate by string("skipped_update", "")

    /** Sites driven with D-pad keys sent to the page instead of the pointer (e.g. TV-style web apps). */
    fun keysToPage(host: String) = host in p.getStringSet("keys_to_page", emptySet())!!
    fun setKeysToPage(host: String, on: Boolean) = editSet("keys_to_page", host, on)

    /** "Watch by itself": after a page loads, Watch runs on its own; off by default. */
    var autoWatch: WatchTarget.Auto
        get() = WatchTarget.Auto.entries.firstOrNull { it.name == p.getString("auto_watch", null) } ?: WatchTarget.Auto.OFF
        set(value) = p.edit().putString("auto_watch", value.name).apply()
    /** The sites "Watch by itself" runs on when [autoWatch] is SITES, chosen from the menu (never from private browsing). */
    val autoWatchSites: Set<String> get() = p.getStringSet("auto_watch_sites", emptySet())!!
    fun setAutoWatchSite(host: String, on: Boolean) = editSet("auto_watch_sites", host, on)
    fun forgetAutoWatchSites() = p.edit().remove("auto_watch_sites").apply()

    /** "Protected content (DRM)": one of ProtectedMedia's ASK, ALLOW and BLOCK. */
    var drmMode by string("drm_mode", ProtectedMedia.ASK)

    /** A site's answer to the protected-content prompt: true allowed, false blocked, null never answered. */
    fun drmAnswer(origin: String): Boolean? = when (origin) {
        in p.getStringSet("drm_allowed", emptySet())!! -> true
        in p.getStringSet("drm_blocked", emptySet())!! -> false
        else -> null
    }

    fun setDrmAnswer(origin: String, allowed: Boolean) {
        editSet("drm_allowed", origin, allowed)
        editSet("drm_blocked", origin, !allowed)
    }

    fun clearDrmAnswers() = p.edit().remove("drm_allowed").remove("drm_blocked").apply()

    private fun editSet(key: String, item: String, on: Boolean) {
        val set = HashSet(p.getStringSet(key, emptySet())!!)
        if (on) set.add(item) else set.remove(item)
        p.edit().putStringSet(key, set).apply()
    }

    val searchEngine: SearchEngine
        get() = if (searchEngineId == "custom") SearchEngine("custom", "Custom", customSearchTemplate, null)
        else ENGINES.firstOrNull { it.id == searchEngineId } ?: ENGINES[0]

    /** The download code service chosen, or null while download codes are off. */
    val codeService: DownloadCodes.Service? get() = DownloadCodes.service(downloadCodes)

    private fun string(key: String, def: String) = Delegate({ p.getString(key, def) ?: def }) { p.edit().putString(key, it).apply() }
    private fun boolean(key: String, def: Boolean) = Delegate({ p.getBoolean(key, def) }) { p.edit().putBoolean(key, it).apply() }
    private fun int(key: String, def: Int) = Delegate({ p.getInt(key, def) }) { p.edit().putInt(key, it).apply() }
    private fun long(key: String, def: Long) = Delegate({ p.getLong(key, def) }) { p.edit().putLong(key, it).apply() }

    private class Delegate<T>(val get: () -> T, val set: (T) -> Unit) {
        operator fun getValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>): T = get()
        operator fun setValue(thisRef: Any?, property: kotlin.reflect.KProperty<*>, value: T) = set(value)
    }

    companion object {
        val THEMES = listOf("dark", "light", "system")
        val UA_MODES = listOf("desktop", "mobile", "webview", "ipad", "tv", "custom")
        /** "Text size" in Settings, in percent. */
        val TEXT_SIZES = listOf(80, 90, 100, 115, 130, 150, 175, 200)
        /** [videoPlayer] when the user wants Android's chooser every time. */
        const val ASK_EVERY_TIME = "ask"

        /**
         * The first-start choices, in alphabetical order. Templates come from each engine's OpenSearch
         * description, minus traffic-source markers; suggestion endpoints are listed only where they answer in the
         * OpenSearch suggestions format without cookies or keys (verified October 2026). Icons are bundled, so
         * showing the list contacts no one.
         */
        val ENGINES = listOf(
            SearchEngine("brave", "Brave Search", "https://search.brave.com/search?q=%s",
                "https://search.brave.com/api/suggest?q=%s", R.string.engine_brave, R.drawable.engine_brave),
            SearchEngine("duckduckgo", "DuckDuckGo", "https://duckduckgo.com/?q=%s",
                "https://duckduckgo.com/ac/?type=list&q=%s", R.string.engine_duckduckgo, R.drawable.engine_duckduckgo),
            SearchEngine("ecosia", "Ecosia", "https://www.ecosia.org/search?q=%s",
                "https://ac.ecosia.org/autocomplete?type=list&q=%s", R.string.engine_ecosia, R.drawable.engine_ecosia),
            SearchEngine("google", "Google", "https://www.google.com/search?q=%s",
                "https://www.google.com/complete/search?client=firefox&q=%s", R.string.engine_google, R.drawable.engine_google),
            SearchEngine("kagi", "Kagi", "https://kagi.com/search?q=%s",
                "https://kagisuggest.com/api/autosuggest?q=%s", R.string.engine_kagi, R.drawable.engine_kagi, paid = true),
            SearchEngine("metager", "MetaGer", "https://metager.org/meta/meta.ger3?eingabe=%s", null,
                R.string.engine_metager, R.drawable.engine_metager, paid = true),
            SearchEngine("mojeek", "Mojeek", "https://www.mojeek.com/search?q=%s", null,
                R.string.engine_mojeek, R.drawable.engine_mojeek),
            SearchEngine("murena", "Murena Find", "https://murena.qwant.com/?q=%s",
                "https://api.qwant.com/v3/suggest/?client=opensearch&q=%s", R.string.engine_murena, R.drawable.engine_murena),
            SearchEngine("qwant", "Qwant", "https://www.qwant.com/?q=%s",
                "https://api.qwant.com/v3/suggest/?client=opensearch&q=%s", R.string.engine_qwant, R.drawable.engine_qwant),
            SearchEngine("startpage", "Startpage", "https://www.startpage.com/sp/search?query=%s",
                "https://www.startpage.com/osuggestions?q=%s", R.string.engine_startpage, R.drawable.engine_startpage),
            SearchEngine("swisscows", "Swisscows", "https://swisscows.com/web?query=%s", null,
                R.string.engine_swisscows, R.drawable.engine_swisscows),
            SearchEngine("uruky", "Uruky", "https://uruky.com/search?q=%s", null,
                R.string.engine_uruky, R.drawable.engine_uruky, paid = true),
        )
    }
}
