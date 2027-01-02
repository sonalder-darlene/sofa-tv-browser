package app.sofabrowser.consent

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.webkit.WebView
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import app.sofabrowser.BuildConfig
import app.sofabrowser.browser.PageKey
import app.sofabrowser.browser.WebViews
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.zip.GZIPInputStream

/**
 * Refuses cookie banners: when a site asks for consent, Sofa answers "reject" in the site's own consent tool, the way
 * the user would by hand, and never accepts.
 *
 * The work in pages is done by DuckDuckGo's autoconsent (MPL-2.0, bundled unchanged as assets/autoconsent.js by
 * tools/update-autoconsent.sh), which knows the big consent tools and many single sites. It runs in every frame as
 * a document-start script, in the page's own world: its few page-side helpers are compiled in, so it needs no eval and
 * no exception to a page's content security policy. It talks to Sofa over a channel with a random name per WebView
 * ([PageKey.consent]); a page that finds the channel can only ask for the public rules or claim a banner was refused.
 *
 * Hard rules: the engine is only ever told to opt out (`autoAction: 'optOut'`), never to opt in, and its button-text
 * guessing stays off (its "tier" modes could press "OK" or "Accept"). Nothing it reports leaves the TV.
 */
object ConsentRefusal {

    /** The engine's settings, sent to every frame (lib/types.ts, Config). See the class comment for the hard rules. */
    internal fun config(enabled: Boolean, mainFrame: Boolean): JSONObject = JSONObject()
        .put("enabled", enabled)
        .put("autoAction", "optOut")
        // None turned off: a wall that asks to accept or pay is hidden (nothing accepted, nothing paid) rather than
        // left in front of the page, which suits a remote better than a choice it can't make well.
        .put("disabledCmps", org.json.JSONArray())
        .put("enablePrehide", true)
        .put("prehideTimeout", 2000)
        .put("enableCosmeticRules", true)
        .put("enableGeneratedRules", true)
        .put("detectRetries", if (mainFrame) 20 else 5)
        .put("isMainWorld", true)
        .put("enableHeuristicDetection", false)
        .put("heuristicMode", "off")
        .put("enablePopupMutationObserver", false)
        .put("enableHeuristicHitTest", false)
        .put("visualTest", false)
        .put("performanceLoggingEnabled", false)
        .put("logs", JSONObject()
            .put("lifecycle", false).put("rulesteps", false).put("detectionsteps", false).put("evals", false)
            .put("errors", BuildConfig.DEBUG).put("messages", false).put("waits", false))

    @Volatile private var engine: String? = null

