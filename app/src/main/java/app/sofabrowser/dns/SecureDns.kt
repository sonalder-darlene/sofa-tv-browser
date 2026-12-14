package app.sofabrowser.dns

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.util.Log
import android.widget.Toast
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import app.sofabrowser.BuildConfig
import app.sofabrowser.Prefs
import app.sofabrowser.R
import app.sofabrowser.SofaApp
import java.io.IOException
import java.net.Authenticator
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.PasswordAuthentication
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.security.SecureRandom
import kotlin.concurrent.thread

/**
 * "Custom DNS": Sofa's host names are looked up with the main DNS, then the fallback, then the device's own DNS if
 * neither can be reached (or nothing, with "Never use your TV's DNS"); a notice says so when it happens. The listed
 * services use DNS over HTTPS; an address typed in can also be DNS over TLS or plain DNS (CustomDns). Off until the
 * user picks a main DNS; then nothing changes for anyone else.
 *
 * WebView and HttpURLConnection can't be given a resolver, but both take a proxy: a [LoopbackProxy] on 127.0.0.1 does
 * the lookups, WebView is pointed at it with ProxyController, and every HttpURLConnection in the app (Sofa Player,
 * downloads, filter lists, search suggestions, the updater) through the default ProxySelector. A network with its
 * own HTTP proxy keeps it, and Custom DNS stays unused there (that proxy does the lookups). The proxy takes only
 * requests that carry a secret made for this run of Sofa.
 *
 * While a DNS is chosen, a change of the TV's network (Wi-Fi back after sleep, another network) forgets the cached
 * answers, the servers marked as not answering and the connections kept open, and checks the network's proxy again.
 */
object SecureDns {

    private const val TAG = "SofaDns"
    private val main = Handler(Looper.getMainLooper())

    /** Read by HttpURLConnection's threads too (ProxyLogin). */
    @Volatile private var proxy: LoopbackProxy? = null
    /** Read from the network callback's thread too. */
    @Volatile private var servers: List<Server> = emptyList()
    @Volatile private var resolver: Resolver? = null
    private var webViewOverridden = false
    private var watching: ConnectivityManager.NetworkCallback? = null

    /** Why the chosen DNS is not in use, or null when it is (or none is chosen). */
    enum class Unused { NETWORK_PROXY, NO_WEBVIEW_SUPPORT }
    @Volatile var unused: Unused? = null
        private set

    /** Applies the saved choice; call when the app starts and after each change in Settings. Main thread. */
    fun apply(context: Context) {
        val prefs = Prefs(context)
        val chosen = listOfNotNull(server(prefs.dnsMain), server(prefs.dnsFallback)).distinctBy { it.id }
        servers.forEach { it.close() }
        servers = chosen
        unused = when {
            chosen.isEmpty() -> null
            // Throws when the TV has no WebView Android can load (Sofa then says so, NoEngineActivity).
            !runCatching { WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE) }.getOrDefault(false) -> Unused.NO_WEBVIEW_SUPPORT
            networkProxy(context) -> Unused.NETWORK_PROXY
            else -> null
        }
        // Also while a network proxy keeps Custom DNS unused: it starts once the TV is on a network without one.
        watchNetwork(context, chosen.isNotEmpty() && unused != Unused.NO_WEBVIEW_SUPPORT)
        if (chosen.isEmpty() || unused != null) return stop()

