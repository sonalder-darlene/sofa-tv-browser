package app.sofabrowser.adblock

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import app.sofabrowser.BuildConfig
import jp.hazuki.yuzubrowser.adblock.getContentType
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * Ad and tracker blocking with filter lists in Adblock Plus / uBlock Origin syntax or hosts format: network rules
 * through the Yuzu Browser engine (as adapted in Fulguris), element hiding and trap links through [InPageBlocking]. Everything is
 * matched on the device; nothing about browsing leaves it. Two lists ship in the APK; more can be added by address,
 * and each list is downloaded only when the user asks (a plain GET without cookies or identifiers).
 *
 * Lists are compiled once into a binary cache, so starting Sofa never re-reads list text, and they load on a
 * background thread: until they have, nothing is blocked. A list that fails to load is left out; it never takes the
 * browser down.
 */
class AdBlocker private constructor(private val context: Context) {

    /** Every enabled list, merged. Replaced as a whole when lists change, so network threads never see half a set. */
    @Volatile var rules: RuleSet = RuleSet.EMPTY
        private set

    /**
     * The domains of every enabled Site filters list, by list id. Kept apart from [rules]: these block whole sites
     * whether ad blocking is on or not, and say which list did it.
     */
    @Volatile private var sites: List<Pair<String, DomainBlocklist>> = emptyList()

    /** The lists in Settings, in order. */
    @Volatile var lists: List<FilterList> = emptyList()
        private set