    private fun script(context: Context, key: PageKey): String {
        val code = engine ?: context.assets.open(ENGINE_ASSET).bufferedReader().use { it.readText() }.also { engine = it }
        return """
(() => {
  const ch = window[${JSONObject.quote(key.consent)}];
  if (!ch) return;
$code
  const send = (m) => { try { ch.postMessage(JSON.stringify(m)); } catch (e) {} return Promise.resolve(); };
  let consent = null;
  // The watcher. A page starts with few rules; Sofa also sends it the selectors most generic rules start with (keys).
  // When one of those elements shows up, Sofa sends the rules behind it. It looks once the page is parsed, then after
  // each batch of changes, and stops once the engine has found something, or after 30 s.
  // Most keys come with anchors: an id, class or custom element one of which the page must have. Those are found by
  // hash lookup, and a key's selector only runs once one is there. The few keys without one go in one combined query.
  const DETECTING = ['initialized', 'waitingForInitResponse', 'started', 'nothingDetected'];
  let keys = null, list = '', timer = 0, observer = null, until = 0, spent = 0, looks = 0;
  const asked = new Set(), anchored = [], loose = [], alone = [], joined = [];
  const there = (a) => a[0] === '#' ? document.getElementById(a.slice(1))
    : (a[0] === '.' ? document.getElementsByClassName(a.slice(1)) : document.getElementsByTagName(a)).length;
  const has = (i) => { try { return !!document.querySelector(keys[i][0]); } catch (x) { asked.add(i); return false; } };
  const rebuild = () => { list = loose.filter((i) => !asked.has(i)).map((i) => joined[i]).join(','); };
  const stop = () => {
    if (observer) observer.disconnect();
    if (keys) send({ type: 'sofaWatched', ms: Math.round(spent), looks });
    observer = null; keys = null;
  };
  const look = () => {
    timer = 0;
    if (!keys) return;
    if (asked.size >= keys.length || Date.now() > until || !DETECTING.includes(consent.state.lifecycle)) { stop(); return; }
    const t = performance.now();
    looks++;
    const found = [];
    for (const [i, a] of anchored) if (!asked.has(i) && a.some(there) && has(i)) found.push(i);
    let hit = false;
    try { hit = !!list && !!document.querySelector(list); } catch (x) {}
    for (const i of hit ? loose.concat(alone) : alone) if (!asked.has(i) && has(i)) found.push(i);
    if (found.length) {
      for (const i of found) asked.add(i);
      if (hit) rebuild();
      send({ type: 'sofaFound', k: found });
    }
    spent += performance.now() - t;
  };
  const later = () => { if (!timer) timer = setTimeout(look, 200); };
  const watch = (all) => {
    keys = all.map((k) => Array.isArray(k) && typeof k[0] === 'string' ? k : ['']);
    // In quirks mode ids match whatever their case; the lookup doesn't, so such keys go with those without anchors.
    const quirks = document.compatMode === 'BackCompat';
    // The combined query is made of each selector as the browser writes it back (selectorText). A selector read alone
    // may leave a quote or bracket open, which the parser closes at its end; joined to others it would break the
    // query, or worse, swallow the next selector. One that can't go in a style sheet is looked up alone; one that
    // can't be read at all is left out.
    const f = document.createDocumentFragment();
    let sheet = null;
    try { sheet = new CSSStyleSheet(); } catch (x) {}
    keys.forEach(([s, ...a], i) => {
      if (!s) { asked.add(i); return; }
      if (a.length && !(quirks && a.some((n) => n[0] === '#'))) { anchored.push([i, a]); return; }
      try { sheet.insertRule(s + '{}', 0); joined[i] = sheet.cssRules[0].selectorText; sheet.deleteRule(0); } catch (x) {}
      if (joined[i]) { loose.push(i); return; }
      try { f.querySelector(s); alone.push(i); } catch (x) { asked.add(i); }
    });
    rebuild();
    const go = () => {
      until = Date.now() + 30000;
      observer = new MutationObserver(later);
      observer.observe(document, { childList: true, subtree: true, attributes: true, attributeFilter: ['id', 'class'] });
      look();
    };
    if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', go, { once: true }); else go();
  };
  ch.addEventListener('message', (e) => {
    let m;
    try { m = JSON.parse(e.data); } catch (x) { return; }
    if (!consent || !m || typeof m.type !== 'string') return;
    if (m.type === 'sofaKeys') { if (!keys && Array.isArray(m.k)) watch(m.k); return; }
    if (m.type === 'sofaRules') {
      try {
        consent.parseDeclarativeRules({ autoconsent: [], compact: m.compact });
        const state = consent.state.lifecycle;
        if (!DETECTING.includes(state)) return;
        // Detection reads the rule list again on each try, and waits for the page to change between tries: the
        // prehide style sheet going in is such a change. If it had already given up, it starts over.
        consent.prehideElements();
        if (state === 'nothingDetected') consent.start();
      } catch (x) {}
      return;
    }
    consent.receiveMessageCallback(m);
  });
  try { consent = new SofaAutoconsent.AutoConsent(send); } catch (e) {}
})();
"""
    }

    /** What a frame reported once a banner was dealt with. */
    class Refused(val host: String, val cmp: String, val mainFrame: Boolean, val hiddenOnly: Boolean, val millis: Long)