        val strict = prefs.dnsStrict
        val app = context.applicationContext
        val r = Resolver(chosen.map { s -> Resolver.Server { host, type -> s.query(host, type) } }, strict = strict,
            onUnreachable = { tellUnreachable(app, strict) })
        resolver = r
        val p = proxy ?: try { LoopbackProxy(r::lookup, credentials).also { it.start(); proxy = it } } catch (e: IOException) {
            Log.w(TAG, "No loopback proxy: $e"); return stop()
        }
        p.resolve = r::lookup
        Selector.install(p.port)
        Authenticator.setDefault(ProxyLogin)
        if (!webViewOverridden && WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            ProxyController.getInstance().setProxyOverride(
                ProxyConfig.Builder().addProxyRule("127.0.0.1:${p.port}").build(), main::post) {}
            webViewOverridden = true
        }
        if (BuildConfig.DEBUG) Log.d(TAG, "on: ${chosen.joinToString(" then ") { it.id }}, then ${if (strict) "nothing" else "the device DNS"}")
    }

    /**
     * Follows the TV's default network while [on]. On a new network, answers cached on the old one may point
     * elsewhere, and servers that couldn't be reached while the network was down would stay skipped for a minute
     * (names then going to the TV's DNS with a needless notice). A proxy that appears or goes: [apply] again.
     */
    private fun watchNetwork(context: Context, on: Boolean) {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        if (!on) {
            watching?.let { runCatching { cm.unregisterNetworkCallback(it) } }
            watching = null
            return
        }
        if (watching != null) return
        val app = context.applicationContext
        val callback = object : ConnectivityManager.NetworkCallback() {
            private var current: Network? = null // ConnectivityThread only
            override fun onAvailable(network: Network) {
                // Also called once at registration, for the network already in use: nothing to forget then.
                if (current != null && network != current) {
                    resolver?.clear()
                    // Connections kept open went out on the old network; a reused one could hang until it times out.
                    servers.forEach { it.dropIdle() }
                    if (BuildConfig.DEBUG) Log.d(TAG, "network changed: answers, failed servers and kept connections forgotten")
                }
                current = network
            }
            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
                main.post { if (watching === this && networkProxy(app) != (unused == Unused.NETWORK_PROXY)) apply(app) }
            }
        }
        // Throws only past Android's limit of callbacks per app (never expected): Custom DNS then works as before.
        if (runCatching { cm.registerDefaultNetworkCallback(callback) }.isSuccess) watching = callback
    }

    /** "Custom DNS isn't answering", when someone can see it (lookups also run for list updates in the background). */
    private fun tellUnreachable(app: Context, strict: Boolean): Boolean {
        if (BuildConfig.DEBUG) Log.d(TAG, "unreachable: ${if (strict) "names fail" else "device DNS"}, on screen: ${SofaApp.onScreen}")
        if (!SofaApp.onScreen) return false
        main.post {
            Toast.makeText(app, if (strict) R.string.dns_unreachable_strict else R.string.dns_unreachable, Toast.LENGTH_LONG).show()
        }
        return true
    }

    private fun stop() {
        resolver = null
        Selector.install(0)
        if (webViewOverridden && WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) {
            ProxyController.getInstance().clearProxyOverride(main::post) {}
            webViewOverridden = false
        }
        proxy?.close()
        proxy = null
    }

    /**
     * Times one lookup of a well-known name through [choice] alone (a provider id or an address typed in), off the main
     * thread; [done] gets the milliseconds, or the failure, on the main thread.
     */
    fun test(choice: String, done: (Result<Long>) -> Unit) {
        val s = server(choice) ?: return done(Result.failure(IllegalArgumentException(choice)))
        thread(name = "sofa-dns-test", isDaemon = true) {
            val result = runCatching {
                val start = System.nanoTime()
                val answer = s.query(TEST_HOST, DnsMessage.A)
                if (answer.rcode != DnsMessage.NOERROR || answer.addresses.isEmpty()) throw IOException("DNS error ${answer.rcode}")
                (System.nanoTime() - start) / 1_000_000
            }
            s.close()
            main.post { done(result) }
        }
    }

    /** The name the Test button looks up: reserved for examples (RFC 2606) and answered by every resolver. */
    private const val TEST_HOST = "example.com"

    /** A provider's DoH servers, or the one server of an address typed in, asked in order; [id] is the choice itself. */
    private class Server(val id: String, private val clients: List<DnsClient>) {
        fun query(host: String, type: Int): DnsMessage.Answer {
            var failure: IOException? = null
            for (c in clients) {
                try { return c.query(host, type) } catch (e: IOException) { failure = e }
            }
            throw failure ?: IOException("No server")
        }
        fun dropIdle() = clients.forEach { it.dropIdle() }
        fun close() = clients.forEach { it.close() }
    }

    private fun server(choice: String): Server? = when {
        choice.isEmpty() -> null
        else -> CustomDns.parse(choice)?.let { Server(choice, listOf(it.client())) }
            ?: DnsProviders.byId(choice)?.let { p -> Server(p.id, p.endpoints.map(::DohClient)) }
    }

    /**
     * The network's HTTP proxy (or a global one), as Android has it now: the system properties it also publishes to
     * every app can lag behind a network change.
     */
    private fun networkProxy(context: Context): Boolean {
        val info = runCatching { context.getSystemService(ConnectivityManager::class.java)?.defaultProxy }
            .getOrElse { return !System.getProperty("http.proxyHost").isNullOrEmpty() }
        return info != null && (!info.host.isNullOrEmpty() || info.pacFileUrl != Uri.EMPTY)
    }

    // The loopback proxy asks every request for a secret made for this run of Sofa (LoopbackProxy), so other apps on
    // the TV can't use it. Sofa's own connections answer with ProxyLogin, WebView through Browser (proxyLogin).

    private val password: String by lazy {
        val secret = ByteArray(24).also { SecureRandom().nextBytes(it) }
        Base64.encodeToString(secret, Base64.NO_WRAP or Base64.NO_PADDING or Base64.URL_SAFE)
    }

    /** `user:password` in Base64, as `Proxy-Authorization: Basic` carries it. */
    private val credentials: String by lazy {
        Base64.encodeToString("${LoopbackProxy.USER}:$password".toByteArray(Charsets.US_ASCII), Base64.NO_WRAP)
    }

    /**
     * The user name and secret for WebView, when the proxy asks for them: Custom DNS on, the challenge from the
     * loopback proxy's address ([host]) with its realm. Null for anything else, which WebView then cancels.
     */
    fun proxyLogin(host: String?, realm: String?): Pair<String, String>? {
        val p = proxy
        val ours = p != null && webViewOverridden && realm == LoopbackProxy.REALM &&
            (host == LOOPBACK || host == "$LOOPBACK:${p.port}")
        if (BuildConfig.DEBUG) Log.d(TAG, "proxy login asked by WebView: host=$host realm=$realm, ${if (ours) "answered" else "not ours"}")
        return if (ours) LoopbackProxy.USER to password else null
    }

    /** Answers the loopback proxy's `407` for HttpURLConnection (Sofa Player, downloads, lists…), and nothing else. */
    private object ProxyLogin : Authenticator() {
        override fun getPasswordAuthentication(): PasswordAuthentication? {
            val p = proxy ?: return null
            val ours = requestorType == RequestorType.PROXY && requestingPort == p.port &&
                (requestingSite?.isLoopbackAddress == true || requestingHost == LOOPBACK || requestingHost == "localhost")
            if (BuildConfig.DEBUG) Log.d(TAG, "proxy login asked by the app: ${if (ours) "answered" else "not ours"}")
            return if (ours) PasswordAuthentication(LoopbackProxy.USER, password.toCharArray()) else null
        }
    }

    private const val LOOPBACK = "127.0.0.1"

    /** Sends HttpURLConnection's http and https requests to the loopback proxy while Custom DNS is on. */
    private object Selector : ProxySelector() {
        private var previous: ProxySelector? = null
        @Volatile private var port = 0

        fun install(p: Int) {
            port = p
            if (p != 0 && ProxySelector.getDefault() !== this) {
                previous = ProxySelector.getDefault()
                ProxySelector.setDefault(this)
            }
        }

        override fun select(uri: URI): List<Proxy> {
            val p = port
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase()
            if (p == 0 || (scheme != "http" && scheme != "https") || host == null || host == "localhost" ||
                host.startsWith("127.") || host == "[::1]" || host == "::1") {
                return previous?.select(uri) ?: listOf(Proxy.NO_PROXY)
            }
            return listOf(Proxy(Proxy.Type.HTTP, InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), p)))
        }

        override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {
            previous?.connectFailed(uri, sa, ioe)
        }
    }
}