    /** True once the lists have loaded after start. */
    @Volatile var ready = false
        private set

    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "filter-lists").apply { priority = Thread.MIN_PRIORITY } }
    private val main = Handler(Looper.getMainLooper())
    private val store = context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
    private val dir = File(context.filesDir, "filters")

    private val blocked = AtomicInteger()

    /** Debug builds: what was logged since the page started, so each request is logged once per page. */
    private val logged = ConcurrentHashMap.newKeySet<String>()
    /** Debug builds: the blocked domains of each enabled ad-blocking list, by list id, to name the list in logs. */
    @Volatile private var debugDomains: List<Pair<String, DomainBlocklist>> = emptyList()

    /** Requests, pop-ups and redirects blocked since the current page started. */
    val blockedCount: Int get() = blocked.get()

    /**
     * Whether a Site filters list was on when the lists were last saved, read at once: then pages wait for the lists
     * to load ([siteListed]), so a page opened as Sofa starts, from another app or a home tile, can't slip through.
     */
    private val sitesSaved = runCatching {
        FilterList.listFromJson(store.getString(KEY_LISTS, null) ?: "[]").any { it.site && it.enabled }
    }.getOrDefault(false)
    private val loaded = CountDownLatch(1)

    init {
        worker.execute {
            try {
                lists = runCatching { loadOrMigrate() }.getOrDefault(FilterList.defaults())
                publish()
                ready = true
            } finally {
                loaded.countDown()
            }
        }
    }

    /** Whether [host] is on a blocked-domain list; what video stream detection checks. */
    fun listed(host: String): Boolean = rules.domains.isBlocked(host)

    /** Whether lists block a window that a page at [openerHost] opens at [url] (blocked domains and $popup rules). */
    fun popupListed(url: String, openerHost: String?): Boolean = rules.blocksPopup(RequestUrl(url), openerHost)

    /** Whether lists block the page at [url] (blocked domains and $document rules), for pages a site sends Sofa to. */
    fun pageListed(url: String): Boolean = rules.blocksPage(RequestUrl(url))

    /**
     * The Site filters list that blocks the site at [url], or null: none does, or the user allowed the site from the
     * block screen ([SiteAllowlist]). For every request, the page itself included, from any thread.
     */
    fun siteListed(url: String): FilterList? {
        // WebView's network threads may wait; the main thread never does (its calls come once a page has loaded).
        if (!ready && sitesSaved && Looper.myLooper() != Looper.getMainLooper()) loaded.await(SITES_WAIT_MS, TimeUnit.MILLISECONDS)
        val set = sites
        if (set.isEmpty()) return null
        val host = RequestUrl.hostOf(url)?.lowercase() ?: return null
        val id = set.firstOrNull { it.second.isBlocked(host) }?.first ?: return null
        if (SiteAllowlist.contains(context, host)) return null
        return lists.firstOrNull { it.id == id }
    }

    /**
     * The lists as Settings shows them: once they have loaded and every change asked for before (a list switched on,
     * added, updated) is made, since those run in turn on the worker. For the settings backup, which would otherwise
     * save or compare the lists from before such a change. Waits at most [timeoutMs] behind a slow download, then
     * gives the lists as they are; null if they haven't loaded by then. Never on the main thread.
     */
    fun settledLists(timeoutMs: Long = SETTLE_WAIT_MS): List<FilterList>? =
        afterQueue(worker, timeoutMs) { lists }.takeIf { it.isNotEmpty() } // loaded lists always hold the bundled ones

    /** Whether any Site filters list is on (loaded): only then is it worth looking where a stream leads. */
    val sitesOn: Boolean get() = sites.isNotEmpty()

    /**
     * The first of [urls] that a Site filters list blocks, with that list, or null. For what Sofa fetches outside
     * WebView, which [intercept] never sees: Sofa Player, "Play in…", downloads.
     */
    fun siteListedIn(urls: Iterable<String>): Pair<String, FilterList>? {
        for (url in urls) siteListed(url)?.let { return url to it }
        return null
    }

    /** The page's address and whether a @@…$document exception lets everything on it through, for [intercept]. */
    @Volatile private var page: Pair<String, Boolean>? = null

    /**
     * Returns a stand-in response for a blocked subresource request (see [BlockedResponse]), or null to let it through.
     * [pageUrl] and [pageHost] are those of the page in the main frame.
     */
    fun intercept(request: WebResourceRequest, pageUrl: String?, pageHost: String?): WebResourceResponse? {
        if (request.isForMainFrame) return null
        val url = request.url.toString()
        if (!url.startsWith("http") && !url.startsWith("ws")) return null
        val set = rules
        if (pageUrl != null && !pageAllowed(set, pageUrl)) return null
        val target = RequestUrl(url)
        val headers = request.requestHeaders
        val type = getContentType(target, false, headers)
        if (!set.blocks(target, type, pageHost)) {
            if (BuildConfig.DEBUG) logVerdict(set, target, type, pageHost)
            return null
        }
        // Sites where ad blocking is off: asked only for a request that would be blocked, most aren't.
        if (pageHost != null && Allowlist.contains(context, pageHost)) {
            if (BuildConfig.DEBUG) logOnce("let through: ${RequestLog.where(target)} type=${RequestLog.kind(type)} by=ad blocking off for $pageHost")
            return null
        }
        if (BuildConfig.DEBUG) logVerdict(set, target, type, pageHost)
        blocked.incrementAndGet()
        val accept = headers.entries.firstOrNull { it.key.equals("Accept", ignoreCase = true) }?.value
        return when (BlockedResponse.kind(url, accept)) {
            BlockedResponse.Kind.IMAGE -> ok("image/gif", BlockedResponse.PIXEL)
            BlockedResponse.Kind.CSS -> ok("text/css", ByteArray(0))
            BlockedResponse.Kind.ERROR ->
                WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }
    }

    private fun pageAllowed(set: RuleSet, pageUrl: String): Boolean {
        page?.let { (u, allowed) -> if (u == pageUrl) return allowed }
        return set.pageAllowed(RequestUrl(pageUrl)).also {
            page = pageUrl to it
            if (BuildConfig.DEBUG && !it) logOnce("let through: every request of ${RequestLog.where(RequestUrl(pageUrl))} by=a \$document exception")
        }
    }

    /**
     * Debug builds: logs what the rules decided on a request, if any rule matched, once per page: host and path only
     * ([RequestLog]), and for a blocked domain the lists that have it.
     */
    private fun logVerdict(set: RuleSet, target: RequestUrl, type: Int, pageHost: String?) {
        val verdict = set.explain(target, type, pageHost) ?: return
        val lists = if (verdict.rule == RuleSet.DOMAIN) target.host?.let { h -> debugDomains.filter { it.second.isBlocked(h) }.map { it.first } } else null
        logOnce(RequestLog.line(verdict, target, type, lists))
    }

    private fun logOnce(line: String) {
        if (logged.size < MAX_LOGGED && logged.add(line)) Log.d("SofaAdblock", line)
    }

    private fun ok(mime: String, body: ByteArray) =
        WebResourceResponse(mime, "utf-8", 200, "OK", mapOf("Cache-Control" to "no-store"), ByteArrayInputStream(body))

    fun resetPageCount() {
        blocked.set(0)
        if (BuildConfig.DEBUG) logged.clear()
    }

    /** Counts something blocked outside [intercept], such as a pop-up or a redirect. */
    fun countBlocked() {
        blocked.incrementAndGet()
    }

    // Managing lists. Each change runs on the worker thread; [done] runs on the main thread.

    fun setEnabled(id: String, on: Boolean, done: () -> Unit = {}) = change(done) {
        edit(id) { it.copy(enabled = on) }
        // A list switched on for the first time may never have been downloaded.
        val list = lists.first { it.id == id }
        if (on && !list.bundled && !rawFile(list).isFile && compiledFile(list).isFile.not()) refresh(list)
        publish()
    }

    /** Whether EasyList and EasyPrivacy are both on ("Stronger ad blocking" in Settings). */
    val stronger: Boolean get() = lists.filter { it.stronger }.let { it.isNotEmpty() && it.all(FilterList::enabled) }

    /** Switches EasyList and EasyPrivacy on or off together, downloading them the first time. */
    fun setStronger(on: Boolean, done: () -> Unit = {}) = change(done) {
        lists.filter { it.stronger }.forEach { list ->
            edit(list.id) { it.copy(enabled = on) }
            if (on && !rawFile(list).isFile && !compiledFile(list).isFile) refresh(list)
        }
        publish()
    }

    /**
     * Switches the Site filters list [id] on or off; [url] gives it another address first (the sizes of the gambling
     * list). A list switched on is downloaded when it has no copy yet, or an old one. When the first download fails
     * the list stays off; when a new address fails, the list keeps its old one. [done] gets the failure, if any.
     *
     * A row that holds several lists ([FilterList.ROWS]) switches them together. Switched on, it stays on as long as
     * one of them downloads; one that fails stays on with its error, and the next update tries it again.
     */
    fun setSite(id: String, on: Boolean, url: String? = null, done: (Throwable?) -> Unit = {}) = worker.execute {
        val members = FilterList.membersOf(id)
        val failure = runCatching {
            if (members.size == 1) switchSite(id, on, url)
            else {
                val here = members.filter { m -> lists.any { it.id == m && it.site } }
                val failures = here.mapNotNull { switchSite(it, on, null, keepOn = true) }
                // Not one list downloaded: the row stays off, as a single list does.
                if (on && lists.none { it.id in here && hasCopy(it) }) here.forEach { m -> edit(m) { it.copy(enabled = false) } }
                failures.firstOrNull()
            }.also { publish() }
        }.getOrElse { it }
        main.post { done(failure) }
    }

    /** Whether [list] has a download or a compiled copy. */
    private fun hasCopy(list: FilterList) = rawFile(list).isFile || compiledFile(list).isFile

    /** [setSite] for one list, without publishing; with [keepOn], a failed first download leaves it on. */
    private fun switchSite(id: String, on: Boolean, url: String?, keepOn: Boolean = false): Throwable? {
        val before = lists.first { it.id == id && it.site }
        var failed: Throwable? = null
        when {
            !on -> edit(id) { it.copy(enabled = false) }
            url != null && url != before.url -> {
                edit(id) { it.copy(url = url, enabled = true) }
                failed = refresh(lists.first { it.id == id }).exceptionOrNull()
                // Its files are untouched until a download succeeds, so the old address still matches them.
                if (failed != null) edit(id) { it.copy(url = before.url, enabled = before.enabled, error = before.error) }
            }
            else -> {
                edit(id) { it.copy(enabled = true) }
                val list = lists.first { it.id == id }
                if (!hasCopy(list)) {
                    failed = refresh(list).exceptionOrNull()
                    if (failed != null && !keepOn) edit(id) { it.copy(enabled = false) }
                } else if (FilterList.isDue(list, 0, System.currentTimeMillis())) refresh(list)
            }
        }
        return failed
    }

    /**
     * With automatic updates on, downloads each list that is on and due again: older than it asks to be (between a day
     * and a week; a bundled list counts from when Sofa was installed or updated). Checks at most every few hours, so
     * calling it whenever Sofa comes to the front costs nothing.
     */
    fun refreshIfDue(automatic: Boolean) {
        if (!automatic) return
        worker.execute {
            val now = System.currentTimeMillis()
            if (now - store.getLong(KEY_LAST_CHECK, 0) < CHECK_EVERY_MS) return@execute
            store.edit().putLong(KEY_LAST_CHECK, now).apply()
            val installed = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime }.getOrDefault(0L)
            val due = lists.filter { it.enabled && it.url != null && FilterList.isDue(it, installed, now) }
            if (due.isEmpty()) return@execute
            due.forEach { refresh(it) }
            publish()
        }
    }

    /**
     * Adds the list at [url] and downloads it, as an ad list or, with [site], a Site filters list; the result carries
     * the new list, or why it failed.
     */
    fun add(url: String, site: Boolean = false, done: (Result<FilterList>) -> Unit) = worker.execute {
        val result = runCatching {
            require(lists.none { it.url == url && it.site == site }) { "already added" }
            val list = FilterList("u" + System.currentTimeMillis().toString(36), RequestUrl.hostOf(url) ?: url, url, site = site)
            lists = lists + list
            save()
            val fresh = refresh(list)
            publish()
            fresh.getOrElse { lists = lists - lists.first { it.id == list.id }; save(); delete(list); throw it }
        }
        main.post { done(result) }
    }

    fun remove(id: String, done: () -> Unit = {}) = change(done) {
        val list = lists.firstOrNull { it.id == id } ?: return@change
        if (list.bundled) return@change
        lists = lists - list
        save()
        delete(list)
        publish()
    }

    /** Downloads every enabled ad list (or, with [site], Site filters list) that has an address; the result counts the lists that failed. */
    fun updateAll(site: Boolean = false, done: (Int) -> Unit) = worker.execute {
        var failed = 0
        lists.filter { it.enabled && it.url != null && it.site == site }.forEach { if (refresh(it).isFailure) failed++ }
        publish()
        main.post { done(failed) }
    }

    /** Downloads one list again. */
    fun update(id: String, done: (Result<FilterList>) -> Unit) = worker.execute {
        val list = lists.firstOrNull { it.id == id }
        val result = list?.let { refresh(it) } ?: Result.failure(IllegalArgumentException("no such list"))
        publish()
        main.post { done(result) }
    }

    /** Goes back to the copy of a bundled list that came with the app. */
    fun resetToBundled(id: String, done: () -> Unit = {}) = change(done) {
        val list = lists.firstOrNull { it.id == id }?.takeIf { it.bundled } ?: return@change
        delete(list)
        edit(id) { it.copy(updated = 0, error = null) }
        publish()
    }

    private fun change(done: () -> Unit, block: () -> Unit) = worker.execute {
        runCatching(block)
        main.post(done)
    }

    // Worker thread only from here on.

    private fun loadOrMigrate(): List<FilterList> {
        store.getString(KEY_LISTS, null)?.let { json ->
            val stored = FilterList.listFromJson(json)
            // The lists every install has can't be removed; one added in a later version appears here.
            val (complete, renamed) = FilterList.complete(stored)
            renamed.forEach { (from, to) ->
                File(dir, "$from.txt.gz").renameTo(File(dir, "$to.txt.gz"))
                File(dir, "$from.bin").renameTo(File(dir, "$to.bin"))
            }
            if (stored.isNotEmpty()) {
                // A list a row gained in this version, on because the row is: the next automatic update fetches it
                // without waiting for its usual check.
                if (complete.any { l -> l.enabled && stored.none { it.id == l.id } }) store.edit().remove(KEY_LAST_CHECK).apply()
                if (complete != stored) { lists = complete; save() }
                return complete
            }
        }
        // First start of this version: Sofa 1.1 had one main list, at an address in Settings.
        val old = File(context.filesDir, "blocklist.bin")
        val oldUrl = context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString("blocklist_url", null)
        val migrated = FilterList.migrate(oldUrl, old.isFile)
        val custom = migrated.firstOrNull { !it.bundled && it.url == oldUrl }
        val result = if (custom != null && old.isFile) {
            // Its full rules come with the next download; until then it keeps blocking the domains it blocked.
            runCatching {
                val domains = old.inputStream().use(DomainBlocklist::read)
                writeCompiled(custom, CompiledList.domainsOnly(domains), MIGRATED)
                migrated.map { if (it.id == custom.id) it.copy(rules = domains.size, updated = old.lastModified()) else it }
            }.getOrDefault(migrated)
        } else migrated
        lists = result
        save()
        old.delete()
        File(context.filesDir, "blocklist.bin.tmp").delete()
        return result
    }

    /**
     * Makes the enabled lists the active rules. A cache from an older Sofa or list format is used until its list is
     * compiled again, so after an app update blocking starts at once and catches up in the background.
     */
    private fun publish() {
        val started = System.nanoTime()
        val stale = ArrayList<FilterList>()
        build { list -> compiled(list, stale) }
        if (stale.isNotEmpty()) {
            val ids = stale.map { it.id }.toSet()
            build { list -> if (list.id in ids) recompile(list) else compiled(list, null) }
        }
        // Loading leaves several times the rules' size behind as garbage (about 35 MB with EasyList and EasyPrivacy);
        // collecting it now, on this background thread, gives it back before a small TV needs it elsewhere.
        Runtime.getRuntime().gc()
        if (BuildConfig.DEBUG) Log.d("SofaAdblock", "${rules.rules} rules from ${lists.count { it.enabled && !it.site }} lists, " +
            "${sites.sumOf { it.second.size }} sites from ${sites.size} site filters " +
            "(${stale.size} compiled again) in ${(System.nanoTime() - started) / 1_000_000} ms")
    }

    private fun build(load: (FilterList) -> CompiledList?) {
        val builder = RuleSet.Builder()
        val siteLists = ArrayList<Pair<String, DomainBlocklist>>()
        val debugLists = ArrayList<Pair<String, DomainBlocklist>>()
        lists.filter { it.enabled }.forEach { list ->
            val compiled = runCatching { load(list) }.getOrNull() ?: return@forEach
            if (list.site) siteLists += list.id to compiled.domains else builder.add(compiled)
            if (BuildConfig.DEBUG && !list.site) debugLists += list.id to compiled.domains
            if (compiled.rules != list.rules) edit(list.id) { it.copy(rules = compiled.rules) }
        }
        rules = builder.build()
        sites = siteLists
        if (BuildConfig.DEBUG) debugDomains = debugLists
        page = null
    }

    /** A list's text compiled: a Site filters list keeps only its domains ([CompiledList.sitesOnly]). */
    private fun parse(list: FilterList, input: InputStream): CompiledList =
        input.bufferedReader().use(CompiledList::parse).let { if (list.site) CompiledList.sitesOnly(it) else it }

    /**
     * The list's compiled rules from its cache. A cache for another version of the list's text is still returned when
     * [stale] collects such lists; otherwise, or without a cache, the list is compiled again. Null when it has no rules yet.
     */
    private fun compiled(list: FilterList, stale: MutableList<FilterList>?): CompiledList? {
        val stamp = stamp(list)
        runCatching {
            DataInputStream(compiledFile(list).inputStream().buffered(1 shl 16)).use { input ->
                val found = CompiledList.readSource(input)
                if (found == stamp || found == MIGRATED && stamp == null) return CompiledList.readBody(input)
                if (found != null && stale != null) return CompiledList.readBody(input).also { stale += list }
            }
        }
        return recompile(list)
    }

    private fun recompile(list: FilterList): CompiledList? {
        val text = source(list) ?: return null
        val fresh = parse(list, text)
        writeCompiled(list, fresh, stamp(list) ?: 0L)
        return fresh
    }

    /**
     * What the cache must have been compiled from: the download (by its time), the lists in the APK (by their CRC, so
     * an update that keeps them reuses the cache), or null for none.
     */
    private fun stamp(list: FilterList): Long? {
        val raw = rawFile(list)
        return when {
            raw.isFile -> raw.lastModified()
            list.asset != null -> BuildConfig.BUNDLED_LISTS_STAMP
            else -> null
        }
    }

    private fun source(list: FilterList): InputStream? {
        val raw = rawFile(list)
        if (raw.isFile) return GZIPInputStream(raw.inputStream())
        val asset = list.asset ?: return null
        // The repository keeps the lists gzipped; AGP un-gzips ".gz" assets when packaging (the APK's zip compression
        // covers it), so accept either form.
        return runCatching { context.assets.open(asset.removeSuffix(".gz")) }.getOrNull() ?: GZIPInputStream(context.assets.open(asset))
    }

    /** Downloads [list] and compiles it; on failure the list keeps its previous rules and shows the error. */
    private fun refresh(list: FilterList): Result<FilterList> {
        val url = list.url ?: return Result.failure(IllegalStateException("no address"))
        val result = runCatching {
            dir.mkdirs()
            val tmp = File(dir, list.id + ".txt.gz.tmp")
            try {
                download(url, tmp)
                val fresh = parse(list, GZIPInputStream(tmp.inputStream()))
                if (fresh.rules == 0) throw IOException("no rules found")
                val raw = rawFile(list)
                if (!tmp.renameTo(raw)) throw IOException("could not save")
                writeCompiled(list, fresh, raw.lastModified())
                fresh
            } finally {
                tmp.delete()
            }
        }
        result.onSuccess { fresh ->
            edit(list.id) {
                it.copy(name = if (it.stronger || it.category) it.name else fresh.title?.take(60) ?: it.name, rules = fresh.rules,
                    updated = System.currentTimeMillis(), error = null, expiresHours = fresh.expiresHours)
            }
        }.onFailure { e ->
            edit(list.id) { it.copy(error = e.message ?: e.javaClass.simpleName) }
        }
        return result.map { lists.first { l -> l.id == list.id } }
    }

    /** A plain GET without cookies, referrer or identifiers, saved gzipped; lists over [MAX_LIST_BYTES] are refused. */
    private fun download(url: String, to: File) {
        // Debug builds also take http://, so tests can serve a list from the development machine.
        require(url.startsWith("https://") || BuildConfig.DEBUG && url.startsWith("http://")) { "only https:// addresses" }
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.useCaches = false
        conn.setRequestProperty("User-Agent", "Mozilla/5.0")
        try {
            if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
            val body = if (url.endsWith(".gz")) GZIPInputStream(conn.inputStream) else conn.inputStream
            GZIPOutputStream(to.outputStream().buffered()).use { out ->
                val buf = ByteArray(1 shl 16)
                var total = 0L
                while (true) {
                    val n = body.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_LIST_BYTES) throw IOException("list too large")
                    out.write(buf, 0, n)
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun writeCompiled(list: FilterList, compiled: CompiledList, stamp: Long) {
        dir.mkdirs()
        val tmp = File(dir, list.id + ".bin.tmp")
        DataOutputStream(tmp.outputStream().buffered(1 shl 16)).use { compiled.writeTo(it, stamp) }
        if (!tmp.renameTo(compiledFile(list))) tmp.delete()
    }

    private fun delete(list: FilterList) {
        rawFile(list).delete()
        compiledFile(list).delete()
    }

    private fun edit(id: String, change: (FilterList) -> FilterList) {
        lists = lists.map { if (it.id == id) change(it) else it }
        save()
    }

    private fun save() = store.edit().putString(KEY_LISTS, FilterList.listToJson(lists)).apply()

    private fun rawFile(list: FilterList) = File(dir, list.id + ".txt.gz")
    private fun compiledFile(list: FilterList) = File(dir, list.id + ".bin")

    companion object {
        const val BUNDLED_ASSET = "blocklist-hosts.txt.gz"
        const val POPUP_ASSET = "blocklist-popups.txt.gz"
        /** Debug builds: at most this many request lines a page, so a page that loops can't flood the log. */
        private const val MAX_LOGGED = 2_000
        private const val STORE = "filter_lists"
        private const val KEY_LISTS = "lists"
        private const val KEY_LAST_CHECK = "last_auto_check"
        private const val CHECK_EVERY_MS = 6 * 60 * 60 * 1000L
        /** How long a page waits for Site filters as Sofa starts; loading them takes about a second on a slow TV. */
        private const val SITES_WAIT_MS = 10_000L
        /** How long the settings backup waits for list changes in progress ([settledLists]). */
        private const val SETTLE_WAIT_MS = 20_000L
        /** Stamp of a cache carried over from Sofa 1.1: domains only, kept until the list is downloaded. */
        private const val MIGRATED = -1L
        /** Larger than any common list (EasyList is about 2 MB), small enough for any TV. */
        private const val MAX_LIST_BYTES = 30L shl 20

        @SuppressLint("StaticFieldLeak") // holds the application context only
        @Volatile private var instance: AdBlocker? = null

        fun get(context: Context): AdBlocker = instance ?: synchronized(this) {
            instance ?: AdBlocker(context.applicationContext).also { instance = it }
        }

        /**
         * [read] run on [worker] after the tasks already queued there, or run here instead when they take longer than
         * [timeoutMs] (so it must be safe on any thread).
         */
        internal fun <T> afterQueue(worker: ExecutorService, timeoutMs: Long, read: () -> T): T {
            val task = worker.submit(Callable(read))
            return runCatching { task.get(timeoutMs, TimeUnit.MILLISECONDS) }.getOrElse { task.cancel(false); read() }
        }

        fun hostOf(url: String?): String? = url?.let { runCatching { Uri.parse(it).host }.getOrNull() }

        /**
         * Whether "Stronger ad blocking" was switched on before, as last saved ([FilterList.strongerChosen]): for the
         * questions at start, which can't wait for the worker to load the lists ([stronger] reads none before [ready]).
         */
        fun strongerChosen(context: Context): Boolean = runCatching {
            val json = context.getSharedPreferences(STORE, Context.MODE_PRIVATE).getString(KEY_LISTS, null) ?: return false
            FilterList.strongerChosen(FilterList.listFromJson(json))
        }.getOrDefault(false)
    }
}

/**
 * Sites where the user switched ad blocking off. A switch in private browsing, either way, is kept in memory only and
 * counts over the stored one until private browsing ends, so nothing of it is stored.
 */
object Allowlist {
    private const val PREFS = "adblock_allowlist"

    private val privateChoices = ConcurrentHashMap<String, Boolean>()

    fun contains(context: Context, host: String): Boolean = normalize(host).let {
        privateChoices[it] ?: context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(it)
    }

    fun set(context: Context, host: String, allowed: Boolean, private: Boolean) {
        if (private) { privateChoices[normalize(host)] = allowed; return }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().apply {
            if (allowed) putBoolean(normalize(host), true) else remove(normalize(host))
        }.apply()
    }

    /** The stored switches, by site; private browsing's are not among them. */
    fun all(context: Context): List<String> = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.keys.sorted()

    /** Private browsing ended (or began, or Sofa started): its switches go. */
    fun forgetPrivate() = privateChoices.clear()

    private fun normalize(host: String) = host.lowercase().removePrefix("www.")
}

/**
 * Sites the user let through from the block screen, though a Site filters list blocks them: by registrable domain.
 * Those allowed in private browsing are kept in memory only, until private browsing ends, so nothing of it is stored.
 */
object SiteAllowlist {
    private const val PREFS = "site_filters_allowed"

    private val privateSites: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun contains(context: Context, host: String): Boolean =
        Sites.of(host.lowercase()).let { it in privateSites || prefs(context).contains(it) }

    /** Allows the site [host] is on, stored or, in [private] browsing, only until it ends; returns that site's domain. */
    fun allow(context: Context, host: String, private: Boolean): String = Sites.of(host.lowercase()).also {
        if (private) privateSites += it else prefs(context).edit().putBoolean(it, true).apply()
    }

    /** Private browsing ended (or began, or Sofa started): what it allowed is blocked again. */
    fun forgetPrivate() = privateSites.clear()

    fun remove(context: Context, site: String) = prefs(context).edit().remove(site).apply()

    /** The stored allows, as Settings lists them; private browsing's are not among them. */
    fun all(context: Context): List<String> = prefs(context).all.keys.sorted()
}