    /**
     * Banner refusal in one WebView, there only while it is switched on: with [set] off, pages get neither the script
     * nor the channel, so the setting off leaves every page exactly as it was without this feature.
     */
    class Switch internal constructor(
        private val context: Context, private val web: WebView, private val key: PageKey,
        private val active: () -> Boolean, private val onLoop: () -> Unit, private val onRefused: (Refused) -> Unit,
    ) {
        private val loops = ReloadLoopGuard()
        private var script: ScriptHandler? = null

        /** Puts refusal in, or takes it out of, the pages this WebView loads from now on (not the one on screen). */
        @SuppressLint("RequiresFeature") // both features are checked in attach
        fun set(on: Boolean) {
            if (on == (script != null)) return
            if (on) {
                listen(context, web, key, active, loops, onLoop, onRefused)
                script = WebViews.documentStartScript(web, script(context, key))
                    ?: run { WebViewCompat.removeWebMessageListener(web, key.consent); return }
                // Read the rules ahead of the first page, now that they will be needed.
                Rules.warm(context)
            } else {
                script?.remove()
                script = null
                WebViewCompat.removeWebMessageListener(web, key.consent)
            }
        }
    }

    /**
     * Banner refusal for [web], switched on at once if [active] says so; null where WebView can't run it. [active] is
     * asked again when a frame starts, so a page loaded before the setting was turned off is told to stay idle.
     * [onRefused] hears of each banner refused or hidden, [onLoop] of a site now left alone because it loads again after
     * each refusal ([ReloadLoopGuard]); both on the main thread.
     */
    fun attach(context: Context, web: WebView, key: PageKey, active: () -> Boolean, onLoop: () -> Unit, onRefused: (Refused) -> Unit): Switch? {
        if (!supported) return null
        return Switch(context, web, key, active, onLoop, onRefused).apply { set(active()) }
    }

    /** This TV's WebView can run it: it needs scripts at document start and a message channel. */
    val supported: Boolean
        get() = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) &&
            WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)

    @SuppressLint("RequiresFeature") // checked in attach
    private fun listen(context: Context, web: WebView, key: PageKey, active: () -> Boolean, loops: ReloadLoopGuard,
                       onLoop: () -> Unit, onRefused: (Refused) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        WebViewCompat.addWebMessageListener(web, key.consent, setOf("*")) { _, message, origin, isMainFrame, reply ->
            runCatching {
                val m = JSONObject(message.data ?: return@runCatching)
                val url = frameUrl(m.optString("url"), origin.toString())
                when (m.optString("type")) {
                    "init" -> {
                        val asked = SystemClock.elapsedRealtime()
                        if (active() && isMainFrame && loops.pageStarted(url, asked)) { debug("loop on ${Uri.parse(url).host}"); onLoop() }
                        if (!active() || loops.stopped) { reply.postMessage(initResp(enabled = false, isMainFrame, null)); return@runCatching }
                        Rules.get(context) { rules ->
                            val payload = rules?.forFrame(url, isMainFrame)
                            // A page also gets the selectors its watcher looks for (see ConsentRules.forFrame).
                            val keys = if (isMainFrame) rules?.keysJson else null
                            main.post {
                                runCatching {
                                    reply.postMessage(initResp(enabled = payload != null, isMainFrame, payload))
                                    if (keys != null) reply.postMessage("{\"type\":\"sofaKeys\",\"k\":$keys}")
                                }
                                debug("init ${if (isMainFrame) "page" else "frame"} ${Uri.parse(url).host}: " +
                                    "${payload?.length ?: 0}+${keys?.length ?: 0} chars in ${SystemClock.elapsedRealtime() - asked} ms")
                            }
                        }
                    }
                    "sofaFound" -> {
                        if (!isMainFrame || !active()) return@runCatching
                        val k = m.optJSONArray("k") ?: return@runCatching
                        val found = (0 until minOf(k.length(), MAX_FOUND)).map { k.optInt(it, -1) }
                        Rules.get(context) { rules ->
                            val payload = rules?.forKeys(found) ?: return@get
                            main.post {
                                runCatching { reply.postMessage("{\"type\":\"sofaRules\",\"compact\":$payload}") }
                                debug("found ${found.size} keys on ${Uri.parse(url).host}: " +
                                    "${found.mapNotNull { rules.keys.getOrNull(it) }.joinToString(" | ").take(200)}")
                            }
                        }
                    }
                    "sofaWatched" -> debug("watched ${Uri.parse(url).host}: ${m.optInt("looks")} looks, ${m.optInt("ms")} ms")
                    // The engine runs its page-side helpers itself (isMainWorld); Sofa runs no code for a page.
                    "eval" -> reply.postMessage(JSONObject().put("type", "evalResp").put("id", m.optString("id")).put("result", false).toString())
                    "cmpDetected", "popupFound", "optOutResult", "selfTestResult" -> {
                        if (m.optString("type") == "popupFound") loops.bannerFound(SystemClock.elapsedRealtime())
                        debug("${m.optString("type")} ${m.optString("cmp")} ${if (m.has("result")) m.optBoolean("result") else ""} " +
                            "in ${if (isMainFrame) "page" else "frame"} ${Uri.parse(url).host}")
                    }
                    "autoconsentDone" -> {
                        val done = Refused(Uri.parse(url).host.orEmpty(), m.optString("cmp"), isMainFrame,
                            m.optBoolean("isCosmetic"), m.optLong("duration"))
                        debug("done ${done.cmp} cosmetic=${done.hiddenOnly} ${done.millis} ms clicks=${m.optInt("totalClicks")} " +
                            "in ${if (isMainFrame) "page" else "frame"} ${done.host}")
                        if (done.hiddenOnly) loops.onlyHidden()
                        onRefused(done)
                    }
                    "optInResult" -> debug("unexpected optInResult ${m.optString("cmp")}")
                    "autoconsentError" -> debug("error ${m.opt("details")}")
                    else -> {}
                }
            }
        }
    }

    private fun initResp(enabled: Boolean, mainFrame: Boolean, rules: String?): String {
        val config = config(enabled, mainFrame).toString()
        // The rules are already JSON text; they go in as they are rather than being parsed again.
        return "{\"type\":\"initResp\",\"config\":$config,\"rules\":{\"autoconsent\":[],\"compact\":${rules ?: "null"}}}"
    }

    /**
     * The frame's own address when it belongs to the origin WebView vouches for ([origin], as `Uri.toString` gives it),
     * else just that origin: a frame can't claim another site's address to get that site's rules.
     */
    internal fun frameUrl(claimed: String, origin: String): String {
        val o = origin.trimEnd('/')
        return if (claimed.startsWith("$o/") || claimed == o) claimed else "$o/"
    }

    private fun debug(message: String) {
        if (BuildConfig.DEBUG) android.util.Log.d("SofaConsent", message)
    }

    /** The rule set, read once from the assets off the main thread and then kept. */
    private object Rules {
        private val worker = Executors.newSingleThreadExecutor { Thread(it, "consent-rules").apply { isDaemon = true } }
        @Volatile private var rules: ConsentRules? = null
        @Volatile private var failed = false

        fun warm(context: Context) = get(context) {}

        /** Calls [then] on the worker thread with the rules, or null if they can't be read. */
        fun get(context: Context, then: (ConsentRules?) -> Unit) {
            val app = context.applicationContext
            worker.execute {
                if (rules == null && !failed) {
                    val start = SystemClock.elapsedRealtime()
                    rules = runCatching {
                        // AGP un-gzips ".gz" assets when packaging (the APK compresses them anyway); a build that
                        // doesn't still works.
                        val input = runCatching { app.assets.open(RULES_ASSET.removeSuffix(".gz")) }.getOrNull()
                            ?: GZIPInputStream(app.assets.open(RULES_ASSET))
                        ConsentRules.parse(input.bufferedReader().use { it.readText() })
                    }.onFailure { failed = true; debug("rules unreadable: $it") }.getOrNull()
                    debug("rules read in ${SystemClock.elapsedRealtime() - start} ms")
                }
                then(rules)
            }
        }
    }

    private const val ENGINE_ASSET = "autoconsent.js"
    private const val RULES_ASSET = "autoconsent-rules.json.gz"
    /** At most this many found selectors are answered per message. */
    private const val MAX_FOUND = 100
}
